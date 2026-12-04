package ua.knyhochyt.reader.data.repository

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ua.knyhochyt.reader.data.backup.BackupAppSettings
import ua.knyhochyt.reader.data.backup.BackupBook
import ua.knyhochyt.reader.data.backup.BackupCustomTab
import ua.knyhochyt.reader.data.backup.BackupExportSummary
import ua.knyhochyt.reader.data.backup.BackupImportSummary
import ua.knyhochyt.reader.data.backup.BackupManager
import ua.knyhochyt.reader.data.backup.BackupPayload
import ua.knyhochyt.reader.data.backup.BackupReaderStyle
import ua.knyhochyt.reader.data.backup.BackupRestorePlanner
import ua.knyhochyt.reader.data.backup.RestoredBookTarget
import ua.knyhochyt.reader.data.content.BookContentCache
import ua.knyhochyt.reader.data.content.BookContentParser
import ua.knyhochyt.reader.data.content.BookDocument
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookDao
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabDao
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderStyleDao
import ua.knyhochyt.reader.data.pagination.PaginatedBook
import ua.knyhochyt.reader.data.pagination.PaginationCacheKey
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import ua.knyhochyt.reader.data.update.AppUpdater
import ua.knyhochyt.reader.data.update.GitHubReleaseInfo
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.security.MessageDigest

data class FolderScanResult(
    val importedCount: Int,
    val skippedCount: Int,
    val prunedCount: Int = 0,
)

class BookRepository(
    private val context: Context,
    private val bookDao: BookDao,
    private val readerStyleDao: ReaderStyleDao,
    private val customTabDao: CustomTabDao,
    private val preferences: AppPreferences,
) {
    private val scanMutex = Mutex()
    private val coversDir: File by lazy {
        File(context.filesDir, "covers").apply { mkdirs() }
    }

    private val importedBooksDir: File by lazy {
        File(context.filesDir, "books").apply { mkdirs() }
    }

    private val documentCache: BookContentCache by lazy {
        BookContentCache(File(context.filesDir, "book_cache"))
    }

    // In-memory LRU cache for computed PaginatedBook keyed by (bookId, styleHash, widthPx, heightPx)
    private val paginationCacheLock = Any()
    private val paginationLruCache =
        object : LinkedHashMap<PaginationCacheKey, PaginatedBook>(MAX_PAGINATION_CACHE + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PaginationCacheKey, PaginatedBook>?): Boolean {
                return size > MAX_PAGINATION_CACHE
            }
        }

    // Avoid repeatedly re-parsing files that genuinely have no description/year/genre
    private val attemptedMetadataBackfillIds = java.util.Collections.synchronizedSet(mutableSetOf<Long>())

    fun getCachedPagination(key: PaginationCacheKey): PaginatedBook? = synchronized(paginationCacheLock) {
        paginationLruCache[key]
    }

    fun putCachedPagination(key: PaginationCacheKey, paginated: PaginatedBook) {
        if (!paginated.isComplete) return
        synchronized(paginationCacheLock) {
            paginationLruCache[key] = paginated
        }
    }

    suspend fun saveFullSettings(
        style: GlobalReaderStyleEntity,
        appSettings: AppSettingsState,
    ) = withContext(Dispatchers.IO) {
        readerStyleDao.upsert(
            style.copy(
                id = GlobalReaderStyleEntity.SINGLETON_ID,
                warmFilterPercent = style.warmFilterPercent.coerceIn(0, 100),
                fontSizeSp = style.fontSizeSp.coerceIn(11, 32),
                lineHeightMultiplier = style.lineHeightMultiplier.coerceIn(1.30f, 2.00f),
                sideMarginDp = style.sideMarginDp.coerceIn(12, 36),
            ),
        )
        preferences.setAppUiTheme(appSettings.appUiTheme)
        preferences.setCustomThemeColorArgb(appSettings.customThemeColorArgb)
        preferences.setApplyCustomColorEverywhere(appSettings.applyCustomColorEverywhere)
        preferences.setLibraryViewMode(appSettings.libraryViewMode)
        preferences.setVolumeButtonsTurnPage(appSettings.volumeButtonsTurnPage)
        preferences.setTapToTurnEnabled(appSettings.tapToTurnEnabled)
        preferences.setSwipeToTurnEnabled(appSettings.swipeToTurnEnabled)
        preferences.setInvertTapZones(appSettings.invertTapZones)
        preferences.setTapDeadZonePercent(appSettings.tapDeadZonePercent)
        preferences.setShowReaderProgressSlider(appSettings.showReaderProgressSlider)
        preferences.setAppLanguage(appSettings.appLanguage)
    }

    /**
     * Resets all reading appearance, UI theme, control, and language preferences to factory defaults
     * without touching the book library, folder permissions, or reading progress.
     */
    suspend fun resetSettingsToDefaults(): Pair<GlobalReaderStyleEntity, AppSettingsState> =
        withContext(Dispatchers.IO) {
            val defaultStyle = GlobalReaderStyleEntity()
            readerStyleDao.upsert(defaultStyle)

            val currentAppSettings = preferences.loadAppSettings()
            val defaultAppSettings = AppSettingsState(
                primaryFolderDisplayPath = currentAppSettings.primaryFolderDisplayPath,
                folderOnboardingCompleted = currentAppSettings.folderOnboardingCompleted,
                autoAddBooksOnLaunch = currentAppSettings.autoAddBooksOnLaunch,
            )
            preferences.setAppUiTheme(defaultAppSettings.appUiTheme)
            preferences.setCustomThemeColorArgb(defaultAppSettings.customThemeColorArgb)
            preferences.setApplyCustomColorEverywhere(defaultAppSettings.applyCustomColorEverywhere)
            preferences.setLibraryViewMode(defaultAppSettings.libraryViewMode)
            preferences.setVolumeButtonsTurnPage(defaultAppSettings.volumeButtonsTurnPage)
            preferences.setTapToTurnEnabled(defaultAppSettings.tapToTurnEnabled)
            preferences.setSwipeToTurnEnabled(defaultAppSettings.swipeToTurnEnabled)
            preferences.setInvertTapZones(defaultAppSettings.invertTapZones)
            preferences.setTapDeadZonePercent(defaultAppSettings.tapDeadZonePercent)
            preferences.setShowReaderProgressSlider(defaultAppSettings.showReaderProgressSlider)
            preferences.setAppLanguage(defaultAppSettings.appLanguage)

            defaultStyle to defaultAppSettings
        }

    /**
     * Captures all reader/app settings, books metadata, reading progress, and custom shelves
     * into a versioned JSON backup file via Storage Access Framework.
     */
    suspend fun exportBackupToUri(
        uri: Uri,
        appVersionName: String,
    ): Result<BackupExportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            scanMutex.withLock {
                val style = readerStyleDao.getStyle() ?: GlobalReaderStyleEntity()
                val appSettings = preferences.loadAppSettings()
                val ignoredPaths = preferences.getIgnoredBookPaths()
                val allBooks = bookDao.getAllBooksOnce()
                val lastReadId = preferences.getLastReadBookId()
                val bookUriById = allBooks.associate { it.id to it.uriString }

                val tabs = customTabDao.getCustomTabsOnce()
                val memberships = customTabDao.getAllMembershipsOnce()
                val membershipsByTab = LibraryShelfManager.groupMembershipsByTab(memberships)

                val backupBooks = allBooks
                    .map { book ->
                        BackupBook.fromEntity(
                            entity = book,
                            isLastRead = lastReadId != null && book.id == lastReadId,
                            fileName = resolveExportDisplayName(book),
                        )
                    }
                    .sortedWith(
                        compareByDescending<BackupBook> { it.status == BookStatus.READING }
                            .thenByDescending { it.status == BookStatus.FINISHED }
                            .thenByDescending { it.lastReadTimestamp }
                            .thenBy { it.id ?: Long.MAX_VALUE },
                    )

                val backupTabs = tabs.map { tab ->
                    val memberIds = membershipsByTab[tab.id].orEmpty().sorted()
                    val uris = memberIds
                        .mapNotNull { bookId -> bookUriById[bookId] }
                        .distinct()
                    BackupCustomTab(
                        name = tab.name,
                        sortOrder = tab.sortOrder,
                        bookUris = uris,
                        bookIds = memberIds,
                    )
                }

                val payload = BackupPayload(
                    schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
                    exportedAtEpochMs = System.currentTimeMillis(),
                    appVersionName = appVersionName,
                    readerStyle = BackupReaderStyle.fromEntity(style),
                    appSettings = BackupAppSettings.fromState(appSettings, ignoredPaths),
                    books = backupBooks,
                    customTabs = backupTabs,
                    lastReadBookId = lastReadId,
                )
                BackupManager.writeBackupToUri(context, uri, payload)

                BackupExportSummary(
                    totalBooksCount = backupBooks.size,
                    readingBooksCount = backupBooks.count { it.status == BookStatus.READING },
                    finishedBooksCount = backupBooks.count { it.status == BookStatus.FINISHED },
                    customTabsCount = backupTabs.size,
                )
            }
        }
    }

    /**
     * Restores reader/app settings, library books metadata, reading progress, and custom shelves
     * from a user-selected JSON backup file.
     */
    suspend fun importBackupFromUri(uri: Uri): Result<BackupImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = BackupManager.readBackupFromUri(context, uri)
                restoreBackupPayload(payload)
            }
        }

    suspend fun restoreBackupPayload(payload: BackupPayload): BackupImportSummary =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                // 1. Restore reading style
                readerStyleDao.upsert(payload.readerStyle.toEntity())

                // 2. Restore app preferences
                val s = payload.appSettings
                preferences.setAppUiTheme(s.appUiTheme)
                preferences.setCustomThemeColorArgb(s.customThemeColorArgb)
                preferences.setApplyCustomColorEverywhere(s.applyCustomColorEverywhere)
                preferences.setLibraryViewMode(s.libraryViewMode)
                preferences.setVolumeButtonsTurnPage(s.volumeButtonsTurnPage)
                preferences.setTapToTurnEnabled(s.tapToTurnEnabled)
                preferences.setSwipeToTurnEnabled(s.swipeToTurnEnabled)
                preferences.setInvertTapZones(s.invertTapZones)
                preferences.setTapDeadZonePercent(s.tapDeadZonePercent)
                preferences.setShowReaderProgressSlider(s.showReaderProgressSlider)
                preferences.setAppLanguage(s.appLanguage)
                preferences.setAutoAddBooksOnLaunch(s.autoAddBooksOnLaunch)
                if (s.ignoredBookPaths.isNotEmpty()) {
                    preferences.addIgnoredBookPaths(s.ignoredBookPaths)
                }

                // 3. Plan flexible book matching (exact URI -> relative path -> filename -> title+author)
                val existingBooks = bookDao.getAllBooksOnce()
                val existingDisplayNames = buildOpaqueBookDisplayNameMap(existingBooks)
                val existingTabs = customTabDao.getCustomTabsOnce()

                val plan = BackupRestorePlanner.plan(
                    payload = payload,
                    existingBooks = existingBooks,
                    existingTabs = existingTabs,
                    existingBookDisplayNames = existingDisplayNames,
                    isExistingBookAccessible = { book ->
                        checkBookFileExistence(book) == FileExistenceStatus.EXISTS
                    },
                )

                // 4. Apply updates to matched local books (preserving live URI, cover, and local ID)
                for (updatedBook in plan.booksToUpdate) {
                    bookDao.update(updatedBook)
                }

                // 5. Insert genuinely unmatched backup books and capture their new Room IDs
                val insertedIdByIndex = HashMap<Int, Long>(plan.booksToInsert.size)
                for ((index, bookToInsert) in plan.booksToInsert.withIndex()) {
                    val insertedId = bookDao.insert(bookToInsert)
                    val resolvedId = if (insertedId > 0L) {
                        insertedId
                    } else {
                        bookDao.getBookByUri(bookToInsert.uriString)?.id ?: 0L
                    }
                    if (resolvedId > 0L) {
                        insertedIdByIndex[index] = resolvedId
                    }
                }

                fun resolveTargetBookId(target: RestoredBookTarget): Long? = when (target) {
                    is RestoredBookTarget.Existing -> target.bookId
                    is RestoredBookTarget.NewInsert -> insertedIdByIndex[target.insertIndex]
                }

                val restoredLastReadId = plan.lastReadTarget?.let(::resolveTargetBookId)
                if (restoredLastReadId != null) {
                    preferences.setLastReadBookId(restoredLastReadId)
                }
                if (plan.restoredBooksCount > 0) {
                    preferences.markFolderOnboardingCompleted()
                }

                // 6. Restore custom shelves / tabs and bind memberships to matched local book IDs
                var restoredTabsCount = 0
                for (plannedTab in plan.customTabs) {
                    val tabId = plannedTab.existingTabId ?: run {
                        val nextOrder = (customTabDao.getMaxSortOrder() ?: -1) + 1
                        customTabDao.insertTab(
                            CustomTabEntity(
                                name = plannedTab.name,
                                sortOrder = nextOrder,
                            ),
                        )
                    }
                    restoredTabsCount++
                    for (bookTarget in plannedTab.bookTargets) {
                        val bookId = resolveTargetBookId(bookTarget) ?: continue
                        customTabDao.addBookToTab(BookCustomTabCrossRef(bookId = bookId, tabId = tabId))
                    }
                }

                val actualReadingCount = bookDao.countReadingBooks()
                BackupImportSummary(
                    totalBooksInBackup = plan.totalBooksInBackup,
                    matchedBooksCount = plan.matchedExistingCount,
                    insertedBooksCount = insertedIdByIndex.size,
                    restoredBooksCount = plan.matchedExistingCount + insertedIdByIndex.size,
                    readingBooksCount = actualReadingCount,
                    finishedBooksCount = plan.finishedBooksCount,
                    restoredTabsCount = restoredTabsCount,
                )
            }
        }

    private fun resolveExportDisplayName(book: BookEntity): String? {
        BackupRestorePlanner.extractNormalizedFileName(book.uriString)?.let { return it }
        return try {
            val uri = Uri.parse(book.uriString)
            BookMetadataExtractor.resolveDisplayName(context, uri)
                .takeIf { it.isNotBlank() && it != "book" }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildOpaqueBookDisplayNameMap(books: List<BookEntity>): Map<Long, String> {
        val map = HashMap<Long, String>()
        for (book in books) {
            if (BackupRestorePlanner.extractNormalizedFileName(book.uriString) != null) continue
            try {
                val uri = Uri.parse(book.uriString)
                val resolved = BookMetadataExtractor.resolveDisplayName(context, uri)
                if (resolved.isNotBlank() && resolved != "book") {
                    map[book.id] = resolved
                }
            } catch (_: Exception) {
                // Best-effort lookup for opaque content:// URIs
            }
        }
        return map
    }

    suspend fun downloadUpdateApk(
        release: GitHubReleaseInfo,
        onProgress: (Float?) -> Unit,
    ): File? = AppUpdater.downloadUpdateApk(
        context = context,
        release = release,
        onProgress = onProgress,
    )

    fun createInstallUpdateIntent(apkFile: File): Intent =
        AppUpdater.createInstallApkIntent(context, apkFile)

    fun observeAllBooks(): Flow<List<BookEntity>> = bookDao.observeAllBooks()

    fun observeBook(bookId: Long): Flow<BookEntity?> = bookDao.observeBookById(bookId)

    fun observeGlobalStyle(): Flow<GlobalReaderStyleEntity> =
        readerStyleDao.observeStyle().map { it ?: GlobalReaderStyleEntity() }

    fun observeCustomTabs(): Flow<List<CustomTabEntity>> = customTabDao.observeCustomTabs()

    fun observeAllCustomTabMemberships(): Flow<List<BookCustomTabCrossRef>> =
        customTabDao.observeAllMemberships()

    suspend fun createCustomTab(rawName: String): CustomTabEntity? = withContext(Dispatchers.IO) {
        val clean = LibraryShelfManager.sanitizeTabName(rawName)
        if (clean.isEmpty()) return@withContext null
        val existing = customTabDao.getCustomTabsOnce()
        if (LibraryShelfManager.isDuplicateTabName(clean, existing)) return@withContext null
        val nextOrder = (customTabDao.getMaxSortOrder() ?: -1) + 1
        val tab = CustomTabEntity(name = clean, sortOrder = nextOrder)
        val id = customTabDao.insertTab(tab)
        tab.copy(id = id)
    }

    suspend fun renameCustomTab(tabId: Long, rawNewName: String): String? = withContext(Dispatchers.IO) {
        val clean = LibraryShelfManager.sanitizeTabName(rawNewName)
        if (clean.isEmpty()) return@withContext null
        val existing = customTabDao.getCustomTabsOnce()
        if (LibraryShelfManager.isDuplicateTabName(clean, existing, excludeTabId = tabId)) {
            return@withContext null
        }
        customTabDao.renameTab(tabId, clean)
        clean
    }

    suspend fun deleteCustomTab(tabId: Long) = withContext(Dispatchers.IO) {
        customTabDao.deleteTab(tabId)
    }

    /**
     * Toggles a book in or out of a custom shelf without changing its Reading / Not started / Finished status.
     * Returns `true` if added, `false` if removed.
     */
    suspend fun toggleBookInCustomTab(bookId: Long, tabId: Long): Boolean = withContext(Dispatchers.IO) {
        if (customTabDao.isBookInTab(bookId, tabId)) {
            customTabDao.removeBookFromTab(bookId, tabId)
            false
        } else {
            customTabDao.addBookToTab(BookCustomTabCrossRef(bookId = bookId, tabId = tabId))
            true
        }
    }

    suspend fun addBookToCustomTab(bookId: Long, tabId: Long) = withContext(Dispatchers.IO) {
        customTabDao.addBookToTab(BookCustomTabCrossRef(bookId = bookId, tabId = tabId))
    }

    suspend fun hasAnyReadingBooks(): Boolean = withContext(Dispatchers.IO) {
        bookDao.getAllBooksOnce().any { it.status == BookStatus.READING }
    }

    suspend fun bookExistsInDb(bookId: Long): Boolean = withContext(Dispatchers.IO) {
        bookDao.getBookById(bookId) != null
    }

    suspend fun ensureDefaultStyle(): GlobalReaderStyleEntity = withContext(Dispatchers.IO) {
        val existing = readerStyleDao.getStyle()
        if (existing != null) {
            existing
        } else {
            val defaults = GlobalReaderStyleEntity()
            readerStyleDao.upsert(defaults)
            defaults
        }
    }

    suspend fun updateStyle(transform: (GlobalReaderStyleEntity) -> GlobalReaderStyleEntity) =
        withContext(Dispatchers.IO) {
            val current = readerStyleDao.getStyle() ?: GlobalReaderStyleEntity()
            val updated = transform(current).copy(id = GlobalReaderStyleEntity.SINGLETON_ID)
            readerStyleDao.upsert(updated)
        }

    suspend fun getLastReadBookId(): Long? = withContext(Dispatchers.IO) {
        val savedId = preferences.getLastReadBookId()
        val savedBook = savedId?.let { bookDao.getBookById(it) }
        if (savedBook != null && savedBook.status == BookStatus.READING) {
            savedBook.id
        } else {
            val fallback = bookDao.getMostRecentBook()
                ?.takeIf { it.status == BookStatus.READING && it.lastReadTimestamp > 0L }
                ?.id
            preferences.setLastReadBookId(fallback)
            fallback
        }
    }

    fun saveLastReadBookId(bookId: Long?) {
        preferences.setLastReadBookId(bookId)
    }

    suspend fun markBookOpened(bookId: Long) = withContext(Dispatchers.IO + NonCancellable) {
        val book = bookDao.getBookById(bookId) ?: return@withContext
        val now = System.currentTimeMillis()
        val nextPage = if (book.currentPage <= 0) 1 else book.currentPage
        val nextStatus = when {
            nextPage >= book.totalPages && book.totalPages > 1 -> BookStatus.FINISHED
            book.status == BookStatus.NEW -> BookStatus.READING
            else -> book.status
        }
        bookDao.updateReadingProgress(
            bookId = book.id,
            chapterIndex = book.currentChapterIndex,
            currentPage = nextPage,
            totalPages = book.totalPages.coerceAtLeast(1),
            status = nextStatus,
            timestamp = now,
            charOffset = book.currentCharOffset,
        )
        preferences.setLastReadBookId(book.id)
    }

    suspend fun updateReadingProgress(
        bookId: Long,
        chapterIndex: Int,
        currentPage: Int,
        totalPages: Int,
        charOffset: Int = BookEntity.NO_CHAR_OFFSET,
    ) = withContext(Dispatchers.IO + NonCancellable) {
        val safeTotal = totalPages.coerceAtLeast(1)
        val safePage = currentPage.coerceIn(1, safeTotal)
        val nextStatus = when {
            safePage >= safeTotal -> BookStatus.FINISHED
            else -> BookStatus.READING
        }
        val effectiveCharOffset = if (charOffset >= 0) {
            charOffset
        } else {
            bookDao.getBookById(bookId)?.currentCharOffset ?: BookEntity.NO_CHAR_OFFSET
        }
        bookDao.updateReadingProgress(
            bookId = bookId,
            chapterIndex = chapterIndex.coerceAtLeast(0),
            currentPage = safePage,
            totalPages = safeTotal,
            status = nextStatus,
            timestamp = System.currentTimeMillis(),
            charOffset = effectiveCharOffset,
        )
        preferences.setLastReadBookId(bookId)
    }

    /**
     * Loads a parsed [BookDocument] using the two-tier memory/disk cache so reopening
     * a book or switching themes is instantaneous.
     */
    suspend fun loadBookDocument(book: BookEntity): BookDocument =
        withContext(Dispatchers.IO) {
            if (book.format == BookFormat.PDF) {
                return@withContext BookContentParser.buildPdfSkeletonDocument(
                    title = book.title,
                    totalPages = book.totalPages.coerceAtLeast(1),
                )
            }
            val cacheKey = "${book.id}_${book.uriString}"
            documentCache.get(cacheKey)?.let { cached ->
                return@withContext cached
            }
            val parsed = BookContentParser.parse(context, book)
            documentCache.put(cacheKey, parsed)
            parsed
        }

    /**
     * Imports a single book URI from OpenDocument or ACTION_VIEW (e.g. Telegram / File Manager).
     * Automatically falls back to copying temporary content:// URIs into internal storage so
     * permission never expires after the intent finishes.
     */
    suspend fun importBookUri(
        uri: Uri,
        isExternalIntent: Boolean = false,
    ): BookEntity? = withContext(Dispatchers.IO) {
        val displayName = BookMetadataExtractor.resolveDisplayName(context, uri)
        val mimeType = try {
            context.contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        }
        val format = BookMetadataExtractor.detectFormat(displayName, mimeType) ?: return@withContext null

        var effectiveUri = uri
        var hasPersistentAccess = uri.scheme == "file"

        if (uri.scheme == "content") {
            hasPersistentAccess = try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
                true
            } catch (_: SecurityException) {
                false
            }
        }

        // If temporary URI (Telegram, Downloads provider, etc.), copy locally for permanent access
        if (!hasPersistentAccess || isExternalIntent) {
            val existingDirect = bookDao.getBookByUri(uri.toString())
            if (existingDirect != null && hasPersistentAccess) {
                return@withContext existingDirect
            }
            if (!hasPersistentAccess) {
                val localCopy = copyToInternalStorage(uri, displayName, format) ?: return@withContext null
                effectiveUri = Uri.fromFile(localCopy)
            }
        }

        val uriString = effectiveUri.toString()
        val effectiveFilePath = if (effectiveUri.scheme == "file") effectiveUri.path else null
        // Manual single-file import explicitly overrides the ignore list so removed books can be re-added
        preferences.removeIgnoredBookPaths { ignoredEntry ->
            DeviceBookScanner.isPathIgnored(uri.toString(), null, setOf(ignoredEntry)) ||
                DeviceBookScanner.isPathIgnored(uriString, effectiveFilePath, setOf(ignoredEntry))
        }

        bookDao.getBookByUri(uriString)?.let { existing ->
            return@withContext existing
        }

        val metadata = BookMetadataExtractor.extract(context, effectiveUri, format, displayName)
        val coverPath = metadata.coverBytes?.let { bytes ->
            saveCoverImage(uriString, bytes, metadata.coverExtension)
        }

        val entity = BookEntity(
            title = metadata.title,
            author = metadata.author,
            seriesName = metadata.seriesName,
            seriesIndex = metadata.seriesIndex,
            uriString = uriString,
            format = format,
            coverPath = coverPath,
            description = metadata.description,
            publishYear = metadata.publishYear,
            genre = metadata.genre,
            status = BookStatus.NEW,
            currentChapterIndex = 0,
            currentPage = 0,
            totalPages = metadata.estimatedTotalPages.coerceAtLeast(1),
            lastReadTimestamp = 0L,
            addedAtLaunchCount = preferences.getAppLaunchCount(),
        )

        val insertedId = bookDao.insert(entity)
        val result = if (insertedId > 0L) {
            entity.copy(id = insertedId)
        } else {
            bookDao.getBookByUri(uriString)
        }
        if (result != null) {
            preferences.markFolderOnboardingCompleted()
        }
        result
    }

    /**
     * Grants persistent read permissions for the chosen books folder (OpenDocumentTree)
     * and scans it recursively for supported book formats.
     */
    suspend fun setAndScanPrimaryFolder(treeUri: Uri): FolderScanResult = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Provider may already hold permission
        }
        preferences.setPrimaryFolderUri(treeUri.toString())
        scanMutex.withLock {
            scanSingleFolderTree(treeUri)
        }
    }

    suspend fun rescanPersistedFolders(): FolderScanResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            var imported = 0
            var skipped = 0
            // Scan & rebind first so any backup-restored books with stale URIs are rebound before pruning
            if (hasPersistedFolders()) {
                val folderRes = rescanPersistedFoldersLocked()
                imported += folderRes.importedCount
                skipped += folderRes.skippedCount
            }
            if (hasAllFilesStoragePermission()) {
                val deviceRes = scanEntireDeviceLocked(markOnboarding = false)
                imported += deviceRes.importedCount
                skipped += deviceRes.skippedCount
            }
            val pruned = pruneStaleBooksLocked(includeExternalScope = hasAllFilesStoragePermission())
            FolderScanResult(
                importedCount = imported,
                skippedCount = skipped,
                prunedCount = pruned,
            )
        }
    }

    fun hasPersistedFolders(): Boolean = preferences.getPersistedFolderUris().isNotEmpty()

    fun hasAllFilesStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Silent, non-blocking background auto-scan run on app launch whenever the user already
     * configured a books folder or granted full-device storage access with auto-add enabled.
     * Performs two-way sync: prunes deleted files (strictly within active permitted scopes)
     * and imports newly discovered books while respecting [BookDeduplicator] and ignore list.
     */
    suspend fun performSilentBackgroundScan(): FolderScanResult = withContext(Dispatchers.IO) {
        val hasFolders = hasPersistedFolders()
        val hasAllFiles = hasAllFilesStoragePermission()
        val autoAddEnabled = preferences.isAutoAddBooksOnLaunchEnabled()
        val shouldScanDevice = hasAllFiles && autoAddEnabled
        if (!hasFolders && !shouldScanDevice) {
            return@withContext FolderScanResult(0, 0, 0)
        }

        scanMutex.withLock {
            var imported = 0
            var skipped = 0
            // Scan & rebind first so backup-restored books are rebound to live URIs before stale pruning
            if (hasFolders) {
                val folderRes = rescanPersistedFoldersLocked()
                imported += folderRes.importedCount
                skipped += folderRes.skippedCount
            }
            if (shouldScanDevice) {
                val deviceRes = scanEntireDeviceLocked(markOnboarding = false)
                imported += deviceRes.importedCount
                skipped += deviceRes.skippedCount
            }
            val pruned = pruneStaleBooksLocked(includeExternalScope = shouldScanDevice)
            FolderScanResult(
                importedCount = imported,
                skippedCount = skipped,
                prunedCount = pruned,
            )
        }
    }

    private suspend fun pruneStaleBooksLocked(includeExternalScope: Boolean): Int {
        val allBooks = bookDao.getAllBooksOnce()
        if (allBooks.isEmpty()) return 0

        val activeScopes = buildActiveStorageScopes(includeExternalScope = includeExternalScope)
        val staleBooks = LibrarySyncPruner.findStaleBooks(
            books = allBooks,
            internalBooksDirPath = importedBooksDir.absolutePath,
            activeScopes = activeScopes,
            checkExists = ::checkBookFileExistence,
        )
        if (staleBooks.isEmpty()) return 0

        val staleIds = staleBooks.mapTo(HashSet(staleBooks.size)) { it.id }
        val remainingCoverPaths = allBooks
            .asSequence()
            .filter { it.id !in staleIds }
            .mapNotNull { it.coverPath }
            .toHashSet()

        for (book in staleBooks) {
            bookDao.deleteById(book.id)
            book.coverPath?.let { coverPath ->
                if (coverPath !in remainingCoverPaths) {
                    try {
                        val coverFile = File(coverPath)
                        if (coverFile.exists()) coverFile.delete()
                    } catch (_: Exception) {
                        // Best-effort cached cover cleanup
                    }
                }
            }
        }

        val lastReadId = preferences.getLastReadBookId()
        if (lastReadId != null && lastReadId in staleIds) {
            val fallback = bookDao.getMostRecentBook()
                ?.takeIf { it.status == BookStatus.READING && it.lastReadTimestamp > 0L }
                ?.id
            preferences.setLastReadBookId(fallback)
        }

        return staleBooks.size
    }

    private fun buildActiveStorageScopes(includeExternalScope: Boolean): ActiveStorageScopes {
        val externalAccessible = includeExternalScope &&
            hasAllFilesStoragePermission() &&
            isExternalStorageMountedAndReadable()

        val persistedReadUris = try {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toHashSet()
        } catch (_: Exception) {
            emptySet()
        }

        val accessibleTrees = HashSet<String>()
        for (treeUriStr in preferences.getPersistedFolderUris()) {
            if (persistedReadUris.isNotEmpty() && treeUriStr !in persistedReadUris) {
                continue
            }
            val treeAccessible = try {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
                rootDoc != null && rootDoc.exists() && rootDoc.canRead()
            } catch (_: Exception) {
                false
            }
            if (treeAccessible) {
                accessibleTrees.add(treeUriStr)
            }
        }

        val accessibleSingleDocs = persistedReadUris
            .filterTo(HashSet()) { !it.contains("/tree/", ignoreCase = true) }

        return ActiveStorageScopes(
            internalStorageAccessible = importedBooksDir.exists() && importedBooksDir.canRead(),
            externalStorageAccessible = externalAccessible,
            accessibleSafTreeUris = accessibleTrees,
            accessibleSingleDocUris = accessibleSingleDocs,
        )
    }

    private fun isExternalStorageMountedAndReadable(): Boolean {
        return try {
            val state = Environment.getExternalStorageState()
            if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                return false
            }
            val rootDir = Environment.getExternalStorageDirectory()
            rootDir != null && rootDir.exists() && rootDir.canRead()
        } catch (_: Exception) {
            false
        }
    }

    private fun checkBookFileExistence(book: BookEntity): FileExistenceStatus {
        val uri = try {
            Uri.parse(book.uriString)
        } catch (_: Exception) {
            return FileExistenceStatus.INACCESSIBLE
        }

        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path
            if (path.isNullOrBlank()) return FileExistenceStatus.INACCESSIBLE
            return try {
                if (File(path).exists()) FileExistenceStatus.EXISTS else FileExistenceStatus.MISSING
            } catch (_: SecurityException) {
                FileExistenceStatus.INACCESSIBLE
            } catch (_: Exception) {
                FileExistenceStatus.INACCESSIBLE
            }
        }

        if (uri.scheme.equals("content", ignoreCase = true)) {
            return try {
                context.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) FileExistenceStatus.EXISTS else FileExistenceStatus.MISSING
                } ?: FileExistenceStatus.MISSING
            } catch (_: SecurityException) {
                FileExistenceStatus.INACCESSIBLE
            } catch (_: FileNotFoundException) {
                FileExistenceStatus.MISSING
            } catch (_: IllegalArgumentException) {
                // ExternalStorageProvider throws IllegalArgumentException when a previously valid
                // document file inside a granted tree has been deleted from disk.
                try {
                    context.contentResolver.openInputStream(uri)?.use {
                        FileExistenceStatus.EXISTS
                    } ?: FileExistenceStatus.MISSING
                } catch (_: SecurityException) {
                    FileExistenceStatus.INACCESSIBLE
                } catch (_: FileNotFoundException) {
                    FileExistenceStatus.MISSING
                } catch (_: Exception) {
                    FileExistenceStatus.MISSING
                }
            } catch (_: Exception) {
                FileExistenceStatus.INACCESSIBLE
            }
        }

        return FileExistenceStatus.INACCESSIBLE
    }

    private suspend fun rescanPersistedFoldersLocked(): FolderScanResult {
        var totalImported = 0
        var totalSkipped = 0
        for (uriStr in preferences.getPersistedFolderUris()) {
            val res = scanSingleFolderTree(Uri.parse(uriStr))
            totalImported += res.importedCount
            totalSkipped += res.skippedCount
        }
        return FolderScanResult(totalImported, totalSkipped)
    }

    /**
     * Removes a book (and any hidden duplicate-format DB entries for the same title+author)
     * from the Room library without ever deleting the physical file from device storage.
     * Records its URI/path in the persisted ignore list so rescans do not re-import it.
     */
    suspend fun removeBookFromLibrary(book: BookEntity) = withContext(Dispatchers.IO) {
        val allBooks = bookDao.getAllBooksOnce()
        val toRemove = allBooks.filter {
            it.id == book.id || BookDeduplicator.areSameBook(it, book)
        }.ifEmpty { listOf(book) }

        val pathsToIgnore = buildList {
            for (entry in toRemove) {
                add(entry.uriString)
                if (entry.uriString.startsWith("file://", ignoreCase = true)) {
                    Uri.parse(entry.uriString).path?.let { add(it) }
                }
            }
        }
        preferences.addIgnoredBookPaths(pathsToIgnore)

        val removedIds = HashSet<Long>(toRemove.size)
        for (entry in toRemove) {
            removedIds.add(entry.id)
            bookDao.deleteById(entry.id)
        }

        val lastReadId = preferences.getLastReadBookId()
        if (lastReadId != null && lastReadId in removedIds) {
            preferences.setLastReadBookId(bookDao.getMostRecentBook()?.id)
        }
    }

    /**
     * Moves a book directly to [BookStatus.FINISHED] or resets it to [BookStatus.NEW]
     * ("Не розпочаті" / "Прочитані") from the Book Details sheet.
     */
    suspend fun moveBookToSection(book: BookEntity, targetStatus: BookStatus) =
        withContext(Dispatchers.IO) {
            when (targetStatus) {
                BookStatus.FINISHED -> {
                    val updated = book.markedAsFinished()
                    bookDao.updateReadingProgress(
                        bookId = updated.id,
                        chapterIndex = updated.currentChapterIndex,
                        currentPage = updated.currentPage,
                        totalPages = updated.totalPages,
                        status = updated.status,
                        timestamp = updated.lastReadTimestamp,
                        charOffset = updated.currentCharOffset,
                    )
                }

                BookStatus.NEW -> {
                    val allBooks = bookDao.getAllBooksOnce()
                    val matching = allBooks.filter {
                        it.id == book.id || BookDeduplicator.areSameBook(it, book)
                    }.ifEmpty { listOf(book) }
                    val resetIds = HashSet<Long>(matching.size)
                    for (entry in matching) {
                        resetIds.add(entry.id)
                        val reset = entry.resetToNotStarted()
                        bookDao.updateReadingProgress(
                            bookId = reset.id,
                            chapterIndex = reset.currentChapterIndex,
                            currentPage = reset.currentPage,
                            totalPages = reset.totalPages.coerceAtLeast(1),
                            status = reset.status,
                            timestamp = reset.lastReadTimestamp,
                            charOffset = BookEntity.NO_CHAR_OFFSET,
                        )
                    }
                    val lastReadId = preferences.getLastReadBookId()
                    if (lastReadId != null && lastReadId in resetIds) {
                        val fallback = bookDao.getMostRecentBook()
                            ?.takeIf { it.lastReadTimestamp > 0L }
                            ?.id
                        preferences.setLastReadBookId(fallback)
                    }
                }

                BookStatus.READING -> Unit
            }
        }

    /**
     * Recursively scans external storage (`Environment.getExternalStorageDirectory()`)
     * using [DeviceBookScanner]'s smart filter, passes discovered books through [BookDeduplicator],
     * and imports new unique books into Room without duplicating existing entries.
     */
    suspend fun scanEntireDevice(): FolderScanResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            val res = scanEntireDeviceLocked(markOnboarding = true)
            val pruned = pruneStaleBooksLocked(includeExternalScope = hasAllFilesStoragePermission())
            res.copy(prunedCount = pruned)
        }
    }

    private suspend fun scanEntireDeviceLocked(markOnboarding: Boolean): FolderScanResult {
        val rootDir = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Exception) {
            null
        } ?: return FolderScanResult(0, 0)

        val ignoredPaths = preferences.getIgnoredBookPaths()
        val discoveredFiles = DeviceBookScanner.collectBookFiles(
            rootDir = rootDir,
            ignoredPaths = ignoredPaths,
        )
        if (discoveredFiles.isEmpty()) {
            if (markOnboarding) preferences.markFolderOnboardingCompleted()
            return FolderScanResult(0, 0)
        }

        val existingBooks = bookDao.getAllBooksOnce()
        val existingByUri = existingBooks.associateBy { it.uriString }

        val currentLaunchCount = preferences.getAppLaunchCount()
        val candidateEntities = mutableListOf<BookEntity>()
        val candidateCovers = HashMap<String, Pair<ByteArray, String>>()
        val candidateDisplayNames = HashMap<String, String>()
        var skipped = 0

        for ((file, format) in discoveredFiles) {
            val fileUri = Uri.fromFile(file)
            val uriStr = fileUri.toString()
            val existing = existingByUri[uriStr]
            if (existing != null) {
                backfillExistingBookMetadataAndCover(
                    existing = existing,
                    uri = fileUri,
                    format = format,
                    displayName = file.name,
                )
                skipped++
                continue
            }

            val metadata = BookMetadataExtractor.extract(
                context = context,
                uri = fileUri,
                format = format,
                displayName = file.name,
            )
            metadata.coverBytes?.let { bytes ->
                candidateCovers[uriStr] = bytes to metadata.coverExtension
            }
            candidateDisplayNames[uriStr] = file.name
            candidateEntities.add(
                BookEntity(
                    id = 0L,
                    title = metadata.title,
                    author = metadata.author,
                    seriesName = metadata.seriesName,
                    seriesIndex = metadata.seriesIndex,
                    uriString = uriStr,
                    format = format,
                    coverPath = null,
                    description = metadata.description,
                    publishYear = metadata.publishYear,
                    genre = metadata.genre,
                    status = BookStatus.NEW,
                    currentChapterIndex = 0,
                    currentPage = 0,
                    totalPages = metadata.estimatedTotalPages.coerceAtLeast(1),
                    lastReadTimestamp = 0L,
                    addedAtLaunchCount = currentLaunchCount,
                ),
            )
        }

        if (candidateEntities.isEmpty()) {
            if (markOnboarding) preferences.markFolderOnboardingCompleted()
            return FolderScanResult(0, skipped)
        }

        val result = commitScannedCandidates(
            existingBooks = existingBooks,
            candidateEntities = candidateEntities,
            candidateCovers = candidateCovers,
            candidateDisplayNames = candidateDisplayNames,
            initialSkipped = skipped,
        )

        if (markOnboarding) {
            preferences.markFolderOnboardingCompleted()
        }

        return result
    }

    /**
     * Lazily backfills description, publishYear, and genre for already-imported FB2/EPUB books
     * when the user opens the Book Details preview card.
     */
    suspend fun ensureBookDetailsMetadata(book: BookEntity) = withContext(Dispatchers.IO) {
        if (book.format != BookFormat.FB2 && book.format != BookFormat.EPUB) return@withContext
        if (book.description != null || book.publishYear != null || book.genre != null) return@withContext
        if (!attemptedMetadataBackfillIds.add(book.id)) return@withContext

        try {
            val uri = Uri.parse(book.uriString)
            val displayName = BookMetadataExtractor.resolveDisplayName(context, uri)
            val metadata = BookMetadataExtractor.extract(
                context = context,
                uri = uri,
                format = book.format,
                displayName = displayName,
            )
            if (metadata.description != null || metadata.publishYear != null || metadata.genre != null) {
                bookDao.updateBookMetadataDetails(
                    bookId = book.id,
                    description = metadata.description,
                    publishYear = metadata.publishYear,
                    genre = metadata.genre,
                )
            }
        } catch (_: Exception) {
            // Keep existing book entry intact if file is temporarily inaccessible
        }
    }

    private suspend fun scanSingleFolderTree(treeUri: Uri): FolderScanResult {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return FolderScanResult(0, 0)
        val ignoredPaths = preferences.getIgnoredBookPaths()
        val currentLaunchCount = preferences.getAppLaunchCount()
        val existingBooks = bookDao.getAllBooksOnce()
        val existingByUri = existingBooks.associateBy { it.uriString }
        val candidateEntities = mutableListOf<BookEntity>()
        val candidateCovers = HashMap<String, Pair<ByteArray, String>>()
        val candidateDisplayNames = HashMap<String, String>()
        var skipped = 0

        suspend fun walk(dir: DocumentFile, depth: Int) {
            if (depth > MAX_SCAN_DEPTH) return
            val children = try {
                dir.listFiles()
            } catch (_: Exception) {
                emptyArray()
            }
            for (child in children) {
                val childName = child.name?.trim().orEmpty()
                if (childName.isEmpty() || childName.startsWith(".")) continue

                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    // Strict extension-only filter: strictly ignores .apk, .json, .xml, images, etc.
                    val format = BookMetadataExtractor.detectFormatByExtension(childName)
                    if (format != null) {
                        val uriStr = child.uri.toString()
                        if (DeviceBookScanner.isPathIgnored(uriStr, null, ignoredPaths)) {
                            skipped++
                            continue
                        }
                        val existing = existingByUri[uriStr]
                        if (existing != null) {
                            backfillExistingBookMetadataAndCover(
                                existing = existing,
                                uri = child.uri,
                                format = format,
                                displayName = childName,
                            )
                            skipped++
                        } else {
                            val metadata = BookMetadataExtractor.extract(
                                context = context,
                                uri = child.uri,
                                format = format,
                                displayName = childName,
                            )
                            metadata.coverBytes?.let { bytes ->
                                candidateCovers[uriStr] = bytes to metadata.coverExtension
                            }
                            candidateDisplayNames[uriStr] = childName
                            candidateEntities.add(
                                BookEntity(
                                    id = 0L,
                                    title = metadata.title,
                                    author = metadata.author,
                                    seriesName = metadata.seriesName,
                                    seriesIndex = metadata.seriesIndex,
                                    uriString = uriStr,
                                    format = format,
                                    coverPath = null,
                                    description = metadata.description,
                                    publishYear = metadata.publishYear,
                                    genre = metadata.genre,
                                    status = BookStatus.NEW,
                                    currentChapterIndex = 0,
                                    currentPage = 0,
                                    totalPages = metadata.estimatedTotalPages.coerceAtLeast(1),
                                    lastReadTimestamp = 0L,
                                    addedAtLaunchCount = currentLaunchCount,
                                ),
                            )
                        }
                    }
                }
            }
        }

        walk(rootDoc, 0)
        if (candidateEntities.isEmpty()) {
            return FolderScanResult(0, skipped)
        }

        return commitScannedCandidates(
            existingBooks = existingBooks,
            candidateEntities = candidateEntities,
            candidateCovers = candidateCovers,
            candidateDisplayNames = candidateDisplayNames,
            initialSkipped = skipped,
        )
    }

    /**
     * Backfills missing description/year/genre and cached cover for an existing scanned book
     * without ever modifying its reading progress, status, or timestamps.
     */
    private suspend fun backfillExistingBookMetadataAndCover(
        existing: BookEntity,
        uri: Uri,
        format: BookFormat,
        displayName: String,
    ) {
        val needsDetails = (format == BookFormat.FB2 || format == BookFormat.EPUB) &&
            existing.description == null &&
            existing.publishYear == null &&
            existing.genre == null
        val needsCover = existing.coverPath == null || !File(existing.coverPath).exists()
        if (!needsDetails && !needsCover) return

        val metadata = BookMetadataExtractor.extract(
            context = context,
            uri = uri,
            format = format,
            displayName = displayName,
        )
        if (needsDetails && (metadata.description != null ||
                metadata.publishYear != null ||
                metadata.genre != null)
        ) {
            bookDao.updateBookMetadataDetails(
                bookId = existing.id,
                description = metadata.description,
                publishYear = metadata.publishYear,
                genre = metadata.genre,
            )
        }
        if (needsCover) {
            metadata.coverBytes?.let { bytes ->
                val savedCover = saveCoverImage(existing.uriString, bytes, metadata.coverExtension)
                if (savedCover != null) {
                    bookDao.updateBookCoverPath(existing.id, savedCover)
                }
            }
        }
    }

    /**
     * Commits newly scanned book candidates into Room:
     * 1. Rebinds any existing book whose old URI is inaccessible (e.g. restored from a JSON backup
     *    before scanning the folder) to the live newly scanned URI & cover while preserving its
     *    local `id`, reading status, progress, `lastReadTimestamp`, and custom shelf memberships.
     * 2. Deduplicates remaining candidates against existing books via [BookDeduplicator] and inserts
     *    only genuinely new unique books.
     */
    private suspend fun commitScannedCandidates(
        existingBooks: List<BookEntity>,
        candidateEntities: List<BookEntity>,
        candidateCovers: Map<String, Pair<ByteArray, String>>,
        candidateDisplayNames: Map<String, String>,
        initialSkipped: Int,
    ): FolderScanResult {
        val updatedExistingBooks = existingBooks.toMutableList()
        val existingByUri = updatedExistingBooks.associateBy { it.uriString }.toMutableMap()
        val existingIds = updatedExistingBooks.mapTo(HashSet()) { it.id }

        val inaccessibleExisting = updatedExistingBooks
            .filter { checkBookFileExistence(it) != FileExistenceStatus.EXISTS }
            .toMutableList()
        val existingDisplayNames = if (inaccessibleExisting.isNotEmpty()) {
            buildOpaqueBookDisplayNameMap(inaccessibleExisting)
        } else {
            emptyMap()
        }

        val remainingCandidates = mutableListOf<BookEntity>()
        var skipped = initialSkipped

        for (candidate in candidateEntities) {
            if (inaccessibleExisting.isNotEmpty() && !existingByUri.containsKey(candidate.uriString)) {
                val rebindTarget = BackupRestorePlanner.findBestMatchingBookForScanRebind(
                    scannedUri = candidate.uriString,
                    scannedDisplayName = candidateDisplayNames[candidate.uriString],
                    scannedCandidate = candidate,
                    inaccessibleExistingBooks = inaccessibleExisting,
                    existingBookDisplayNames = existingDisplayNames,
                )
                if (rebindTarget != null) {
                    val coverPath = rebindTarget.coverPath?.takeIf { File(it).exists() }
                        ?: candidateCovers[candidate.uriString]?.let { (bytes, ext) ->
                            saveCoverImage(candidate.uriString, bytes, ext)
                        }
                    val rebound = rebindTarget.copy(
                        uriString = candidate.uriString,
                        format = candidate.format,
                        coverPath = coverPath,
                        seriesName = rebindTarget.seriesName ?: candidate.seriesName,
                        seriesIndex = rebindTarget.seriesIndex ?: candidate.seriesIndex,
                        description = rebindTarget.description ?: candidate.description,
                        publishYear = rebindTarget.publishYear ?: candidate.publishYear,
                        genre = rebindTarget.genre ?: candidate.genre,
                    )
                    bookDao.update(rebound)
                    inaccessibleExisting.removeAll { it.id == rebindTarget.id }
                    existingByUri.remove(rebindTarget.uriString)
                    existingByUri[rebound.uriString] = rebound
                    val idx = updatedExistingBooks.indexOfFirst { it.id == rebindTarget.id }
                    if (idx >= 0) updatedExistingBooks[idx] = rebound
                    skipped++
                    continue
                }
            }
            remainingCandidates.add(candidate)
        }

        if (remainingCandidates.isEmpty()) {
            return FolderScanResult(0, skipped)
        }

        val deduplicatedWinners = BookDeduplicator.deduplicate(updatedExistingBooks + remainingCandidates)
        var imported = 0
        for (winner in deduplicatedWinners) {
            if (winner.id != 0L && winner.id in existingIds) continue
            if (existingByUri.containsKey(winner.uriString)) {
                skipped++
                continue
            }
            val coverPath = candidateCovers[winner.uriString]?.let { (bytes, ext) ->
                saveCoverImage(winner.uriString, bytes, ext)
            }
            val inserted = bookDao.insert(winner.copy(coverPath = coverPath))
            if (inserted > 0L) imported++ else skipped++
        }
        return FolderScanResult(imported, skipped)
    }

    private fun copyToInternalStorage(uri: Uri, displayName: String, format: BookFormat): File? {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null
            val contentHash = sha256Short(bytes)
            val ext = when {
                displayName.lowercase().endsWith(".fb2.zip") -> "fb2.zip"
                else -> format.name.lowercase()
            }
            val safeName = displayName
                .substringBeforeLast('.')
                .replace(Regex("[^\\p{L}\\p{N}._-]+"), "_")
                .take(40)
                .ifBlank { "book" }
            val destFile = File(importedBooksDir, "${contentHash}_$safeName.$ext")
            if (!destFile.exists()) {
                FileOutputStream(destFile).use { it.write(bytes) }
            }
            destFile
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCoverImage(key: String, bytes: ByteArray, extension: String): String? {
        return try {
            val hash = sha256Short(key.toByteArray(Charsets.UTF_8))
            val outFile = File(coversDir, "cover_$hash.$extension")
            FileOutputStream(outFile).use { it.write(bytes) }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256Short(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_SCAN_DEPTH = 8
        private const val MAX_PAGINATION_CACHE = 6
    }
}

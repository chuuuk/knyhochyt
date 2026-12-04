package ua.knyhochyt.reader.ui.state

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.knyhochyt.reader.BuildConfig
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.content.BookDocument
import ua.knyhochyt.reader.data.update.AppUpdater
import ua.knyhochyt.reader.data.update.GitHubReleaseInfo
import ua.knyhochyt.reader.data.update.UpdateCheckResult
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.pagination.BookPaginator
import ua.knyhochyt.reader.data.pagination.PaginatedBook
import ua.knyhochyt.reader.data.pagination.PaginationCacheKey
import ua.knyhochyt.reader.data.pagination.PaginationConfig
import ua.knyhochyt.reader.data.pagination.ParagraphLineMeasurer
import ua.knyhochyt.reader.data.pagination.ReaderPositionResolver
import ua.knyhochyt.reader.data.pagination.SavedReadingPosition
import ua.knyhochyt.reader.data.repository.BookDeduplicator
import ua.knyhochyt.reader.data.repository.BookRepository
import ua.knyhochyt.reader.data.repository.DefaultLibraryTab
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import ua.knyhochyt.reader.data.repository.LibraryShelfTab
import ua.knyhochyt.reader.data.search.BookSearchEngine
import ua.knyhochyt.reader.data.search.BookSearchResult
import ua.knyhochyt.reader.ui.settings.SettingsDraft
import kotlin.math.abs

enum class AppScreen {
    READER,
    LIBRARY,
    SEARCH,
    SETTINGS,
}

data class ViewportMetrics(
    val widthDp: Float = 0f,
    val heightDp: Float = 0f,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
)

data class ToastNotice(
    @param:StringRes val messageRes: Int,
    val argString: String? = null,
    val argInt: Int? = null,
    val argInt2: Int? = null,
    val durationMs: Long = 2_600L,
)

enum class UpdateCheckStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
}

data class AppUpdateUiState(
    val status: UpdateCheckStatus = UpdateCheckStatus.IDLE,
    val availableRelease: GitHubReleaseInfo? = null,
    val showUpdateDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadError: Boolean = false,
)

data class ReaderUiState(
    val initialized: Boolean = false,
    val screen: AppScreen = AppScreen.LIBRARY,
    val activeBookId: Long? = null,
    val isLoadingBook: Boolean = false,
    val isPositionRestored: Boolean = false,
    val currentPage: Int? = null,
    val paginatedBook: PaginatedBook? = null,
    val returnPage: Int? = null,
    val bookSearchQuery: String = "",
    val bookSearchResults: List<BookSearchResult> = emptyList(),
    val bookSearchSuggestions: List<String> = emptyList(),
    val selectedTabKey: String = DefaultLibraryTab.READING.key,
    val librarySearchOpen: Boolean = false,
    val librarySearchQuery: String = "",
    val isScanning: Boolean = false,
    val isScanningDevice: Boolean = false,
    val isBackupBusy: Boolean = false,
    val backupRestoreVersion: Int = 0,
    val updateState: AppUpdateUiState = AppUpdateUiState(),
    val toastNotice: ToastNotice? = null,
    val appSettings: AppSettingsState = AppSettingsState(),
    val appLaunchCount: Int = 0,
)

/**
 * Only layout-affecting fields live here so changing Theme or Warm Filter never
 * invalidates the pagination cache or triggers re-pagination.
 */
private data class LayoutKey(
    val fontFamily: ReaderFontFamily,
    val fontSizeSp: Int,
    val lineHeightMultiplier: Float,
    val sideMarginDp: Int,
    val isLandscape: Boolean,
)

class MainViewModel(
    private val repository: BookRepository,
    private val preferences: AppPreferences,
) : ViewModel() {

    val books: StateFlow<List<BookEntity>> = repository.observeAllBooks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    /**
     * Deduplicated library book list enforced at ViewModel level so no import path
     * (folder scan, full-device scan, or manual single-file add) can display duplicates.
     */
    val libraryBooks: StateFlow<List<BookEntity>> = books
        .map { BookDeduplicator.deduplicate(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val readerStyle: StateFlow<GlobalReaderStyleEntity> = repository.observeGlobalStyle()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GlobalReaderStyleEntity(),
        )

    val customTabs: StateFlow<List<CustomTabEntity>> = repository.observeCustomTabs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val customTabMemberships: StateFlow<List<BookCustomTabCrossRef>> =
        repository.observeAllCustomTabMemberships()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList(),
            )

    val libraryTabs: StateFlow<List<LibraryShelfTab>> = customTabs
        .map { LibraryShelfManager.buildOrderedTabs(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryShelfManager.buildOrderedTabs(emptyList()),
        )

    private val _uiState = MutableStateFlow(
        ReaderUiState(
            appSettings = preferences.loadAppSettings(),
            appLaunchCount = preferences.getAppLaunchCount(),
        ),
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val hasNonDefaultSavedSettings: StateFlow<Boolean> = combine(
        readerStyle,
        uiState.map { it.appSettings }.distinctUntilChanged(),
    ) { savedStyle, savedAppSettings ->
        SettingsDraft.hasNonDefaultSavedSettings(
            savedStyle = savedStyle,
            savedAppSettings = savedAppSettings,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsDraft.hasNonDefaultSavedSettings(
            savedStyle = GlobalReaderStyleEntity(),
            savedAppSettings = preferences.loadAppSettings(),
        ),
    )

    private val activeDocumentState = MutableStateFlow<Pair<Long, BookDocument>?>(null)
    private val viewportState = MutableStateFlow(ViewportMetrics())
    // Wait for the real Compose TextMeasurer on Android so we never paginate/anchor with fallback widths
    private val measurerState = MutableStateFlow<ParagraphLineMeasurer?>(null)

    private var anchorBookId: Long? = null
    private var anchorCharOffset: Int? = null
    private var anchorChapterIndex: Int? = null
    private var lastPaginatedBookId: Long? = null
    private var activeCacheKey: PaginationCacheKey? = null
    private var returnPillTimerJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureDefaultStyle()
            val lastBookId = repository.getLastReadBookId()
            val loadedSettings = preferences.loadAppSettings()
            // Strict Launch Flow: if lastReadBookId exists, open Reader directly at saved position.
            _uiState.update {
                it.copy(
                    initialized = true,
                    activeBookId = lastBookId,
                    screen = if (lastBookId != null) AppScreen.READER else AppScreen.LIBRARY,
                    appSettings = loadedSettings,
                )
            }
            if (lastBookId != null) {
                loadActiveBookDocument(lastBookId)
            }

            // Silent, non-blocking background auto-scan on app launch if a folder or all-files access exists
            launch {
                val scanResult = repository.performSilentBackgroundScan()
                if (scanResult.prunedCount > 0) {
                    reconcileActiveBookAfterPrune()
                }
                if (scanResult.importedCount > 0) {
                    maybeAutoSwitchToNotStarted(scanResult.importedCount)
                }
            }

            // Silent background OTA update check on app launch (fails silently when offline)
            launch {
                checkForUpdatesInternal(manual = false)
            }
        }

        // Observe document + layout settings + viewport + Compose TextMeasurer with LRU cache & progressive pagination
        viewModelScope.launch {
            val layoutFlow = readerStyle
                .map {
                    LayoutKey(
                        fontFamily = it.fontFamily,
                        fontSizeSp = it.fontSizeSp,
                        lineHeightMultiplier = it.lineHeightMultiplier,
                        sideMarginDp = it.sideMarginDp,
                        isLandscape = it.isLandscape,
                    )
                }
                .distinctUntilChanged()

            combine(
                activeDocumentState,
                layoutFlow,
                viewportState,
                measurerState,
            ) { docPair, layoutKey, viewport, measurer ->
                PaginationInputs(docPair, layoutKey, viewport, measurer)
            }.collectLatest { inputs ->
                val docPair = inputs.docPair ?: return@collectLatest
                val (bookId, document) = docPair
                val book = books.value.firstOrNull { it.id == bookId } ?: return@collectLatest

                if (book.format == BookFormat.PDF) {
                    val paginatedPdf = BookPaginator.paginatePdf(
                        bookTitle = book.title,
                        totalPages = book.totalPages.coerceAtLeast(1),
                    )
                    applyPaginatedResult(book, paginatedPdf, cacheKey = null)
                    return@collectLatest
                }

                if (inputs.viewport.widthDp < 120f || inputs.viewport.heightDp < 120f) {
                    return@collectLatest
                }
                val measurer = inputs.measurer ?: return@collectLatest

                val cacheKey = PaginationCacheKey(
                    bookId = bookId,
                    styleHash = inputs.layoutKey.hashCode(),
                    viewportWidthPx = inputs.viewport.widthPx,
                    viewportHeightPx = inputs.viewport.heightPx,
                )

                // Instant Resume guard: if already displaying exact completed cacheKey, skip all work
                val currentPaginated = _uiState.value.paginatedBook
                if (activeCacheKey == cacheKey &&
                    currentPaginated != null &&
                    currentPaginated.isComplete &&
                    _uiState.value.isPositionRestored
                ) {
                    if (_uiState.value.isLoadingBook) {
                        _uiState.update { it.copy(isLoadingBook = false) }
                    }
                    return@collectLatest
                }

                // 1. Check in-memory LRU pagination cache first -> instant display without re-measuring
                repository.getCachedPagination(cacheKey)?.let { cached ->
                    activeCacheKey = cacheKey
                    applyPaginatedResult(book, cached, cacheKey = cacheKey)
                    return@collectLatest
                }

                val config = PaginationConfig(
                    viewportWidthDp = inputs.viewport.widthDp,
                    viewportHeightDp = inputs.viewport.heightDp,
                    fontFamily = inputs.layoutKey.fontFamily,
                    fontSizeSp = inputs.layoutKey.fontSizeSp,
                    lineHeightMultiplier = inputs.layoutKey.lineHeightMultiplier,
                    sideMarginDp = inputs.layoutKey.sideMarginDp,
                    isLandscape = inputs.layoutKey.isLandscape,
                )

                // 2. Progressive pagination: active chapter + adjacent chapters immediately, rest in background
                val complete = withContext(Dispatchers.Default) {
                    BookPaginator.paginateProgressive(
                        document = document,
                        config = config,
                        priorityChapterIndex = book.currentChapterIndex,
                        measurer = measurer,
                        onPartialReady = { partial ->
                            applyPaginatedResult(book, partial, cacheKey = null)
                        },
                    )
                }

                repository.putCachedPagination(cacheKey, complete)
                activeCacheKey = cacheKey
                applyPaginatedResult(book, complete, cacheKey = cacheKey)
            }
        }
    }

    private data class PaginationInputs(
        val docPair: Pair<Long, BookDocument>?,
        val layoutKey: LayoutKey,
        val viewport: ViewportMetrics,
        val measurer: ParagraphLineMeasurer?,
    )

    private suspend fun applyPaginatedResult(
        book: BookEntity,
        paginated: PaginatedBook,
        cacheKey: PaginationCacheKey?,
    ) {
        // Compute search suggestions BEFORE resolving & committing the visible page so there is
        // zero suspension gap between reading anchorCharOffset and atomically updating uiState.
        val suggestions = if (paginated.isComplete && book.format != BookFormat.PDF) {
            withContext(Dispatchers.Default) {
                BookSearchEngine.extractSuggestions(paginated)
            }
        } else {
            _uiState.value.bookSearchSuggestions
        }

        val latestBook = books.value.firstOrNull { it.id == book.id } ?: book
        val isSameBookRestored =
            lastPaginatedBookId == latestBook.id &&
                anchorBookId == latestBook.id &&
                anchorCharOffset != null

        val resolved = ReaderPositionResolver.resolveForPagination(
            saved = SavedReadingPosition(
                chapterIndex = latestBook.currentChapterIndex,
                globalPage = latestBook.currentPage,
                totalPages = latestBook.totalPages,
                charOffset = latestBook.currentCharOffset,
            ),
            paginated = paginated,
            inMemoryAnchorCharOffset = if (isSameBookRestored) anchorCharOffset else null,
            inMemoryAnchorChapterIndex = if (isSameBookRestored) anchorChapterIndex else null,
        )

        if (resolved.isPositionRestored) {
            lastPaginatedBookId = latestBook.id
            anchorBookId = latestBook.id
            anchorCharOffset = resolved.startCharOffset
            anchorChapterIndex = resolved.chapterIndex
        }
        if (cacheKey != null) activeCacheKey = cacheKey

        _uiState.update { state ->
            if (state.activeBookId != latestBook.id) {
                state
            } else {
                state.copy(
                    isLoadingBook = false,
                    isPositionRestored = resolved.isPositionRestored,
                    currentPage = resolved.targetPage,
                    paginatedBook = paginated,
                    bookSearchSuggestions = suggestions,
                )
            }
        }

        if (resolved.shouldPersistToDb) {
            repository.updateReadingProgress(
                bookId = latestBook.id,
                chapterIndex = resolved.chapterIndex,
                currentPage = resolved.targetPage,
                totalPages = paginated.totalPages,
                charOffset = resolved.startCharOffset,
            )
        }

        val currentQuery = _uiState.value.bookSearchQuery
        if (paginated.isComplete && currentQuery.isNotBlank() && _uiState.value.screen == AppScreen.SEARCH) {
            runSearch(paginated, currentQuery)
        }
    }

    fun updateViewportSize(widthDp: Float, heightDp: Float, widthPx: Int, heightPx: Int) {
        if (widthDp < 120f || heightDp < 120f || widthPx <= 0 || heightPx <= 0) return
        val current = viewportState.value
        if (abs(current.widthPx - widthPx) >= 2 || abs(current.heightPx - heightPx) >= 2) {
            viewportState.value = ViewportMetrics(
                widthDp = widthDp,
                heightDp = heightDp,
                widthPx = widthPx,
                heightPx = heightPx,
            )
        }
    }

    fun updateLineMeasurer(measurer: ParagraphLineMeasurer) {
        if (measurerState.value !== measurer) {
            measurerState.value = measurer
        }
    }

    fun openBook(bookId: Long) {
        // Instant reopen if this book is already active, paginated, and restored in memory
        if (_uiState.value.activeBookId == bookId &&
            activeDocumentState.value?.first == bookId &&
            _uiState.value.paginatedBook != null &&
            _uiState.value.isPositionRestored
        ) {
            _uiState.update { it.copy(screen = AppScreen.READER) }
            return
        }

        viewModelScope.launch {
            repository.markBookOpened(bookId)
            clearReturnPill()
            anchorBookId = null
            anchorCharOffset = null
            anchorChapterIndex = null
            lastPaginatedBookId = null
            activeCacheKey = null
            _uiState.update {
                it.copy(
                    activeBookId = bookId,
                    screen = AppScreen.READER,
                    isLoadingBook = true,
                    isPositionRestored = false,
                    currentPage = null,
                    paginatedBook = null,
                    bookSearchQuery = "",
                    bookSearchResults = emptyList(),
                    bookSearchSuggestions = emptyList(),
                )
            }
            loadActiveBookDocument(bookId)
        }
    }

    fun navigateToLibrary() {
        flushReadingProgressNow()
        clearReturnPill()
        _uiState.update { it.copy(screen = AppScreen.LIBRARY) }
    }

    fun navigateToSettings() {
        _uiState.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun navigateToReader() {
        val readingBooks = books.value.filter { it.status == BookStatus.READING }
        val id = _uiState.value.activeBookId?.takeIf { activeId -> readingBooks.any { it.id == activeId } }
            ?: readingBooks.maxByOrNull { it.lastReadTimestamp }?.id
            ?: return
        val needsReload = activeDocumentState.value?.first != id || _uiState.value.paginatedBook == null
        if (needsReload) {
            anchorBookId = null
            anchorCharOffset = null
            anchorChapterIndex = null
            lastPaginatedBookId = null
            activeCacheKey = null
        }
        _uiState.update {
            it.copy(
                activeBookId = id,
                screen = AppScreen.READER,
                isLoadingBook = needsReload || it.isLoadingBook,
                isPositionRestored = if (needsReload) false else it.isPositionRestored,
                currentPage = if (needsReload) null else it.currentPage,
                paginatedBook = if (needsReload) null else it.paginatedBook,
            )
        }
        if (needsReload) {
            loadActiveBookDocument(id)
        }
    }

    fun navigateToSearch() {
        _uiState.update { it.copy(screen = AppScreen.SEARCH) }
    }

    fun selectLibraryTab(tabKey: String) {
        _uiState.update { it.copy(selectedTabKey = tabKey) }
    }

    fun createCustomTab(name: String, selectAfterCreate: Boolean = true) {
        viewModelScope.launch {
            val created = repository.createCustomTab(name)
            if (created != null) {
                if (selectAfterCreate) {
                    _uiState.update { it.copy(selectedTabKey = LibraryShelfTab.customTabKey(created.id)) }
                }
                showToast(ToastNotice(R.string.toast_tab_created_fmt, argString = created.name))
            } else if (LibraryShelfManager.sanitizeTabName(name).isNotEmpty()) {
                showToast(ToastNotice(R.string.custom_tab_exists_error))
            }
        }
    }

    fun createCustomTabAndAddBook(bookId: Long, name: String) {
        viewModelScope.launch {
            val created = repository.createCustomTab(name)
            if (created != null) {
                repository.addBookToCustomTab(bookId = bookId, tabId = created.id)
                showToast(ToastNotice(R.string.toast_added_to_tab_fmt, argString = created.name))
            } else if (LibraryShelfManager.sanitizeTabName(name).isNotEmpty()) {
                showToast(ToastNotice(R.string.custom_tab_exists_error))
            }
        }
    }

    fun renameCustomTab(tabId: Long, newName: String) {
        viewModelScope.launch {
            val renamed = repository.renameCustomTab(tabId, newName)
            if (renamed != null) {
                showToast(ToastNotice(R.string.toast_tab_renamed_fmt, argString = renamed))
            } else if (LibraryShelfManager.sanitizeTabName(newName).isNotEmpty()) {
                showToast(ToastNotice(R.string.custom_tab_exists_error))
            }
        }
    }

    fun deleteCustomTab(tabId: Long, tabName: String) {
        viewModelScope.launch {
            val deletedKey = LibraryShelfTab.customTabKey(tabId)
            repository.deleteCustomTab(tabId)
            _uiState.update { state ->
                if (state.selectedTabKey == deletedKey) {
                    state.copy(selectedTabKey = DefaultLibraryTab.READING.key)
                } else {
                    state
                }
            }
            showToast(ToastNotice(R.string.toast_tab_deleted_fmt, argString = tabName))
        }
    }

    fun toggleBookInCustomTab(bookId: Long, tabId: Long, tabName: String) {
        viewModelScope.launch {
            val added = repository.toggleBookInCustomTab(bookId = bookId, tabId = tabId)
            val res = if (added) R.string.toast_added_to_tab_fmt else R.string.toast_removed_from_tab_fmt
            showToast(ToastNotice(res, argString = tabName))
        }
    }

    fun toggleLibrarySearch() {
        _uiState.update { current ->
            val nextOpen = !current.librarySearchOpen
            current.copy(
                librarySearchOpen = nextOpen,
                librarySearchQuery = if (nextOpen) current.librarySearchQuery else "",
            )
        }
    }

    fun updateLibrarySearchQuery(query: String) {
        _uiState.update { it.copy(librarySearchQuery = query) }
    }

    fun goToPage(
        book: BookEntity,
        targetPage: Int,
        recordReturnJump: Boolean = false,
        originPage: Int = (_uiState.value.currentPage ?: book.currentPage).coerceAtLeast(1),
    ) {
        val state = _uiState.value
        val paginated = state.paginatedBook
        val totalPages = (paginated?.totalPages ?: book.totalPages).coerceAtLeast(1)
        val clampedPage = targetPage.coerceIn(1, totalPages)

        // Never overwrite Room while the book is still loading or before exact position restoration completes
        if (!ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = state.isPositionRestored,
                paginatedBook = paginated,
                activeBookId = state.activeBookId,
                targetBookId = book.id,
                targetPage = clampedPage,
            )
        ) {
            return
        }

        val pageObj = paginated!!.pageAt(clampedPage) ?: return
        val chapterIndex = pageObj.chapterIndex
        val startOffset = pageObj.startCharOffset.coerceAtLeast(0)

        lastPaginatedBookId = book.id
        anchorBookId = book.id
        anchorCharOffset = startOffset
        anchorChapterIndex = chapterIndex

        _uiState.update { current ->
            if (current.activeBookId == book.id) {
                current.copy(currentPage = clampedPage)
            } else {
                current
            }
        }

        if (recordReturnJump && clampedPage != originPage) {
            scheduleReturnPill(originPage.coerceIn(1, totalPages))
        }

        viewModelScope.launch {
            repository.updateReadingProgress(
                bookId = book.id,
                chapterIndex = chapterIndex,
                currentPage = clampedPage,
                totalPages = if (paginated.isComplete) paginated.totalPages else maxOf(book.totalPages, paginated.totalPages),
                charOffset = startOffset,
            )
        }
    }

    /**
     * Immediately flushes the current visible page's exact startCharOffset and chapter/page to Room
     * on ON_PAUSE / ON_STOP (e.g. when the user swipes the app away from Recents).
     * Strictly guarded by [ReaderPositionResolver.shouldAllowProgressSave] so an uninitialized or
     * still-loading reader can never overwrite saved progress with page 0/1.
     */
    fun flushReadingProgressNow() {
        val state = _uiState.value
        if (state.screen != AppScreen.READER && state.screen != AppScreen.SEARCH) return
        val bookId = state.activeBookId ?: return
        val paginated = state.paginatedBook ?: return
        val currentPage = state.currentPage ?: return
        if (!ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = state.isPositionRestored,
                paginatedBook = paginated,
                activeBookId = bookId,
                targetBookId = bookId,
                targetPage = currentPage,
            )
        ) {
            return
        }
        val pageObj = paginated.pageAt(currentPage) ?: return
        val latestBook = books.value.firstOrNull { it.id == bookId } ?: return
        val startOffset = pageObj.startCharOffset.coerceAtLeast(0)
        val chapterIndex = pageObj.chapterIndex
        val persistedTotalPages = if (paginated.isComplete) paginated.totalPages else latestBook.totalPages.coerceAtLeast(1)
        val persistedGlobalPage = if (paginated.isComplete) currentPage else latestBook.currentPage.coerceAtLeast(1)

        // Skip redundant DB write if Room already holds the exact same position
        if (latestBook.currentCharOffset == startOffset &&
            latestBook.currentChapterIndex == chapterIndex &&
            latestBook.currentPage == persistedGlobalPage &&
            latestBook.totalPages == persistedTotalPages
        ) {
            return
        }

        viewModelScope.launch {
            repository.updateReadingProgress(
                bookId = bookId,
                chapterIndex = chapterIndex,
                currentPage = persistedGlobalPage,
                totalPages = persistedTotalPages,
                charOffset = startOffset,
            )
        }
    }

    fun handleVolumeKeyStep(deltaPages: Int): Boolean {
        val state = _uiState.value
        if (state.screen != AppScreen.READER || !state.appSettings.volumeButtonsTurnPage) {
            return false
        }
        if (!state.isPositionRestored || state.paginatedBook == null) {
            return true
        }
        val activeBook = books.value.firstOrNull { it.id == state.activeBookId } ?: return false
        val totalPages = state.paginatedBook.totalPages.coerceAtLeast(1)
        val current = (state.currentPage ?: activeBook.currentPage).coerceIn(1, totalPages)
        val next = (current + deltaPages).coerceIn(1, totalPages)
        if (next != current) {
            goToPage(activeBook, next, recordReturnJump = false, originPage = current)
        }
        return true
    }

    fun executeReturnJump(book: BookEntity) {
        val backTarget = _uiState.value.returnPage ?: return
        clearReturnPill()
        goToPage(book = book, targetPage = backTarget, recordReturnJump = false)
    }

    fun dismissReturnPill() {
        clearReturnPill()
    }

    fun updateBookSearchQuery(query: String) {
        _uiState.update { it.copy(bookSearchQuery = query) }
        val paginated = _uiState.value.paginatedBook
        if (paginated == null || query.trim().length < 2) {
            searchJob?.cancel()
            _uiState.update { it.copy(bookSearchResults = emptyList()) }
            return
        }
        runSearch(paginated, query)
    }

    fun jumpToSearchResult(book: BookEntity, result: BookSearchResult) {
        val originPage = book.currentPage.coerceAtLeast(1)
        goToPage(
            book = book,
            targetPage = result.globalPageNumber,
            recordReturnJump = true,
            originPage = originPage,
        )
        _uiState.update { it.copy(screen = AppScreen.READER) }
    }

    private fun runSearch(paginated: PaginatedBook, query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val matches = withContext(Dispatchers.Default) {
                BookSearchEngine.search(paginated, query)
            }
            _uiState.update { state ->
                if (state.bookSearchQuery == query) state.copy(bookSearchResults = matches) else state
            }
        }
    }

    private fun scheduleReturnPill(originPage: Int) {
        returnPillTimerJob?.cancel()
        _uiState.update { it.copy(returnPage = originPage) }
        returnPillTimerJob = viewModelScope.launch {
            delay(RETURN_PILL_TIMEOUT_MS)
            _uiState.update { current ->
                if (current.returnPage == originPage) current.copy(returnPage = null) else current
            }
        }
    }

    private fun clearReturnPill() {
        returnPillTimerJob?.cancel()
        returnPillTimerJob = null
        _uiState.update { it.copy(returnPage = null) }
    }

    fun importSingleDocument(uri: Uri, openImmediately: Boolean = false) {
        // Dismiss first-launch onboarding modal immediately upon file selection before IO completes
        if (!_uiState.value.appSettings.folderOnboardingCompleted) {
            preferences.markFolderOnboardingCompleted()
            _uiState.update { it.copy(appSettings = preferences.loadAppSettings()) }
        }
        viewModelScope.launch {
            val imported = repository.importBookUri(uri, isExternalIntent = openImmediately)
            if (imported != null) {
                _uiState.update { it.copy(appSettings = preferences.loadAppSettings()) }
                if (openImmediately) {
                    openBook(imported.id)
                } else {
                    maybeAutoSwitchToNotStarted(importedCount = 1)
                    showToast(ToastNotice(R.string.toast_book_added_fmt, argString = imported.title))
                }
            } else {
                showToast(ToastNotice(R.string.toast_unsupported_format))
            }
        }
    }

    fun setAndScanPrimaryFolder(treeUri: Uri) {
        if (_uiState.value.isScanning) return
        // Dismiss first-launch onboarding modal immediately upon folder selection before scan finishes
        preferences.setPrimaryFolderUri(treeUri.toString())
        _uiState.update {
            it.copy(
                isScanning = true,
                appSettings = preferences.loadAppSettings(),
            )
        }
        viewModelScope.launch {
            val result = repository.setAndScanPrimaryFolder(treeUri)
            _uiState.update {
                it.copy(
                    isScanning = false,
                    appSettings = preferences.loadAppSettings(),
                )
            }
            if (result.importedCount > 0) {
                maybeAutoSwitchToNotStarted(result.importedCount)
            }
            val notice = if (result.importedCount > 0) {
                ToastNotice(R.string.toast_scan_added_fmt, argInt = result.importedCount)
            } else {
                ToastNotice(R.string.toast_scan_up_to_date)
            }
            showToast(notice)
        }
    }

    fun rescanSavedFolders() {
        if (_uiState.value.isScanning || _uiState.value.isScanningDevice) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val result = repository.rescanPersistedFolders()
            if (result.prunedCount > 0) {
                reconcileActiveBookAfterPrune()
            }
            _uiState.update { it.copy(isScanning = false) }
            if (result.importedCount > 0) {
                maybeAutoSwitchToNotStarted(result.importedCount)
            }
            val notice = when {
                result.importedCount > 0 -> ToastNotice(R.string.toast_rescan_added_fmt, argInt = result.importedCount)
                result.prunedCount > 0 -> ToastNotice(R.string.toast_rescan_pruned_fmt, argInt = result.prunedCount)
                else -> ToastNotice(R.string.toast_rescan_none)
            }
            showToast(notice)
        }
    }

    fun scanEntireDevice() {
        if (_uiState.value.isScanning || _uiState.value.isScanningDevice) return
        // Dismiss onboarding modal immediately once full-device scan starts
        if (!_uiState.value.appSettings.folderOnboardingCompleted) {
            preferences.markFolderOnboardingCompleted()
        }
        _uiState.update {
            it.copy(
                isScanningDevice = true,
                appSettings = preferences.loadAppSettings(),
            )
        }
        viewModelScope.launch {
            val result = repository.scanEntireDevice()
            if (result.prunedCount > 0) {
                reconcileActiveBookAfterPrune()
            }
            _uiState.update {
                it.copy(
                    isScanningDevice = false,
                    appSettings = preferences.loadAppSettings(),
                )
            }
            if (result.importedCount > 0) {
                maybeAutoSwitchToNotStarted(result.importedCount)
            }
            val notice = when {
                result.importedCount > 0 -> ToastNotice(
                    R.string.toast_device_scan_added_fmt,
                    argInt = result.importedCount,
                )

                result.prunedCount > 0 -> ToastNotice(
                    R.string.toast_rescan_pruned_fmt,
                    argInt = result.prunedCount,
                )

                else -> ToastNotice(R.string.toast_device_scan_none)
            }
            showToast(notice)
        }
    }

    fun setAutoAddBooksOnLaunch(enabled: Boolean) {
        preferences.setAutoAddBooksOnLaunch(enabled)
        _uiState.update { it.copy(appSettings = preferences.loadAppSettings()) }
    }

    private suspend fun reconcileActiveBookAfterPrune() {
        val activeId = _uiState.value.activeBookId ?: return
        if (!repository.bookExistsInDb(activeId)) {
            val nextActiveId = repository.getLastReadBookId()
            activeDocumentState.value = null
            activeCacheKey = null
            anchorBookId = null
            anchorCharOffset = null
            anchorChapterIndex = null
            lastPaginatedBookId = null
            _uiState.update {
                it.copy(
                    activeBookId = nextActiveId,
                    isPositionRestored = false,
                    currentPage = null,
                    paginatedBook = null,
                )
            }
        }
    }

    private suspend fun maybeAutoSwitchToNotStarted(importedCount: Int) {
        if (importedCount <= 0) return
        val hasReadingBooks = repository.hasAnyReadingBooks()
        if (!hasReadingBooks && _uiState.value.selectedTabKey == DefaultLibraryTab.READING.key) {
            _uiState.update { it.copy(selectedTabKey = DefaultLibraryTab.NEW.key) }
        }
    }

    fun notifyStoragePermissionNeeded() {
        showToast(ToastNotice(R.string.toast_storage_permission_needed))
    }

    fun skipFolderOnboarding() {
        preferences.markFolderOnboardingCompleted()
        _uiState.update { it.copy(appSettings = preferences.loadAppSettings()) }
    }

    /**
     * Atomically commits draft changes from AppSettingsScreen into Room + AppPreferences.
     */
    fun saveDraftSettings(
        style: GlobalReaderStyleEntity,
        appSettings: AppSettingsState,
    ) {
        viewModelScope.launch {
            repository.saveFullSettings(style, appSettings)
            _uiState.update { it.copy(appSettings = preferences.loadAppSettings()) }
        }
    }

    // ---- Direct Reader Settings Sheet updates persisted to Room ----

    fun setTheme(themeId: String) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(themeId = themeId) }
        }
    }

    fun setWarmFilter(percent: Int) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(warmFilterPercent = percent.coerceIn(0, 100)) }
        }
    }

    fun setFontFamily(fontFamily: ReaderFontFamily) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(fontFamily = fontFamily) }
        }
    }

    fun setFontSize(fontSizeSp: Int) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(fontSizeSp = fontSizeSp.coerceIn(11, 32)) }
        }
    }

    fun setLineHeight(multiplier: Float) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(lineHeightMultiplier = multiplier.coerceIn(1.30f, 2.00f)) }
        }
    }

    fun setSideMargin(marginDp: Int) {
        viewModelScope.launch {
            // Refined margin range (12..36dp), independent of 24dp gesture dead-zones
            repository.updateStyle { it.copy(sideMarginDp = marginDp.coerceIn(12, 36)) }
        }
    }

    fun setLandscape(isLandscape: Boolean) {
        viewModelScope.launch {
            repository.updateStyle { it.copy(isLandscape = isLandscape) }
        }
    }

    fun ensureBookDetailsMetadata(book: BookEntity) {
        viewModelScope.launch {
            repository.ensureBookDetailsMetadata(book)
        }
    }

    fun removeBookFromLibrary(book: BookEntity) {
        viewModelScope.launch {
            repository.removeBookFromLibrary(book)
            if (_uiState.value.activeBookId == book.id) {
                val nextActiveId = repository.getLastReadBookId()
                activeDocumentState.value = null
                activeCacheKey = null
                anchorBookId = null
                anchorCharOffset = null
                anchorChapterIndex = null
                lastPaginatedBookId = null
                _uiState.update {
                    it.copy(
                        activeBookId = nextActiveId,
                        isPositionRestored = false,
                        currentPage = null,
                        paginatedBook = null,
                    )
                }
            }
            showToast(ToastNotice(R.string.toast_book_removed))
        }
    }

    fun moveBookToSection(book: BookEntity, targetStatus: BookStatus) {
        if (book.status == targetStatus) return
        viewModelScope.launch {
            repository.moveBookToSection(book, targetStatus)
            if (targetStatus == BookStatus.NEW && _uiState.value.activeBookId == book.id) {
                val nextActiveId = repository.getLastReadBookId()
                activeDocumentState.value = null
                activeCacheKey = null
                anchorBookId = null
                anchorCharOffset = null
                anchorChapterIndex = null
                lastPaginatedBookId = null
                _uiState.update {
                    it.copy(
                        activeBookId = nextActiveId,
                        isPositionRestored = false,
                        currentPage = null,
                        paginatedBook = null,
                    )
                }
            }
            val toastRes = when (targetStatus) {
                BookStatus.FINISHED -> R.string.toast_moved_to_finished
                BookStatus.NEW -> R.string.toast_moved_to_not_started
                BookStatus.READING -> return@launch
            }
            showToast(ToastNotice(toastRes))
        }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch {
            val (_, defaultAppSettings) = repository.resetSettingsToDefaults()
            _uiState.update { it.copy(appSettings = defaultAppSettings) }
            showToast(ToastNotice(R.string.toast_settings_reset))
        }
    }

    // ---- Local JSON Backup & Restore ----

    fun exportBackupToUri(uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true) }
            val result = repository.exportBackupToUri(
                uri = uri,
                appVersionName = BuildConfig.VERSION_NAME,
            )
            _uiState.update { it.copy(isBackupBusy = false) }
            if (result.isSuccess) {
                val summary = result.getOrNull()
                val notice = if (summary != null) {
                    ToastNotice(
                        messageRes = R.string.toast_backup_exported_details_fmt,
                        argInt = summary.totalBooksCount,
                        argInt2 = summary.readingBooksCount,
                        durationMs = 4_000L,
                    )
                } else {
                    ToastNotice(R.string.toast_backup_exported)
                }
                showToast(notice)
            } else {
                showToast(ToastNotice(R.string.toast_backup_export_failed))
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true) }
            val result = repository.importBackupFromUri(uri)
            val refreshedSettings = preferences.loadAppSettings()
            val refreshedLastBookId = repository.getLastReadBookId()
            val hasReadingBooks = repository.hasAnyReadingBooks()
            if (result.isSuccess) {
                // Invalidate in-memory reader/pagination state so reopening any restored book
                // immediately opens at the restored chapter/page instead of a stale cached page.
                activeDocumentState.value = null
                activeCacheKey = null
                anchorBookId = null
                anchorCharOffset = null
                anchorChapterIndex = null
                lastPaginatedBookId = null
            }
            _uiState.update { state ->
                val nextTabKey = if (
                    result.isSuccess &&
                    hasReadingBooks &&
                    state.selectedTabKey == DefaultLibraryTab.NEW.key
                ) {
                    DefaultLibraryTab.READING.key
                } else {
                    state.selectedTabKey
                }
                state.copy(
                    isBackupBusy = false,
                    backupRestoreVersion = if (result.isSuccess) {
                        state.backupRestoreVersion + 1
                    } else {
                        state.backupRestoreVersion
                    },
                    appSettings = refreshedSettings,
                    activeBookId = if (result.isSuccess) {
                        refreshedLastBookId ?: state.activeBookId
                    } else {
                        state.activeBookId
                    },
                    isPositionRestored = if (result.isSuccess) false else state.isPositionRestored,
                    currentPage = if (result.isSuccess) null else state.currentPage,
                    paginatedBook = if (result.isSuccess) null else state.paginatedBook,
                    selectedTabKey = nextTabKey,
                )
            }
            if (result.isSuccess) {
                val summary = result.getOrNull()
                val notice = when {
                    summary == null || summary.totalBooksInBackup == 0 -> ToastNotice(
                        messageRes = R.string.toast_backup_imported,
                    )

                    summary.matchedBooksCount == 0 -> ToastNotice(
                        messageRes = R.string.toast_backup_import_no_matches_fmt,
                        argInt = summary.totalBooksInBackup,
                        argInt2 = summary.readingBooksCount,
                        durationMs = 4_500L,
                    )

                    else -> ToastNotice(
                        messageRes = R.string.toast_backup_imported_details_fmt,
                        argInt = summary.matchedBooksCount,
                        argInt2 = summary.readingBooksCount,
                        durationMs = 4_000L,
                    )
                }
                showToast(notice)
            } else {
                showToast(ToastNotice(R.string.toast_backup_import_failed))
            }
        }
    }

    // ---- GitHub OTA Self-Update ----

    fun checkForUpdates(manual: Boolean) {
        val current = _uiState.value.updateState
        if (current.status == UpdateCheckStatus.CHECKING || current.isDownloading) return
        viewModelScope.launch {
            checkForUpdatesInternal(manual = manual)
        }
    }

    private suspend fun checkForUpdatesInternal(manual: Boolean) {
        if (manual) {
            _uiState.update {
                it.copy(updateState = it.updateState.copy(status = UpdateCheckStatus.CHECKING))
            }
        }
        when (val result = AppUpdater.checkForUpdate(currentVersionName = BuildConfig.VERSION_NAME)) {
            is UpdateCheckResult.UpdateAvailable -> {
                _uiState.update {
                    it.copy(
                        updateState = AppUpdateUiState(
                            status = UpdateCheckStatus.UPDATE_AVAILABLE,
                            availableRelease = result.release,
                            showUpdateDialog = true,
                        ),
                    )
                }
            }

            UpdateCheckResult.UpToDate -> {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            status = UpdateCheckStatus.UP_TO_DATE,
                            availableRelease = null,
                            showUpdateDialog = false,
                        ),
                    )
                }
                if (manual) {
                    showToast(ToastNotice(R.string.toast_update_latest))
                }
            }

            UpdateCheckResult.Failed -> {
                _uiState.update { state ->
                    val fallbackStatus = if (state.updateState.availableRelease != null) {
                        UpdateCheckStatus.UPDATE_AVAILABLE
                    } else {
                        UpdateCheckStatus.UP_TO_DATE
                    }
                    state.copy(
                        updateState = state.updateState.copy(status = fallbackStatus),
                    )
                }
                if (manual) {
                    showToast(ToastNotice(R.string.toast_update_check_failed))
                }
            }
        }
    }

    fun openUpdateDialog() {
        val current = _uiState.value.updateState
        if (current.availableRelease != null) {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        showUpdateDialog = true,
                        downloadError = false,
                    ),
                )
            }
        } else {
            checkForUpdates(manual = true)
        }
    }

    fun dismissUpdateDialog() {
        if (_uiState.value.updateState.isDownloading) return
        _uiState.update {
            it.copy(updateState = it.updateState.copy(showUpdateDialog = false))
        }
    }

    fun downloadAndInstallUpdate(onLaunchInstallIntent: (Intent) -> Unit) {
        val state = _uiState.value.updateState
        val release = state.availableRelease ?: return
        if (state.isDownloading) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateState = it.updateState.copy(
                        isDownloading = true,
                        downloadProgress = 0f,
                        downloadError = false,
                    ),
                )
            }
            val apkFile = repository.downloadUpdateApk(release) { progress ->
                _uiState.update {
                    it.copy(updateState = it.updateState.copy(downloadProgress = progress))
                }
            }
            if (apkFile != null && apkFile.exists()) {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            showUpdateDialog = false,
                        ),
                    )
                }
                onLaunchInstallIntent(repository.createInstallUpdateIntent(apkFile))
            } else {
                _uiState.update {
                    it.copy(
                        updateState = it.updateState.copy(
                            isDownloading = false,
                            downloadProgress = null,
                            downloadError = true,
                        ),
                    )
                }
                showToast(ToastNotice(R.string.toast_update_download_failed))
            }
        }
    }

    private fun loadActiveBookDocument(bookId: Long) {
        // Avoid redundant disk reads if document is already loaded in memory
        if (activeDocumentState.value?.first == bookId) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingBook = true) }
            val target = resolveBookEntity(bookId) ?: run {
                _uiState.update { it.copy(isLoadingBook = false) }
                return@launch
            }
            val document = repository.loadBookDocument(target)
            if (_uiState.value.activeBookId == bookId) {
                activeDocumentState.value = bookId to document
            }
        }
    }

    private suspend fun resolveBookEntity(bookId: Long): BookEntity? {
        books.value.firstOrNull { it.id == bookId }?.let { return it }
        repeat(15) {
            delay(40)
            books.value.firstOrNull { it.id == bookId }?.let { return it }
        }
        return null
    }

    private fun showToast(notice: ToastNotice) {
        viewModelScope.launch {
            _uiState.update { it.copy(toastNotice = notice) }
            delay(notice.durationMs)
            _uiState.update { current ->
                if (current.toastNotice == notice) current.copy(toastNotice = null) else current
            }
        }
    }

    class Factory(
        private val repository: BookRepository,
        private val preferences: AppPreferences,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, preferences) as T
        }
    }

    companion object {
        private const val RETURN_PILL_TIMEOUT_MS = 5_000L
    }
}

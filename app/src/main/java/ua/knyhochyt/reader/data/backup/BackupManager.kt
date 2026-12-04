package ua.knyhochyt.reader.data.backup

import android.content.Context
import android.net.Uri
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupReaderStyle(
    val themeId: String = "cream",
    val warmFilterPercent: Int = 10,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val fontSizeSp: Int = 17,
    val lineHeightMultiplier: Float = 1.62f,
    val sideMarginDp: Int = 18,
    val isLandscape: Boolean = false,
) {
    fun toEntity(): GlobalReaderStyleEntity = GlobalReaderStyleEntity(
        id = GlobalReaderStyleEntity.SINGLETON_ID,
        themeId = themeId,
        warmFilterPercent = warmFilterPercent.coerceIn(0, 100),
        fontFamily = fontFamily,
        fontSizeSp = fontSizeSp.coerceIn(11, 32),
        lineHeightMultiplier = lineHeightMultiplier.coerceIn(1.30f, 2.00f),
        sideMarginDp = sideMarginDp.coerceIn(12, 36),
        isLandscape = isLandscape,
    )

    companion object {
        fun fromEntity(entity: GlobalReaderStyleEntity): BackupReaderStyle = BackupReaderStyle(
            themeId = entity.themeId,
            warmFilterPercent = entity.warmFilterPercent,
            fontFamily = entity.fontFamily,
            fontSizeSp = entity.fontSizeSp,
            lineHeightMultiplier = entity.lineHeightMultiplier,
            sideMarginDp = entity.sideMarginDp,
            isLandscape = entity.isLandscape,
        )
    }
}

data class BackupAppSettings(
    val appUiTheme: String = AppPreferences.UI_THEME_CREAM,
    val customThemeColorArgb: Int = AppPreferences.DEFAULT_CUSTOM_THEME_COLOR_ARGB,
    val applyCustomColorEverywhere: Boolean = false,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.BOOKSHELF,
    val volumeButtonsTurnPage: Boolean = false,
    val tapToTurnEnabled: Boolean = true,
    val swipeToTurnEnabled: Boolean = true,
    val invertTapZones: Boolean = false,
    val tapDeadZonePercent: Int = AppPreferences.DEFAULT_TAP_DEAD_ZONE_PERCENT,
    val showReaderProgressSlider: Boolean = false,
    val appLanguage: String = AppPreferences.LANG_UK,
    val autoAddBooksOnLaunch: Boolean = true,
    val ignoredBookPaths: List<String> = emptyList(),
) {
    companion object {
        fun fromState(state: AppSettingsState, ignoredPaths: Set<String>): BackupAppSettings =
            BackupAppSettings(
                appUiTheme = state.appUiTheme,
                customThemeColorArgb = state.customThemeColorArgb,
                applyCustomColorEverywhere = state.applyCustomColorEverywhere,
                libraryViewMode = state.libraryViewMode,
                volumeButtonsTurnPage = state.volumeButtonsTurnPage,
                tapToTurnEnabled = state.tapToTurnEnabled,
                swipeToTurnEnabled = state.swipeToTurnEnabled,
                invertTapZones = state.invertTapZones,
                tapDeadZonePercent = state.tapDeadZonePercent,
                showReaderProgressSlider = state.showReaderProgressSlider,
                appLanguage = state.appLanguage,
                autoAddBooksOnLaunch = state.autoAddBooksOnLaunch,
                ignoredBookPaths = ignoredPaths.sorted(),
            )
    }
}

data class BackupBook(
    val id: Long? = null,
    val title: String,
    val author: String,
    val seriesName: String? = null,
    val seriesIndex: Int? = null,
    val uriString: String,
    val fileName: String? = null,
    val format: BookFormat,
    val description: String? = null,
    val publishYear: String? = null,
    val genre: String? = null,
    val status: BookStatus = BookStatus.NEW,
    val currentChapterIndex: Int = 0,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val currentCharOffset: Int = BookEntity.NO_CHAR_OFFSET,
    val lastReadTimestamp: Long = 0L,
    val addedAtLaunchCount: Int = 0,
    val isLastRead: Boolean = false,
) {
    val progressPercent: Int
        get() = if (totalPages <= 0) {
            0
        } else {
            ((currentPage.coerceAtLeast(0).toFloat() / totalPages.toFloat()) * 100f)
                .toInt()
                .coerceIn(0, 100)
        }

    companion object {
        fun fromEntity(
            entity: BookEntity,
            isLastRead: Boolean,
            fileName: String? = null,
        ): BackupBook {
            val safeTotal = entity.totalPages.coerceAtLeast(1)
            val safePage = entity.currentPage.coerceAtLeast(0)
            val effectiveStatus = when {
                entity.status != BookStatus.NEW -> entity.status
                safePage > 0 -> if (safeTotal > 1 && safePage >= safeTotal) {
                    BookStatus.FINISHED
                } else {
                    BookStatus.READING
                }

                else -> BookStatus.NEW
            }
            return BackupBook(
                id = entity.id.takeIf { it > 0L },
                title = entity.title,
                author = entity.author,
                seriesName = entity.seriesName,
                seriesIndex = entity.seriesIndex,
                uriString = entity.uriString,
                fileName = fileName?.takeIf { it.isNotBlank() },
                format = entity.format,
                description = entity.description,
                publishYear = entity.publishYear,
                genre = entity.genre,
                status = effectiveStatus,
                currentChapterIndex = entity.currentChapterIndex.coerceAtLeast(0),
                currentPage = safePage,
                totalPages = safeTotal,
                currentCharOffset = entity.currentCharOffset,
                lastReadTimestamp = entity.lastReadTimestamp.coerceAtLeast(0L),
                addedAtLaunchCount = entity.addedAtLaunchCount.coerceAtLeast(0),
                isLastRead = isLastRead,
            )
        }
    }
}

data class BackupCustomTab(
    val name: String,
    val sortOrder: Int = 0,
    val bookUris: List<String> = emptyList(),
    val bookIds: List<Long> = emptyList(),
)

data class BackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val readerStyle: BackupReaderStyle,
    val appSettings: BackupAppSettings,
    val books: List<BackupBook>,
    val customTabs: List<BackupCustomTab>,
    val lastReadBookId: Long? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

data class BackupExportSummary(
    val totalBooksCount: Int,
    val readingBooksCount: Int,
    val finishedBooksCount: Int,
    val customTabsCount: Int,
)

data class BackupImportSummary(
    val totalBooksInBackup: Int,
    val matchedBooksCount: Int,
    val insertedBooksCount: Int,
    val restoredBooksCount: Int,
    val readingBooksCount: Int,
    val finishedBooksCount: Int,
    val restoredTabsCount: Int,
)

/**
 * Versioned local JSON Backup & Restore codec and SAF file I/O helper for Knyhochyt.
 * Captures all reader/app preferences, books metadata, shelves/custom tabs, and reading progress.
 */
object BackupManager {

    const val BACKUP_FORMAT_TAG: String = "knyhochyt_backup"

    fun buildSuggestedFileName(now: Date = Date()): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        return "knyhochyt-backup-$dateStr.json"
    }

    fun serialize(payload: BackupPayload): String {
        val root = linkedMapOf<String, Any?>(
            "format" to BACKUP_FORMAT_TAG,
            "schemaVersion" to payload.schemaVersion,
            "exportedAtEpochMs" to payload.exportedAtEpochMs,
            "appVersionName" to payload.appVersionName,
            "readerStyle" to linkedMapOf<String, Any?>(
                "themeId" to payload.readerStyle.themeId,
                "warmFilterPercent" to payload.readerStyle.warmFilterPercent,
                "fontFamily" to payload.readerStyle.fontFamily.name,
                "fontSizeSp" to payload.readerStyle.fontSizeSp,
                "lineHeightMultiplier" to payload.readerStyle.lineHeightMultiplier.toDouble(),
                "sideMarginDp" to payload.readerStyle.sideMarginDp,
                "isLandscape" to payload.readerStyle.isLandscape,
            ),
            "appSettings" to linkedMapOf<String, Any?>(
                "appUiTheme" to payload.appSettings.appUiTheme,
                "customThemeColorArgb" to payload.appSettings.customThemeColorArgb,
                "applyCustomColorEverywhere" to payload.appSettings.applyCustomColorEverywhere,
                "libraryViewMode" to payload.appSettings.libraryViewMode.name,
                "volumeButtonsTurnPage" to payload.appSettings.volumeButtonsTurnPage,
                "tapToTurnEnabled" to payload.appSettings.tapToTurnEnabled,
                "swipeToTurnEnabled" to payload.appSettings.swipeToTurnEnabled,
                "invertTapZones" to payload.appSettings.invertTapZones,
                "tapDeadZonePercent" to payload.appSettings.tapDeadZonePercent,
                "showReaderProgressSlider" to payload.appSettings.showReaderProgressSlider,
                "appLanguage" to payload.appSettings.appLanguage,
                "autoAddBooksOnLaunch" to payload.appSettings.autoAddBooksOnLaunch,
                "ignoredBookPaths" to payload.appSettings.ignoredBookPaths,
            ),
            "books" to payload.books.map { book ->
                linkedMapOf<String, Any?>(
                    "title" to book.title,
                    "author" to book.author,
                    "seriesName" to book.seriesName,
                    "seriesIndex" to book.seriesIndex,
                    "uriString" to book.uriString,
                    "format" to book.format.name,
                    "description" to book.description,
                    "publishYear" to book.publishYear,
                    "genre" to book.genre,
                    "status" to book.status.name,
                    "currentChapterIndex" to book.currentChapterIndex,
                    "currentPage" to book.currentPage,
                    "totalPages" to book.totalPages,
                    "progressPercent" to book.progressPercent,
                    "lastReadTimestamp" to book.lastReadTimestamp,
                    "addedAtLaunchCount" to book.addedAtLaunchCount,
                    "isLastRead" to book.isLastRead,
                ).apply {
                    if (book.id != null) put("id", book.id)
                    if (!book.fileName.isNullOrBlank()) put("fileName", book.fileName)
                    if (book.currentCharOffset >= 0) put("currentCharOffset", book.currentCharOffset)
                }
            },
            "customTabs" to payload.customTabs.map { tab ->
                linkedMapOf<String, Any?>(
                    "name" to tab.name,
                    "sortOrder" to tab.sortOrder,
                    "bookUris" to tab.bookUris,
                ).apply {
                    if (tab.bookIds.isNotEmpty()) put("bookIds", tab.bookIds)
                }
            },
        ).apply {
            if (payload.lastReadBookId != null && payload.lastReadBookId > 0L) {
                put("lastReadBookId", payload.lastReadBookId)
            }
        }
        return SimpleJsonCodec.stringify(root, prettyIndent = 2)
    }

    fun deserialize(json: String): BackupPayload {
        val root = SimpleJsonCodec.parseObject(json)
        val formatTag = root["format"] as? String
        if (formatTag != BACKUP_FORMAT_TAG) {
            throw IllegalArgumentException("Unsupported backup format: $formatTag")
        }
        val schemaVersion = root.intOrDefault("schemaVersion", BackupPayload.CURRENT_SCHEMA_VERSION)
        if (schemaVersion <= 0 || schemaVersion > BackupPayload.CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException("Unsupported backup schemaVersion: $schemaVersion")
        }

        val styleObj = root.objectOrNull("readerStyle")
            ?: throw IllegalArgumentException("Missing readerStyle in backup")
        val appObj = root.objectOrNull("appSettings")
            ?: throw IllegalArgumentException("Missing appSettings in backup")

        val readerStyle = BackupReaderStyle(
            themeId = styleObj.stringOrDefault("themeId", "cream"),
            warmFilterPercent = styleObj.intOrDefault("warmFilterPercent", 10).coerceIn(0, 100),
            fontFamily = parseReaderFontFamily(styleObj.stringOrNull("fontFamily")),
            fontSizeSp = styleObj.intOrDefault("fontSizeSp", 17).coerceIn(11, 32),
            lineHeightMultiplier = styleObj.floatOrDefault("lineHeightMultiplier", 1.62f)
                .coerceIn(1.30f, 2.00f),
            sideMarginDp = styleObj.intOrDefault("sideMarginDp", 18).coerceIn(12, 36),
            isLandscape = styleObj.booleanOrDefault("isLandscape", false),
        )

        val appSettings = BackupAppSettings(
            appUiTheme = appObj.stringOrDefault("appUiTheme", AppPreferences.UI_THEME_CREAM),
            customThemeColorArgb = appObj.intOrDefault(
                "customThemeColorArgb",
                AppPreferences.DEFAULT_CUSTOM_THEME_COLOR_ARGB,
            ),
            applyCustomColorEverywhere = appObj.booleanOrDefault("applyCustomColorEverywhere", false),
            libraryViewMode = parseLibraryViewMode(appObj.stringOrNull("libraryViewMode")),
            volumeButtonsTurnPage = appObj.booleanOrDefault("volumeButtonsTurnPage", false),
            tapToTurnEnabled = appObj.booleanOrDefault("tapToTurnEnabled", true),
            swipeToTurnEnabled = appObj.booleanOrDefault("swipeToTurnEnabled", true),
            invertTapZones = appObj.booleanOrDefault("invertTapZones", false),
            tapDeadZonePercent = appObj.intOrDefault(
                "tapDeadZonePercent",
                AppPreferences.DEFAULT_TAP_DEAD_ZONE_PERCENT,
            ).coerceIn(AppPreferences.MIN_TAP_DEAD_ZONE_PERCENT, AppPreferences.MAX_TAP_DEAD_ZONE_PERCENT),
            showReaderProgressSlider = appObj.booleanOrDefault("showReaderProgressSlider", false),
            appLanguage = appObj.stringOrDefault("appLanguage", AppPreferences.LANG_UK),
            autoAddBooksOnLaunch = appObj.booleanOrDefault("autoAddBooksOnLaunch", true),
            ignoredBookPaths = appObj.stringListOrEmpty("ignoredBookPaths"),
        )

        val booksList = root.objectListOrEmpty("books").mapNotNull { item ->
            val title = item.stringOrNull("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val author = item.stringOrDefault("author", "")
            val uriString = (item.stringOrNull("uriString") ?: item.stringOrNull("filePath"))
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val fileName = item.stringOrNull("fileName")?.takeIf { it.isNotBlank() }
            val format = parseBookFormat(item.stringOrNull("format"), fileName ?: uriString)
                ?: return@mapNotNull null

            BackupBook(
                id = item.longOrNull("id")?.takeIf { it > 0L },
                title = title,
                author = author,
                seriesName = item.stringOrNull("seriesName"),
                seriesIndex = item.intOrNull("seriesIndex"),
                uriString = uriString,
                fileName = fileName,
                format = format,
                description = item.stringOrNull("description"),
                publishYear = item.stringOrNull("publishYear"),
                genre = item.stringOrNull("genre"),
                status = parseBookStatus(item.stringOrNull("status")),
                currentChapterIndex = item.intOrDefault("currentChapterIndex", 0).coerceAtLeast(0),
                currentPage = item.intOrDefault("currentPage", 0).coerceAtLeast(0),
                totalPages = item.intOrDefault("totalPages", 1).coerceAtLeast(1),
                currentCharOffset = item.intOrNull("currentCharOffset")?.takeIf { it >= 0 }
                    ?: BookEntity.NO_CHAR_OFFSET,
                lastReadTimestamp = item.longOrDefault("lastReadTimestamp", 0L).coerceAtLeast(0L),
                addedAtLaunchCount = item.intOrDefault("addedAtLaunchCount", 0).coerceAtLeast(0),
                isLastRead = item.booleanOrDefault("isLastRead", false),
            )
        }

        val tabsList = root.objectListOrEmpty("customTabs").mapNotNull { item ->
            val name = item.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            BackupCustomTab(
                name = name,
                sortOrder = item.intOrDefault("sortOrder", 0),
                bookUris = item.stringListOrEmpty("bookUris"),
                bookIds = item.longListOrEmpty("bookIds"),
            )
        }

        return BackupPayload(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = root.longOrDefault("exportedAtEpochMs", 0L),
            appVersionName = root.stringOrDefault("appVersionName", "1.0.0"),
            readerStyle = readerStyle,
            appSettings = appSettings,
            books = booksList,
            customTabs = tabsList,
            lastReadBookId = root.longOrNull("lastReadBookId")?.takeIf { it > 0L },
        )
    }

    fun writeBackupToUri(context: Context, uri: Uri, payload: BackupPayload) {
        val json = serialize(payload)
        val outputStream = try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: Exception) {
            null
        } ?: context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Cannot open output stream for backup URI")
        outputStream.use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    fun readBackupFromUri(context: Context, uri: Uri): BackupPayload {
        val json = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("Cannot open input stream for backup URI")
        return deserialize(json)
    }

    private fun Map<String, Any?>.objectOrNull(key: String): Map<String, Any?>? {
        @Suppress("UNCHECKED_CAST")
        return this[key] as? Map<String, Any?>
    }

    private fun Map<String, Any?>.objectListOrEmpty(key: String): List<Map<String, Any?>> {
        val raw = this[key] as? List<*> ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        return raw.mapNotNull { it as? Map<String, Any?> }
    }

    private fun Map<String, Any?>.stringListOrEmpty(key: String): List<String> {
        val raw = this[key] as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? String }
    }

    private fun Map<String, Any?>.longListOrEmpty(key: String): List<Long> {
        val raw = this[key] as? List<*> ?: return emptyList()
        return raw.mapNotNull { (it as? Number)?.toLong()?.takeIf { id -> id > 0L } }
    }

    private fun Map<String, Any?>.stringOrNull(key: String): String? = this[key] as? String

    private fun Map<String, Any?>.stringOrDefault(key: String, default: String): String =
        (this[key] as? String) ?: default

    private fun Map<String, Any?>.intOrNull(key: String): Int? =
        (this[key] as? Number)?.toInt() ?: (this[key] as? String)?.trim()?.toIntOrNull()

    private fun Map<String, Any?>.intOrDefault(key: String, default: Int): Int =
        intOrNull(key) ?: default

    private fun Map<String, Any?>.longOrNull(key: String): Long? =
        (this[key] as? Number)?.toLong() ?: (this[key] as? String)?.trim()?.toLongOrNull()

    private fun Map<String, Any?>.longOrDefault(key: String, default: Long): Long =
        longOrNull(key) ?: default

    private fun Map<String, Any?>.floatOrDefault(key: String, default: Float): Float =
        (this[key] as? Number)?.toFloat()
            ?: (this[key] as? String)?.trim()?.toFloatOrNull()
            ?: default

    private fun Map<String, Any?>.booleanOrDefault(key: String, default: Boolean): Boolean =
        when (val raw = this[key]) {
            is Boolean -> raw
            is String -> when (raw.trim().lowercase(Locale.ROOT)) {
                "true", "1" -> true
                "false", "0" -> false
                else -> default
            }

            else -> default
        }

    private fun parseBookStatus(raw: String?): BookStatus {
        val normalized = raw?.trim()?.uppercase(Locale.ROOT) ?: return BookStatus.NEW
        return when (normalized) {
            "READING", "IN_PROGRESS", "STARTED" -> BookStatus.READING
            "FINISHED", "COMPLETED", "READ" -> BookStatus.FINISHED
            "NEW", "UNREAD", "NOT_STARTED" -> BookStatus.NEW
            else -> BookStatus.NEW
        }
    }

    private fun parseBookFormat(raw: String?, fallbackNameOrUri: String?): BookFormat? {
        val normalized = raw?.trim()?.uppercase(Locale.ROOT)
        val explicit = when (normalized) {
            "EPUB" -> BookFormat.EPUB
            "FB2" -> BookFormat.FB2
            "TXT" -> BookFormat.TXT
            "PDF" -> BookFormat.PDF
            else -> null
        }
        if (explicit != null) return explicit
        val decodedFallback = fallbackNameOrUri?.let {
            BackupRestorePlanner.extractNormalizedFileName(it) ?: it
        }
        return BookMetadataExtractor.detectFormatByExtension(decodedFallback)
    }

    private fun parseReaderFontFamily(raw: String?): ReaderFontFamily {
        return when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "SANS_SERIF", "SANS" -> ReaderFontFamily.SANS_SERIF
            else -> ReaderFontFamily.SERIF
        }
    }

    private fun parseLibraryViewMode(raw: String?): LibraryViewMode {
        return when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "LIST" -> LibraryViewMode.LIST
            else -> LibraryViewMode.BOOKSHELF
        }
    }
}

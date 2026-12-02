package ua.knyhochyt.reader.data.local

import android.content.Context
import android.content.SharedPreferences
import ua.knyhochyt.reader.data.repository.BookFileInfoResolver

enum class LibraryViewMode {
    BOOKSHELF,
    LIST,
}

data class AppSettingsState(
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
    val folderOnboardingCompleted: Boolean = false,
    val primaryFolderDisplayPath: String? = null,
    val autoAddBooksOnLaunch: Boolean = true,
)

/**
 * Local preferences for launch state (`lastReadBookId`), persisted SAF directory URIs,
 * library layout mode, reading controls, runtime language, and first-launch onboarding.
 */
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLastReadBookId(): Long? {
        val value = prefs.getLong(KEY_LAST_READ_BOOK_ID, NO_BOOK_ID)
        return if (value == NO_BOOK_ID) null else value
    }

    fun setLastReadBookId(bookId: Long?) {
        prefs.edit().apply {
            if (bookId == null) {
                remove(KEY_LAST_READ_BOOK_ID)
            } else {
                putLong(KEY_LAST_READ_BOOK_ID, bookId)
            }
        }.apply()
    }

    fun getPersistedFolderUris(): Set<String> =
        prefs.getStringSet(KEY_FOLDER_URIS, emptySet())?.toSet() ?: emptySet()

    fun setPrimaryFolderUri(uriString: String) {
        // Store the active folder URI as the primary folder (replacing old one on Change Folder)
        val displayPath = formatTreeUriDisplayPath(uriString)
        prefs.edit()
            .putStringSet(KEY_FOLDER_URIS, setOf(uriString))
            .putString(KEY_PRIMARY_FOLDER_DISPLAY, displayPath)
            .putBoolean(KEY_ONBOARDING_DONE, true)
            .apply()
    }

    fun markFolderOnboardingCompleted() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
    }

    fun loadAppSettings(): AppSettingsState {
        val viewModeName = prefs.getString(KEY_LIBRARY_VIEW_MODE, LibraryViewMode.BOOKSHELF.name)
        val viewMode = LibraryViewMode.entries.firstOrNull { it.name == viewModeName }
            ?: LibraryViewMode.BOOKSHELF
        val savedFolders = getPersistedFolderUris()
        val displayPath = prefs.getString(KEY_PRIMARY_FOLDER_DISPLAY, null)
            ?: savedFolders.firstOrNull()?.let(::formatTreeUriDisplayPath)

        return AppSettingsState(
            appUiTheme = prefs.getString(KEY_APP_UI_THEME, UI_THEME_CREAM) ?: UI_THEME_CREAM,
            customThemeColorArgb = prefs.getInt(KEY_CUSTOM_THEME_COLOR_ARGB, DEFAULT_CUSTOM_THEME_COLOR_ARGB),
            applyCustomColorEverywhere = prefs.getBoolean(KEY_APPLY_CUSTOM_COLOR_EVERYWHERE, false),
            libraryViewMode = viewMode,
            volumeButtonsTurnPage = prefs.getBoolean(KEY_VOLUME_TURN, false),
            tapToTurnEnabled = prefs.getBoolean(KEY_TAP_TURN, true),
            swipeToTurnEnabled = prefs.getBoolean(KEY_SWIPE_TURN, true),
            invertTapZones = prefs.getBoolean(KEY_INVERT_TAPS, false),
            tapDeadZonePercent = prefs.getInt(KEY_TAP_DEAD_ZONE_PERCENT, DEFAULT_TAP_DEAD_ZONE_PERCENT)
                .coerceIn(MIN_TAP_DEAD_ZONE_PERCENT, MAX_TAP_DEAD_ZONE_PERCENT),
            showReaderProgressSlider = prefs.getBoolean(KEY_SHOW_READER_SLIDER, false),
            appLanguage = prefs.getString(KEY_APP_LANGUAGE, LANG_UK) ?: LANG_UK,
            folderOnboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_DONE, false) || savedFolders.isNotEmpty(),
            primaryFolderDisplayPath = displayPath,
            autoAddBooksOnLaunch = prefs.getBoolean(KEY_AUTO_ADD_BOOKS, true),
        )
    }

    fun setCustomThemeColorArgb(argb: Int) {
        prefs.edit().putInt(KEY_CUSTOM_THEME_COLOR_ARGB, argb).apply()
    }

    fun setApplyCustomColorEverywhere(applyEverywhere: Boolean) {
        prefs.edit().putBoolean(KEY_APPLY_CUSTOM_COLOR_EVERYWHERE, applyEverywhere).apply()
    }

    fun setTapDeadZonePercent(percent: Int) {
        val clamped = percent.coerceIn(MIN_TAP_DEAD_ZONE_PERCENT, MAX_TAP_DEAD_ZONE_PERCENT)
        prefs.edit().putInt(KEY_TAP_DEAD_ZONE_PERCENT, clamped).apply()
    }

    fun isAutoAddBooksOnLaunchEnabled(): Boolean =
        prefs.getBoolean(KEY_AUTO_ADD_BOOKS, true)

    fun setAutoAddBooksOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ADD_BOOKS, enabled).apply()
    }

    fun getAppLaunchCount(): Int = prefs.getInt(KEY_APP_LAUNCH_COUNT, 0)

    fun incrementAppLaunchCount(): Int {
        val next = getAppLaunchCount() + 1
        prefs.edit().putInt(KEY_APP_LAUNCH_COUNT, next).apply()
        return next
    }

    fun setAppUiTheme(themeId: String) {
        prefs.edit().putString(KEY_APP_UI_THEME, themeId).apply()
    }

    fun setLibraryViewMode(mode: LibraryViewMode) {
        prefs.edit().putString(KEY_LIBRARY_VIEW_MODE, mode.name).apply()
    }

    fun setVolumeButtonsTurnPage(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VOLUME_TURN, enabled).apply()
    }

    fun setTapToTurnEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TAP_TURN, enabled).apply()
    }

    fun setSwipeToTurnEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SWIPE_TURN, enabled).apply()
    }

    fun setInvertTapZones(inverted: Boolean) {
        prefs.edit().putBoolean(KEY_INVERT_TAPS, inverted).apply()
    }

    fun setShowReaderProgressSlider(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_READER_SLIDER, show).apply()
    }

    fun setAppLanguage(languageCode: String) {
        val safe = if (languageCode == LANG_EN) LANG_EN else LANG_UK
        prefs.edit().putString(KEY_APP_LANGUAGE, safe).apply()
    }

    fun getIgnoredBookPaths(): Set<String> =
        prefs.getStringSet(KEY_IGNORED_BOOK_PATHS, emptySet())?.toSet() ?: emptySet()

    fun addIgnoredBookPaths(paths: Collection<String>) {
        if (paths.isEmpty()) return
        val updated = getIgnoredBookPaths().toMutableSet()
        for (path in paths) {
            val trimmed = path.trim()
            if (trimmed.isNotEmpty()) updated.add(trimmed)
        }
        prefs.edit().putStringSet(KEY_IGNORED_BOOK_PATHS, updated).apply()
    }

    fun removeIgnoredBookPaths(predicate: (String) -> Boolean) {
        val current = getIgnoredBookPaths()
        if (current.isEmpty()) return
        val updated = current.filterNot(predicate).toSet()
        if (updated.size != current.size) {
            prefs.edit().putStringSet(KEY_IGNORED_BOOK_PATHS, updated).apply()
        }
    }

    companion object {
        const val LANG_UK = "uk"
        const val LANG_EN = "en"
        const val UI_THEME_CREAM = "cream"
        const val MIN_TAP_DEAD_ZONE_PERCENT = 0
        const val MAX_TAP_DEAD_ZONE_PERCENT = 40
        const val DEFAULT_TAP_DEAD_ZONE_PERCENT = 6
        const val DEFAULT_CUSTOM_THEME_COLOR_ARGB: Int = 0xFF5B7C6B.toInt()

        private const val PREFS_NAME = "knyhochyt_prefs"
        private const val KEY_LAST_READ_BOOK_ID = "last_read_book_id"
        private const val KEY_FOLDER_URIS = "persisted_folder_uris"
        private const val KEY_PRIMARY_FOLDER_DISPLAY = "primary_folder_display"
        private const val KEY_ONBOARDING_DONE = "folder_onboarding_done"
        private const val KEY_APP_UI_THEME = "app_ui_theme"
        private const val KEY_CUSTOM_THEME_COLOR_ARGB = "custom_theme_color_argb"
        private const val KEY_APPLY_CUSTOM_COLOR_EVERYWHERE = "apply_custom_color_everywhere"
        private const val KEY_LIBRARY_VIEW_MODE = "library_view_mode"
        private const val KEY_VOLUME_TURN = "volume_buttons_turn_page"
        private const val KEY_TAP_TURN = "tap_to_turn_enabled"
        private const val KEY_SWIPE_TURN = "swipe_to_turn_enabled"
        private const val KEY_INVERT_TAPS = "invert_tap_zones"
        private const val KEY_TAP_DEAD_ZONE_PERCENT = "tap_dead_zone_percent"
        private const val KEY_SHOW_READER_SLIDER = "show_reader_progress_slider"
        private const val KEY_APP_LANGUAGE = "app_language"
        private const val KEY_IGNORED_BOOK_PATHS = "ignored_book_paths"
        private const val KEY_AUTO_ADD_BOOKS = "auto_add_books_on_launch"
        private const val KEY_APP_LAUNCH_COUNT = "app_launch_count"
        private const val NO_BOOK_ID = -1L

        fun formatTreeUriDisplayPath(uriString: String): String {
            return BookFileInfoResolver.formatRelativeFolderPath(
                rawPathOrUri = uriString,
                rootFallbackLabel = "Внутрішня пам’ять",
            )
        }
    }
}

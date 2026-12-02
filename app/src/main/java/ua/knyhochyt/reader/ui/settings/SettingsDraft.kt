package ua.knyhochyt.reader.ui.settings

import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import kotlin.math.abs

/**
 * Immutable local draft state for AppSettingsScreen so edits only persist when the user
 * explicitly taps "Save" and can be reverted cleanly via "Cancel".
 */
data class SettingsDraft(
    val style: GlobalReaderStyleEntity,
    val appSettings: AppSettingsState,
) {
    fun hasUnsavedChanges(
        savedStyle: GlobalReaderStyleEntity,
        savedAppSettings: AppSettingsState,
    ): Boolean {
        val styleChanged = style.themeId != savedStyle.themeId ||
            style.warmFilterPercent != savedStyle.warmFilterPercent ||
            style.fontFamily != savedStyle.fontFamily ||
            style.fontSizeSp != savedStyle.fontSizeSp ||
            abs(style.lineHeightMultiplier - savedStyle.lineHeightMultiplier) > 0.001f ||
            style.sideMarginDp != savedStyle.sideMarginDp ||
            style.isLandscape != savedStyle.isLandscape

        val appChanged = appSettings.appUiTheme != savedAppSettings.appUiTheme ||
            appSettings.customThemeColorArgb != savedAppSettings.customThemeColorArgb ||
            appSettings.applyCustomColorEverywhere != savedAppSettings.applyCustomColorEverywhere ||
            appSettings.libraryViewMode != savedAppSettings.libraryViewMode ||
            appSettings.volumeButtonsTurnPage != savedAppSettings.volumeButtonsTurnPage ||
            appSettings.tapToTurnEnabled != savedAppSettings.tapToTurnEnabled ||
            appSettings.swipeToTurnEnabled != savedAppSettings.swipeToTurnEnabled ||
            appSettings.invertTapZones != savedAppSettings.invertTapZones ||
            appSettings.tapDeadZonePercent != savedAppSettings.tapDeadZonePercent ||
            appSettings.showReaderProgressSlider != savedAppSettings.showReaderProgressSlider ||
            appSettings.appLanguage != savedAppSettings.appLanguage

        return styleChanged || appChanged
    }

    fun revertedTo(
        savedStyle: GlobalReaderStyleEntity,
        savedAppSettings: AppSettingsState,
    ): SettingsDraft = SettingsDraft(
        style = savedStyle,
        appSettings = savedAppSettings,
    )

    companion object {
        /**
         * Returns `true` when any saved user-configurable reading, theme, control, or language
         * setting differs from factory defaults (ignoring library folder/onboarding state).
         */
        fun hasNonDefaultSavedSettings(
            savedStyle: GlobalReaderStyleEntity,
            savedAppSettings: AppSettingsState,
        ): Boolean {
            val defaultStyle = GlobalReaderStyleEntity()
            val defaultApp = AppSettingsState()

            val styleDiffers = savedStyle.themeId != defaultStyle.themeId ||
                savedStyle.warmFilterPercent != defaultStyle.warmFilterPercent ||
                savedStyle.fontFamily != defaultStyle.fontFamily ||
                savedStyle.fontSizeSp != defaultStyle.fontSizeSp ||
                abs(savedStyle.lineHeightMultiplier - defaultStyle.lineHeightMultiplier) > 0.001f ||
                savedStyle.sideMarginDp != defaultStyle.sideMarginDp ||
                savedStyle.isLandscape != defaultStyle.isLandscape

            val appDiffers = savedAppSettings.appUiTheme != defaultApp.appUiTheme ||
                savedAppSettings.customThemeColorArgb != defaultApp.customThemeColorArgb ||
                savedAppSettings.applyCustomColorEverywhere != defaultApp.applyCustomColorEverywhere ||
                savedAppSettings.libraryViewMode != defaultApp.libraryViewMode ||
                savedAppSettings.volumeButtonsTurnPage != defaultApp.volumeButtonsTurnPage ||
                savedAppSettings.tapToTurnEnabled != defaultApp.tapToTurnEnabled ||
                savedAppSettings.swipeToTurnEnabled != defaultApp.swipeToTurnEnabled ||
                savedAppSettings.invertTapZones != defaultApp.invertTapZones ||
                savedAppSettings.tapDeadZonePercent != defaultApp.tapDeadZonePercent ||
                savedAppSettings.showReaderProgressSlider != defaultApp.showReaderProgressSlider ||
                savedAppSettings.appLanguage != defaultApp.appLanguage

            return styleDiffers || appDiffers
        }
    }
}

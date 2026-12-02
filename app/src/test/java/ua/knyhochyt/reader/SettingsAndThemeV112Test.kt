package ua.knyhochyt.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.ui.reader.ReaderTapAction
import ua.knyhochyt.reader.ui.reader.ReaderTapZonePolicy
import ua.knyhochyt.reader.ui.settings.SettingsDraft
import ua.knyhochyt.reader.ui.theme.AppUiThemes
import ua.knyhochyt.reader.ui.theme.CustomThemePaletteGenerator
import ua.knyhochyt.reader.ui.theme.ReaderThemes

class SettingsAndThemeV112Test {

    @Test
    fun tapDeadZonePercentClampsToValidRangeAndFiltersEdgeTaps() {
        assertEquals(0, ReaderTapZonePolicy.clampDeadZonePercent(-15))
        assertEquals(0, ReaderTapZonePolicy.clampDeadZonePercent(0))
        assertEquals(18, ReaderTapZonePolicy.clampDeadZonePercent(18))
        assertEquals(40, ReaderTapZonePolicy.clampDeadZonePercent(40))
        assertEquals(40, ReaderTapZonePolicy.clampDeadZonePercent(75))

        val width = 1000f

        // 0% -> no horizontal dead zone at all; taps near left/right edge still turn pages
        assertFalse(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 1f, width = width, deadZonePercent = 0))
        assertFalse(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 999f, width = width, deadZonePercent = 0))
        assertEquals(
            ReaderTapAction.PREV_PAGE,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 5f,
                width = width,
                deadZonePercent = 0,
                tapToTurnEnabled = true,
                invertTapZones = false,
            ),
        )
        assertEquals(
            ReaderTapAction.NEXT_PAGE,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 995f,
                width = width,
                deadZonePercent = 0,
                tapToTurnEnabled = true,
                invertTapZones = false,
            ),
        )

        // 15% dead zone -> [0..150] and [850..1000] are ignored
        assertTrue(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 149f, width = width, deadZonePercent = 15))
        assertTrue(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 150f, width = width, deadZonePercent = 15))
        assertFalse(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 151f, width = width, deadZonePercent = 15))
        assertTrue(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 850f, width = width, deadZonePercent = 15))
        assertFalse(ReaderTapZonePolicy.isInHorizontalDeadZone(tapX = 849f, width = width, deadZonePercent = 15))

        assertEquals(
            ReaderTapAction.IGNORED_DEAD_ZONE,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 120f,
                width = width,
                deadZonePercent = 15,
                tapToTurnEnabled = true,
                invertTapZones = false,
            ),
        )
        assertEquals(
            ReaderTapAction.PREV_PAGE,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 220f,
                width = width,
                deadZonePercent = 15,
                tapToTurnEnabled = true,
                invertTapZones = false,
            ),
        )
        // Inverted tap zones swap left/right page turn actions
        assertEquals(
            ReaderTapAction.NEXT_PAGE,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 220f,
                width = width,
                deadZonePercent = 15,
                tapToTurnEnabled = true,
                invertTapZones = true,
            ),
        )
        // Center region toggles menu even at max 40% dead zone
        assertEquals(
            ReaderTapAction.TOGGLE_MENU,
            ReaderTapZonePolicy.resolveTapAction(
                tapX = 500f,
                width = width,
                deadZonePercent = 40,
                tapToTurnEnabled = true,
                invertTapZones = false,
            ),
        )
    }

    @Test
    fun hasNonDefaultSavedSettingsDetectsDefaultsCustomizedAndResetStates() {
        val defaultStyle = GlobalReaderStyleEntity()
        val defaultApp = AppSettingsState()

        // Pure defaults -> false
        assertFalse(SettingsDraft.hasNonDefaultSavedSettings(defaultStyle, defaultApp))

        // Non-resettable folder / onboarding / auto-add metadata alone should NOT trigger Reset button
        val withFolderOnly = defaultApp.copy(
            folderOnboardingCompleted = true,
            primaryFolderDisplayPath = "Download / Books",
            autoAddBooksOnLaunch = false,
        )
        assertFalse(SettingsDraft.hasNonDefaultSavedSettings(defaultStyle, withFolderOnly))

        // Customizing any saved reading style setting -> true
        assertTrue(
            SettingsDraft.hasNonDefaultSavedSettings(
                defaultStyle.copy(fontSizeSp = 22),
                withFolderOnly,
            ),
        )

        // Customizing dead zone -> true
        assertTrue(
            SettingsDraft.hasNonDefaultSavedSettings(
                defaultStyle,
                withFolderOnly.copy(tapDeadZonePercent = 20),
            ),
        )

        // Customizing theme color -> true
        val customizedTheme = withFolderOnly.copy(
            appUiTheme = AppUiThemes.CUSTOM_ID,
            customThemeColorArgb = 0xFF3A7D44.toInt(),
            applyCustomColorEverywhere = true,
        )
        assertTrue(SettingsDraft.hasNonDefaultSavedSettings(defaultStyle, customizedTheme))

        // After resetting back to defaults (preserving folder metadata) -> false again
        val afterResetApp = AppSettingsState(
            primaryFolderDisplayPath = customizedTheme.primaryFolderDisplayPath,
            folderOnboardingCompleted = customizedTheme.folderOnboardingCompleted,
            autoAddBooksOnLaunch = customizedTheme.autoAddBooksOnLaunch,
        )
        assertFalse(SettingsDraft.hasNonDefaultSavedSettings(GlobalReaderStyleEntity(), afterResetApp))

        // SettingsDraft tracks unsaved changes for the new v1.1.2 preferences
        val draft = SettingsDraft(defaultStyle, defaultApp.copy(tapDeadZonePercent = 12))
        assertTrue(draft.hasUnsavedChanges(defaultStyle, defaultApp))
    }

    @Test
    fun customThemePaletteEnsuresReadableContrastAndSoftReadingSurfaces() {
        // High-contrast ink on bright vs dark colors
        val brightYellow = Color(0xFFFFEB3B)
        val deepNavy = Color(0xFF102542)
        val onYellow = CustomThemePaletteGenerator.readableOnColor(brightYellow)
        val onNavy = CustomThemePaletteGenerator.readableOnColor(deepNavy)
        assertTrue(onYellow.luminance() < 0.1f)
        assertTrue(onNavy.luminance() > 0.8f)
        assertTrue(CustomThemePaletteGenerator.contrastRatio(brightYellow, onYellow) >= 4.5f)
        assertTrue(CustomThemePaletteGenerator.contrastRatio(deepNavy, onNavy) >= 4.5f)

        // Apply everywhere OFF: neutral reading page stays unchanged, UI uses custom accent
        val accentOnlyUi = AppUiThemes.resolve(
            themeId = AppUiThemes.CUSTOM_ID,
            systemDarkTheme = false,
            customColorArgb = 0xFF2E7D32.toInt(),
            applyCustomEverywhere = false,
        )
        val accentOnlyPage = ReaderThemes.resolvePagePalette(
            pageThemeId = ReaderThemes.CREAM_ID,
            appUiThemeId = AppUiThemes.CUSTOM_ID,
            customColorArgb = 0xFF2E7D32.toInt(),
            applyCustomEverywhere = false,
        )
        assertEquals(ReaderThemes.Cream.bg, accentOnlyPage.bg)
        assertEquals(AppUiThemes.SystemLight.bg, accentOnlyUi.bg)
        assertTrue(CustomThemePaletteGenerator.contrastRatio(accentOnlyUi.accent, accentOnlyUi.fabContent) >= 4.5f)

        // Apply everywhere ON with vivid neon green -> produces soft muted pastel reading surface (never raw neon)
        val neonGreenArgb = 0xFF00FF44.toInt()
        val neonReadingPage = ReaderThemes.resolvePagePalette(
            pageThemeId = ReaderThemes.CREAM_ID,
            appUiThemeId = AppUiThemes.CUSTOM_ID,
            customColorArgb = neonGreenArgb,
            applyCustomEverywhere = true,
        )
        assertFalse(neonReadingPage.isDark)
        val (_, bgSatLight, bgValLight) = CustomThemePaletteGenerator.colorToHsv(neonReadingPage.bg)
        assertTrue("Expected muted pastel saturation <= 0.15, got $bgSatLight", bgSatLight <= 0.15f)
        assertTrue("Expected soft high-value light background >= 0.90, got $bgValLight", bgValLight >= 0.90f)
        assertTrue(
            CustomThemePaletteGenerator.contrastRatio(neonReadingPage.text, neonReadingPage.bg) >= 7.0f,
        )

        // Apply everywhere ON with deep burgundy/navy -> produces calm dark tinted reading surface with crisp light text
        val darkReadingPage = ReaderThemes.resolvePagePalette(
            pageThemeId = ReaderThemes.CREAM_ID,
            appUiThemeId = AppUiThemes.CUSTOM_ID,
            customColorArgb = 0xFF1A237E.toInt(),
            applyCustomEverywhere = true,
        )
        assertTrue(darkReadingPage.isDark)
        val (_, bgSatDark, bgValDark) = CustomThemePaletteGenerator.colorToHsv(darkReadingPage.bg)
        assertTrue("Expected calm dark saturation <= 0.25, got $bgSatDark", bgSatDark <= 0.25f)
        assertTrue("Expected calm deep dark value <= 0.18, got $bgValDark", bgValDark <= 0.18f)
        assertTrue(
            CustomThemePaletteGenerator.contrastRatio(darkReadingPage.text, darkReadingPage.bg) >= 7.0f,
        )
        assertTrue(
            CustomThemePaletteGenerator.contrastRatio(darkReadingPage.accent, darkReadingPage.bg) >= 3.0f,
        )

        // Default custom color hex formatting sanity check
        assertEquals(7, CustomThemePaletteGenerator.formatHexRgb(AppPreferences.DEFAULT_CUSTOM_THEME_COLOR_ARGB).length)
    }
}

package ua.knyhochyt.reader.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import ua.knyhochyt.reader.data.local.AppPreferences
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shared color palette token contract used independently for:
 * 1) App UI Theme (Library, Settings, bars, dialogs, sheets) -> [AppUiThemes]
 * 2) Book Page Theme (Reading canvas & typography preview) -> [ReaderThemes]
 */
@Immutable
data class ReaderThemePalette(
    val id: String,
    val displayName: String,
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val border: Color,
    val overlay: Color,
    val pillBg: Color,
    val pillText: Color,
    val fabContent: Color,
    val shelfTop: Color,
    val shelfFront: Color,
    val shelfBorder: Color,
    val shelfShadow: Color,
    val folderBg: Color,
)

/**
 * Reading Page Themes (5 themes): Cream (default), White, Sepia, Dark, OLED Black.
 * Only affects the book reading page canvas and live typography preview.
 */
object ReaderThemes {
    const val CREAM_ID = "cream"
    const val WHITE_ID = "white"
    const val SEPIA_ID = "sepia"
    const val DARK_ID = "dark"
    const val OLED_ID = "oled"

    val Cream = ReaderThemePalette(
        id = CREAM_ID,
        displayName = "Кремова",
        isDark = false,
        bg = Color(0xFFF4EFE6),
        surface = Color(0xFFEAE3D5),
        surfaceElevated = Color(0xFFE1D8C7),
        text = Color(0xFF2C2925),
        muted = Color(0xFF6E685F),
        accent = Color(0xFF7A5C3E),
        accentSoft = Color(0x247A5C3E),
        border = Color(0x1C2C2925),
        overlay = Color(0x661C1914),
        pillBg = Color(0xFF2C2925),
        pillText = Color(0xFFF4EFE6),
        fabContent = Color(0xFFF4EFE6),
        shelfTop = Color(0xFFEFE9DD),
        shelfFront = Color(0xFFDDD4C3),
        shelfBorder = Color(0x1F2C2925),
        shelfShadow = Color(0x2E2C261C),
        folderBg = Color(0xFFE6DEC9),
    )

    val White = ReaderThemePalette(
        id = WHITE_ID,
        displayName = "Біла",
        isDark = false,
        bg = Color(0xFFFFFFFF),
        surface = Color(0xFFF5F5F5),
        surfaceElevated = Color(0xFFEBEBEB),
        text = Color(0xFF1A1A1A),
        muted = Color(0xFF616161),
        accent = Color(0xFF3B6699),
        accentSoft = Color(0x223B6699),
        border = Color(0x1A1A1A1A),
        overlay = Color(0x66121212),
        pillBg = Color(0xFF1A1A1A),
        pillText = Color(0xFFF8F8F8),
        fabContent = Color(0xFFF8F8F8),
        shelfTop = Color(0xFFF5F5F5),
        shelfFront = Color(0xFFE5E5E5),
        shelfBorder = Color(0x1C1A1A1A),
        shelfShadow = Color(0x26000000),
        folderBg = Color(0xFFEEEEEE),
    )

    val Sepia = ReaderThemePalette(
        id = SEPIA_ID,
        displayName = "Сепія",
        isDark = false,
        bg = Color(0xFFEBDDC5),
        surface = Color(0xFFDFCEB2),
        surfaceElevated = Color(0xFFD5C1A1),
        text = Color(0xFF352A1D),
        muted = Color(0xFF73614B),
        accent = Color(0xFF8A5A2B),
        accentSoft = Color(0x268A5A2B),
        border = Color(0x21352A1D),
        overlay = Color(0x7322180E),
        pillBg = Color(0xFF352A1D),
        pillText = Color(0xFFEBDDC5),
        fabContent = Color(0xFFF4EFE6),
        shelfTop = Color(0xFFE5D5B9),
        shelfFront = Color(0xFFCEB996),
        shelfBorder = Color(0x24352A1D),
        shelfShadow = Color(0x382D2010),
        folderBg = Color(0xFFDBC7A6),
    )

    val Dark = ReaderThemePalette(
        id = DARK_ID,
        displayName = "Темна",
        isDark = true,
        bg = Color(0xFF1C1B19),
        surface = Color(0xFF262522),
        surfaceElevated = Color(0xFF302E2A),
        text = Color(0xFFC9C3B8),
        muted = Color(0xFF8A8479),
        accent = Color(0xFFC49A6C),
        accentSoft = Color(0x29C49A6C),
        border = Color(0x1CC9C3B8),
        overlay = Color(0xA60A0A09),
        pillBg = Color(0xFF302E2A),
        pillText = Color(0xFFC9C3B8),
        fabContent = Color(0xFF1C1B19),
        shelfTop = Color(0xFF2B2926),
        shelfFront = Color(0xFF201F1C),
        shelfBorder = Color(0x17C9C3B8),
        shelfShadow = Color(0x8C000000),
        folderBg = Color(0xFF272522),
    )

    val Oled = ReaderThemePalette(
        id = OLED_ID,
        displayName = "OLED",
        isDark = true,
        bg = Color(0xFF000000),
        surface = Color(0xFF121211),
        surfaceElevated = Color(0xFF1C1C1A),
        text = Color(0xFFB5B0A6),
        muted = Color(0xFF757068),
        accent = Color(0xFFB88E60),
        accentSoft = Color(0x29B88E60),
        border = Color(0x1FB5B0A6),
        overlay = Color(0xC2000000),
        pillBg = Color(0xFF1C1C1A),
        pillText = Color(0xFFB5B0A6),
        fabContent = Color(0xFF121211),
        shelfTop = Color(0xFF171715),
        shelfFront = Color(0xFF0E0E0D),
        shelfBorder = Color(0x1AB5B0A6),
        shelfShadow = Color(0xD9000000),
        folderBg = Color(0xFF141412),
    )

    val all: List<ReaderThemePalette> = listOf(Cream, White, Sepia, Dark, Oled)

    fun fromId(themeId: String): ReaderThemePalette =
        all.firstOrNull { it.id == themeId } ?: Cream

    /**
     * Resolves the active reading page palette. When the custom App UI theme is selected AND
     * "Apply everywhere" is enabled, derives an eye-friendly muted reading page palette from
     * [customColorArgb]; otherwise keeps the neutral selected reading page preset.
     */
    fun resolvePagePalette(
        pageThemeId: String,
        appUiThemeId: String,
        customColorArgb: Int,
        applyCustomEverywhere: Boolean,
    ): ReaderThemePalette {
        if (appUiThemeId == AppUiThemes.CUSTOM_ID && applyCustomEverywhere) {
            return CustomThemePaletteGenerator.generateReadingPagePalette(customColorArgb)
        }
        return fromId(pageThemeId)
    }
}

/**
 * 6 Separate App UI Themes + Custom Color theme:
 * Cream (default), System (White Light / OLED Black Dark), Lavender, Sky Blue, Blue, Burgundy, Custom.
 */
object AppUiThemes {
    const val CREAM_ID = "cream"
    const val SYSTEM_ID = "system"
    const val LAVENDER_ID = "lavender"
    const val SKY_BLUE_ID = "sky_blue"
    const val BLUE_ID = "blue"
    const val BURGUNDY_ID = "burgundy"
    const val CUSTOM_ID = "custom"

    val allIds: List<String> = listOf(
        CREAM_ID,
        SYSTEM_ID,
        LAVENDER_ID,
        SKY_BLUE_ID,
        BLUE_ID,
        BURGUNDY_ID,
    )

    val Cream: ReaderThemePalette = ReaderThemes.Cream

    val SystemLight = ReaderThemePalette(
        id = SYSTEM_ID,
        displayName = "Як у системі",
        isDark = false,
        bg = Color(0xFFFFFFFF),
        surface = Color(0xFFF8F8F8),
        surfaceElevated = Color(0xFFEEEEEE),
        text = Color(0xFF1A1A1A),
        muted = Color(0xFF666666),
        accent = Color(0xFF2D6BE4),
        accentSoft = Color(0x1F2D6BE4),
        border = Color(0x1A1A1A1A),
        overlay = Color(0x66121212),
        pillBg = Color(0xFF1A1A1A),
        pillText = Color(0xFFF8F8F8),
        fabContent = Color(0xFFF8F8F8),
        shelfTop = Color(0xFFF6F6F6),
        shelfFront = Color(0xFFE5E5E5),
        shelfBorder = Color(0x1C1A1A1A),
        shelfShadow = Color(0x29000000),
        folderBg = Color(0xFFF0F0F0),
    )

    val SystemDark = ReaderThemePalette(
        id = SYSTEM_ID,
        displayName = "Як у системі",
        isDark = true,
        bg = Color(0xFF000000),
        surface = Color(0xFF121212),
        surfaceElevated = Color(0xFF1E1E1E),
        text = Color(0xFFE6E6E6),
        muted = Color(0xFF9A9A9A),
        accent = Color(0xFFB88E60),
        accentSoft = Color(0x2EB88E60),
        border = Color(0x21E6E6E6),
        overlay = Color(0xC2000000),
        pillBg = Color(0xFF1E1E1E),
        pillText = Color(0xFFE6E6E6),
        fabContent = Color(0xFF121212),
        shelfTop = Color(0xFF181818),
        shelfFront = Color(0xFF0E0E0E),
        shelfBorder = Color(0x1CE6E6E6),
        shelfShadow = Color(0xD9000000),
        folderBg = Color(0xFF161616),
    )

    val Lavender = ReaderThemePalette(
        id = LAVENDER_ID,
        displayName = "Лавандова",
        isDark = false,
        bg = Color(0xFFD8CCF0),
        surface = Color(0xFFC7B6E8),
        surfaceElevated = Color(0xFFBBA7E0),
        text = Color(0xFF261C38),
        muted = Color(0xFF564770),
        accent = Color(0xFF7E57C2),
        accentSoft = Color(0x2E7E57C2),
        border = Color(0x24261C38),
        overlay = Color(0x701A1229),
        pillBg = Color(0xFF261C38),
        pillText = Color(0xFFECE6F7),
        fabContent = Color(0xFFF3EEFA),
        shelfTop = Color(0xFFD0C1EC),
        shelfFront = Color(0xFFC7B6E8),
        shelfBorder = Color(0x24261C38),
        shelfShadow = Color(0x38261C38),
        folderBg = Color(0xFFCEBFE9),
    )

    val SkyBlue = ReaderThemePalette(
        id = SKY_BLUE_ID,
        displayName = "Блакитна",
        isDark = false,
        bg = Color(0xFFBFE2FF),
        surface = Color(0xFF99CEFF),
        surfaceElevated = Color(0xFF88C3FB),
        text = Color(0xFF102A43),
        muted = Color(0xFF33577A),
        accent = Color(0xFF2678D8),
        accentSoft = Color(0x2B2678D8),
        border = Color(0x24102A43),
        overlay = Color(0x6E0B1D2E),
        pillBg = Color(0xFF102A43),
        pillText = Color(0xFFE6F3FF),
        fabContent = Color(0xFFEEF7FF),
        shelfTop = Color(0xFFAED9FF),
        shelfFront = Color(0xFF99CEFF),
        shelfBorder = Color(0x24102A43),
        shelfShadow = Color(0x33102A43),
        folderBg = Color(0xFFA7D4FE),
    )

    val Blue = ReaderThemePalette(
        id = BLUE_ID,
        displayName = "Синя",
        isDark = true,
        bg = Color(0xFF3A5A80),
        surface = Color(0xFF2E4A6B),
        surfaceElevated = Color(0xFF456790),
        text = Color(0xFFEEF4FA),
        muted = Color(0xFFB8CCE0),
        accent = Color(0xFF2D6BE4),
        accentSoft = Color(0x472D6BE4),
        border = Color(0x29EEF4FA),
        overlay = Color(0x99122030),
        pillBg = Color(0xFF223954),
        pillText = Color(0xFFEEF4FA),
        fabContent = Color(0xFFEEF4FA),
        shelfTop = Color(0xFF345276),
        shelfFront = Color(0xFF2E4A6B),
        shelfBorder = Color(0x24EEF4FA),
        shelfShadow = Color(0x730E1C2B),
        folderBg = Color(0xFF325073),
    )

    val Burgundy = ReaderThemePalette(
        id = BURGUNDY_ID,
        displayName = "Бургунді",
        isDark = true,
        bg = Color(0xFF3B1822),
        surface = Color(0xFF2C1018),
        surfaceElevated = Color(0xFF4B212D),
        text = Color(0xFFF3E6E8),
        muted = Color(0xFFC5A4AC),
        accent = Color(0xFF6E3242),
        accentSoft = Color(0x526E3242),
        border = Color(0x29F3E6E8),
        overlay = Color(0xA61A090E),
        pillBg = Color(0xFF240C13),
        pillText = Color(0xFFF3E6E8),
        fabContent = Color(0xFFF3E6E8),
        shelfTop = Color(0xFF34141D),
        shelfFront = Color(0xFF2C1018),
        shelfBorder = Color(0x24F3E6E8),
        shelfShadow = Color(0x80120408),
        folderBg = Color(0xFF32131C),
    )

    fun resolve(
        themeId: String,
        systemDarkTheme: Boolean,
        customColorArgb: Int = AppPreferences.DEFAULT_CUSTOM_THEME_COLOR_ARGB,
        applyCustomEverywhere: Boolean = false,
    ): ReaderThemePalette = when (themeId) {
        SYSTEM_ID -> if (systemDarkTheme) SystemDark else SystemLight
        LAVENDER_ID -> Lavender
        SKY_BLUE_ID -> SkyBlue
        BLUE_ID -> Blue
        BURGUNDY_ID -> Burgundy
        CUSTOM_ID -> CustomThemePaletteGenerator.generateUiPalette(
            colorArgb = customColorArgb,
            systemDarkTheme = systemDarkTheme,
            applyEverywhere = applyCustomEverywhere,
        )

        else -> Cream
    }
}

/**
 * Pure Kotlin HSV math & luminance-aware palette generator for user-selected custom theme colors.
 * Guarantees legible contrast on buttons, accents, and surfaces, and ensures reading backgrounds
 * are always soft muted pastels or calm deep dark shades (never raw neon or oversaturated).
 */
object CustomThemePaletteGenerator {

    private val DarkInk = Color(0xFF181614)
    private val LightInk = Color(0xFFF6F3EE)

    /**
     * Pure Kotlin RGB (0..1) to HSV (`hue` in 0..360, `saturation` in 0..1, `value` in 0..1).
     */
    fun colorToHsv(color: Color): Triple<Float, Float, Float> {
        val r = color.red
        val g = color.green
        val b = color.blue
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val hue = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC <= 1e-5f) 0f else (delta / maxC).coerceIn(0f, 1f)
        val value = maxC.coerceIn(0f, 1f)
        return Triple(hue, sat, value)
    }

    /**
     * Pure Kotlin HSV (`hue` in 0..360, `saturation` in 0..1, `value` in 0..1) to opaque [Color].
     */
    fun hsvToColor(hue: Float, saturation: Float, value: Float): Color {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)

        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = 1f,
        )
    }

    /**
     * WCAG 2.1 relative contrast ratio between two opaque colors (range 1.0..21.0).
     */
    fun contrastRatio(first: Color, second: Color): Float {
        val l1 = max(first.luminance(), second.luminance())
        val l2 = min(first.luminance(), second.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    /**
     * Picks high-contrast foreground ink for text/icons rendered on top of [background].
     */
    fun readableOnColor(background: Color): Color =
        if (background.luminance() > 0.36f) DarkInk else LightInk

    fun formatHexRgb(colorArgb: Int): String {
        val rgb = colorArgb and 0xFFFFFF
        return "#%06X".format(rgb)
    }

    fun colorToOpaqueArgb(color: Color): Int = (color.toArgb() and 0x00FFFFFF) or 0xFF000000.toInt()

    /**
     * Generates the App UI palette for a custom chosen color:
     * - When [applyEverywhere] is `false`: keeps clean neutral chrome (respecting [systemDarkTheme])
     *   and uses the chosen color as the primary accent with guaranteed readable contrast.
     * - When [applyEverywhere] is `true`: creates a full harmonious palette tinted with muted
     *   pastel (light) or calm deep dark (dark) surfaces derived from the chosen color.
     */
    fun generateUiPalette(
        colorArgb: Int,
        systemDarkTheme: Boolean,
        applyEverywhere: Boolean,
    ): ReaderThemePalette {
        val chosen = Color(colorArgb or 0xFF000000.toInt())
        if (!applyEverywhere) {
            val neutralBase = if (systemDarkTheme) AppUiThemes.SystemDark else AppUiThemes.SystemLight
            val accent = ensureAccentContrast(chosen = chosen, surfaceBg = neutralBase.bg, isDarkBg = neutralBase.isDark)
            return neutralBase.copy(
                id = AppUiThemes.CUSTOM_ID,
                displayName = "Власний колір",
                accent = accent,
                accentSoft = accent.copy(alpha = if (neutralBase.isDark) 0.24f else 0.16f),
                fabContent = readableOnColor(accent),
            )
        }
        return generateTintedFullPalette(chosen = chosen, readingPageSoftness = false)
    }

    /**
     * Generates an eye-friendly reading page palette when "Apply everywhere" is enabled.
     * Uses extra-soft desaturated pastel or calm deep dark backgrounds with high-contrast text.
     */
    fun generateReadingPagePalette(colorArgb: Int): ReaderThemePalette {
        val chosen = Color(colorArgb or 0xFF000000.toInt())
        return generateTintedFullPalette(chosen = chosen, readingPageSoftness = true)
    }

    private fun generateTintedFullPalette(
        chosen: Color,
        readingPageSoftness: Boolean,
    ): ReaderThemePalette {
        val (h, s, _) = colorToHsv(chosen)
        val isDark = chosen.luminance() < 0.26f

        return if (isDark) {
            val bgSat = if (readingPageSoftness) (s * 0.28f).coerceIn(0.04f, 0.20f) else (s * 0.36f).coerceIn(0.06f, 0.28f)
            val bg = hsvToColor(h, bgSat, if (readingPageSoftness) 0.11f else 0.13f)
            val surface = hsvToColor(h, (bgSat * 0.96f).coerceIn(0.04f, 0.26f), 0.17f)
            val surfaceElevated = hsvToColor(h, (bgSat * 0.92f).coerceIn(0.04f, 0.24f), 0.22f)
            val text = hsvToColor(h, (s * 0.10f).coerceAtMost(0.07f), 0.90f)
            val muted = hsvToColor(h, (s * 0.16f).coerceAtMost(0.12f), 0.65f)
            val accent = ensureAccentContrast(chosen = chosen, surfaceBg = bg, isDarkBg = true)
            val fabContent = readableOnColor(accent)

            ReaderThemePalette(
                id = AppUiThemes.CUSTOM_ID,
                displayName = "Власний колір",
                isDark = true,
                bg = bg,
                surface = surface,
                surfaceElevated = surfaceElevated,
                text = text,
                muted = muted,
                accent = accent,
                accentSoft = accent.copy(alpha = 0.24f),
                border = text.copy(alpha = 0.15f),
                overlay = Color(0xA6080808),
                pillBg = surfaceElevated,
                pillText = text,
                fabContent = fabContent,
                shelfTop = hsvToColor(h, bgSat, 0.19f),
                shelfFront = hsvToColor(h, bgSat, 0.15f),
                shelfBorder = text.copy(alpha = 0.12f),
                shelfShadow = Color(0x8C000000),
                folderBg = hsvToColor(h, bgSat, 0.18f),
            )
        } else {
            val bgSat = if (readingPageSoftness) (s * 0.13f).coerceIn(0.02f, 0.10f) else (s * 0.18f).coerceIn(0.03f, 0.14f)
            val bg = hsvToColor(h, bgSat, if (readingPageSoftness) 0.96f else 0.95f)
            val surface = hsvToColor(h, (bgSat * 1.25f).coerceIn(0.04f, 0.18f), 0.91f)
            val surfaceElevated = hsvToColor(h, (bgSat * 1.40f).coerceIn(0.05f, 0.21f), 0.87f)
            val text = hsvToColor(h, (s * 0.25f).coerceAtMost(0.20f), 0.16f)
            val muted = hsvToColor(h, (s * 0.22f).coerceAtMost(0.18f), 0.42f)
            val accent = ensureAccentContrast(chosen = chosen, surfaceBg = bg, isDarkBg = false)
            val fabContent = readableOnColor(accent)

            ReaderThemePalette(
                id = AppUiThemes.CUSTOM_ID,
                displayName = "Власний колір",
                isDark = false,
                bg = bg,
                surface = surface,
                surfaceElevated = surfaceElevated,
                text = text,
                muted = muted,
                accent = accent,
                accentSoft = accent.copy(alpha = 0.16f),
                border = text.copy(alpha = 0.13f),
                overlay = Color(0x66121212),
                pillBg = text,
                pillText = bg,
                fabContent = fabContent,
                shelfTop = hsvToColor(h, (bgSat * 1.15f).coerceIn(0.03f, 0.16f), 0.92f),
                shelfFront = hsvToColor(h, (bgSat * 1.35f).coerceIn(0.04f, 0.19f), 0.86f),
                shelfBorder = text.copy(alpha = 0.14f),
                shelfShadow = text.copy(alpha = 0.22f),
                folderBg = hsvToColor(h, (bgSat * 1.20f).coerceIn(0.04f, 0.17f), 0.89f),
            )
        }
    }

    private fun ensureAccentContrast(
        chosen: Color,
        surfaceBg: Color,
        isDarkBg: Boolean,
    ): Color {
        val targetContrast = 3.2f
        if (contrastRatio(chosen, surfaceBg) >= targetContrast) return chosen
        val (h, s, v) = colorToHsv(chosen)
        var curS = s
        var curV = v
        repeat(14) {
            if (isDarkBg) {
                curV = (curV + 0.10f).coerceAtMost(0.96f)
                if (curV >= 0.86f) {
                    curS = (curS - 0.08f).coerceAtLeast(0.16f)
                }
            } else {
                curV = (curV - 0.09f).coerceAtLeast(0.14f)
                if (curS > 0.08f) {
                    curS = (curS + 0.04f).coerceAtMost(0.85f)
                }
            }
            val candidate = hsvToColor(hue = h, saturation = curS, value = curV)
            if (contrastRatio(candidate, surfaceBg) >= targetContrast) {
                return candidate
            }
        }
        return hsvToColor(hue = h, saturation = curS, value = curV)
    }
}

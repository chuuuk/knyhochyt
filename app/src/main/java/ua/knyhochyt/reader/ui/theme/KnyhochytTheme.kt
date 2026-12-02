package ua.knyhochyt.reader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Active App UI Theme palette (Library, App Settings, top/bottom bars, dialogs, sheets).
 */
val LocalReaderPalette = staticCompositionLocalOf { AppUiThemes.Cream }

/**
 * Active Book Page Theme palette (Reading page canvas, book text, footnotes in prose, footer).
 * Completely independent from [LocalReaderPalette].
 */
val LocalBookPagePalette = staticCompositionLocalOf { ReaderThemes.Cream }

private val KnyhochytTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun KnyhochytTheme(
    appUiPalette: ReaderThemePalette,
    bookPagePalette: ReaderThemePalette,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (appUiPalette.isDark) {
        darkColorScheme(
            primary = appUiPalette.accent,
            onPrimary = appUiPalette.fabContent,
            primaryContainer = appUiPalette.accentSoft,
            onPrimaryContainer = appUiPalette.accent,
            secondary = appUiPalette.muted,
            onSecondary = appUiPalette.bg,
            background = appUiPalette.bg,
            onBackground = appUiPalette.text,
            surface = appUiPalette.surface,
            onSurface = appUiPalette.text,
            surfaceVariant = appUiPalette.surfaceElevated,
            onSurfaceVariant = appUiPalette.muted,
            outline = appUiPalette.border,
        )
    } else {
        lightColorScheme(
            primary = appUiPalette.accent,
            onPrimary = appUiPalette.fabContent,
            primaryContainer = appUiPalette.accentSoft,
            onPrimaryContainer = appUiPalette.accent,
            secondary = appUiPalette.muted,
            onSecondary = appUiPalette.bg,
            background = appUiPalette.bg,
            onBackground = appUiPalette.text,
            surface = appUiPalette.surface,
            onSurface = appUiPalette.text,
            surfaceVariant = appUiPalette.surfaceElevated,
            onSurfaceVariant = appUiPalette.muted,
            outline = appUiPalette.border,
        )
    }

    CompositionLocalProvider(
        LocalReaderPalette provides appUiPalette,
        LocalBookPagePalette provides bookPagePalette,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KnyhochytTypography,
            content = content,
        )
    }
}

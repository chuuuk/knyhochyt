package ua.knyhochyt.reader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.data.pagination.MeasuredParagraphLines
import ua.knyhochyt.reader.data.pagination.PaginationConfig
import ua.knyhochyt.reader.data.pagination.ParagraphLineMeasurer
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import kotlin.math.roundToInt

/**
 * Exact Compose TextMeasurer-backed line measurer using the real bundled PT Serif / PT Sans fonts,
 * exact TextStyle, TextIndent, and device Density. Uses cacheSize = 0 so it is safe to run off the
 * main thread on Dispatchers.Default with zero memory bloat.
 */
class ComposeParagraphLineMeasurer(
    fontFamilyResolver: FontFamily.Resolver,
    private val density: Density,
    layoutDirection: LayoutDirection,
) : ParagraphLineMeasurer {

    private val textMeasurer = TextMeasurer(
        defaultFontFamilyResolver = fontFamilyResolver,
        defaultDensity = density,
        defaultLayoutDirection = layoutDirection,
        cacheSize = 0,
    )

    override fun measureParagraph(
        text: String,
        isContinuation: Boolean,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): MeasuredParagraphLines {
        val maxWidthPx = (usableWidthDp * density.density).roundToInt().coerceAtLeast(100)
        val style = TextStyle(
            fontFamily = ReaderFonts.resolve(config.fontFamily),
            fontSize = config.fontSizeSp.sp,
            lineHeight = (config.fontSizeSp * config.lineHeightMultiplier).sp,
            textAlign = TextAlign.Justify,
            textIndent = if (isContinuation) {
                TextIndent.None
            } else {
                TextIndent(firstLine = (config.fontSizeSp * 1.35f).sp)
            },
        )

        val layout = textMeasurer.measure(
            text = AnnotatedString(text),
            style = style,
            constraints = Constraints(maxWidth = maxWidthPx),
        )

        val lineCount = layout.lineCount
        val lines = ArrayList<String>(lineCount)
        val bottomsDp = ArrayList<Float>(lineCount)

        for (i in 0 until lineCount) {
            val start = layout.getLineStart(i).coerceIn(0, text.length)
            val end = layout.getLineEnd(i, visibleEnd = true).coerceIn(start, text.length)
            lines.add(text.substring(start, end).trim())
            bottomsDp.add(layout.getLineBottom(i) / density.density)
        }

        return MeasuredParagraphLines(lines = lines, lineBottomsDp = bottomsDp)
    }

    override fun measureHeadingHeightDp(
        title: String,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): Float {
        if (title.isBlank()) return 0f
        val maxWidthPx = (usableWidthDp * density.density).roundToInt().coerceAtLeast(100)
        val headingSp = config.fontSizeSp + 4
        val style = TextStyle(
            fontFamily = ReaderFonts.resolve(config.fontFamily),
            fontWeight = FontWeight.SemiBold,
            fontSize = headingSp.sp,
            lineHeight = (headingSp * 1.32f).sp,
        )
        val layout = textMeasurer.measure(
            text = AnnotatedString(title),
            style = style,
            constraints = Constraints(maxWidth = maxWidthPx),
        )
        return layout.size.height / density.density
    }
}

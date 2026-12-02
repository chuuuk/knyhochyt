package ua.knyhochyt.reader.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.ReaderFontFamily

/**
 * Bundled eye-friendly Cyrillic fonts (PT Serif & PT Sans) packaged in res/font/.
 */
object ReaderFonts {
    val Serif: FontFamily = FontFamily(
        Font(R.font.pt_serif_regular, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.pt_serif_bold, FontWeight.SemiBold, FontStyle.Normal),
        Font(R.font.pt_serif_bold, FontWeight.Bold, FontStyle.Normal),
        Font(R.font.pt_serif_italic, FontWeight.Normal, FontStyle.Italic),
    )

    val Sans: FontFamily = FontFamily(
        Font(R.font.pt_sans_regular, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.pt_sans_bold, FontWeight.Medium, FontStyle.Normal),
        Font(R.font.pt_sans_bold, FontWeight.SemiBold, FontStyle.Normal),
        Font(R.font.pt_sans_bold, FontWeight.Bold, FontStyle.Normal),
        Font(R.font.pt_sans_italic, FontWeight.Normal, FontStyle.Italic),
    )

    fun resolve(fontFamily: ReaderFontFamily): FontFamily = when (fontFamily) {
        ReaderFontFamily.SERIF -> Serif
        ReaderFontFamily.SANS_SERIF -> Sans
    }
}

package ua.knyhochyt.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.ui.components.ReaderAppearanceControls
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString

/**
 * In-Reader Text Appearance Bottom Sheet («Вигляд тексту» / «Text appearance»):
 * Uses shared redesigned controls (5 Page Color cards, sleek continuous thin sliders,
 * circular A−/A+ buttons, clean Serif/Sans buttons) plus the bottom "Пошук у книзі" action.
 */
@Composable
fun ReaderSettingsSheet(
    style: GlobalReaderStyleEntity,
    onDismiss: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onSetWarmFilter: (Int) -> Unit,
    onSelectFontFamily: (ReaderFontFamily) -> Unit,
    onSetFontSize: (Int) -> Unit,
    onSetLineHeight: (Float) -> Unit,
    onSetSideMargin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val sheetShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
                .background(palette.surface)
                .border(width = 1.dp, color = palette.border, shape = sheetShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // Sheet Header: "Вигляд тексту"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = appString(R.string.reader_text_appearance_title),
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = appString(R.string.cd_close),
                        tint = palette.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Shared Redesigned Appearance Controls
            ReaderAppearanceControls(
                style = style,
                onSelectTheme = onSelectTheme,
                onSetWarmFilter = onSetWarmFilter,
                onSelectFontFamily = onSelectFontFamily,
                onSetFontSize = onSetFontSize,
                onSetLineHeight = onSetLineHeight,
                onSetSideMargin = onSetSideMargin,
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Bottom Action Button: "Пошук у книзі" / "Search in book"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = appString(R.string.settings_search_in_book),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = palette.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

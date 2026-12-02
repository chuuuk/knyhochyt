package ua.knyhochyt.reader.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import java.io.File

/**
 * Compact List view card for Library Screen ("Список").
 * Shows 2:3 cover thumbnail, title, author, series info, format, progress, and thin progress bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookListItem(
    book: BookEntity,
    isActive: Boolean,
    currentAppLaunchCount: Int = 0,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val haptic = LocalHapticFeedback.current
    val genPalette = remember(book.id, book.title, book.author) { generatedCoverPaletteFor(book) }
    val hasCoverFile = remember(book.coverPath) {
        book.coverPath != null && File(book.coverPath).exists()
    }
    val pct = book.progressPercent
    val isFinished = book.status == BookStatus.FINISHED || pct >= 100
    val showNewBadge = book.shouldShowNewBadge(currentAppLaunchCount)
    val showProgressPercent = !isFinished && !showNewBadge && (book.status == BookStatus.READING || pct > 0)

    val cardShape = RoundedCornerShape(12.dp)
    val thumbShape = RoundedCornerShape(5.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(palette.surface)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) palette.accent else palette.border,
                shape = cardShape,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cover thumbnail (2:3)
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(66.dp)
                .clip(thumbShape)
                .background(Brush.linearGradient(listOf(genPalette.top, genPalette.bottom))),
            contentAlignment = Alignment.Center,
        ) {
            if (hasCoverFile) {
                AsyncImage(
                    model = File(book.coverPath!!),
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    text = book.title.take(2).uppercase(),
                    color = Color(0xFFE5DFD3),
                    fontFamily = ReaderFonts.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }

        // Metadata + progress bar
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = book.title,
                color = palette.text,
                fontFamily = ReaderFonts.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = book.author,
                color = palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (!book.seriesName.isNullOrBlank()) {
                val seriesText = if (book.seriesIndex != null) {
                    "${book.seriesName} • #${book.seriesIndex}"
                } else {
                    book.seriesName
                }
                Text(
                    text = seriesText,
                    color = palette.accent,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceElevated),
                ) {
                    if (pct > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(pct / 100f)
                                .background(palette.accent),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val hasStatusIndicator = isFinished || showNewBadge || showProgressPercent
                    if (isFinished) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = appString(R.string.library_status_finished),
                            tint = palette.accent,
                            modifier = Modifier.size(13.dp),
                        )
                    } else if (showNewBadge || showProgressPercent) {
                        Text(
                            text = if (showNewBadge) appString(R.string.library_status_new) else "$pct%",
                            color = palette.muted,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                        )
                    }
                    Text(
                        text = if (hasStatusIndicator) "• ${book.format.name}" else book.format.name,
                        color = palette.muted.copy(alpha = 0.8f),
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

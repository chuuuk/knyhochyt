package ua.knyhochyt.reader.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.abs

internal data class GeneratedCoverPalette(
    val top: Color,
    val bottom: Color,
    val accent: Color,
    val styleIndex: Int,
)

private val CoverPalettes = listOf(
    GeneratedCoverPalette(Color(0xFF37474F), Color(0xFF1E272C), Color(0xFFC9A87C), 0), // Arch
    GeneratedCoverPalette(Color(0xFF4A3F35), Color(0xFF26201A), Color(0xFFD1AA74), 1), // Lines
    GeneratedCoverPalette(Color(0xFF47503E), Color(0xFF252B20), Color(0xFFC9B37E), 2), // Circle
    GeneratedCoverPalette(Color(0xFF523A2E), Color(0xFF2B1D16), Color(0xFFD4A872), 3), // Frame
    GeneratedCoverPalette(Color(0xFF47302C), Color(0xFF241715), Color(0xFFCCA06B), 3),
    GeneratedCoverPalette(Color(0xFF323942), Color(0xFF1B2026), Color(0xFFC09D71), 0),
    GeneratedCoverPalette(Color(0xFF2F3F36), Color(0xFF17211C), Color(0xFFC7A972), 1),
    GeneratedCoverPalette(Color(0xFF704E2E), Color(0xFF3A2614), Color(0xFFE0C49A), 2),
    GeneratedCoverPalette(Color(0xFF3A4654), Color(0xFF1F262E), Color(0xFFD9BC7E), 2),
    GeneratedCoverPalette(Color(0xFF4C4637), Color(0xFF27241C), Color(0xFFD4B47B), 1),
)

internal fun generatedCoverPaletteFor(book: BookEntity): GeneratedCoverPalette {
    val idx = abs(book.title.hashCode() + book.author.hashCode()) % CoverPalettes.size
    return CoverPalettes[idx]
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfBookCard(
    book: BookEntity,
    isActive: Boolean,
    showSeriesBadge: Boolean,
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

    val cardShape = RoundedCornerShape(
        topStart = 5.dp,
        topEnd = 5.dp,
        bottomStart = 2.dp,
        bottomEnd = 2.dp,
    )

    val borderModifier = if (isActive) {
        Modifier.border(width = 1.5.dp, color = palette.accent, shape = cardShape)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .shadow(
                elevation = 5.dp,
                shape = cardShape,
                ambientColor = palette.shelfShadow,
                spotColor = palette.shelfShadow,
            )
            .clip(cardShape)
            .then(borderModifier)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        if (hasCoverFile) {
            AsyncImage(
                model = File(book.coverPath!!),
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            GeneratedBookCoverBackground(
                genPalette = genPalette,
                title = book.title,
                author = book.author,
            )
        }

        // Subtle left spine shading for realistic book depth
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(6.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0x47000000),
                            Color(0x14C9C3B8),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        // Top badges: optional series index (#1) on left, status / percentage pill on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            if (showSeriesBadge && book.seriesIndex != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xB812110F))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "#${book.seriesIndex}",
                        color = genPalette.accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 11.sp,
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            if (isFinished || showNewBadge || showProgressPercent) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xAD12110F))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isFinished) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = appString(R.string.library_status_finished),
                            tint = genPalette.accent,
                            modifier = Modifier.size(11.dp),
                        )
                    } else {
                        Text(
                            text = if (showNewBadge) appString(R.string.library_status_new) else "$pct%",
                            color = Color(0xFFDDD6C9),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 11.sp,
                        )
                    }
                }
            }
        }

        // Thin 3dp reading progress bar at the bottom edge of the cover
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(3.dp)
                .background(Color(0x59000000)),
        ) {
            if (pct > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(pct / 100f)
                        .background(genPalette.accent),
                )
            }
        }
    }
}

@Composable
internal fun GeneratedBookCoverBackground(
    genPalette: GeneratedCoverPalette,
    title: String,
    author: String,
) {
    val surname = remember(author) {
        author.trim().split(" ").lastOrNull().orEmpty().ifBlank { author }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(genPalette.top, genPalette.bottom),
                ),
            ),
    ) {
        // Minimalist geometric cover motif (arch / lines / circle / frame)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val accentColor = genPalette.accent
            when (genPalette.styleIndex) {
                0 -> { // Arch
                    val inset = 10.dp.toPx()
                    val topOffset = 10.dp.toPx()
                    val bottomOffset = 16.dp.toPx()
                    val w = size.width - inset * 2
                    val h = size.height - topOffset - bottomOffset
                    if (w > 0f && h > 0f) {
                        drawRoundRect(
                            color = accentColor.copy(alpha = 0.17f),
                            topLeft = Offset(inset, topOffset),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(w / 2f, w / 2f),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }

                1 -> { // Subtle bottom rule line
                    val inset = 10.dp.toPx()
                    val y = size.height - 20.dp.toPx()
                    drawLine(
                        color = accentColor.copy(alpha = 0.25f),
                        start = Offset(inset, y),
                        end = Offset(size.width - inset, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                2 -> { // Top-right circle
                    val radius = 28.dp.toPx()
                    drawCircle(
                        color = accentColor.copy(alpha = 0.20f),
                        radius = radius,
                        center = Offset(size.width - 6.dp.toPx(), 6.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                }

                else -> { // Thin literary frame
                    val inset = 6.dp.toPx()
                    drawRoundRect(
                        color = accentColor.copy(alpha = 0.16f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2, size.height - inset * 2),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }

        // Muted parchment typography (strictly no pure #FFFFFF)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 10.dp, end = 8.dp, bottom = 10.dp),
        ) {
            Text(
                text = title,
                color = Color(0xFFE5DFD3),
                fontFamily = ReaderFonts.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                lineHeight = 13.5.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = surname,
                color = Color(0xFFB5AEA2),
                fontFamily = ReaderFonts.Sans,
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

package ua.knyhochyt.reader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.roundToInt

/**
 * Decides whether the reader bottom bar displays chapter progress + total book pages
 * ("Стор. 1/44 · 290") or simple book page progress ("Стор. 1 / 290").
 * - Chaptered formats (EPUB, FB2): always show chapter + total pages (unless single chapter == total).
 * - Multi-chapter TXT: show chapter + total pages when chapter count > 1 and differs from total.
 * - Non-chaptered formats (PDF, single-block TXT): show only global "Стор. 1 / 290" without duplication.
 */
object ReaderPageCounterPolicy {
    fun shouldShowChapterAndTotal(
        format: BookFormat,
        chapterCount: Int,
        totalPagesInChapter: Int,
        totalPages: Int,
    ): Boolean = when (format) {
        BookFormat.PDF -> false
        BookFormat.EPUB, BookFormat.FB2 -> chapterCount > 1 || totalPagesInChapter != totalPages
        BookFormat.TXT -> chapterCount > 1 && totalPagesInChapter != totalPages
    }
}

@Composable
fun ReaderTopMenuBar(
    bookTitle: String,
    tocOpen: Boolean,
    settingsOpen: Boolean,
    onOpenLibrary: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val settingsDesc = appString(R.string.cd_reader_settings)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left: Library button
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceElevated)
                    .clickable(onClick = onOpenLibrary)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocalLibrary,
                    contentDescription = null,
                    tint = palette.text,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = appString(R.string.library_title),
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                )
            }

            // Center: Clickable Book Title with subtle downward chevron -> opens TOC ("Зміст")
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (tocOpen) palette.accentSoft else Color.Transparent)
                    .clickable(onClick = onOpenToc)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = bookTitle,
                    color = if (tocOpen) palette.accent else palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = appString(R.string.cd_toc),
                    tint = if (tocOpen) palette.accent else palette.muted,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(16.dp),
                )
            }

            // Right: Clean typographic "Aa" button opening Text Appearance sheet
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (settingsOpen) palette.accentSoft else palette.surfaceElevated)
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 11.dp)
                    .semantics { contentDescription = settingsDesc },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Aa",
                    color = if (settingsOpen) palette.accent else palette.text,
                    fontFamily = ReaderFonts.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.border),
        )
    }
}

@Composable
fun ReaderBottomMenuBar(
    chapterTitle: String,
    pageInChapter: Int,
    totalPagesInChapter: Int,
    displayedPage: Int,
    totalPages: Int,
    showChapterAndTotal: Boolean,
    showProgressSlider: Boolean,
    canStepPrevChapter: Boolean,
    canStepNextChapter: Boolean,
    onStepPrevChapter: () -> Unit,
    onStepNextChapter: () -> Unit,
    onSliderChange: (Int) -> Unit,
    onSliderCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val safeTotal = totalPages.coerceAtLeast(1)
    val safePage = displayedPage.coerceIn(1, safeTotal)
    val safeChTotal = totalPagesInChapter.coerceAtLeast(1)
    val safeChPage = pageInChapter.coerceIn(1, safeChTotal)
    val percent = ((safePage.toFloat() / safeTotal.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    val pageCounterText = if (showChapterAndTotal) {
        appString(
            R.string.reader_footer_chapter_and_total_fmt,
            safeChPage,
            safeChTotal,
            safeTotal,
        )
    } else {
        appString(
            R.string.reader_footer_pages_fmt,
            safePage,
            safeTotal,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.surface)
            .navigationBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.border),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            // Symmetrical 3-column info row (Left: chapter, Center: page counter, Right: book %)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = chapterTitle,
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = pageCounterText,
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                Text(
                    text = "$percent%",
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }

            if (showProgressSlider) {
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = canStepPrevChapter, onClick = onStepPrevChapter),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronLeft,
                            contentDescription = appString(R.string.cd_prev_chapter),
                            tint = if (canStepPrevChapter) palette.muted else palette.muted.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    ThinReaderProgressSlider(
                        value = safePage,
                        max = safeTotal,
                        onValueChange = onSliderChange,
                        onValueCommit = onSliderCommit,
                        modifier = Modifier.weight(1f),
                    )

                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = canStepNextChapter, onClick = onStepNextChapter),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = appString(R.string.cd_next_chapter),
                            tint = if (canStepNextChapter) palette.muted else palette.muted.copy(alpha = 0.3f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinReaderProgressSlider(
    value: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
    onValueCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var lastDraggedPage by remember(value) { mutableFloatStateOf(value.toFloat()) }

    fun pageForX(x: Float): Int {
        val fraction = (x / trackWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return (1 + fraction * (max - 1)).roundToInt().coerceIn(1, max)
    }

    val fraction = if (max <= 1) 1f else ((value - 1).toFloat() / (max - 1).toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(24.dp)
            .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(max) {
                detectTapGestures { offset ->
                    val target = pageForX(offset.x)
                    onValueChange(target)
                    onValueCommit(target)
                }
            }
            .pointerInput(max) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val target = pageForX(offset.x)
                        lastDraggedPage = target.toFloat()
                        onValueChange(target)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val target = pageForX(change.position.x)
                        lastDraggedPage = target.toFloat()
                        onValueChange(target)
                    },
                    onDragEnd = {
                        onValueCommit(lastDraggedPage.roundToInt().coerceIn(1, max))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp),
        ) {
            val trackHeight = 5.dp.toPx()
            val thumbRadius = 8.dp.toPx()
            val centerY = size.height / 2f
            val usableWidth = (size.width - thumbRadius * 2).coerceAtLeast(1f)
            val thumbX = thumbRadius + usableWidth * fraction
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                color = palette.surfaceElevated,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = palette.border,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawRoundRect(
                color = palette.accent,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size((thumbX - thumbRadius).coerceAtLeast(0f), trackHeight),
                cornerRadius = corner,
            )

            drawCircle(
                color = palette.accent,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = palette.surface,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

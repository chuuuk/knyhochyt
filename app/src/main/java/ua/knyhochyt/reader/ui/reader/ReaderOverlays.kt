package ua.knyhochyt.reader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.content.FootnoteItem
import ua.knyhochyt.reader.data.pagination.ChapterPageRange
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appPlural
import ua.knyhochyt.reader.ui.theme.appString

/**
 * Redesigned hierarchical Table of Contents ("Зміст") for v0.0.3:
 * - Flush-left chapter title row (active chapter highlighted in accent; tapping jumps to chapter start)
 * - Indented collapsible pages spoiler row underneath (`Сторінки 1–40` / `Pages 1–40`) with rotating chevron
 * - All page spoilers collapsed by default; smoothly expands into a compact grid of clickable page chips
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderTocSheet(
    bookTitle: String,
    chapters: List<ChapterPageRange>,
    currentChapterIndex: Int,
    currentPage: Int,
    isPdf: Boolean = false,
    onSelectChapter: (ChapterPageRange) -> Unit,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val listState = rememberLazyListState()

    // All page spoilers start collapsed by default
    var expandedChapters by remember(chapters) { mutableStateOf(emptySet<Int>()) }

    LaunchedEffect(chapters, currentChapterIndex) {
        val targetIdx = chapters.indexOfFirst { it.chapterIndex == currentChapterIndex }
        if (targetIdx >= 0) {
            listState.scrollToItem((targetIdx - 1).coerceAtLeast(0))
        }
    }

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
                .fillMaxHeight(0.80f)
                .clip(shape)
                .background(palette.surface)
                .border(1.dp, palette.border, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appString(R.string.reader_toc_title),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.5.sp,
                    )
                    val chaptersLabel = appPlural(R.plurals.chapters_count, chapters.size)
                    Text(
                        text = appString(R.string.reader_toc_subtitle_fmt, bookTitle, chaptersLabel),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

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

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border),
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(chapters, key = { it.chapterIndex }) { chapter ->
                    val isCurrentChapter = chapter.chapterIndex == currentChapterIndex
                    val isExpanded = chapter.chapterIndex in expandedChapters
                    val chevronRotation by animateFloatAsState(
                        targetValue = if (isExpanded) 180f else 0f,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                        label = "toc_chevron_rotation",
                    )
                    val isPdfPageGroup = isPdf ||
                        chapter.title.startsWith("Сторінки ", ignoreCase = true) ||
                        chapter.title.startsWith("Pages ", ignoreCase = true)

                    fun toggleChapterPages() {
                        expandedChapters = if (isExpanded) {
                            expandedChapters - chapter.chapterIndex
                        } else {
                            expandedChapters + chapter.chapterIndex
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    ) {
                        if (isPdfPageGroup) {
                            // Single clean expandable row for PDF page ranges (no redundant nested subtitle)
                            val pdfRangeLabel = if (chapter.startPage == chapter.endPage) {
                                appString(R.string.toc_pdf_single_page_fmt, chapter.startPage)
                            } else {
                                appString(R.string.toc_pdf_pages_range_fmt, chapter.startPage, chapter.endPage)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = ::toggleChapterPages)
                                    .padding(vertical = 7.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (isCurrentChapter) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(16.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(palette.accent),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = pdfRangeLabel,
                                        color = if (isCurrentChapter || isExpanded) palette.accent else palette.text,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = if (isCurrentChapter) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (isCurrentChapter || isExpanded) palette.accent else palette.muted,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(chevronRotation),
                                )
                            }
                        } else {
                            // 1. Flush-left Chapter Row (clickable -> jump to chapter start)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectChapter(chapter) }
                                    .padding(vertical = 5.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isCurrentChapter) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(16.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(palette.accent),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = chapter.title,
                                    color = if (isCurrentChapter) palette.accent else palette.text,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = if (isCurrentChapter) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // 2. Indented Pages Spoiler Row (`Сторінки розділу: 1–40` + smoothly rotating chevron)
                            val spoilerLabel = if (chapter.startPage == chapter.endPage) {
                                appString(R.string.toc_single_page_fmt, chapter.startPage)
                            } else {
                                appString(R.string.toc_pages_range_fmt, chapter.startPage, chapter.endPage)
                            }

                            Row(
                                modifier = Modifier
                                    .padding(start = 16.dp, top = 2.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = ::toggleChapterPages)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = spoilerLabel,
                                    color = if (isExpanded) palette.accent else palette.muted,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.5.sp,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (isExpanded) palette.accent else palette.muted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .rotate(chevronRotation),
                                )
                            }
                        }

                        // 3. Smoothly expanding compact grid/flow of clickable page chips
                        AnimatedVisibility(
                            visible = isExpanded,
                            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) +
                                fadeIn(tween(200, easing = FastOutSlowInEasing)),
                            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) +
                                fadeOut(tween(160, easing = FastOutSlowInEasing)),
                        ) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (isPdfPageGroup) 4.dp else 18.dp,
                                        top = 8.dp,
                                        bottom = 4.dp,
                                        end = 4.dp,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (pageNum in chapter.startPage..chapter.endPage) {
                                    val isCurrentPage = pageNum == currentPage
                                    val chipShape = RoundedCornerShape(8.dp)
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 38.dp, minHeight = 30.dp)
                                            .clip(chipShape)
                                            .background(if (isCurrentPage) palette.accent else palette.surfaceElevated)
                                            .border(
                                                width = 1.dp,
                                                color = if (isCurrentPage) palette.accent else palette.border,
                                                shape = chipShape,
                                            )
                                            .clickable { onSelectPage(pageNum) }
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = pageNum.toString(),
                                            color = if (isCurrentPage) palette.fabContent else palette.text,
                                            fontFamily = ReaderFonts.Sans,
                                            fontWeight = if (isCurrentPage) FontWeight.SemiBold else FontWeight.Medium,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clean subtle hairline separator between chapters
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.border.copy(alpha = 0.65f)),
                    )
                }
            }
        }
    }
}

@Composable
fun ReaderFootnoteSheet(
    footnote: FootnoteItem,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val cardShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(palette.surface)
                .border(1.dp, palette.border, cardShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = footnote.title,
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = appString(R.string.cd_close),
                        tint = palette.muted,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = footnote.text,
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        }
    }
}

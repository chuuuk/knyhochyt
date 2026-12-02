package ua.knyhochyt.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.search.BookSearchResult
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString

/**
 * Full in-book search screen ("Пошук по книзі").
 * Searches across all chapters/pages, highlights matched terms in snippets,
 * displays chapter title + page number, and jumps directly to the page on tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderSearchScreen(
    bookTitle: String,
    query: String,
    results: List<BookSearchResult>,
    suggestions: List<String>,
    onQueryChange: (String) -> Unit,
    onSelectResult: (BookSearchResult) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        // Top search bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChevronLeft,
                        contentDescription = "Повернутися до читання",
                        tint = palette.text,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.bg)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = palette.muted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = appString(R.string.reader_search_hint_fmt, bookTitle),
                                color = palette.muted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = palette.text,
                                fontFamily = ReaderFonts.Sans,
                                fontSize = 13.sp,
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Очистити",
                            tint = palette.muted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onQueryChange("") },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.border),
            )
        }

        // Quick-search suggestions chips (matching reference layout)
        if (suggestions.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = appString(R.string.reader_quick_search),
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = 2.dp),
                )
                suggestions.forEach { word ->
                    val selected = query.trim().equals(word, ignoreCase = true)
                    val chipShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(if (selected) palette.accentSoft else palette.surface)
                            .border(1.dp, palette.border, chipShape)
                            .clickable { onQueryChange(word) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = word,
                            color = if (selected) palette.accent else palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 11.5.sp,
                        )
                    }
                }
            }
        }

        // Results area
        val trimmed = query.trim()
        when {
            trimmed.length < 2 -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.reader_search_prompt),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            results.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.reader_search_no_results_fmt, trimmed),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "count_header") {
                        Text(
                            text = appString(R.string.reader_search_found_fmt, results.size),
                            color = palette.muted,
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }

                    itemsIndexed(results, key = { idx, item -> "${item.globalPageNumber}_$idx" }) { _, res ->
                        SearchResultCard(
                            result = res,
                            onClick = { onSelectResult(res) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    result: BookSearchResult,
    onClick: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(12.dp)

    val highlightedSnippet = buildAnnotatedString {
        val text = result.snippet
        val start = result.matchStartInSnippet.coerceIn(0, text.length)
        val end = result.matchEndInSnippet.coerceIn(start, text.length)
        if (start > 0) append(text.substring(0, start))
        if (end > start) {
            withStyle(
                SpanStyle(
                    background = palette.accentSoft,
                    color = palette.accent,
                    fontWeight = FontWeight.SemiBold,
                ),
            ) {
                append(text.substring(start, end))
            }
        }
        if (end < text.length) append(text.substring(end))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = result.chapterTitle,
                color = palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )
            Text(
                text = appString(R.string.reader_search_page_fmt, result.globalPageNumber),
                color = palette.accent,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = highlightedSnippet,
            color = palette.text,
            fontFamily = ReaderFonts.Sans,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
        )
    }
}

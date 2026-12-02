package ua.knyhochyt.reader.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import java.io.File

data class SeriesGroup(
    val seriesName: String,
    val books: List<BookEntity>,
    val progressPercent: Int,
)

@Composable
fun SeriesFolderCard(
    group: SeriesGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val previewBooks = remember(group.books) { group.books.take(4) }
    val folderShape = RoundedCornerShape(
        topStart = 7.dp,
        topEnd = 7.dp,
        bottomStart = 3.dp,
        bottomEnd = 3.dp,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .shadow(
                elevation = 5.dp,
                shape = folderShape,
                ambientColor = palette.shelfShadow,
                spotColor = palette.shelfShadow,
            )
            .clip(folderShape)
            .background(palette.folderBg)
            .border(width = 1.dp, color = palette.border, shape = folderShape)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 2x2 miniature grid of book covers inside the series folder
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (row in 0..1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (col in 0..1) {
                        val idx = row * 2 + col
                        val book = previewBooks.getOrNull(idx)
                        if (book != null) {
                            MiniCoverTile(
                                book = book,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(palette.bg.copy(alpha = 0.45f)),
                            )
                        }
                    }
                }
            }
        }

        // Series title, count/progress, and Layers icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.seriesName,
                    color = palette.text,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = appString(R.string.library_books_count_fmt, group.books.size, group.progressPercent),
                    color = palette.muted,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Outlined.Layers,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(13.dp),
            )
        }
    }
}

@Composable
private fun MiniCoverTile(
    book: BookEntity,
    modifier: Modifier = Modifier,
) {
    val genPalette = remember(book.id, book.title) { generatedCoverPaletteFor(book) }
    val hasCover = remember(book.coverPath) {
        book.coverPath != null && File(book.coverPath).exists()
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Brush.linearGradient(listOf(genPalette.top, genPalette.bottom))),
    ) {
        if (hasCover) {
            AsyncImage(
                model = File(book.coverPath!!),
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = book.seriesIndex?.let { "#$it" } ?: "",
                    color = genPalette.accent.copy(alpha = 0.85f),
                    fontSize = 7.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 8.sp,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = book.title,
                    color = Color(0xFFE2DCD0),
                    fontFamily = ReaderFonts.Serif,
                    fontSize = 7.sp,
                    lineHeight = 8.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

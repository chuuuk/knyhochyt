package ua.knyhochyt.reader.data.content

import android.content.Context
import android.net.Uri
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import java.io.File

/**
 * Unified content parser for FB2, EPUB, TXT, and PDF books.
 */
object BookContentParser {

    fun parse(context: Context, book: BookEntity): BookDocument {
        val uri = Uri.parse(book.uriString)
        return when (book.format) {
            BookFormat.FB2 -> BookMetadataExtractor.openStream(context, uri)?.use { stream ->
                Fb2ContentParser.parse(stream, book.title)
            } ?: emptyFallback(book.title)

            BookFormat.EPUB -> {
                if (uri.scheme == "file" && uri.path != null) {
                    EpubContentParser.parse(File(uri.path!!), book.title)
                } else {
                    BookMetadataExtractor.openStream(context, uri)?.use { stream ->
                        EpubContentParser.parse(stream, book.title)
                    } ?: emptyFallback(book.title)
                }
            }

            BookFormat.TXT -> BookMetadataExtractor.openStream(context, uri)?.use { stream ->
                TxtContentParser.parse(stream, book.title)
            } ?: emptyFallback(book.title)

            BookFormat.PDF -> buildPdfSkeletonDocument(
                title = book.title,
                totalPages = book.totalPages.coerceAtLeast(1),
            )
        }
    }

    /**
     * Maps PDF pages cleanly into chapter ranges while keeping native Android PdfRenderer
     * responsible for rendering each page bitmap.
     */
    fun buildPdfSkeletonDocument(title: String, totalPages: Int): BookDocument {
        val safeTotal = totalPages.coerceAtLeast(1)
        val groupSize = when {
            safeTotal <= 20 -> safeTotal
            safeTotal <= 120 -> 20
            else -> 40
        }
        val chapters = mutableListOf<BookChapter>()
        var start = 1
        var idx = 0
        while (start <= safeTotal) {
            val end = minOf(safeTotal, start + groupSize - 1)
            val chTitle = if (start == 1 && end == safeTotal) {
                title
            } else {
                "Сторінки $start–$end"
            }
            chapters.add(
                BookChapter(
                    index = idx++,
                    title = chTitle,
                    paragraphs = emptyList(),
                ),
            )
            start = end + 1
        }
        return BookDocument(
            chapters = chapters,
            footnotes = emptyMap(),
            totalChars = safeTotal,
        )
    }

    private fun emptyFallback(title: String): BookDocument = BookDocument.fromChapters(
        listOf(
            BookChapter(
                index = 0,
                title = title,
                paragraphs = listOf("Не вдалося відкрити файл книги. Перевірте доступ до файлу."),
            ),
        ),
    )
}

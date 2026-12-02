package ua.knyhochyt.reader.data.content

/**
 * Interactive footnote/endnote definition associated with an inline marker in book text.
 */
data class FootnoteItem(
    val key: String,
    val label: String,
    val title: String,
    val text: String,
)

/**
 * A single logical chapter extracted from an FB2, EPUB, TXT, or PDF book.
 */
data class BookChapter(
    val index: Int,
    val title: String,
    val paragraphs: List<String>,
)

/**
 * Unified parsed representation of an e-book across all supported formats.
 */
data class BookDocument(
    val chapters: List<BookChapter>,
    val footnotes: Map<String, FootnoteItem>,
    val totalChars: Int,
) {
    val isEmpty: Boolean
        get() = chapters.isEmpty() || chapters.all { it.paragraphs.isEmpty() }

    companion object {
        fun fromChapters(
            chapters: List<BookChapter>,
            footnotes: Map<String, FootnoteItem> = emptyMap(),
        ): BookDocument {
            val normalizedChapters = chapters.mapIndexed { idx, ch ->
                ch.copy(index = idx)
            }
            val totalChars = normalizedChapters.sumOf { ch ->
                ch.title.length + ch.paragraphs.sumOf { it.length }
            }
            return BookDocument(
                chapters = normalizedChapters,
                footnotes = footnotes,
                totalChars = totalChars,
            )
        }
    }
}

/**
 * Regex matching normalized inline footnote tokens inside paragraphs: [1], [2], [12], or standalone *.
 */
internal object FootnoteMarkerRegex {
    // Matches [1], [12], [1a], or * preceded by whitespace/word and not surrounded by other asterisks
    val PATTERN: Regex = Regex("""(\[\d+[a-zа-яіїєґ]?]|(?<![*\w])\*(?!\*))""", RegexOption.IGNORE_CASE)

    fun extractKey(marker: String): String =
        if (marker == "*") "*" else marker.removePrefix("[").removeSuffix("]").trim().lowercase()

    fun formatLabel(key: String): String =
        if (key == "*") "*" else "[$key]"
}

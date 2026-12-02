package ua.knyhochyt.reader.data.search

import ua.knyhochyt.reader.data.pagination.PaginatedBook

data class BookSearchResult(
    val globalPageNumber: Int,
    val chapterIndex: Int,
    val chapterTitle: String,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
)

/**
 * Full-text in-book search engine across all paginated chapters & pages.
 */
object BookSearchEngine {

    private const val SNIPPET_CONTEXT_BEFORE = 48
    private const val SNIPPET_CONTEXT_AFTER = 68
    private const val MAX_RESULTS = 150

    fun search(
        paginatedBook: PaginatedBook,
        rawQuery: String,
        maxResults: Int = MAX_RESULTS,
    ): List<BookSearchResult> {
        val query = rawQuery.trim()
        if (query.length < 2) return emptyList()

        val results = mutableListOf<BookSearchResult>()
        val queryLower = query.lowercase()

        for (page in paginatedBook.pages) {
            if (results.size >= maxResults) break
            for (paragraph in page.paragraphs) {
                if (results.size >= maxResults) break
                val text = paragraph.text
                val lowerText = text.lowercase()

                var searchFrom = 0
                while (results.size < maxResults) {
                    val idx = lowerText.indexOf(queryLower, startIndex = searchFrom)
                    if (idx < 0) break

                    val snippetStart = (idx - SNIPPET_CONTEXT_BEFORE).coerceAtLeast(0)
                    val snippetEnd = (idx + query.length + SNIPPET_CONTEXT_AFTER).coerceAtMost(text.length)

                    // Snap snippet boundaries to nearest space when possible for clean readability
                    val cleanStart = if (snippetStart > 0) {
                        val nextSpace = text.indexOf(' ', snippetStart)
                        if (nextSpace in snippetStart until idx) nextSpace + 1 else snippetStart
                    } else {
                        0
                    }
                    val cleanEnd = if (snippetEnd < text.length) {
                        val prevSpace = text.lastIndexOf(' ', snippetEnd)
                        if (prevSpace > idx + query.length) prevSpace else snippetEnd
                    } else {
                        text.length
                    }

                    val prefix = if (cleanStart > 0) "…" else ""
                    val suffix = if (cleanEnd < text.length) "…" else ""
                    val rawSlice = text.substring(cleanStart, cleanEnd)
                    val snippet = "$prefix$rawSlice$suffix"
                    val matchStart = prefix.length + (idx - cleanStart)
                    val matchEnd = (matchStart + query.length).coerceAtMost(snippet.length)

                    results.add(
                        BookSearchResult(
                            globalPageNumber = page.globalPageNumber,
                            chapterIndex = page.chapterIndex,
                            chapterTitle = page.chapterTitle,
                            snippet = snippet,
                            matchStartInSnippet = matchStart,
                            matchEndInSnippet = matchEnd,
                        ),
                    )

                    searchFrom = idx + query.length
                }
            }
        }

        return results
    }

    /**
     * Generates up to 5 meaningful quick-search suggestions (frequent recurring words/names)
     * from the active book so the Search screen offers helpful one-tap chips.
     */
    fun extractSuggestions(paginatedBook: PaginatedBook, limit: Int = 5): List<String> {
        val counts = HashMap<String, Int>()
        val originalCase = HashMap<String, String>()
        val wordRegex = Regex("[\\p{L}’']{5,}")

        // Sample up to first 40 pages for instant (<10ms) suggestion extraction
        for (page in paginatedBook.pages.take(40)) {
            for (p in page.paragraphs) {
                for (m in wordRegex.findAll(p.text)) {
                    val word = m.value.trim('\'', '’')
                    val lower = word.lowercase()
                    if (lower.length < 5 || lower in STOP_WORDS) continue
                    counts[lower] = (counts[lower] ?: 0) + 1
                    // Prefer capitalized proper nouns (character/place names) if seen capitalized
                    if (!originalCase.containsKey(lower) || word[0].isUpperCase()) {
                        originalCase[lower] = word
                    }
                }
            }
        }

        return counts.entries
            .filter { it.value >= 2 }
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> {
                    val display = originalCase[it.key].orEmpty()
                    val isProperBonus = if (display.isNotEmpty() && display[0].isUpperCase()) 2 else 0
                    it.value + isProperBonus
                },
            )
            .take(limit)
            .map { originalCase[it.key] ?: it.key }
    }

    private val STOP_WORDS = setOf(
        "тільки", "через", "після", "перед", "коли", "якщо", "тому", "цього", "своїх",
        "свого", "було", "була", "були", "вона", "вони", "його", "мене", "тебе", "нього",
        "цьому", "можна", "треба", "дуже", "знову", "тепер", "майже", "навіть", "потім",
        "about", "their", "there", "which", "would", "could", "should", "where", "after",
    )
}

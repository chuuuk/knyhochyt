package ua.knyhochyt.reader.data.content

/**
 * Shared Ukrainian & English chapter heading detector and fallback chapter splitter
 * used by FB2, EPUB, and TXT parsers when structural chapter tags are missing or flat.
 */
object ChapterHeadingDetector {

    private val EXPLICIT_HEADING_REGEX = Regex(
        pattern = "^(?:розділ|глава|частина|книга|пролог|епілог|післямова|передмова|вступ|інтермецо|chapter|part|book|prologue|epilogue|preface|introduction)(?:\\s|[.:—–-]|$).*$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val ROMAN_NUMERAL_REGEX = Regex(
        pattern = "^[IVXLCDM]{1,7}\\.?$",
    )

    private val STANDALONE_NUMBER_REGEX = Regex(
        pattern = "^\\d{1,3}\\.?$",
    )

    fun isExplicitChapterHeading(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > 90) return false
        if (t.endsWith(",") || t.endsWith(";")) return false
        return EXPLICIT_HEADING_REGEX.matches(t) || ROMAN_NUMERAL_REGEX.matches(t)
    }

    fun isStandaloneChapterNumber(text: String): Boolean {
        val t = text.trim()
        return STANDALONE_NUMBER_REGEX.matches(t)
    }

    /**
     * Fallback splitter: if a parsed book collapsed into a single giant chapter (or very few
     * huge chapters) despite containing plain-text chapter headings like "Розділ 1", "Частина II",
     * "Chapter 3", or Roman/numeric headings ("I", "II", "1", "2"), split them cleanly into chapters.
     */
    fun splitFallbackChaptersIfNeeded(chapters: List<BookChapter>): List<BookChapter> {
        if (chapters.isEmpty()) return chapters

        val output = mutableListOf<BookChapter>()
        for (chapter in chapters) {
            // Only apply fallback splitting to sizable chapters where inline headings exist
            if (chapter.paragraphs.size < 8) {
                output.add(chapter)
                continue
            }

            val splitResult = splitSingleChapterByHeadings(chapter)
            if (splitResult.size > 1) {
                output.addAll(splitResult)
            } else {
                output.add(chapter)
            }
        }
        return output.mapIndexed { idx, ch -> ch.copy(index = idx) }
    }

    private fun splitSingleChapterByHeadings(chapter: BookChapter): List<BookChapter> {
        val paragraphs = chapter.paragraphs
        val explicitIndices = paragraphs.indices.filter { isExplicitChapterHeading(paragraphs[it]) }
        val numberIndices = paragraphs.indices.filter { isStandaloneChapterNumber(paragraphs[it]) }

        val headingIndices = when {
            explicitIndices.size >= 2 -> explicitIndices.toSet()
            explicitIndices.size == 1 && explicitIndices[0] > 0 -> explicitIndices.toSet()
            numberIndices.size >= 3 -> numberIndices.toSet()
            else -> return listOf(chapter)
        }

        val result = mutableListOf<BookChapter>()
        var currentTitle = chapter.title
        var currentParas = mutableListOf<String>()

        for (i in paragraphs.indices) {
            val p = paragraphs[i]
            if (i in headingIndices) {
                if (currentParas.isNotEmpty()) {
                    result.add(
                        BookChapter(
                            index = result.size,
                            title = currentTitle,
                            paragraphs = currentParas.toList(),
                        ),
                    )
                    currentParas = mutableListOf()
                }
                currentTitle = if (isStandaloneChapterNumber(p)) {
                    "Розділ ${p.removeSuffix(".")}"
                } else {
                    p
                }
            } else {
                currentParas.add(p)
            }
        }

        if (currentParas.isNotEmpty()) {
            result.add(
                BookChapter(
                    index = result.size,
                    title = currentTitle,
                    paragraphs = currentParas.toList(),
                ),
            )
        }

        return if (result.size > 1) result else listOf(chapter)
    }
}

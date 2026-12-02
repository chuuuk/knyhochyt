package ua.knyhochyt.reader.data.content

import ua.knyhochyt.reader.data.parser.TxtMetadataParser
import java.io.InputStream

/**
 * Clean TXT content parser with automatic UTF-8 / Windows-1251 decoding,
 * smart Ukrainian/English chapter heading detection, paragraph splitting,
 * and inline footnote block extraction ([1] Note text...).
 */
object TxtContentParser {

    private val CHAPTER_HEADING_REGEX = Regex(
        pattern = "^(?:глава|розділ|частина|книга|пролог|епілог|післямова|вступ|chapter|part|book|prologue|epilogue)(?:\\s|[.:—–-]|$).*$|^[IVXLCDM]{1,7}\\.?$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    private val FOOTNOTE_DEFINITION_REGEX = Regex(
        pattern = "^\\[(\\d+[a-zа-яіїєґ]?|\\*)]\\s+(.+)$",
        options = setOf(RegexOption.IGNORE_CASE),
    )

    fun parse(inputStream: InputStream, fallbackBookTitle: String): BookDocument {
        val rawText = TxtMetadataParser.decodeText(inputStream.readBytes())
        return parseText(rawText, fallbackBookTitle)
    }

    fun parseText(rawText: String, fallbackBookTitle: String): BookDocument {
        val normalized = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isEmpty()) {
            return BookDocument.fromChapters(
                listOf(BookChapter(0, fallbackBookTitle, listOf("Файл порожній."))),
            )
        }

        val lines = normalized.split('\n')
        val footnotes = LinkedHashMap<String, FootnoteItem>()
        val chapters = mutableListOf<BookChapter>()

        var currentTitle: String? = null
        val currentParagraphs = mutableListOf<String>()
        val paragraphBuilder = StringBuilder()

        fun flushParagraph() {
            val text = paragraphBuilder.toString().replace(Regex("\\s+"), " ").trim()
            paragraphBuilder.setLength(0)
            if (text.isEmpty()) return

            // Detect standalone footnote definition line: "[1] Текст примітки..."
            val fnMatch = FOOTNOTE_DEFINITION_REGEX.matchEntire(text)
            if (fnMatch != null) {
                val key = fnMatch.groupValues[1].lowercase()
                val noteBody = fnMatch.groupValues[2].trim()
                val label = FootnoteMarkerRegex.formatLabel(key)
                footnotes[key] = FootnoteItem(
                    key = key,
                    label = label,
                    title = if (key == "*") "Примітка *" else "Примітка $label",
                    text = noteBody,
                )
                return
            }

            currentParagraphs.add(text)
        }

        fun flushChapter() {
            flushParagraph()
            if (currentParagraphs.isNotEmpty()) {
                val title = currentTitle?.takeIf { it.isNotBlank() }
                    ?: if (chapters.isEmpty()) fallbackBookTitle else "Розділ ${chapters.size + 1}"
                chapters.add(
                    BookChapter(
                        index = chapters.size,
                        title = title,
                        paragraphs = currentParagraphs.toList(),
                    ),
                )
                currentParagraphs.clear()
                currentTitle = null
            }
        }

        val usesBlankLineParagraphs = normalized.contains("\n\n")

        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                flushParagraph()
                continue
            }

            val prevBlank = i == 0 || lines[i - 1].isBlank()
            val nextBlank = i == lines.lastIndex || lines[i + 1].isBlank()
            val isHeading = line.length in 1..85 &&
                !line.endsWith(",") &&
                (
                    CHAPTER_HEADING_REGEX.matches(line) ||
                        (prevBlank && nextBlank && line.length <= 50 && isMostlyUppercase(line))
                    )

            if (isHeading) {
                flushChapter()
                currentTitle = line
                continue
            }

            // Detect footnote line even without blank lines around it
            if (FOOTNOTE_DEFINITION_REGEX.matches(line)) {
                flushParagraph()
                paragraphBuilder.append(line)
                flushParagraph()
                continue
            }

            if (usesBlankLineParagraphs) {
                // Hard-wrapped lines within the same paragraph get joined cleanly
                if (paragraphBuilder.isNotEmpty()) paragraphBuilder.append(' ')
                paragraphBuilder.append(line)
            } else {
                // Single-newline paragraph format (common in Ukrainian/FB2-exported TXT files)
                flushParagraph()
                paragraphBuilder.append(line)
                flushParagraph()
            }
        }

        flushChapter()

        if (chapters.isEmpty()) {
            return BookDocument.fromChapters(
                listOf(BookChapter(0, fallbackBookTitle, listOf(normalized))),
                footnotes,
            )
        }

        return BookDocument.fromChapters(chapters, footnotes)
    }

    private fun isMostlyUppercase(line: String): Boolean {
        val letters = line.filter { it.isLetter() }
        if (letters.length < 3) return false
        val upperCount = letters.count { it.isUpperCase() }
        return upperCount.toFloat() / letters.length >= 0.85f
    }
}

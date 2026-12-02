package ua.knyhochyt.reader.data.content

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Full streaming SAX parser for FB2 and .fb2.zip books.
 * Recursively traverses nested <section> hierarchies (Parts -> Chapters -> Subchapters),
 * preserves each titled section as its own BookChapter, handles <subtitle> chapter headings,
 * <epigraph>, <poem>/<stanza>/<v>, <body name="notes"> footnotes, and runs fallback heading detection.
 */
object Fb2ContentParser {

    private class SectionFrame(
        var title: String? = null,
        val paragraphs: MutableList<String> = mutableListOf(),
        var emittedSubChapter: Boolean = false,
    )

    fun parse(inputStream: InputStream, fallbackBookTitle: String): BookDocument {
        val rawBytes = readFb2XmlBytes(inputStream)
            ?: return fallbackDocument(fallbackBookTitle)
        if (rawBytes.isEmpty()) return fallbackDocument(fallbackBookTitle)

        val charset = detectXmlCharset(rawBytes)
        val chapters = mutableListOf<BookChapter>()

        val noteHrefToKey = LinkedHashMap<String, String>()
        val notesInOrder = mutableListOf<Triple<String, String?, String>>()
        var autoNoteCounter = 1

        val handler = object : DefaultHandler() {
            private var inDescription = false
            private var inPrimaryBody = false
            private var inNotesBody = false
            private var primaryBodySeen = false

            // Recursive section stack for nested Parts -> Chapters
            private val sectionStack = ArrayDeque<SectionFrame>()
            private val bodyTitleParts = mutableListOf<String>()

            // Active element states
            private var inTitle = false
            private var inEpigraph = false
            private var inPoem = false
            private var inTextBlock = false
            private var textBlockTag: String? = null
            private val titleParts = mutableListOf<String>()
            private val blockBuffer = StringBuilder()

            // Inline footnote link tracking
            private var inNoteLink = false
            private var activeNoteHrefId: String? = null
            private val noteLinkBuffer = StringBuilder()

            // Notes body parsing
            private var currentNoteId: String? = null
            private var currentNoteTitle: String? = null
            private val currentNoteParagraphs = mutableListOf<String>()
            private var inNoteTitle = false
            private var inNoteParagraph = false
            private val noteTextBuffer = StringBuilder()

            private fun buildResolvedTitle(frame: SectionFrame): String {
                val ownTitle = frame.title?.takeIf { it.isNotBlank() }
                if (ownTitle != null) {
                    // If this is a short numeric/chapter title inside a titled Part (e.g. "Частина I" -> "1" or "Розділ 1"),
                    // combine cleanly when ownTitle is purely numeric/Roman, otherwise use ownTitle directly.
                    val isPureNumberOrRoman = ChapterHeadingDetector.isStandaloneChapterNumber(ownTitle) ||
                        Regex("^[IVXLCDM]{1,7}\\.?$").matches(ownTitle)
                    if (isPureNumberOrRoman) {
                        val parentTitle = sectionStack.dropLast(1)
                            .lastOrNull { !it.title.isNullOrBlank() }?.title
                        return if (!parentTitle.isNullOrBlank() && parentTitle.length <= 45) {
                            "$parentTitle • $ownTitle"
                        } else {
                            "Розділ ${ownTitle.removeSuffix(".")}"
                        }
                    }
                    return ownTitle
                }
                // Inherit nearest non-blank ancestor section title or fallback
                val ancestorTitle = sectionStack.lastOrNull { !it.title.isNullOrBlank() }?.title
                return ancestorTitle ?: if (chapters.isEmpty()) fallbackBookTitle else "Розділ ${chapters.size + 1}"
            }

            private fun flushFrameParagraphs(frame: SectionFrame) {
                if (frame.paragraphs.isEmpty()) return
                val resolvedTitle = buildResolvedTitle(frame)
                chapters.add(
                    BookChapter(
                        index = chapters.size,
                        title = resolvedTitle,
                        paragraphs = frame.paragraphs.toList(),
                    ),
                )
                frame.paragraphs.clear()
                frame.emittedSubChapter = true
            }

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes,
            ) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()

                if (tag == "description") {
                    inDescription = true
                    return
                }
                if (inDescription) return

                if (tag == "body") {
                    val bodyName = findAttr(attributes, "name")?.lowercase()
                    if (bodyName == "notes" || bodyName == "comments" || bodyName == "footnotes") {
                        inNotesBody = true
                        inPrimaryBody = false
                    } else if (!primaryBodySeen) {
                        inPrimaryBody = true
                        primaryBodySeen = true
                    }
                    return
                }

                if (inNotesBody) {
                    when (tag) {
                        "section" -> {
                            currentNoteId = findAttr(attributes, "id")?.trim()
                            currentNoteTitle = null
                            currentNoteParagraphs.clear()
                        }

                        "title" -> inNoteTitle = true
                        "p", "v", "subtitle" -> {
                            inNoteParagraph = true
                            noteTextBuffer.setLength(0)
                        }
                    }
                    return
                }

                if (!inPrimaryBody) return

                when (tag) {
                    "section" -> {
                        // Before descending into a child section, flush any introductory paragraphs
                        // accumulated directly on the parent section so they stay in order.
                        sectionStack.lastOrNull()?.let { parent ->
                            if (parent.paragraphs.isNotEmpty()) {
                                flushFrameParagraphs(parent)
                            }
                        }
                        sectionStack.addLast(SectionFrame())
                    }

                    "title" -> {
                        inTitle = true
                        titleParts.clear()
                    }

                    "epigraph" -> inEpigraph = true
                    "poem" -> inPoem = true

                    "p", "v", "subtitle", "text-author" -> {
                        inTextBlock = true
                        textBlockTag = tag
                        blockBuffer.setLength(0)
                    }

                    "a" -> if (inTextBlock) {
                        val typeAttr = findAttr(attributes, "type")?.lowercase()
                        val href = findAttr(attributes, "href")?.trim().orEmpty()
                        if (typeAttr == "note" || href.startsWith("#")) {
                            inNoteLink = true
                            activeNoteHrefId = href.removePrefix("#").takeIf { it.isNotEmpty() }
                            noteLinkBuffer.setLength(0)
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inDescription) return

                if (inNotesBody) {
                    if (inNoteParagraph) noteTextBuffer.append(ch, start, length)
                    return
                }

                if (!inPrimaryBody) return

                if (inNoteLink) {
                    noteLinkBuffer.append(ch, start, length)
                } else if (inTextBlock) {
                    blockBuffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()

                if (tag == "description") {
                    inDescription = false
                    return
                }
                if (inDescription) return

                if (tag == "body") {
                    if (inPrimaryBody) {
                        while (sectionStack.isNotEmpty()) {
                            flushFrameParagraphs(sectionStack.removeLast())
                        }
                    }
                    inPrimaryBody = false
                    inNotesBody = false
                    return
                }

                if (inNotesBody) {
                    when (tag) {
                        "p", "v", "subtitle" -> if (inNoteParagraph) {
                            inNoteParagraph = false
                            val text = normalizeSpaces(noteTextBuffer.toString())
                            noteTextBuffer.setLength(0)
                            if (text.isNotEmpty()) {
                                if (inNoteTitle && currentNoteTitle == null) {
                                    currentNoteTitle = text
                                } else {
                                    currentNoteParagraphs.add(text)
                                }
                            }
                        }

                        "title" -> inNoteTitle = false
                        "section" -> {
                            val id = currentNoteId
                            val bodyText = currentNoteParagraphs.joinToString("\n").trim()
                            if (bodyText.isNotEmpty()) {
                                val resolvedId = id ?: "note_${notesInOrder.size + 1}"
                                notesInOrder.add(Triple(resolvedId, currentNoteTitle, bodyText))
                            }
                            currentNoteId = null
                            currentNoteTitle = null
                            currentNoteParagraphs.clear()
                        }
                    }
                    return
                }

                if (!inPrimaryBody) return

                when (tag) {
                    "a" -> if (inNoteLink) {
                        inNoteLink = false
                        val rawLabel = normalizeSpaces(noteLinkBuffer.toString())
                        noteLinkBuffer.setLength(0)
                        val hrefId = activeNoteHrefId
                        activeNoteHrefId = null

                        val cleanKey = rawLabel
                            .removePrefix("[")
                            .removeSuffix("]")
                            .removePrefix("(")
                            .removeSuffix(")")
                            .trim()
                            .ifEmpty { (autoNoteCounter++).toString() }

                        val normalizedKey = if (cleanKey == "*") "*" else cleanKey.lowercase()
                        if (hrefId != null) {
                            noteHrefToKey[hrefId] = normalizedKey
                        }
                        val marker = FootnoteMarkerRegex.formatLabel(normalizedKey)
                        if (blockBuffer.isNotEmpty() && !blockBuffer.last().isWhitespace()) {
                            blockBuffer.append(' ')
                        }
                        blockBuffer.append(marker)
                    }

                    "p", "v", "subtitle", "text-author" -> if (inTextBlock && textBlockTag == tag) {
                        inTextBlock = false
                        textBlockTag = null
                        val cleaned = normalizeSpaces(blockBuffer.toString())
                        blockBuffer.setLength(0)
                        if (cleaned.isNotEmpty()) {
                            if (inTitle) {
                                titleParts.add(cleaned)
                            } else {
                                val frame = sectionStack.lastOrNull() ?: SectionFrame().also { sectionStack.addLast(it) }
                                // Many FB2 books mark chapters with <subtitle> inside a single <section>
                                if (tag == "subtitle" &&
                                    !inEpigraph &&
                                    !inPoem &&
                                    (ChapterHeadingDetector.isExplicitChapterHeading(cleaned) ||
                                        ChapterHeadingDetector.isStandaloneChapterNumber(cleaned) ||
                                        (cleaned.length <= 70 && !cleaned.endsWith(".") && !cleaned.endsWith(",")))
                                ) {
                                    if (frame.paragraphs.isNotEmpty()) {
                                        flushFrameParagraphs(frame)
                                    }
                                    frame.title = cleaned
                                } else {
                                    val formatted = if (tag == "text-author" && inEpigraph) {
                                        "— $cleaned"
                                    } else {
                                        cleaned
                                    }
                                    frame.paragraphs.add(formatted)
                                }
                            }
                        }
                    }

                    "title" -> if (inTitle) {
                        inTitle = false
                        val combined = titleParts.joinToString(". ").trim()
                        titleParts.clear()
                        if (combined.isNotEmpty()) {
                            val currentFrame = sectionStack.lastOrNull()
                            if (currentFrame == null) {
                                bodyTitleParts.add(combined)
                            } else {
                                if (currentFrame.paragraphs.isNotEmpty()) {
                                    flushFrameParagraphs(currentFrame)
                                }
                                currentFrame.title = combined
                            }
                        }
                    }

                    "epigraph" -> inEpigraph = false
                    "poem" -> inPoem = false

                    "section" -> {
                        if (sectionStack.isNotEmpty()) {
                            flushFrameParagraphs(sectionStack.last())
                            sectionStack.removeLast()
                        }
                    }
                }
            }
        }

        try {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
            }
            val reader = InputStreamReader(ByteArrayInputStream(rawBytes), charset)
            factory.newSAXParser().parse(InputSource(reader), handler)
        } catch (_: Exception) {
            // Preserve all chapters parsed prior to any malformed XML tail
        }

        val footnotes = LinkedHashMap<String, FootnoteItem>()
        for ((id, noteTitle, noteText) in notesInOrder) {
            val mappedKey = noteHrefToKey[id]
                ?: noteTitle?.removePrefix("[")?.removeSuffix("]")?.trim()?.lowercase()
                    ?.takeIf { it.isNotEmpty() && it.length <= 6 }
                ?: id.removePrefix("note_").removePrefix("n_").removePrefix("fn_").lowercase()

            val label = FootnoteMarkerRegex.formatLabel(mappedKey)
            val displayTitle = if (mappedKey == "*") "Примітка *" else "Примітка $label"
            footnotes[mappedKey] = FootnoteItem(
                key = mappedKey,
                label = label,
                title = displayTitle,
                text = noteText,
            )
        }

        val finalChapters = ChapterHeadingDetector.splitFallbackChaptersIfNeeded(chapters)
        return if (finalChapters.isEmpty()) {
            fallbackDocument(fallbackBookTitle)
        } else {
            BookDocument.fromChapters(finalChapters, footnotes)
        }
    }

    private fun readFb2XmlBytes(inputStream: InputStream): ByteArray? {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(4)
        val magic = ByteArray(4)
        val read = buffered.read(magic)
        buffered.reset()

        return if (read >= 2 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()) {
            ZipInputStream(buffered).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.lowercase().endsWith(".fb2")) {
                        return zis.readBytes()
                    }
                    entry = zis.nextEntry
                }
                null
            }
        } else {
            buffered.readBytes()
        }
    }

    private fun detectXmlCharset(bytes: ByteArray): Charset {
        val headerSample = String(bytes, 0, minOf(bytes.size, 256), Charsets.ISO_8859_1)
        val match = Regex("encoding\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .find(headerSample)
        val declared = match?.groupValues?.getOrNull(1)?.trim()
        if (!declared.isNullOrEmpty()) {
            try {
                return Charset.forName(declared)
            } catch (_: Exception) {
                // Fall back to UTF-8
            }
        }
        return Charsets.UTF_8
    }

    private fun findAttr(attributes: Attributes, localTarget: String): String? {
        for (i in 0 until attributes.length) {
            val local = attributes.getLocalName(i)?.lowercase().orEmpty()
            val qName = attributes.getQName(i)?.lowercase().orEmpty()
            if (local == localTarget || qName == localTarget || qName.endsWith(":$localTarget")) {
                return attributes.getValue(i)
            }
        }
        return null
    }

    private fun normalizeSpaces(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim()

    private fun fallbackDocument(bookTitle: String): BookDocument = BookDocument.fromChapters(
        chapters = listOf(
            BookChapter(
                index = 0,
                title = bookTitle,
                paragraphs = listOf("Не вдалося розібрати текст файлу FB2."),
            ),
        ),
    )
}

package ua.knyhochyt.reader.data.parser

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import ua.knyhochyt.reader.data.local.BookFormat
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.util.Base64
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Lightweight streaming SAX parser for FB2 (and .fb2.zip) files.
 * Extracts title, author(s), series info from <title-info>, and decodes cover <binary>.
 */
object Fb2MetadataParser {

    private class EarlyStopSaxException : SAXException("Target metadata and cover extracted")

    fun parse(inputStream: InputStream, fallbackFileName: String): BookMetadata {
        val rawBytes = readFb2XmlBytes(inputStream) ?: return fallbackMetadata(fallbackFileName)
        if (rawBytes.isEmpty()) return fallbackMetadata(fallbackFileName)

        val charset = detectXmlCharset(rawBytes)
        val estimatedPages = (rawBytes.size / 2600).coerceAtLeast(1)

        var title: String? = null
        val authors = mutableListOf<String>()
        var seriesName: String? = null
        var seriesIndex: Int? = null
        val rawGenres = mutableListOf<String>()
        val annotationParagraphs = mutableListOf<String>()
        var titleInfoYear: String? = null
        var publishInfoYear: String? = null
        var coverBinaryId: String? = null
        var coverBytes: ByteArray? = null
        var coverExt = "jpg"
        var fallbackBinaryBytes: ByteArray? = null
        var fallbackBinaryExt = "jpg"

        val handler = object : DefaultHandler() {
            private var inTitleInfo = false
            private var inPublishInfo = false
            private var inAuthor = false
            private var inAnnotation = false
            private var inCoverpage = false
            private var activeTag: String? = null
            private val textBuffer = StringBuilder()
            private val annotationBuffer = StringBuilder()

            private var firstName = ""
            private var middleName = ""
            private var lastName = ""
            private var nickname = ""

            private var capturingBinary = false
            private var currentBinaryIsTarget = false
            private var currentBinaryExt = "jpg"

            private fun flushAnnotationParagraph() {
                if (annotationBuffer.isEmpty()) return
                val cleaned = BookGenreMapper.cleanHtmlToParagraphs(annotationBuffer.toString())
                annotationBuffer.setLength(0)
                if (!cleaned.isNullOrEmpty()) {
                    annotationParagraphs.add(cleaned)
                }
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

                if (inAnnotation) {
                    when (tag) {
                        "p", "v", "subtitle", "cite", "text-author", "empty-line" -> {
                            flushAnnotationParagraph()
                        }
                    }
                    return
                }

                when (tag) {
                    "title-info" -> inTitleInfo = true
                    "publish-info" -> inPublishInfo = true
                    "coverpage" -> if (inTitleInfo) inCoverpage = true
                    "annotation" -> if (inTitleInfo && annotationParagraphs.isEmpty()) {
                        inAnnotation = true
                        annotationBuffer.setLength(0)
                    }

                    "author" -> if (inTitleInfo) {
                        inAuthor = true
                        firstName = ""
                        middleName = ""
                        lastName = ""
                        nickname = ""
                    }

                    "book-title" -> if (inTitleInfo && title == null) {
                        activeTag = tag
                        textBuffer.setLength(0)
                    }

                    "genre" -> if (inTitleInfo) {
                        activeTag = tag
                        textBuffer.setLength(0)
                    }

                    "date" -> if (inTitleInfo && titleInfoYear == null) {
                        val valueAttr = findAttr(attributes, "value")
                        BookGenreMapper.extractPublishYear(valueAttr)?.let { titleInfoYear = it }
                        activeTag = tag
                        textBuffer.setLength(0)
                    }

                    "year" -> if (inPublishInfo && publishInfoYear == null) {
                        activeTag = tag
                        textBuffer.setLength(0)
                    }

                    "first-name", "middle-name", "last-name", "nickname" -> if (inAuthor) {
                        activeTag = tag
                        textBuffer.setLength(0)
                    }

                    "sequence" -> if (inTitleInfo && seriesName == null) {
                        val nameAttr = findAttr(attributes, "name")?.trim()
                        val numAttr = findAttr(attributes, "number")?.trim()
                        if (!nameAttr.isNullOrEmpty()) {
                            seriesName = nameAttr
                            seriesIndex = numAttr?.toIntOrNull()
                                ?: numAttr?.toDoubleOrNull()?.toInt()
                        }
                    }

                    "image" -> if (inCoverpage && coverBinaryId == null) {
                        val href = findAttr(attributes, "href")?.trim().orEmpty()
                        if (href.isNotEmpty()) {
                            coverBinaryId = href.removePrefix("#")
                        }
                    }

                    "binary" -> {
                        val id = findAttr(attributes, "id")?.trim()
                        val contentType = findAttr(attributes, "content-type")
                        val isTarget = coverBinaryId != null &&
                            id != null &&
                            id.equals(coverBinaryId, ignoreCase = true)
                        val isImage = contentType?.startsWith("image/", ignoreCase = true) == true

                        if (isTarget || (coverBytes == null && fallbackBinaryBytes == null && isImage)) {
                            capturingBinary = true
                            currentBinaryIsTarget = isTarget
                            currentBinaryExt = guessImageExtension(contentType ?: id)
                            textBuffer.setLength(0)
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inAnnotation) {
                    annotationBuffer.append(ch, start, length)
                } else if (activeTag != null || capturingBinary) {
                    textBuffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()

                if (inAnnotation) {
                    when (tag) {
                        "p", "v", "subtitle", "cite", "text-author" -> flushAnnotationParagraph()
                        "annotation" -> {
                            flushAnnotationParagraph()
                            inAnnotation = false
                        }
                    }
                    return
                }

                if (capturingBinary && tag == "binary") {
                    val decoded = decodeBase64Safely(textBuffer.toString())
                    textBuffer.setLength(0)
                    capturingBinary = false
                    if (decoded != null && decoded.isNotEmpty()) {
                        if (currentBinaryIsTarget) {
                            coverBytes = decoded
                            coverExt = currentBinaryExt
                            throw EarlyStopSaxException()
                        } else if (fallbackBinaryBytes == null) {
                            fallbackBinaryBytes = decoded
                            fallbackBinaryExt = currentBinaryExt
                        }
                    }
                    return
                }

                if (activeTag == tag) {
                    val value = textBuffer.toString().trim()
                    textBuffer.setLength(0)
                    activeTag = null
                    when (tag) {
                        "book-title" -> if (value.isNotEmpty()) title = value
                        "genre" -> if (value.isNotEmpty()) rawGenres.add(value)
                        "date" -> if (titleInfoYear == null) {
                            titleInfoYear = BookGenreMapper.extractPublishYear(value)
                        }

                        "year" -> if (publishInfoYear == null) {
                            publishInfoYear = BookGenreMapper.extractPublishYear(value)
                        }

                        "first-name" -> firstName = value
                        "middle-name" -> middleName = value
                        "last-name" -> lastName = value
                        "nickname" -> nickname = value
                    }
                }

                when (tag) {
                    "title-info" -> inTitleInfo = false
                    "publish-info" -> inPublishInfo = false
                    "coverpage" -> inCoverpage = false
                    "author" -> if (inAuthor) {
                        val full = listOf(firstName, middleName, lastName)
                            .filter { it.isNotEmpty() }
                            .joinToString(" ")
                            .ifEmpty { nickname }
                        if (full.isNotEmpty()) authors.add(full)
                        inAuthor = false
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
        } catch (_: EarlyStopSaxException) {
            // Normal fast exit once target cover binary is extracted
        } catch (_: Exception) {
            // Keep any metadata extracted prior to malformed XML
        }

        val finalCover = coverBytes ?: fallbackBinaryBytes
        val finalCoverExt = if (coverBytes != null) coverExt else fallbackBinaryExt
        val finalDescription = annotationParagraphs.takeIf { it.isNotEmpty() }?.joinToString("\n\n")
        val finalYear = titleInfoYear ?: publishInfoYear
        val finalGenre = BookGenreMapper.formatGenresForStorage(rawGenres)

        return BookMetadata(
            title = title ?: cleanTitleFromFilename(fallbackFileName),
            author = authors.distinct().joinToString(", ").ifBlank { "Невідомий автор" },
            seriesName = seriesName,
            seriesIndex = seriesIndex,
            description = finalDescription,
            publishYear = finalYear,
            genre = finalGenre,
            format = BookFormat.FB2,
            coverBytes = finalCover,
            coverExtension = finalCoverExt,
            estimatedTotalPages = estimatedPages,
        )
    }

    fun extractPreview(inputStream: InputStream, maxParagraphs: Int = 5): ReaderPreviewContent? {
        val rawBytes = readFb2XmlBytes(inputStream) ?: return null
        if (rawBytes.isEmpty()) return null
        val charset = detectXmlCharset(rawBytes)

        var chapterTitle: String? = null
        val paragraphs = mutableListOf<String>()

        val handler = object : DefaultHandler() {
            private var inPrimaryBody = false
            private var inTitle = false
            private var inParagraph = false
            private val buffer = StringBuilder()

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes,
            ) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()
                when (tag) {
                    "body" -> if (findAttr(attributes, "name") == null) inPrimaryBody = true
                    "title" -> if (inPrimaryBody && chapterTitle == null) inTitle = true
                    "p" -> if (inPrimaryBody) {
                        inParagraph = true
                        buffer.setLength(0)
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inParagraph) buffer.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()
                when (tag) {
                    "p" -> if (inParagraph) {
                        inParagraph = false
                        val text = buffer.toString().replace(Regex("\\s+"), " ").trim()
                        buffer.setLength(0)
                        if (text.isNotEmpty()) {
                            if (inTitle && chapterTitle == null) {
                                chapterTitle = text
                            } else if (!inTitle) {
                                paragraphs.add(text)
                                if (paragraphs.size >= maxParagraphs) throw EarlyStopSaxException()
                            }
                        }
                    }

                    "title" -> inTitle = false
                    "body" -> if (inPrimaryBody) throw EarlyStopSaxException()
                }
            }
        }

        try {
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            val reader = InputStreamReader(ByteArrayInputStream(rawBytes), charset)
            factory.newSAXParser().parse(InputSource(reader), handler)
        } catch (_: EarlyStopSaxException) {
            // Expected fast stop
        } catch (_: Exception) {
            // Ignore malformed tail
        }

        return if (paragraphs.isEmpty()) null else ReaderPreviewContent(
            chapterTitle = chapterTitle ?: "Початок книги",
            paragraphs = paragraphs,
        )
    }

    private fun readFb2XmlBytes(inputStream: InputStream): ByteArray? {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(4)
        val magic = ByteArray(4)
        val read = buffered.read(magic)
        buffered.reset()

        return if (read >= 2 && magic[0] == 0x50.toByte() && magic[1] == 0x4B.toByte()) {
            unwrapFb2FromZip(buffered)
        } else {
            buffered.readBytes()
        }
    }

    private fun unwrapFb2FromZip(inputStream: InputStream): ByteArray? {
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.lowercase().endsWith(".fb2")) {
                    return zis.readBytes()
                }
                entry = zis.nextEntry
            }
        }
        return null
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

    private fun decodeBase64Safely(raw: String): ByteArray? {
        return try {
            val cleaned = raw.filterNot { it.isWhitespace() }
            if (cleaned.isEmpty()) null else Base64.getDecoder().decode(cleaned)
        } catch (_: Exception) {
            try {
                Base64.getMimeDecoder().decode(raw)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun fallbackMetadata(fallbackFileName: String): BookMetadata = BookMetadata(
        title = cleanTitleFromFilename(fallbackFileName),
        author = "Невідомий автор",
        format = BookFormat.FB2,
        estimatedTotalPages = 1,
    )
}

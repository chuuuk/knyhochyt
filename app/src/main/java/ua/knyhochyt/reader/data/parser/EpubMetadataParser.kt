package ua.knyhochyt.reader.data.parser

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import ua.knyhochyt.reader.data.local.BookFormat
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLDecoder
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Lightweight streaming EPUB OPF metadata & cover extractor.
 * Reads META-INF/container.xml -> OPF package document -> title, author, series, cover image.
 */
object EpubMetadataParser {

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String,
    )

    private data class OpfInfo(
        val title: String?,
        val authors: List<String>,
        val seriesName: String?,
        val seriesIndex: Int?,
        val description: String?,
        val publishYear: String?,
        val genre: String?,
        val coverHref: String?,
        val coverMediaType: String?,
        val spineCount: Int,
        val firstSpineHref: String?,
    )

    fun parse(file: File, fallbackFileName: String): BookMetadata {
        return try {
            ZipFile(file).use { zip ->
                val containerBytes = zip.getEntry("META-INF/container.xml")
                    ?.let { zip.getInputStream(it).readBytes() }
                val opfPath = containerBytes?.let { parseContainerOpfPath(it) }
                    ?: findOpfEntryInZip(zip)
                    ?: return fallbackMetadata(fallbackFileName)

                val opfEntry = zip.getEntry(opfPath) ?: return fallbackMetadata(fallbackFileName)
                val opfBytes = zip.getInputStream(opfEntry).readBytes()
                val opfInfo = parseOpf(opfBytes)

                val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
                val coverEntryPath = opfInfo.coverHref?.let { resolveRelativePath(opfDir, it) }
                val coverBytes = coverEntryPath?.let { path ->
                    (zip.getEntry(path) ?: findEntryCaseInsensitive(zip, path))
                        ?.let { zip.getInputStream(it).readBytes() }
                }

                val estimatedPages = estimatePages(zip, opfDir, opfInfo.spineCount)

                BookMetadata(
                    title = opfInfo.title ?: cleanTitleFromFilename(fallbackFileName),
                    author = opfInfo.authors.distinct().joinToString(", ").ifBlank { "Невідомий автор" },
                    seriesName = opfInfo.seriesName,
                    seriesIndex = opfInfo.seriesIndex,
                    description = opfInfo.description,
                    publishYear = opfInfo.publishYear,
                    genre = opfInfo.genre,
                    format = BookFormat.EPUB,
                    coverBytes = coverBytes,
                    coverExtension = guessImageExtension(opfInfo.coverMediaType ?: coverEntryPath),
                    estimatedTotalPages = estimatedPages,
                )
            }
        } catch (_: Exception) {
            fallbackMetadata(fallbackFileName)
        }
    }

    /**
     * Parses EPUB metadata directly from an [InputStream] (used for SAF streams & JVM unit tests).
     */
    fun parse(inputStream: InputStream, fallbackFileName: String): BookMetadata {
        val entries = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(inputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name
                        val lower = name.lowercase()
                        if (lower.endsWith(".xml") ||
                            lower.endsWith(".opf") ||
                            lower.endsWith(".jpg") ||
                            lower.endsWith(".jpeg") ||
                            lower.endsWith(".png") ||
                            lower.endsWith(".webp") ||
                            lower.endsWith(".xhtml") ||
                            lower.endsWith(".html")
                        ) {
                            entries[name] = zis.readBytes()
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            return fallbackMetadata(fallbackFileName)
        }

        val containerBytes = entries["META-INF/container.xml"]
        val opfPath = containerBytes?.let { parseContainerOpfPath(it) }
            ?: entries.keys.firstOrNull { it.lowercase().endsWith(".opf") }
            ?: return fallbackMetadata(fallbackFileName)

        val opfBytes = entries[opfPath]
            ?: entries.entries.firstOrNull { it.key.equals(opfPath, ignoreCase = true) }?.value
            ?: return fallbackMetadata(fallbackFileName)

        val opfInfo = parseOpf(opfBytes)
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val coverPath = opfInfo.coverHref?.let { resolveRelativePath(opfDir, it) }
        val coverBytes = coverPath?.let { target ->
            entries[target] ?: entries.entries.firstOrNull { it.key.equals(target, ignoreCase = true) }?.value
        }

        val textTotalBytes = entries.filterKeys {
            val l = it.lowercase()
            l.endsWith(".xhtml") || l.endsWith(".html")
        }.values.sumOf { it.size }
        val estimatedPages = (textTotalBytes / 2400)
            .coerceAtLeast(opfInfo.spineCount.coerceAtLeast(1) * 4)
            .coerceAtLeast(1)

        return BookMetadata(
            title = opfInfo.title ?: cleanTitleFromFilename(fallbackFileName),
            author = opfInfo.authors.distinct().joinToString(", ").ifBlank { "Невідомий автор" },
            seriesName = opfInfo.seriesName,
            seriesIndex = opfInfo.seriesIndex,
            description = opfInfo.description,
            publishYear = opfInfo.publishYear,
            genre = opfInfo.genre,
            format = BookFormat.EPUB,
            coverBytes = coverBytes,
            coverExtension = guessImageExtension(opfInfo.coverMediaType ?: coverPath),
            estimatedTotalPages = estimatedPages,
        )
    }

    fun extractPreview(inputStream: InputStream, maxParagraphs: Int = 5): ReaderPreviewContent? {
        return try {
            val entries = mutableMapOf<String, ByteArray>()
            ZipInputStream(inputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val lower = entry.name.lowercase()
                        if (lower.endsWith(".xml") || lower.endsWith(".opf") ||
                            lower.endsWith(".xhtml") || lower.endsWith(".html")
                        ) {
                            entries[entry.name] = zis.readBytes()
                        }
                    }
                    entry = zis.nextEntry
                }
            }
            val opfPath = entries["META-INF/container.xml"]?.let { parseContainerOpfPath(it) }
                ?: entries.keys.firstOrNull { it.lowercase().endsWith(".opf") }
                ?: return null
            val opfBytes = entries[opfPath] ?: return null
            val opfInfo = parseOpf(opfBytes)
            val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
            val firstPath = opfInfo.firstSpineHref?.let { resolveRelativePath(opfDir, it) }
            val htmlBytes = firstPath?.let { entries[it] }
                ?: entries.entries.firstOrNull {
                    val l = it.key.lowercase()
                    (l.endsWith(".xhtml") || l.endsWith(".html")) && !l.contains("cover") && !l.contains("toc")
                }?.value
                ?: return null

            val html = String(htmlBytes, Charsets.UTF_8)
            val heading = Regex("<h[1-3][^>]*>(.*?)</h[1-3]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtmlTags)?.takeIf { it.isNotBlank() }
                ?: "Глава I"

            val paragraphs = Regex("<p[^>]*>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(html)
                .map { stripHtmlTags(it.groupValues[1]) }
                .filter { it.length > 15 }
                .take(maxParagraphs)
                .toList()

            if (paragraphs.isEmpty()) null else ReaderPreviewContent(heading, paragraphs)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseContainerOpfPath(bytes: ByteArray): String? {
        var foundPath: String? = null
        val handler = object : DefaultHandler() {
            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes,
            ) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()
                if (tag == "rootfile" && foundPath == null) {
                    val fullPath = attributes.getValue("full-path")?.trim()
                    if (!fullPath.isNullOrEmpty()) foundPath = fullPath
                }
            }
        }
        try {
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            factory.newSAXParser().parse(
                InputSource(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)),
                handler,
            )
        } catch (_: Exception) {
            // Ignore malformed container
        }
        return foundPath
    }

    private fun parseOpf(bytes: ByteArray): OpfInfo {
        var title: String? = null
        val authors = mutableListOf<String>()
        var seriesName: String? = null
        var seriesIndex: Int? = null
        var description: String? = null
        var publishYear: String? = null
        val rawSubjects = mutableListOf<String>()
        var coverMetaId: String? = null
        val manifest = LinkedHashMap<String, ManifestItem>()
        val spineIdRefs = mutableListOf<String>()

        val handler = object : DefaultHandler() {
            private var captureTag: String? = null
            private var inDescription = false
            private var activeMetaProperty: String? = null
            private val buffer = StringBuilder()
            private val descriptionBuffer = StringBuilder()

            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes,
            ) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()

                if (inDescription) {
                    if (tag == "p" || tag == "div" || tag == "br" || tag == "li") {
                        descriptionBuffer.append('\n')
                    }
                    return
                }

                when (tag) {
                    "title" -> if (title == null) {
                        captureTag = "title"
                        buffer.setLength(0)
                    }

                    "creator" -> {
                        captureTag = "creator"
                        buffer.setLength(0)
                    }

                    "description" -> if (description == null) {
                        inDescription = true
                        descriptionBuffer.setLength(0)
                    }

                    "subject" -> {
                        captureTag = "subject"
                        buffer.setLength(0)
                    }

                    "date" -> if (publishYear == null) {
                        captureTag = "date"
                        buffer.setLength(0)
                    }

                    "meta" -> {
                        val nameAttr = attributes.getValue("name")?.lowercase()
                        val contentAttr = attributes.getValue("content")?.trim()
                        val propertyAttr = attributes.getValue("property")?.lowercase()

                        when (nameAttr) {
                            "cover" -> if (!contentAttr.isNullOrEmpty()) coverMetaId = contentAttr
                            "calibre:series" -> if (!contentAttr.isNullOrEmpty() && seriesName == null) {
                                seriesName = contentAttr
                            }

                            "calibre:series_index" -> if (!contentAttr.isNullOrEmpty() && seriesIndex == null) {
                                seriesIndex = contentAttr.toIntOrNull()
                                    ?: contentAttr.toDoubleOrNull()?.toInt()
                            }
                        }

                        if (propertyAttr == "belongs-to-collection" || propertyAttr == "group-position") {
                            captureTag = "meta"
                            activeMetaProperty = propertyAttr
                            buffer.setLength(0)
                        }
                    }

                    "item" -> {
                        val id = attributes.getValue("id")?.trim().orEmpty()
                        val href = attributes.getValue("href")?.trim().orEmpty()
                        val mediaType = attributes.getValue("media-type")?.trim().orEmpty()
                        val properties = attributes.getValue("properties")?.trim().orEmpty()
                        if (id.isNotEmpty() && href.isNotEmpty()) {
                            manifest[id] = ManifestItem(id, href, mediaType, properties)
                        }
                    }

                    "itemref" -> {
                        val idref = attributes.getValue("idref")?.trim()
                        if (!idref.isNullOrEmpty()) spineIdRefs.add(idref)
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inDescription) {
                    descriptionBuffer.append(ch, start, length)
                } else if (captureTag != null) {
                    buffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()

                if (inDescription) {
                    if (tag == "description") {
                        inDescription = false
                        description = BookGenreMapper.cleanHtmlToParagraphs(descriptionBuffer.toString())
                        descriptionBuffer.setLength(0)
                    } else if (tag == "p" || tag == "div" || tag == "li") {
                        descriptionBuffer.append("\n\n")
                    }
                    return
                }

                if (captureTag == tag) {
                    val value = buffer.toString().trim()
                    buffer.setLength(0)
                    captureTag = null
                    when (tag) {
                        "title" -> if (value.isNotEmpty() && title == null) title = value
                        "creator" -> if (value.isNotEmpty()) authors.add(value)
                        "subject" -> if (value.isNotEmpty()) rawSubjects.add(value)
                        "date" -> if (publishYear == null) {
                            publishYear = BookGenreMapper.extractPublishYear(value)
                        }

                        "meta" -> {
                            when (activeMetaProperty) {
                                "belongs-to-collection" -> if (value.isNotEmpty() && seriesName == null) {
                                    seriesName = value
                                }

                                "group-position" -> if (value.isNotEmpty() && seriesIndex == null) {
                                    seriesIndex = value.toIntOrNull() ?: value.toDoubleOrNull()?.toInt()
                                }
                            }
                            activeMetaProperty = null
                        }
                    }
                }
            }
        }

        try {
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            factory.newSAXParser().parse(
                InputSource(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8)),
                handler,
            )
        } catch (_: Exception) {
            // Keep partial results
        }

        val coverItem = manifest.values.firstOrNull { item ->
            item.properties.split(" ").any { it.equals("cover-image", ignoreCase = true) }
        } ?: coverMetaId?.let { id ->
            manifest[id]?.takeIf { it.mediaType.startsWith("image/", ignoreCase = true) }
        } ?: manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/", ignoreCase = true) &&
                (item.id.contains("cover", ignoreCase = true) || item.href.contains("cover", ignoreCase = true))
        }

        val firstContentSpineHref = spineIdRefs
            .mapNotNull { manifest[it] }
            .firstOrNull { !it.id.contains("cover", ignoreCase = true) && !it.href.contains("cover", ignoreCase = true) }
            ?.href
            ?: spineIdRefs.firstOrNull()?.let { manifest[it]?.href }

        return OpfInfo(
            title = title,
            authors = authors,
            seriesName = seriesName,
            seriesIndex = seriesIndex,
            description = description,
            publishYear = publishYear,
            genre = BookGenreMapper.formatGenresForStorage(rawSubjects),
            coverHref = coverItem?.href,
            coverMediaType = coverItem?.mediaType,
            spineCount = spineIdRefs.size,
            firstSpineHref = firstContentSpineHref,
        )
    }

    private fun estimatePages(zip: ZipFile, opfDir: String, spineCount: Int): Int {
        var htmlBytes = 0L
        val enumEntries = zip.entries()
        while (enumEntries.hasMoreElements()) {
            val e = enumEntries.nextElement()
            val lower = e.name.lowercase()
            if (!e.isDirectory && (lower.endsWith(".xhtml") || lower.endsWith(".html"))) {
                if (opfDir.isEmpty() || e.name.startsWith(opfDir)) {
                    htmlBytes += e.size.coerceAtLeast(0L)
                }
            }
        }
        val bySize = (htmlBytes / 2400L).toInt()
        return maxOf(1, bySize, spineCount * 3)
    }

    private fun findOpfEntryInZip(zip: ZipFile): String? {
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val e = entries.nextElement()
            if (!e.isDirectory && e.name.lowercase().endsWith(".opf")) {
                return e.name
            }
        }
        return null
    }

    private fun findEntryCaseInsensitive(zip: ZipFile, targetPath: String) =
        zip.entries().asSequence().firstOrNull { it.name.equals(targetPath, ignoreCase = true) }

    private fun resolveRelativePath(baseDir: String, href: String): String {
        val decodedHref = try {
            URLDecoder.decode(href, "UTF-8")
        } catch (_: Exception) {
            href
        }.substringBefore('#')

        val combined = if (baseDir.isEmpty()) decodedHref else "$baseDir/$decodedHref"
        val normalized = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (normalized.isNotEmpty()) normalized.removeLast()
                else -> normalized.addLast(segment)
            }
        }
        return normalized.joinToString("/")
    }

    private fun stripHtmlTags(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun fallbackMetadata(fallbackFileName: String): BookMetadata = BookMetadata(
        title = cleanTitleFromFilename(fallbackFileName),
        author = "Невідомий автор",
        format = BookFormat.EPUB,
        estimatedTotalPages = 1,
    )
}

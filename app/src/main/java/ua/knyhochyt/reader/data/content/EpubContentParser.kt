package ua.knyhochyt.reader.data.content

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLDecoder
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Full EPUB content parser following OPF <spine> reading order.
 * Parses both toc.ncx (navMap/navPoint) and EPUB3 nav.xhtml including fragment anchors (#id),
 * splits large single-file XHTML chapters by fragment anchors or <h1>/<h2>/<h3> headings,
 * strips junk CSS/scripts, extracts interactive footnotes, and runs fallback heading detection.
 */
object EpubContentParser {

    private data class TocEntry(
        val pathLower: String,
        val fragmentId: String?,
        val title: String,
    )

    private data class OpfStructure(
        val manifestHrefById: Map<String, String>,
        val manifestMediaById: Map<String, String>,
        val spineIdRefs: List<String>,
        val ncxHref: String?,
        val navHref: String?,
    )

    fun parse(file: File, fallbackBookTitle: String): BookDocument {
        return try {
            ZipFile(file).use { zip ->
                val entries = LinkedHashMap<String, ByteArray>()
                val enumEntries = zip.entries()
                while (enumEntries.hasMoreElements()) {
                    val e = enumEntries.nextElement()
                    if (!e.isDirectory) {
                        val lower = e.name.lowercase()
                        if (lower.endsWith(".xml") ||
                            lower.endsWith(".opf") ||
                            lower.endsWith(".ncx") ||
                            lower.endsWith(".xhtml") ||
                            lower.endsWith(".html") ||
                            lower.endsWith(".htm")
                        ) {
                            entries[e.name] = zip.getInputStream(e).readBytes()
                        }
                    }
                }
                parseFromEntries(entries, fallbackBookTitle)
            }
        } catch (_: Exception) {
            fallbackDocument(fallbackBookTitle)
        }
    }

    fun parse(inputStream: InputStream, fallbackBookTitle: String): BookDocument {
        val entries = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(inputStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val lower = entry.name.lowercase()
                        if (lower.endsWith(".xml") ||
                            lower.endsWith(".opf") ||
                            lower.endsWith(".ncx") ||
                            lower.endsWith(".xhtml") ||
                            lower.endsWith(".html") ||
                            lower.endsWith(".htm")
                        ) {
                            entries[entry.name] = zis.readBytes()
                        }
                    }
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            return fallbackDocument(fallbackBookTitle)
        }
        return parseFromEntries(entries, fallbackBookTitle)
    }

    private fun parseFromEntries(
        entries: Map<String, ByteArray>,
        fallbackBookTitle: String,
    ): BookDocument {
        val opfPath = findEntry(entries, "META-INF/container.xml")
            ?.let { parseContainerOpfPath(it) }
            ?: entries.keys.firstOrNull { it.lowercase().endsWith(".opf") }
            ?: return fallbackDocument(fallbackBookTitle)

        val opfBytes = findEntry(entries, opfPath) ?: return fallbackDocument(fallbackBookTitle)
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val structure = parseOpfStructure(opfBytes)

        // Parse NCX + EPUB3 Nav TOC entries preserving exact order and #fragment anchors
        val tocEntriesByPath = LinkedHashMap<String, MutableList<TocEntry>>()
        structure.ncxHref?.let { ncxHref ->
            val ncxPath = resolveRelativePath(opfDir, ncxHref).first
            val ncxDir = ncxPath.substringBeforeLast('/', missingDelimiterValue = "")
            findEntry(entries, ncxPath)?.let { ncxBytes ->
                parseNcxToc(ncxBytes, ncxDir, tocEntriesByPath)
            }
        }
        structure.navHref?.let { navHref ->
            val navPath = resolveRelativePath(opfDir, navHref).first
            val navDir = navPath.substringBeforeLast('/', missingDelimiterValue = "")
            findEntry(entries, navPath)?.let { navBytes ->
                parseNavToc(String(navBytes, Charsets.UTF_8), navDir, tocEntriesByPath)
            }
        }

        // First pass: collect footnote definitions across all XHTML/HTML files
        val footnoteTextById = LinkedHashMap<String, String>()
        for ((entryPath, bytes) in entries) {
            val lower = entryPath.lowercase()
            if (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) {
                collectFootnotesFromHtml(String(bytes, Charsets.UTF_8), footnoteTextById)
            }
        }

        val chapters = mutableListOf<BookChapter>()
        val referencedFootnoteKeys = LinkedHashMap<String, String>()
        val navLowerPath = structure.navHref?.let { resolveRelativePath(opfDir, it).first.lowercase() }

        // Second pass: walk OPF <spine> in reading order
        for (idref in structure.spineIdRefs) {
            val href = structure.manifestHrefById[idref] ?: continue
            val (fullPath, _) = resolveRelativePath(opfDir, href)
            val htmlBytes = findEntry(entries, fullPath) ?: continue
            val lowerPath = fullPath.lowercase()
            if (lowerPath == navLowerPath) continue

            val rawHtml = String(htmlBytes, Charsets.UTF_8)
            val fileTocEntries = tocEntriesByPath[lowerPath].orEmpty()

            val extractedChapters = parseSpineFileIntoChapters(
                html = rawHtml,
                tocEntries = fileTocEntries,
                fallbackBookTitle = fallbackBookTitle,
                currentChapterCount = chapters.size,
                footnoteTextById = footnoteTextById,
                referencedFootnoteKeys = referencedFootnoteKeys,
            )
            chapters.addAll(extractedChapters)
        }

        // Build final FootnoteItem map
        val footnotes = LinkedHashMap<String, FootnoteItem>()
        for ((id, markerKey) in referencedFootnoteKeys) {
            val text = footnoteTextById[id] ?: continue
            val label = FootnoteMarkerRegex.formatLabel(markerKey)
            val title = if (markerKey == "*") "Примітка *" else "Примітка $label"
            footnotes[markerKey] = FootnoteItem(
                key = markerKey,
                label = label,
                title = title,
                text = text,
            )
        }
        for ((id, text) in footnoteTextById) {
            val digits = Regex("(\\d+)").find(id)?.groupValues?.getOrNull(1)
            if (digits != null && !footnotes.containsKey(digits)) {
                footnotes[digits] = FootnoteItem(
                    key = digits,
                    label = "[$digits]",
                    title = "Примітка [$digits]",
                    text = text,
                )
            }
        }

        val finalChapters = ChapterHeadingDetector.splitFallbackChaptersIfNeeded(chapters)
        return if (finalChapters.isEmpty()) {
            fallbackDocument(fallbackBookTitle)
        } else {
            BookDocument.fromChapters(finalChapters, footnotes)
        }
    }

    private fun parseSpineFileIntoChapters(
        html: String,
        tocEntries: List<TocEntry>,
        fallbackBookTitle: String,
        currentChapterCount: Int,
        footnoteTextById: Map<String, String>,
        referencedFootnoteKeys: MutableMap<String, String>,
    ): List<BookChapter> {
        val cleanedBody = cleanHtmlBody(html, footnoteTextById, referencedFootnoteKeys)

        // Strategy A: Split by multiple TOC fragment anchors (#id) pointing into this XHTML file
        val anchorEntries = tocEntries.filter { !it.fragmentId.isNullOrBlank() }
        if (anchorEntries.size >= 2) {
            val anchorSplits = splitHtmlByAnchors(cleanedBody, anchorEntries)
            if (anchorSplits.size >= 2) {
                val chapters = mutableListOf<BookChapter>()
                for ((title, sliceHtml) in anchorSplits) {
                    val paragraphs = extractParagraphsFromHtml(sliceHtml, title, footnoteTextById)
                    if (paragraphs.isNotEmpty()) {
                        chapters.add(
                            BookChapter(
                                index = currentChapterCount + chapters.size,
                                title = title,
                                paragraphs = paragraphs,
                            ),
                        )
                    }
                }
                if (chapters.isNotEmpty()) return chapters
            }
        }

        // Strategy B: Split a multi-chapter XHTML file by <h1>/<h2>/<h3> headings
        val headingMatches = Regex(
            "<h([1-3])[^>]*>(.*?)</h\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).findAll(cleanedBody).toList()

        if (headingMatches.size >= 2) {
            val chapters = mutableListOf<BookChapter>()
            // Leading prose before first heading (if substantial)
            val preSlice = cleanedBody.substring(0, headingMatches.first().range.first)
            val preParas = extractParagraphsFromHtml(preSlice, null, footnoteTextById)
            if (preParas.isNotEmpty()) {
                val preTitle = tocEntries.firstOrNull { it.fragmentId == null }?.title
                    ?: if (currentChapterCount == 0) fallbackBookTitle else "Розділ ${currentChapterCount + 1}"
                chapters.add(
                    BookChapter(
                        index = currentChapterCount + chapters.size,
                        title = preTitle,
                        paragraphs = preParas,
                    ),
                )
            }

            for (i in headingMatches.indices) {
                val match = headingMatches[i]
                val headingText = stripAndClean(match.groupValues[2])
                val startIdx = match.range.last + 1
                val endIdx = if (i + 1 < headingMatches.size) headingMatches[i + 1].range.first else cleanedBody.length
                val slice = cleanedBody.substring(startIdx, endIdx)
                val paras = extractParagraphsFromHtml(slice, headingText, footnoteTextById)
                if (paras.isNotEmpty()) {
                    val resolvedTitle = headingText.ifBlank {
                        "Розділ ${currentChapterCount + chapters.size + 1}"
                    }
                    chapters.add(
                        BookChapter(
                            index = currentChapterCount + chapters.size,
                            title = resolvedTitle,
                            paragraphs = paras,
                        ),
                    )
                }
            }
            if (chapters.isNotEmpty()) return chapters
        }

        // Strategy C: Single chapter per XHTML spine file — prefer richer real title over generic number/label
        val headingFromTag = headingMatches.firstOrNull()?.groupValues?.getOrNull(2)
            ?.let(::stripAndClean)?.takeIf { it.isNotBlank() }
        val tocTitle = tocEntries.firstOrNull()?.title?.takeIf { it.isNotBlank() }
        val resolvedTitle = pickRicherChapterTitle(tocTitle, headingFromTag)
            ?: if (currentChapterCount == 0) fallbackBookTitle else "Розділ ${currentChapterCount + 1}"

        val paragraphs = extractParagraphsFromHtml(cleanedBody, headingFromTag ?: resolvedTitle, footnoteTextById)
        return if (paragraphs.isEmpty()) {
            emptyList()
        } else {
            listOf(
                BookChapter(
                    index = currentChapterCount,
                    title = resolvedTitle,
                    paragraphs = paragraphs,
                ),
            )
        }
    }

    private fun pickRicherChapterTitle(tocTitle: String?, htmlHeading: String?): String? {
        if (tocTitle.isNullOrBlank()) return htmlHeading
        if (htmlHeading.isNullOrBlank()) return tocTitle
        // If one is purely numeric or generic (e.g. "Розділ 2") and the other has the full title, prefer the richer one
        val tocIsGeneric = ChapterHeadingDetector.isStandaloneChapterNumber(tocTitle) ||
            Regex("^(?:розділ|глава|chapter)\\s+\\d+\\.?$", RegexOption.IGNORE_CASE).matches(tocTitle.trim())
        val htmlIsGeneric = ChapterHeadingDetector.isStandaloneChapterNumber(htmlHeading) ||
            Regex("^(?:розділ|глава|chapter)\\s+\\d+\\.?$", RegexOption.IGNORE_CASE).matches(htmlHeading.trim())
        return when {
            tocIsGeneric && !htmlIsGeneric -> htmlHeading
            !tocIsGeneric && htmlIsGeneric -> tocTitle
            htmlHeading.length > tocTitle.length && htmlHeading.contains(tocTitle, ignoreCase = true) -> htmlHeading
            else -> tocTitle
        }
    }

    private fun splitHtmlByAnchors(
        body: String,
        anchorEntries: List<TocEntry>,
    ): List<Pair<String, String>> {
        val located = mutableListOf<Triple<Int, String, String>>() // (charIndex, fragmentId, title)
        for (entry in anchorEntries) {
            val id = entry.fragmentId ?: continue
            val escaped = Regex.escape(id)
            val anchorRegex = Regex(
                """(?:id|name)\s*=\s*["']$escaped["']""",
                RegexOption.IGNORE_CASE,
            )
            val m = anchorRegex.find(body)
            if (m != null) {
                // Back up to the start of the enclosing opening tag '<'
                val tagStart = body.lastIndexOf('<', m.range.first).coerceAtLeast(0)
                located.add(Triple(tagStart, id, entry.title))
            }
        }
        val sorted = located.distinctBy { it.first }.sortedBy { it.first }
        if (sorted.size < 2) return emptyList()

        val slices = mutableListOf<Pair<String, String>>()
        for (i in sorted.indices) {
            val start = sorted[i].first
            val end = if (i + 1 < sorted.size) sorted[i + 1].first else body.length
            slices.add(sorted[i].third to body.substring(start, end))
        }
        return slices
    }

    private fun cleanHtmlBody(
        html: String,
        footnoteTextById: Map<String, String>,
        referencedFootnoteKeys: MutableMap<String, String>,
    ): String {
        var body = Regex("<body[^>]*>(.*?)</body>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1) ?: html

        body = body
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), " ")
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(
                Regex(
                    "<aside[^>]*epub:type\\s*=\\s*[\"'][^\"']*(?:footnote|endnote|note)[^\"']*[\"'][^>]*>.*?</aside>",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
                ),
                " ",
            )

        // Convert inline footnote links into clean clickable markers [1], [2], *
        val linkRegex = Regex(
            "<a\\s+([^>]*)>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        body = linkRegex.replace(body) { match ->
            val attrs = match.groupValues[1]
            val innerText = decodeHtmlEntities(match.groupValues[2].replace(Regex("<[^>]+>"), "")).trim()
            val href = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.getOrNull(1).orEmpty()
            val fragmentId = href.substringAfter('#', missingDelimiterValue = "").trim()
            val isNoteref = attrs.contains("noteref", ignoreCase = true) ||
                attrs.contains("footnote", ignoreCase = true) ||
                (fragmentId.isNotEmpty() && footnoteTextById.containsKey(fragmentId))

            if (isNoteref && fragmentId.isNotEmpty()) {
                val cleanKey = innerText
                    .removePrefix("[")
                    .removeSuffix("]")
                    .removePrefix("(")
                    .removeSuffix(")")
                    .trim()
                    .ifEmpty { fragmentId.filter { it.isDigit() }.ifEmpty { (referencedFootnoteKeys.size + 1).toString() } }
                val normalizedKey = if (cleanKey == "*") "*" else cleanKey.lowercase()
                referencedFootnoteKeys[fragmentId] = normalizedKey
                " ${FootnoteMarkerRegex.formatLabel(normalizedKey)} "
            } else {
                innerText
            }
        }
        return body
    }

    private fun extractParagraphsFromHtml(
        htmlSlice: String,
        headingToSkip: String?,
        footnoteTextById: Map<String, String>,
    ): List<String> {
        val blockRegex = Regex(
            "<(p|blockquote|li)([^>]*)>(.*?)</\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val paragraphs = mutableListOf<String>()
        for (match in blockRegex.findAll(htmlSlice)) {
            val attrs = match.groupValues[2]
            val id = Regex("id\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.getOrNull(1)
            if (id != null && footnoteTextById.containsKey(id) &&
                (id.contains("fn", ignoreCase = true) || id.contains("note", ignoreCase = true))
            ) {
                continue
            }
            val text = stripAndClean(match.groupValues[3])
            if (text.isNotEmpty() && text != headingToSkip) {
                paragraphs.add(text)
            }
        }

        if (paragraphs.isEmpty()) {
            val divRegex = Regex("<div[^>]*>([^<]{25,})</div>", RegexOption.IGNORE_CASE)
            for (match in divRegex.findAll(htmlSlice)) {
                val text = stripAndClean(match.groupValues[1])
                if (text.isNotEmpty() && text != headingToSkip) {
                    paragraphs.add(text)
                }
            }
        }
        return paragraphs
    }

    private fun collectFootnotesFromHtml(
        html: String,
        target: MutableMap<String, String>,
    ) {
        val asideRegex = Regex(
            "<aside([^>]*)>(.*?)</aside>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (m in asideRegex.findAll(html)) {
            val attrs = m.groupValues[1]
            val id = Regex("id\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.getOrNull(1)?.trim() ?: continue
            val text = stripAndClean(m.groupValues[2])
            if (text.isNotEmpty()) target[id] = text
        }

        val genericNoteRegex = Regex(
            "<(p|div|li|section)([^>]*id\\s*=\\s*[\"']([^\"']*(?:fn|note|ftn|endnote)[^\"']*)[\"'][^>]*)>(.*?)</\\1>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (m in genericNoteRegex.findAll(html)) {
            val id = m.groupValues[3].trim()
            if (id.isEmpty() || target.containsKey(id)) continue
            val text = stripAndClean(m.groupValues[4])
            if (text.isNotEmpty()) target[id] = text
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
                    foundPath = attributes.getValue("full-path")?.trim()?.takeIf { it.isNotEmpty() }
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
            // Ignore
        }
        return foundPath
    }

    private fun parseOpfStructure(bytes: ByteArray): OpfStructure {
        val hrefById = LinkedHashMap<String, String>()
        val mediaById = LinkedHashMap<String, String>()
        val spine = mutableListOf<String>()
        var ncxId: String? = null
        var navHref: String? = null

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
                when (tag) {
                    "item" -> {
                        val id = attributes.getValue("id")?.trim().orEmpty()
                        val href = attributes.getValue("href")?.trim().orEmpty()
                        val media = attributes.getValue("media-type")?.trim().orEmpty()
                        val props = attributes.getValue("properties")?.trim().orEmpty()
                        if (id.isNotEmpty() && href.isNotEmpty()) {
                            hrefById[id] = href
                            mediaById[id] = media
                            if (props.split(" ").any { it.equals("nav", ignoreCase = true) }) {
                                navHref = href
                            }
                            if (media.equals("application/x-dtbncx+xml", ignoreCase = true) && ncxId == null) {
                                ncxId = id
                            }
                        }
                    }

                    "spine" -> {
                        val tocAttr = attributes.getValue("toc")?.trim()
                        if (!tocAttr.isNullOrEmpty()) ncxId = tocAttr
                    }

                    "itemref" -> {
                        val idref = attributes.getValue("idref")?.trim()
                        val linear = attributes.getValue("linear")?.lowercase()
                        if (!idref.isNullOrEmpty() && linear != "no") {
                            spine.add(idref)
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
            // Keep partial
        }

        return OpfStructure(
            manifestHrefById = hrefById,
            manifestMediaById = mediaById,
            spineIdRefs = spine,
            ncxHref = ncxId?.let { hrefById[it] },
            navHref = navHref,
        )
    }

    private fun parseNcxToc(
        bytes: ByteArray,
        ncxDir: String,
        target: MutableMap<String, MutableList<TocEntry>>,
    ) {
        val handler = object : DefaultHandler() {
            private var inNavLabel = false
            private var inText = false
            private val textBuf = StringBuilder()
            private var pendingLabel: String? = null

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
                    "navlabel" -> inNavLabel = true
                    "text" -> if (inNavLabel) {
                        inText = true
                        textBuf.setLength(0)
                    }

                    "content" -> {
                        val src = attributes.getValue("src")?.trim().orEmpty()
                        val label = pendingLabel
                        if (src.isNotEmpty() && !label.isNullOrBlank()) {
                            val (resolvedPath, fragment) = resolveRelativePath(ncxDir, src)
                            val key = resolvedPath.lowercase()
                            val list = target.getOrPut(key) { mutableListOf() }
                            if (list.none { it.fragmentId == fragment && it.title == label }) {
                                list.add(TocEntry(key, fragment, label))
                            }
                        }
                        pendingLabel = null
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inText) textBuf.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty())
                    .substringAfter(':')
                    .lowercase()
                when (tag) {
                    "text" -> if (inText) {
                        inText = false
                        pendingLabel = textBuf.toString().replace(Regex("\\s+"), " ").trim()
                    }

                    "navlabel" -> inNavLabel = false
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
            // Ignore malformed NCX
        }
    }

    private fun parseNavToc(
        html: String,
        navDir: String,
        target: MutableMap<String, MutableList<TocEntry>>,
    ) {
        val navBlock = Regex(
            "<nav[^>]*epub:type\\s*=\\s*[\"'][^\"']*toc[^\"']*[\"'][^>]*>(.*?)</nav>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(html)?.groupValues?.getOrNull(1) ?: html

        val linkRegex = Regex(
            "<a[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (match in linkRegex.findAll(navBlock)) {
            val href = match.groupValues[1].trim()
            val label = stripAndClean(match.groupValues[2])
            if (href.isNotEmpty() && label.isNotEmpty()) {
                val (resolvedPath, fragment) = resolveRelativePath(navDir, href)
                val key = resolvedPath.lowercase()
                val list = target.getOrPut(key) { mutableListOf() }
                if (list.none { it.fragmentId == fragment }) {
                    list.add(TocEntry(key, fragment, label))
                }
            }
        }
    }

    private fun findEntry(entries: Map<String, ByteArray>, path: String): ByteArray? {
        return entries[path]
            ?: entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value
    }

    private fun resolveRelativePath(baseDir: String, href: String): Pair<String, String?> {
        val rawPath = href.substringBefore('#')
        val fragment = href.substringAfter('#', missingDelimiterValue = "").trim().takeIf { it.isNotEmpty() }
        val decodedPath = try {
            URLDecoder.decode(rawPath, "UTF-8")
        } catch (_: Exception) {
            rawPath
        }

        val combined = if (baseDir.isEmpty()) decodedPath else "$baseDir/$decodedPath"
        val normalized = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (normalized.isNotEmpty()) normalized.removeLast()
                else -> normalized.addLast(segment)
            }
        }
        return normalized.joinToString("/") to fragment
    }

    private fun stripAndClean(raw: String): String {
        val noTags = raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
        return decodeHtmlEntities(noTags)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun decodeHtmlEntities(raw: String): String {
        var result = raw
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&ldquo;", "«")
            .replace("&rdquo;", "»")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")

        result = Regex("&#(\\d+);").replace(result) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else ""
        }
        result = Regex("&#x([0-9a-fA-F]+);").replace(result) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else ""
        }
        return result
    }

    private fun fallbackDocument(bookTitle: String): BookDocument = BookDocument.fromChapters(
        chapters = listOf(
            BookChapter(
                index = 0,
                title = bookTitle,
                paragraphs = listOf("Не вдалося розібрати текст файлу EPUB."),
            ),
        ),
    )
}

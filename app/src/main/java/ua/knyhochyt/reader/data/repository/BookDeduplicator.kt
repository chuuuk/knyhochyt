package ua.knyhochyt.reader.data.repository

import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat

/**
 * Deduplicates identical books that exist in multiple formats or folders (e.g., EPUB + FB2 + PDF)
 * without ever deleting files from device storage.
 *
 * Matching rules:
 * 1. Title normalization: lowercase, trimmed, apostrophes folded, punctuation/quotes/dashes removed,
 *    copy suffixes `(1)` / `_2` / `(copy)` stripped, years `(2015)` / `2024`, bracketed format tags
 *    `[pdf, epub]`, and standalone format words (`pdf`, `epub`, `fb2`, `txt`) stripped.
 * 2. Order-independent author normalization: sorted set of lowercase author words
 *    (so "Лоран Гунель" and "Гунель Лоран" produce the same token set).
 * 3. Missing/unknown author fallback: blank, placeholder ("Невідомий автор", "Unknown", "—"),
 *    and PDF fallback authors ("PDF • 210 стор.", "PDF-документ") merge with matching copies.
 * 4. Co-author / partial author match: matching title where one author's word set is a subset
 *    of the other's (checked in native script and simplified Latin transliteration).
 * 5. Word-containment match (for raw PDF filenames lacking metadata): if one copy has a missing/
 *    unknown author, checks if its normalized title word set contains all words of the clean book's
 *    normalized title (both native script and simplified Cyrillic-to-Latin transliteration key).
 * 6. Cyrillic-to-Latin transliteration key: normalizes `j`/`y`/`i`, `kh`/`h`, `w`/`v`, and double
 *    letters so Cyrillic titles like "Століття Якова" merge with Latin-filename PDFs like
 *    "Lys V Stolittja Jakova 2010".
 *
 * Winner priority:
 * 1. Copy with existing reading progress (`progressPercent > 0 || currentPage > 0 || lastReadTimestamp > 0`).
 * 2. Strict format priority: EPUB -> FB2 -> TXT -> PDF.
 * 3. Richer metadata (known author, cover, description/annotation, genre, year, series).
 */
object BookDeduplicator {

    private val APOSTROPHES_REGEX = Regex("['’`ʼ\\u02BC]")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val COPY_SUFFIX_REGEX = Regex(
        "(?:\\s*\\(\\s*\\d+\\s*\\)|\\s*\\[\\s*\\d+\\s*]|\\s*_\\d+|\\s*\\(\\s*(?:copy|копія)(?:\\s*\\d+)?\\s*\\)|\\s*-\\s*(?:copy|копія)(?:\\s*\\d+)?)$",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETED_FORMAT_TAGS_REGEX = Regex(
        "[\\[(]\\s*(?:pdf|epub|fb2|txt|djvu|mobi|rtf|doc|docx|zip)(?:\\s*[,;/+&\\s-]+\\s*(?:pdf|epub|fb2|txt|djvu|mobi|rtf|doc|docx|zip))*\\s*[\\])]",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETED_YEAR_REGEX = Regex(
        "[\\[(]\\s*(?:19\\d{2}|20\\d{2})\\s*[\\])]",
    )
    private val STANDALONE_YEAR_REGEX = Regex("^(?:19\\d{2}|20\\d{2})$")
    private val PDF_PLACEHOLDER_AUTHOR_REGEX = Regex(
        "^(?:pdf(?:\\s+\\d+\\s*(?:стор\\.?|сторінок|стр\\.?|pages?|p\\.?))?|pdf\\s*(?:документ|document|файл|file)|(?:txt|fb2|epub)\\s*(?:документ|document|файл|file)?)$",
        RegexOption.IGNORE_CASE,
    )

    private val FORMAT_NOISE_WORDS: Set<String> = setOf(
        "pdf",
        "epub",
        "fb2",
        "txt",
        "djvu",
        "mobi",
        "rtf",
        "zip",
    )

    private val UNKNOWN_AUTHOR_PLACEHOLDERS: Set<String> = setOf(
        "",
        "невідомий автор",
        "невідомий",
        "неизвестный автор",
        "неизвестный",
        "unknown",
        "unknown author",
        "anonymous",
        "анонім",
        "без автора",
        "n a",
        "na",
        "none",
        "pdf",
        "pdf документ",
        "pdf document",
    )

    fun normalizeTitle(raw: String): String {
        var cleaned = raw.trim().lowercase()
        // Strip bracketed format tags like "[pdf, epub]" and bracketed years like "(2015)"
        cleaned = BRACKETED_FORMAT_TAGS_REGEX.replace(cleaned, " ")
        cleaned = BRACKETED_YEAR_REGEX.replace(cleaned, " ")

        // Repeatedly strip trailing copy suffixes like "Book (1)", "Book_2", "Book (copy)"
        while (true) {
            val next = COPY_SUFFIX_REGEX.replace(cleaned, "").trim()
            if (next == cleaned) break
            cleaned = next
        }

        val tokens = cleaned
            .replace(APOSTROPHES_REGEX, "")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) return ""

        // Strip standalone format words ("pdf", "epub", "fb2", "txt") and standalone years ("2010", "2024")
        // only when meaningful title tokens remain (so titles like "1984" are preserved).
        val withoutNoise = tokens.filterNot { token ->
            token in FORMAT_NOISE_WORDS || STANDALONE_YEAR_REGEX.matches(token)
        }
        val effectiveTokens = if (withoutNoise.isNotEmpty()) withoutNoise else tokens
        return effectiveTokens.joinToString(" ")
    }

    fun normalizeTitleWords(raw: String): Set<String> {
        val norm = normalizeTitle(raw)
        if (norm.isEmpty()) return emptySet()
        return norm.split(' ').filter { it.isNotEmpty() }.toSet()
    }

    /**
     * Generates a simplified Latin transliteration key normalizing Ukrainian/Russian Cyrillic
     * and unifying common Latin spelling variants (`j`/`y`/`i`, `kh`/`h`, `w`/`v`, double letters).
     */
    fun transliterateToLatinKey(normalizedText: String): String {
        if (normalizedText.isBlank()) return ""
        val sb = StringBuilder(normalizedText.length * 2)
        for (ch in normalizedText.lowercase()) {
            when (ch) {
                'а' -> sb.append('a')
                'б' -> sb.append('b')
                'в' -> sb.append('v')
                'г' -> sb.append('h')
                'ґ' -> sb.append('g')
                'д' -> sb.append('d')
                'е', 'э' -> sb.append('e')
                'є' -> sb.append("ie")
                'ё' -> sb.append('e')
                'ж' -> sb.append("zh")
                'з' -> sb.append('z')
                'и', 'ы' -> sb.append('i')
                'і', 'ї', 'й' -> sb.append('i')
                'к' -> sb.append('k')
                'л' -> sb.append('l')
                'м' -> sb.append('m')
                'н' -> sb.append('n')
                'о' -> sb.append('o')
                'п' -> sb.append('p')
                'р' -> sb.append('r')
                'с' -> sb.append('s')
                'т' -> sb.append('t')
                'у' -> sb.append('u')
                'ф' -> sb.append('f')
                'х' -> sb.append("kh")
                'ц' -> sb.append("ts")
                'ч' -> sb.append("ch")
                'ш' -> sb.append("sh")
                'щ' -> sb.append("sh")
                'ь', 'ъ' -> Unit
                'ю' -> sb.append("iu")
                'я' -> sb.append("ia")
                'j', 'y' -> sb.append('i')
                'w' -> sb.append('v')
                else -> if (ch in 'a'..'z' || ch in '0'..'9' || ch == ' ') {
                    sb.append(ch)
                }
            }
        }
        val rawLatin = sb.toString()
            .replace("shch", "sh")
            .replace("sch", "sh")
            .replace("kh", "h")
            .replace("g", "h")
            .replace("x", "ks")

        // Collapse consecutive repeated letters (e.g. "stolittia" -> "stolitia", "ii" -> "i")
        val collapsed = StringBuilder(rawLatin.length)
        var prev = '\u0000'
        for (ch in rawLatin) {
            if (ch == ' ') {
                if (collapsed.isNotEmpty() && prev != ' ') {
                    collapsed.append(' ')
                    prev = ' '
                }
            } else if (ch != prev) {
                collapsed.append(ch)
                prev = ch
            }
        }
        return collapsed.toString().trim()
    }

    fun normalizeAuthorTokens(raw: String?): Set<String> {
        val cleaned = raw.orEmpty()
            .trim()
            .lowercase()
            .replace(APOSTROPHES_REGEX, "")
            .replace(NON_ALNUM_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned in UNKNOWN_AUTHOR_PLACEHOLDERS) return emptySet()
        if (PDF_PLACEHOLDER_AUTHOR_REGEX.matches(cleaned)) return emptySet()
        return cleaned.split(' ')
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun normalizeKey(title: String, author: String): String {
        val normTitle = normalizeTitle(title)
        val normAuthor = normalizeAuthorTokens(author).sorted().joinToString(" ")
        return "$normTitle|$normAuthor"
    }

    fun areSameBook(first: BookEntity, second: BookEntity): Boolean {
        return areSameBookFeatures(extractFeatures(first), extractFeatures(second))
    }

    fun formatPriority(format: BookFormat): Int = when (format) {
        BookFormat.EPUB -> 0
        BookFormat.FB2 -> 1
        BookFormat.TXT -> 2
        BookFormat.PDF -> 3
    }

    fun deduplicate(books: List<BookEntity>): List<BookEntity> {
        if (books.size <= 1) return books

        val indexed = books.mapIndexed { index, book ->
            IndexedBook(index = index, book = book, features = extractFeatures(book))
        }

        // Partition known-author books and unknown-author books so an unknown copy never
        // bridges two genuinely different known authors sharing the same title.
        val knownClusters = mutableListOf<BookCluster>()
        val unknownItems = mutableListOf<IndexedBook>()

        for (item in indexed) {
            if (item.features.normTitle.isEmpty()) {
                knownClusters.add(BookCluster(firstOrder = item.index, items = mutableListOf(item)))
                continue
            }
            if (item.features.authorTokens.isEmpty()) {
                unknownItems.add(item)
            } else {
                val matchingCluster = knownClusters.firstOrNull { cluster ->
                    cluster.items.any { existing ->
                        existing.features.authorTokens.isNotEmpty() &&
                            areSameBookFeatures(existing.features, item.features)
                    }
                }
                if (matchingCluster != null) {
                    matchingCluster.items.add(item)
                } else {
                    knownClusters.add(BookCluster(firstOrder = item.index, items = mutableListOf(item)))
                }
            }
        }

        // Attach each unknown-author book to the most specific matching known-author cluster
        val unmatchedUnknowns = mutableListOf<IndexedBook>()
        for (unknown in unknownItems) {
            var bestCluster: BookCluster? = null
            var bestSpecificity = -1
            for (cluster in knownClusters) {
                var clusterScore = -1
                for (member in cluster.items) {
                    if (member.features.authorTokens.isEmpty()) continue
                    if (areSameBookFeatures(member.features, unknown.features)) {
                        val specificity = member.features.titleWords.size * 100 + member.features.normTitle.length
                        if (specificity > clusterScore) {
                            clusterScore = specificity
                        }
                    }
                }
                if (clusterScore > bestSpecificity) {
                    bestSpecificity = clusterScore
                    bestCluster = cluster
                }
            }
            if (bestCluster != null) {
                bestCluster.items.add(unknown)
                if (unknown.index < bestCluster.firstOrder) {
                    bestCluster.firstOrder = unknown.index
                }
            } else {
                unmatchedUnknowns.add(unknown)
            }
        }

        // Cluster remaining unknown-author books among themselves
        val unknownClusters = mutableListOf<BookCluster>()
        for (item in unmatchedUnknowns) {
            val matching = unknownClusters.firstOrNull { cluster ->
                cluster.items.any { existing ->
                    areSameBookFeatures(existing.features, item.features)
                }
            }
            if (matching != null) {
                matching.items.add(item)
            } else {
                unknownClusters.add(BookCluster(firstOrder = item.index, items = mutableListOf(item)))
            }
        }

        val allClusters = (knownClusters + unknownClusters).sortedBy { it.firstOrder }
        return allClusters.map { cluster ->
            pickWinner(cluster.items.map { it.book })
        }
    }

    private data class BookFeatures(
        val normTitle: String,
        val titleWords: Set<String>,
        val latinTitle: String,
        val latinWords: Set<String>,
        val authorTokens: Set<String>,
        val latinAuthorTokens: Set<String>,
    )

    private data class IndexedBook(
        val index: Int,
        val book: BookEntity,
        val features: BookFeatures,
    )

    private data class BookCluster(
        var firstOrder: Int,
        val items: MutableList<IndexedBook>,
    )

    private fun extractFeatures(book: BookEntity): BookFeatures {
        val normTitle = normalizeTitle(book.title)
        val titleWords = if (normTitle.isEmpty()) emptySet() else normTitle.split(' ').toSet()
        val latinTitle = transliterateToLatinKey(normTitle)
        val latinWords = if (latinTitle.isEmpty()) emptySet() else latinTitle.split(' ').toSet()
        val authorTokens = normalizeAuthorTokens(book.author)
        val latinAuthorTokens = authorTokens
            .map { transliterateToLatinKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()
        return BookFeatures(
            normTitle = normTitle,
            titleWords = titleWords,
            latinTitle = latinTitle,
            latinWords = latinWords,
            authorTokens = authorTokens,
            latinAuthorTokens = latinAuthorTokens,
        )
    }

    private fun areSameBookFeatures(a: BookFeatures, b: BookFeatures): Boolean {
        if (a.normTitle.isEmpty() || b.normTitle.isEmpty()) return false

        val exactTitleMatch = a.normTitle == b.normTitle ||
            (a.latinTitle.isNotEmpty() && a.latinTitle == b.latinTitle)

        if (exactTitleMatch) {
            return authorsMatch(a, b)
        }

        // Word-containment match when at least one copy has a missing/unknown author
        val aUnknown = a.authorTokens.isEmpty()
        val bUnknown = b.authorTokens.isEmpty()
        if (!aUnknown && !bUnknown) return false

        // Check if the clean book's title words are fully contained in the unknown-author copy's title words
        if (bUnknown && titleContainsClean(container = b, clean = a)) return true
        if (aUnknown && titleContainsClean(container = a, clean = b)) return true

        return false
    }

    private fun titleContainsClean(container: BookFeatures, clean: BookFeatures): Boolean {
        val nativeContained = clean.titleWords.isNotEmpty() &&
            container.titleWords.size > clean.titleWords.size &&
            container.titleWords.containsAll(clean.titleWords)

        val latinContained = clean.latinWords.isNotEmpty() &&
            container.latinWords.size > clean.latinWords.size &&
            container.latinWords.containsAll(clean.latinWords)

        if (!nativeContained && !latinContained) return false

        val cleanWordCount = if (nativeContained) clean.titleWords.size else clean.latinWords.size
        val cleanLength = if (nativeContained) clean.normTitle.length else clean.latinTitle.length

        // Multi-word titles (e.g. "Африка, сни", "Століття Якова", "Нові Темні Віки. Колонія")
        if (cleanWordCount >= 2 && cleanLength >= 5) {
            return true
        }

        // Single-word titles (e.g. "Місто", "Дюна"): require author token overlap inside the
        // container filename so we never falsely merge "Дюна" with "Дюна Месія".
        if (cleanWordCount == 1) {
            val hasAuthorOverlap =
                clean.authorTokens.any { token -> token.length >= 3 && token in container.titleWords } ||
                    clean.latinAuthorTokens.any { token -> token.length >= 3 && token in container.latinWords }
            return hasAuthorOverlap
        }

        return false
    }

    private fun authorsMatch(a: BookFeatures, b: BookFeatures): Boolean {
        if (a.authorTokens.isEmpty() || b.authorTokens.isEmpty()) return true
        if (tokenSetsMatch(a.authorTokens, b.authorTokens)) return true
        return tokenSetsMatch(a.latinAuthorTokens, b.latinAuthorTokens)
    }

    private fun tokenSetsMatch(tokensA: Set<String>, tokensB: Set<String>): Boolean {
        if (tokensA.isEmpty() || tokensB.isEmpty()) return false
        return tokensA == tokensB ||
            tokensA.containsAll(tokensB) ||
            tokensB.containsAll(tokensA)
    }

    private fun pickWinner(candidates: List<BookEntity>): BookEntity {
        return candidates.sortedWith(
            compareByDescending<BookEntity> { hasReadingProgress(it) }
                .thenByDescending { it.progressPercent }
                .thenByDescending { it.lastReadTimestamp }
                .thenBy { formatPriority(it.format) }
                .thenByDescending { metadataRichnessScore(it) }
                .thenBy { it.id },
        ).first()
    }

    private fun hasReadingProgress(book: BookEntity): Boolean =
        book.status != ua.knyhochyt.reader.data.local.BookStatus.NEW ||
            book.progressPercent > 0 ||
            book.currentPage > 0 ||
            book.lastReadTimestamp > 0L

    private fun metadataRichnessScore(book: BookEntity): Int {
        var score = 0
        if (normalizeAuthorTokens(book.author).isNotEmpty()) score += 2
        if (!book.coverPath.isNullOrBlank()) score += 2
        if (!book.description.isNullOrBlank()) score += 2
        if (!book.genre.isNullOrBlank()) score += 1
        if (!book.publishYear.isNullOrBlank()) score += 1
        if (!book.seriesName.isNullOrBlank()) score += 1
        return score
    }
}

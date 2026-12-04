package ua.knyhochyt.reader.data.backup

import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.repository.BookDeduplicator
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Locale

sealed interface RestoredBookTarget {
    data class Existing(val bookId: Long) : RestoredBookTarget
    data class NewInsert(val insertIndex: Int) : RestoredBookTarget
}

data class PlannedCustomTabRestore(
    val existingTabId: Long?,
    val name: String,
    val sortOrder: Int,
    val bookTargets: List<RestoredBookTarget>,
)

data class BackupRestorePlan(
    val booksToUpdate: List<BookEntity>,
    val booksToInsert: List<BookEntity>,
    val lastReadTarget: RestoredBookTarget?,
    val customTabs: List<PlannedCustomTabRestore>,
    val totalBooksInBackup: Int,
    val matchedExistingCount: Int,
    val insertedCount: Int,
    val restoredBooksCount: Int,
    val readingBooksCount: Int,
    val finishedBooksCount: Int,
)

/**
 * Pure domain planner for matching and merging JSON backup entries against the local Room library.
 *
 * Matching order (strictest to most flexible):
 * 1. Exact `uriString` / normalized URI key / normalized relative storage path
 *    (bridges `file:///storage/emulated/0/...` and SAF `content://.../document/primary%3A...`
 *    including arbitrarily nested Cyrillic subfolders like `Books/Багряний І. Тигролови (2015)/...`).
 * 2. Decoded normalized file name (exact decoded filename -> loose separator-folded filename ->
 *    extension-stripped filename stem when corroborated or unique).
 * 3. Normalized `title` + `author` ([BookDeduplicator.normalizeKey], [BookDeduplicator.areSameBook],
 *    and normalized title + shared author surname token).
 * 4. Normalized `title` alone (only when unique among local books).
 *
 * Safety guarantees:
 * - Always prefers accessible live local books over stale/inaccessible ghost rows.
 * - Preserves live local `id`, `uriString`, `coverPath`, and `format` on matched scanned books.
 * - Updates reading `status`, `currentChapterIndex`, `currentPage`, `totalPages`, `lastReadTimestamp`,
 *   and missing metadata.
 * - Never downgrades a `READING`/`FINISHED` book back to `NEW` if the backup contains duplicate rows.
 * - Maps old backup URIs and IDs to matched local Room IDs for custom shelves and `lastReadBookId`.
 */
object BackupRestorePlanner {

    private val INTERNAL_COPY_PREFIX_REGEX = Regex("^[0-9a-f]{16}_(.+)$", RegexOption.IGNORE_CASE)
    private val PURE_NUMERIC_REGEX = Regex("^\\d+$")
    private val WHITESPACE_AND_SEPARATORS_REGEX = Regex("[\\s_\\-]+")
    private val KNOWN_BOOK_EXTENSIONS = listOf(".fb2.zip", ".epub", ".fb2", ".txt", ".pdf")

    fun normalizeUriKey(uriString: String): String {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return ""
        return normalizeUnicode(decodePercentFully(trimmed))
            .replace('\\', '/')
            .lowercase(Locale.ROOT)
    }

    /**
     * Extracts a storage-scheme-independent relative path (e.g.
     * `books/багряний і. тигролови (2015)/тигролови.fb2`) so `file://` URIs match SAF
     * `content://` tree/document URIs even when folder/file names contain Cyrillic, spaces,
     * parentheses, dots, or colons.
     */
    fun extractNormalizedRelativePath(uriString: String): String? {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null
        val decoded = normalizeUnicode(decodePercentFully(trimmed))

        val candidate = when {
            decoded.startsWith("file://", ignoreCase = true) -> {
                val rawPath = decoded.substring("file://".length).replace('\\', '/')
                // Skip app-private internal copied files; they should match via filename/metadata instead
                if (rawPath.contains("/files/books/", ignoreCase = true)) {
                    return null
                }
                stripStorageRootPrefix(rawPath)
            }

            decoded.startsWith("content://", ignoreCase = true) -> {
                val docSegment = decoded
                    .substringAfter("/document/", missingDelimiterValue = "")
                    .ifEmpty { decoded.substringAfter("/tree/", missingDelimiterValue = "") }
                    .substringBefore('?')
                    .substringBefore('#')
                if (docSegment.isBlank()) return null

                val rawPrefixIdx = docSegment.indexOf("raw:", ignoreCase = true)
                if (rawPrefixIdx >= 0) {
                    stripStorageRootPrefix(docSegment.substring(rawPrefixIdx + 4))
                } else {
                    // Use the FIRST colon (volume separator like `primary:` or `1A2B-3C4D:`),
                    // never `lastIndexOf(':')` which would break on colons inside book/folder titles.
                    val colonIdx = docSegment.indexOf(':')
                    if (colonIdx < 0) return null
                    docSegment.substring(colonIdx + 1)
                }
            }

            else -> stripStorageRootPrefix(decoded)
        }

        val normalized = candidate
            .replace('\\', '/')
            .trim('/')
            .lowercase(Locale.ROOT)

        if (normalized.isEmpty()) return null
        if (PURE_NUMERIC_REGEX.matches(normalized)) return null
        if (!normalized.contains('.') && !normalized.contains('/')) return null
        return normalized
    }

    /**
     * Extracts the normalized parent folder name (for disambiguating generic filenames like
     * `book.fb2` inside author/title subfolders such as `Books/Багряний І. Тигролови (2015)/book.fb2`).
     */
    fun extractNormalizedParentFolder(uriString: String): String? {
        val relPath = extractNormalizedRelativePath(uriString) ?: return null
        val parent = relPath.substringBeforeLast('/', missingDelimiterValue = "")
        val immediateFolder = parent.substringAfterLast('/').trim()
        return immediateFolder.takeIf { it.isNotEmpty() }
    }

    /**
     * Extracts a normalized decoded file name (e.g. `тигролови.fb2`) from either an explicit
     * display name or the last segment of a `file://` / SAF `content://` URI, stripping any
     * 16-hex internal copy hash prefix (`a1b2c3d4e5f60718_book.epub` -> `book.epub`).
     */
    fun extractNormalizedFileName(
        uriString: String,
        explicitDisplayName: String? = null,
    ): String? {
        val explicitClean = explicitDisplayName?.let(::normalizeFileNameSegment)
        if (explicitClean != null) return explicitClean

        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null
        val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
        val decoded = normalizeUnicode(decodePercentFully(withoutQuery))

        val relevant = if (decoded.startsWith("content://", ignoreCase = true)) {
            val docPart = decoded.substringAfter("/document/", missingDelimiterValue = decoded)
            val rawPrefixIdx = docPart.indexOf("raw:", ignoreCase = true)
            when {
                rawPrefixIdx >= 0 -> docPart.substring(rawPrefixIdx + 4)
                docPart.contains(':') -> {
                    val firstColon = docPart.indexOf(':')
                    val firstSlash = docPart.indexOf('/')
                    if (firstSlash < 0 || firstColon < firstSlash) {
                        docPart.substring(firstColon + 1)
                    } else {
                        docPart
                    }
                }

                else -> docPart
            }
        } else {
            decoded.removePrefix("file://").removePrefix("FILE://")
        }

        val lastSegment = relevant
            .replace('\\', '/')
            .substringAfterLast('/')

        return normalizeFileNameSegment(lastSegment)
    }

    /**
     * Loose filename comparison key folding spaces, underscores, and hyphens while preserving extension
     * (bridges internally copied `My_Book.epub` with SAF `My Book.epub`).
     */
    fun extractLooseNormalizedFileName(normalizedFileName: String?): String? {
        val clean = normalizedFileName?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (clean.isEmpty()) return null
        val ext = extractExtension(clean)
        val stem = if (ext.isNotEmpty()) clean.removeSuffix(ext) else clean
        val looseStem = WHITESPACE_AND_SEPARATORS_REGEX.replace(stem, " ").trim()
        if (looseStem.isEmpty()) return null
        return "$looseStem$ext"
    }

    /**
     * Extension-stripped normalized filename stem (bridges `.fb2` vs `.fb2.zip` or format copies
     * sharing the exact filename stem).
     */
    fun extractNormalizedFileStem(normalizedFileName: String?): String? {
        val clean = normalizedFileName?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (clean.isEmpty()) return null
        val ext = extractExtension(clean)
        val stem = if (ext.isNotEmpty()) clean.removeSuffix(ext) else clean
        val normalizedStem = WHITESPACE_AND_SEPARATORS_REGEX.replace(stem, " ").trim()
        return normalizedStem.takeIf { it.length >= 3 }
    }

    fun plan(
        payload: BackupPayload,
        existingBooks: List<BookEntity>,
        existingTabs: List<CustomTabEntity>,
        existingBookDisplayNames: Map<Long, String> = emptyMap(),
        isExistingBookAccessible: (BookEntity) -> Boolean = { true },
    ): BackupRestorePlan {
        val workingExisting = existingBooks.toMutableList()
        val updatedById = LinkedHashMap<Long, BookEntity>()
        val appliedBackupStateByExistingId = HashMap<Long, AppliedProgressState>()
        val accessibilityCache = HashMap<Long, Boolean>()

        fun isAccessible(book: BookEntity): Boolean =
            accessibilityCache.getOrPut(book.id) { isExistingBookAccessible(book) }

        val booksToInsert = mutableListOf<BookEntity>()
        val appliedBackupStateByInsertIdx = HashMap<Int, AppliedProgressState>()

        val targetByBackupUri = HashMap<String, RestoredBookTarget>()
        val targetByNormalizedUri = HashMap<String, RestoredBookTarget>()
        val targetByBackupId = HashMap<Long, RestoredBookTarget>()

        var explicitLastReadTarget: RestoredBookTarget? = null
        var explicitLastReadTimestamp = -1L
        var bestReadingTarget: RestoredBookTarget? = null
        var bestReadingTimestamp = -1L
        var bestReadingPage = -1

        for (backupBook in payload.books) {
            val normalizedProgress = normalizeBackupProgress(backupBook)
            val candidateEntity = BookEntity(
                title = backupBook.title,
                author = backupBook.author,
                seriesName = backupBook.seriesName,
                seriesIndex = backupBook.seriesIndex,
                uriString = backupBook.uriString,
                format = backupBook.format,
                coverPath = null,
                description = backupBook.description,
                publishYear = backupBook.publishYear,
                genre = backupBook.genre,
                status = normalizedProgress.status,
                currentChapterIndex = normalizedProgress.chapterIndex,
                currentPage = normalizedProgress.currentPage,
                totalPages = normalizedProgress.totalPages,
                lastReadTimestamp = normalizedProgress.lastReadTimestamp,
                addedAtLaunchCount = backupBook.addedAtLaunchCount,
                currentCharOffset = normalizedProgress.charOffset,
            )

            val matchedExistingIdx = findBestMatchingBookIndexPreferringAccessible(
                backupUri = backupBook.uriString,
                backupFileName = backupBook.fileName,
                backupCandidate = candidateEntity,
                candidates = workingExisting,
                candidateDisplayNames = existingBookDisplayNames,
                isAccessible = ::isAccessible,
            )

            val target: RestoredBookTarget = if (matchedExistingIdx >= 0) {
                val currentExisting = workingExisting[matchedExistingIdx]
                val prevApplied = appliedBackupStateByExistingId[currentExisting.id]
                val shouldApplyProgress = prevApplied == null ||
                    shouldPreferProgress(candidate = normalizedProgress, current = prevApplied)

                val merged = mergeIntoExisting(
                    existing = currentExisting,
                    backup = backupBook,
                    progress = normalizedProgress,
                    applyProgress = shouldApplyProgress,
                )
                workingExisting[matchedExistingIdx] = merged
                updatedById[merged.id] = merged
                if (shouldApplyProgress) {
                    appliedBackupStateByExistingId[merged.id] = normalizedProgress
                }
                RestoredBookTarget.Existing(merged.id)
            } else {
                // Check if another backup entry already queued the same book for insert
                val matchedInsertIdx = findBestMatchingBookIndex(
                    backupUri = backupBook.uriString,
                    backupFileName = backupBook.fileName,
                    backupCandidate = candidateEntity,
                    candidates = booksToInsert,
                    candidateDisplayNames = emptyMap(),
                )
                if (matchedInsertIdx >= 0) {
                    val currentQueued = booksToInsert[matchedInsertIdx]
                    val prevApplied = appliedBackupStateByInsertIdx[matchedInsertIdx]
                    val shouldApplyProgress = prevApplied == null ||
                        shouldPreferProgress(candidate = normalizedProgress, current = prevApplied)
                    val merged = mergeIntoExisting(
                        existing = currentQueued,
                        backup = backupBook,
                        progress = normalizedProgress,
                        applyProgress = shouldApplyProgress,
                    )
                    booksToInsert[matchedInsertIdx] = merged
                    if (shouldApplyProgress) {
                        appliedBackupStateByInsertIdx[matchedInsertIdx] = normalizedProgress
                    }
                    RestoredBookTarget.NewInsert(matchedInsertIdx)
                } else {
                    val insertIdx = booksToInsert.size
                    booksToInsert.add(candidateEntity)
                    appliedBackupStateByInsertIdx[insertIdx] = normalizedProgress
                    RestoredBookTarget.NewInsert(insertIdx)
                }
            }

            targetByBackupUri[backupBook.uriString] = target
            val normUriKey = normalizeUriKey(backupBook.uriString)
            if (normUriKey.isNotEmpty()) {
                targetByNormalizedUri[normUriKey] = target
            }
            if (backupBook.id != null && backupBook.id > 0L) {
                targetByBackupId[backupBook.id] = target
            }

            if (normalizedProgress.status == BookStatus.READING) {
                if (backupBook.isLastRead && normalizedProgress.lastReadTimestamp >= explicitLastReadTimestamp) {
                    explicitLastReadTarget = target
                    explicitLastReadTimestamp = normalizedProgress.lastReadTimestamp
                }
                if (normalizedProgress.lastReadTimestamp > bestReadingTimestamp ||
                    (normalizedProgress.lastReadTimestamp == bestReadingTimestamp &&
                        normalizedProgress.currentPage > bestReadingPage)
                ) {
                    bestReadingTarget = target
                    bestReadingTimestamp = normalizedProgress.lastReadTimestamp
                    bestReadingPage = normalizedProgress.currentPage
                }
            }
        }

        // Plan custom tabs and resolve their book references to matched local book targets
        val plannedTabs = mutableListOf<PlannedCustomTabRestore>()
        val seenTabNames = HashSet<String>()
        for (backupTab in payload.customTabs) {
            val cleanName = LibraryShelfManager.sanitizeTabName(backupTab.name)
            if (cleanName.isEmpty()) continue
            val lowerName = cleanName.lowercase(Locale.ROOT)
            if (!seenTabNames.add(lowerName)) continue

            val existingTab = existingTabs.firstOrNull {
                it.name.equals(cleanName, ignoreCase = true)
            }

            val resolvedTargets = LinkedHashSet<RestoredBookTarget>()
            for (bookId in backupTab.bookIds) {
                targetByBackupId[bookId]?.let { resolvedTargets.add(it) }
            }
            for (bookUri in backupTab.bookUris) {
                val direct = targetByBackupUri[bookUri]
                    ?: targetByNormalizedUri[normalizeUriKey(bookUri)]
                if (direct != null) {
                    resolvedTargets.add(direct)
                } else {
                    val fallbackIdx = findExistingBookIndexByUriOrFileName(
                        uriString = bookUri,
                        candidates = workingExisting,
                        candidateDisplayNames = existingBookDisplayNames,
                    )
                    if (fallbackIdx >= 0) {
                        resolvedTargets.add(RestoredBookTarget.Existing(workingExisting[fallbackIdx].id))
                    }
                }
            }

            plannedTabs.add(
                PlannedCustomTabRestore(
                    existingTabId = existingTab?.id,
                    name = cleanName,
                    sortOrder = backupTab.sortOrder,
                    bookTargets = resolvedTargets.toList(),
                ),
            )
        }

        val updatedList = updatedById.values.toList()
        val combinedRestored = updatedList + booksToInsert
        val readingCount = combinedRestored.count { it.status == BookStatus.READING }
        val finishedCount = combinedRestored.count { it.status == BookStatus.FINISHED }

        val lastReadTarget = explicitLastReadTarget ?: bestReadingTarget
        return BackupRestorePlan(
            booksToUpdate = updatedList,
            booksToInsert = booksToInsert,
            lastReadTarget = lastReadTarget,
            customTabs = plannedTabs,
            totalBooksInBackup = payload.books.size,
            matchedExistingCount = updatedList.size,
            insertedCount = booksToInsert.size,
            restoredBooksCount = updatedList.size + booksToInsert.size,
            readingBooksCount = readingCount,
            finishedBooksCount = finishedCount,
        )
    }

    /**
     * Finds the best existing book in [inaccessibleExistingBooks] to rebind to a newly scanned file URI
     * (used when a user imported a backup before scanning their Books folder).
     */
    fun findBestMatchingBookForScanRebind(
        scannedUri: String,
        scannedDisplayName: String?,
        scannedCandidate: BookEntity,
        inaccessibleExistingBooks: List<BookEntity>,
        existingBookDisplayNames: Map<Long, String> = emptyMap(),
    ): BookEntity? {
        if (inaccessibleExistingBooks.isEmpty()) return null
        val idx = findBestMatchingBookIndex(
            backupUri = scannedUri,
            backupFileName = scannedDisplayName,
            backupCandidate = scannedCandidate,
            candidates = inaccessibleExistingBooks,
            candidateDisplayNames = existingBookDisplayNames,
        )
        return if (idx >= 0) inaccessibleExistingBooks[idx] else null
    }

    private fun findBestMatchingBookIndexPreferringAccessible(
        backupUri: String,
        backupFileName: String?,
        backupCandidate: BookEntity,
        candidates: List<BookEntity>,
        candidateDisplayNames: Map<Long, String>,
        isAccessible: (BookEntity) -> Boolean,
    ): Int {
        val firstMatchIdx = findBestMatchingBookIndex(
            backupUri = backupUri,
            backupFileName = backupFileName,
            backupCandidate = backupCandidate,
            candidates = candidates,
            candidateDisplayNames = candidateDisplayNames,
        )
        if (firstMatchIdx < 0) return -1
        if (isAccessible(candidates[firstMatchIdx])) return firstMatchIdx

        // First match was a stale/inaccessible ghost row (e.g. from an earlier pre-reinstall import).
        // Prefer any live, accessible local book matching by relative path / filename / title+author / title!
        val accessibleIndices = candidates.indices.filter { isAccessible(candidates[it]) }
        if (accessibleIndices.isEmpty()) return firstMatchIdx

        val accessibleCandidates = accessibleIndices.map { candidates[it] }
        val accessibleMatchLocalIdx = findBestMatchingBookIndex(
            backupUri = backupUri,
            backupFileName = backupFileName,
            backupCandidate = backupCandidate,
            candidates = accessibleCandidates,
            candidateDisplayNames = candidateDisplayNames,
        )
        return if (accessibleMatchLocalIdx >= 0) {
            accessibleIndices[accessibleMatchLocalIdx]
        } else {
            firstMatchIdx
        }
    }

    internal fun findBestMatchingBookIndex(
        backupUri: String,
        backupFileName: String?,
        backupCandidate: BookEntity,
        candidates: List<BookEntity>,
        candidateDisplayNames: Map<Long, String>,
    ): Int {
        if (candidates.isEmpty()) return -1

        // Tier 1a: Exact uriString match
        candidates.indexOfFirst { it.uriString == backupUri }.takeIf { it >= 0 }?.let { return it }

        // Tier 1b: Normalized URI key match (handles percent-encoding / Unicode NFC differences)
        val normBackupUri = normalizeUriKey(backupUri)
        if (normBackupUri.isNotEmpty()) {
            candidates.indexOfFirst { normalizeUriKey(it.uriString) == normBackupUri }
                .takeIf { it >= 0 }
                ?.let { return it }
        }

        // Tier 1c: Normalized relative storage path match (file:// <-> SAF content://, including subfolders)
        val backupRelPath = extractNormalizedRelativePath(backupUri)
        if (backupRelPath != null) {
            val relMatches = candidates.indices.filter { idx ->
                extractNormalizedRelativePath(candidates[idx].uriString) == backupRelPath
            }
            if (relMatches.isNotEmpty()) {
                return pickBestDisambiguatedIndex(relMatches, candidates, backupUri, backupCandidate)
            }
        }

        // Tier 2a: Exact normalized decoded file name match
        val backupNormFileName = extractNormalizedFileName(backupUri, backupFileName)
        if (backupNormFileName != null) {
            val fileNameMatches = candidates.indices.filter { idx ->
                val c = candidates[idx]
                val candidateFileName = extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id])
                candidateFileName != null && candidateFileName == backupNormFileName
            }
            if (fileNameMatches.isNotEmpty()) {
                return pickBestDisambiguatedIndex(fileNameMatches, candidates, backupUri, backupCandidate)
            }

            // Tier 2b: Loose normalized file name match (folds spaces/underscores/hyphens, same extension)
            val backupLooseFileName = extractLooseNormalizedFileName(backupNormFileName)
            if (backupLooseFileName != null) {
                val looseMatches = candidates.indices.filter { idx ->
                    val c = candidates[idx]
                    val candidateFileName = extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id])
                    val candidateLoose = extractLooseNormalizedFileName(candidateFileName)
                    candidateLoose != null && candidateLoose == backupLooseFileName
                }
                if (looseMatches.isNotEmpty()) {
                    return pickBestDisambiguatedIndex(looseMatches, candidates, backupUri, backupCandidate)
                }
            }

            // Tier 2c: Normalized filename stem match (e.g. .fb2 vs .fb2.zip) when unique or corroborated
            val backupStem = extractNormalizedFileStem(backupNormFileName)
            if (backupStem != null) {
                val stemMatches = candidates.indices.filter { idx ->
                    val c = candidates[idx]
                    val candidateFileName = extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id])
                    val candidateStem = extractNormalizedFileStem(candidateFileName)
                    candidateStem != null && candidateStem == backupStem
                }
                if (stemMatches.size == 1) {
                    return stemMatches.first()
                } else if (stemMatches.size > 1) {
                    return pickBestDisambiguatedIndex(stemMatches, candidates, backupUri, backupCandidate)
                }
            }
        }

        // Tier 3a: Exact normalized title + author key match
        val backupNormTitle = BookDeduplicator.normalizeTitle(backupCandidate.title)
        if (backupNormTitle.isNotEmpty()) {
            val backupKey = BookDeduplicator.normalizeKey(backupCandidate.title, backupCandidate.author)
            val keyMatches = candidates.indices.filter { idx ->
                val c = candidates[idx]
                BookDeduplicator.normalizeTitle(c.title).isNotEmpty() &&
                    BookDeduplicator.normalizeKey(c.title, c.author) == backupKey
            }
            if (keyMatches.isNotEmpty()) {
                return pickBestDisambiguatedIndex(keyMatches, candidates, backupUri, backupCandidate)
            }
        }

        // Tier 3b: Flexible title + author deduplicator match (order-independent author, transliteration, etc.)
        val dedupMatches = candidates.indices.filter { idx ->
            BookDeduplicator.areSameBook(candidates[idx], backupCandidate)
        }
        if (dedupMatches.isNotEmpty()) {
            return pickBestDisambiguatedIndex(dedupMatches, candidates, backupUri, backupCandidate)
        }

        // Tier 3c: Matching normalized title + shared author surname token (handles "І. Багряний" <-> "Іван Багряний")
        if (backupNormTitle.isNotEmpty()) {
            val backupLatinTitle = BookDeduplicator.transliterateToLatinKey(backupNormTitle)
            val backupAuthorTokens = BookDeduplicator.normalizeAuthorTokens(backupCandidate.author)
                .filter { it.length >= 3 }
                .toSet()
            val backupLatinAuthorTokens = backupAuthorTokens
                .map { BookDeduplicator.transliterateToLatinKey(it) }
                .filter { it.length >= 3 }
                .toSet()

            val titleMatches = candidates.indices.filter { idx ->
                val cNormTitle = BookDeduplicator.normalizeTitle(candidates[idx].title)
                if (cNormTitle.isEmpty()) return@filter false
                cNormTitle == backupNormTitle ||
                    (backupLatinTitle.isNotEmpty() &&
                        BookDeduplicator.transliterateToLatinKey(cNormTitle) == backupLatinTitle)
            }

            if (titleMatches.isNotEmpty() && backupAuthorTokens.isNotEmpty()) {
                val sharedSurnameMatches = titleMatches.filter { idx ->
                    val candAuthorTokens = BookDeduplicator.normalizeAuthorTokens(candidates[idx].author)
                        .filter { it.length >= 3 }
                    val nativeOverlap = candAuthorTokens.any { it in backupAuthorTokens }
                    val latinOverlap = candAuthorTokens.any {
                        BookDeduplicator.transliterateToLatinKey(it) in backupLatinAuthorTokens
                    }
                    nativeOverlap || latinOverlap
                }
                if (sharedSurnameMatches.isNotEmpty()) {
                    return pickBestDisambiguatedIndex(sharedSurnameMatches, candidates, backupUri, backupCandidate)
                }
            }

            // Tier 4: Normalized title alone (strictly when unique among local books)
            if (titleMatches.size == 1) {
                return titleMatches.first()
            }
        }

        return -1
    }

    private fun findExistingBookIndexByUriOrFileName(
        uriString: String,
        candidates: List<BookEntity>,
        candidateDisplayNames: Map<Long, String>,
    ): Int {
        if (candidates.isEmpty()) return -1
        candidates.indexOfFirst { it.uriString == uriString }.takeIf { it >= 0 }?.let { return it }

        val normUri = normalizeUriKey(uriString)
        if (normUri.isNotEmpty()) {
            candidates.indexOfFirst { normalizeUriKey(it.uriString) == normUri }
                .takeIf { it >= 0 }
                ?.let { return it }
        }

        val relPath = extractNormalizedRelativePath(uriString)
        if (relPath != null) {
            candidates.indexOfFirst { extractNormalizedRelativePath(it.uriString) == relPath }
                .takeIf { it >= 0 }
                ?.let { return it }
        }

        val fileName = extractNormalizedFileName(uriString)
        if (fileName != null) {
            candidates.indexOfFirst { c ->
                extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id]) == fileName
            }.takeIf { it >= 0 }?.let { return it }

            val loose = extractLooseNormalizedFileName(fileName)
            if (loose != null) {
                candidates.indexOfFirst { c ->
                    val candLoose = extractLooseNormalizedFileName(
                        extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id]),
                    )
                    candLoose != null && candLoose == loose
                }.takeIf { it >= 0 }?.let { return it }
            }
        }
        return -1
    }

    private fun pickBestDisambiguatedIndex(
        matchedIndices: List<Int>,
        candidates: List<BookEntity>,
        backupUri: String,
        backupCandidate: BookEntity,
    ): Int {
        if (matchedIndices.size == 1) return matchedIndices.first()
        val backupParentFolder = extractNormalizedParentFolder(backupUri)
        return matchedIndices.sortedWith(
            compareByDescending<Int> { idx ->
                backupParentFolder != null &&
                    extractNormalizedParentFolder(candidates[idx].uriString) == backupParentFolder
            }
                .thenByDescending { idx -> BookDeduplicator.areSameBook(candidates[idx], backupCandidate) }
                .thenByDescending { idx -> candidates[idx].format == backupCandidate.format }
                .thenBy { idx -> BookDeduplicator.formatPriority(candidates[idx].format) }
                .thenByDescending { idx -> !candidates[idx].coverPath.isNullOrBlank() }
                .thenBy { idx -> candidates[idx].id },
        ).first()
    }

    private data class AppliedProgressState(
        val status: BookStatus,
        val chapterIndex: Int,
        val currentPage: Int,
        val totalPages: Int,
        val lastReadTimestamp: Long,
        val charOffset: Int,
    ) {
        val progressPercent: Int
            get() = if (totalPages <= 0) {
                0
            } else {
                ((currentPage.coerceAtLeast(0).toFloat() / totalPages.toFloat()) * 100f)
                    .toInt()
                    .coerceIn(0, 100)
            }
    }

    private fun normalizeBackupProgress(backup: BackupBook): AppliedProgressState {
        val safeTotal = backup.totalPages.coerceAtLeast(1)
        val safeChapter = backup.currentChapterIndex.coerceAtLeast(0)
        val rawPage = backup.currentPage.coerceAtLeast(0)
        val safeTimestamp = backup.lastReadTimestamp.coerceAtLeast(0L)

        val resolvedStatus = when (backup.status) {
            BookStatus.FINISHED -> BookStatus.FINISHED
            BookStatus.READING -> BookStatus.READING
            BookStatus.NEW -> {
                if (rawPage > 0) {
                    if (safeTotal > 1 && rawPage >= safeTotal) BookStatus.FINISHED else BookStatus.READING
                } else {
                    BookStatus.NEW
                }
            }
        }

        val resolvedPage = when (resolvedStatus) {
            BookStatus.FINISHED -> if (rawPage <= 0) safeTotal else rawPage.coerceAtMost(safeTotal)
            BookStatus.READING -> rawPage.coerceIn(1, safeTotal)
            BookStatus.NEW -> rawPage.coerceAtMost(safeTotal)
        }

        return AppliedProgressState(
            status = resolvedStatus,
            chapterIndex = safeChapter,
            currentPage = resolvedPage,
            totalPages = safeTotal,
            lastReadTimestamp = safeTimestamp,
            charOffset = if (resolvedStatus == BookStatus.NEW) {
                BookEntity.NO_CHAR_OFFSET
            } else {
                backup.currentCharOffset.takeIf { it >= 0 } ?: BookEntity.NO_CHAR_OFFSET
            },
        )
    }

    private fun shouldPreferProgress(
        candidate: AppliedProgressState,
        current: AppliedProgressState,
    ): Boolean {
        val candActive = candidate.status != BookStatus.NEW
        val currActive = current.status != BookStatus.NEW
        if (candActive != currActive) return candActive

        if (candidate.lastReadTimestamp != current.lastReadTimestamp) {
            return candidate.lastReadTimestamp > current.lastReadTimestamp
        }

        val candRank = statusRank(candidate.status)
        val currRank = statusRank(current.status)
        if (candRank != currRank) return candRank > currRank

        if (candidate.progressPercent != current.progressPercent) {
            return candidate.progressPercent > current.progressPercent
        }
        return candidate.currentPage > current.currentPage
    }

    private fun statusRank(status: BookStatus): Int = when (status) {
        BookStatus.NEW -> 0
        BookStatus.READING -> 1
        BookStatus.FINISHED -> 2
    }

    private fun mergeIntoExisting(
        existing: BookEntity,
        backup: BackupBook,
        progress: AppliedProgressState,
        applyProgress: Boolean,
    ): BookEntity {
        val base = existing.copy(
            title = existing.title.ifBlank { backup.title },
            author = existing.author.ifBlank { backup.author },
            seriesName = existing.seriesName ?: backup.seriesName,
            seriesIndex = existing.seriesIndex ?: backup.seriesIndex,
            description = existing.description ?: backup.description,
            publishYear = existing.publishYear ?: backup.publishYear,
            genre = existing.genre ?: backup.genre,
        )
        return if (applyProgress) {
            base.copy(
                status = progress.status,
                currentChapterIndex = progress.chapterIndex,
                currentPage = progress.currentPage,
                totalPages = progress.totalPages,
                lastReadTimestamp = progress.lastReadTimestamp,
                addedAtLaunchCount = minOf(existing.addedAtLaunchCount, backup.addedAtLaunchCount),
                currentCharOffset = progress.charOffset,
            )
        } else {
            base
        }
    }

    private fun extractExtension(lowerFileName: String): String {
        for (ext in KNOWN_BOOK_EXTENSIONS) {
            if (lowerFileName.endsWith(ext)) return ext
        }
        return if (lowerFileName.contains('.')) ".${lowerFileName.substringAfterLast('.')}" else ""
    }

    private fun normalizeFileNameSegment(raw: String): String? {
        val trimmed = normalizeUnicode(raw).trim()
        if (trimmed.isEmpty()) return null
        if (PURE_NUMERIC_REGEX.matches(trimmed)) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        val withoutHash = INTERNAL_COPY_PREFIX_REGEX.matchEntire(lower)?.groupValues?.getOrNull(1) ?: lower
        val normalized = withoutHash.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty() || !normalized.contains('.')) return null
        return normalized
    }

    private fun stripStorageRootPrefix(path: String): String {
        val cleaned = path.replace('\\', '/').trim('/')
        val prefixes = listOf(
            "storage/emulated/0/",
            "storage/emulated/0",
            "sdcard/",
            "sdcard",
        )
        for (prefix in prefixes) {
            if (cleaned.startsWith(prefix, ignoreCase = true)) {
                return cleaned.substring(prefix.length).trim('/')
            }
        }
        return cleaned
    }

    private fun decodePercentFully(value: String): String {
        var current = value
        repeat(2) {
            val decoded = try {
                URLDecoder.decode(current.replace("+", "%2B"), "UTF-8")
            } catch (_: Exception) {
                return current
            }
            if (decoded == current) return current
            current = decoded
        }
        return current
    }

    private fun normalizeUnicode(value: String): String =
        if (Normalizer.isNormalized(value, Normalizer.Form.NFC)) {
            value
        } else {
            Normalizer.normalize(value, Normalizer.Form.NFC)
        }
}

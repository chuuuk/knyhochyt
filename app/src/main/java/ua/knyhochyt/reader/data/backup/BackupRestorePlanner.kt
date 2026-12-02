package ua.knyhochyt.reader.data.backup

import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.repository.BookDeduplicator
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import java.net.URLDecoder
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
    val matchedExistingCount: Int,
    val restoredBooksCount: Int,
)

/**
 * Pure domain planner for matching and merging JSON backup entries against the local Room library.
 *
 * Matching order (strictest to most flexible):
 * 1. Exact `uriString` match
 * 2. Normalized relative storage path match (bridges `file://` and SAF `content://` URIs)
 * 3. Normalized file name match (decoded last path segment / display name, stripping internal hash prefix)
 * 4. Normalized `title` + `author` match ([BookDeduplicator.normalizeKey] and [BookDeduplicator.areSameBook])
 *
 * Conflict & regression safety:
 * - Preserves live local `id`, `uriString`, `coverPath`, and `format` on matched scanned books.
 * - Updates reading status, chapter/page/totalPages, `lastReadTimestamp`, and missing metadata.
 * - When multiple backup entries map to the same local book (e.g. duplicate format rows in an older DB),
 *   never downgrades a `READING`/`FINISHED` book back to `NEW`.
 * - Maps old backup URIs and IDs to matched local book IDs for custom shelves and `lastReadBookId`.
 */
object BackupRestorePlanner {

    private val INTERNAL_COPY_PREFIX_REGEX = Regex("^[0-9a-f]{16}_(.+)$", RegexOption.IGNORE_CASE)
    private val PURE_NUMERIC_REGEX = Regex("^\\d+$")
    private val WHITESPACE_AND_SEPARATORS_REGEX = Regex("[\\s_\\-]+")

    fun normalizeUriKey(uriString: String): String {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return ""
        return decodePercentFully(trimmed).replace('\\', '/').lowercase(Locale.ROOT)
    }

    /**
     * Extracts a storage-scheme-independent relative path (e.g. `books/fantasy/dune.epub`)
     * so `file:///storage/emulated/0/Books/Fantasy/Dune.epub` matches
     * `content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FFantasy%2FDune.epub`.
     */
    fun extractNormalizedRelativePath(uriString: String): String? {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null
        val decoded = decodePercentFully(trimmed)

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
                val extracted = if (rawPrefixIdx >= 0) {
                    stripStorageRootPrefix(docSegment.substring(rawPrefixIdx + 4))
                } else {
                    val colonIdx = docSegment.lastIndexOf(':')
                    if (colonIdx < 0) return null
                    docSegment.substring(colonIdx + 1)
                }
                extracted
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
     * Extracts a normalized decoded file name (e.g. `misto.epub`) from either an explicit display
     * name or the last segment of a `file://` / SAF `content://` URI, stripping any 16-hex internal
     * copy hash prefix (`a1b2c3d4e5f60718_book.epub` -> `book.epub`).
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
        val decoded = decodePercentFully(withoutQuery)

        val relevant = if (decoded.startsWith("content://", ignoreCase = true)) {
            decoded.substringAfter("/document/", missingDelimiterValue = decoded)
        } else {
            decoded.removePrefix("file://").removePrefix("FILE://")
        }

        val lastSegment = relevant
            .replace('\\', '/')
            .substringAfterLast('/')
            .substringAfterLast(':')

        return normalizeFileNameSegment(lastSegment)
    }

    /**
     * Loose filename comparison key folding spaces, underscores, and hyphens while preserving extension
     * (bridges internally copied `My_Book.epub` with SAF `My Book.epub`).
     */
    fun extractLooseNormalizedFileName(normalizedFileName: String?): String? {
        val clean = normalizedFileName?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (clean.isEmpty()) return null
        val ext = when {
            clean.endsWith(".fb2.zip") -> ".fb2.zip"
            clean.contains('.') -> ".${clean.substringAfterLast('.')}"
            else -> ""
        }
        val stem = if (ext.isNotEmpty()) clean.removeSuffix(ext) else clean
        val looseStem = WHITESPACE_AND_SEPARATORS_REGEX.replace(stem, " ").trim()
        if (looseStem.isEmpty()) return null
        return "$looseStem$ext"
    }

    fun plan(
        payload: BackupPayload,
        existingBooks: List<BookEntity>,
        existingTabs: List<CustomTabEntity>,
        existingBookDisplayNames: Map<Long, String> = emptyMap(),
    ): BackupRestorePlan {
        val workingExisting = existingBooks.toMutableList()
        val updatedById = LinkedHashMap<Long, BookEntity>()
        val appliedBackupStateByExistingId = HashMap<Long, AppliedProgressState>()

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
            )

            val matchedExistingIdx = findBestMatchingBookIndex(
                backupUri = backupBook.uriString,
                backupFileName = backupBook.fileName,
                backupCandidate = candidateEntity,
                candidates = workingExisting,
                candidateDisplayNames = existingBookDisplayNames,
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
                    // Fallback: match tab URI directly against existing local books by relative path / filename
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

        val lastReadTarget = explicitLastReadTarget ?: bestReadingTarget
        return BackupRestorePlan(
            booksToUpdate = updatedById.values.toList(),
            booksToInsert = booksToInsert,
            lastReadTarget = lastReadTarget,
            customTabs = plannedTabs,
            matchedExistingCount = updatedById.size,
            restoredBooksCount = updatedById.size + booksToInsert.size,
        )
    }

    /**
     * Finds the best existing book in [candidates] to rebind to a newly scanned file URI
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

        // Tier 1b: Normalized URI key match (handles percent-encoding case differences)
        val normBackupUri = normalizeUriKey(backupUri)
        if (normBackupUri.isNotEmpty()) {
            candidates.indexOfFirst { normalizeUriKey(it.uriString) == normBackupUri }
                .takeIf { it >= 0 }
                ?.let { return it }
        }

        // Tier 1c: Normalized relative storage path match (file:// <-> SAF content://)
        val backupRelPath = extractNormalizedRelativePath(backupUri)
        if (backupRelPath != null) {
            val relMatches = candidates.indices.filter { idx ->
                extractNormalizedRelativePath(candidates[idx].uriString) == backupRelPath
            }
            if (relMatches.isNotEmpty()) {
                return pickBestDisambiguatedIndex(relMatches, candidates, backupCandidate)
            }
        }

        // Tier 2a: Exact normalized file name match (decoded last segment / explicit display name)
        val backupNormFileName = extractNormalizedFileName(backupUri, backupFileName)
        if (backupNormFileName != null) {
            val fileNameMatches = candidates.indices.filter { idx ->
                val c = candidates[idx]
                val candidateFileName = extractNormalizedFileName(c.uriString, candidateDisplayNames[c.id])
                candidateFileName != null && candidateFileName == backupNormFileName
            }
            if (fileNameMatches.isNotEmpty()) {
                return pickBestDisambiguatedIndex(fileNameMatches, candidates, backupCandidate)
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
                    return pickBestDisambiguatedIndex(looseMatches, candidates, backupCandidate)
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
                return pickBestDisambiguatedIndex(keyMatches, candidates, backupCandidate)
            }
        }

        // Tier 3b: Flexible title + author deduplicator match (order-independent author, transliteration, etc.)
        val dedupMatches = candidates.indices.filter { idx ->
            BookDeduplicator.areSameBook(candidates[idx], backupCandidate)
        }
        if (dedupMatches.isNotEmpty()) {
            return pickBestDisambiguatedIndex(dedupMatches, candidates, backupCandidate)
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
        backupCandidate: BookEntity,
    ): Int {
        if (matchedIndices.size == 1) return matchedIndices.first()
        return matchedIndices.sortedWith(
            compareByDescending<Int> { idx -> BookDeduplicator.areSameBook(candidates[idx], backupCandidate) }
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
                if (rawPage > 0 && safeTimestamp > 0L) {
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
            )
        } else {
            base
        }
    }

    private fun normalizeFileNameSegment(raw: String): String? {
        val trimmed = raw.trim()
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
}

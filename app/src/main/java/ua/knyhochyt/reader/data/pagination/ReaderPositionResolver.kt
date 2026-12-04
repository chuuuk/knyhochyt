package ua.knyhochyt.reader.data.pagination

import ua.knyhochyt.reader.data.local.BookEntity

/**
 * Persisted reading position snapshot for deterministic, zero-drift restoration.
 */
data class SavedReadingPosition(
    val chapterIndex: Int,
    val globalPage: Int, // 1-based persisted display page (0 if never opened)
    val totalPages: Int,
    val charOffset: Int = BookEntity.NO_CHAR_OFFSET, // exact inclusive page.startCharOffset, or -1 if unset
)

/**
 * Result of resolving a [SavedReadingPosition] against a [PaginatedBook].
 */
data class ResolvedReaderPosition(
    val targetPage: Int,             // 1-based page in the current PaginatedBook
    val chapterIndex: Int,           // 0-based chapter index
    val startCharOffset: Int,        // inclusive startCharOffset of targetPage (never endCharOffset)
    val isPositionRestored: Boolean, // true once exact position is anchored and safe to save on user turns / pause
    val shouldPersistToDb: Boolean,  // true only when paginated.isComplete and persisted state needs syncing
)

/**
 * Stable content identity of a rendered page within its chapter.
 * Deliberately excludes `globalPageNumber` and book-wide `totalPages` so updating total book
 * pages when background full-book pagination finishes NEVER triggers a page-turn transition
 * or flashes a wrong page for 1 frame.
 */
data class PageContentKey(
    val chapterIndex: Int,
    val pageInChapter: Int,
    val startCharOffset: Int,
)

/**
 * Pure domain logic for exact, zero-drift reading position restoration and loading-state save guards.
 *
 * Design invariants:
 * - Always anchors on inclusive `page.startCharOffset` (never `endCharOffset`, never a rounded progress float).
 * - Never persists temporary placeholder global page numbers while progressive pagination is incomplete.
 * - Never anchors or overwrites a legacy book (without persisted `charOffset`) from an incomplete partial
 *   pagination pass where earlier placeholder chapters may shift global page indices by ±1 or more.
 * - Never allows progress saves before `isPositionRestored` is true.
 */
object ReaderPositionResolver {

    fun resolveForPagination(
        saved: SavedReadingPosition,
        paginated: PaginatedBook,
        inMemoryAnchorCharOffset: Int?,
        inMemoryAnchorChapterIndex: Int?,
    ): ResolvedReaderPosition {
        if (paginated.pages.isEmpty()) {
            return ResolvedReaderPosition(
                targetPage = 1,
                chapterIndex = saved.chapterIndex.coerceAtLeast(0),
                startCharOffset = saved.charOffset.coerceAtLeast(0),
                isPositionRestored = false,
                shouldPersistToDb = false,
            )
        }

        // Case 1: Already restored in this session (e.g. Phase 1 -> Phase 2, or font/margin/orientation change)
        if (inMemoryAnchorCharOffset != null) {
            val targetPage = paginated.findPageForCharOffset(
                charOffset = inMemoryAnchorCharOffset,
                preferredChapterIndex = inMemoryAnchorChapterIndex,
            )
            val pageObj = paginated.pageAt(targetPage)
            val resolvedStartOffset = pageObj?.startCharOffset ?: inMemoryAnchorCharOffset.coerceAtLeast(0)
            val resolvedChapterIdx = pageObj?.chapterIndex ?: inMemoryAnchorChapterIndex ?: saved.chapterIndex
            val needsDbSync = paginated.isComplete && (
                saved.totalPages != paginated.totalPages ||
                    saved.globalPage != targetPage ||
                    saved.chapterIndex != resolvedChapterIdx ||
                    saved.charOffset != resolvedStartOffset
                )
            return ResolvedReaderPosition(
                targetPage = targetPage,
                chapterIndex = resolvedChapterIdx,
                startCharOffset = resolvedStartOffset,
                isPositionRestored = true,
                shouldPersistToDb = needsDbSync,
            )
        }

        // Case 2: Cold open with an exact persisted startCharOffset (zero drift across Phase 1 & Phase 2!)
        if (saved.charOffset >= 0) {
            val targetPage = paginated.findPageForCharOffset(
                charOffset = saved.charOffset,
                preferredChapterIndex = saved.chapterIndex,
            )
            val pageObj = paginated.pageAt(targetPage)
            val resolvedStartOffset = pageObj?.startCharOffset ?: saved.charOffset
            val resolvedChapterIdx = pageObj?.chapterIndex ?: saved.chapterIndex
            val needsDbSync = paginated.isComplete && (
                saved.totalPages != paginated.totalPages ||
                    saved.globalPage != targetPage ||
                    saved.chapterIndex != resolvedChapterIdx ||
                    saved.charOffset != resolvedStartOffset
                )
            return ResolvedReaderPosition(
                targetPage = targetPage,
                chapterIndex = resolvedChapterIdx,
                startCharOffset = resolvedStartOffset,
                isPositionRestored = true,
                shouldPersistToDb = needsDbSync,
            )
        }

        // Case 3: Cold open of a legacy book without persisted charOffset (saved.charOffset < 0)
        if (saved.globalPage > 0) {
            val savedChRange = paginated.chapters.firstOrNull { it.chapterIndex == saved.chapterIndex }
            val resolvedPage = when {
                savedChRange != null -> saved.globalPage.coerceIn(savedChRange.startPage, savedChRange.endPage)
                else -> saved.globalPage.coerceIn(1, paginated.totalPages)
            }
            val pageObj = paginated.pageAt(resolvedPage)
            val resolvedStartOffset = pageObj?.startCharOffset ?: 0
            val resolvedChapterIdx = pageObj?.chapterIndex ?: saved.chapterIndex

            if (!paginated.isComplete) {
                // Phase 1 partial pagination has estimated placeholder chapters before the current chapter,
                // so global page numbers may be shifted by ±1 or more. Display temporarily WITHOUT locking
                // anchorCharOffset or overwriting Room; Phase 2 will resolve exact globalPage accurately.
                return ResolvedReaderPosition(
                    targetPage = resolvedPage,
                    chapterIndex = resolvedChapterIdx,
                    startCharOffset = resolvedStartOffset,
                    isPositionRestored = false,
                    shouldPersistToDb = false,
                )
            }

            return ResolvedReaderPosition(
                targetPage = resolvedPage,
                chapterIndex = resolvedChapterIdx,
                startCharOffset = resolvedStartOffset,
                isPositionRestored = true,
                shouldPersistToDb = true, // Migrate legacy row to exact startCharOffset in Room
            )
        }

        // Case 4: Brand-new unopened book (globalPage <= 0 && charOffset < 0)
        val firstPage = paginated.pageAt(1)
        val firstOffset = firstPage?.startCharOffset ?: 0
        val firstChapter = firstPage?.chapterIndex ?: 0
        return ResolvedReaderPosition(
            targetPage = 1,
            chapterIndex = firstChapter,
            startCharOffset = firstOffset,
            isPositionRestored = true,
            shouldPersistToDb = paginated.isComplete,
        )
    }

    fun pageContentKey(page: BookPage): PageContentKey = PageContentKey(
        chapterIndex = page.chapterIndex,
        pageInChapter = page.pageInChapter,
        startCharOffset = page.startCharOffset,
    )

    fun isForwardPageTurn(previous: BookPage, next: BookPage): Boolean {
        if (previous.chapterIndex != next.chapterIndex) {
            return next.chapterIndex > previous.chapterIndex
        }
        if (previous.pageInChapter != next.pageInChapter) {
            return next.pageInChapter > previous.pageInChapter
        }
        return next.startCharOffset >= previous.startCharOffset
    }

    /**
     * Strict guard preventing any progress save (tap, swipe, slider, volume key, ON_PAUSE/ON_STOP)
     * from overwriting Room with page 0/1 while a book is still loading or before restoration completes.
     */
    fun shouldAllowProgressSave(
        isPositionRestored: Boolean,
        paginatedBook: PaginatedBook?,
        activeBookId: Long?,
        targetBookId: Long,
        targetPage: Int,
    ): Boolean {
        if (!isPositionRestored) return false
        if (paginatedBook == null || paginatedBook.pages.isEmpty()) return false
        if (activeBookId == null || activeBookId != targetBookId) return false
        if (targetPage < 1 || targetPage > paginatedBook.totalPages) return false
        return true
    }
}

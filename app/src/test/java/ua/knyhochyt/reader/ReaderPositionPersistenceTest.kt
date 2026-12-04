package ua.knyhochyt.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.content.BookChapter
import ua.knyhochyt.reader.data.content.BookDocument
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.pagination.BookPaginator
import ua.knyhochyt.reader.data.pagination.PaginatedBook
import ua.knyhochyt.reader.data.pagination.PaginationConfig
import ua.knyhochyt.reader.data.pagination.ReaderPositionResolver
import ua.knyhochyt.reader.data.pagination.SavedReadingPosition

class ReaderPositionPersistenceTest {

    private fun buildMultiChapterDocument(): BookDocument {
        val chapters = List(8) { chIdx ->
            // Vary paragraph lengths across early chapters so Phase 1 placeholder estimates
            // deliberately differ from exact Phase 2 counts (reproducing real-world drift conditions).
            val paragraphs = List(18 + (chIdx % 3) * 4) { pIdx ->
                "Розділ ${chIdx + 1}, абзац ${pIdx + 1}. " +
                    "Степан повільно йшов вечірніми вулицями Києва, спостерігаючи за теплим світлом ліхтарів " +
                    "та відчуваючи, як місто поступово засинає під тихий шелест каштанів. ".repeat(2 + (pIdx % 2))
            }
            BookChapter(
                index = chIdx,
                title = "Розділ ${chIdx + 1}",
                paragraphs = paragraphs,
            )
        }
        return BookDocument.fromChapters(chapters)
    }

    private fun defaultConfig(): PaginationConfig = PaginationConfig(
        viewportWidthDp = 360f,
        viewportHeightDp = 640f,
        fontFamily = ReaderFontFamily.SERIF,
        fontSizeSp = 17,
        lineHeightMultiplier = 1.62f,
        sideMarginDp = 18,
        isLandscape = false,
    )

    @Test
    fun repeatedSaveRestoreCyclesKeepExactPageWithZeroDrift() = runBlocking {
        val doc = buildMultiChapterDocument()
        val config = defaultConfig()
        val baseline = BookPaginator.paginate(doc, config)

        // Pick a mid-book, mid-chapter page (e.g. page 22)
        val initialPageNum = 22.coerceAtMost(baseline.totalPages)
        val initialPage = baseline.pageAt(initialPageNum)!!
        assertTrue("Expected test book to have >= 25 pages, got ${baseline.totalPages}", baseline.totalPages >= 25)
        assertTrue("Expected page 22 to be after chapter 0", initialPage.chapterIndex > 0)

        var persisted = SavedReadingPosition(
            chapterIndex = initialPage.chapterIndex,
            globalPage = initialPage.globalPageNumber,
            totalPages = baseline.totalPages,
            charOffset = initialPage.startCharOffset,
        )

        // Simulate 5 consecutive cold app close (Recents swipe) -> reopen cycles,
        // each running progressive pagination (Phase 1 partial -> Phase 2 complete).
        repeat(5) { cycle ->
            var inMemoryAnchorOffset: Int? = null
            var inMemoryAnchorChapter: Int? = null
            var partialSeen = false

            val complete = BookPaginator.paginateProgressive(
                document = doc,
                config = config,
                priorityChapterIndex = persisted.chapterIndex,
                onPartialReady = { partial ->
                    partialSeen = true
                    val r1 = ReaderPositionResolver.resolveForPagination(
                        saved = persisted,
                        paginated = partial,
                        inMemoryAnchorCharOffset = inMemoryAnchorOffset,
                        inMemoryAnchorChapterIndex = inMemoryAnchorChapter,
                    )
                    assertTrue("Cycle $cycle Phase 1 must restore via exact charOffset", r1.isPositionRestored)
                    assertFalse("Phase 1 partial must never overwrite Room with placeholder page", r1.shouldPersistToDb)
                    assertEquals(
                        "Cycle $cycle Phase 1 must anchor on exact startCharOffset",
                        initialPage.startCharOffset,
                        r1.startCharOffset,
                    )
                    inMemoryAnchorOffset = r1.startCharOffset
                    inMemoryAnchorChapter = r1.chapterIndex
                },
            )
            assertTrue("Expected progressive partial pass to run for 8-chapter book", partialSeen)

            val r2 = ReaderPositionResolver.resolveForPagination(
                saved = persisted,
                paginated = complete,
                inMemoryAnchorCharOffset = inMemoryAnchorOffset,
                inMemoryAnchorChapterIndex = inMemoryAnchorChapter,
            )
            assertTrue("Cycle $cycle Phase 2 must be restored", r2.isPositionRestored)
            assertEquals(
                "Cycle $cycle must land on exact page $initialPageNum with zero +1 drift",
                initialPageNum,
                r2.targetPage,
            )
            assertEquals(initialPage.chapterIndex, r2.chapterIndex)
            assertEquals(initialPage.startCharOffset, r2.startCharOffset)

            // Simulate ON_PAUSE / ON_STOP flush before closing from Recents
            assertTrue(
                ReaderPositionResolver.shouldAllowProgressSave(
                    isPositionRestored = r2.isPositionRestored,
                    paginatedBook = complete,
                    activeBookId = 7L,
                    targetBookId = 7L,
                    targetPage = r2.targetPage,
                ),
            )
            persisted = SavedReadingPosition(
                chapterIndex = r2.chapterIndex,
                globalPage = r2.targetPage,
                totalPages = complete.totalPages,
                charOffset = r2.startCharOffset,
            )
        }

        assertEquals(initialPageNum, persisted.globalPage)
        assertEquals(initialPage.startCharOffset, persisted.charOffset)
    }

    @Test
    fun legacyBookWithoutCharOffsetDoesNotDriftOrResetDuringProgressiveLoad() = runBlocking {
        val doc = buildMultiChapterDocument()
        val config = defaultConfig()
        val baseline = BookPaginator.paginate(doc, config)

        // Pick a page that is NOT page 1 of its chapter (so any reset to page 1 of chapter is caught!)
        val targetPageObj = baseline.pages.firstOrNull { it.chapterIndex >= 3 && it.pageInChapter >= 2 }
        assertNotNull(targetPageObj)
        val expectedPage = targetPageObj!!.globalPageNumber

        // Legacy persisted row from DB v4 (charOffset = -1)
        var persisted = SavedReadingPosition(
            chapterIndex = targetPageObj.chapterIndex,
            globalPage = expectedPage,
            totalPages = baseline.totalPages,
            charOffset = BookEntity.NO_CHAR_OFFSET,
        )

        var inMemoryAnchorOffset: Int? = null
        var inMemoryAnchorChapter: Int? = null

        val complete = BookPaginator.paginateProgressive(
            document = doc,
            config = config,
            priorityChapterIndex = persisted.chapterIndex,
            onPartialReady = { partial ->
                val r1 = ReaderPositionResolver.resolveForPagination(
                    saved = persisted,
                    paginated = partial,
                    inMemoryAnchorCharOffset = inMemoryAnchorOffset,
                    inMemoryAnchorChapterIndex = inMemoryAnchorChapter,
                )
                // Legacy book MUST NOT anchor or overwrite Room during incomplete Phase 1!
                assertFalse(r1.isPositionRestored)
                assertFalse(r1.shouldPersistToDb)
                assertFalse(
                    ReaderPositionResolver.shouldAllowProgressSave(
                        isPositionRestored = r1.isPositionRestored,
                        paginatedBook = partial,
                        activeBookId = 1L,
                        targetBookId = 1L,
                        targetPage = r1.targetPage,
                    ),
                )
            },
        )

        val r2 = ReaderPositionResolver.resolveForPagination(
            saved = persisted,
            paginated = complete,
            inMemoryAnchorCharOffset = inMemoryAnchorOffset,
            inMemoryAnchorChapterIndex = inMemoryAnchorChapter,
        )
        assertTrue(r2.isPositionRestored)
        assertTrue(r2.shouldPersistToDb)
        assertEquals("Legacy book must land on exact saved page without resetting to chapter page 1", expectedPage, r2.targetPage)
        assertEquals(targetPageObj.chapterIndex, r2.chapterIndex)
        assertEquals(targetPageObj.startCharOffset, r2.startCharOffset)

        // Persist migrated charOffset and reopen again -> stays pinned on exact same page
        persisted = SavedReadingPosition(
            chapterIndex = r2.chapterIndex,
            globalPage = r2.targetPage,
            totalPages = complete.totalPages,
            charOffset = r2.startCharOffset,
        )
        val reopened = ReaderPositionResolver.resolveForPagination(
            saved = persisted,
            paginated = complete,
            inMemoryAnchorCharOffset = null,
            inMemoryAnchorChapterIndex = null,
        )
        assertEquals(expectedPage, reopened.targetPage)
        assertEquals(targetPageObj.startCharOffset, reopened.startCharOffset)
    }

    @Test
    fun savingWhileLoadingOrBeforePositionRestoredIsStrictlyBlocked() {
        val doc = buildMultiChapterDocument()
        val paginated = BookPaginator.paginate(doc, defaultConfig())

        // 1. Not restored yet (loading or Phase 1 legacy) -> blocked
        assertFalse(
            ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = false,
                paginatedBook = paginated,
                activeBookId = 42L,
                targetBookId = 42L,
                targetPage = 1,
            ),
        )

        // 2. PaginatedBook is null (still parsing document) -> blocked
        assertFalse(
            ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = true,
                paginatedBook = null,
                activeBookId = 42L,
                targetBookId = 42L,
                targetPage = 1,
            ),
        )

        // 3. Page 0 -> blocked (never overwrite with page 0)
        assertFalse(
            ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = true,
                paginatedBook = paginated,
                activeBookId = 42L,
                targetBookId = 42L,
                targetPage = 0,
            ),
        )

        // 4. Mismatched activeBookId -> blocked
        assertFalse(
            ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = true,
                paginatedBook = paginated,
                activeBookId = 99L,
                targetBookId = 42L,
                targetPage = 10,
            ),
        )

        // 5. Fully restored active book with valid page -> allowed
        assertTrue(
            ReaderPositionResolver.shouldAllowProgressSave(
                isPositionRestored = true,
                paginatedBook = paginated,
                activeBookId = 42L,
                targetBookId = 42L,
                targetPage = 10,
            ),
        )
    }

    @Test
    fun everyPageStartCharOffsetRoundTripsToExactSamePageAcrossBookAndPdf() {
        val doc = buildMultiChapterDocument()
        val paginated = BookPaginator.paginate(doc, defaultConfig())

        for (page in paginated.pages) {
            val resolved = paginated.findPageForCharOffset(
                charOffset = page.startCharOffset,
                preferredChapterIndex = page.chapterIndex,
            )
            assertEquals(
                "Page ${page.globalPageNumber} (ch=${page.chapterIndex}, offset=${page.startCharOffset}) drifted to $resolved",
                page.globalPageNumber,
                resolved,
            )
        }

        // Also verify PDF exact 0-based startCharOffset round-trip across 50 pages
        val pdf: PaginatedBook = BookPaginator.paginatePdf(bookTitle = "Test PDF", totalPages = 50)
        for (page in pdf.pages) {
            val resolved = pdf.findPageForCharOffset(
                charOffset = page.startCharOffset,
                preferredChapterIndex = page.chapterIndex,
            )
            assertEquals(page.globalPageNumber, resolved)
        }
    }

    @Test
    fun backgroundTotalPagesUpdateKeepsIdenticalPageContentKeyWithoutFlicker() = runBlocking {
        val doc = buildMultiChapterDocument()
        val config = defaultConfig()
        val baseline = BookPaginator.paginate(doc, config)

        val target = baseline.pages.first { it.chapterIndex >= 4 && it.pageInChapter >= 2 }
        val saved = SavedReadingPosition(
            chapterIndex = target.chapterIndex,
            globalPage = target.globalPageNumber,
            totalPages = baseline.totalPages,
            charOffset = target.startCharOffset,
        )

        var phase1Page: ua.knyhochyt.reader.data.pagination.BookPage? = null
        var anchorOffset: Int? = null
        var anchorChapter: Int? = null

        val complete = BookPaginator.paginateProgressive(
            document = doc,
            config = config,
            priorityChapterIndex = saved.chapterIndex,
            onPartialReady = { partial ->
                val r1 = ReaderPositionResolver.resolveForPagination(
                    saved = saved,
                    paginated = partial,
                    inMemoryAnchorCharOffset = null,
                    inMemoryAnchorChapterIndex = null,
                )
                phase1Page = partial.pageAt(r1.targetPage)
                anchorOffset = r1.startCharOffset
                anchorChapter = r1.chapterIndex
            },
        )

        val r2 = ReaderPositionResolver.resolveForPagination(
            saved = saved,
            paginated = complete,
            inMemoryAnchorCharOffset = anchorOffset,
            inMemoryAnchorChapterIndex = anchorChapter,
        )
        val phase2Page = complete.pageAt(r2.targetPage)

        assertNotNull(phase1Page)
        assertNotNull(phase2Page)
        // Even if globalPageNumber or totalPages changed between Phase 1 and Phase 2,
        // the rendered page's content identity key MUST be identical so AnimatedContent never flickers!
        assertEquals(
            ReaderPositionResolver.pageContentKey(phase1Page!!),
            ReaderPositionResolver.pageContentKey(phase2Page!!),
        )
        assertEquals(phase1Page!!.paragraphs, phase2Page!!.paragraphs)

        // Forward/backward page turn direction uses chapter/pageInChapter/startCharOffset
        val nextPage = complete.pageAt((r2.targetPage + 1).coerceAtMost(complete.totalPages))!!
        val prevPage = complete.pageAt((r2.targetPage - 1).coerceAtLeast(1))!!
        assertTrue(ReaderPositionResolver.isForwardPageTurn(phase2Page, nextPage))
        assertFalse(ReaderPositionResolver.isForwardPageTurn(phase2Page, prevPage))
    }
}

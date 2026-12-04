package ua.knyhochyt.reader.data.pagination

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import ua.knyhochyt.reader.data.content.BookChapter
import ua.knyhochyt.reader.data.content.BookDocument
import ua.knyhochyt.reader.data.content.FootnoteItem
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import kotlin.math.ceil
import kotlin.math.min

data class PaginationConfig(
    val viewportWidthDp: Float,
    val viewportHeightDp: Float,
    val fontFamily: ReaderFontFamily,
    val fontSizeSp: Int,
    val lineHeightMultiplier: Float,
    val sideMarginDp: Int,
    val isLandscape: Boolean,
) {
    companion object {
        fun fromStyle(
            style: GlobalReaderStyleEntity,
            viewportWidthDp: Float,
            viewportHeightDp: Float,
        ): PaginationConfig = PaginationConfig(
            viewportWidthDp = viewportWidthDp.coerceAtLeast(240f),
            viewportHeightDp = viewportHeightDp.coerceAtLeast(240f),
            fontFamily = style.fontFamily,
            fontSizeSp = style.fontSizeSp.coerceIn(11, 32),
            lineHeightMultiplier = style.lineHeightMultiplier.coerceIn(1.30f, 2.00f),
            sideMarginDp = style.sideMarginDp.coerceIn(12, 36),
            isLandscape = style.isLandscape,
        )
    }
}

data class PaginationCacheKey(
    val bookId: Long,
    val styleHash: Int,
    val viewportWidthPx: Int,
    val viewportHeightPx: Int,
)

data class MeasuredParagraphLines(
    val lines: List<String>,
    val lineBottomsDp: List<Float>,
)

interface ParagraphLineMeasurer {
    fun measureParagraph(
        text: String,
        isContinuation: Boolean,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): MeasuredParagraphLines

    fun measureHeadingHeightDp(
        title: String,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): Float
}

data class PageParagraph(
    val text: String,
    val isContinuation: Boolean,
    val endsMidParagraph: Boolean = false,
    val paragraphIndexInChapter: Int,
    val startCharOffset: Int,
)

data class BookPage(
    val globalPageNumber: Int, // 1-based (1..totalPages)
    val chapterIndex: Int,
    val chapterTitle: String,
    val pageInChapter: Int, // 0-based
    val totalPagesInChapter: Int,
    val showChapterHeading: Boolean,
    val paragraphs: List<PageParagraph>,
    val startCharOffset: Int,
    val endCharOffset: Int,
)

data class ChapterPageRange(
    val chapterIndex: Int,
    val title: String,
    val startPage: Int, // 1-based inclusive
    val endPage: Int,   // 1-based inclusive
) {
    val pageCount: Int get() = (endPage - startPage + 1).coerceAtLeast(1)
}

data class PaginatedBook(
    val pages: List<BookPage>,
    val chapters: List<ChapterPageRange>,
    val footnotes: Map<String, FootnoteItem>,
    val totalPages: Int,
    val config: PaginationConfig?,
    val isComplete: Boolean = true,
) {
    fun pageAt(globalPageNumber: Int): BookPage? {
        if (pages.isEmpty()) return null
        val idx = (globalPageNumber - 1).coerceIn(0, pages.lastIndex)
        return pages[idx]
    }

    fun chapterForPage(globalPageNumber: Int): ChapterPageRange? {
        if (chapters.isEmpty()) return null
        val safePage = globalPageNumber.coerceIn(1, totalPages.coerceAtLeast(1))
        return chapters.firstOrNull { safePage in it.startPage..it.endPage } ?: chapters.first()
    }

    /**
     * Finds the 1-based page containing [charOffset] so reopening the book, finishing progressive
     * pagination, or changing font/margins/orientation always lands on the exact same page with zero drift.
     *
     * Resolution rules:
     * 1. When [preferredChapterIndex] is provided and [charOffset] lies inside that chapter's range,
     *    restrict matching to that chapter so chapter-boundary offsets never drift across chapters.
     * 2. Prefer exact half-open interval match: `savedOffset in page.startCharOffset until page.endCharOffset`.
     * 3. Next, match exact start boundary (`page.startCharOffset == savedOffset`, e.g. empty/PDF pages).
     * 4. Fallback to `lastOrNull { it.startCharOffset <= savedOffset } ?: first()`.
     */
    fun findPageForCharOffset(
        charOffset: Int,
        preferredChapterIndex: Int? = null,
    ): Int {
        if (pages.isEmpty()) return 1
        val clamped = charOffset.coerceAtLeast(0)

        val candidates = if (preferredChapterIndex != null) {
            val chPages = pages.filter { it.chapterIndex == preferredChapterIndex }
            if (chPages.isNotEmpty()) {
                val chStart = chPages.first().startCharOffset
                val chEnd = chPages.maxOf { it.endCharOffset }
                if (clamped in chStart..chEnd) chPages else pages
            } else {
                pages
            }
        } else {
            pages
        }

        val exactRangeMatch = candidates.firstOrNull { page ->
            page.endCharOffset > page.startCharOffset &&
                clamped in page.startCharOffset until page.endCharOffset
        }
        if (exactRangeMatch != null) return exactRangeMatch.globalPageNumber

        val exactStartMatch = candidates.firstOrNull { page ->
            page.startCharOffset == clamped
        }
        if (exactStartMatch != null) return exactStartMatch.globalPageNumber

        val fallback = candidates.lastOrNull { it.startCharOffset <= clamped }
            ?: candidates.first()
        return fallback.globalPageNumber
    }
}

/**
 * High-precision, progressive pagination engine for Knyhochyt.
 * - Uses exact Compose TextMeasurer line metrics on Android (calibrated fallback on JVM tests).
 * - Supports reduced side margins (12dp..36dp, default 18dp) independently of 24dp gesture dead-zones.
 * - Paginates large books progressively: active chapter + adjacent chapters first for instant display,
 *   then remaining chapters asynchronously without jumping the user's reading position.
 */
object BookPaginator {

    const val TOP_PADDING_DP = 28f
    const val BOTTOM_PADDING_DP = 12f
    const val PARAGRAPH_SPACING_DP = 10f
    const val HEADING_BOTTOM_SPACING_DP = 14f

    fun paginate(
        document: BookDocument,
        config: PaginationConfig,
        measurer: ParagraphLineMeasurer = FallbackParagraphLineMeasurer,
    ): PaginatedBook {
        if (document.chapters.isEmpty()) {
            return emptyPaginatedBook(document, config)
        }

        val chapterStartOffsets = computeChapterStartCharOffsets(document)
        val measuredByChapter = Array<List<BookPage>>(document.chapters.size) { idx ->
            paginateSingleChapter(
                chapter = document.chapters[idx],
                config = config,
                measurer = measurer,
                chapterStartCharOffset = chapterStartOffsets[idx],
            )
        }
        return assemblePaginatedBook(
            document = document,
            config = config,
            pagesPerChapter = measuredByChapter,
            isComplete = true,
        )
    }

    /**
     * Progressive pagination for large books:
     * 1) Immediately paginates [priorityChapterIndex] and its adjacent chapters (prev/next),
     *    estimating placeholder pages for remaining chapters so the screen renders almost instantly.
     * 2) Continues paginating all remaining chapters cooperatively (supporting cancellation),
     *    returning the final complete [PaginatedBook].
     */
    suspend fun paginateProgressive(
        document: BookDocument,
        config: PaginationConfig,
        priorityChapterIndex: Int,
        measurer: ParagraphLineMeasurer = FallbackParagraphLineMeasurer,
        onPartialReady: suspend (PaginatedBook) -> Unit,
    ): PaginatedBook {
        val chapterCount = document.chapters.size
        if (chapterCount == 0) {
            return emptyPaginatedBook(document, config)
        }

        // Small books paginate completely in a single fast pass
        if (chapterCount <= 3) {
            val full = paginate(document, config, measurer)
            onPartialReady(full)
            return full
        }

        val chapterStartOffsets = computeChapterStartCharOffsets(document)
        val safePriority = priorityChapterIndex.coerceIn(0, chapterCount - 1)
        val priorityIndices = listOf(safePriority, safePriority - 1, safePriority + 1)
            .filter { it in 0 until chapterCount }
            .distinct()

        val pagesPerChapter = arrayOfNulls<List<BookPage>>(chapterCount)

        // Phase 1: Measure active chapter + adjacent chapters immediately
        var measuredCharsSum = 0
        var measuredPagesSum = 0
        for (idx in priorityIndices) {
            currentCoroutineContext().ensureActive()
            val ch = document.chapters[idx]
            val chPages = paginateSingleChapter(
                chapter = ch,
                config = config,
                measurer = measurer,
                chapterStartCharOffset = chapterStartOffsets[idx],
            )
            pagesPerChapter[idx] = chPages
            measuredCharsSum += ch.paragraphs.sumOf { it.length }.coerceAtLeast(1)
            measuredPagesSum += chPages.size.coerceAtLeast(1)
        }

        // Estimate average chars/page from measured priority chapters for accurate preliminary totalPages
        val avgCharsPerPage = (measuredCharsSum / measuredPagesSum.coerceAtLeast(1)).coerceIn(400, 3200)
        val partialPerChapter = Array<List<BookPage>>(chapterCount) { idx ->
            pagesPerChapter[idx] ?: buildEstimatedChapterPlaceholder(
                chapter = document.chapters[idx],
                chapterStartCharOffset = chapterStartOffsets[idx],
                avgCharsPerPage = avgCharsPerPage,
            )
        }

        val partialBook = assemblePaginatedBook(
            document = document,
            config = config,
            pagesPerChapter = partialPerChapter,
            isComplete = false,
        )
        onPartialReady(partialBook)

        // Phase 2: Measure all remaining chapters in background cooperatively
        for (idx in 0 until chapterCount) {
            if (pagesPerChapter[idx] != null) continue
            currentCoroutineContext().ensureActive()
            pagesPerChapter[idx] = paginateSingleChapter(
                chapter = document.chapters[idx],
                config = config,
                measurer = measurer,
                chapterStartCharOffset = chapterStartOffsets[idx],
            )
        }

        val finalPerChapter = Array<List<BookPage>>(chapterCount) { idx ->
            pagesPerChapter[idx] ?: emptyList()
        }
        return assemblePaginatedBook(
            document = document,
            config = config,
            pagesPerChapter = finalPerChapter,
            isComplete = true,
        )
    }

    private fun computeChapterStartCharOffsets(document: BookDocument): IntArray {
        val offsets = IntArray(document.chapters.size)
        var cursor = 0
        for (i in document.chapters.indices) {
            offsets[i] = cursor
            val ch = document.chapters[i]
            cursor += ch.paragraphs.sumOf { it.trim().length + 1 }.coerceAtLeast(1)
        }
        return offsets
    }

    private fun buildEstimatedChapterPlaceholder(
        chapter: BookChapter,
        chapterStartCharOffset: Int,
        avgCharsPerPage: Int,
    ): List<BookPage> {
        val totalChars = chapter.paragraphs.sumOf { it.trim().length + 1 }.coerceAtLeast(1)
        val estPages = ceil(totalChars.toFloat() / avgCharsPerPage.toFloat()).toInt().coerceAtLeast(1)
        val charsPerSlice = (totalChars / estPages).coerceAtLeast(1)
        val firstParaPreview = chapter.paragraphs.take(4).mapIndexed { idx, text ->
            PageParagraph(
                text = text,
                isContinuation = false,
                paragraphIndexInChapter = idx,
                startCharOffset = chapterStartCharOffset,
            )
        }
        return List(estPages) { pIdx ->
            val startOff = chapterStartCharOffset + pIdx * charsPerSlice
            val endOff = if (pIdx == estPages - 1) chapterStartCharOffset + totalChars else startOff + charsPerSlice - 1
            BookPage(
                globalPageNumber = 1,
                chapterIndex = chapter.index,
                chapterTitle = chapter.title,
                pageInChapter = pIdx,
                totalPagesInChapter = estPages,
                showChapterHeading = pIdx == 0,
                paragraphs = if (pIdx == 0) firstParaPreview else emptyList(),
                startCharOffset = startOff,
                endCharOffset = maxOf(startOff, endOff),
            )
        }
    }

    private fun paginateSingleChapter(
        chapter: BookChapter,
        config: PaginationConfig,
        measurer: ParagraphLineMeasurer,
        chapterStartCharOffset: Int,
    ): List<BookPage> {
        val horizontalPadding = config.sideMarginDp.coerceIn(12, 36).toFloat()
        val maxColWidth = if (config.isLandscape) 620f else 560f
        val usableWidthDp = min(
            config.viewportWidthDp - horizontalPadding * 2f,
            maxColWidth,
        ).coerceAtLeast(140f)

        val lineHeightDp = config.fontSizeSp * config.lineHeightMultiplier
        val usableHeightDp = (config.viewportHeightDp - TOP_PADDING_DP - BOTTOM_PADDING_DP)
            .coerceAtLeast(lineHeightDp * 3f)

        val headingHeightDp = if (chapter.title.isNotBlank()) {
            measurer.measureHeadingHeightDp(chapter.title, usableWidthDp, config) + HEADING_BOTTOM_SPACING_DP
        } else {
            0f
        }

        val chapterPages = mutableListOf<BookPage>()
        var pageInChapter = 0
        var charCursor = chapterStartCharOffset
        var currentPageParagraphs = mutableListOf<PageParagraph>()
        var currentPageStartChar = charCursor
        var currentPageEndChar = charCursor
        var showHeadingOnCurrentPage = true
        var usedHeightDp = headingHeightDp

        fun commitPage() {
            chapterPages.add(
                BookPage(
                    globalPageNumber = 1, // Re-indexed during assembly
                    chapterIndex = chapter.index,
                    chapterTitle = chapter.title,
                    pageInChapter = pageInChapter++,
                    totalPagesInChapter = 1, // Backfilled below
                    showChapterHeading = showHeadingOnCurrentPage,
                    paragraphs = currentPageParagraphs.toList(),
                    startCharOffset = currentPageStartChar,
                    endCharOffset = maxOf(currentPageStartChar, currentPageEndChar),
                ),
            )
            currentPageParagraphs = mutableListOf()
            showHeadingOnCurrentPage = false
            usedHeightDp = 0f
            currentPageStartChar = charCursor
            currentPageEndChar = charCursor
        }

        if (chapter.paragraphs.isEmpty()) {
            commitPage()
        } else {
            for (pIdx in chapter.paragraphs.indices) {
                val originalText = chapter.paragraphs[pIdx].trim()
                if (originalText.isEmpty()) continue

                val paragraphStartOffset = charCursor
                val paragraphEndOffset = paragraphStartOffset + originalText.length + 1
                var remainingText = originalText
                var isContinuation = false
                var paragraphCharOffset = paragraphStartOffset

                while (remainingText.isNotEmpty()) {
                    val spacingBefore = if (currentPageParagraphs.isNotEmpty()) PARAGRAPH_SPACING_DP else 0f
                    val availableHeight = usableHeightDp - usedHeightDp - spacingBefore

                    if (availableHeight < lineHeightDp * 0.85f) {
                        if (currentPageParagraphs.isNotEmpty() || showHeadingOnCurrentPage) {
                            commitPage()
                            continue
                        }
                    }

                    val measured = measurer.measureParagraph(
                        text = remainingText,
                        isContinuation = isContinuation,
                        usableWidthDp = usableWidthDp,
                        config = config,
                    )
                    val lines = measured.lines
                    val bottoms = measured.lineBottomsDp
                    if (lines.isEmpty()) break

                    var fitCount = 0
                    for (i in bottoms.indices) {
                        if (bottoms[i] <= availableHeight + 0.5f) {
                            fitCount = i + 1
                        } else {
                            break
                        }
                    }

                    if (fitCount == 0) {
                        if (currentPageParagraphs.isNotEmpty() || showHeadingOnCurrentPage) {
                            commitPage()
                            continue
                        } else {
                            fitCount = 1
                        }
                    }

                    val fitsCompletely = fitCount >= lines.size
                    val chunkText = if (fitsCompletely) {
                        remainingText
                    } else {
                        lines.subList(0, fitCount).joinToString(" ").trim()
                    }

                    if (currentPageParagraphs.isEmpty()) {
                        currentPageStartChar = paragraphCharOffset
                    }
                    currentPageParagraphs.add(
                        PageParagraph(
                            text = chunkText,
                            isContinuation = isContinuation,
                            endsMidParagraph = !fitsCompletely,
                            paragraphIndexInChapter = pIdx,
                            startCharOffset = paragraphCharOffset,
                        ),
                    )

                    val nextOffset = if (fitsCompletely) {
                        paragraphEndOffset
                    } else {
                        (paragraphCharOffset + chunkText.length + 1).coerceAtMost(paragraphEndOffset - 1)
                    }
                    paragraphCharOffset = nextOffset
                    charCursor = paragraphCharOffset
                    currentPageEndChar = paragraphCharOffset

                    val chunkHeight = bottoms[(fitCount - 1).coerceIn(0, bottoms.lastIndex)]
                    usedHeightDp += spacingBefore + chunkHeight

                    if (fitsCompletely) {
                        remainingText = ""
                    } else {
                        remainingText = lines.subList(fitCount, lines.size).joinToString(" ").trim()
                        isContinuation = true
                        commitPage()
                    }
                }
                charCursor = paragraphEndOffset
            }

            if (currentPageParagraphs.isNotEmpty() || pageInChapter == 0) {
                commitPage()
            }
        }

        val totalInChapter = chapterPages.size.coerceAtLeast(1)
        return chapterPages.map { it.copy(totalPagesInChapter = totalInChapter) }
    }

    private fun assemblePaginatedBook(
        document: BookDocument,
        config: PaginationConfig,
        pagesPerChapter: Array<List<BookPage>>,
        isComplete: Boolean,
    ): PaginatedBook {
        val totalEstimated = pagesPerChapter.sumOf { it.size }.coerceAtLeast(1)
        val allPages = ArrayList<BookPage>(totalEstimated)
        val chapterRanges = ArrayList<ChapterPageRange>(document.chapters.size)

        for (i in document.chapters.indices) {
            val chapter = document.chapters[i]
            val chPages = pagesPerChapter[i]
            val startGlobal = allPages.size + 1
            val totalInChapter = chPages.size.coerceAtLeast(1)

            for (pIdx in chPages.indices) {
                allPages.add(
                    chPages[pIdx].copy(
                        globalPageNumber = allPages.size + 1,
                        pageInChapter = pIdx,
                        totalPagesInChapter = totalInChapter,
                    ),
                )
            }
            val endGlobal = allPages.size.coerceAtLeast(startGlobal)
            chapterRanges.add(
                ChapterPageRange(
                    chapterIndex = chapter.index,
                    title = chapter.title,
                    startPage = startGlobal,
                    endPage = endGlobal,
                ),
            )
        }

        return PaginatedBook(
            pages = allPages,
            chapters = chapterRanges,
            footnotes = document.footnotes,
            totalPages = allPages.size.coerceAtLeast(1),
            config = config,
            isComplete = isComplete,
        )
    }

    private fun emptyPaginatedBook(document: BookDocument, config: PaginationConfig): PaginatedBook {
        val emptyPage = BookPage(
            globalPageNumber = 1,
            chapterIndex = 0,
            chapterTitle = "Книга",
            pageInChapter = 0,
            totalPagesInChapter = 1,
            showChapterHeading = true,
            paragraphs = emptyList(),
            startCharOffset = 0,
            endCharOffset = 0,
        )
        return PaginatedBook(
            pages = listOf(emptyPage),
            chapters = listOf(ChapterPageRange(0, "Книга", 1, 1)),
            footnotes = document.footnotes,
            totalPages = 1,
            config = config,
            isComplete = true,
        )
    }

    fun paginatePdf(
        bookTitle: String,
        totalPages: Int,
    ): PaginatedBook {
        val safeTotal = totalPages.coerceAtLeast(1)
        val groupSize = when {
            safeTotal <= 20 -> safeTotal
            safeTotal <= 120 -> 20
            else -> 40
        }

        val chapters = mutableListOf<ChapterPageRange>()
        var start = 1
        var chIdx = 0
        while (start <= safeTotal) {
            val end = minOf(safeTotal, start + groupSize - 1)
            val title = if (start == 1 && end == safeTotal) bookTitle else "Сторінки $start–$end"
            chapters.add(ChapterPageRange(chIdx++, title, start, end))
            start = end + 1
        }

        val pages = (1..safeTotal).map { pageNum ->
            val ch = chapters.first { pageNum in it.startPage..it.endPage }
            BookPage(
                globalPageNumber = pageNum,
                chapterIndex = ch.chapterIndex,
                chapterTitle = ch.title,
                pageInChapter = pageNum - ch.startPage,
                totalPagesInChapter = ch.pageCount,
                showChapterHeading = false,
                paragraphs = emptyList(),
                startCharOffset = pageNum - 1,
                endCharOffset = pageNum - 1,
            )
        }

        return PaginatedBook(
            pages = pages,
            chapters = chapters,
            footnotes = emptyMap(),
            totalPages = safeTotal,
            config = null,
            isComplete = true,
        )
    }
}

object FallbackParagraphLineMeasurer : ParagraphLineMeasurer {

    override fun measureParagraph(
        text: String,
        isContinuation: Boolean,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): MeasuredParagraphLines {
        val fontSize = config.fontSizeSp.toFloat()
        val lineHeightDp = fontSize * config.lineHeightMultiplier
        val firstIndent = if (isContinuation) 0f else fontSize * 1.35f
        val baseFactor = when (config.fontFamily) {
            ReaderFontFamily.SERIF -> 0.46f
            ReaderFontFamily.SANS_SERIF -> 0.44f
        }
        val lines = wrapWordsIntoLines(
            text = text,
            usableWidthDp = usableWidthDp,
            firstLineIndentDp = firstIndent,
            fontSizeSp = fontSize,
            baseCharFactor = baseFactor,
        )
        val bottoms = List(lines.size) { idx -> (idx + 1) * lineHeightDp }
        return MeasuredParagraphLines(lines = lines, lineBottomsDp = bottoms)
    }

    override fun measureHeadingHeightDp(
        title: String,
        usableWidthDp: Float,
        config: PaginationConfig,
    ): Float {
        if (title.isBlank()) return 0f
        val headingSp = (config.fontSizeSp + 4).toFloat()
        val baseFactor = when (config.fontFamily) {
            ReaderFontFamily.SERIF -> 0.50f
            ReaderFontFamily.SANS_SERIF -> 0.48f
        }
        val lines = wrapWordsIntoLines(
            text = title,
            usableWidthDp = usableWidthDp,
            firstLineIndentDp = 0f,
            fontSizeSp = headingSp,
            baseCharFactor = baseFactor,
        )
        return lines.size * (headingSp * 1.32f)
    }

    private fun wrapWordsIntoLines(
        text: String,
        usableWidthDp: Float,
        firstLineIndentDp: Float,
        fontSizeSp: Float,
        baseCharFactor: Float,
    ): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        val spaceWidth = fontSizeSp * 0.25f
        val lines = mutableListOf<String>()
        var currentWords = mutableListOf<String>()
        var currentWidth = firstLineIndentDp

        for (word in words) {
            val wWidth = estimateWordWidthDp(word, fontSizeSp, baseCharFactor)
            val added = if (currentWords.isEmpty()) wWidth else spaceWidth + wWidth

            if (currentWidth + added <= usableWidthDp) {
                currentWords.add(word)
                currentWidth += added
            } else {
                if (currentWords.isNotEmpty()) {
                    lines.add(currentWords.joinToString(" "))
                    currentWords = mutableListOf(word)
                    currentWidth = wWidth
                } else {
                    val extra = ceil(wWidth / usableWidthDp).toInt().coerceAtLeast(1)
                    lines.add(word)
                    repeat(extra - 1) { lines.add("") }
                    currentWords = mutableListOf()
                    currentWidth = 0f
                }
            }
        }
        if (currentWords.isNotEmpty()) {
            lines.add(currentWords.joinToString(" "))
        }
        return lines.filter { it.isNotEmpty() }
    }

    private fun estimateWordWidthDp(
        word: String,
        fontSizeSp: Float,
        baseCharFactor: Float,
    ): Float {
        var sum = 0f
        for (ch in word) {
            val weight = when {
                ch == ' ' -> 0.25f
                ch in "ilI1.,:;!'’`|" || ch == 'і' || ch == 'ї' || ch == 'І' || ch == 'Ї' -> 0.28f
                ch in "fjtfr()[]-\"" -> 0.36f
                ch in "mwMWЖШЩЮФМжшщюфм" -> 0.68f
                ch.isUpperCase() -> 0.60f
                else -> baseCharFactor
            }
            sum += weight
        }
        return sum * fontSizeSp
    }
}

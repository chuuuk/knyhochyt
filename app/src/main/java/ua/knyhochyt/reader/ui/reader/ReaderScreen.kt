package ua.knyhochyt.reader.ui.reader

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.content.FootnoteItem
import ua.knyhochyt.reader.data.content.FootnoteMarkerRegex
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.pagination.BookPage
import ua.knyhochyt.reader.data.pagination.BookPaginator
import ua.knyhochyt.reader.data.pagination.PaginatedBook
import ua.knyhochyt.reader.data.pagination.ParagraphLineMeasurer
import ua.knyhochyt.reader.data.pagination.ReaderPositionResolver
import ua.knyhochyt.reader.data.parser.PdfMetadataParser
import ua.knyhochyt.reader.ui.theme.LocalBookPagePalette
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.roundToInt

/**
 * Full Reader Screen (v0.0.2):
 * - Exact Compose TextMeasurer line-by-line pagination (eliminates bottom whitespace voids)
 * - Smooth ~160ms fade + subtle horizontal slide page turns (NO 3D page-curl)
 * - AnimatedVisibility for top/bottom Reader menu bars
 * - Strict 24dp dead-zones on ALL 4 edges for both taps and swipes
 * - Configurable controls: tap-to-turn, swipe-to-turn, invert left/right tap zones
 * - Rich chapter-aware footer: `Розділ 2 • 4/18 (35/1259 • 3%)`
 */
@Composable
fun ReaderScreen(
    book: BookEntity,
    style: GlobalReaderStyleEntity,
    appSettings: AppSettingsState,
    paginatedBook: PaginatedBook?,
    currentPage: Int?,
    isLoadingBook: Boolean,
    isPositionRestored: Boolean,
    returnPage: Int?,
    menuOpen: Boolean,
    settingsOpen: Boolean,
    tocOpen: Boolean,
    activeFootnote: FootnoteItem?,
    onViewportSizeChange: (widthDp: Float, heightDp: Float, widthPx: Int, heightPx: Int) -> Unit,
    onLineMeasurerReady: (ParagraphLineMeasurer) -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissSettings: () -> Unit,
    onOpenToc: () -> Unit,
    onDismissToc: () -> Unit,
    onOpenFootnote: (FootnoteItem) -> Unit,
    onDismissFootnote: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSearch: () -> Unit,
    onGoToPage: (targetPage: Int, recordReturnJump: Boolean, originPage: Int) -> Unit,
    onExecuteReturnJump: () -> Unit,
    onDismissReturnPill: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onSetWarmFilter: (Int) -> Unit,
    onSelectFontFamily: (ReaderFontFamily) -> Unit,
    onSetFontSize: (Int) -> Unit,
    onSetLineHeight: (Float) -> Unit,
    onSetSideMargin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiPalette = LocalReaderPalette.current
    val pagePalette = LocalBookPagePalette.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val layoutDirection = LocalLayoutDirection.current

    // Provide real Compose TextMeasurer-backed line measurer for exact pagination
    val composeMeasurer = remember(fontFamilyResolver, density, layoutDirection) {
        ComposeParagraphLineMeasurer(
            fontFamilyResolver = fontFamilyResolver,
            density = density,
            layoutDirection = layoutDirection,
        )
    }
    LaunchedEffect(composeMeasurer) {
        onLineMeasurerReady(composeMeasurer)
    }

    val totalPages = (paginatedBook?.totalPages ?: book.totalPages).coerceAtLeast(1)
    val savedPage = (currentPage ?: book.currentPage).coerceIn(1, totalPages)
    var sliderDraftPage by remember(book.id, savedPage) { mutableStateOf<Int?>(null) }
    var sliderOriginPage by remember(book.id) { mutableIntStateOf(savedPage) }
    var canvasSizePx by remember { mutableStateOf(IntSize.Zero) }

    val displayedPage = (sliderDraftPage ?: savedPage).coerceIn(1, totalPages)
    val percentRead = ((displayedPage.toFloat() / totalPages.toFloat()) * 100f).roundToInt().coerceIn(0, 100)

    val pageData = remember(paginatedBook, displayedPage) {
        paginatedBook?.pageAt(displayedPage)
    }
    val chapters = paginatedBook?.chapters.orEmpty()
    val currentChapter = remember(paginatedBook, displayedPage) {
        paginatedBook?.chapterForPage(displayedPage)
    }
    val rawChapterTitle = pageData?.chapterTitle ?: currentChapter?.title
    val currentChapterIndex = pageData?.chapterIndex ?: currentChapter?.chapterIndex ?: book.currentChapterIndex
    val fallbackChapterLabel = appString(R.string.reader_chapter_fallback_fmt, currentChapterIndex + 1)
    // Display the actual current chapter title; avoid duplicating the book title in the footer
    val currentChapterTitle = if (
        rawChapterTitle.isNullOrBlank() ||
        rawChapterTitle.equals(book.title, ignoreCase = true)
    ) {
        fallbackChapterLabel
    } else {
        rawChapterTitle
    }
    val totalPagesInChapter = (pageData?.totalPagesInChapter ?: currentChapter?.pageCount ?: totalPages).coerceAtLeast(1)
    val pageInChapter = (if (pageData != null) pageData.pageInChapter + 1 else displayedPage).coerceIn(1, totalPagesInChapter)
    val showChapterAndTotal = ReaderPageCounterPolicy.shouldShowChapterAndTotal(
        format = book.format,
        chapterCount = chapters.size,
        totalPagesInChapter = totalPagesInChapter,
        totalPages = totalPages,
    )

    // Native PDF page rendering via Android PdfRenderer
    var pdfBitmap by remember(book.id, displayedPage) { mutableStateOf<Bitmap?>(null) }
    var lastRenderedPdfPage by remember(book.id) { mutableIntStateOf(-1) }
    LaunchedEffect(book.id, book.format, displayedPage, canvasSizePx.width) {
        if (book.format == BookFormat.PDF && canvasSizePx.width > 0 && lastRenderedPdfPage != displayedPage) {
            val rendered = withContext(Dispatchers.IO) {
                PdfMetadataParser.renderPageBitmap(
                    context = context,
                    uri = Uri.parse(book.uriString),
                    pageIndex = (displayedPage - 1).coerceAtLeast(0),
                    targetWidthPx = canvasSizePx.width,
                )
            }
            pdfBitmap?.recycle()
            pdfBitmap = rendered
            lastRenderedPdfPage = displayedPage
        }
    }

    val fontFamily = ReaderFonts.resolve(style.fontFamily)
    // Refined side margins (12..36dp, default 18dp), decoupled from independent 24dp gesture dead-zones
    val horizontalMarginDp = style.sideMarginDp.coerceIn(12, 36).dp

    fun turnNextPage() {
        if (!isPositionRestored || paginatedBook == null) return
        if (savedPage < totalPages) {
            onGoToPage(savedPage + 1, false, savedPage)
        }
    }

    fun turnPrevPage() {
        if (!isPositionRestored || paginatedBook == null) return
        if (savedPage > 1) {
            onGoToPage(savedPage - 1, false, savedPage)
        }
    }

    val swipeModifier = if (appSettings.swipeToTurnEnabled) {
        Modifier.pointerInput(
            book.id,
            savedPage,
            totalPages,
            isPositionRestored,
            paginatedBook != null,
            menuOpen,
            settingsOpen,
            tocOpen,
            activeFootnote,
        ) {
            val deadZonePx = with(density) { 24.dp.toPx() }
            val thresholdPx = with(density) { 48.dp.toPx() }
            var dragStartedInSafeArea = false
            var accumulatedDragX = 0f

            detectHorizontalDragGestures(
                onDragStart = { startOffset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val overlayActive = menuOpen || settingsOpen || tocOpen || activeFootnote != null
                    // Strictly ignore drags starting inside the 24dp dead-zone (protects Android system Back gesture)
                    dragStartedInSafeArea = !overlayActive &&
                        startOffset.x > deadZonePx &&
                        startOffset.x < w - deadZonePx &&
                        startOffset.y > deadZonePx &&
                        startOffset.y < h - deadZonePx
                    accumulatedDragX = 0f
                },
                onHorizontalDrag = { _, dragAmount ->
                    if (dragStartedInSafeArea) {
                        accumulatedDragX += dragAmount
                    }
                },
                onDragEnd = {
                    if (dragStartedInSafeArea) {
                        if (accumulatedDragX <= -thresholdPx) {
                            turnNextPage()
                        } else if (accumulatedDragX >= thresholdPx) {
                            turnPrevPage()
                        }
                    }
                    dragStartedInSafeArea = false
                    accumulatedDragX = 0f
                },
                onDragCancel = {
                    dragStartedInSafeArea = false
                    accumulatedDragX = 0f
                },
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pagePalette.bg)
            .then(swipeModifier)
            .pointerInput(
                book.id,
                savedPage,
                totalPages,
                isPositionRestored,
                paginatedBook != null,
                menuOpen,
                settingsOpen,
                tocOpen,
                activeFootnote,
                appSettings.tapToTurnEnabled,
                appSettings.invertTapZones,
                appSettings.tapDeadZonePercent,
            ) {
                val verticalDeadZonePx = with(density) { 24.dp.toPx() }
                val clampedDeadZonePercent = ReaderTapZonePolicy.clampDeadZonePercent(
                    appSettings.tapDeadZonePercent,
                )
                detectTapGestures { offset ->
                    if (activeFootnote != null) {
                        onDismissFootnote()
                        return@detectTapGestures
                    }
                    if (settingsOpen) {
                        onDismissSettings()
                        return@detectTapGestures
                    }
                    if (tocOpen) {
                        onDismissToc()
                        return@detectTapGestures
                    }

                    val width = size.width.toFloat()
                    val height = size.height.toFloat()

                    // Customizable horizontal edge dead zone [0..40%] per side (0% = no dead zone)
                    if (clampedDeadZonePercent > 0) {
                        if (ReaderTapZonePolicy.isInHorizontalDeadZone(
                                tapX = offset.x,
                                width = width,
                                deadZonePercent = clampedDeadZonePercent,
                            ) ||
                            offset.y <= verticalDeadZonePx ||
                            offset.y >= height - verticalDeadZonePx
                        ) {
                            return@detectTapGestures
                        }
                    }

                    if (menuOpen) {
                        onDismissMenu()
                        return@detectTapGestures
                    }

                    when (
                        ReaderTapZonePolicy.resolveTapAction(
                            tapX = offset.x,
                            width = width,
                            deadZonePercent = clampedDeadZonePercent,
                            tapToTurnEnabled = appSettings.tapToTurnEnabled,
                            invertTapZones = appSettings.invertTapZones,
                        )
                    ) {
                        ReaderTapAction.PREV_PAGE -> turnPrevPage()
                        ReaderTapAction.NEXT_PAGE -> turnNextPage()
                        ReaderTapAction.TOGGLE_MENU -> onToggleMenu()
                        ReaderTapAction.IGNORED_DEAD_ZONE -> Unit
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Reading Page Viewport (measured accurately in dp for TextMeasurer pagination)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { size ->
                        canvasSizePx = size
                        if (size.width > 0 && size.height > 0) {
                            with(density) {
                                onViewportSizeChange(
                                    size.width.toDp().value,
                                    size.height.toDp().value,
                                    size.width,
                                    size.height,
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                when {
                    book.format == BookFormat.PDF -> {
                        if (pdfBitmap != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = pdfBitmap!!.asImageBitmap(),
                                    contentDescription = "${book.title}, $displayedPage",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = pagePalette.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }

                    isLoadingBook || !isPositionRestored || pageData == null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = pagePalette.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }

                    else -> {
                        // Key AnimatedContent strictly on the page's chapter-local content identity
                        // (chapterIndex, pageInChapter, startCharOffset) and pass the immutable BookPage
                        // snapshot directly as targetState. Updating total book pages in the background
                        // (e.g. 1015 -> 1011) therefore never triggers a transition or flashes a shifted page.
                        val renderedState = RenderedPageSnapshot(
                            page = pageData,
                            footnotes = paginatedBook!!.footnotes,
                        )
                        AnimatedContent(
                            targetState = renderedState,
                            contentKey = { snapshot -> ReaderPositionResolver.pageContentKey(snapshot.page) },
                            transitionSpec = {
                                val forward = ReaderPositionResolver.isForwardPageTurn(
                                    previous = initialState.page,
                                    next = targetState.page,
                                )
                                val slideDir = if (forward) 1 else -1
                                (
                                    fadeIn(animationSpec = tween(160)) +
                                        slideInHorizontally(animationSpec = tween(160)) { fullWidth ->
                                            (fullWidth / 16) * slideDir
                                        }
                                    ) togetherWith (
                                    fadeOut(animationSpec = tween(130)) +
                                        slideOutHorizontally(animationSpec = tween(130)) { fullWidth ->
                                            -(fullWidth / 20) * slideDir
                                        }
                                    )
                            },
                            label = "reader_page_turn",
                            modifier = Modifier.fillMaxSize(),
                        ) { snapshot ->
                            val targetPageData = snapshot.page
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = horizontalMarginDp,
                                        end = horizontalMarginDp,
                                        top = BookPaginator.TOP_PADDING_DP.dp,
                                        bottom = BookPaginator.BOTTOM_PADDING_DP.dp,
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = if (style.isLandscape) 620.dp else 560.dp),
                                ) {
                                    if (targetPageData.showChapterHeading && targetPageData.chapterTitle.isNotBlank()) {
                                        Text(
                                            text = targetPageData.chapterTitle,
                                            color = pagePalette.text,
                                            fontFamily = fontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = (style.fontSizeSp + 4).sp,
                                            lineHeight = ((style.fontSizeSp + 4) * 1.32f).sp,
                                        )
                                        Spacer(modifier = Modifier.height(BookPaginator.HEADING_BOTTOM_SPACING_DP.dp))
                                    }

                                    val footnotes = snapshot.footnotes
                                    targetPageData.paragraphs.forEachIndexed { idx, para ->
                                        ParagraphWithFootnotes(
                                            text = para.text,
                                            isContinuation = para.isContinuation,
                                            footnotes = footnotes,
                                            fontFamily = fontFamily,
                                            fontSizeSp = style.fontSizeSp,
                                            lineHeightMultiplier = style.lineHeightMultiplier,
                                            onOpenFootnote = onOpenFootnote,
                                        )
                                        if (idx < targetPageData.paragraphs.lastIndex) {
                                            Spacer(modifier = Modifier.height(BookPaginator.PARAGRAPH_SPACING_DP.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Symmetrical 3-column Chapter-Aware Footer (Left: chapter, Center: chapter pages, Right: book %)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = currentChapterTitle,
                    color = pagePalette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = if (showChapterAndTotal) {
                        appString(
                            R.string.reader_footer_chapter_and_total_fmt,
                            pageInChapter,
                            totalPagesInChapter,
                            totalPages,
                        )
                    } else {
                        appString(
                            R.string.reader_footer_pages_fmt,
                            displayedPage,
                            totalPages,
                        )
                    },
                    color = pagePalette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )

                Text(
                    text = "$percentRead%",
                    color = pagePalette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Temporary (~5s) Undo-Jump pill (uses App UI Palette)
        AnimatedVisibility(
            visible = returnPage != null && !menuOpen && activeFootnote == null,
            enter = fadeIn(tween(150)) + slideInVertically(tween(170)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 42.dp),
        ) {
            val targetBack = returnPage ?: 1
            val returnPillShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .shadow(6.dp, returnPillShape)
                    .clip(returnPillShape)
                    .background(uiPalette.pillBg)
                    .border(1.dp, uiPalette.border, returnPillShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onExecuteReturnJump)
                        .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = uiPalette.pillText,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = appString(R.string.reader_return_to_page_fmt, targetBack),
                        color = uiPalette.pillText,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .clickable(onClick = onDismissReturnPill)
                        .padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = appString(R.string.cd_close),
                        tint = uiPalette.pillText.copy(alpha = 0.78f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        // Animated Top Reader Menu Bar (Library left, clickable Book Title center, Eyeglasses right)
        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { -it },
            exit = fadeOut(tween(130)) + slideOutVertically(tween(160)) { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopMenuBar(
                bookTitle = book.title,
                tocOpen = tocOpen,
                settingsOpen = settingsOpen,
                onOpenLibrary = {
                    onDismissMenu()
                    onOpenLibrary()
                },
                onOpenToc = onOpenToc,
                onOpenSettings = onOpenSettings,
            )
        }

        // Animated Bottom Reader Menu Bar (fade + slide from bottom)
        val currentChPos = currentChapter?.let { ch ->
            chapters.indexOfFirst { it.chapterIndex == ch.chapterIndex }
        } ?: 0

        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { it },
            exit = fadeOut(tween(130)) + slideOutVertically(tween(160)) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomMenuBar(
                chapterTitle = currentChapterTitle,
                pageInChapter = pageInChapter,
                totalPagesInChapter = totalPagesInChapter,
                displayedPage = displayedPage,
                totalPages = totalPages,
                showChapterAndTotal = showChapterAndTotal,
                showProgressSlider = appSettings.showReaderProgressSlider,
                canStepPrevChapter = currentChPos > 0,
                canStepNextChapter = chapters.isNotEmpty() && currentChPos < chapters.lastIndex,
                onStepPrevChapter = {
                    val prev = chapters.getOrNull(currentChPos - 1) ?: return@ReaderBottomMenuBar
                    onGoToPage(prev.startPage, true, savedPage)
                },
                onStepNextChapter = {
                    val next = chapters.getOrNull(currentChPos + 1) ?: return@ReaderBottomMenuBar
                    onGoToPage(next.startPage, true, savedPage)
                },
                onSliderChange = { nextDraft ->
                    if (sliderDraftPage == null) {
                        sliderOriginPage = savedPage
                    }
                    sliderDraftPage = nextDraft
                },
                onSliderCommit = { finalPage ->
                    val origin = sliderOriginPage
                    sliderDraftPage = null
                    onGoToPage(finalPage, true, origin)
                },
            )
        }

        // Settings Bottom Sheet (includes In-Book Search button; orientation moved to App Settings)
        AnimatedVisibility(
            visible = settingsOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(130)),
        ) {
            ReaderSettingsSheet(
                style = style,
                onDismiss = onDismissSettings,
                onOpenSearch = {
                    onDismissSettings()
                    onDismissMenu()
                    onOpenSearch()
                },
                onSelectTheme = onSelectTheme,
                onSetWarmFilter = onSetWarmFilter,
                onSelectFontFamily = onSelectFontFamily,
                onSetFontSize = onSetFontSize,
                onSetLineHeight = onSetLineHeight,
                onSetSideMargin = onSetSideMargin,
            )
        }

        // Real Chapter TOC Sheet ("Зміст")
        AnimatedVisibility(
            visible = tocOpen && chapters.isNotEmpty(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(130)),
        ) {
            ReaderTocSheet(
                bookTitle = book.title,
                chapters = chapters,
                currentChapterIndex = currentChapter?.chapterIndex ?: 0,
                currentPage = savedPage,
                isPdf = book.format == BookFormat.PDF,
                onSelectChapter = { chapter ->
                    onGoToPage(chapter.startPage, true, savedPage)
                    onDismissToc()
                    onDismissMenu()
                },
                onSelectPage = { targetPage ->
                    onGoToPage(targetPage, true, savedPage)
                    onDismissToc()
                    onDismissMenu()
                },
                onDismiss = onDismissToc,
            )
        }

        // Interactive Footnote Sheet
        AnimatedVisibility(
            visible = activeFootnote != null,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
        ) {
            val fn = activeFootnote
            if (fn != null) {
                ReaderFootnoteSheet(
                    footnote = fn,
                    onDismiss = onDismissFootnote,
                )
            }
        }
    }
}

private data class RenderedPageSnapshot(
    val page: BookPage,
    val footnotes: Map<String, FootnoteItem>,
)

@Composable
private fun ParagraphWithFootnotes(
    text: String,
    isContinuation: Boolean,
    footnotes: Map<String, FootnoteItem>,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Int,
    lineHeightMultiplier: Float,
    onOpenFootnote: (FootnoteItem) -> Unit,
) {
    val palette = LocalBookPagePalette.current
    val footnoteFontSize = (fontSizeSp - 3).coerceAtLeast(10).sp

    val annotated = remember(text, footnotes, palette, footnoteFontSize) {
        buildAnnotatedString {
            var cursor = 0
            for (match in FootnoteMarkerRegex.PATTERN.findAll(text)) {
                val marker = match.value
                val key = FootnoteMarkerRegex.extractKey(marker)
                val footnote = footnotes[key]
                if (footnote != null) {
                    if (match.range.first > cursor) {
                        append(text.substring(cursor, match.range.first))
                    }
                    val link = LinkAnnotation.Clickable(
                        tag = "footnote_$key",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = palette.accent,
                                background = palette.accentSoft,
                                fontWeight = FontWeight.Medium,
                                fontSize = footnoteFontSize,
                                baselineShift = BaselineShift.Superscript,
                            ),
                        ),
                        linkInteractionListener = {
                            onOpenFootnote(footnote)
                        },
                    )
                    pushLink(link)
                    append("\u00A0$marker\u00A0")
                    pop()
                    cursor = match.range.last + 1
                }
            }
            if (cursor < text.length) {
                append(text.substring(cursor))
            }
        }
    }

    Text(
        text = annotated,
        color = palette.text,
        fontFamily = fontFamily,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
        textAlign = TextAlign.Justify,
        style = TextStyle(
            textIndent = if (isContinuation) {
                TextIndent.None
            } else {
                TextIndent(firstLine = (fontSizeSp * 1.35f).sp)
            },
        ),
    )
}

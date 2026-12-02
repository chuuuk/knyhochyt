package ua.knyhochyt.reader.ui.library

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.repository.BookDeduplicator
import ua.knyhochyt.reader.data.repository.DefaultLibraryTab
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import ua.knyhochyt.reader.data.repository.LibraryShelfTab
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    books: List<BookEntity>,
    activeBookId: Long?,
    currentAppLaunchCount: Int,
    tabs: List<LibraryShelfTab>,
    customTabs: List<CustomTabEntity>,
    customTabMemberships: List<BookCustomTabCrossRef>,
    selectedTabKey: String,
    libraryViewMode: LibraryViewMode,
    searchOpen: Boolean,
    searchQuery: String,
    isLandscape: Boolean,
    isScanningDevice: Boolean,
    showFolderOnboarding: Boolean,
    onSelectTab: (String) -> Unit,
    onCreateCustomTab: (String) -> Unit,
    onCreateCustomTabAndAddBook: (bookId: Long, name: String) -> Unit,
    onRenameCustomTab: (tabId: Long, newName: String) -> Unit,
    onDeleteCustomTab: (tabId: Long, tabName: String) -> Unit,
    onToggleBookInCustomTab: (bookId: Long, tabId: Long, tabName: String) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenBook: (Long) -> Unit,
    onRequestBookDetailsMetadata: (BookEntity) -> Unit,
    onMoveBookToSection: (BookEntity, BookStatus) -> Unit,
    onRemoveBook: (BookEntity) -> Unit,
    onReturnToActiveBook: () -> Unit,
    onPickBookFile: () -> Unit,
    onScanEntireDevice: () -> Unit,
    onOpenSettings: () -> Unit,
    onOnboardingPickFolder: () -> Unit,
    onOnboardingSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val coroutineScope = rememberCoroutineScope()
    val columns = if (isLandscape) 5 else 3
    val uniqueBooks = remember(books) { BookDeduplicator.deduplicate(books) }
    val safeTabs = remember(tabs) {
        tabs.ifEmpty { LibraryShelfManager.buildOrderedTabs(emptyList()) }
    }
    val bookIdsByCustomTab = remember(customTabMemberships) {
        LibraryShelfManager.groupMembershipsByTab(customTabMemberships)
    }
    val tabIdsByBook = remember(customTabMemberships) {
        LibraryShelfManager.groupMembershipsByBook(customTabMemberships)
    }

    var previewBookId by remember { mutableStateOf<Long?>(null) }
    val previewBook = remember(uniqueBooks, previewBookId) {
        previewBookId?.let { targetId -> uniqueBooks.firstOrNull { it.id == targetId } }
    }
    LaunchedEffect(previewBookId) {
        val target = previewBookId?.let { id -> uniqueBooks.firstOrNull { it.id == id } }
        if (target != null) {
            onRequestBookDetailsMetadata(target)
        }
    }

    // Dialog states for custom tab creation & long-press management
    var showCreateTabDialog by remember { mutableStateOf(false) }
    var managingCustomTab by remember { mutableStateOf<LibraryShelfTab.Custom?>(null) }
    var renamingCustomTab by remember { mutableStateOf<LibraryShelfTab.Custom?>(null) }

    BackHandler(
        enabled = showCreateTabDialog ||
            managingCustomTab != null ||
            renamingCustomTab != null ||
            showFolderOnboarding,
    ) {
        when {
            renamingCustomTab != null -> renamingCustomTab = null
            managingCustomTab != null -> managingCustomTab = null
            showCreateTabDialog -> showCreateTabDialog = false
            showFolderOnboarding -> onOnboardingSkip()
        }
    }

    val initialTabIndex = remember(safeTabs, selectedTabKey) {
        safeTabs.indexOfFirst { it.key == selectedTabKey }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialTabIndex,
        pageCount = { safeTabs.size },
    )

    // Sync external selectedTabKey updates (e.g., auto-switch after import, new/deleted custom tab) -> pager
    LaunchedEffect(selectedTabKey, safeTabs) {
        val targetIndex = safeTabs.indexOfFirst { it.key == selectedTabKey }
        if (targetIndex in safeTabs.indices && pagerState.currentPage != targetIndex) {
            pagerState.animateScrollToPage(targetIndex)
        }
    }

    // Sync user swipe in HorizontalPager -> ViewModel selectedTabKey
    LaunchedEffect(pagerState, safeTabs) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val tab = safeTabs.getOrNull(settled) ?: return@collect
                if (tab.key != selectedTabKey) {
                    onSelectTab(tab.key)
                }
            }
    }

    // Track settings gear icon and pager bounds for the empty-state decorative curved arrow
    var settingsGearBounds by remember { mutableStateOf(Rect.Zero) }
    var pagerBounds by remember { mutableStateOf(Rect.Zero) }

    val backdropBlurRadius by animateDpAsState(
        targetValue = if (previewBook != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 8.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "library_backdrop_blur",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (backdropBlurRadius > 0.dp) {
                        Modifier.blur(
                            radius = backdropBlurRadius,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Clean Top Library Header: Title | Search, Settings gear (no "+" button)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = appString(R.string.library_title),
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Expandable Search toggle
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (searchOpen) palette.accentSoft else palette.surface)
                                    .clickable(onClick = onToggleSearch),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = appString(R.string.cd_search_library),
                                    tint = if (searchOpen) palette.accent else palette.text,
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            // Dedicated App Settings gear icon
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .onGloballyPositioned { coords ->
                                        settingsGearBounds = coords.boundsInRoot()
                                    }
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.surfaceElevated)
                                    .clickable(onClick = onOpenSettings),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = appString(R.string.cd_open_settings),
                                    tint = palette.text,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }

                    // Animated expandable search bar with fixed height & reserved clear-icon slot (zero jitter)
                    AnimatedVisibility(
                        visible = searchOpen,
                        enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.bg)
                                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                                    .padding(start = 12.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = palette.muted,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = appString(R.string.library_search_hint),
                                            color = palette.muted,
                                            fontFamily = ReaderFonts.Sans,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = onSearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = palette.text,
                                            fontFamily = ReaderFonts.Sans,
                                            fontSize = 13.5.sp,
                                        ),
                                        cursorBrush = SolidColor(palette.accent),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .then(
                                            if (searchQuery.isNotEmpty()) {
                                                Modifier.clickable { onSearchQueryChange("") }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (searchQuery.isNotEmpty()) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = appString(R.string.cd_clear_search),
                                            tint = palette.muted,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Telegram-style Sliding Tab Row: Reading | Not started | Finished | [Custom...] | +
                    SlidingLibraryTabRow(
                        tabs = safeTabs,
                        pagerState = pagerState,
                        onTabClick = { index, tab ->
                            onSelectTab(tab.key)
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(index)
                            }
                        },
                        onCustomTabLongPress = { customTab ->
                            managingCustomTab = customTab
                        },
                        onAddCustomTabClick = { showCreateTabDialog = true },
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.border),
                )

                // Content area strictly below tab bar: HorizontalPager + clipped empty-state decorative arrow
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                        .onGloballyPositioned { coords -> pagerBounds = coords.boundsInRoot() },
                ) {
                    HorizontalPager(
                        state = pagerState,
                        key = { index -> safeTabs.getOrNull(index)?.key ?: "page_$index" },
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                    ) { pageIndex ->
                        val pageTab = safeTabs.getOrNull(pageIndex) ?: return@HorizontalPager
                        val pageBooks = remember(uniqueBooks, pageTab, searchQuery, bookIdsByCustomTab) {
                            LibraryShelfManager.filterBooksForTab(
                                books = uniqueBooks,
                                tab = pageTab,
                                searchQuery = searchQuery,
                                bookIdsByCustomTab = bookIdsByCustomTab,
                            )
                        }

                        if (pageBooks.isEmpty()) {
                            EmptyShelfState(
                                hasAnyBooksInDb = uniqueBooks.isNotEmpty(),
                                hasActiveSearch = searchQuery.isNotBlank(),
                                tab = pageTab,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (libraryViewMode == LibraryViewMode.LIST) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = 14.dp,
                                    bottom = 96.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(pageBooks, key = { it.id }) { book ->
                                    BookListItem(
                                        book = book,
                                        isActive = book.id == activeBookId,
                                        currentAppLaunchCount = currentAppLaunchCount,
                                        onClick = { onOpenBook(book.id) },
                                        onLongClick = { previewBookId = book.id },
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = 18.dp,
                                    bottom = 96.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                val bookRows = pageBooks.chunked(columns)
                                itemsIndexed(
                                    bookRows,
                                    key = { idx, row -> "${pageTab.key}_row_${idx}_${row.firstOrNull()?.id ?: 0L}" },
                                ) { _, rowBooks ->
                                    BookshelfRow(
                                        items = rowBooks,
                                        columns = columns,
                                    ) { book, itemModifier ->
                                        ShelfBookCard(
                                            book = book,
                                            isActive = book.id == activeBookId,
                                            showSeriesBadge = false,
                                            currentAppLaunchCount = currentAppLaunchCount,
                                            onClick = { onOpenBook(book.id) },
                                            onLongClick = { previewBookId = book.id },
                                            modifier = itemModifier,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Subtle, non-clickable decorative hand-drawn curved arrow strictly inside the
                    // content area below the tab bar, pointing cleanly toward the Settings gear icon
                    if (uniqueBooks.isEmpty() && !showFolderOnboarding && !searchOpen) {
                        EmptyLibraryCurvedArrowOverlay(
                            pagerBounds = pagerBounds,
                            settingsGearBounds = settingsGearBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Bottom-right "Продовжити" Extended FAB — harmonized rounded rectangle
            val continueReadingBook = remember(uniqueBooks, activeBookId) {
                val readingBooks = uniqueBooks.filter { it.status == BookStatus.READING }
                readingBooks.firstOrNull { it.id == activeBookId }
                    ?: readingBooks.maxByOrNull { it.lastReadTimestamp }
            }
            if (continueReadingBook != null) {
                val fabShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 18.dp, bottom = 18.dp)
                        .height(50.dp)
                        .shadow(
                            elevation = 8.dp,
                            shape = fabShape,
                            ambientColor = palette.shelfShadow,
                            spotColor = palette.shelfShadow,
                        )
                        .clip(fabShape)
                        .background(palette.accent)
                        .clickable(onClick = onReturnToActiveBook)
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                        contentDescription = appString(R.string.cd_continue_reading, continueReadingBook.title),
                        tint = palette.fabContent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = appString(R.string.library_continue_fab),
                        color = palette.fabContent,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Unified First-Launch Onboarding Modal ("Де шукати книги") with smooth fadeOut + subtle scaleOut
        AnimatedVisibility(
            visible = showFolderOnboarding,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            FirstLaunchFolderOnboardingDialog(
                isScanningDevice = isScanningDevice,
                onPickBookFile = onPickBookFile,
                onPickFolder = onOnboardingPickFolder,
                onScanEntireDevice = onScanEntireDevice,
                onSkip = onOnboardingSkip,
                cardModifier = Modifier.animateEnterExit(
                    enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ),
                    exit = fadeOut(tween(200, easing = FastOutSlowInEasing)) + scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ),
                ),
            )
        }

        // Smoothly animated long-press Book Details bottom sheet
        BookDetailsOverlay(
            activeBook = previewBook,
            customTabs = customTabs,
            bookCustomTabIds = previewBook?.let { tabIdsByBook[it.id].orEmpty() } ?: emptySet(),
            isLandscape = isLandscape,
            onDismiss = { previewBookId = null },
            onReadBook = onOpenBook,
            onMoveToSection = onMoveBookToSection,
            onToggleCustomTab = { book, tab ->
                onToggleBookInCustomTab(book.id, tab.id, tab.name)
            },
            onCreateCustomTabForBook = { book, name ->
                onCreateCustomTabAndAddBook(book.id, name)
            },
            onRemoveBook = { removed ->
                previewBookId = null
                onRemoveBook(removed)
            },
        )

        // Create Custom Tab Dialog (triggered by "+" at end of tab bar)
        AnimatedVisibility(
            visible = showCreateTabDialog,
            enter = fadeIn(tween(160, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(130, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            CustomTabNameDialog(
                title = appString(R.string.custom_tab_create_title),
                confirmLabel = appString(R.string.custom_tab_create_confirm),
                initialValue = "",
                onDismiss = { showCreateTabDialog = false },
                onConfirm = { newName ->
                    showCreateTabDialog = false
                    onCreateCustomTab(newName)
                },
            )
        }

        // Long-press Custom Tab Actions Dialog (Rename / Delete)
        AnimatedVisibility(
            visible = managingCustomTab != null,
            enter = fadeIn(tween(160, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(130, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val target = managingCustomTab
            if (target != null) {
                CustomTabActionsDialog(
                    tabName = target.name,
                    onDismiss = { managingCustomTab = null },
                    onRename = {
                        managingCustomTab = null
                        renamingCustomTab = target
                    },
                    onDelete = {
                        managingCustomTab = null
                        onDeleteCustomTab(target.id, target.name)
                    },
                )
            }
        }

        // Rename Custom Tab Dialog
        AnimatedVisibility(
            visible = renamingCustomTab != null,
            enter = fadeIn(tween(160, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(130, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val target = renamingCustomTab
            if (target != null) {
                CustomTabNameDialog(
                    title = appString(R.string.custom_tab_rename_title),
                    confirmLabel = appString(R.string.custom_tab_rename_confirm),
                    initialValue = target.name,
                    onDismiss = { renamingCustomTab = null },
                    onConfirm = { updatedName ->
                        renamingCustomTab = null
                        onRenameCustomTab(target.id, updatedName)
                    },
                )
            }
        }
    }
}

private data class TabSlotBounds(
    val leftPx: Float,
    val widthPx: Float,
    val heightPx: Float,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SlidingLibraryTabRow(
    tabs: List<LibraryShelfTab>,
    pagerState: PagerState,
    onTabClick: (index: Int, tab: LibraryShelfTab) -> Unit,
    onCustomTabLongPress: (LibraryShelfTab.Custom) -> Unit,
    onAddCustomTabClick: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val tabScrollState = rememberScrollState()
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val slotBounds = remember { mutableStateMapOf<Int, TabSlotBounds>() }

    // Prune stale bounds whenever tab count shrinks (e.g. after deleting a custom tab)
    LaunchedEffect(tabs.size) {
        val staleKeys = slotBounds.keys.filter { it >= tabs.size }
        staleKeys.forEach { slotBounds.remove(it) }
    }

    // Auto-scroll the tab bar smoothly to keep the active tab comfortably visible
    LaunchedEffect(pagerState.currentPage, tabs.size, viewportWidthPx) {
        val activeSlot = slotBounds[pagerState.currentPage] ?: return@LaunchedEffect
        if (viewportWidthPx <= 0) return@LaunchedEffect
        val marginPx = with(density) { 28.dp.toPx() }
        val tabLeft = activeSlot.leftPx
        val tabRight = activeSlot.leftPx + activeSlot.widthPx
        val currentScroll = tabScrollState.value.toFloat()
        val desiredScroll = when {
            tabLeft - marginPx < currentScroll -> (tabLeft - marginPx).coerceAtLeast(0f)
            tabRight + marginPx > currentScroll + viewportWidthPx -> {
                (tabRight + marginPx - viewportWidthPx).coerceAtLeast(0f)
            }

            else -> currentScroll
        }
        if (abs(desiredScroll - currentScroll) > 1f) {
            tabScrollState.animateScrollTo(desiredScroll.roundToInt())
        }
    }

    // Interpolate indicator position & width synchronously with HorizontalPager swipe progress
    val current = pagerState.currentPage.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val rawOffset = pagerState.currentPageOffsetFraction
    val target = when {
        rawOffset > 0f -> (current + 1).coerceAtMost((tabs.size - 1).coerceAtLeast(0))
        rawOffset < 0f -> (current - 1).coerceAtLeast(0)
        else -> current
    }
    val fraction = abs(rawOffset).coerceIn(0f, 1f)
    val startSlot = slotBounds[current]
    val endSlot = slotBounds[target] ?: startSlot

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { viewportWidthPx = it.width }
            .horizontalScroll(tabScrollState),
    ) {
        // Sliding rounded-rectangle indicator (never oval pills) synced 1:1 with pager offset
        if (startSlot != null && endSlot != null) {
            val leftPx = startSlot.leftPx + (endSlot.leftPx - startSlot.leftPx) * fraction
            val widthPx = startSlot.widthPx + (endSlot.widthPx - startSlot.widthPx) * fraction
            val heightPx = startSlot.heightPx.coerceAtLeast(endSlot.heightPx)
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .width(with(density) { widthPx.toDp() })
                    .height(with(density) { heightPx.toDp() })
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.accentSoft),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, tab ->
                val activeWeight = when {
                    index == current && index == target -> 1f
                    index == current -> 1f - fraction
                    index == target -> fraction
                    else -> 0f
                }
                val labelColor = lerp(palette.muted, palette.accent, activeWeight)
                val labelText = when (tab) {
                    is LibraryShelfTab.Default -> when (tab.tab) {
                        DefaultLibraryTab.READING -> appString(R.string.library_tab_reading)
                        DefaultLibraryTab.NEW -> appString(R.string.library_tab_new)
                        DefaultLibraryTab.FINISHED -> appString(R.string.library_tab_finished)
                    }

                    is LibraryShelfTab.Custom -> tab.name
                }

                Box(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInParent()
                            val next = TabSlotBounds(
                                leftPx = pos.x,
                                widthPx = coords.size.width.toFloat(),
                                heightPx = coords.size.height.toFloat(),
                            )
                            if (slotBounds[index] != next) {
                                slotBounds[index] = next
                            }
                        }
                        .clip(RoundedCornerShape(9.dp))
                        .then(
                            if (tab is LibraryShelfTab.Custom) {
                                Modifier.combinedClickable(
                                    onClick = { onTabClick(index, tab) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onCustomTabLongPress(tab)
                                    },
                                )
                            } else {
                                Modifier.clickable { onTabClick(index, tab) }
                            },
                        )
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelText,
                        color = labelColor,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // Clean borderless "+" icon at the end of the tab row in inactive-tab color with comfortable touch target
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(onClick = onAddCustomTabClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = appString(R.string.cd_create_custom_tab),
                    tint = palette.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryCurvedArrowOverlay(
    pagerBounds: Rect,
    settingsGearBounds: Rect,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val arrowColor = palette.muted.copy(alpha = if (palette.isDark) 0.48f else 0.42f)

    // Non-clickable decorative Canvas constrained strictly inside the content area below the tab bar,
    // curving smoothly up-right toward the Settings gear icon in the header.
    Canvas(modifier = modifier) {
        if (settingsGearBounds.isEmpty || pagerBounds.isEmpty) return@Canvas

        val gearCenterX = settingsGearBounds.center.x - pagerBounds.left
        val contentCenterX = size.width / 2f
        val contentCenterY = size.height / 2f

        val topSafeMargin = 14.dp.toPx()
        val endX = gearCenterX.coerceIn(
            minimumValue = (contentCenterX + 40.dp.toPx()).coerceAtMost(size.width - 14.dp.toPx()),
            maximumValue = (size.width - 14.dp.toPx()).coerceAtLeast(14.dp.toPx()),
        )
        val endY = topSafeMargin

        // Start cleanly above-right of the centered book icon & hint label
        val startX = (contentCenterX + 46.dp.toPx()).coerceAtMost(endX - 32.dp.toPx())
        val startY = (contentCenterY - 46.dp.toPx()).coerceAtLeast(endY + 56.dp.toPx())

        if (startY - endY < 48.dp.toPx() || endX <= startX) return@Canvas

        val dx = endX - startX
        val dy = startY - endY

        // Organic hand-drawn S-lean curve staying strictly below endY (convex hull guarantee)
        val cp1 = Offset(
            x = startX + dx * 0.72f,
            y = startY - dy * 0.14f,
        )
        val cp2 = Offset(
            x = (endX + 12.dp.toPx()).coerceAtMost(size.width - 8.dp.toPx()),
            y = (endY + dy * 0.42f).coerceAtLeast(endY + 12.dp.toPx()),
        )

        val strokeWidthPx = 1.7.dp.toPx()
        val strokeStyle = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        val curvePath = Path().apply {
            moveTo(startX, startY)
            cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, endX, endY)
        }
        drawPath(path = curvePath, color = arrowColor, style = strokeStyle)

        // Open hand-drawn chevron arrowhead aligned with the final tangent of the Bezier curve
        val tangentAngle = atan2(endY - cp2.y, endX - cp2.x)
        val headLength = 9.5.dp.toPx()
        val spreadRad = Math.toRadians(31.0).toFloat()

        val leftWing = Offset(
            x = endX - headLength * cos(tangentAngle - spreadRad),
            y = endY - headLength * sin(tangentAngle - spreadRad),
        )
        val rightWing = Offset(
            x = endX - headLength * cos(tangentAngle + spreadRad),
            y = endY - headLength * sin(tangentAngle + spreadRad),
        )

        val headPath = Path().apply {
            moveTo(leftWing.x, leftWing.y)
            lineTo(endX, endY)
            lineTo(rightWing.x, rightWing.y)
        }
        drawPath(path = headPath, color = arrowColor, style = strokeStyle)
    }
}

@Composable
private fun FirstLaunchFolderOnboardingDialog(
    isScanningDevice: Boolean,
    onPickBookFile: () -> Unit,
    onPickFolder: () -> Unit,
    onScanEntireDevice: () -> Unit,
    onSkip: () -> Unit,
    cardModifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(20.dp)
    val spinTransition = rememberInfiniteTransition(label = "onboarding_device_scan_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "onboarding_device_scan_angle",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = cardModifier
                .fillMaxWidth()
                .widthIn(max = 400.dp)
                .shadow(14.dp, shape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(shape)
                .background(palette.surface)
                .border(1.dp, palette.border, shape)
                .padding(20.dp),
        ) {
            // Clean close (✕) icon button in top-right corner to skip onboarding
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.surfaceElevated)
                    .clickable(enabled = !isScanningDevice, onClick = onSkip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = appString(R.string.cd_close),
                    tint = palette.muted,
                    modifier = Modifier.size(18.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = appString(R.string.onboarding_title),
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = appString(R.string.onboarding_body),
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Side-by-side: "Додати книгу" + "Обрати папку"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentSoft)
                            .border(
                                width = 1.dp,
                                color = palette.accent.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable(enabled = !isScanningDevice, onClick = onPickBookFile)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appString(R.string.library_add_book),
                            color = palette.accent,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.bg)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .clickable(enabled = !isScanningDevice, onClick = onPickFolder)
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appString(R.string.onboarding_pick_folder),
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Full-width "Сканувати весь пристрій" button directly below
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent)
                        .clickable(enabled = !isScanningDevice, onClick = onScanEntireDevice)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(
                        imageVector = if (isScanningDevice) Icons.Outlined.Sync else Icons.Outlined.Storage,
                        contentDescription = null,
                        tint = palette.fabContent,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(if (isScanningDevice) spinAngle else 0f),
                    )
                    Text(
                        text = if (isScanningDevice) {
                            appString(R.string.settings_dir_scanning_device)
                        } else {
                            appString(R.string.settings_dir_scan_device)
                        },
                        color = palette.fabContent,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyShelfState(
    hasAnyBooksInDb: Boolean,
    hasActiveSearch: Boolean,
    tab: LibraryShelfTab,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    val message = when {
        !hasAnyBooksInDb -> appString(R.string.library_empty_settings_hint)
        hasActiveSearch -> appString(R.string.library_search_no_results)
        tab is LibraryShelfTab.Default -> when (tab.tab) {
            DefaultLibraryTab.READING -> appString(R.string.library_empty_reading)
            DefaultLibraryTab.NEW -> appString(R.string.library_empty_new)
            DefaultLibraryTab.FINISHED -> appString(R.string.library_empty_finished)
        }

        tab is LibraryShelfTab.Custom -> appString(R.string.library_empty_custom)
        else -> appString(R.string.library_empty_settings_hint)
    }

    Column(
        modifier = modifier.padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = palette.muted.copy(alpha = 0.65f),
            modifier = Modifier.size(38.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message,
            color = palette.muted,
            fontFamily = ReaderFonts.Sans,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
    }
}

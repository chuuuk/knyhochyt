package ua.knyhochyt.reader.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.knyhochyt.reader.data.content.FootnoteItem
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.ui.components.AppUpdateDialog
import ua.knyhochyt.reader.ui.library.LibraryScreen
import ua.knyhochyt.reader.ui.reader.ReaderScreen
import ua.knyhochyt.reader.ui.reader.ReaderSearchScreen
import ua.knyhochyt.reader.ui.settings.AppSettingsScreen
import ua.knyhochyt.reader.ui.state.AppScreen
import ua.knyhochyt.reader.ui.state.MainViewModel
import ua.knyhochyt.reader.ui.theme.AppUiThemes
import ua.knyhochyt.reader.ui.theme.KnyhochytTheme
import ua.knyhochyt.reader.ui.theme.LocalAppStringsContext
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.ReaderThemes
import ua.knyhochyt.reader.ui.theme.WarmNightFilterContainer
import ua.knyhochyt.reader.ui.theme.appString
import ua.knyhochyt.reader.ui.theme.rememberLocalizedContext

@Composable
fun KnyhochytRoot(
    viewModel: MainViewModel,
    appVersionName: String,
    onPickBookFile: () -> Unit,
    onPickScanFolder: () -> Unit,
    onScanEntireDevice: () -> Unit,
    onRevokeStoragePermission: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onLaunchInstallIntent: (Intent) -> Unit,
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val libraryBooks by viewModel.libraryBooks.collectAsStateWithLifecycle()
    val libraryTabs by viewModel.libraryTabs.collectAsStateWithLifecycle()
    val customTabs by viewModel.customTabs.collectAsStateWithLifecycle()
    val customTabMemberships by viewModel.customTabMemberships.collectAsStateWithLifecycle()
    val style by viewModel.readerStyle.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val hasNonDefaultSavedSettings by viewModel.hasNonDefaultSavedSettings.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()

    val appUiPalette = remember(
        uiState.appSettings.appUiTheme,
        uiState.appSettings.customThemeColorArgb,
        uiState.appSettings.applyCustomColorEverywhere,
        systemDark,
    ) {
        AppUiThemes.resolve(
            themeId = uiState.appSettings.appUiTheme,
            systemDarkTheme = systemDark,
            customColorArgb = uiState.appSettings.customThemeColorArgb,
            applyCustomEverywhere = uiState.appSettings.applyCustomColorEverywhere,
        )
    }
    val bookPagePalette = remember(
        style.themeId,
        uiState.appSettings.appUiTheme,
        uiState.appSettings.customThemeColorArgb,
        uiState.appSettings.applyCustomColorEverywhere,
    ) {
        ReaderThemes.resolvePagePalette(
            pageThemeId = style.themeId,
            appUiThemeId = uiState.appSettings.appUiTheme,
            customColorArgb = uiState.appSettings.customThemeColorArgb,
            applyCustomEverywhere = uiState.appSettings.applyCustomColorEverywhere,
        )
    }
    val localizedContext = rememberLocalizedContext(uiState.appSettings.appLanguage)
    val activeBook = remember(books, uiState.activeBookId) {
        books.firstOrNull { it.id == uiState.activeBookId }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var tocOpen by remember { mutableStateOf(false) }
    var activeFootnote by remember { mutableStateOf<FootnoteItem?>(null) }
    var settingsPreviewWarmFilter by remember { mutableStateOf<Int?>(null) }

    // Strict System Back handling:
    // - Close reader overlays/sheets/menu first
    // - On Search -> back to Reader
    // - On App Settings -> back to Library
    // - On Reader -> navigate to Library Screen
    BackHandler(
        enabled = uiState.updateState.showUpdateDialog ||
            activeFootnote != null ||
            settingsOpen ||
            tocOpen ||
            menuOpen ||
            uiState.screen == AppScreen.SEARCH ||
            uiState.screen == AppScreen.SETTINGS ||
            uiState.screen == AppScreen.READER,
    ) {
        when {
            uiState.updateState.showUpdateDialog -> viewModel.dismissUpdateDialog()
            activeFootnote != null -> activeFootnote = null
            settingsOpen -> settingsOpen = false
            tocOpen -> tocOpen = false
            menuOpen -> menuOpen = false
            uiState.screen == AppScreen.SEARCH -> viewModel.navigateToReader()
            uiState.screen == AppScreen.SETTINGS -> viewModel.navigateToLibrary()
            uiState.screen == AppScreen.READER -> viewModel.navigateToLibrary()
        }
    }

    CompositionLocalProvider(LocalAppStringsContext provides localizedContext) {
        KnyhochytTheme(
            appUiPalette = appUiPalette,
            bookPagePalette = bookPagePalette,
        ) {
            val effectiveWarmFilter = if (uiState.screen == AppScreen.SETTINGS && settingsPreviewWarmFilter != null) {
                settingsPreviewWarmFilter!!
            } else {
                style.warmFilterPercent
            }
            WarmNightFilterContainer(warmFilterPercent = effectiveWarmFilter) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(appUiPalette.bg),
                ) {
                    if (!uiState.initialized) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(appUiPalette.bg),
                        )
                    } else {
                        val effectiveScreen = when {
                            uiState.screen == AppScreen.READER && activeBook != null -> AppScreen.READER
                            uiState.screen == AppScreen.SEARCH && activeBook != null -> AppScreen.SEARCH
                            uiState.screen == AppScreen.SETTINGS -> AppScreen.SETTINGS
                            else -> AppScreen.LIBRARY
                        }

                        // Smooth spatial horizontal slide transitions (300ms FastOutSlowInEasing)
                        AnimatedContent(
                            targetState = effectiveScreen,
                            transitionSpec = {
                                val fromDepth = screenSpatialDepth(initialState)
                                val toDepth = screenSpatialDepth(targetState)
                                val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
                                    durationMillis = 300,
                                    easing = FastOutSlowInEasing,
                                )
                                val alphaSpec = tween<Float>(
                                    durationMillis = 300,
                                    easing = FastOutSlowInEasing,
                                )
                                when {
                                    // Forward (Library -> Settings / Reader, Reader -> Search)
                                    toDepth > fromDepth -> ContentTransform(
                                        targetContentEnter = slideInHorizontally(slideSpec) { fullWidth -> fullWidth },
                                        initialContentExit = slideOutHorizontally(slideSpec) { fullWidth ->
                                            -(fullWidth * 0.22f).toInt()
                                        } + fadeOut(alphaSpec, targetAlpha = 0.72f),
                                        targetContentZIndex = 1f,
                                    )

                                    // Back (Settings / Reader -> Library, Search -> Reader)
                                    toDepth < fromDepth -> ContentTransform(
                                        targetContentEnter = slideInHorizontally(slideSpec) { fullWidth ->
                                            -(fullWidth * 0.22f).toInt()
                                        } + fadeIn(alphaSpec, initialAlpha = 0.72f),
                                        initialContentExit = slideOutHorizontally(slideSpec) { fullWidth -> fullWidth },
                                        targetContentZIndex = -1f,
                                    )

                                    else -> fadeIn(tween(220, easing = FastOutSlowInEasing)) togetherWith
                                        fadeOut(tween(180, easing = FastOutSlowInEasing))
                                }
                            },
                            label = "screen_transition",
                            modifier = Modifier.fillMaxSize(),
                        ) { currentScreen ->
                            when (currentScreen) {
                                AppScreen.READER -> {
                                    val book = activeBook
                                    if (book != null) {
                                        ReaderScreen(
                                            book = book,
                                            style = style,
                                            appSettings = uiState.appSettings,
                                            paginatedBook = uiState.paginatedBook,
                                            currentPage = uiState.currentPage,
                                            isLoadingBook = uiState.isLoadingBook,
                                            isPositionRestored = uiState.isPositionRestored,
                                            returnPage = uiState.returnPage,
                                            menuOpen = menuOpen,
                                            settingsOpen = settingsOpen,
                                            tocOpen = tocOpen,
                                            activeFootnote = activeFootnote,
                                            onViewportSizeChange = viewModel::updateViewportSize,
                                            onLineMeasurerReady = viewModel::updateLineMeasurer,
                                            onToggleMenu = { menuOpen = !menuOpen },
                                            onDismissMenu = { menuOpen = false },
                                            onOpenSettings = {
                                                settingsOpen = true
                                                tocOpen = false
                                            },
                                            onDismissSettings = { settingsOpen = false },
                                            onOpenToc = {
                                                tocOpen = true
                                                settingsOpen = false
                                            },
                                            onDismissToc = { tocOpen = false },
                                            onOpenFootnote = { activeFootnote = it },
                                            onDismissFootnote = { activeFootnote = null },
                                            onOpenLibrary = {
                                                menuOpen = false
                                                settingsOpen = false
                                                tocOpen = false
                                                activeFootnote = null
                                                viewModel.navigateToLibrary()
                                            },
                                            onOpenSearch = {
                                                menuOpen = false
                                                viewModel.navigateToSearch()
                                            },
                                            onGoToPage = { targetPage, recordReturn, originPage ->
                                                viewModel.goToPage(
                                                    book = book,
                                                    targetPage = targetPage,
                                                    recordReturnJump = recordReturn,
                                                    originPage = originPage,
                                                )
                                            },
                                            onExecuteReturnJump = { viewModel.executeReturnJump(book) },
                                            onDismissReturnPill = viewModel::dismissReturnPill,
                                            onSelectTheme = viewModel::setTheme,
                                            onSetWarmFilter = viewModel::setWarmFilter,
                                            onSelectFontFamily = viewModel::setFontFamily,
                                            onSetFontSize = viewModel::setFontSize,
                                            onSetLineHeight = viewModel::setLineHeight,
                                            onSetSideMargin = viewModel::setSideMargin,
                                        )
                                    }
                                }

                                AppScreen.SEARCH -> {
                                    val book = activeBook
                                    if (book != null) {
                                        ReaderSearchScreen(
                                            bookTitle = book.title,
                                            query = uiState.bookSearchQuery,
                                            results = uiState.bookSearchResults,
                                            suggestions = uiState.bookSearchSuggestions,
                                            onQueryChange = viewModel::updateBookSearchQuery,
                                            onSelectResult = { result ->
                                                viewModel.jumpToSearchResult(book, result)
                                            },
                                            onBack = viewModel::navigateToReader,
                                        )
                                    }
                                }

                                AppScreen.SETTINGS -> {
                                    AppSettingsScreen(
                                        savedStyle = style,
                                        savedAppSettings = uiState.appSettings,
                                        hasNonDefaultSavedSettings = hasNonDefaultSavedSettings,
                                        totalBooksCount = libraryBooks.size,
                                        appVersionName = appVersionName,
                                        isScanning = uiState.isScanning,
                                        isScanningDevice = uiState.isScanningDevice,
                                        isBackupBusy = uiState.isBackupBusy,
                                        backupRestoreVersion = uiState.backupRestoreVersion,
                                        updateState = uiState.updateState,
                                        onBack = {
                                            settingsPreviewWarmFilter = null
                                            viewModel.navigateToLibrary()
                                        },
                                        onSaveSettings = viewModel::saveDraftSettings,
                                        onResetSettings = {
                                            settingsPreviewWarmFilter = 0
                                            viewModel.resetSettingsToDefaults()
                                        },
                                        onChangeFolder = onPickScanFolder,
                                        onPickBookFile = onPickBookFile,
                                        onRescanFolder = viewModel::rescanSavedFolders,
                                        onScanEntireDevice = onScanEntireDevice,
                                        onAutoAddBooksChange = viewModel::setAutoAddBooksOnLaunch,
                                        onRevokeStoragePermission = onRevokeStoragePermission,
                                        onExportBackup = onExportBackup,
                                        onImportBackup = onImportBackup,
                                        onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                                        onOpenUpdateDialog = viewModel::openUpdateDialog,
                                        onPreviewWarmFilterChange = { pct ->
                                            settingsPreviewWarmFilter = pct
                                        },
                                    )
                                }

                                AppScreen.LIBRARY -> {
                                    LibraryScreen(
                                        books = libraryBooks,
                                        activeBookId = uiState.activeBookId,
                                        currentAppLaunchCount = uiState.appLaunchCount,
                                        tabs = libraryTabs,
                                        customTabs = customTabs,
                                        customTabMemberships = customTabMemberships,
                                        selectedTabKey = uiState.selectedTabKey,
                                        libraryViewMode = uiState.appSettings.libraryViewMode,
                                        searchOpen = uiState.librarySearchOpen,
                                        searchQuery = uiState.librarySearchQuery,
                                        isLandscape = style.isLandscape,
                                        isScanningDevice = uiState.isScanningDevice,
                                        showFolderOnboarding = !uiState.appSettings.folderOnboardingCompleted,
                                        onSelectTab = viewModel::selectLibraryTab,
                                        onCreateCustomTab = { name -> viewModel.createCustomTab(name) },
                                        onCreateCustomTabAndAddBook = viewModel::createCustomTabAndAddBook,
                                        onRenameCustomTab = viewModel::renameCustomTab,
                                        onDeleteCustomTab = viewModel::deleteCustomTab,
                                        onToggleBookInCustomTab = viewModel::toggleBookInCustomTab,
                                        onToggleSearch = viewModel::toggleLibrarySearch,
                                        onSearchQueryChange = viewModel::updateLibrarySearchQuery,
                                        onOpenBook = { bookId ->
                                            menuOpen = false
                                            settingsOpen = false
                                            tocOpen = false
                                            activeFootnote = null
                                            viewModel.openBook(bookId)
                                        },
                                        onRequestBookDetailsMetadata = viewModel::ensureBookDetailsMetadata,
                                        onMoveBookToSection = viewModel::moveBookToSection,
                                        onRemoveBook = viewModel::removeBookFromLibrary,
                                        onReturnToActiveBook = {
                                            menuOpen = false
                                            viewModel.navigateToReader()
                                        },
                                        onPickBookFile = onPickBookFile,
                                        onScanEntireDevice = onScanEntireDevice,
                                        onOpenSettings = viewModel::navigateToSettings,
                                        onOnboardingPickFolder = onPickScanFolder,
                                        onOnboardingSkip = viewModel::skipFolderOnboarding,
                                    )
                                }
                            }
                        }
                    }

                    // OTA App Update Modal Dialog
                    AnimatedVisibility(
                        visible = uiState.updateState.showUpdateDialog &&
                            uiState.updateState.availableRelease != null,
                        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        AppUpdateDialog(
                            updateState = uiState.updateState,
                            onDismiss = viewModel::dismissUpdateDialog,
                            onDownloadAndUpdate = {
                                viewModel.downloadAndInstallUpdate(onLaunchInstallIntent)
                            },
                        )
                    }

                    // Animated localized Toast/Snackbar banner offset upward above "Продовжити" FAB when visible
                    val isContinueFabVisible = uiState.initialized &&
                        uiState.screen == AppScreen.LIBRARY &&
                        libraryBooks.any { it.status == BookStatus.READING }
                    val toastBottomPadding by animateDpAsState(
                        targetValue = if (isContinueFabVisible) 82.dp else 20.dp,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                        label = "toast_bottom_offset",
                    )
                    val toast = uiState.toastNotice
                    AnimatedVisibility(
                        visible = toast != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = toastBottomPadding),
                    ) {
                        if (toast != null) {
                            val currentPalette = LocalReaderPalette.current
                            val text = when {
                                toast.argString != null -> appString(toast.messageRes, toast.argString)
                                toast.argInt != null && toast.argInt2 != null -> appString(
                                    toast.messageRes,
                                    toast.argInt,
                                    toast.argInt2,
                                )

                                toast.argInt != null -> appString(toast.messageRes, toast.argInt)
                                else -> appString(toast.messageRes)
                            }
                            Box(
                                modifier = Modifier
                                    .shadow(6.dp, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(currentPalette.pillBg)
                                    .border(1.dp, currentPalette.border, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = text,
                                    color = currentPalette.pillText,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun screenSpatialDepth(screen: AppScreen): Int = when (screen) {
    AppScreen.LIBRARY -> 0
    AppScreen.SETTINGS -> 1
    AppScreen.READER -> 1
    AppScreen.SEARCH -> 2
}

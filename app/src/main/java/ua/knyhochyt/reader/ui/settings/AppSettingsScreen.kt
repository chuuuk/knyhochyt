package ua.knyhochyt.reader.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.AppPreferences
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.repository.BookFileInfoResolver
import ua.knyhochyt.reader.ui.components.ReaderAppearanceControls
import ua.knyhochyt.reader.ui.state.AppUpdateUiState
import ua.knyhochyt.reader.ui.state.UpdateCheckStatus
import ua.knyhochyt.reader.ui.theme.AppUiThemes
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.ReaderThemes
import ua.knyhochyt.reader.ui.theme.appPlural
import ua.knyhochyt.reader.ui.theme.appString
import kotlin.math.roundToInt

private enum class SettingsSpoiler {
    APP_UI_THEME,
    LIBRARY_UI,
    CONTROLS,
    DIRECTORY,
    LANGUAGE,
    ORIENTATION,
    BACKUP,
}

private enum class AboutModalSection {
    ABOUT,
    DISCLAIMER,
    CHANGELOG,
}

/**
 * App Settings Screen (v1.0.1):
 * - Section 1 («Читання») features a fixed-height 176dp Live Preview Card that sticks smoothly
 *   below the top bar with subtle elevation while scrolling through reading controls, and scrolls
 *   away seamlessly when moving down to other sections.
 * - Instant live preview of both App UI Theme and Warm Light filter before saving; Cancel reverts immediately.
 * - Reset settings button with confirmation dialog (preserves books and reading progress).
 * - Hidden About / Disclaimer / Changelog sheet unlocked via 5 taps on the version footer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppSettingsScreen(
    savedStyle: GlobalReaderStyleEntity,
    savedAppSettings: AppSettingsState,
    hasNonDefaultSavedSettings: Boolean,
    totalBooksCount: Int,
    appVersionName: String,
    isScanning: Boolean,
    isScanningDevice: Boolean,
    isBackupBusy: Boolean,
    backupRestoreVersion: Int,
    updateState: AppUpdateUiState,
    onBack: () -> Unit,
    onSaveSettings: (GlobalReaderStyleEntity, AppSettingsState) -> Unit,
    onResetSettings: () -> Unit,
    onChangeFolder: () -> Unit,
    onPickBookFile: () -> Unit,
    onRescanFolder: () -> Unit,
    onScanEntireDevice: () -> Unit,
    onAutoAddBooksChange: (Boolean) -> Unit,
    onRevokeStoragePermission: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onPreviewWarmFilterChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSystemDark = isSystemInDarkTheme()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasFullStoragePermission by remember {
        mutableStateOf(hasFullStorageAccess(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasFullStoragePermission = hasFullStorageAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isScanningDevice) {
        hasFullStoragePermission = hasFullStorageAccess(context)
    }

    var draft by remember {
        mutableStateOf(SettingsDraft(savedStyle, savedAppSettings))
    }
    var expandedSpoilers by remember { mutableStateOf(emptySet<SettingsSpoiler>()) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showAboutModal by remember { mutableStateOf(false) }
    var showCustomColorDialog by remember { mutableStateOf(false) }

    // Hidden 5-tap version footer state
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapMs by remember { mutableLongStateOf(0L) }

    // Instant live preview of App UI Theme before tapping Save
    val previewUiPalette = remember(
        draft.appSettings.appUiTheme,
        draft.appSettings.customThemeColorArgb,
        draft.appSettings.applyCustomColorEverywhere,
        isSystemDark,
    ) {
        AppUiThemes.resolve(
            themeId = draft.appSettings.appUiTheme,
            systemDarkTheme = isSystemDark,
            customColorArgb = draft.appSettings.customThemeColorArgb,
            applyCustomEverywhere = draft.appSettings.applyCustomColorEverywhere,
        )
    }

    // Instant live preview of Warm Light filter before tapping Save
    LaunchedEffect(draft.style.warmFilterPercent) {
        onPreviewWarmFilterChange(draft.style.warmFilterPercent)
    }
    DisposableEffect(Unit) {
        onDispose {
            onPreviewWarmFilterChange(null)
        }
    }

    // Keep folder display path & auto-add state synced when changed outside the draft
    LaunchedEffect(
        savedAppSettings.primaryFolderDisplayPath,
        savedAppSettings.folderOnboardingCompleted,
        savedAppSettings.autoAddBooksOnLaunch,
    ) {
        draft = draft.copy(
            appSettings = draft.appSettings.copy(
                primaryFolderDisplayPath = savedAppSettings.primaryFolderDisplayPath,
                folderOnboardingCompleted = savedAppSettings.folderOnboardingCompleted,
                autoAddBooksOnLaunch = savedAppSettings.autoAddBooksOnLaunch,
            ),
        )
    }

    // Sync full draft immediately after a JSON backup restore completes
    LaunchedEffect(backupRestoreVersion) {
        if (backupRestoreVersion > 0) {
            draft = SettingsDraft(savedStyle, savedAppSettings)
        }
    }
    // Keep draft.style aligned whenever Room emits an externally updated style (e.g. backup restore)
    var lastObservedSavedStyle by remember { mutableStateOf(savedStyle) }
    LaunchedEffect(savedStyle) {
        if (savedStyle != lastObservedSavedStyle) {
            lastObservedSavedStyle = savedStyle
            draft = draft.copy(style = savedStyle)
        }
    }

    // Intercept Back press when any settings modal is open
    BackHandler(enabled = showCustomColorDialog || showResetDialog || showAboutModal) {
        when {
            showCustomColorDialog -> showCustomColorDialog = false
            showResetDialog -> showResetDialog = false
            showAboutModal -> showAboutModal = false
        }
    }

    fun toggleSpoiler(section: SettingsSpoiler) {
        expandedSpoilers = if (section in expandedSpoilers) {
            expandedSpoilers - section
        } else {
            expandedSpoilers + section
        }
    }

    val isDirty = remember(draft, savedStyle, savedAppSettings) {
        draft.hasUnsavedChanges(savedStyle, savedAppSettings)
    }

    val spinTransition = rememberInfiniteTransition(label = "settings_scan_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "settings_scan_angle",
    )

    val listState = rememberLazyListState()
    // Sticky preview card is item index 1; reading controls are item index 2; end sentinel is index 3.
    val isPreviewPinned by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 2 ||
                (listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset > 4)
        }
    }
    val previewElevation by animateDpAsState(
        targetValue = if (isPreviewPinned) 9.dp else 0.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "sticky_preview_elevation",
    )
    val listBottomPadding by animateDpAsState(
        targetValue = if (isDirty) 84.dp else 20.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "settings_list_bottom_padding",
    )

    CompositionLocalProvider(LocalReaderPalette provides previewUiPalette) {
        val palette = LocalReaderPalette.current
        val draftStyle = draft.style
        val draftApp = draft.appSettings

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.bg),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .statusBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onBack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronLeft,
                                contentDescription = appString(R.string.cd_close),
                                tint = palette.text,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Text(
                            text = appString(R.string.settings_title),
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 18.sp,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(palette.border),
                    )
                }

                // Scrollable Settings List with Sticky Preview scoped strictly to "Читання"
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(top = 12.dp, bottom = listBottomPadding),
                ) {
                    // Index 0: Reading Section Header
                    item(key = "header_reading") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                            SettingsSectionHeader(appString(R.string.settings_section_reader))
                        }
                    }

                    // Index 1: Sticky Fixed-Height 176dp Live Preview Card with soft gradient fade backdrop
                    stickyHeader(key = "sticky_preview") {
                        val previewPalette = remember(
                            draftStyle.themeId,
                            draftApp.appUiTheme,
                            draftApp.customThemeColorArgb,
                            draftApp.applyCustomColorEverywhere,
                        ) {
                            ReaderThemes.resolvePagePalette(
                                pageThemeId = draftStyle.themeId,
                                appUiThemeId = draftApp.appUiTheme,
                                customColorArgb = draftApp.customThemeColorArgb,
                                applyCustomEverywhere = draftApp.applyCustomColorEverywhere,
                            )
                        }
                        val previewFont = ReaderFonts.resolve(draftStyle.fontFamily)
                        val previewShape = RoundedCornerShape(14.dp)
                        val stickyBackdrop = remember(palette.bg) {
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to palette.bg,
                                    0.87f to palette.bg,
                                    0.93f to palette.bg.copy(alpha = 0.72f),
                                    0.97f to palette.bg.copy(alpha = 0.28f),
                                    1.00f to Color.Transparent,
                                ),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(stickyBackdrop)
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .shadow(
                                        elevation = previewElevation,
                                        shape = previewShape,
                                        ambientColor = palette.shelfShadow,
                                        spotColor = palette.shelfShadow,
                                    )
                                    .clip(previewShape)
                                    .clipToBounds()
                                    .background(previewPalette.bg)
                                    .border(1.dp, previewPalette.border, previewShape)
                                    .padding(
                                        horizontal = draftStyle.sideMarginDp.coerceIn(12, 36).dp,
                                        vertical = 14.dp,
                                    ),
                            ) {
                                val previewSize = draftStyle.fontSizeSp.coerceIn(11, 32)
                                Text(
                                    text = appString(R.string.settings_preview_heading),
                                    color = previewPalette.text,
                                    fontFamily = previewFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = (previewSize + 2).coerceAtMost(34).sp,
                                    lineHeight = ((previewSize + 2).coerceAtMost(34) * 1.28f).sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = appString(R.string.settings_preview_text),
                                    color = previewPalette.text,
                                    fontFamily = previewFont,
                                    fontSize = previewSize.sp,
                                    lineHeight = (previewSize * draftStyle.lineHeightMultiplier).sp,
                                    textAlign = TextAlign.Justify,
                                    style = TextStyle(
                                        textIndent = TextIndent(firstLine = (previewSize * 1.2f).sp),
                                    ),
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                    }

                    // Index 2: Reading Appearance Controls Card
                    item(key = "reading_controls") {
                        Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                            SettingsCard {
                                ReaderAppearanceControls(
                                    style = draftStyle,
                                    onSelectTheme = { id ->
                                        draft = draft.copy(style = draftStyle.copy(themeId = id))
                                    },
                                    onSetWarmFilter = { pct ->
                                        draft = draft.copy(style = draftStyle.copy(warmFilterPercent = pct))
                                    },
                                    onSelectFontFamily = { ff ->
                                        draft = draft.copy(style = draftStyle.copy(fontFamily = ff))
                                    },
                                    onSetFontSize = { sp ->
                                        draft = draft.copy(style = draftStyle.copy(fontSizeSp = sp))
                                    },
                                    onSetLineHeight = { lh ->
                                        draft = draft.copy(style = draftStyle.copy(lineHeightMultiplier = lh))
                                    },
                                    onSetSideMargin = { m ->
                                        draft = draft.copy(style = draftStyle.copy(sideMarginDp = m))
                                    },
                                )
                            }
                        }
                    }

                    // Index 3: Sentinel sticky header that smoothly pushes the Block 1 preview off before Block 2
                    stickyHeader(key = "reading_section_end") {
                        Spacer(modifier = Modifier.height(1.dp))
                    }

                    // =============================================================
                    // SECTION 1 — BLOCK 2: ГОРТАННЯ ТА КЕРУВАННЯ (DYNAMIC SUMMARY)
                    // =============================================================
                    item(key = "spoiler_controls") {
                        val tapLabel = appString(R.string.settings_ctrl_summary_tap)
                        val swipeLabel = appString(R.string.settings_ctrl_summary_swipe)
                        val volumeLabel = appString(R.string.settings_ctrl_summary_volume)
                        val offLabel = appString(R.string.settings_ctrl_summary_off)
                        val controlsSummary = remember(
                            draftApp.tapToTurnEnabled,
                            draftApp.swipeToTurnEnabled,
                            draftApp.volumeButtonsTurnPage,
                            tapLabel,
                            swipeLabel,
                            volumeLabel,
                            offLabel,
                        ) {
                            val active = buildList {
                                if (draftApp.tapToTurnEnabled) add(tapLabel)
                                if (draftApp.swipeToTurnEnabled) add(swipeLabel)
                                if (draftApp.volumeButtonsTurnPage) add(volumeLabel)
                            }
                            if (active.isEmpty()) {
                                offLabel
                            } else {
                                active.joinToString(", ").replaceFirstChar { it.uppercase() }
                            }
                        }

                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_controls),
                                summary = controlsSummary,
                                expanded = SettingsSpoiler.CONTROLS in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.CONTROLS) },
                            ) {
                                SettingsSwitchRow(
                                    title = appString(R.string.settings_ctrl_volume),
                                    subtitle = appString(R.string.settings_ctrl_volume_desc),
                                    checked = draftApp.volumeButtonsTurnPage,
                                    onCheckedChange = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(volumeButtonsTurnPage = it),
                                        )
                                    },
                                )
                                ThinDivider()
                                SettingsSwitchRow(
                                    title = appString(R.string.settings_ctrl_tap),
                                    subtitle = null,
                                    checked = draftApp.tapToTurnEnabled,
                                    onCheckedChange = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(tapToTurnEnabled = it),
                                        )
                                    },
                                )
                                ThinDivider()
                                SettingsSwitchRow(
                                    title = appString(R.string.settings_ctrl_swipe),
                                    subtitle = null,
                                    checked = draftApp.swipeToTurnEnabled,
                                    onCheckedChange = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(swipeToTurnEnabled = it),
                                        )
                                    },
                                )
                                ThinDivider()
                                SettingsSwitchRow(
                                    title = appString(R.string.settings_ctrl_invert),
                                    subtitle = appString(R.string.settings_ctrl_invert_desc),
                                    checked = draftApp.invertTapZones,
                                    onCheckedChange = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(invertTapZones = it),
                                        )
                                    },
                                )
                                ThinDivider()
                                SettingsSwitchRow(
                                    title = appString(R.string.settings_ctrl_progress_slider),
                                    subtitle = appString(R.string.settings_ctrl_progress_slider_desc),
                                    checked = draftApp.showReaderProgressSlider,
                                    onCheckedChange = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(showReaderProgressSlider = it),
                                        )
                                    },
                                )
                                ThinDivider()
                                TapDeadZoneControl(
                                    deadZonePercent = draftApp.tapDeadZonePercent,
                                    onDeadZoneChange = { pct ->
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(tapDeadZonePercent = pct),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // =============================================================
                    // SECTION 2 HEADER: ІНТЕРФЕЙС (INTERFACE)
                    // =============================================================
                    item(key = "header_interface") {
                        Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
                            SettingsSectionHeader(appString(R.string.settings_section_interface))
                        }
                    }

                    // =============================================================
                    // INTERFACE 1: ТЕМА ЗАСТОСУНКУ (6 THEMES IN 3x2 GRID — LIVE PREVIEW)
                    // =============================================================
                    item(key = "spoiler_app_ui_theme") {
                        val activeUiThemeName = appString(uiThemeLabelRes(draftApp.appUiTheme))
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_app_ui_theme),
                                summary = activeUiThemeName,
                                expanded = SettingsSpoiler.APP_UI_THEME in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.APP_UI_THEME) },
                            ) {
                                val rows = remember { AppUiThemes.allIds.chunked(3) }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rows.forEach { rowIds ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            rowIds.forEach { themeId ->
                                                val preview = remember(themeId, isSystemDark) {
                                                    AppUiThemes.resolve(themeId, isSystemDark)
                                                }
                                                val selected = draftApp.appUiTheme == themeId
                                                AppUiThemeSwatchCard(
                                                    themeId = themeId,
                                                    label = appString(uiThemeLabelRes(themeId)),
                                                    previewPalette = preview,
                                                    selected = selected,
                                                    onClick = {
                                                        draft = draft.copy(
                                                            appSettings = draftApp.copy(appUiTheme = themeId),
                                                        )
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }

                                    // Custom Color Picker trigger alongside the 6 theme presets
                                    val isCustomSelected = draftApp.appUiTheme == AppUiThemes.CUSTOM_ID
                                    val customButtonShape = RoundedCornerShape(14.dp)
                                    val customSwatchColor = Color(draftApp.customThemeColorArgb or 0xFF000000.toInt())
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(customButtonShape)
                                            .background(if (isCustomSelected) palette.accentSoft else palette.bg)
                                            .border(
                                                width = if (isCustomSelected) 1.5.dp else 1.dp,
                                                color = if (isCustomSelected) palette.accent else palette.border,
                                                shape = customButtonShape,
                                            )
                                            .clickable { showCustomColorDialog = true }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Palette,
                                                contentDescription = null,
                                                tint = if (isCustomSelected) palette.accent else palette.muted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = appString(R.string.ui_theme_custom),
                                                color = if (isCustomSelected) palette.accent else palette.text,
                                                fontFamily = ReaderFonts.Sans,
                                                fontWeight = if (isCustomSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                fontSize = 12.5.sp,
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(customSwatchColor)
                                                    .border(1.dp, palette.border, CircleShape),
                                            )
                                            if (isCustomSelected) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = null,
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =============================================================
                    // INTERFACE 2: ВИГЛЯД БІБЛІОТЕКИ (ПОЛИЦІ / СПИСОК)
                    // =============================================================
                    item(key = "spoiler_library_ui") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_library_ui),
                                summary = if (draftApp.libraryViewMode == LibraryViewMode.BOOKSHELF) {
                                    appString(R.string.settings_view_bookshelf)
                                } else {
                                    appString(R.string.settings_view_list)
                                },
                                expanded = SettingsSpoiler.LIBRARY_UI in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.LIBRARY_UI) },
                            ) {
                                SegmentedTwoChoice(
                                    leftLabel = appString(R.string.settings_view_bookshelf),
                                    rightLabel = appString(R.string.settings_view_list),
                                    leftSelected = draftApp.libraryViewMode == LibraryViewMode.BOOKSHELF,
                                    leftIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.GridView,
                                            contentDescription = null,
                                            tint = if (draftApp.libraryViewMode == LibraryViewMode.BOOKSHELF) {
                                                palette.accent
                                            } else {
                                                palette.muted
                                            },
                                            modifier = Modifier.size(15.dp),
                                        )
                                    },
                                    rightIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                            contentDescription = null,
                                            tint = if (draftApp.libraryViewMode == LibraryViewMode.LIST) {
                                                palette.accent
                                            } else {
                                                palette.muted
                                            },
                                            modifier = Modifier.size(15.dp),
                                        )
                                    },
                                    onSelectLeft = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(libraryViewMode = LibraryViewMode.BOOKSHELF),
                                        )
                                    },
                                    onSelectRight = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(libraryViewMode = LibraryViewMode.LIST),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // =============================================================
                    // INTERFACE 3: ПАПКА З КНИГАМИ + СКАНУВАТИ ВЕСЬ ПРИСТРІЙ
                    // =============================================================
                    item(key = "spoiler_directory") {
                        val rootStorageLabel = appString(R.string.settings_dir_internal_root)
                        val fullFolderPath = draftApp.primaryFolderDisplayPath?.let { raw ->
                            BookFileInfoResolver.formatRelativeFolderPath(
                                rawPathOrUri = raw,
                                rootFallbackLabel = rootStorageLabel,
                            )
                        }
                        val shortFolderPath = draftApp.primaryFolderDisplayPath?.let { raw ->
                            BookFileInfoResolver.formatShortFolderPath(
                                rawPathOrUri = raw,
                                maxSegments = 2,
                                rootFallbackLabel = rootStorageLabel,
                            )
                        }
                        val canRefresh = !isScanning && !isScanningDevice &&
                            (fullFolderPath != null || hasFullStoragePermission)
                        val dirButtonShape = RoundedCornerShape(12.dp)

                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_directory),
                                summary = shortFolderPath ?: appString(R.string.settings_dir_not_selected),
                                expanded = SettingsSpoiler.DIRECTORY in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.DIRECTORY) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(dirButtonShape)
                                        .background(palette.bg)
                                        .border(1.dp, palette.border, dirButtonShape)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FolderOpen,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = fullFolderPath
                                                ?: appString(R.string.settings_dir_not_selected),
                                            color = if (fullFolderPath != null) palette.text else palette.muted,
                                            fontFamily = ReaderFonts.Sans,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (totalBooksCount > 0 || fullFolderPath != null) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = appPlural(R.plurals.books_found_count, totalBooksCount),
                                                color = palette.muted,
                                                fontFamily = ReaderFonts.Sans,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(dirButtonShape)
                                            .background(palette.accentSoft)
                                            .border(
                                                1.dp,
                                                palette.accent.copy(alpha = 0.4f),
                                                dirButtonShape,
                                            )
                                            .clickable(
                                                enabled = !isScanning && !isScanningDevice,
                                                onClick = onChangeFolder,
                                            )
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (fullFolderPath != null) {
                                                appString(R.string.settings_dir_change)
                                            } else {
                                                appString(R.string.settings_dir_choose)
                                            },
                                            color = palette.accent,
                                            fontFamily = ReaderFonts.Sans,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(dirButtonShape)
                                            .background(palette.surfaceElevated)
                                            .border(1.dp, palette.border, dirButtonShape)
                                            .clickable(
                                                enabled = canRefresh,
                                                onClick = onRescanFolder,
                                            )
                                            .padding(vertical = 10.dp, horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(
                                            6.dp,
                                            Alignment.CenterHorizontally,
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Sync,
                                            contentDescription = null,
                                            tint = if (canRefresh || isScanning) palette.text else palette.muted,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .rotate(if (isScanning) spinAngle else 0f),
                                        )
                                        Text(
                                            text = if (isScanning) {
                                                appString(R.string.settings_dir_scanning)
                                            } else {
                                                appString(R.string.settings_dir_rescan)
                                            },
                                            color = if (canRefresh || isScanning) palette.text else palette.muted,
                                            fontFamily = ReaderFonts.Sans,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Clean "Add file" button for manual single-book import
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(dirButtonShape)
                                        .background(palette.bg)
                                        .border(1.dp, palette.border, dirButtonShape)
                                        .clickable(
                                            enabled = !isScanning && !isScanningDevice,
                                            onClick = onPickBookFile,
                                        )
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = appString(R.string.settings_dir_add_file),
                                        color = palette.text,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Full-width button: Scan entire device
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(dirButtonShape)
                                        .background(palette.bg)
                                        .border(1.dp, palette.border, dirButtonShape)
                                        .clickable(
                                            enabled = !isScanning && !isScanningDevice,
                                            onClick = onScanEntireDevice,
                                        )
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (isScanningDevice) Icons.Outlined.Sync else Icons.Outlined.Storage,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .rotate(if (isScanningDevice) spinAngle else 0f),
                                    )
                                    Text(
                                        text = if (isScanningDevice) {
                                            appString(R.string.settings_dir_scanning_device)
                                        } else {
                                            appString(R.string.settings_dir_scan_device)
                                        },
                                        color = palette.text,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                // Full-storage permission controls (visible ONLY when MANAGE_EXTERNAL_STORAGE is granted)
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = hasFullStoragePermission,
                                    enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) +
                                        fadeIn(tween(200, easing = FastOutSlowInEasing)),
                                    exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) +
                                        fadeOut(tween(160, easing = FastOutSlowInEasing)),
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        ThinDivider()
                                        Spacer(modifier = Modifier.height(4.dp))

                                        SettingsSwitchRow(
                                            title = appString(R.string.settings_dir_auto_add),
                                            subtitle = null,
                                            checked = savedAppSettings.autoAddBooksOnLaunch,
                                            onCheckedChange = onAutoAddBooksChange,
                                        )

                                        Spacer(modifier = Modifier.height(8.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(dirButtonShape)
                                                .background(palette.bg)
                                                .border(1.dp, palette.border, dirButtonShape)
                                                .clickable(onClick = onRevokeStoragePermission)
                                                .padding(vertical = 10.dp, horizontal = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(
                                                8.dp,
                                                Alignment.CenterHorizontally,
                                            ),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.RemoveCircleOutline,
                                                contentDescription = null,
                                                tint = palette.muted,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = appString(R.string.settings_dir_revoke_permission),
                                                color = palette.muted,
                                                fontFamily = ReaderFonts.Sans,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =============================================================
                    // SPOILER 5: МОВА ЗАСТОСУНКУ
                    // =============================================================
                    item(key = "spoiler_language") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_language),
                                summary = if (draftApp.appLanguage == AppPreferences.LANG_EN) {
                                    appString(R.string.settings_lang_en)
                                } else {
                                    appString(R.string.settings_lang_uk)
                                },
                                expanded = SettingsSpoiler.LANGUAGE in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.LANGUAGE) },
                            ) {
                                SegmentedTwoChoice(
                                    leftLabel = appString(R.string.settings_lang_uk),
                                    rightLabel = appString(R.string.settings_lang_en),
                                    leftSelected = draftApp.appLanguage != AppPreferences.LANG_EN,
                                    leftIcon = null,
                                    rightIcon = null,
                                    onSelectLeft = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(appLanguage = AppPreferences.LANG_UK),
                                        )
                                    },
                                    onSelectRight = {
                                        draft = draft.copy(
                                            appSettings = draftApp.copy(appLanguage = AppPreferences.LANG_EN),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // =============================================================
                    // SPOILER 6: ПОВОРОТ ЕКРАНА
                    // =============================================================
                    item(key = "spoiler_orientation") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_orientation),
                                summary = if (draftStyle.isLandscape) {
                                    appString(R.string.settings_orientation_landscape)
                                } else {
                                    appString(R.string.settings_orientation_portrait)
                                },
                                expanded = SettingsSpoiler.ORIENTATION in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.ORIENTATION) },
                            ) {
                                SegmentedTwoChoice(
                                    leftLabel = appString(R.string.settings_orientation_portrait),
                                    rightLabel = appString(R.string.settings_orientation_landscape),
                                    leftSelected = !draftStyle.isLandscape,
                                    leftIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Smartphone,
                                            contentDescription = null,
                                            tint = if (!draftStyle.isLandscape) palette.accent else palette.muted,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    },
                                    rightIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Smartphone,
                                            contentDescription = null,
                                            tint = if (draftStyle.isLandscape) palette.accent else palette.muted,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .rotate(90f),
                                        )
                                    },
                                    onSelectLeft = {
                                        draft = draft.copy(style = draftStyle.copy(isLandscape = false))
                                    },
                                    onSelectRight = {
                                        draft = draft.copy(style = draftStyle.copy(isLandscape = true))
                                    },
                                )
                            }
                        }
                    }

                    // =============================================================
                    // SPOILER 7: РЕЗЕРВНЕ КОПІЮВАННЯ (JSON BACKUP & RESTORE)
                    // =============================================================
                    item(key = "spoiler_backup") {
                        val backupButtonShape = RoundedCornerShape(12.dp)
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            CollapsibleSpoilerCard(
                                title = appString(R.string.settings_section_backup),
                                summary = appString(R.string.settings_backup_summary),
                                expanded = SettingsSpoiler.BACKUP in expandedSpoilers,
                                onToggle = { toggleSpoiler(SettingsSpoiler.BACKUP) },
                            ) {
                                Text(
                                    text = appString(R.string.settings_backup_desc),
                                    color = palette.muted,
                                    fontFamily = ReaderFonts.Sans,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.5.sp,
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(backupButtonShape)
                                        .background(palette.accentSoft)
                                        .border(
                                            width = 1.dp,
                                            color = palette.accent.copy(alpha = 0.4f),
                                            shape = backupButtonShape,
                                        )
                                        .clickable(enabled = !isBackupBusy, onClick = onExportBackup)
                                        .padding(vertical = 11.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.UploadFile,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = appString(R.string.settings_backup_export),
                                        color = palette.accent,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(backupButtonShape)
                                        .background(palette.bg)
                                        .border(1.dp, palette.border, backupButtonShape)
                                        .clickable(enabled = !isBackupBusy, onClick = onImportBackup)
                                        .padding(vertical = 11.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = null,
                                        tint = palette.text,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = appString(R.string.settings_backup_import),
                                        color = palette.text,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // =============================================================
                    // CONDITIONAL OUTLINED RESET TO DEFAULT SETTINGS BUTTON
                    // =============================================================
                    item(key = "reset_settings") {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = hasNonDefaultSavedSettings,
                            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) +
                                fadeIn(tween(200, easing = FastOutSlowInEasing)),
                            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) +
                                fadeOut(tween(160, easing = FastOutSlowInEasing)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                OutlinedButton(
                                    onClick = { showResetDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.25.dp, palette.accent),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = palette.accent,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.RestartAlt,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Text(
                                        text = appString(R.string.settings_reset_button),
                                        color = palette.accent,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }

                    // =============================================================
                    // APP UPDATE STATUS BUTTON (GITHUB OTA SELF-UPDATE)
                    // =============================================================
                    item(key = "app_update_status") {
                        val hasUpdate = updateState.status == UpdateCheckStatus.UPDATE_AVAILABLE
                        val isChecking = updateState.status == UpdateCheckStatus.CHECKING
                        val updateButtonShape = RoundedCornerShape(14.dp)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(updateButtonShape)
                                    .background(if (hasUpdate) palette.accent else palette.surface)
                                    .border(
                                        width = 1.dp,
                                        color = if (hasUpdate) palette.accent else palette.border,
                                        shape = updateButtonShape,
                                    )
                                    .clickable(enabled = !isChecking) {
                                        if (hasUpdate) onOpenUpdateDialog() else onCheckForUpdates()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            ) {
                                Icon(
                                    imageVector = if (isChecking) Icons.Outlined.Sync else Icons.Outlined.SystemUpdateAlt,
                                    contentDescription = null,
                                    tint = if (hasUpdate) palette.fabContent else palette.muted,
                                    modifier = Modifier
                                        .size(17.dp)
                                        .rotate(if (isChecking) spinAngle else 0f),
                                )
                                Text(
                                    text = when {
                                        hasUpdate -> appString(R.string.settings_update_available)
                                        isChecking -> appString(R.string.settings_update_checking)
                                        else -> appString(R.string.settings_update_latest)
                                    },
                                    color = if (hasUpdate) palette.fabContent else palette.text,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = if (hasUpdate) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // =============================================================
                    // VERSION FOOTER (5 TAPS UNLOCKS HIDDEN ABOUT / DISCLAIMER / CHANGELOG)
                    // =============================================================
                    item(key = "version_footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = appString(R.string.settings_footer_version_fmt, appVersionName),
                                color = palette.muted,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        val now = System.currentTimeMillis()
                                        val nextCount = if (now - lastVersionTapMs <= 1_500L) {
                                            versionTapCount + 1
                                        } else {
                                            1
                                        }
                                        lastVersionTapMs = now
                                        if (nextCount >= 5) {
                                            versionTapCount = 0
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            showAboutModal = true
                                        } else {
                                            versionTapCount = nextCount
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // =====================================================================
            // FLOATING SAVE / CANCEL BUBBLE CAPSULE (APPEARS ONLY WHEN DIRTY)
            // =====================================================================
            AnimatedVisibility(
                visible = isDirty,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 400f),
                ) { it } + fadeIn(tween(200, easing = FastOutSlowInEasing)),
                exit = slideOutVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                ) { it } + fadeOut(tween(160)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                val floatingBarShape = RoundedCornerShape(16.dp)
                val floatingButtonShape = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 12.dp,
                            shape = floatingBarShape,
                            ambientColor = palette.shelfShadow,
                            spotColor = palette.shelfShadow,
                        )
                        .clip(floatingBarShape)
                        .background(palette.surface)
                        .border(1.dp, palette.border, floatingBarShape)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Secondary action: Скасувати / Cancel
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(floatingButtonShape)
                            .background(palette.bg)
                            .border(1.dp, palette.border, floatingButtonShape)
                            .clickable {
                                draft = draft.revertedTo(savedStyle, savedAppSettings)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appString(R.string.settings_cancel),
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                        )
                    }

                    // Primary accent action: Зберегти / Save
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(floatingButtonShape)
                            .background(palette.accent)
                            .clickable {
                                onSaveSettings(draft.style, draft.appSettings)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appString(R.string.settings_save),
                            color = palette.fabContent,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            // =====================================================================
            // RESET CONFIRMATION DIALOG
            // =====================================================================
            AnimatedVisibility(
                visible = showResetDialog,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                ResetSettingsConfirmationDialog(
                    onDismiss = { showResetDialog = false },
                    onConfirmReset = {
                        showResetDialog = false
                        draft = SettingsDraft(
                            style = GlobalReaderStyleEntity(),
                            appSettings = AppSettingsState(
                                primaryFolderDisplayPath = savedAppSettings.primaryFolderDisplayPath,
                                folderOnboardingCompleted = savedAppSettings.folderOnboardingCompleted,
                                autoAddBooksOnLaunch = savedAppSettings.autoAddBooksOnLaunch,
                            ),
                        )
                        onResetSettings()
                    },
                )
            }

            // =====================================================================
            // CUSTOM COLOR PICKER DIALOG (HSV WHEEL + BRIGHTNESS + APPLY EVERYWHERE)
            // =====================================================================
            AnimatedVisibility(
                visible = showCustomColorDialog,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                CustomColorPickerDialog(
                    initialColorArgb = draftApp.customThemeColorArgb,
                    initialApplyEverywhere = draftApp.applyCustomColorEverywhere,
                    onDismiss = { showCustomColorDialog = false },
                    onApply = { colorArgb, applyEverywhere ->
                        showCustomColorDialog = false
                        draft = draft.copy(
                            appSettings = draftApp.copy(
                                appUiTheme = AppUiThemes.CUSTOM_ID,
                                customThemeColorArgb = colorArgb,
                                applyCustomColorEverywhere = applyEverywhere,
                            ),
                        )
                    },
                )
            }

            // =====================================================================
            // HIDDEN ABOUT / DISCLAIMER / CHANGELOG MODAL (5 TAPS ON VERSION)
            // =====================================================================
            AnimatedVisibility(
                visible = showAboutModal,
                enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(160, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                AppAboutModalSheet(
                    appVersionName = appVersionName,
                    onDismiss = { showAboutModal = false },
                )
            }
        }
    }
}

@Composable
private fun ResetSettingsConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirmReset: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(12.dp, shape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(shape)
                .background(palette.surface)
                .border(1.dp, palette.border, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = appString(R.string.settings_reset_dialog_title),
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = appString(R.string.settings_reset_dialog_body),
                color = palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(20.dp))

            val resetButtonShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(resetButtonShape)
                        .background(palette.bg)
                        .border(1.dp, palette.border, resetButtonShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.settings_cancel),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(resetButtonShape)
                        .background(palette.accent)
                        .clickable(onClick = onConfirmReset),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.settings_reset_confirm),
                        color = palette.fabContent,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppAboutModalSheet(
    appVersionName: String,
    onDismiss: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    // About expanded by default; Disclaimer & Changelog collapsed by default
    var expandedSections by remember {
        mutableStateOf(setOf(AboutModalSection.ABOUT))
    }

    fun toggleSection(section: AboutModalSection) {
        expandedSections = if (section in expandedSections) {
            expandedSections - section
        } else {
            expandedSections + section
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlay)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .clip(shape)
                .background(palette.bg)
                .border(1.dp, palette.border, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding(),
        ) {
            // Sheet Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appString(R.string.about_modal_title),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = appString(R.string.settings_version_fmt, appVersionName),
                        color = palette.muted,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 12.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surfaceElevated)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = appString(R.string.cd_close),
                        tint = palette.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            ThinDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. About (expanded by default) + Author Links
                CollapsibleSpoilerCard(
                    title = appString(R.string.about_section_about),
                    summary = null,
                    expanded = AboutModalSection.ABOUT in expandedSections,
                    onToggle = { toggleSection(AboutModalSection.ABOUT) },
                ) {
                    val uriHandler = LocalUriHandler.current
                    Text(
                        text = appString(R.string.about_section_about_body),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    ThinDivider()
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    try {
                                        uriHandler.openUri("https://www.linkedin.com/in/overchuk")
                                    } catch (_: Exception) {
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_linkedin),
                                contentDescription = "LinkedIn",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "LinkedIn",
                                color = palette.accent,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            )
                        }

                        Text(
                            text = "•",
                            color = palette.muted,
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 13.sp,
                        )

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    try {
                                        uriHandler.openUri("https://github.com/chuuuk")
                                    } catch (_: Exception) {
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_github),
                                contentDescription = "GitHub",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "GitHub",
                                color = palette.accent,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }

                // 2. Disclaimer (collapsed by default)
                CollapsibleSpoilerCard(
                    title = appString(R.string.about_section_disclaimer),
                    summary = null,
                    expanded = AboutModalSection.DISCLAIMER in expandedSections,
                    onToggle = { toggleSection(AboutModalSection.DISCLAIMER) },
                ) {
                    Text(
                        text = appString(R.string.about_section_disclaimer_body),
                        color = palette.text,
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                    )
                }

                // 3. What's new / Changelog (collapsed by default)
                CollapsibleSpoilerCard(
                    title = appString(R.string.settings_section_changelog),
                    summary = appString(R.string.settings_version_fmt, appVersionName),
                    expanded = AboutModalSection.CHANGELOG in expandedSections,
                    onToggle = { toggleSection(AboutModalSection.CHANGELOG) },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChangelogVersionCard(
                            title = appString(R.string.changelog_v102_title),
                            body = appString(R.string.changelog_v102_items),
                            isLatest = true,
                        )
                        ChangelogVersionCard(
                            title = appString(R.string.changelog_v101_title),
                            body = appString(R.string.changelog_v101_items),
                            isLatest = false,
                        )
                        ChangelogVersionCard(
                            title = appString(R.string.changelog_v100_public_title),
                            body = appString(R.string.changelog_v100_public_items),
                            isLatest = false,
                        )
                    }
                }
            }
        }
    }
}

private fun hasFullStorageAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }
}

private fun uiThemeLabelRes(themeId: String): Int = when (themeId) {
    AppUiThemes.SYSTEM_ID -> R.string.ui_theme_system
    AppUiThemes.LAVENDER_ID -> R.string.ui_theme_lavender
    AppUiThemes.SKY_BLUE_ID -> R.string.ui_theme_sky_blue
    AppUiThemes.BLUE_ID -> R.string.ui_theme_blue
    AppUiThemes.BURGUNDY_ID -> R.string.ui_theme_burgundy
    AppUiThemes.CUSTOM_ID -> R.string.ui_theme_custom
    else -> R.string.ui_theme_cream
}

@Composable
private fun TapDeadZoneControl(
    deadZonePercent: Int,
    onDeadZoneChange: (Int) -> Unit,
) {
    val palette = LocalReaderPalette.current
    val clampedPercent = deadZonePercent.coerceIn(
        AppPreferences.MIN_TAP_DEAD_ZONE_PERCENT,
        AppPreferences.MAX_TAP_DEAD_ZONE_PERCENT,
    )
    val animatedFraction by animateFloatAsState(
        targetValue = clampedPercent / 100f,
        animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
        label = "dead_zone_preview_fraction",
    )
    val previewShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = appString(R.string.settings_ctrl_dead_zone),
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            )
            Text(
                text = "$clampedPercent%",
                color = palette.accent,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live screen-width gradient preview showing symmetrical left/right dead zones
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(previewShape)
                .background(palette.bg)
                .border(1.dp, palette.border, previewShape),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Subtle miniature book text skeleton lines in the middle
                val lineColor = palette.muted.copy(alpha = 0.16f)
                val lineInset = w * 0.16f
                val lineH = 3.dp.toPx()
                val lineCorner = CornerRadius(lineH / 2f, lineH / 2f)
                val lineYs = listOf(h * 0.28f, h * 0.48f, h * 0.68f)
                val lineWidths = listOf(w * 0.68f, w * 0.62f, w * 0.48f)
                lineYs.forEachIndexed { idx, ly ->
                    drawRoundRect(
                        color = lineColor,
                        topLeft = Offset(lineInset, ly),
                        size = Size(lineWidths[idx], lineH),
                        cornerRadius = lineCorner,
                    )
                }

                // Symmetrical left & right gradient bands fading inward from accent to transparent
                val bandWidth = (w * animatedFraction).coerceAtLeast(0f)
                if (bandWidth > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                palette.accent.copy(alpha = 0.56f),
                                palette.accent.copy(alpha = 0.22f),
                                Color.Transparent,
                            ),
                            startX = 0f,
                            endX = bandWidth,
                        ),
                        topLeft = Offset(0f, 0f),
                        size = Size(bandWidth, h),
                    )
                    drawLine(
                        color = palette.accent.copy(alpha = 0.45f),
                        start = Offset(bandWidth, 0f),
                        end = Offset(bandWidth, h),
                        strokeWidth = 1.dp.toPx(),
                    )

                    val rightStart = w - bandWidth
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                palette.accent.copy(alpha = 0.22f),
                                palette.accent.copy(alpha = 0.56f),
                            ),
                            startX = rightStart,
                            endX = w,
                        ),
                        topLeft = Offset(rightStart, 0f),
                        size = Size(bandWidth, h),
                    )
                    drawLine(
                        color = palette.accent.copy(alpha = 0.45f),
                        start = Offset(rightStart, 0f),
                        end = Offset(rightStart, h),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Sleek continuous 0%..40% slider
        DeadZoneSlider(
            percent = clampedPercent,
            onPercentChange = onDeadZoneChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
        )
    }
}

@Composable
private fun DeadZoneSlider(
    percent: Int,
    onPercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalReaderPalette.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    val minVal = AppPreferences.MIN_TAP_DEAD_ZONE_PERCENT
    val maxVal = AppPreferences.MAX_TAP_DEAD_ZONE_PERCENT

    fun updateForX(x: Float) {
        val frac = (x / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val raw = (minVal + frac * (maxVal - minVal)).roundToInt().coerceIn(minVal, maxVal)
        onPercentChange(raw)
    }

    val fraction = ((percent - minVal).toFloat() / (maxVal - minVal).toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset -> updateForX(offset.x) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> updateForX(offset.x) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateForX(change.position.x)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
        ) {
            val trackHeight = 4.dp.toPx()
            val thumbRadius = 8.dp.toPx()
            val centerY = size.height / 2f
            val usableWidth = (size.width - thumbRadius * 2).coerceAtLeast(1f)
            val thumbX = thumbRadius + usableWidth * fraction
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            drawRoundRect(
                color = palette.surfaceElevated,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = palette.border,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawRoundRect(
                color = palette.accent,
                topLeft = Offset(thumbRadius, centerY - trackHeight / 2f),
                size = Size((thumbX - thumbRadius).coerceAtLeast(0f), trackHeight),
                cornerRadius = corner,
            )

            drawCircle(
                color = palette.accent,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = palette.surface,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollapsibleSpoilerCard(
    title: String,
    summary: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(14.dp)
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "settings_spoiler_chevron",
    )

    // Automatically scroll expanded spoiler smoothly into view after expansion completes
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(270)
            bringIntoViewRequester.bringIntoView()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            ) {
                Text(
                    text = title,
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        color = lerp(palette.muted, palette.text, 0.28f),
                        fontFamily = ReaderFonts.Sans,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = if (expanded) palette.accent else palette.muted,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(260, easing = FastOutSlowInEasing)) +
                fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = shrinkVertically(tween(220, easing = FastOutSlowInEasing)) +
                fadeOut(tween(160, easing = FastOutSlowInEasing)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
            ) {
                ThinDivider()
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun AppUiThemeSwatchCard(
    themeId: String,
    label: String,
    previewPalette: ua.knyhochyt.reader.ui.theme.ReaderThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activePalette = LocalReaderPalette.current
    val shape = RoundedCornerShape(14.dp)

    if (themeId == AppUiThemes.SYSTEM_ID) {
        // Distinct half-white / half-black diagonal split preview on top + clean solid label strip below
        Column(
            modifier = modifier
                .clip(shape)
                .background(activePalette.surface)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) activePalette.accent else activePalette.border,
                    shape = shape,
                )
                .clickable(onClick = onClick),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRect(color = Color(0xFFFFFFFF))
                    val darkTriangle = Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                    drawPath(path = darkTriangle, color = Color(0xFF000000))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1A1A)),
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(activePalette.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = activePalette.fabContent,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(14.dp))
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(activePalette.border),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(activePalette.surface)
                    .padding(horizontal = 5.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = activePalette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(previewPalette.bg)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) activePalette.accent else activePalette.border,
                shape = shape,
            )
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(previewPalette.surface)
                .padding(horizontal = 7.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(previewPalette.accent),
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = previewPalette.text,
                    modifier = Modifier.size(12.dp),
                )
            } else {
                Spacer(modifier = Modifier.size(12.dp))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 5.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = previewPalette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChangelogVersionCard(
    title: String,
    body: String,
    isLatest: Boolean,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isLatest) palette.bg else palette.surfaceElevated)
            .border(
                width = 1.dp,
                color = if (isLatest) palette.accent.copy(alpha = 0.45f) else palette.border,
                shape = shape,
            )
            .padding(12.dp),
    ) {
        Text(
            text = title,
            color = if (isLatest) palette.accent else palette.text,
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = body,
            color = palette.text,
            fontFamily = ReaderFonts.Sans,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    val palette = LocalReaderPalette.current
    Text(
        text = text.uppercase(),
        color = palette.accent,
        fontFamily = ReaderFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun SettingsCard(
    content: @Composable () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.border, shape)
            .padding(14.dp),
    ) {
        content()
    }
}

@Composable
private fun ThinDivider() {
    val palette = LocalReaderPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.border),
    )
}

@Composable
private fun SegmentedTwoChoice(
    leftLabel: String,
    rightLabel: String,
    leftSelected: Boolean,
    leftIcon: (@Composable () -> Unit)?,
    rightIcon: (@Composable () -> Unit)?,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.bg)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(9.dp))
                .background(if (leftSelected) palette.accentSoft else palette.bg)
                .clickable(onClick = onSelectLeft)
                .padding(vertical = 8.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            leftIcon?.invoke()
            Text(
                text = leftLabel,
                color = if (leftSelected) palette.accent else palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(9.dp))
                .background(if (!leftSelected) palette.accentSoft else palette.bg)
                .clickable(onClick = onSelectRight)
                .padding(vertical = 8.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            rightIcon?.invoke()
            Text(
                text = rightLabel,
                color = if (!leftSelected) palette.accent else palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalReaderPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = palette.muted,
                    fontFamily = ReaderFonts.Sans,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                )
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.fabContent,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.muted,
                uncheckedTrackColor = palette.surfaceElevated,
                uncheckedBorderColor = palette.border,
            ),
        )
    }
}

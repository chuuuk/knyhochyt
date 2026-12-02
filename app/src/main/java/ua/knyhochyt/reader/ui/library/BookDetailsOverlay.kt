package ua.knyhochyt.reader.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.knyhochyt.reader.R
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.parser.BookGenreMapper
import ua.knyhochyt.reader.data.repository.BookFileInfo
import ua.knyhochyt.reader.data.repository.BookFileInfoResolver
import ua.knyhochyt.reader.ui.theme.LocalReaderPalette
import ua.knyhochyt.reader.ui.theme.ReaderFonts
import ua.knyhochyt.reader.ui.theme.appLocale
import ua.knyhochyt.reader.ui.theme.appString
import java.io.File
import kotlin.math.roundToInt

/**
 * Long-press Book Details Bottom Sheet (v1.1.0):
 * - Header with compact cover, author, File Info (i) & Delete buttons, title, metadata badge
 * - Scrollable subtly bordered description box
 * - Unified "Перемістити в…" dropdown button with default sections, custom shelves, and "+ Create tab"
 * - Side-by-side bottom action row: secondary «Закрити» and primary accented «Читати» / «Читати далі»
 */
@Composable
fun BookDetailsOverlay(
    activeBook: BookEntity?,
    customTabs: List<CustomTabEntity>,
    bookCustomTabIds: Set<Long>,
    isLandscape: Boolean,
    onDismiss: () -> Unit,
    onReadBook: (Long) -> Unit,
    onMoveToSection: (BookEntity, BookStatus) -> Unit,
    onToggleCustomTab: (BookEntity, CustomTabEntity) -> Unit,
    onCreateCustomTabForBook: (BookEntity, String) -> Unit,
    onRemoveBook: (BookEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keep last non-null book so exit slide-out animation renders smoothly
    var lastShownBook by remember { mutableStateOf(activeBook) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var showRemoveDialog by remember { mutableStateOf(false) }
    var showFileInfoDialog by remember { mutableStateOf(false) }
    var moveMenuExpanded by remember { mutableStateOf(false) }
    var showCreateTabDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeBook) {
        if (activeBook != null) {
            lastShownBook = activeBook
            dragOffsetPx = 0f
        } else {
            showRemoveDialog = false
            showFileInfoDialog = false
            moveMenuExpanded = false
            showCreateTabDialog = false
        }
    }

    BackHandler(
        enabled = activeBook != null || showRemoveDialog || showFileInfoDialog || showCreateTabDialog,
    ) {
        when {
            showCreateTabDialog -> showCreateTabDialog = false
            showFileInfoDialog -> showFileInfoDialog = false
            showRemoveDialog -> showRemoveDialog = false
            moveMenuExpanded -> moveMenuExpanded = false
            else -> onDismiss()
        }
    }

    val palette = LocalReaderPalette.current
    val locale = appLocale()
    val isEnglish = locale.language.equals("en", ignoreCase = true)
    val animatedDragY by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "book_sheet_drag_offset",
    )

    AnimatedVisibility(
        visible = activeBook != null,
        enter = fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize(),
    ) {
        val book = activeBook ?: lastShownBook ?: return@AnimatedVisibility
        val genPalette = remember(book.id, book.title, book.author) { generatedCoverPaletteFor(book) }
        val hasCoverFile = remember(book.coverPath) {
            book.coverPath != null && File(book.coverPath).exists()
        }
        val pct = book.progressPercent
        val hasStarted = pct > 0 || book.currentPage > 0
        val isFinished = book.status == BookStatus.FINISHED || pct >= 100

        val genreChips = remember(book.genre, isEnglish) {
            BookGenreMapper.displayGenres(book.genre, isEnglish = isEnglish)
        }
        val yearText = book.publishYear?.trim()?.takeIf { it.isNotEmpty() }
        val pagesLabel = appString(R.string.book_details_pages_fmt, book.totalPages.coerceAtLeast(1))
        val metadataBadgeText = remember(genreChips, yearText, pagesLabel) {
            buildList {
                genreChips.firstOrNull()?.let { add(it) }
                if (yearText != null) add(yearText)
                add(pagesLabel)
            }.joinToString(" · ")
        }
        val descriptionText = book.description?.trim()?.takeIf { it.isNotEmpty() }

        val sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
        val coverShape = RoundedCornerShape(10.dp)
        val coverWidth = if (isLandscape) 72.dp else 88.dp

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
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
                        ) { fullHeight -> fullHeight },
                        exit = slideOutVertically(
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                        ) { fullHeight -> fullHeight },
                    )
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .offset { IntOffset(0, animatedDragY.roundToInt().coerceAtLeast(0)) }
                    .shadow(
                        elevation = 16.dp,
                        shape = sheetShape,
                        ambientColor = palette.shelfShadow,
                        spotColor = palette.shelfShadow,
                    )
                    .clip(sheetShape)
                    .background(palette.surface)
                    .border(1.dp, palette.border, sheetShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .pointerInput(book.id) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetPx = (dragOffsetPx + dragAmount).coerceAtLeast(0f)
                            },
                            onDragEnd = {
                                if (dragOffsetPx > 140f) {
                                    onDismiss()
                                } else {
                                    dragOffsetPx = 0f
                                }
                            },
                            onDragCancel = {
                                dragOffsetPx = 0f
                            },
                        )
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 18.dp),
            ) {
                // Top Drag Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(palette.muted.copy(alpha = 0.38f)),
                    )
                }

                // 2-Column Header: Left = Compact Cover | Right = Author + (i) & Delete + Title + Metadata Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    // Left: Compact Rounded Book Cover
                    Box(
                        modifier = Modifier
                            .width(coverWidth)
                            .aspectRatio(2f / 3f)
                            .shadow(
                                elevation = 8.dp,
                                shape = coverShape,
                                ambientColor = palette.shelfShadow,
                                spotColor = palette.shelfShadow,
                            )
                            .clip(coverShape)
                            .border(1.dp, palette.border.copy(alpha = 0.65f), coverShape),
                    ) {
                        if (hasCoverFile) {
                            AsyncImage(
                                model = File(book.coverPath!!),
                                contentDescription = book.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            GeneratedBookCoverBackground(
                                genPalette = genPalette,
                                title = book.title,
                                author = book.author,
                            )
                        }

                        // Subtle left spine depth
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(6.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(
                                            Color(0x47000000),
                                            Color(0x16C9C3B8),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )

                        // Subtle progress badge when started or finished
                        if (pct > 0 || isFinished) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xC212110F))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isFinished) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = appString(R.string.library_status_finished),
                                        tint = genPalette.accent,
                                        modifier = Modifier.size(11.dp),
                                    )
                                } else {
                                    Text(
                                        text = "$pct%",
                                        color = Color(0xFFE5DFD3),
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 9.5.sp,
                                        lineHeight = 11.sp,
                                    )
                                }
                            }
                        }
                    }

                    // Right: Author + File Info (i) & Delete buttons + Prominent Title + Metadata Pill Badge
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = book.author,
                                color = palette.muted,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp, top = 4.dp),
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Subtle File Info (i) button directly left of trash icon
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surfaceElevated)
                                        .clickable { showFileInfoDialog = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = appString(R.string.cd_file_info),
                                        tint = palette.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }

                                // Subtle Remove book button
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.surfaceElevated)
                                        .clickable { showRemoveDialog = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = appString(R.string.cd_remove_book),
                                        tint = palette.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Text(
                            text = book.title,
                            color = palette.text,
                            fontFamily = ReaderFonts.Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isLandscape) 16.sp else 17.5.sp,
                            lineHeight = if (isLandscape) 20.sp else 22.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Spacer(modifier = Modifier.height(3.dp))

                        // Soft tinted pill badge showing genre/year + volume (e.g. "Роман · 312 стор.")
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.accentSoft)
                                .border(
                                    width = 1.dp,
                                    color = palette.accent.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = metadataBadgeText,
                                color = palette.accent,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Clean Subtly Bordered Scrollable Description Box (hidden gracefully if absent)
                if (descriptionText != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    val descScrollState = rememberScrollState()
                    val descShape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (isLandscape) 104.dp else 192.dp)
                            .clip(descShape)
                            .background(palette.bg.copy(alpha = 0.72f))
                            .border(1.dp, palette.border, descShape)
                            .verticalScroll(descScrollState)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = descriptionText,
                            color = palette.text.copy(alpha = 0.92f),
                            fontFamily = ReaderFonts.Sans,
                            fontSize = 13.sp,
                            lineHeight = 19.5.sp,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Unified full-width "Перемістити в…" dropdown button + themed pop-up menu
                val isNotStarted = book.status == BookStatus.NEW
                val isFinishedStatus = book.status == BookStatus.FINISHED
                val dropdownButtonShape = RoundedCornerShape(14.dp)

                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(dropdownButtonShape)
                            .background(palette.bg)
                            .border(1.dp, palette.border, dropdownButtonShape)
                            .clickable { moveMenuExpanded = true }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = appString(R.string.book_details_move_to),
                                color = palette.text,
                                fontFamily = ReaderFonts.Sans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Icon(
                            imageVector = Icons.Outlined.ArrowDropDown,
                            contentDescription = null,
                            tint = palette.muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = moveMenuExpanded,
                        onDismissRequest = { moveMenuExpanded = false },
                        containerColor = palette.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.widthIn(min = 230.dp, max = 300.dp),
                    ) {
                        // Top default section item 1: "Не розпочаті"
                        DropdownMenuItem(
                            enabled = !isNotStarted,
                            text = {
                                Text(
                                    text = appString(R.string.library_tab_new),
                                    color = if (isNotStarted) palette.muted.copy(alpha = 0.55f) else palette.text,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = if (isNotStarted) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = palette.muted.copy(alpha = 0.55f),
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                moveMenuExpanded = false
                                onMoveToSection(book, BookStatus.NEW)
                                onDismiss()
                            },
                        )

                        // Top default section item 2: "Прочитані"
                        DropdownMenuItem(
                            enabled = !isFinishedStatus,
                            text = {
                                Text(
                                    text = appString(R.string.library_tab_finished),
                                    color = if (isFinishedStatus) palette.muted.copy(alpha = 0.55f) else palette.text,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = if (isFinishedStatus) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = palette.muted.copy(alpha = 0.55f),
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                moveMenuExpanded = false
                                onMoveToSection(book, BookStatus.FINISHED)
                                onDismiss()
                            },
                        )

                        HorizontalDivider(color = palette.border, thickness = 1.dp)

                        // User-created custom tabs with checkmarks (independent toggle)
                        customTabs.forEach { tab ->
                            val isMember = tab.id in bookCustomTabIds
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = tab.name,
                                        color = if (isMember) palette.accent else palette.text,
                                        fontFamily = ReaderFonts.Sans,
                                        fontWeight = if (isMember) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = if (isMember) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onToggleCustomTab(book, tab)
                                },
                            )
                        }

                        if (customTabs.isNotEmpty()) {
                            HorizontalDivider(color = palette.border, thickness = 1.dp)
                        }

                        // Bottom item: "+ Створити вкладку"
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            text = {
                                Text(
                                    text = appString(R.string.book_details_create_tab),
                                    color = palette.accent,
                                    fontFamily = ReaderFonts.Sans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            onClick = {
                                moveMenuExpanded = false
                                showCreateTabDialog = true
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Action Row: Secondary "Закрити" on left | Primary "Читати" / "Читати далі" on right
                val sheetActionShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(sheetActionShape)
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, sheetActionShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = appString(R.string.book_details_close),
                            color = palette.text,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1.3f)
                            .height(46.dp)
                            .clip(sheetActionShape)
                            .background(palette.accent)
                            .clickable {
                                onDismiss()
                                onReadBook(book.id)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = null,
                            tint = palette.fabContent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (hasStarted) {
                                appString(R.string.book_details_continue)
                            } else {
                                appString(R.string.book_details_read)
                            },
                            color = palette.fabContent,
                            fontFamily = ReaderFonts.Sans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // File Information Dialog ("Інформація про файл")
            AnimatedVisibility(
                visible = showFileInfoDialog,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                BookFileInfoDialog(
                    book = book,
                    onDismiss = { showFileInfoDialog = false },
                )
            }

            // Confirmation dialog for removing book from library (keeps file on device)
            AnimatedVisibility(
                visible = showRemoveDialog,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                RemoveBookConfirmationDialog(
                    onDismiss = { showRemoveDialog = false },
                    onConfirmRemove = {
                        showRemoveDialog = false
                        onRemoveBook(book)
                    },
                )
            }

            // Create custom tab directly from Book Details "Перемістити в…" menu
            AnimatedVisibility(
                visible = showCreateTabDialog,
                enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                CustomTabNameDialog(
                    title = appString(R.string.custom_tab_create_title),
                    confirmLabel = appString(R.string.custom_tab_create_confirm),
                    initialValue = "",
                    onDismiss = { showCreateTabDialog = false },
                    onConfirm = { newTabName ->
                        showCreateTabDialog = false
                        onCreateCustomTabForBook(book, newTabName)
                    },
                )
            }
        }
    }
}

@Composable
private fun BookFileInfoDialog(
    book: BookEntity,
    onDismiss: () -> Unit,
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    val locale = appLocale()
    val internalStorageLabel = appString(R.string.file_info_internal_storage)
    val shape = RoundedCornerShape(22.dp)

    var fileInfo by remember(book.id, book.uriString) { mutableStateOf<BookFileInfo?>(null) }

    LaunchedEffect(book.id, book.uriString, locale, internalStorageLabel) {
        fileInfo = withContext(Dispatchers.IO) {
            BookFileInfoResolver.resolve(
                context = context,
                book = book,
                locale = locale,
                internalStorageLabel = internalStorageLabel,
            )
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
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 400.dp)
                .shadow(14.dp, shape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
                .clip(shape)
                .background(palette.surface)
                .border(1.dp, palette.border, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = appString(R.string.file_info_dialog_title),
                    color = palette.text,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val info = fileInfo
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.bg)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FileInfoRow(
                    label = appString(R.string.file_info_name),
                    value = info?.fileName ?: "…",
                )
                HorizontalDivider(color = palette.border, thickness = 1.dp)
                FileInfoRow(
                    label = appString(R.string.file_info_format),
                    value = info?.formatLabel ?: book.format.name,
                )
                HorizontalDivider(color = palette.border, thickness = 1.dp)
                FileInfoRow(
                    label = appString(R.string.file_info_size),
                    value = info?.fileSizeFormatted ?: "…",
                )
                HorizontalDivider(color = palette.border, thickness = 1.dp)
                FileInfoRow(
                    label = appString(R.string.file_info_path),
                    value = info?.directoryPath ?: "…",
                )
                HorizontalDivider(color = palette.border, thickness = 1.dp)
                FileInfoRow(
                    label = appString(R.string.file_info_modified),
                    value = info?.lastModifiedFormatted ?: "…",
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = appString(R.string.book_details_close),
                    color = palette.fabContent,
                    fontFamily = ReaderFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun FileInfoRow(
    label: String,
    value: String,
) {
    val palette = LocalReaderPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = palette.muted,
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
        )
        Text(
            text = value,
            color = palette.text,
            fontFamily = ReaderFonts.Sans,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun RemoveBookConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirmRemove: () -> Unit,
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
                .widthIn(max = 380.dp)
                .shadow(14.dp, shape, ambientColor = palette.shelfShadow, spotColor = palette.shelfShadow)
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
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = appString(R.string.remove_book_dialog_title),
                color = palette.text,
                fontFamily = ReaderFonts.Sans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = appString(R.string.remove_book_dialog_body),
                color = palette.muted,
                fontFamily = ReaderFonts.Sans,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(20.dp))

            val removeButtonShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(removeButtonShape)
                        .background(palette.bg)
                        .border(1.dp, palette.border, removeButtonShape)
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
                        .clip(removeButtonShape)
                        .background(palette.accent)
                        .clickable(onClick = onConfirmRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = appString(R.string.remove_book_confirm),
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

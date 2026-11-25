package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.DataModule
import com.example.data.PdfDocumentSession
import com.example.data.PdfOpenError
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PdfPrefsManager
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfNoteViewerScreen(
    documentId: Long = 0L,
    noteId: Long = 0L,
    attachmentId: String = "",
    filePath: String,
    initialDisplayName: String,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    onBack: () -> Unit,
    onRenameAttachment: (noteId: Long, attachmentId: String, newName: String) -> Unit,
    onDeleteAttachment: (noteId: Long, attachmentId: String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val docKey = remember(documentId, attachmentId, filePath) {
        when {
            documentId > 0L -> "doc_$documentId"
            attachmentId.isNotBlank() -> attachmentId
            else -> "path_${filePath.hashCode()}"
        }
    }

    var currentDisplayName by rememberSaveable(docKey) { mutableStateOf(initialDisplayName) }
    var isNightMode by rememberSaveable(docKey) { mutableStateOf(false) }
    var keepScreenOn by rememberSaveable(docKey) { mutableStateOf(false) }

    val exportCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    NoteAttachmentManager.exportPdfCopyToUri(context, filePath, destUri)
                }
                Toast.makeText(
                    context,
                    if (res.isSuccess) "Exported \"$currentDisplayName\"" else "Failed to export PDF",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Keep-Screen-On window flag management
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val lowMemoryProfile = remember(context) { DeviceCapabilityUtils.getProfile(context) }
    var session by remember(filePath) { mutableStateOf<PdfDocumentSession?>(null) }
    LaunchedEffect(filePath, lowMemoryProfile.lowRamMode) {
        session = withContext(Dispatchers.IO) {
            DataModule.openPdfReaderSession(
                file = File(filePath),
                lowRamMode = lowMemoryProfile.lowRamMode
            )
        }
    }
    DisposableEffect(filePath) {
        onDispose {
            session?.close()
        }
    }

    var bookmarks by remember(docKey) {
        mutableStateOf(PdfPrefsManager.getBookmarks(context, docKey))
    }
    val savedInitialPage = rememberSaveable(docKey) {
        val prefsPage = PdfPrefsManager.getLastPage(context, docKey)
        if (documentId > 0L) {
            if (prefsPage > 0) prefsPage else initialPage.coerceAtLeast(0)
        } else {
            prefsPage
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val nightInvertFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    val activeSession = session
    val totalPages = activeSession?.pageCount ?: 0
    val clampedStartPage = if (totalPages > 0) savedInitialPage.coerceIn(0, totalPages - 1) else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = clampedStartPage)

    val currentPageIndex by remember(totalPages) {
        derivedStateOf {
            if (totalPages <= 0) 0 else listState.firstVisibleItemIndex.coerceIn(0, totalPages - 1)
        }
    }

    // Remember last page continuously for reopen, rotation, and process death
    LaunchedEffect(currentPageIndex, totalPages) {
        if (totalPages > 0) {
            PdfPrefsManager.setLastPage(context, docKey, currentPageIndex)
            onPageChanged(currentPageIndex)
        }
    }

    val isCurrentBookmarked = bookmarks.contains(currentPageIndex)

    Scaffold(
        containerColor = if (isNightMode) ComposeColor(0xFF121212) else ComposeColor(0xFFECEFF1),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = currentDisplayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("pdf_viewer_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Notes"
                        )
                    }
                },
                actions = {
                    if (totalPages > 0) {
                        IconButton(
                            onClick = { showGoToPageDialog = true },
                            modifier = Modifier.testTag("pdf_search_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Jump to page number",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = {
                                bookmarks = PdfPrefsManager.toggleBookmark(
                                    context,
                                    docKey,
                                    currentPageIndex
                                )
                            },
                            modifier = Modifier.testTag("pdf_bookmark_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = if (isCurrentBookmarked) "Remove bookmark" else "Bookmark current page",
                                tint = if (isCurrentBookmarked) WarmAmber else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { showBookmarksDialog = true },
                            modifier = Modifier.testTag("pdf_bookmarks_list_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmarks,
                                contentDescription = "Bookmarks (${bookmarks.size})",
                                tint = if (bookmarks.isNotEmpty()) DeepTeal else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { isNightMode = !isNightMode },
                            modifier = Modifier.testTag("pdf_night_mode_toggle")
                        ) {
                            Icon(
                                imageVector = if (isNightMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = if (isNightMode) "Disable night mode" else "Enable night mode",
                                tint = if (isNightMode) WarmAmber else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = {
                                keepScreenOn = !keepScreenOn
                                Toast.makeText(
                                    context,
                                    if (keepScreenOn) "Keep screen on: ON" else "Keep screen on: OFF",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.testTag("pdf_keep_screen_on_toggle")
                        ) {
                            Icon(
                                imageVector = if (keepScreenOn) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (keepScreenOn) "Keep screen on enabled" else "Keep screen on disabled",
                                tint = if (keepScreenOn) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("pdf_viewer_menu_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMenu = false
                                    NoteAttachmentManager.sharePdfAttachment(
                                        context,
                                        filePath,
                                        currentDisplayName
                                    )
                                },
                                modifier = Modifier.testTag("pdf_menu_share")
                            )
                            DropdownMenuItem(
                                text = { Text("Export a copy") },
                                leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMenu = false
                                    val exportName = if (currentDisplayName.endsWith(".pdf", ignoreCase = true)) {
                                        currentDisplayName
                                    } else {
                                        "$currentDisplayName.pdf"
                                    }
                                    exportCopyLauncher.launch(exportName)
                                },
                                modifier = Modifier.testTag("pdf_menu_export")
                            )
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMenu = false
                                    showRenameDialog = true
                                },
                                modifier = Modifier.testTag("pdf_menu_rename")
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = DangerRed) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                                onClick = {
                                    showMenu = false
                                    showDeleteDialog = true
                                },
                                modifier = Modifier.testTag("pdf_menu_delete")
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (isNightMode) ComposeColor(0xFF1E1E1E) else MaterialTheme.colorScheme.surface,
                    titleContentColor = if (isNightMode) ComposeColor.White else MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = if (isNightMode) ComposeColor.White else MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(360f)
            val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(360f)

            when {
                activeSession == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = DeepTeal)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Opening PDF...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                activeSession.errorType != null -> {
                    val err = activeSession.errorType
                    val isLocked = err is PdfOpenError.PasswordProtected
                    val errorMsg = when (err) {
                        is PdfOpenError.PasswordProtected ->
                            "This PDF is password-protected and cannot be opened in StudyVault."
                        is PdfOpenError.Corrupted -> err.detail
                        null -> "Unable to open PDF."
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = DangerRed,
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (isLocked) "Password-Protected PDF" else "Unable to Open PDF",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                            ) {
                                Text("Go Back")
                            }
                        }
                    }
                }

                else -> {
                    // Zoom & Pan state
                    var zoomScale by remember { mutableFloatStateOf(1f) }
                    var offsetX by remember { mutableFloatStateOf(0f) }
                    var offsetY by remember { mutableFloatStateOf(0f) }

                    // Re-render sharply at higher resolution after zoom settles
                    var settledRenderWidthPx by remember(viewportWidthPx) {
                        mutableIntStateOf(DataModule.computeRenderWidthForZoom(viewportWidthPx, 1f))
                    }
                    LaunchedEffect(zoomScale, viewportWidthPx) {
                        delay(180)
                        settledRenderWidthPx = DataModule.computeRenderWidthForZoom(viewportWidthPx, zoomScale)
                    }

                    // Keep scrolling smooth on normal RAM; disable background preloading on low-RAM phones
                    LaunchedEffect(currentPageIndex, settledRenderWidthPx, activeSession, lowMemoryProfile.enablePreloading) {
                        withContext(Dispatchers.IO) {
                            if (lowMemoryProfile.enablePreloading) {
                                activeSession.evictDistantPages(currentPageIndex, keepRadius = 8)
                                activeSession.prefetchAdjacentPages(currentPageIndex, settledRenderWidthPx, radius = 1)
                            } else {
                                activeSession.evictDistantPages(currentPageIndex, keepRadius = 2)
                            }
                        }
                    }

                    // Continuous vertical scroll + pinch-to-zoom + double-tap + pan when zoomed
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.2f) {
                                            zoomScale = DataModule.MIN_ZOOM_SCALE
                                            offsetX = 0f
                                            offsetY = 0f
                                        } else {
                                            zoomScale = DataModule.DOUBLE_TAP_ZOOM_SCALE
                                        }
                                    }
                                )
                            }
                            .pointerInput(viewportWidthPx, viewportHeightPx) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressedCount = event.changes.count { it.pressed }
                                        if (pressedCount >= 2) {
                                            val zoomChange = event.calculateZoom()
                                            val panChange = event.calculatePan()
                                            val nextScale = (zoomScale * zoomChange).coerceIn(
                                                DataModule.MIN_ZOOM_SCALE,
                                                DataModule.MAX_ZOOM_SCALE
                                            )
                                            if (nextScale <= 1.01f) {
                                                zoomScale = DataModule.MIN_ZOOM_SCALE
                                                offsetX = 0f
                                                offsetY = 0f
                                            } else {
                                                zoomScale = nextScale
                                                val (cx, cy) = DataModule.clampPanOffsets(
                                                    viewportWidthPx = viewportWidthPx,
                                                    viewportHeightPx = viewportHeightPx,
                                                    zoomScale = nextScale,
                                                    rawX = offsetX + panChange.x * nextScale,
                                                    rawY = offsetY + panChange.y * nextScale
                                                )
                                                offsetX = cx
                                                offsetY = cy
                                            }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        } else if (pressedCount == 1 && zoomScale > 1.02f) {
                                            val panChange = event.calculatePan()
                                            if (abs(panChange.x) > 0.5f || abs(panChange.y) > 0.5f) {
                                                val maxX = ((viewportWidthPx * (zoomScale - 1f)) / 2f).coerceAtLeast(0f)
                                                val maxY = ((viewportHeightPx * (zoomScale - 1f)) / 2f).coerceAtLeast(0f)
                                                offsetX = (offsetX + panChange.x * zoomScale).coerceIn(-maxX, maxX)

                                                val desiredY = offsetY + panChange.y * zoomScale
                                                val clampedY = desiredY.coerceIn(-maxY, maxY)
                                                val overflowY = desiredY - clampedY
                                                offsetY = clampedY
                                                if (abs(overflowY) > 0.5f) {
                                                    listState.dispatchRawDelta(-overflowY / zoomScale)
                                                }
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                                .testTag("pdf_pages_list"),
                            contentPadding = PaddingValues(bottom = 84.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                count = totalPages,
                                key = { it }
                            ) { pageIdx ->
                                PdfContinuousPageItem(
                                    session = activeSession,
                                    pageIndex = pageIdx,
                                    aspectRatio = activeSession.aspectRatios[pageIdx],
                                    renderWidthPx = settledRenderWidthPx,
                                    nightFilter = if (isNightMode) nightInvertFilter else null,
                                    isNightMode = isNightMode
                                )
                            }
                        }

                        // Right-edge Draggable Fast-Scroll Bar
                        var isFastScrolling by remember { mutableStateOf(false) }
                        if (totalPages > 1) {
                            val trackHeightPx = (viewportHeightPx - with(density) { 48.dp.toPx() }).coerceAtLeast(100f)
                            val thumbProgress = currentPageIndex.toFloat() / (totalPages - 1).coerceAtLeast(1).toFloat()
                            val thumbHeightDp = 44.dp
                            val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
                            val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
                            val thumbOffsetY = (thumbProgress * usableTrackPx).roundToInt()

                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .width(34.dp)
                                    .padding(vertical = 24.dp)
                                    .pointerInput(totalPages, usableTrackPx) {
                                        detectVerticalDragGestures(
                                            onDragStart = { isFastScrolling = true },
                                            onDragEnd = { isFastScrolling = false },
                                            onDragCancel = { isFastScrolling = false },
                                            onVerticalDrag = { change, _ ->
                                                change.consume()
                                                val targetPage = DataModule.computeFastScrollTargetPage(
                                                    dragY = change.position.y,
                                                    thumbHeightPx = thumbHeightPx,
                                                    usableTrackPx = usableTrackPx,
                                                    totalPages = totalPages
                                                )
                                                scope.launch {
                                                    listState.scrollToItem(targetPage)
                                                }
                                            }
                                        )
                                    }
                                    .testTag("pdf_fast_scroll_bar")
                            ) {
                                // Track line
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 6.dp)
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(ComposeColor.Gray.copy(alpha = 0.25f))
                                )
                                // Draggable thumb
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(0, thumbOffsetY) }
                                        .align(Alignment.TopEnd)
                                        .padding(end = 2.dp)
                                        .width(12.dp)
                                        .height(thumbHeightDp)
                                        .clip(CircleShape)
                                        .background(if (isFastScrolling) WarmAmber else DeepTeal)
                                )
                            }
                        }

                        // Page Indicator Pill ("12 / 40") -> opens Wheel Picker
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 16.dp)
                                .clip(CircleShape)
                                .clickable { showGoToPageDialog = true }
                                .testTag("pdf_page_indicator_pill"),
                            shape = CircleShape,
                            color = if (isNightMode) ComposeColor(0xFF262626) else ComposeColor(0xFF0F172A).copy(alpha = 0.88f),
                            shadowElevation = 6.dp
                        ) {
                            Text(
                                text = "${currentPageIndex + 1} / $totalPages",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = ComposeColor.White,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // "Go to page" Wheel Picker Dialog (zero typing)
    if (showGoToPageDialog && totalPages > 0) {
        GoToPageWheelDialog(
            currentPage = currentPageIndex + 1,
            totalPages = totalPages,
            onDismiss = { showGoToPageDialog = false },
            onSelectPage = { oneBasedPage ->
                showGoToPageDialog = false
                scope.launch {
                    listState.scrollToItem((oneBasedPage - 1).coerceIn(0, totalPages - 1))
                }
            }
        )
    }

    // Bookmarks List Dialog
    if (showBookmarksDialog) {
        PdfBookmarksDialog(
            bookmarks = bookmarks,
            onDismiss = { showBookmarksDialog = false },
            onJumpToPage = { pageIdx ->
                showBookmarksDialog = false
                scope.launch {
                    listState.scrollToItem(pageIdx.coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
                }
            },
            onRemoveBookmark = { pageIdx ->
                bookmarks = PdfPrefsManager.removeBookmark(context, docKey, pageIdx)
            }
        )
    }

    // Rename Dialog
    if (showRenameDialog) {
        var newName by remember { mutableStateOf(currentDisplayName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Document Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotBlank()) {
                            currentDisplayName = trimmed
                            onRenameAttachment(noteId, attachmentId, trimmed)
                            showRenameDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Move \"$currentDisplayName\" to Trash?") },
            text = { Text("This PDF will move to Trash. The file stays safe on disk until you delete it forever in Settings > Trash.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteAttachment(noteId, attachmentId)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteDialog = false }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
private fun PdfContinuousPageItem(
    session: PdfDocumentSession,
    pageIndex: Int,
    aspectRatio: Float,
    renderWidthPx: Int,
    nightFilter: ColorFilter?,
    isNightMode: Boolean
) {
    // Retain previously rendered bitmap while higher-zoom resolution is rendering to avoid flicker
    var retryCounter by remember(pageIndex, session) { mutableIntStateOf(0) }
    var renderFailed by remember(pageIndex, session) { mutableStateOf(false) }
    var imageBitmap by remember(pageIndex, session) {
        mutableStateOf<ImageBitmap?>(
            session.getCached(pageIndex, renderWidthPx)?.asImageBitmap()
        )
    }

    LaunchedEffect(pageIndex, renderWidthPx, session, retryCounter) {
        renderFailed = false
        val cached = session.getCached(pageIndex, renderWidthPx)
        if (cached != null && !cached.isRecycled) {
            imageBitmap = cached.asImageBitmap()
        } else {
            val bmp = withContext(Dispatchers.IO) {
                try {
                    session.renderPage(pageIndex, renderWidthPx)
                } catch (_: OutOfMemoryError) {
                    System.gc()
                    null
                }
            }
            if (bmp != null && !bmp.isRecycled) {
                imageBitmap = bmp.asImageBitmap()
            } else if (imageBitmap == null) {
                renderFailed = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .background(if (isNightMode) ComposeColor(0xFF1A1A1A) else ComposeColor.White),
        contentAlignment = Alignment.Center
    ) {
        val loaded = imageBitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = "Page ${pageIndex + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillWidth,
                colorFilter = nightFilter
            )
        } else if (renderFailed) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Not enough memory to render page ${pageIndex + 1}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedButton(
                    onClick = { retryCounter += 1 },
                    modifier = Modifier.testTag("pdf_page_retry_$pageIndex")
                ) {
                    Text("Retry")
                }
            }
        } else {
            CircularProgressIndicator(
                color = DeepTeal,
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.5.dp
            )
        }
    }
}

@Composable
private fun GoToPageWheelDialog(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit
) {
    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0))
    val snapFling = rememberSnapFlingBehavior(lazyListState = wheelState)
    val itemHeightDp = 44.dp

    val centeredPage by remember(totalPages) {
        derivedStateOf {
            val layoutInfo = wheelState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val closest = layoutInfo.visibleItemsInfo.minByOrNull {
                abs((it.offset + it.size / 2) - viewportCenter)
            }
            ((closest?.index ?: (currentPage - 1)) + 1).coerceIn(1, totalPages)
        }
    }

    var searchInput by remember { mutableStateOf("") }
    val wheelScope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Go to Page",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }
                            searchInput = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed in 1..totalPages) {
                                wheelScope.launch {
                                    wheelState.scrollToItem(parsed - 1)
                                }
                            }
                        },
                        label = { Text("Search page (1–$totalPages)") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = DeepTeal) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                val parsed = searchInput.toIntOrNull()
                                if (parsed != null && parsed in 1..totalPages) {
                                    onSelectPage(parsed)
                                }
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pdf_page_search_input")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Or scroll wheel to choose page (1 – $totalPages)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Selection band highlight
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(itemHeightDp),
                        shape = RoundedCornerShape(10.dp),
                        color = TealContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.5.dp, DeepTeal)
                    ) {}

                    LazyColumn(
                        state = wheelState,
                        flingBehavior = snapFling,
                        contentPadding = PaddingValues(vertical = 83.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("pdf_page_wheel_picker"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(count = totalPages, key = { it }) { idx ->
                            val pageNum = idx + 1
                            val isCentered = pageNum == centeredPage
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(itemHeightDp)
                                    .clickable { onSelectPage(pageNum) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Page $pageNum",
                                    style = if (isCentered) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCentered) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val typedPage = searchInput.toIntOrNull()?.takeIf { it in 1..totalPages }
            val targetPage = typedPage ?: centeredPage
            Button(
                onClick = { onSelectPage(targetPage) },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("confirm_go_to_page_button")
            ) {
                Text("Go to Page $targetPage")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
private fun PdfBookmarksDialog(
    bookmarks: List<Int>,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onRemoveBookmark: (Int) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Bookmarked Pages",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (bookmarks.isEmpty()) {
                Text(
                    text = "No bookmarks yet. Tap the bookmark icon in the top bar while reading to mark important pages.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .testTag("pdf_bookmarks_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(bookmarks, key = { it }) { pageIdx ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onJumpToPage(pageIdx) }
                                .testTag("bookmark_item_page_${pageIdx + 1}"),
                            shape = RoundedCornerShape(10.dp),
                            color = TealContainer.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = WarmAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Page ${pageIdx + 1}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onRemoveBookmark(pageIdx) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove bookmark",
                                        tint = DangerRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
            ) {
                Text("Done")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

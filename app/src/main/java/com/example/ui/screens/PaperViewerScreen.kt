package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.DataModule
import com.example.data.PdfDocumentSession
import com.example.data.PdfOpenError
import com.example.data.local.entity.PaperEntity
import com.example.data.util.AppearanceSettings
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.LocalPaperDisplayMode
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PaperDisplayMode
import com.example.data.util.QuestionShareManager
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.components.StrandImageDisplay
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DarkTeal
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PaperViewerTab {
    PAPER,
    MEMO
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperViewerScreen(
    paper: PaperEntity?,
    timerPreferences: TimerPreferences = TimerPreferences(),
    onBack: () -> Unit,
    onRecordAttempt: (paperId: Long, timeTakenSeconds: Int) -> Unit,
    onUpdateLastPage: (paperId: Long, lastPage: Int) -> Unit,
    onDeletePaper: (Long) -> Unit
) {
    BackHandler { onBack() }

    if (paper == null) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Paper not found",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onBack,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                    ) {
                        Text("Back to papers")
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val paperDisplayMode = LocalPaperDisplayMode.current
    val paperColorFilter = remember(paperDisplayMode) { AppearanceSettings.paperColorFilter(paperDisplayMode) }
    val paperSheetBg = remember(paperDisplayMode) { AppearanceSettings.paperSheetBackground(paperDisplayMode) }
    val paperWarmScrim = remember(paperDisplayMode) { AppearanceSettings.paperWarmScrim(paperDisplayMode) }

    val hasMemo = paper.hasMemo()
    var activeTab by rememberSaveable(paper.id) { mutableStateOf(PaperViewerTab.PAPER) }
    val activePdfPath = remember(paper.paperPdfPath, paper.memoPdfPath, activeTab) {
        if (activeTab == PaperViewerTab.MEMO && !paper.memoPdfPath.isNullOrBlank()) {
            paper.memoPdfPath
        } else {
            paper.paperPdfPath
        }
    }
    val isPdfSource = remember(activePdfPath) { QuestionShareManager.isPdfFilePath(activePdfPath) }

    // Timer state
    val targetSeconds = remember(paper.totalMarks, timerPreferences.minutesPerMarkTenths) {
        (TimerSettings.calculateTotalDurationMs(
            marks = paper.totalMarks.coerceAtLeast(1),
            minutesPerMarkTenths = timerPreferences.minutesPerMarkTenths
        ) / 1000L).toInt().coerceAtLeast(60)
    }
    var elapsedSeconds by rememberSaveable(paper.id) { mutableIntStateOf(0) }
    var isTimerRunning by rememberSaveable(paper.id) { mutableStateOf(false) }
    var showTimerPanel by remember { mutableStateOf(false) }
    var showCompletionSheet by remember { mutableStateOf(false) }
    var showGoToPageDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isTimerRunning) {
        while (isTimerRunning) {
            delay(1000L)
            elapsedSeconds += 1
        }
    }

    // Keep screen on while timer is active
    DisposableEffect(isTimerRunning) {
        val window = (context as? Activity)?.window
        if (isTimerRunning) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val lowMemoryProfile = remember(context) { DeviceCapabilityUtils.getProfile(context) }
    // Both PDFs stay open while the viewer is showing, so switching Paper/Memo is instant.
    val sessions = remember(paper.paperPdfPath, paper.memoPdfPath) {
        mutableStateMapOf<String, PdfDocumentSession>()
    }
    LaunchedEffect(activePdfPath, isPdfSource, lowMemoryProfile.lowRamMode) {
        if (isPdfSource && activePdfPath !in sessions) {
            val opened = withContext(Dispatchers.IO + NonCancellable) {
                DataModule.openPdfReaderSession(
                    file = File(activePdfPath),
                    lowRamMode = lowMemoryProfile.lowRamMode
                )
            }
            sessions.put(activePdfPath, opened)?.let { previous -> thread { previous.close() } }
        }
    }
    DisposableEffect(sessions) {
        onDispose {
            val open = sessions.values.toList()
            sessions.clear()
            // Closing waits for any page being drawn, so keep it off the main thread.
            thread { open.forEach { it.close() } }
        }
    }

    val activeSession = sessions[activePdfPath]
    val totalPages = if (!isPdfSource) 1 else (activeSession?.pageCount ?: 0)
    // Each tab keeps its own scroll position.
    val paperListState = rememberLazyListState()
    val memoListState = rememberLazyListState()
    val listState = if (activeTab == PaperViewerTab.PAPER) paperListState else memoListState
    var restoredPaperPage by remember(paper.id) { mutableStateOf(false) }

    LaunchedEffect(activeTab, totalPages) {
        if (!restoredPaperPage && activeTab == PaperViewerTab.PAPER && totalPages > 0) {
            paperListState.scrollToItem(paper.lastPage.coerceIn(0, totalPages - 1))
            restoredPaperPage = true
        }
    }

    val currentPageIndex by remember(totalPages, listState) {
        derivedStateOf {
            if (totalPages <= 0) 0 else listState.firstVisibleItemIndex.coerceIn(0, totalPages - 1)
        }
    }

    LaunchedEffect(currentPageIndex, totalPages, activeTab) {
        if (totalPages > 0 && restoredPaperPage && activeTab == PaperViewerTab.PAPER) {
            onUpdateLastPage(paper.id, currentPageIndex)
        }
    }

    val remainingSeconds = targetSeconds - elapsedSeconds
    val isOvertime = remainingSeconds < 0
    val timerPillColor = when {
        isOvertime -> DangerRed
        elapsedSeconds >= (targetSeconds * 0.9f) -> WarmAmber
        else -> DarkTeal
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                if (paperDisplayMode == PaperDisplayMode.INVERT) Color(0xFF121212)
                else Color(0xFFE7ECEA)
            )
    ) {
        // Main PDF reading surface
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(360f)
            val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(360f)

            when {
                isPdfSource && activeSession == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = DeepTeal)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Opening PDF...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                isPdfSource && activeSession?.errorType != null -> {
                    val err = activeSession.errorType ?: PdfOpenError.Corrupted("Unable to open PDF.")
                    val isLocked = err is PdfOpenError.PasswordProtected
                    val errorMsg = when (err) {
                        is PdfOpenError.PasswordProtected ->
                            "This PDF is password-protected and cannot be opened in StudyVault."
                        is PdfOpenError.Corrupted -> err.detail
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (isLocked) AppIcons.Lock else AppIcons.Error,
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
                    var zoomScale by remember(activePdfPath) { mutableFloatStateOf(1f) }
                    var offsetX by remember(activePdfPath) { mutableFloatStateOf(0f) }
                    var offsetY by remember(activePdfPath) { mutableFloatStateOf(0f) }

                    var settledRenderWidthPx by remember(viewportWidthPx) {
                        mutableIntStateOf(DataModule.computeRenderWidthForZoom(viewportWidthPx, 1f))
                    }
                    LaunchedEffect(zoomScale, viewportWidthPx) {
                        delay(180)
                        settledRenderWidthPx = DataModule.computeRenderWidthForZoom(viewportWidthPx, zoomScale)
                    }

                    LaunchedEffect(isPdfSource, currentPageIndex, settledRenderWidthPx, activeSession, lowMemoryProfile.enablePreloading) {
                        val pdfSess = activeSession ?: return@LaunchedEffect
                        if (!isPdfSource) return@LaunchedEffect
                        // Give the page on screen the renderer first.
                        delay(250)
                        withContext(Dispatchers.IO) {
                            if (lowMemoryProfile.enablePreloading) {
                                pdfSess.evictDistantPages(currentPageIndex, keepRadius = 8)
                                pdfSess.prefetchAdjacentPages(currentPageIndex, settledRenderWidthPx, radius = 1) { isActive }
                            } else {
                                pdfSess.evictDistantPages(currentPageIndex, keepRadius = 2)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(activePdfPath) {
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
                            .pointerInput(viewportWidthPx, viewportHeightPx, activePdfPath) {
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
                                .testTag("paper_pdf_pages_list"),
                            contentPadding = PaddingValues(top = 84.dp, bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val pdfSess = activeSession
                            if (isPdfSource && pdfSess != null) {
                                items(
                                    count = totalPages,
                                    key = { "${activePdfPath}_$it" }
                                ) { pageIdx ->
                                    PaperPdfPageItem(
                                        session = pdfSess,
                                        pageIndex = pageIdx,
                                        aspectRatio = pdfSess.aspectRatios[pageIdx],
                                        renderWidthPx = settledRenderWidthPx,
                                        colorFilter = paperColorFilter,
                                        sheetBackground = paperSheetBg,
                                        warmScrim = paperWarmScrim
                                    )
                                }
                            } else {
                                item(key = activePdfPath) {
                                    StrandImageDisplay(
                                        imageFile = File(activePdfPath),
                                        contentDescription = if (activeTab == PaperViewerTab.MEMO) {
                                            "${paper.name} memo"
                                        } else {
                                            paper.name
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }

                        // Right-edge Draggable Fast-Scroll Bar
                        var isFastScrolling by remember { mutableStateOf(false) }
                        if (totalPages > 1) {
                            val trackHeightPx = (viewportHeightPx - with(density) { 180.dp.toPx() }).coerceAtLeast(100f)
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
                                    .padding(vertical = 90.dp)
                                    .pointerInput(totalPages, usableTrackPx, listState) {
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
                                    .testTag("paper_fast_scroll_bar")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .padding(end = 6.dp)
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(Color.Gray.copy(alpha = 0.25f))
                                )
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
                    }
                }
            }
        }

        // Floating Top Bar: Back, [Paper | Memo], and Exam Timer pill
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("paper_viewer_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to papers"
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (hasMemo) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PaperSegmentPill(
                                label = "Paper",
                                selected = activeTab == PaperViewerTab.PAPER,
                                onClick = { activeTab = PaperViewerTab.PAPER },
                                modifier = Modifier.testTag("paper_tab_button")
                            )
                            PaperSegmentPill(
                                label = "Memo",
                                selected = activeTab == PaperViewerTab.MEMO,
                                onClick = { activeTab = PaperViewerTab.MEMO },
                                modifier = Modifier.testTag("memo_tab_button")
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        shadowElevation = 4.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = paper.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(50),
                    color = timerPillColor,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { showTimerPanel = !showTimerPanel }
                        .testTag("paper_timer_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Timer,
                            contentDescription = "Paper timer",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isOvertime) {
                                "+${formatClockHMS(-remainingSeconds)}"
                            } else {
                                formatClockHMS(remainingSeconds)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showTimerPanel) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paper_timer_controls_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = paper.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Allowed: ${formatClockHMS(targetSeconds)} (${paper.totalMarks} marks)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showTimerPanel = false }) {
                                Icon(AppIcons.Close, contentDescription = "Close timer controls")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { isTimerRunning = !isTimerRunning },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("paper_timer_start_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isTimerRunning) AppIcons.Pause else AppIcons.Play,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isTimerRunning) "Pause" else if (elapsedSeconds > 0) "Resume" else "Start",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    isTimerRunning = false
                                    elapsedSeconds = 0
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("paper_timer_reset_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.Refresh,
                                    contentDescription = "Reset timer",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }

                        Button(
                            onClick = {
                                isTimerRunning = false
                                showTimerPanel = false
                                showCompletionSheet = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DarkTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("paper_done_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Done, I finished", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Bottom Floating HUD: Page indicator pill, 3-dot menu, View memo / Done button
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = isPdfSource && totalPages > 1) { showGoToPageDialog = true }
                        .testTag("paper_page_pill")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (totalPages > 0) {
                                "Page ${currentPageIndex + 1} / $totalPages"
                            } else {
                                "Loading..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("paper_viewer_menu_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.MoreVert,
                            contentDescription = "Paper options"
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        if (isPdfSource && totalPages > 1) {
                            DropdownMenuItem(
                                text = { Text("Jump to page") },
                                leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMenu = false
                                    showGoToPageDialog = true
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share question paper") },
                            leadingIcon = { Icon(AppIcons.Share, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                showMenu = false
                                QuestionShareManager.sharePaperDocumentOrStrand(context, paper.paperPdfPath, paper.name)
                            }
                        )
                        if (!paper.memoPdfPath.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Share memo") },
                                leadingIcon = { Icon(AppIcons.Share, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMenu = false
                                    QuestionShareManager.sharePaperDocumentOrStrand(context, paper.memoPdfPath, "${paper.name} - Memo")
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Move to Trash", color = DangerRed) },
                            leadingIcon = { Icon(AppIcons.Delete, contentDescription = null, tint = DangerRed) },
                            onClick = {
                                showMenu = false
                                showDeleteDialog = true
                            }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (hasMemo) {
                            activeTab = if (activeTab == PaperViewerTab.PAPER) {
                                PaperViewerTab.MEMO
                            } else {
                                PaperViewerTab.PAPER
                            }
                        } else {
                            isTimerRunning = false
                            showCompletionSheet = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("paper_toggle_memo_button")
                ) {
                    Text(
                        text = when {
                            !hasMemo -> "Finish paper"
                            activeTab == PaperViewerTab.PAPER -> "View memo"
                            else -> "Back to paper"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // Completion ModalBottomSheet (Page 15)
    if (showCompletionSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val diffSeconds = abs(targetSeconds - elapsedSeconds)
        val diffMinutes = (diffSeconds / 60).coerceAtLeast(0)
        val finishedEarly = elapsedSeconds <= targetSeconds
        val ratio = (elapsedSeconds.toFloat() / targetSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

        ModalBottomSheet(
            onDismissRequest = { showCompletionSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (finishedEarly) LightSuccess else LightDanger
                ) {
                    Text(
                        text = if (finishedEarly) "Finished early" else "Finished overtime",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (finishedEarly) SuccessGreen else DangerRed,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Time taken",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatClockHMS(elapsedSeconds),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Allowed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatClockHMS(targetSeconds),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { ratio },
                        color = if (finishedEarly) SuccessGreen else DangerRed,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                    )
                    Text(
                        text = if (finishedEarly) {
                            "$diffMinutes min spare"
                        } else {
                            "$diffMinutes min over"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (finishedEarly) SuccessGreen else DangerRed
                    )
                }

                if (hasMemo) {
                    Button(
                        onClick = {
                            onRecordAttempt(paper.id, elapsedSeconds)
                            showCompletionSheet = false
                            activeTab = PaperViewerTab.MEMO
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("completion_mark_memo_button")
                    ) {
                        Text("Mark with the memo", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        onRecordAttempt(paper.id, elapsedSeconds)
                        showCompletionSheet = false
                        Toast.makeText(context, "Attempt saved", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("completion_save_attempt_button")
                ) {
                    Text("Save attempt", fontWeight = FontWeight.Bold, color = DeepTeal)
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    if (showGoToPageDialog && totalPages > 0) {
        PaperGoToPageWheelDialog(
            currentPage = currentPageIndex + 1,
            totalPages = totalPages,
            onDismiss = { showGoToPageDialog = false },
            onSelectPage = { oneBased ->
                showGoToPageDialog = false
                scope.launch {
                    listState.scrollToItem((oneBased - 1).coerceIn(0, totalPages - 1))
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Move \"${paper.name}\" to Trash?", fontWeight = FontWeight.Bold) },
            text = { Text("This paper will move to Trash. You can restore it anytime from Settings > Trash.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeletePaper(paper.id)
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Move to Trash", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Keep")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun PaperSegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) DeepTeal else Color.Transparent,
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun PaperPdfPageItem(
    session: PdfDocumentSession,
    pageIndex: Int,
    aspectRatio: Float,
    renderWidthPx: Int,
    colorFilter: ColorFilter?,
    sheetBackground: Color,
    warmScrim: Color?
) {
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
                    session.renderPage(pageIndex, renderWidthPx) { isActive }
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
            .background(sheetBackground),
        contentAlignment = Alignment.Center
    ) {
        val loaded = imageBitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = "Page ${pageIndex + 1}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillWidth,
                colorFilter = colorFilter
            )
            if (warmScrim != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(warmScrim)
                )
            }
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
                    modifier = Modifier.heightIn(min = 48.dp)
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
private fun PaperGoToPageWheelDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Jump to Page",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeightDp * 3),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DeepTeal.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeightDp)
                    ) {}
                    LazyColumn(
                        state = wheelState,
                        flingBehavior = snapFling,
                        contentPadding = PaddingValues(vertical = itemHeightDp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(totalPages) { idx ->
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
                                    text = "Page $pageNum of $totalPages",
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
            Button(
                onClick = { onSelectPage(centeredPage) },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Go to Page $centeredPage", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

private fun formatClockHMS(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

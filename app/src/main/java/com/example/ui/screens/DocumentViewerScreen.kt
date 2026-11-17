package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.CropEngine
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImagePage
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.SavedCropResult
import com.example.ui.components.CropCanvasOverlay
import com.example.ui.components.CropPreviewDialog
import com.example.ui.components.CropToolMode
import com.example.ui.components.DestinationSelectorDialog
import com.example.ui.components.ImportSourceSelectorDialog
import com.example.ui.components.PageCleanupDialog
import com.example.ui.components.PageManagerDialog
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class DocumentSlot {
    PAPER,
    MEMO
}

enum class GuidedCropStep {
    CROP_QUESTION,
    CROP_ANSWER,
    REPLACING_CROP
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    subjectId: Long,
    topics: List<TopicEntity>,
    targetTopicId: Long?,
    initialDocUri: Uri?,
    initialDocUris: List<Uri>? = null,
    replaceQuestionId: Long? = null,
    isReplacingAnswer: Boolean = false,
    allSubjects: List<SubjectEntity> = emptyList(),
    onBack: () -> Unit,
    onSaveQuestion: (topicId: Long, qCropPath: String, aCropPath: String?, label: String?) -> Unit,
    onReplaceCrop: (questionId: Long, cropPath: String, isAnswer: Boolean) -> Unit,
    onAddNewTopic: (name: String) -> Unit,
    onQuickAdd: () -> Unit,
    onCheckDuplicate: suspend (subjectId: Long, hash: String) -> Boolean = { _, _ -> false },
    onSaveDestination: (subjectId: Long, topicId: Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Destination First State
    var currentSubjectId by rememberSaveable { mutableLongStateOf(subjectId) }
    var currentTopicId by rememberSaveable {
        mutableLongStateOf(targetTopicId ?: topics.firstOrNull()?.id ?: 0L)
    }
    var showDestinationDialog by remember { mutableStateOf(false) }

    // Keep destination updated when topics load
    LaunchedEffect(topics, targetTopicId) {
        if (currentTopicId == 0L && topics.isNotEmpty()) {
            currentTopicId = targetTopicId ?: topics.first().id
        }
    }

    val currentTopicName = remember(topics, currentTopicId) {
        topics.firstOrNull { it.id == currentTopicId }?.name ?: "Topic"
    }
    val currentSubjectName = remember(allSubjects, currentSubjectId) {
        allSubjects.firstOrNull { it.id == currentSubjectId }?.name ?: "Subject"
    }

    // Slots: Paper and Memo (Answer)
    var activeSlot by remember { mutableStateOf(DocumentSlot.PAPER) }

    val paperRenderer = remember { DocumentRenderer(context) }
    val memoRenderer = remember { DocumentRenderer(context) }

    DisposableEffect(Unit) {
        onDispose {
            paperRenderer.close()
            memoRenderer.close()
        }
    }

    // Page state per slot
    var paperPageIndex by remember { mutableIntStateOf(0) }
    var memoPageIndex by remember { mutableIntStateOf(0) }

    val activeRenderer = if (activeSlot == DocumentSlot.PAPER) paperRenderer else memoRenderer
    val currentPageIndex = if (activeSlot == DocumentSlot.PAPER) paperPageIndex else memoPageIndex

    fun setCurrentPageIndex(index: Int) {
        if (activeSlot == DocumentSlot.PAPER) {
            paperPageIndex = index
        } else {
            memoPageIndex = index
        }
    }

    var isLoadingDocument by remember { mutableStateOf(false) }
    var passwordProtectedError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Zoom and Pan
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // Crop Selection
    var toolMode by remember { mutableStateOf(CropToolMode.RECTANGLE) }
    var rectCrop by remember { mutableStateOf<ComposeRect?>(null) }
    val lassoPoints = remember { mutableStateListOf<Offset>() }
    val lassoHistory = remember { mutableStateListOf<List<Offset>>() }

    // Guided linking flow
    var guidedStep by remember {
        mutableStateOf<GuidedCropStep>(
            if (replaceQuestionId != null) GuidedCropStep.REPLACING_CROP else GuidedCropStep.CROP_QUESTION
        )
    }

    var pendingQuestionBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingAnswerBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingQuestionHash by remember { mutableStateOf<String?>(null) }
    var lastSavedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var currentQuestionLabel by remember { mutableStateOf("") }

    // Dialogs & Modals
    var showSourceSelector by remember {
        mutableStateOf(initialDocUri == null && (initialDocUris == null || initialDocUris.isEmpty()))
    }
    var sourceSelectorTargetSlot by remember { mutableStateOf(DocumentSlot.PAPER) }

    var previewCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showSaveConfirmDialog by remember { mutableStateOf(false) }
    var showSaveWithoutAnswerPrompt by remember { mutableStateOf(false) }
    var showDuplicateWarningDialog by remember { mutableStateOf(false) }
    var duplicatePendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var showPageManagerDialog by remember { mutableStateOf(false) }
    var showPageCleanupDialog by remember { mutableStateOf(false) }
    var cleanupPageIndex by remember { mutableIntStateOf(0) }
    var showJumpPageDialog by remember { mutableStateOf(false) }
    var jumpPageInput by remember { mutableStateOf("") }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Function to render active page bitmap
    fun renderActivePage(pageIdx: Int) {
        isLoadingDocument = true
        rectCrop = null
        lassoPoints.clear()
        lassoHistory.clear()
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                activeRenderer.renderPage(pageIdx, scale = 2.0f)
            }
            currentBitmap = bmp
            isLoadingDocument = false
        }
    }

    // Function to load a document into the active slot
    fun loadDocumentsIntoSlot(slot: DocumentSlot, uris: List<Uri>) {
        if (uris.isEmpty()) return
        isLoadingDocument = true
        passwordProtectedError = false
        errorMessage = null

        val targetRenderer = if (slot == DocumentSlot.PAPER) paperRenderer else memoRenderer

        scope.launch {
            withContext(Dispatchers.IO) {
                val result = if (uris.size == 1) {
                    targetRenderer.openDocument(uris.first())
                } else {
                    targetRenderer.openImages(uris)
                }

                when (result) {
                    is DocumentLoadResult.Success -> {
                        withContext(Dispatchers.Main) {
                            if (slot == DocumentSlot.PAPER) {
                                paperPageIndex = 0
                            } else {
                                memoPageIndex = 0
                            }
                            activeSlot = slot
                            renderActivePage(0)
                        }
                    }
                    is DocumentLoadResult.PasswordProtected -> {
                        withContext(Dispatchers.Main) {
                            isLoadingDocument = false
                            passwordProtectedError = true
                        }
                    }
                    is DocumentLoadResult.Error -> {
                        withContext(Dispatchers.Main) {
                            isLoadingDocument = false
                            errorMessage = result.message
                        }
                    }
                }
            }
        }
    }

    // Initial load
    LaunchedEffect(Unit) {
        if (initialDocUris != null && initialDocUris.isNotEmpty()) {
            loadDocumentsIntoSlot(DocumentSlot.PAPER, initialDocUris)
        } else if (initialDocUri != null) {
            loadDocumentsIntoSlot(DocumentSlot.PAPER, listOf(initialDocUri))
        }
    }

    // Handle switching between Paper and Memo slot
    fun switchSlot(newSlot: DocumentSlot) {
        if (activeSlot == newSlot) return
        activeSlot = newSlot
        rectCrop = null
        lassoPoints.clear()
        lassoHistory.clear()
        if (activeRenderer.pageCount == 0) {
            // Prompt user to load document for this slot
            sourceSelectorTargetSlot = newSlot
            showSourceSelector = true
        } else {
            renderActivePage(currentPageIndex)
        }
    }

    // Helper: auto-generate crop from current selection
    fun getCurrentCropBitmap(): Bitmap? {
        val sourceBmp = currentBitmap ?: return null
        return if (toolMode == CropToolMode.LASSO && lassoPoints.size >= 3) {
            CropEngine.cropLasso(sourceBmp, lassoPoints)
        } else if (rectCrop != null) {
            CropEngine.cropRectangle(sourceBmp, rectCrop!!)
        } else {
            null
        }
    }

    // Helper: Finalize save to DB and UI state
    fun finalizeSave(qPath: String, aPath: String?, isSaveAndNext: Boolean) {
        val labelToSave = currentQuestionLabel.trim().ifBlank {
            ImageProcessingUtils.suggestNextLabel(lastSavedLabel)
        }
        onSaveQuestion(currentTopicId, qPath, aPath, labelToSave)
        onSaveDestination(currentSubjectId, currentTopicId)

        lastSavedLabel = labelToSave
        currentQuestionLabel = ImageProcessingUtils.suggestNextLabel(labelToSave)

        // Clear only crops, preserve document and page/zoom!
        pendingQuestionBitmap = null
        pendingAnswerBitmap = null
        pendingQuestionHash = null
        rectCrop = null
        lassoPoints.clear()
        lassoHistory.clear()
        guidedStep = GuidedCropStep.CROP_QUESTION

        Toast.makeText(context, "Question saved! ($labelToSave)", Toast.LENGTH_SHORT).show()

        if (!isSaveAndNext) {
            onBack()
        }
    }

    // Helper: Execute save question to DB & WebP
    fun executeSaveQuestion(isSaveAndNext: Boolean) {
        val qBmp = pendingQuestionBitmap
        if (qBmp == null) {
            Toast.makeText(context, "Please crop a question first", Toast.LENGTH_SHORT).show()
            return
        }

        val aBmp = pendingAnswerBitmap
        val imagesDir = File(context.filesDir, "question_vault")

        scope.launch {
            val qResult: SavedCropResult? = withContext(Dispatchers.IO) {
                CropEngine.saveCropToWebP(imagesDir, qBmp, "q_crop")
            }
            val aResult: SavedCropResult? = withContext(Dispatchers.IO) {
                aBmp?.let { CropEngine.saveCropToWebP(imagesDir, it, "a_crop") }
            }

            if (qResult != null) {
                // Duplicate check against questions in this subject
                val isDuplicate = withContext(Dispatchers.IO) {
                    onCheckDuplicate(currentSubjectId, qResult.sha256Hash)
                }

                if (isDuplicate) {
                    // Prompt warning
                    duplicatePendingAction = {
                        finalizeSave(qResult.filePath, aResult?.filePath, isSaveAndNext)
                    }
                    showDuplicateWarningDialog = true
                } else {
                    finalizeSave(qResult.filePath, aResult?.filePath, isSaveAndNext)
                }
            } else {
                Toast.makeText(context, "Failed to save cropped question", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Persistent Save button click handler
    fun onPersistentSaveClicked(isSaveAndNext: Boolean) {
        // If user has drawn a crop on screen right now but hasn't finalized step
        if (pendingQuestionBitmap == null) {
            val currentDrawnCrop = getCurrentCropBitmap()
            if (currentDrawnCrop != null) {
                pendingQuestionBitmap = currentDrawnCrop
                rectCrop = null
                lassoPoints.clear()
            }
        }

        if (pendingQuestionBitmap == null) {
            Toast.makeText(context, "Crop the question on this page first", Toast.LENGTH_SHORT).show()
            return
        }

        // If answer is missing, prompt user
        if (pendingAnswerBitmap == null && guidedStep == GuidedCropStep.CROP_QUESTION) {
            showSaveWithoutAnswerPrompt = true
            return
        }

        executeSaveQuestion(isSaveAndNext)
    }

    BackHandler {
        if (showSaveConfirmDialog) {
            showSaveConfirmDialog = false
        } else if (showPageManagerDialog) {
            showPageManagerDialog = false
        } else if (showPageCleanupDialog) {
            showPageCleanupDialog = false
        } else if (previewCropBitmap != null) {
            previewCropBitmap = null
        } else {
            onBack()
        }
    }

    Scaffold(
        containerColor = OffWhiteBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        // Destination Header ("Subject > Topic [Change]")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showDestinationDialog = true }
                                .padding(vertical = 2.dp)
                                .testTag("destination_header_button")
                        ) {
                            Text(
                                text = "$currentSubjectName > $currentTopicName",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = DeepTeal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = DeepTeal.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }

                        // Document slot & page counter
                        Text(
                            text = "${if (activeSlot == DocumentSlot.PAPER) "Paper" else "Memo"}: Page ${currentPageIndex + 1} of ${activeRenderer.pageCount.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("doc_viewer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Slot Toggle: Paper vs Memo
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (activeSlot == DocumentSlot.PAPER) DeepTeal else Color.Transparent,
                            modifier = Modifier
                                .clickable { switchSlot(DocumentSlot.PAPER) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("tab_paper_slot")
                        ) {
                            Text(
                                text = "Paper",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (activeSlot == DocumentSlot.PAPER) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (activeSlot == DocumentSlot.MEMO) WarmAmber else Color.Transparent,
                            modifier = Modifier
                                .clickable { switchSlot(DocumentSlot.MEMO) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("tab_memo_slot")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Memo",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (activeSlot == DocumentSlot.MEMO) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pendingAnswerBitmap != null) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Answer captured",
                                        tint = if (activeSlot == DocumentSlot.MEMO) Color.White else WarmAmber,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    // Persistent Save & Save & Next Buttons
                    val canSave = pendingQuestionBitmap != null || rectCrop != null || lassoPoints.size >= 3

                    Button(
                        onClick = { onPersistentSaveClicked(isSaveAndNext = false) },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("persistent_save_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }

                    // More Menu (Jump to Page, Switch Doc, Clean Page, Page Manager)
                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.testTag("doc_viewer_more_button")
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                        }

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Save & Next Question") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMoreMenu = false
                                    onPersistentSaveClicked(isSaveAndNext = true)
                                }
                            )

                            if (!activeRenderer.isPdf && activeRenderer.pageCount > 0) {
                                DropdownMenuItem(
                                    text = { Text("Page Manager (${activeRenderer.pageCount} pages)") },
                                    leadingIcon = { Icon(Icons.Default.ViewCarousel, contentDescription = null, tint = DeepTeal) },
                                    onClick = {
                                        showMoreMenu = false
                                        showPageManagerDialog = true
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text("Clean Up Page (Filters & Perspective)") },
                                    leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = WarmAmber) },
                                    onClick = {
                                        showMoreMenu = false
                                        cleanupPageIndex = currentPageIndex
                                        showPageCleanupDialog = true
                                    }
                                )
                            }

                            DropdownMenuItem(
                                text = { Text("Switch / Open Another File") },
                                leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showMoreMenu = false
                                    sourceSelectorTargetSlot = activeSlot
                                    showSourceSelector = true
                                }
                            )

                            if (activeRenderer.pageCount > 1) {
                                DropdownMenuItem(
                                    text = { Text("Jump to Page...") },
                                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        jumpPageInput = (currentPageIndex + 1).toString()
                                        showJumpPageDialog = true
                                    }
                                )
                            }

                            DropdownMenuItem(
                                text = { Text("Finish & Return to Topic") },
                                leadingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    onBack()
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.testTag("doc_viewer_top_bar")
            )
        },
        bottomBar = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // 1. Screenshot Quick-Trim Banner (if detected screenshot)
                    val activePageInfo = activeRenderer.getImagePage(currentPageIndex)
                    if (activePageInfo != null && activePageInfo.isScreenshot && !activePageInfo.isAutoTrimmed) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = WarmAmber.copy(alpha = 0.15f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Screenshot, contentDescription = null, tint = WarmAmber, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Screenshot detected: Trim status & nav bars?",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Button(
                                    onClick = {
                                        activeRenderer.updateImagePage(currentPageIndex, activePageInfo.copy(isAutoTrimmed = true))
                                        renderActivePage(currentPageIndex)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("one_tap_trim_screenshot_button")
                                ) {
                                    Text("Trim Now", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    // 2. Guided Step Banner
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (guidedStep == GuidedCropStep.CROP_QUESTION) TealContainer else WarmAmber.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = when (guidedStep) {
                                        GuidedCropStep.CROP_QUESTION -> "STEP A: CROP QUESTION"
                                        GuidedCropStep.CROP_ANSWER -> "STEP B: CROP ANSWER"
                                        GuidedCropStep.REPLACING_CROP -> "REPLACING CROP"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (guidedStep == GuidedCropStep.CROP_QUESTION) DeepTeal else WarmAmber,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (toolMode == CropToolMode.LASSO) "Draw outline" else if (toolMode == CropToolMode.RECTANGLE) "Drag box" else "Pinch zoom",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (guidedStep == GuidedCropStep.CROP_ANSWER) {
                                Text(
                                    text = "Add Answer Later →",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = WarmAmber,
                                    modifier = Modifier
                                        .clickable {
                                            pendingAnswerBitmap = null
                                            executeSaveQuestion(isSaveAndNext = false)
                                        }
                                        .padding(4.dp)
                                        .testTag("skip_answer_crop_button")
                                )
                            }
                        }
                    }

                    // 3. Toolbar Row (Tools & Fast Rotation)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Tool Switchers: Pan / Rect / Lasso
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalButton(
                                onClick = { toolMode = CropToolMode.PAN_ZOOM },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (toolMode == CropToolMode.PAN_ZOOM) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (toolMode == CropToolMode.PAN_ZOOM) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("tool_pan_zoom")
                            ) {
                                Icon(Icons.Default.PanTool, contentDescription = "Pan/Zoom", modifier = Modifier.size(16.dp))
                            }

                            FilledTonalButton(
                                onClick = { toolMode = CropToolMode.RECTANGLE },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (toolMode == CropToolMode.RECTANGLE) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (toolMode == CropToolMode.RECTANGLE) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("tool_rect_crop")
                            ) {
                                Icon(Icons.Default.CropSquare, contentDescription = "Rectangle Crop", modifier = Modifier.size(16.dp))
                            }

                            FilledTonalButton(
                                onClick = { toolMode = CropToolMode.LASSO },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (toolMode == CropToolMode.LASSO) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (toolMode == CropToolMode.LASSO) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("tool_lasso_crop")
                            ) {
                                Icon(Icons.Default.Gesture, contentDescription = "Lasso Crop", modifier = Modifier.size(16.dp))
                            }

                            if (toolMode == CropToolMode.LASSO && lassoPoints.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        if (lassoHistory.isNotEmpty()) {
                                            lassoPoints.clear()
                                            val prev = lassoHistory.removeAt(lassoHistory.lastIndex)
                                            lassoPoints.addAll(prev)
                                        } else {
                                            lassoPoints.clear()
                                        }
                                    },
                                    modifier = Modifier.testTag("undo_lasso_button")
                                ) {
                                    Icon(Icons.Default.Undo, contentDescription = "Undo", tint = DeepTeal)
                                }

                                IconButton(
                                    onClick = {
                                        lassoPoints.clear()
                                        lassoHistory.clear()
                                    },
                                    modifier = Modifier.testTag("clear_lasso_button")
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = DangerRed)
                                }
                            }

                            // 90° Rotate Buttons for Image pages
                            if (!activeRenderer.isPdf && activeRenderer.pageCount > 0) {
                                IconButton(
                                    onClick = {
                                        activeRenderer.rotateImagePage(currentPageIndex, clockwise = false)
                                        renderActivePage(currentPageIndex)
                                    },
                                    modifier = Modifier.testTag("quick_rotate_left_button")
                                ) {
                                    Icon(Icons.Default.RotateLeft, contentDescription = "Rotate 90 Left", tint = DeepTeal)
                                }

                                IconButton(
                                    onClick = {
                                        activeRenderer.rotateImagePage(currentPageIndex, clockwise = true)
                                        renderActivePage(currentPageIndex)
                                    },
                                    modifier = Modifier.testTag("quick_rotate_right_button")
                                ) {
                                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90 Right", tint = DeepTeal)
                                }
                            }
                        }

                        // Preview & Confirm Crop Button
                        Button(
                            onClick = {
                                val cropped = getCurrentCropBitmap()
                                if (cropped != null) {
                                    previewCropBitmap = cropped
                                } else {
                                    Toast.makeText(context, "Draw a rectangle or outline to crop first", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("preview_crop_button")
                        ) {
                            Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Preview Crop")
                        }
                    }

                    // 4. Page Navigation & Page Manager Row
                    if (activeRenderer.pageCount > 1) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (currentPageIndex > 0) {
                                        setCurrentPageIndex(currentPageIndex - 1)
                                        renderActivePage(currentPageIndex)
                                    }
                                },
                                enabled = currentPageIndex > 0,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("prev_page_button")
                            ) {
                                Icon(Icons.Default.ArrowBackIosNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Prev Page")
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Page ${currentPageIndex + 1} / ${activeRenderer.pageCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )

                                if (!activeRenderer.isPdf) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = DeepTeal.copy(alpha = 0.1f),
                                        modifier = Modifier
                                            .clickable { showPageManagerDialog = true }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "Manage",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepTeal
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (currentPageIndex < activeRenderer.pageCount - 1) {
                                        setCurrentPageIndex(currentPageIndex + 1)
                                        renderActivePage(currentPageIndex)
                                    }
                                },
                                enabled = currentPageIndex < activeRenderer.pageCount - 1,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("next_page_button")
                            ) {
                                Text("Next Page")
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.Default.ArrowForwardIos, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFFE2E8F0)),
            contentAlignment = Alignment.Center
        ) {
            if (isLoadingDocument) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = DeepTeal)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Rendering page with full crispness...",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else if (currentBitmap != null) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = currentBitmap!!.asImageBitmap(),
                            contentDescription = "Document Page",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )

                        // Interactive Crop Canvas Overlay
                        CropCanvasOverlay(
                            mode = toolMode,
                            scale = scale,
                            offset = offset,
                            onTransform = { zoomDelta, panDelta ->
                                scale = (scale * zoomDelta).coerceIn(1f, 5f)
                                offset = if (scale > 1f) offset + panDelta else Offset.Zero
                            },
                            currentRect = rectCrop,
                            onRectChanged = { rectCrop = it },
                            lassoPoints = lassoPoints,
                            onLassoPointAdded = { pt ->
                                lassoPoints.add(pt)
                            },
                            onLassoFinished = {
                                if (lassoPoints.isNotEmpty()) {
                                    lassoHistory.add(lassoPoints.toList())
                                }
                            }
                        )
                    }
                }
            } else if (errorMessage != null) {
                Card(
                    modifier = Modifier.padding(24.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Error Loading Document", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = DangerRed)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(errorMessage ?: "", textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { showSourceSelector = true }) { Text("Choose Another File") }
                    }
                }
            }
        }
    }

    // 1. Password Protected PDF Warning Dialog
    if (passwordProtectedError) {
        AlertDialog(
            onDismissRequest = { passwordProtectedError = false },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = DangerRed) },
            title = { Text("Password-Protected PDF") },
            text = {
                Text(
                    text = "This document is encrypted with a password. Please unlock it using a PDF tool or export an unencrypted copy to import questions into StudyVault.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        passwordProtectedError = false
                        showSourceSelector = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Choose Another File")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { passwordProtectedError = false; onBack() }) {
                    Text("Exit")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // 2. Crop Preview Dialog
    previewCropBitmap?.let { bmp ->
        CropPreviewDialog(
            bitmap = bmp,
            title = when (guidedStep) {
                GuidedCropStep.CROP_QUESTION -> "Question Crop Preview"
                GuidedCropStep.CROP_ANSWER -> "Answer Crop Preview"
                GuidedCropStep.REPLACING_CROP -> "Confirm Replacement Crop"
            },
            confirmLabel = when (guidedStep) {
                GuidedCropStep.CROP_QUESTION -> "Set as Question (Next: Crop Answer)"
                GuidedCropStep.CROP_ANSWER -> "Set as Answer"
                GuidedCropStep.REPLACING_CROP -> "Save Replacement"
            },
            onDismiss = { previewCropBitmap = null },
            onConfirm = {
                val imagesDir = File(context.filesDir, "question_vault")
                when (guidedStep) {
                    GuidedCropStep.CROP_QUESTION -> {
                        pendingQuestionBitmap = bmp
                        previewCropBitmap = null
                        rectCrop = null
                        lassoPoints.clear()
                        guidedStep = GuidedCropStep.CROP_ANSWER
                        Toast.makeText(context, "Question crop captured! Now crop answer (switch to Memo slot if needed).", Toast.LENGTH_LONG).show()
                    }
                    GuidedCropStep.CROP_ANSWER -> {
                        pendingAnswerBitmap = bmp
                        previewCropBitmap = null
                        rectCrop = null
                        lassoPoints.clear()
                        Toast.makeText(context, "Answer crop captured! Tap 'Save' or 'Save & Next' above.", Toast.LENGTH_SHORT).show()
                    }
                    GuidedCropStep.REPLACING_CROP -> {
                        val path = CropEngine.saveCropToInternalStorage(imagesDir, bmp, "replaced")
                        if (path != null && replaceQuestionId != null) {
                            onReplaceCrop(replaceQuestionId, path, isReplacingAnswer)
                        }
                        previewCropBitmap = null
                    }
                }
            }
        )
    }

    // 3. Prompt when saving without answer
    if (showSaveWithoutAnswerPrompt) {
        AlertDialog(
            onDismissRequest = { showSaveWithoutAnswerPrompt = false },
            title = { Text("Save Without Answer?") },
            text = {
                Text("No answer crop has been captured yet. You can attach an answer memo later or crop it now.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveWithoutAnswerPrompt = false
                        executeSaveQuestion(isSaveAndNext = false)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Save Without Answer")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showSaveWithoutAnswerPrompt = false
                        guidedStep = GuidedCropStep.CROP_ANSWER
                        // If Memo slot exists, switch to it
                        if (memoRenderer.pageCount > 0) {
                            switchSlot(DocumentSlot.MEMO)
                        }
                    }
                ) {
                    Text("Crop Answer Now")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // 4. Duplicate Warning Dialog
    if (showDuplicateWarningDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateWarningDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Duplicate Question Detected") },
            text = {
                Text("This looks like a duplicate. An identical question crop already exists in this subject. Save anyway?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateWarningDialog = false
                        duplicatePendingAction?.invoke()
                        duplicatePendingAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WarmAmber)
                ) {
                    Text("Save Anyway")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showDuplicateWarningDialog = false
                        duplicatePendingAction = null
                    }
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // 5. Jump to Page Dialog
    if (showJumpPageDialog) {
        AlertDialog(
            onDismissRequest = { showJumpPageDialog = false },
            title = { Text("Jump to Page (1 - ${activeRenderer.pageCount})") },
            text = {
                OutlinedTextField(
                    value = jumpPageInput,
                    onValueChange = { jumpPageInput = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = (jumpPageInput.toIntOrNull() ?: 1) - 1
                        if (target in 0 until activeRenderer.pageCount) {
                            setCurrentPageIndex(target)
                            renderActivePage(target)
                        }
                        showJumpPageDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showJumpPageDialog = false }) { Text("Cancel") }
            }
        )
    }

    // 6. Destination Selector Dialog (Subject > Topic)
    if (showDestinationDialog) {
        DestinationSelectorDialog(
            subjects = allSubjects,
            topicsForSubject = topics,
            selectedSubjectId = currentSubjectId,
            selectedTopicId = currentTopicId,
            onSubjectSelected = { newSubId -> currentSubjectId = newSubId },
            onTopicSelected = { newTopId -> currentTopicId = newTopId },
            onAddNewTopic = onAddNewTopic,
            onConfirm = { sId, tId ->
                currentSubjectId = sId
                currentTopicId = tId
                onSaveDestination(sId, tId)
                showDestinationDialog = false
            },
            onDismiss = { showDestinationDialog = false }
        )
    }

    // 7. Page Manager Dialog (for multi-image documents)
    if (showPageManagerDialog && !activeRenderer.isPdf) {
        PageManagerDialog(
            pages = activeRenderer.imagePages,
            currentPageIndex = currentPageIndex,
            onSelectPage = { idx ->
                setCurrentPageIndex(idx)
                renderActivePage(idx)
                showPageManagerDialog = false
            },
            onMovePage = { from, to ->
                activeRenderer.moveImagePage(from, to)
                renderActivePage(currentPageIndex.coerceIn(0, activeRenderer.pageCount - 1))
            },
            onRotatePage = { idx, clockwise ->
                activeRenderer.rotateImagePage(idx, clockwise)
                if (idx == currentPageIndex) {
                    renderActivePage(idx)
                }
            },
            onDeletePage = { idx ->
                activeRenderer.removeImagePage(idx)
                val newIdx = currentPageIndex.coerceIn(0, (activeRenderer.pageCount - 1).coerceAtLeast(0))
                setCurrentPageIndex(newIdx)
                renderActivePage(newIdx)
            },
            onOpenCleanup = { idx ->
                cleanupPageIndex = idx
                showPageCleanupDialog = true
            },
            onAddMorePages = {
                sourceSelectorTargetSlot = activeSlot
                showSourceSelector = true
            },
            onDismiss = { showPageManagerDialog = false }
        )
    }

    // 8. Page Cleanup Dialog (4-corner perspective, filters, sliders)
    if (showPageCleanupDialog && !activeRenderer.isPdf) {
        val pageToClean = activeRenderer.getImagePage(cleanupPageIndex)
        if (pageToClean != null && currentBitmap != null) {
            PageCleanupDialog(
                page = pageToClean,
                baseBitmap = currentBitmap!!,
                onSave = { updatedPage ->
                    activeRenderer.updateImagePage(cleanupPageIndex, updatedPage)
                    renderActivePage(cleanupPageIndex)
                    showPageCleanupDialog = false
                    Toast.makeText(context, "Page cleanup applied!", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showPageCleanupDialog = false }
            )
        }
    }

    // 9. Source Selector Dialog
    if (showSourceSelector) {
        ImportSourceSelectorDialog(
            slotTitle = if (sourceSelectorTargetSlot == DocumentSlot.PAPER) "Paper (Questions)" else "Memo (Answers)",
            onDismiss = {
                showSourceSelector = false
                if (activeRenderer.pageCount == 0 && onBack != null) {
                    onBack()
                }
            },
            onDocumentsSelected = { uris ->
                showSourceSelector = false
                loadDocumentsIntoSlot(sourceSelectorTargetSlot, uris)
            },
            onQuickAddSelected = {
                showSourceSelector = false
                onQuickAdd()
            }
        )
    }
}

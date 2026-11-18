package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.DocumentLoadResult
import com.example.data.DataModule
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImportCacheManager
import com.example.data.util.PageStitcher
import com.example.data.util.SavedCropResult
import com.example.ui.components.DestinationSelectorDialog
import com.example.ui.components.ImportSourceSelectorDialog
import com.example.ui.components.VerticalTrimPreview
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File

private const val IMPORT_LOG_TAG = "ImportEngine"

enum class PageSelectionStep {
    QUESTION_PAGES,
    ANSWER_PAGES,
    REVIEW_AND_SAVE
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
    getTopicsForSubject: ((Long) -> Flow<List<TopicEntity>>)? = null,
    onBack: () -> Unit,
    onSaveQuestion: (subjectId: Long, topicId: Long, qCropPath: String, aCropPath: String?, label: String?) -> Unit,
    onReplaceCrop: (questionId: Long, cropPath: String, isAnswer: Boolean) -> Unit,
    onAddNewTopic: (subjectId: Long, name: String) -> Unit,
    onCheckDuplicate: suspend (subjectId: Long, hash: String) -> Boolean = { _, _ -> false },
    onSaveDestination: (subjectId: Long, topicId: Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Destination State (survives rotation & process death)
    var currentSubjectId by rememberSaveable { mutableLongStateOf(subjectId) }
    var currentTopicId by rememberSaveable {
        mutableLongStateOf(targetTopicId ?: topics.firstOrNull()?.id ?: 0L)
    }
    var showDestinationDialog by remember { mutableStateOf(false) }

    val activeTopics by remember(currentSubjectId, topics) {
        getTopicsForSubject?.invoke(currentSubjectId) ?: flowOf(topics)
    }.collectAsStateWithLifecycle(initialValue = topics)

    LaunchedEffect(activeTopics, currentSubjectId, targetTopicId) {
        if (activeTopics.isNotEmpty() && activeTopics.none { it.id == currentTopicId }) {
            currentTopicId = if (currentSubjectId == subjectId && targetTopicId != null) {
                targetTopicId
            } else {
                activeTopics.first().id
            }
        }
    }

    val currentTopicName = remember(activeTopics, currentTopicId) {
        activeTopics.firstOrNull { it.id == currentTopicId }?.name ?: "Topic"
    }
    val currentSubjectName = remember(allSubjects, currentSubjectId) {
        allSubjects.firstOrNull { it.id == currentSubjectId }?.name ?: "Subject"
    }

    // 3-Step Flow State (survives rotation & process death)
    var currentStepName by rememberSaveable {
        mutableStateOf(
            if (replaceQuestionId != null && isReplacingAnswer) {
                PageSelectionStep.ANSWER_PAGES.name
            } else {
                PageSelectionStep.QUESTION_PAGES.name
            }
        )
    }
    val currentStep = remember(currentStepName) {
        runCatching { PageSelectionStep.valueOf(currentStepName) }
            .getOrDefault(PageSelectionStep.QUESTION_PAGES)
    }

    fun goToStep(step: PageSelectionStep) {
        currentStepName = step.name
    }

    // Cached Document Paths (survives rotation & process death)
    val stringListSaver = listSaver<List<String>, String>(
        save = { it },
        restore = { it }
    )
    val intListSaver = listSaver<List<Int>, Int>(
        save = { it },
        restore = { it }
    )

    var paperCachedPaths by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    var paperIsPdf by rememberSaveable { mutableStateOf(false) }
    var memoCachedPaths by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    var memoIsPdf by rememberSaveable { mutableStateOf(false) }

    // Ordered tapped page indices (1, 2, 3...)
    var selectedQuestionPages by rememberSaveable(stateSaver = intListSaver) { mutableStateOf(emptyList()) }
    var selectedAnswerPages by rememberSaveable(stateSaver = intListSaver) { mutableStateOf(emptyList()) }
    var answerSkipped by rememberSaveable { mutableStateOf(false) }

    // Vertical Trim Fractions per strand
    var qTrimTop by rememberSaveable { mutableFloatStateOf(0f) }
    var qTrimBottom by rememberSaveable { mutableFloatStateOf(1f) }
    var aTrimTop by rememberSaveable { mutableFloatStateOf(0f) }
    var aTrimBottom by rememberSaveable { mutableFloatStateOf(1f) }

    // Label & Post-Save State
    var lastSavedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var labelInput by rememberSaveable { mutableStateOf("") }
    var showPostSaveDialog by rememberSaveable { mutableStateOf(false) }

    // Document Renderers
    val paperRenderer = remember { DataModule.provideDocumentRenderer(context) }
    val memoRenderer = remember { DataModule.provideDocumentRenderer(context) }
    var paperDocVersion by remember { mutableIntStateOf(0) }
    var memoDocVersion by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            paperRenderer.close()
            memoRenderer.close()
            val isRotating = (context as? android.app.Activity)?.isChangingConfigurations == true
            if (!isRotating) {
                ImportCacheManager.clearImportCache(context)
            }
        }
    }

    var isLoadingDocument by remember { mutableStateOf(false) }
    var loadingMessage by remember { mutableStateOf("Preparing document pages...") }
    var isStitchingPreview by remember { mutableStateOf(false) }
    var isSavingPages by remember { mutableStateOf(false) }
    var passwordProtectedError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Step 3 Preview Files
    var qPreviewFile by remember { mutableStateOf<File?>(null) }
    var aPreviewFile by remember { mutableStateOf<File?>(null) }

    // Full-screen long-press preview modal
    var fullPreviewPageIndex by remember { mutableStateOf<Int?>(null) }

    // Source selector dialog
    var sourceSelectorIsForMemo by rememberSaveable {
        mutableStateOf(replaceQuestionId != null && isReplacingAnswer)
    }
    var showSourceSelector by rememberSaveable {
        mutableStateOf(
            initialDocUri == null &&
                (initialDocUris == null || initialDocUris.isEmpty()) &&
                paperCachedPaths.isEmpty() &&
                memoCachedPaths.isEmpty()
        )
    }

    var showDuplicateWarningDialog by remember { mutableStateOf(false) }
    var duplicatePendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Active renderer for grid display on Step 1 / Step 2
    val usingSeparateMemo = memoCachedPaths.isNotEmpty()
    val activeStepRenderer = when (currentStep) {
        PageSelectionStep.QUESTION_PAGES -> paperRenderer
        PageSelectionStep.ANSWER_PAGES -> if (usingSeparateMemo) memoRenderer else paperRenderer
        PageSelectionStep.REVIEW_AND_SAVE -> paperRenderer
    }
    val activeStepDocVersion = when (currentStep) {
        PageSelectionStep.QUESTION_PAGES -> paperDocVersion
        PageSelectionStep.ANSWER_PAGES -> if (usingSeparateMemo) memoDocVersion else paperDocVersion
        PageSelectionStep.REVIEW_AND_SAVE -> paperDocVersion
    }

    // Restore cached documents automatically after rotation or process death
    LaunchedEffect(paperCachedPaths) {
        if (paperCachedPaths.isNotEmpty() && paperRenderer.pageCount == 0) {
            isLoadingDocument = true
            loadingMessage = "Restoring document..."
            val res = withContext(Dispatchers.IO) {
                paperRenderer.openFromCachedPaths(paperCachedPaths, paperIsPdf)
            }
            if (res is DocumentLoadResult.Success) {
                paperDocVersion++
                errorMessage = null
            } else if (res is DocumentLoadResult.Error) {
                errorMessage = res.message
            }
            isLoadingDocument = false
        }
    }

    LaunchedEffect(memoCachedPaths) {
        if (memoCachedPaths.isNotEmpty() && memoRenderer.pageCount == 0) {
            val res = withContext(Dispatchers.IO) {
                memoRenderer.openFromCachedPaths(memoCachedPaths, memoIsPdf)
            }
            if (res is DocumentLoadResult.Success) {
                memoDocVersion++
            }
        }
    }

    fun loadUris(uris: List<Uri>, isPdfHint: Boolean?, forMemo: Boolean) {
        if (uris.isEmpty()) {
            errorMessage = "No files were selected."
            return
        }
        isLoadingDocument = true
        loadingMessage = "Copying file to cache & preparing pages..."
        passwordProtectedError = false
        errorMessage = null

        val targetRenderer = if (forMemo) memoRenderer else paperRenderer

        scope.launch {
            try {
                val loadOutcome = withContext(Dispatchers.IO) {
                    val isPdf = isPdfHint ?: run {
                        val firstUri = uris.first()
                        val mime = try {
                            context.contentResolver.getType(firstUri) ?: ""
                        } catch (e: Exception) {
                            ""
                        }
                        mime.contains("pdf", ignoreCase = true) ||
                            firstUri.toString().lowercase().contains(".pdf")
                    }

                    val cachedFiles = ImportCacheManager.copyUrisToCache(
                        context = context,
                        uris = uris,
                        isPdfHint = isPdf
                    )

                    val actualIsPdf = isPdf ||
                        (cachedFiles.size == 1 && cachedFiles.first().extension.equals("pdf", ignoreCase = true))
                    val result = if (actualIsPdf) {
                        targetRenderer.openCachedPdf(cachedFiles.first())
                    } else {
                        targetRenderer.openCachedImages(cachedFiles)
                    }
                    Triple(result, cachedFiles.map { it.absolutePath }, actualIsPdf)
                }

                val (result, paths, actualIsPdf) = loadOutcome
                when (result) {
                    is DocumentLoadResult.Success -> {
                        if (forMemo) {
                            memoCachedPaths = paths
                            memoIsPdf = actualIsPdf
                            selectedAnswerPages = if (result.pageCount == 1) listOf(0) else emptyList()
                            aTrimTop = 0f
                            aTrimBottom = 1f
                            memoDocVersion++
                        } else {
                            paperCachedPaths = paths
                            paperIsPdf = actualIsPdf
                            selectedQuestionPages = if (result.pageCount == 1) listOf(0) else emptyList()
                            qTrimTop = 0f
                            qTrimBottom = 1f
                            paperDocVersion++
                        }
                        errorMessage = null
                        isLoadingDocument = false
                    }
                    is DocumentLoadResult.PasswordProtected -> {
                        isLoadingDocument = false
                        passwordProtectedError = true
                    }
                    is DocumentLoadResult.Error -> {
                        Log.e(IMPORT_LOG_TAG, "DocumentLoadResult.Error: ${result.message}")
                        isLoadingDocument = false
                        errorMessage = result.message
                    }
                }
            } catch (e: Exception) {
                Log.e(IMPORT_LOG_TAG, "Import failed unexpectedly", e)
                isLoadingDocument = false
                errorMessage = e.localizedMessage ?: "Failed to import selected file(s)."
            }
        }
    }

    // Initial load when launched from external Share intent
    LaunchedEffect(initialDocUri, initialDocUris) {
        if (paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty()) {
            val targetMemo = replaceQuestionId != null && isReplacingAnswer
            if (!initialDocUris.isNullOrEmpty()) {
                loadUris(initialDocUris, isPdfHint = null, forMemo = targetMemo)
            } else if (initialDocUri != null) {
                loadUris(listOf(initialDocUri), isPdfHint = null, forMemo = targetMemo)
            }
        }
    }

    // Prepare Step 3 stitched previews whenever entering REVIEW_AND_SAVE
    LaunchedEffect(
        currentStep,
        selectedQuestionPages,
        selectedAnswerPages,
        answerSkipped,
        paperDocVersion,
        memoDocVersion
    ) {
        if (currentStep == PageSelectionStep.REVIEW_AND_SAVE) {
            if (labelInput.isBlank() && replaceQuestionId == null) {
                labelInput = ImageProcessingUtils.suggestNextLabel(lastSavedLabel)
            }

            isStitchingPreview = true
            val cacheDir = ImportCacheManager.getCacheDir(context)
            withContext(Dispatchers.IO) {
                val replaceOnlyAnswer = replaceQuestionId != null && isReplacingAnswer
                if (!replaceOnlyAnswer && selectedQuestionPages.isNotEmpty() && paperRenderer.pageCount > 0) {
                    val qRes = PageStitcher.stitchAndSaveToWebP(
                        renderer = paperRenderer,
                        selectedPageIndices = selectedQuestionPages,
                        targetDir = cacheDir,
                        prefix = "preview_q",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        deduplicateExisting = false
                    )
                    qPreviewFile = qRes?.filePath?.let { File(it) }
                } else {
                    qPreviewFile = null
                }

                val answerRenderer = if (memoCachedPaths.isNotEmpty()) memoRenderer else paperRenderer
                if (!answerSkipped && selectedAnswerPages.isNotEmpty() && answerRenderer.pageCount > 0) {
                    val aRes = PageStitcher.stitchAndSaveToWebP(
                        renderer = answerRenderer,
                        selectedPageIndices = selectedAnswerPages,
                        targetDir = cacheDir,
                        prefix = "preview_a",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        deduplicateExisting = false
                    )
                    aPreviewFile = aRes?.filePath?.let { File(it) }
                } else {
                    aPreviewFile = null
                }
            }
            isStitchingPreview = false
        }
    }

    fun togglePageInOrder(pageIndex: Int, forAnswer: Boolean) {
        if (forAnswer) {
            selectedAnswerPages = if (selectedAnswerPages.contains(pageIndex)) {
                selectedAnswerPages.filterNot { it == pageIndex }
            } else {
                selectedAnswerPages + pageIndex
            }
        } else {
            selectedQuestionPages = if (selectedQuestionPages.contains(pageIndex)) {
                selectedQuestionPages.filterNot { it == pageIndex }
            } else {
                selectedQuestionPages + pageIndex
            }
        }
    }

    fun finalizeSave(qPath: String, aPath: String?, savedLabel: String) {
        onSaveQuestion(currentSubjectId, currentTopicId, qPath, aPath, savedLabel)
        onSaveDestination(currentSubjectId, currentTopicId)
        lastSavedLabel = savedLabel
        Toast.makeText(context, "Saved ($savedLabel)", Toast.LENGTH_SHORT).show()
        showPostSaveDialog = true
    }

    fun saveStitchedQuestion() {
        val vaultDir = File(context.filesDir, "question_vault")

        if (replaceQuestionId != null) {
            val targetRenderer = if (isReplacingAnswer) {
                if (memoCachedPaths.isNotEmpty()) memoRenderer else paperRenderer
            } else {
                paperRenderer
            }
            val targetPages = if (isReplacingAnswer) selectedAnswerPages else selectedQuestionPages
            val topTrim = if (isReplacingAnswer) aTrimTop else qTrimTop
            val bottomTrim = if (isReplacingAnswer) aTrimBottom else qTrimBottom

            if (targetPages.isEmpty()) {
                Toast.makeText(context, "Select at least one page", Toast.LENGTH_SHORT).show()
                return
            }

            isSavingPages = true
            scope.launch {
                try {
                    val quality = com.example.data.util.StorageSettings.getQuality(context).webpQuality
                    val saved = withContext(Dispatchers.IO) {
                        PageStitcher.stitchAndSaveToWebP(
                            renderer = targetRenderer,
                            selectedPageIndices = targetPages,
                            targetDir = vaultDir,
                            prefix = if (isReplacingAnswer) "a_replaced" else "q_replaced",
                            topTrimFraction = topTrim,
                            bottomTrimFraction = bottomTrim,
                            quality = quality,
                            deduplicateExisting = true
                        )
                    }
                    isSavingPages = false
                    if (saved != null) {
                        onReplaceCrop(replaceQuestionId, saved.filePath, isReplacingAnswer)
                    } else {
                        errorMessage = "Could not stitch and save replacement strand."
                    }
                } catch (e: Exception) {
                    Log.e(IMPORT_LOG_TAG, "Replacement save failed", e)
                    isSavingPages = false
                    errorMessage = "Failed to save: ${e.localizedMessage ?: "Unknown error"}"
                }
            }
            return
        }

        if (selectedQuestionPages.isEmpty()) {
            Toast.makeText(context, "Select at least one question page", Toast.LENGTH_SHORT).show()
            return
        }

        val finalLabel = labelInput.trim().ifBlank {
            ImageProcessingUtils.suggestNextLabel(lastSavedLabel)
        }
        val answerRenderer = if (memoCachedPaths.isNotEmpty()) memoRenderer else paperRenderer
        val includeAnswer = !answerSkipped && selectedAnswerPages.isNotEmpty() && answerRenderer.pageCount > 0
        val quality = com.example.data.util.StorageSettings.getQuality(context).webpQuality

        isSavingPages = true
        scope.launch {
            try {
                val (qSaved, aSaved) = withContext(Dispatchers.IO) {
                    val qRes: SavedCropResult? = PageStitcher.stitchAndSaveToWebP(
                        renderer = paperRenderer,
                        selectedPageIndices = selectedQuestionPages,
                        targetDir = vaultDir,
                        prefix = "q_strand",
                        topTrimFraction = qTrimTop,
                        bottomTrimFraction = qTrimBottom,
                        quality = quality,
                        deduplicateExisting = true
                    )
                    val aRes: SavedCropResult? = if (includeAnswer) {
                        PageStitcher.stitchAndSaveToWebP(
                            renderer = answerRenderer,
                            selectedPageIndices = selectedAnswerPages,
                            targetDir = vaultDir,
                            prefix = "a_strand",
                            topTrimFraction = aTrimTop,
                            bottomTrimFraction = aTrimBottom,
                            quality = quality,
                            deduplicateExisting = true
                        )
                    } else {
                        null
                    }
                    Pair(qRes, aRes)
                }

                isSavingPages = false

                if (qSaved != null) {
                    val isDuplicate = withContext(Dispatchers.IO) {
                        onCheckDuplicate(currentSubjectId, qSaved.sha256Hash)
                    }
                    if (isDuplicate) {
                        duplicatePendingAction = {
                            finalizeSave(qSaved.filePath, aSaved?.filePath, finalLabel)
                        }
                        showDuplicateWarningDialog = true
                    } else {
                        finalizeSave(qSaved.filePath, aSaved?.filePath, finalLabel)
                    }
                } else {
                    errorMessage = "Could not stitch and save question strand."
                }
            } catch (e: Exception) {
                Log.e(IMPORT_LOG_TAG, "Save stitched question failed", e)
                isSavingPages = false
                errorMessage = "Failed to save question: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    fun handleBackNavigation() {
        when (currentStep) {
            PageSelectionStep.QUESTION_PAGES -> onBack()
            PageSelectionStep.ANSWER_PAGES -> {
                if (replaceQuestionId != null && isReplacingAnswer) {
                    onBack()
                } else {
                    goToStep(PageSelectionStep.QUESTION_PAGES)
                }
            }
            PageSelectionStep.REVIEW_AND_SAVE -> {
                if (replaceQuestionId != null && !isReplacingAnswer) {
                    goToStep(PageSelectionStep.QUESTION_PAGES)
                } else {
                    goToStep(PageSelectionStep.ANSWER_PAGES)
                }
            }
        }
    }

    BackHandler {
        if (fullPreviewPageIndex != null) {
            fullPreviewPageIndex = null
        } else {
            handleBackNavigation()
        }
    }

    Scaffold(
        containerColor = OffWhiteBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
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
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = DeepTeal.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }

                        val stepSubtitle = when (currentStep) {
                            PageSelectionStep.QUESTION_PAGES ->
                                if (replaceQuestionId != null) "Select Question pages" else "Step 1 of 3 • Question pages"
                            PageSelectionStep.ANSWER_PAGES ->
                                if (replaceQuestionId != null) "Select Answer pages (memo)" else "Step 2 of 3 • Answer pages (memo)"
                            PageSelectionStep.REVIEW_AND_SAVE ->
                                if (replaceQuestionId != null) "Review & Save" else "Step 3 of 3 • Review and Save"
                        }
                        Text(
                            text = stepSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { handleBackNavigation() },
                        modifier = Modifier.testTag("doc_viewer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (currentStep == PageSelectionStep.QUESTION_PAGES) {
                        TextButton(
                            onClick = {
                                sourceSelectorIsForMemo = false
                                showSourceSelector = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("switch_paper_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = "Switch file",
                                tint = DeepTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("File", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                        }
                    } else if (currentStep == PageSelectionStep.ANSWER_PAGES) {
                        TextButton(
                            onClick = {
                                sourceSelectorIsForMemo = true
                                showSourceSelector = true
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("pick_memo_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = "Pick memo file",
                                tint = WarmAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Memo File", color = WarmAmber, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.testTag("doc_viewer_top_bar")
            )
        },
        bottomBar = {
            if (!isLoadingDocument && errorMessage == null) {
                when (currentStep) {
                    PageSelectionStep.QUESTION_PAGES -> {
                        if (paperRenderer.pageCount > 0) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 8.dp,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (selectedQuestionPages.isEmpty()) {
                                                "Tap pages to select"
                                            } else {
                                                "${selectedQuestionPages.size} selected (${selectedQuestionPages.joinToString(", ") { (it + 1).toString() }})"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selectedQuestionPages.isEmpty()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                DeepTeal
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Tap & hold any page to preview full screen",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Button(
                                        onClick = {
                                            if (replaceQuestionId != null) {
                                                goToStep(PageSelectionStep.REVIEW_AND_SAVE)
                                            } else {
                                                goToStep(PageSelectionStep.ANSWER_PAGES)
                                            }
                                        },
                                        enabled = selectedQuestionPages.isNotEmpty(),
                                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("step1_next_button")
                                    ) {
                                        Text("Next", fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PageSelectionStep.ANSWER_PAGES -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 8.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = if (selectedAnswerPages.isEmpty()) {
                                        "Select memo pages in order, or tap Skip to attach later"
                                    } else {
                                        "${selectedAnswerPages.size} memo page(s) selected: ${selectedAnswerPages.joinToString(", ") { (it + 1).toString() }}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selectedAnswerPages.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else WarmAmber,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = { handleBackNavigation() },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("step2_back_button")
                                    ) {
                                        Text("Back")
                                    }

                                    if (replaceQuestionId == null) {
                                        OutlinedButton(
                                            onClick = {
                                                answerSkipped = true
                                                selectedAnswerPages = emptyList()
                                                aTrimTop = 0f
                                                aTrimBottom = 1f
                                                goToStep(PageSelectionStep.REVIEW_AND_SAVE)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("step2_skip_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipNext,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Skip")
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            answerSkipped = false
                                            goToStep(PageSelectionStep.REVIEW_AND_SAVE)
                                        },
                                        enabled = selectedAnswerPages.isNotEmpty(),
                                        colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("step2_next_button")
                                    ) {
                                        Text("Next", fontWeight = FontWeight.Bold, color = Color.White)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PageSelectionStep.REVIEW_AND_SAVE -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 8.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { handleBackNavigation() },
                                    enabled = !isSavingPages,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("step3_back_button")
                                ) {
                                    Text("Back")
                                }

                                Button(
                                    onClick = { saveStitchedQuestion() },
                                    enabled = !isSavingPages && !isStitchingPreview,
                                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("persistent_save_button")
                                ) {
                                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isSavingPages) "Saving..." else "Save",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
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
                .background(OffWhiteBackground),
            contentAlignment = Alignment.Center
        ) {
            if (isLoadingDocument || isSavingPages) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .padding(24.dp)
                        .testTag("import_loading_card")
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = DeepTeal)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = if (isSavingPages) "Stitching & saving strand(s)..." else loadingMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else if (errorMessage != null) {
                Card(
                    modifier = Modifier
                        .padding(24.dp)
                        .testTag("import_error_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = DangerRed,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Could Not Import File",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = DangerRed
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = errorMessage ?: "Unknown error",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onBack) {
                                Text("Back")
                            }
                            Button(
                                onClick = {
                                    errorMessage = null
                                    sourceSelectorIsForMemo = (currentStep == PageSelectionStep.ANSWER_PAGES)
                                    showSourceSelector = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                            ) {
                                Text("Choose Another File")
                            }
                        }
                    }
                }
            } else {
                when (currentStep) {
                    PageSelectionStep.QUESTION_PAGES, PageSelectionStep.ANSWER_PAGES -> {
                        val isAnswerStep = currentStep == PageSelectionStep.ANSWER_PAGES
                        val selectedList = if (isAnswerStep) selectedAnswerPages else selectedQuestionPages
                        val badgeColor = if (isAnswerStep) WarmAmber else DeepTeal

                        Column(modifier = Modifier.fillMaxSize()) {
                            // Document info / Memo source switcher strip
                            Surface(
                                color = if (isAnswerStep) WarmAmber.copy(alpha = 0.1f) else TealContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = badgeColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isAnswerStep) {
                                                if (usingSeparateMemo) {
                                                    "Memo: ${memoRenderer.documentTitle} (${memoRenderer.pageCount}p)"
                                                } else {
                                                    "Using same document (${paperRenderer.pageCount}p)"
                                                }
                                            } else {
                                                "${paperRenderer.documentTitle} • ${paperRenderer.pageCount} pages"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (isAnswerStep) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (usingSeparateMemo && paperRenderer.pageCount > 0) {
                                                TextButton(
                                                    onClick = {
                                                        memoCachedPaths = emptyList()
                                                        memoRenderer.close()
                                                        selectedAnswerPages = emptyList()
                                                        memoDocVersion++
                                                    },
                                                    modifier = Modifier.testTag("reuse_paper_doc_button")
                                                ) {
                                                    Text("Use Paper", color = DeepTeal)
                                                }
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    sourceSelectorIsForMemo = true
                                                    showSourceSelector = true
                                                },
                                                colors = ButtonDefaults.filledTonalButtonColors(
                                                    containerColor = WarmAmber.copy(alpha = 0.2f),
                                                    contentColor = MaterialTheme.colorScheme.onSurface
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.testTag("different_memo_button")
                                            ) {
                                                Text(
                                                    text = if (usingSeparateMemo) "Change Memo" else "Different File",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (activeStepRenderer.pageCount > 0) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 150.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("page_selection_grid"),
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        count = activeStepRenderer.pageCount,
                                        key = { idx -> "${activeStepDocVersion}_$idx" }
                                    ) { pageIndex ->
                                        val selectionOrder = selectedList.indexOf(pageIndex)
                                        PageThumbnailTile(
                                            renderer = activeStepRenderer,
                                            docVersion = activeStepDocVersion,
                                            pageIndex = pageIndex,
                                            selectionNumber = if (selectionOrder >= 0) selectionOrder + 1 else null,
                                            accentColor = badgeColor,
                                            onTap = { togglePageInOrder(pageIndex, forAnswer = isAnswerStep) },
                                            onLongPress = { fullPreviewPageIndex = pageIndex }
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "Pick a PDF or Images to select pages",
                                            style = MaterialTheme.typography.titleMedium,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Button(
                                            onClick = {
                                                sourceSelectorIsForMemo = isAnswerStep
                                                showSourceSelector = true
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = badgeColor)
                                        ) {
                                            Text("Import File")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PageSelectionStep.REVIEW_AND_SAVE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .testTag("review_save_scroll")
                        ) {
                            // Top Summary & Label Card
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "$currentSubjectName > $currentTopicName",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal
                                )

                                if (replaceQuestionId == null) {
                                    OutlinedTextField(
                                        value = labelInput,
                                        onValueChange = { labelInput = it },
                                        label = { Text("Question Label") },
                                        placeholder = { Text("e.g. Q2.1 June 2023") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("review_label_input")
                                    )
                                }
                            }

                            if (isStitchingPreview) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        CircularProgressIndicator(color = DeepTeal)
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = "Stitching selected pages...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            } else {
                                // Question Strand Preview (full width, optional vertical Trim)
                                val qFile = qPreviewFile
                                if (qFile != null && qFile.exists()) {
                                    VerticalTrimPreview(
                                        previewFile = qFile,
                                        title = "Question (${selectedQuestionPages.size} page${if (selectedQuestionPages.size == 1) "" else "s"})",
                                        accentColor = DeepTeal,
                                        topTrimFraction = qTrimTop,
                                        bottomTrimFraction = qTrimBottom,
                                        onTrimChange = { t, b ->
                                            qTrimTop = t
                                            qTrimBottom = b
                                        },
                                        onResetTrim = {
                                            qTrimTop = 0f
                                            qTrimBottom = 1f
                                        },
                                        tagSuffix = "question"
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Answer Strand Preview (full width, optional vertical Trim) or Skipped notice
                                val aFile = aPreviewFile
                                if (aFile != null && aFile.exists()) {
                                    VerticalTrimPreview(
                                        previewFile = aFile,
                                        title = "Answer (${selectedAnswerPages.size} page${if (selectedAnswerPages.size == 1) "" else "s"})",
                                        accentColor = WarmAmber,
                                        topTrimFraction = aTrimTop,
                                        bottomTrimFraction = aTrimBottom,
                                        onTrimChange = { t, b ->
                                            aTrimTop = t
                                            aTrimBottom = b
                                        },
                                        onResetTrim = {
                                            aTrimTop = 0f
                                            aTrimBottom = 1f
                                        },
                                        tagSuffix = "answer"
                                    )
                                } else if (replaceQuestionId == null) {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Answer Skipped",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "You can save without an answer and attach it later.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(
                                                onClick = { goToStep(PageSelectionStep.ANSWER_PAGES) },
                                                modifier = Modifier.testTag("select_answer_from_review_button")
                                            ) {
                                                Text("Select Answer", color = WarmAmber, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Tap-and-hold Full-Screen Single Page Preview Modal
    val previewIdx = fullPreviewPageIndex
    if (previewIdx != null && previewIdx in 0 until activeStepRenderer.pageCount) {
        val isAnswerStep = currentStep == PageSelectionStep.ANSWER_PAGES
        val selectedList = if (isAnswerStep) selectedAnswerPages else selectedQuestionPages
        val orderNum = selectedList.indexOf(previewIdx).let { if (it >= 0) it + 1 else null }
        val accent = if (isAnswerStep) WarmAmber else DeepTeal

        FullScreenPagePreviewDialog(
            renderer = activeStepRenderer,
            pageIndex = previewIdx,
            docVersion = activeStepDocVersion,
            selectionNumber = orderNum,
            accentColor = accent,
            onToggleSelect = { togglePageInOrder(previewIdx, forAnswer = isAnswerStep) },
            onRotatePage = { clockwise ->
                activeStepRenderer.rotateImagePage(previewIdx, clockwise)
                if (isAnswerStep && usingSeparateMemo) memoDocVersion++ else paperDocVersion++
            },
            onDismiss = { fullPreviewPageIndex = null }
        )
    }

    // Post-Save Choice: "Add another question" vs "Finish"
    if (showPostSaveDialog) {
        AlertDialog(
            onDismissRequest = { /* Keep explicit choice */ },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = DeepTeal) },
            title = { Text("Question Saved") },
            text = {
                Text("Saved \"${lastSavedLabel ?: "Question"}\" to $currentTopicName. Would you like to add another question from this document?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPostSaveDialog = false
                        selectedQuestionPages = emptyList()
                        selectedAnswerPages = emptyList()
                        answerSkipped = false
                        qTrimTop = 0f
                        qTrimBottom = 1f
                        aTrimTop = 0f
                        aTrimBottom = 1f
                        labelInput = ""
                        qPreviewFile = null
                        aPreviewFile = null
                        goToStep(PageSelectionStep.QUESTION_PAGES)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("add_another_question_button")
                ) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add another question")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showPostSaveDialog = false
                        onBack()
                    },
                    modifier = Modifier.testTag("finish_import_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Finish")
                }
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.testTag("post_save_dialog")
        )
    }

    if (passwordProtectedError) {
        AlertDialog(
            onDismissRequest = { passwordProtectedError = false },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = DangerRed) },
            title = { Text("Password-Protected PDF") },
            text = {
                Text(
                    text = "This document is encrypted with a password. Please unlock it or export an unencrypted copy to import into StudyVault.",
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

    if (showDuplicateWarningDialog) {
        AlertDialog(
            onDismissRequest = { showDuplicateWarningDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Duplicate Question Detected") },
            text = {
                Text("An identical strand already exists in this subject. Save anyway?")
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

    if (showDestinationDialog) {
        DestinationSelectorDialog(
            subjects = allSubjects,
            topicsForSubject = activeTopics,
            selectedSubjectId = currentSubjectId,
            selectedTopicId = currentTopicId,
            onSubjectSelected = { newSubId -> currentSubjectId = newSubId },
            onTopicSelected = { newTopId -> currentTopicId = newTopId },
            onAddNewTopic = { name -> onAddNewTopic(currentSubjectId, name) },
            onConfirm = { sId, tId ->
                currentSubjectId = sId
                currentTopicId = tId
                onSaveDestination(sId, tId)
                showDestinationDialog = false
            },
            onDismiss = { showDestinationDialog = false }
        )
    }

    if (showSourceSelector) {
        ImportSourceSelectorDialog(
            slotTitle = if (sourceSelectorIsForMemo) "Answer Pages (Memo)" else "Question Pages",
            onDismiss = {
                showSourceSelector = false
                if (!sourceSelectorIsForMemo &&
                    paperRenderer.pageCount == 0 &&
                    paperCachedPaths.isEmpty() &&
                    !isLoadingDocument &&
                    errorMessage == null
                ) {
                    onBack()
                }
            },
            onDocumentsSelected = { uris, isPdf ->
                showSourceSelector = false
                loadUris(uris, isPdfHint = isPdf, forMemo = sourceSelectorIsForMemo)
            },
            onImportError = { msg ->
                showSourceSelector = false
                errorMessage = msg
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageThumbnailTile(
    renderer: DocumentRenderer,
    docVersion: Int,
    pageIndex: Int,
    selectionNumber: Int?,
    accentColor: Color,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    var thumbnail by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(docVersion, pageIndex) {
        val bmp = withContext(Dispatchers.IO) {
            renderer.renderThumbnail(pageIndex, targetWidthPx = 360)
        }
        thumbnail = bmp
    }

    val isSelected = selectionNumber != null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = if (isSelected) accentColor else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("page_thumb_$pageIndex"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = thumbnail
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = accentColor,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            // Bottom-left page number pill
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = "P.${pageIndex + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            // Top-right selection order badge (1, 2, 3...)
            if (selectionNumber != null) {
                Surface(
                    shape = CircleShape,
                    color = accentColor,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .testTag("selection_badge_$pageIndex")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = selectionNumber.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.25f),
                    border = BorderStroke(1.5.dp, Color.White),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                ) {}
            }
        }
    }
}

@Composable
private fun FullScreenPagePreviewDialog(
    renderer: DocumentRenderer,
    pageIndex: Int,
    docVersion: Int,
    selectionNumber: Int?,
    accentColor: Color,
    onToggleSelect: () -> Unit,
    onRotatePage: (clockwise: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var fullBitmap by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(docVersion, pageIndex) {
        fullBitmap = withContext(Dispatchers.IO) {
            renderer.renderPage(pageIndex, scale = 2.0f)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("full_page_preview_dialog")
        ) {
            val bmp = fullBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Full preview of page ${pageIndex + 1}",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 64.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Top bar with Page number & Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = "Page ${pageIndex + 1} of ${renderer.pageCount}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_page_preview_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close preview", tint = Color.White)
                    }
                }
            }

            // Bottom action bar: optional rotate for images + Select/Deselect
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!renderer.isPdf) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.65f)) {
                            IconButton(
                                onClick = { onRotatePage(false) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.RotateLeft, contentDescription = "Rotate left", tint = Color.White)
                            }
                        }
                        Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.65f)) {
                            IconButton(
                                onClick = { onRotatePage(true) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Rotate right", tint = Color.White)
                            }
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Button(
                    onClick = onToggleSelect,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectionNumber != null) accentColor else Color.White,
                        contentColor = if (selectionNumber != null) Color.White else Color.Black
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("preview_toggle_select_button")
                ) {
                    Text(
                        text = if (selectionNumber != null) "Selected (#$selectionNumber) • Tap to Deselect" else "Select Page ${pageIndex + 1}",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DataModule
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.CropFragment
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImportCacheManager
import com.example.data.util.PageStitcher
import com.example.data.util.StorageSettings
import com.example.data.util.TimerSettings
import com.example.ui.components.BoxCropDialog
import com.example.ui.components.DestinationSelectorDialog
import com.example.ui.components.EditorDocTab
import com.example.ui.components.EmptyTabDocumentPlaceholder
import com.example.ui.components.ExtractionTrayBar
import com.example.ui.components.ImportSourceSelectorDialog
import com.example.ui.components.LoadedDocStatusStrip
import com.example.ui.components.MarksWheelStepper
import com.example.ui.components.PaperMemoTabBar
import com.example.ui.components.VerticalTrimPreview
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val IMPORT_LOG_TAG = "ImportEngine"

private val fragmentListSaver = listSaver<List<CropFragment>, String>(
    save = { list ->
        list.map { "${it.id}|${it.pageIndex}|${it.left}|${it.top}|${it.right}|${it.bottom}" }
    },
    restore = { rawList ->
        rawList.mapNotNull { encoded ->
            val parts = encoded.split("|")
            if (parts.size == 6) {
                val pIdx = parts[1].toIntOrNull() ?: return@mapNotNull null
                val l = parts[2].toFloatOrNull() ?: 0f
                val t = parts[3].toFloatOrNull() ?: 0f
                val r = parts[4].toFloatOrNull() ?: 1f
                val b = parts[5].toFloatOrNull() ?: 1f
                CropFragment(id = parts[0], pageIndex = pIdx, left = l, top = t, right = r, bottom = b)
            } else null
        }
    }
)

private val stringListSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it }
)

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
    onSaveQuestion: (subjectId: Long, topicId: Long, qCropPath: String, aCropPath: String?, label: String?, marks: Int?) -> Unit,
    onReplaceCrop: (questionId: Long, cropPath: String, isAnswer: Boolean) -> Unit,
    onAddNewTopic: (subjectId: Long, name: String) -> Unit,
    onCheckDuplicate: suspend (subjectId: Long, hash: String) -> Boolean = { _, _ -> false },
    onSaveDestination: (subjectId: Long, topicId: Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val replaceOnlyAnswer = replaceQuestionId != null && isReplacingAnswer
    val replaceOnlyQuestion = replaceQuestionId != null && !isReplacingAnswer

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

    // Active Editor State: PAPER / MEMO tab + optional REVIEW_AND_SAVE view
    var activeTabName by rememberSaveable {
        mutableStateOf(if (replaceOnlyAnswer) EditorDocTab.MEMO.name else EditorDocTab.PAPER.name)
    }
    val activeTab = remember(activeTabName) {
        runCatching { EditorDocTab.valueOf(activeTabName) }.getOrDefault(EditorDocTab.PAPER)
    }
    var inReviewStep by rememberSaveable { mutableStateOf(false) }

    // Cached Document Paths (survives rotation & process death)
    var paperCachedPaths by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    var paperIsPdf by rememberSaveable { mutableStateOf(false) }
    var memoCachedPaths by rememberSaveable(stateSaver = stringListSaver) { mutableStateOf(emptyList()) }
    var memoIsPdf by rememberSaveable { mutableStateOf(false) }

    // Queued crop fragments for current question + answer
    var questionFragments by rememberSaveable(stateSaver = fragmentListSaver) { mutableStateOf(emptyList()) }
    var answerFragments by rememberSaveable(stateSaver = fragmentListSaver) { mutableStateOf(emptyList()) }

    // Fine top/bottom vertical trim fractions in Review
    var qTrimTop by rememberSaveable { mutableFloatStateOf(0f) }
    var qTrimBottom by rememberSaveable { mutableFloatStateOf(1f) }
    var aTrimTop by rememberSaveable { mutableFloatStateOf(0f) }
    var aTrimBottom by rememberSaveable { mutableFloatStateOf(1f) }

    // Session Multi-Question Loop State
    var lastSavedLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var labelInput by rememberSaveable { mutableStateOf("") }
    var lastSuggestedMarks by rememberSaveable {
        mutableStateOf(TimerSettings.getPreferences(context).lastSuggestedMarks)
    }
    var selectedMarks by rememberSaveable { mutableStateOf<Int?>(null) }
    var showMarksWheel by rememberSaveable { mutableStateOf(false) }
    var savedSessionCount by rememberSaveable { mutableIntStateOf(0) }
    var savedSessionNotice by rememberSaveable { mutableStateOf<String?>(null) }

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

    // Review Preview Files & Errors
    var qPreviewFile by remember { mutableStateOf<File?>(null) }
    var qPreviewError by remember { mutableStateOf<String?>(null) }
    var aPreviewFile by remember { mutableStateOf<File?>(null) }
    var aPreviewError by remember { mutableStateOf<String?>(null) }

    // Interactive Box Crop Dialog State
    var cropDialogPageIndex by remember { mutableStateOf<Int?>(null) }

    // Source Selector Dialog
    var sourceSelectorIsForMemo by rememberSaveable { mutableStateOf(replaceOnlyAnswer) }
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

    val hasSeparateMemo = memoCachedPaths.isNotEmpty()
    val activeStepRenderer = when (activeTab) {
        EditorDocTab.PAPER -> paperRenderer
        EditorDocTab.MEMO -> if (hasSeparateMemo) memoRenderer else paperRenderer
    }
    val activeStepDocVersion = when (activeTab) {
        EditorDocTab.PAPER -> paperDocVersion
        EditorDocTab.MEMO -> if (hasSeparateMemo) memoDocVersion else paperDocVersion
    }

    // Restore cached documents automatically after rotation or process death
    LaunchedEffect(paperCachedPaths) {
        if (paperCachedPaths.isNotEmpty() && paperRenderer.pageCount == 0) {
            isLoadingDocument = true
            loadingMessage = "Restoring Question Paper..."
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
            } else if (res is DocumentLoadResult.Error) {
                errorMessage = res.message
            }
        }
    }

    fun loadUris(uris: List<Uri>, isPdfHint: Boolean?, forMemo: Boolean) {
        if (uris.isEmpty()) {
            errorMessage = "No files were selected."
            return
        }
        isLoadingDocument = true
        loadingMessage = if (forMemo) "Preparing Answer Memo..." else "Preparing Question Paper..."
        passwordProtectedError = false
        errorMessage = null

        val targetRenderer = if (forMemo) memoRenderer else paperRenderer

        scope.launch {
            try {
                val loadOutcome = withContext(Dispatchers.IO) {
                    val inferredPdf = isPdfHint ?: run {
                        val firstUri = uris.first()
                        val mime = try {
                            context.contentResolver.getType(firstUri) ?: ""
                        } catch (_: Exception) {
                            ""
                        }
                        mime.contains("pdf", ignoreCase = true) ||
                            firstUri.toString().lowercase().contains(".pdf")
                    }

                    val cachedFiles = ImportCacheManager.copyUrisToCache(
                        context = context,
                        uris = uris,
                        isPdfHint = inferredPdf
                    )

                    val actualIsPdf = inferredPdf ||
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
                            answerFragments = emptyList()
                            aTrimTop = 0f
                            aTrimBottom = 1f
                            memoDocVersion++
                            activeTabName = EditorDocTab.MEMO.name
                        } else {
                            paperCachedPaths = paths
                            paperIsPdf = actualIsPdf
                            questionFragments = emptyList()
                            qTrimTop = 0f
                            qTrimBottom = 1f
                            paperDocVersion++
                            activeTabName = EditorDocTab.PAPER.name
                        }
                        inReviewStep = false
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

    // Handle external Share intents
    LaunchedEffect(initialDocUri, initialDocUris) {
        if (paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty()) {
            if (!initialDocUris.isNullOrEmpty()) {
                loadUris(initialDocUris, isPdfHint = null, forMemo = replaceOnlyAnswer)
            } else if (initialDocUri != null) {
                loadUris(listOf(initialDocUri), isPdfHint = null, forMemo = replaceOnlyAnswer)
            }
        }
    }

    // Prepare Review stitched previews whenever entering REVIEW step
    LaunchedEffect(
        inReviewStep,
        questionFragments,
        answerFragments,
        paperDocVersion,
        memoDocVersion
    ) {
        if (inReviewStep) {
            if (labelInput.isBlank() && replaceQuestionId == null) {
                labelInput = ImageProcessingUtils.suggestNextLabel(lastSavedLabel, savedSessionCount)
            }

            isStitchingPreview = true
            qPreviewError = null
            aPreviewError = null
            val cacheDir = ImportCacheManager.getCacheDir(context)
            withContext(Dispatchers.IO) {
                if (!replaceOnlyAnswer && questionFragments.isNotEmpty()) {
                    val qOut = PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = paperRenderer,
                        fragments = questionFragments,
                        targetDir = cacheDir,
                        prefix = "preview_q",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        deduplicateExisting = false
                    )
                    qPreviewFile = qOut.result?.filePath?.let { File(it) }
                    qPreviewError = qOut.errorReason
                } else {
                    qPreviewFile = null
                }

                val answerRenderer = if (hasSeparateMemo) memoRenderer else paperRenderer
                if (!replaceOnlyQuestion && answerFragments.isNotEmpty()) {
                    val aOut = PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = answerRenderer,
                        fragments = answerFragments,
                        targetDir = cacheDir,
                        prefix = "preview_a",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        deduplicateExisting = false
                    )
                    aPreviewFile = aOut.result?.filePath?.let { File(it) }
                    aPreviewError = aOut.errorReason
                } else {
                    aPreviewFile = null
                }
            }
            isStitchingPreview = false
        }
    }

    fun finalizeSave(qPath: String, aPath: String?, savedLabel: String, savedMarks: Int?) {
        onSaveQuestion(currentSubjectId, currentTopicId, qPath, aPath, savedLabel, savedMarks)
        onSaveDestination(currentSubjectId, currentTopicId)
        lastSavedLabel = savedLabel
        if (savedMarks != null) {
            lastSuggestedMarks = savedMarks
            TimerSettings.setLastSuggestedMarks(context, savedMarks)
        }
        savedSessionCount += 1
        savedSessionNotice = "Saved \"$savedLabel\"! Crop the next question or tap Done."
        Toast.makeText(context, "Saved $savedLabel", Toast.LENGTH_SHORT).show()

        // Reset only current crop fragments — keep Paper and Memo documents loaded for Q2..Q5!
        questionFragments = emptyList()
        answerFragments = emptyList()
        qTrimTop = 0f
        qTrimBottom = 1f
        aTrimTop = 0f
        aTrimBottom = 1f
        labelInput = ""
        selectedMarks = null
        showMarksWheel = false
        qPreviewFile = null
        aPreviewFile = null
        qPreviewError = null
        aPreviewError = null
        inReviewStep = false
        activeTabName = EditorDocTab.PAPER.name
    }

    fun saveStitchedQuestion() {
        val vaultDir = File(context.filesDir, "question_vault")
        val quality = StorageSettings.getQuality(context).webpQuality

        if (replaceQuestionId != null) {
            val targetRenderer = if (isReplacingAnswer) {
                if (hasSeparateMemo) memoRenderer else paperRenderer
            } else {
                paperRenderer
            }
            val targetFragments = if (isReplacingAnswer) answerFragments else questionFragments
            val topTrim = if (isReplacingAnswer) aTrimTop else qTrimTop
            val bottomTrim = if (isReplacingAnswer) aTrimBottom else qTrimBottom

            if (targetFragments.isEmpty()) {
                Toast.makeText(context, "Crop or add at least one page", Toast.LENGTH_SHORT).show()
                return
            }

            isSavingPages = true
            scope.launch {
                try {
                    val outcome = withContext(Dispatchers.IO) {
                        PageStitcher.stitchFragmentsAndSaveToWebP(
                            renderer = targetRenderer,
                            fragments = targetFragments,
                            targetDir = vaultDir,
                            prefix = if (isReplacingAnswer) "a_replaced" else "q_replaced",
                            topTrimFraction = topTrim,
                            bottomTrimFraction = bottomTrim,
                            quality = quality,
                            deduplicateExisting = true
                        )
                    }
                    isSavingPages = false
                    if (outcome.result != null) {
                        onReplaceCrop(replaceQuestionId, outcome.result.filePath, isReplacingAnswer)
                    } else {
                        errorMessage = outcome.errorReason ?: "Could not stitch and save replacement crop."
                    }
                } catch (e: Exception) {
                    Log.e(IMPORT_LOG_TAG, "Replacement save failed", e)
                    isSavingPages = false
                    errorMessage = "Failed to save: ${e.localizedMessage ?: "Unknown error"}"
                }
            }
            return
        }

        if (questionFragments.isEmpty()) {
            Toast.makeText(context, "Crop at least one question region", Toast.LENGTH_SHORT).show()
            return
        }

        val finalLabel = labelInput.trim().ifBlank {
            ImageProcessingUtils.suggestNextLabel(lastSavedLabel, savedSessionCount)
        }
        val answerRenderer = if (hasSeparateMemo) memoRenderer else paperRenderer
        val includeAnswer = answerFragments.isNotEmpty() && answerRenderer.pageCount > 0

        isSavingPages = true
        scope.launch {
            try {
                val (qOutcome, aOutcome) = withContext(Dispatchers.IO) {
                    val qOut = PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = paperRenderer,
                        fragments = questionFragments,
                        targetDir = vaultDir,
                        prefix = "q_strand",
                        topTrimFraction = qTrimTop,
                        bottomTrimFraction = qTrimBottom,
                        quality = quality,
                        deduplicateExisting = true
                    )
                    val aOut = if (includeAnswer) {
                        PageStitcher.stitchFragmentsAndSaveToWebP(
                            renderer = answerRenderer,
                            fragments = answerFragments,
                            targetDir = vaultDir,
                            prefix = "a_strand",
                            topTrimFraction = aTrimTop,
                            bottomTrimFraction = aTrimBottom,
                            quality = quality,
                            deduplicateExisting = true
                        )
                    } else null
                    Pair(qOut, aOut)
                }

                isSavingPages = false

                if (qOutcome.result == null) {
                    errorMessage = qOutcome.errorReason ?: "Could not stitch and save question strand."
                    return@launch
                }
                if (includeAnswer && aOutcome?.result == null) {
                    errorMessage = aOutcome?.errorReason ?: "Could not stitch and save answer memo strand."
                    return@launch
                }

                val isDuplicate = withContext(Dispatchers.IO) {
                    onCheckDuplicate(currentSubjectId, qOutcome.result.sha256Hash)
                }
                val marksToSave = selectedMarks
                if (isDuplicate) {
                    duplicatePendingAction = {
                        finalizeSave(qOutcome.result.filePath, aOutcome?.result?.filePath, finalLabel, marksToSave)
                    }
                    showDuplicateWarningDialog = true
                } else {
                    finalizeSave(qOutcome.result.filePath, aOutcome?.result?.filePath, finalLabel, marksToSave)
                }
            } catch (e: Exception) {
                Log.e(IMPORT_LOG_TAG, "Save stitched question failed", e)
                isSavingPages = false
                errorMessage = "Failed to save question: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    BackHandler {
        when {
            cropDialogPageIndex != null -> cropDialogPageIndex = null
            inReviewStep -> inReviewStep = false
            else -> onBack()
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

                        Text(
                            text = when {
                                inReviewStep -> "Review & Save Cropped Question"
                                replaceOnlyAnswer -> "Crop Replacement Answer Memo"
                                replaceOnlyQuestion -> "Crop Replacement Question"
                                savedSessionCount > 0 -> "Past Paper Studio • $savedSessionCount saved"
                                else -> "Past Paper Studio • Crop Questions & Memos"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (inReviewStep) inReviewStep = false else onBack()
                        },
                        modifier = Modifier.testTag("doc_viewer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!inReviewStep && savedSessionCount > 0) {
                        TextButton(
                            onClick = onBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("finish_import_button")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Done ($savedSessionCount)", color = DeepTeal, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.testTag("doc_viewer_top_bar")
            )
        },
        bottomBar = {
            if (!isLoadingDocument && errorMessage == null) {
                if (inReviewStep) {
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
                                onClick = { inReviewStep = false },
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
                                enabled = !isSavingPages && !isStitchingPreview &&
                                    (if (replaceOnlyAnswer) aPreviewFile != null else qPreviewFile != null),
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
                                    text = if (isSavingPages) "Saving..." else if (replaceQuestionId != null) "Save Replacement" else "Save Question",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                } else {
                    ExtractionTrayBar(
                        questionFragments = questionFragments,
                        answerFragments = answerFragments,
                        isReplaceAnswerOnly = replaceOnlyAnswer,
                        isReplaceQuestionOnly = replaceOnlyQuestion,
                        savedSessionCount = savedSessionCount,
                        onRemoveQuestionFragment = { id ->
                            questionFragments = questionFragments.filterNot { it.id == id }
                        },
                        onRemoveAnswerFragment = { id ->
                            answerFragments = answerFragments.filterNot { it.id == id }
                        },
                        onReviewAndSave = {
                            savedSessionNotice = null
                            inReviewStep = true
                        }
                    )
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
                            text = if (isSavingPages) "Trimming & saving WebP..." else loadingMessage,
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
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(40.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Could Not Process File",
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
                            OutlinedButton(onClick = { errorMessage = null }) {
                                Text("Dismiss")
                            }
                            Button(
                                onClick = {
                                    errorMessage = null
                                    sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
                                    showSourceSelector = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                            ) {
                                Text("Choose File")
                            }
                        }
                    }
                }
            } else if (!inReviewStep) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (replaceQuestionId == null) {
                        PaperMemoTabBar(
                            activeTab = activeTab,
                            paperPageCount = paperRenderer.pageCount,
                            memoPageCount = memoRenderer.pageCount,
                            memoUsingPaper = !hasSeparateMemo && paperRenderer.pageCount > 0,
                            qFragmentCount = questionFragments.size,
                            aFragmentCount = answerFragments.size,
                            onSelectTab = { tab ->
                                activeTabName = tab.name
                            }
                        )
                    }

                    // Non-blocking multi-question save confirmation banner
                    savedSessionNotice?.let { notice ->
                        Surface(
                            color = DeepTeal.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DeepTeal
                                    )
                                }
                                TextButton(onClick = { savedSessionNotice = null }) {
                                    Text("Hide", style = MaterialTheme.typography.labelSmall, color = DeepTeal)
                                }
                            }
                        }
                    }

                    if (activeStepRenderer.pageCount > 0) {
                        LoadedDocStatusStrip(
                            activeTab = activeTab,
                            docTitle = activeStepRenderer.documentTitle,
                            pageCount = activeStepRenderer.pageCount,
                            hasSeparateMemo = hasSeparateMemo,
                            hasPaperLoaded = paperRenderer.pageCount > 0,
                            onPickFile = {
                                sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
                                showSourceSelector = true
                            },
                            onUseSamePaperForMemo = {
                                memoCachedPaths = emptyList()
                                memoRenderer.close()
                                answerFragments = emptyList()
                                memoDocVersion++
                            }
                        )

                        val isMemoActive = activeTab == EditorDocTab.MEMO
                        val activeFragments = if (isMemoActive) answerFragments else questionFragments
                        val badgeColor = if (isMemoActive) WarmAmber else DeepTeal

                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("page_selection_grid"),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                count = activeStepRenderer.pageCount,
                                key = { idx -> "${activeTab.name}_${activeStepDocVersion}_$idx" }
                            ) { pageIndex ->
                                val countOnPage = activeFragments.count { it.pageIndex == pageIndex }
                                PageThumbnailTile(
                                    renderer = activeStepRenderer,
                                    docVersion = activeStepDocVersion,
                                    pageIndex = pageIndex,
                                    cropCountOnPage = countOnPage,
                                    accentColor = badgeColor,
                                    onOpenCropper = { cropDialogPageIndex = pageIndex },
                                    onQuickAddFullPage = {
                                        val frag = CropFragment(pageIndex = pageIndex)
                                        if (isMemoActive) {
                                            answerFragments = answerFragments + frag
                                        } else {
                                            questionFragments = questionFragments + frag
                                        }
                                        Toast.makeText(
                                            context,
                                            "Added full P.${pageIndex + 1} to ${if (isMemoActive) "Memo" else "Question"}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                )
                            }
                        }
                    } else {
                        EmptyTabDocumentPlaceholder(
                            activeTab = activeTab,
                            hasPaperLoaded = paperRenderer.pageCount > 0,
                            onPickFile = {
                                sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
                                showSourceSelector = true
                            },
                            onReusePaper = {
                                memoCachedPaths = emptyList()
                                memoRenderer.close()
                                memoDocVersion++
                            }
                        )
                    }
                }
            } else {
                // Review & Save Step
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .testTag("review_save_scroll")
                ) {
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
                                label = { Text("Question Label (e.g. Q5 or 1.2)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("review_label_input")
                            )

                            // Optional Marks field using wheel/stepper (1..150, no keyboard) + last-value suggestion
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = OffWhiteBackground,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("review_marks_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = "Marks (Optional)",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = selectedMarks?.let {
                                                    "$it ${if (it == 1) "mark" else "marks"}"
                                                } ?: "Not set",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (selectedMarks != null) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (selectedMarks != null) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            val suggested = lastSuggestedMarks
                                            if (selectedMarks == null && suggested != null) {
                                                OutlinedButton(
                                                    onClick = {
                                                        selectedMarks = suggested
                                                        showMarksWheel = true
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier.testTag("use_suggested_marks_button")
                                                ) {
                                                    Text("Use $suggested", fontWeight = FontWeight.Bold, color = DeepTeal)
                                                }
                                            }
                                            if (selectedMarks != null || showMarksWheel) {
                                                TextButton(
                                                    onClick = {
                                                        selectedMarks = null
                                                        showMarksWheel = false
                                                    },
                                                    modifier = Modifier.testTag("clear_review_marks_button")
                                                ) {
                                                    Text("Clear", color = DangerRed)
                                                }
                                            } else {
                                                Button(
                                                    onClick = {
                                                        val initial = lastSuggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS
                                                        selectedMarks = initial
                                                        showMarksWheel = true
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier.testTag("set_review_marks_button")
                                                ) {
                                                    Text("Set Marks")
                                                }
                                            }
                                        }
                                    }

                                    if (showMarksWheel || selectedMarks != null) {
                                        val wheelVal = selectedMarks ?: lastSuggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS
                                        MarksWheelStepper(
                                            marks = wheelVal,
                                            onMarksChange = { selectedMarks = it },
                                            compact = true
                                        )
                                    }
                                }
                            }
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
                                    text = "Cropping & trimming blank space...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else {
                        if (!replaceOnlyAnswer) {
                            val qFile = qPreviewFile
                            if (qFile != null && qFile.exists()) {
                                VerticalTrimPreview(
                                    previewFile = qFile,
                                    title = "Question (${questionFragments.size} crop${if (questionFragments.size == 1) "" else "s"})",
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
                            } else if (qPreviewError != null) {
                                ReviewErrorBanner(
                                    title = "Question Preview Failed",
                                    message = qPreviewError ?: "Could not render question.",
                                    onEdit = { inReviewStep = false; activeTabName = EditorDocTab.PAPER.name }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (!replaceOnlyQuestion) {
                            val aFile = aPreviewFile
                            if (aFile != null && aFile.exists()) {
                                VerticalTrimPreview(
                                    previewFile = aFile,
                                    title = "Answer Memo (${answerFragments.size} crop${if (answerFragments.size == 1) "" else "s"})",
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
                            } else if (aPreviewError != null) {
                                ReviewErrorBanner(
                                    title = "Answer Memo Preview Failed",
                                    message = aPreviewError ?: "Could not render memo.",
                                    onEdit = { inReviewStep = false; activeTabName = EditorDocTab.MEMO.name }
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
                                                text = "No Answer Memo Selected",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "You can save without a memo and attach it later.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                inReviewStep = false
                                                activeTabName = EditorDocTab.MEMO.name
                                            },
                                            modifier = Modifier.testTag("select_answer_from_review_button")
                                        ) {
                                            Text("Add Memo", color = WarmAmber, fontWeight = FontWeight.Bold)
                                        }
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

    // Interactive Box Crop Dialog for tapped page
    val activeCropPage = cropDialogPageIndex
    if (activeCropPage != null && activeCropPage in 0 until activeStepRenderer.pageCount) {
        val isMemoTab = activeTab == EditorDocTab.MEMO
        BoxCropDialog(
            renderer = activeStepRenderer,
            pageIndex = activeCropPage,
            docVersion = activeStepDocVersion,
            slotLabel = if (isMemoTab) "Memo" else "Paper",
            accentColor = if (isMemoTab) WarmAmber else DeepTeal,
            onRotatePage = { clockwise ->
                activeStepRenderer.rotateImagePage(activeCropPage, clockwise)
                if (isMemoTab && hasSeparateMemo) memoDocVersion++ else paperDocVersion++
            },
            onAddFragment = { fragment ->
                if (isMemoTab) {
                    answerFragments = answerFragments + fragment
                } else {
                    questionFragments = questionFragments + fragment
                }
                cropDialogPageIndex = null
            },
            onDismiss = { cropDialogPageIndex = null }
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
                        sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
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
                Text("An identical cropped question already exists in this subject. Save anyway?")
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
            slotTitle = if (sourceSelectorIsForMemo) "Answer Memo" else "Question Paper",
            onDismiss = {
                showSourceSelector = false
                if (!sourceSelectorIsForMemo &&
                    paperRenderer.pageCount == 0 &&
                    paperCachedPaths.isEmpty() &&
                    !isLoadingDocument &&
                    errorMessage == null &&
                    !replaceOnlyAnswer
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

@Composable
private fun ReviewErrorBanner(
    title: String,
    message: String,
    onEdit: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.08f)),
        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = DangerRed)
                Text(text = message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onEdit) {
                Text("Fix", color = DangerRed, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageThumbnailTile(
    renderer: DocumentRenderer,
    docVersion: Int,
    pageIndex: Int,
    cropCountOnPage: Int,
    accentColor: Color,
    onOpenCropper: () -> Unit,
    onQuickAddFullPage: () -> Unit
) {
    var thumbnail by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var loadFinished by remember(docVersion, pageIndex) { mutableStateOf(false) }

    LaunchedEffect(docVersion, pageIndex) {
        loadFinished = false
        val bmp = withContext(Dispatchers.IO) {
            renderer.renderThumbnail(pageIndex, targetWidthPx = 360)
        }
        thumbnail = bmp
        loadFinished = true
    }

    val hasCrops = cropCountOnPage > 0

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (hasCrops) 3.dp else 1.dp,
                color = if (hasCrops) accentColor else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .combinedClickable(
                onClick = onOpenCropper,
                onLongClick = onOpenCropper
            )
            .testTag("page_thumb_$pageIndex"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = if (hasCrops) 4.dp else 1.dp)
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
            } else if (!loadFinished) {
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
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = "Could not render page ${pageIndex + 1}",
                        tint = DangerRed.copy(alpha = 0.7f),
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Page unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Bottom-left page number pill
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.65f),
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

            // Bottom-right subtle crop hint pill
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = accentColor.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Crop,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Crop",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Top-right: Quick Full-Page "+" button or active crop count badge
            Surface(
                shape = CircleShape,
                color = if (hasCrops) accentColor else Color.Black.copy(alpha = 0.48f),
                border = BorderStroke(1.5.dp, Color.White),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { onQuickAddFullPage() }
                    .testTag("quick_add_page_$pageIndex")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (hasCrops) {
                        Text(
                            text = cropCountOnPage.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Quick add full page ${pageIndex + 1}",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

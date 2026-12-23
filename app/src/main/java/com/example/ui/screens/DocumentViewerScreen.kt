package com.example.ui.screens

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.horizontalScroll
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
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
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.draw.alpha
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
import com.example.data.ai.AiImportStorageManager
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.CropFragment
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImportCacheManager
import com.example.data.util.ImportSessionManager
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.PageStitcher
import com.example.data.util.SavedImportSession
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import com.example.data.util.TimerSettings
import com.example.ui.components.BoxCropDialog
import com.example.ui.components.DestinationSelectorDialog
import com.example.ui.components.EditorDocTab
import com.example.ui.components.MiddleEllipsisText
import com.example.ui.components.EmptyTabDocumentPlaceholder
import com.example.ui.components.ExtractionTrayBar
import com.example.ui.components.ImportSourceSelectorDialog
import com.example.ui.components.LoadedDocStatusStrip
import com.example.ui.components.MarksWheelStepper
import com.example.ui.components.PaperMemoTabBar
import com.example.ui.components.PaperYearTagPickerCard
import com.example.ui.components.PermissionDeniedDialog
import com.example.ui.components.VerticalTrimPreview
import com.example.ui.components.openAppPermissionSettings
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs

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

data class AiReviewInitData(
    val result: AiImportResultEntity,
    val paper: AiImportPaperEntity
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerScreen(
    subjectId: Long,
    subject: SubjectEntity? = null,
    topics: List<TopicEntity>,
    existingQuestionsInSubject: List<QuestionEntity> = emptyList(),
    targetTopicId: Long?,
    initialDocUri: Uri?,
    initialDocUris: List<Uri>? = null,
    replaceQuestionId: Long? = null,
    isReplacingAnswer: Boolean = false,
    initialSession: SavedImportSession? = null,
    targetQuestionLabel: String? = null,
    allSubjects: List<SubjectEntity> = emptyList(),
    getTopicsForSubject: ((Long) -> Flow<List<TopicEntity>>)? = null,
    aiReviewData: AiReviewInitData? = null,
    aiFailedPaper: AiImportPaperEntity? = null,
    onAiReviewAccepted: suspend (resultId: Long, savedQuestionId: Long) -> Unit = { _, _ -> },
    onAiAddReferencePage: (suspend (resultId: Long, pageNumber: Int) -> AiImportResultEntity?)? = null,
    onBack: () -> Unit,
    onSaveQuestion: suspend (subjectId: Long, topicId: Long, qCropPath: String, aCropPath: String?, label: String?, marks: Int?, paperYear: Int?, paperType: String?) -> Result<Long>,
    onReplaceCrop: suspend (questionId: Long, cropPath: String, isAnswer: Boolean) -> Result<Unit>,
    onAddNewTopic: (subjectId: Long, name: String, onAdded: (Long) -> Unit) -> Unit,
    onCheckDuplicate: suspend (subjectId: Long, hash: String) -> Boolean = { _, _ -> false },
    onCheckTopicDuplicate: (suspend (topicId: Long, hash: String) -> QuestionEntity?)? = null,
    onViewExistingQuestion: ((subjectId: Long, topicId: Long, questionId: Long) -> Unit)? = null,
    onSessionSaved: () -> Unit = {},
    onSessionFinishedOrDiscarded: () -> Unit = {},
    onSaveDestination: (subjectId: Long, topicId: Long) -> Unit = { _, _ -> },
    onLowStorage: (LowStorageCheckResult) -> Unit = {},
    onOpenTypeOrPaste: ((topicId: Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isAiReviewMode = aiReviewData != null
    val isAiFailedManualMode = aiReviewData == null && aiFailedPaper != null
    val isAiGuidedMode = isAiReviewMode || isAiFailedManualMode

    val sessionId = rememberSaveable(initialSession?.sessionId) {
        initialSession?.sessionId ?: UUID.randomUUID().toString()
    }
    var sessionCompletedOrDiscarded by rememberSaveable { mutableStateOf(false) }

    val replaceOnlyAnswer = replaceQuestionId != null && isReplacingAnswer
    val replaceOnlyQuestion = replaceQuestionId != null && !isReplacingAnswer
    val hasIncomingShare = initialDocUri != null || !initialDocUris.isNullOrEmpty()
    val needsDestinationStep = !isAiGuidedMode && replaceQuestionId == null && !hasIncomingShare

    // Subject is strictly locked to subjectId throughout import
    val currentSubject = remember(subject, allSubjects, subjectId) {
        subject ?: allSubjects.firstOrNull { it.id == subjectId }
    }
    val currentSubjectName = currentSubject?.name ?: "Subject"
    val currentSubjectColor = currentSubject?.let { Color(it.color) } ?: DeepTeal

    val activeTopics by remember(subjectId, topics) {
        getTopicsForSubject?.invoke(subjectId) ?: flowOf(topics)
    }.collectAsStateWithLifecycle(initialValue = topics)

    val questionCountByTopic = remember(existingQuestionsInSubject) {
        existingQuestionsInSubject.groupingBy { it.topicId }.eachCount()
    }

    // Step 1 ("Where is this going?") state — survives rotation
    var currentTopicId by rememberSaveable {
        mutableLongStateOf(
            when {
                aiReviewData != null -> aiReviewData.result.topicId
                initialSession != null && initialSession.topicId > 0L -> initialSession.topicId
                targetTopicId != null -> targetTopicId
                !needsDestinationStep -> topics.firstOrNull()?.id ?: 0L
                else -> 0L
            }
        )
    }
    var hasSelectedTopic by rememberSaveable {
        mutableStateOf(
            aiReviewData != null ||
                (initialSession != null && initialSession.topicId > 0L) ||
                targetTopicId != null ||
                (!needsDestinationStep && currentTopicId > 0L)
        )
    }
    var hasConfirmedDestination by rememberSaveable {
        mutableStateOf(isAiGuidedMode || (initialSession?.hasConfirmedDestination ?: !needsDestinationStep))
    }
    var showDestinationDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeTopics, targetTopicId, needsDestinationStep, isAiGuidedMode) {
        if (activeTopics.isEmpty()) return@LaunchedEffect
        val validCurrent = activeTopics.any { it.id == currentTopicId }
        if (!validCurrent) {
            if (targetTopicId != null && activeTopics.any { it.id == targetTopicId }) {
                currentTopicId = targetTopicId
                hasSelectedTopic = true
            } else if (!needsDestinationStep) {
                currentTopicId = activeTopics.first().id
                hasSelectedTopic = true
            } else {
                hasSelectedTopic = false
            }
        }
    }

    val currentTopic = remember(activeTopics, currentTopicId) {
        activeTopics.firstOrNull { it.id == currentTopicId }
    }
    val currentTopicName = currentTopic?.name ?: "Topic"
    val currentTopicColor = currentTopic?.let { Color(it.color) } ?: DeepTeal

    // Active Editor State: PAPER / MEMO tab + optional TRIM step (AI review) + REVIEW_AND_SAVE view
    var activeTabName by rememberSaveable {
        mutableStateOf(
            when {
                initialSession != null -> if (initialSession.activeTab == 1) EditorDocTab.MEMO.name else EditorDocTab.PAPER.name
                replaceOnlyAnswer -> EditorDocTab.MEMO.name
                else -> EditorDocTab.PAPER.name
            }
        )
    }
    val activeTab = remember(activeTabName) {
        runCatching { EditorDocTab.valueOf(activeTabName) }.getOrDefault(EditorDocTab.PAPER)
    }
    var inTrimStep by rememberSaveable { mutableStateOf(false) }
    var trimTabName by rememberSaveable { mutableStateOf(EditorDocTab.PAPER.name) }
    val activeTrimTab = remember(trimTabName) {
        runCatching { EditorDocTab.valueOf(trimTabName) }.getOrDefault(EditorDocTab.PAPER)
    }
    var inReviewStep by rememberSaveable { mutableStateOf(initialSession?.inReviewStep ?: false) }

    // Cached Document Paths (survives rotation, process death & Android cache clears)
    var paperCachedPaths by rememberSaveable(stateSaver = stringListSaver) {
        mutableStateOf(
            aiReviewData?.paper?.getQuestionPaths()
                ?: aiFailedPaper?.getQuestionPaths()
                ?: initialSession?.paperPaths
                ?: emptyList()
        )
    }
    var paperDisplayTitle by rememberSaveable {
        mutableStateOf(
            aiReviewData?.paper?.displayName
                ?: aiFailedPaper?.displayName
                ?: ""
        )
    }
    var paperIsPdf by rememberSaveable {
        mutableStateOf(
            aiReviewData?.paper?.questionIsPdf
                ?: aiFailedPaper?.questionIsPdf
                ?: initialSession?.paperIsPdf
                ?: false
        )
    }
    var memoCachedPaths by rememberSaveable(stateSaver = stringListSaver) {
        mutableStateOf(
            aiReviewData?.paper?.getMemoPaths()
                ?: aiFailedPaper?.getMemoPaths()
                ?: initialSession?.memoPaths
                ?: emptyList()
        )
    }
    var memoDisplayTitle by rememberSaveable {
        mutableStateOf(
            aiReviewData?.paper?.memoDisplayName
                ?: aiFailedPaper?.memoDisplayName
                ?: ""
        )
    }
    var memoIsPdf by rememberSaveable {
        mutableStateOf(
            aiReviewData?.paper?.memoIsPdf
                ?: aiFailedPaper?.memoIsPdf
                ?: initialSession?.memoIsPdf
                ?: false
        )
    }

    // Queued crop fragments for current question + answer
    var questionFragments by rememberSaveable(stateSaver = fragmentListSaver) {
        mutableStateOf(
            if (aiReviewData != null) {
                val maxQ = aiReviewData.paper.questionPageCount
                val fromQ = aiReviewData.result.qFromPage.coerceAtLeast(1)
                val toQ = aiReviewData.result.qToPage.coerceAtLeast(fromQ)
                val extraPages = aiReviewData.result.getExtraQuestionPages()
                if (maxQ > 0) {
                    val basePages = (fromQ..toQ).filter { it in 1..maxQ }
                    val orderedPages = (basePages + extraPages.filter { it in 1..maxQ }).distinct().sorted()
                    orderedPages.map { CropFragment(pageIndex = it - 1) }
                } else {
                    emptyList()
                }
            } else {
                initialSession?.questionFragments ?: emptyList()
            }
        )
    }
    var answerFragments by rememberSaveable(stateSaver = fragmentListSaver) {
        mutableStateOf(
            if (aiReviewData != null && aiReviewData.result.memoFromPage != null && aiReviewData.result.memoToPage != null) {
                val maxM = aiReviewData.paper.memoPageCount
                val fromM = aiReviewData.result.memoFromPage.coerceAtLeast(1)
                val toM = aiReviewData.result.memoToPage.coerceAtLeast(fromM)
                if (maxM > 0) {
                    (fromM..toM).filter { it in 1..maxM }.map { CropFragment(pageIndex = it - 1) }
                } else {
                    emptyList()
                }
            } else {
                initialSession?.answerFragments ?: emptyList()
            }
        )
    }

    // Fine top/bottom vertical trim fractions in Trim / Review
    var qTrimTop by rememberSaveable { mutableFloatStateOf(aiReviewData?.result?.trimTop ?: initialSession?.qTrimTop ?: 0f) }
    var qTrimBottom by rememberSaveable { mutableFloatStateOf(aiReviewData?.result?.trimBottom ?: initialSession?.qTrimBottom ?: 1f) }
    var aTrimTop by rememberSaveable { mutableFloatStateOf(aiReviewData?.result?.memoTrimTop ?: initialSession?.aTrimTop ?: 0f) }
    var aTrimBottom by rememberSaveable { mutableFloatStateOf(aiReviewData?.result?.memoTrimBottom ?: initialSession?.aTrimBottom ?: 1f) }

    var activeOutlineNotice by rememberSaveable(aiReviewData?.result?.id) {
        mutableStateOf(aiReviewData?.result?.outlineNotice)
    }
    var activeRefNotice by rememberSaveable(aiReviewData?.result?.id) {
        mutableStateOf(aiReviewData?.result?.referenceNotice)
    }
    var activeSuggestedRefPage by rememberSaveable(aiReviewData?.result?.id) {
        mutableStateOf(aiReviewData?.result?.suggestedRefPage)
    }

    fun applyAddReferencePage(pageNumber: Int) {
        val targetIndex = pageNumber - 1
        if (questionFragments.none { it.pageIndex == targetIndex }) {
            questionFragments = (questionFragments + CropFragment(pageIndex = targetIndex)).sortedBy { it.pageIndex }
            qTrimTop = 0f
            qTrimBottom = 1f
        }
        val resId = aiReviewData?.result?.id
        if (resId != null && onAiAddReferencePage != null) {
            scope.launch {
                val updated = onAiAddReferencePage.invoke(resId, pageNumber)
                if (updated != null) {
                    activeRefNotice = updated.referenceNotice
                    activeSuggestedRefPage = updated.suggestedRefPage
                } else {
                    activeRefNotice = null
                    activeSuggestedRefPage = null
                }
            }
        } else {
            activeRefNotice = null
            activeSuggestedRefPage = null
        }
    }

    // Session Multi-Question Loop State (per-topic label continuation)
    var lastSavedLabelByTopic by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var labelInput by rememberSaveable { mutableStateOf(initialSession?.labelInput ?: "") }
    var lastSuggestedMarks by rememberSaveable {
        mutableStateOf(TimerSettings.getPreferences(context).lastSuggestedMarks)
    }
    var selectedMarks by rememberSaveable { mutableStateOf<Int?>(initialSession?.selectedMarks) }
    var showMarksWheel by rememberSaveable { mutableStateOf(initialSession?.selectedMarks != null) }
    var selectedPaperYear by rememberSaveable { mutableStateOf<Int?>(initialSession?.selectedPaperYear) }
    var selectedPaperType by rememberSaveable { mutableStateOf<String?>(initialSession?.selectedPaperType) }
    var savedSessionCount by rememberSaveable { mutableIntStateOf(initialSession?.savedCountInSession ?: 0) }
    var savedSessionNotice by rememberSaveable { mutableStateOf<String?>(null) }

    fun suggestLabelForTopic(topicId: Long): String {
        val inTopic = existingQuestionsInSubject.filter { it.topicId == topicId }
        val seed = lastSavedLabelByTopic[topicId] ?: inTopic.lastOrNull()?.label
        return ImageProcessingUtils.suggestNextLabel(seed, inTopic.size)
    }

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
    var isBuildingInitialPreview by remember { mutableStateOf(false) }
    var isUpgradingPreview by remember { mutableStateOf(false) }
    var isSavingPages by remember { mutableStateOf(false) }
    var savingProgressText by remember { mutableStateOf("Trimming & saving WebP...") }
    var saveErrorMessage by remember { mutableStateOf<String?>(null) }
    var passwordProtectedError by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Review Preview Files & Errors
    var qPreviewFile by remember { mutableStateOf<File?>(null) }
    var qPreviewError by remember { mutableStateOf<String?>(null) }
    var aPreviewFile by remember { mutableStateOf<File?>(null) }
    var aPreviewError by remember { mutableStateOf<String?>(null) }

    // Interactive Box Crop Dialog State
    var cropDialogPageIndex by remember { mutableStateOf<Int?>(null) }

    // Source Selector Dialog (only auto-opens immediately when skipping destination step, e.g. replace crop)
    var sourceSelectorIsForMemo by rememberSaveable { mutableStateOf(replaceOnlyAnswer) }
    var showSourceSelector by rememberSaveable {
        mutableStateOf(
            !isAiGuidedMode &&
                hasConfirmedDestination &&
                initialDocUri == null &&
                (initialDocUris == null || initialDocUris.isEmpty()) &&
                paperCachedPaths.isEmpty() &&
                memoCachedPaths.isEmpty() &&
                initialSession?.hasAnyLoadedDocument() != true
        )
    }

    var showDuplicateWarningDialog by remember { mutableStateOf(false) }
    var duplicateMatchedQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var duplicatePendingAction by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var duplicateSkipAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Auto-save import session state whenever documents or edits are in progress
    LaunchedEffect(
        isAiGuidedMode,
        sessionCompletedOrDiscarded,
        currentTopicId,
        hasConfirmedDestination,
        paperCachedPaths,
        paperIsPdf,
        memoCachedPaths,
        memoIsPdf,
        questionFragments,
        answerFragments,
        labelInput,
        selectedMarks,
        selectedPaperYear,
        selectedPaperType,
        qTrimTop,
        qTrimBottom,
        aTrimTop,
        aTrimBottom,
        activeTabName,
        inReviewStep,
        savedSessionCount
    ) {
        if (isAiGuidedMode || sessionCompletedOrDiscarded) return@LaunchedEffect
        if (paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty()) return@LaunchedEffect
        val snapshot = SavedImportSession(
            sessionId = sessionId,
            subjectId = subjectId,
            topicId = currentTopicId,
            hasConfirmedDestination = hasConfirmedDestination,
            paperPaths = paperCachedPaths,
            paperIsPdf = paperIsPdf,
            memoPaths = memoCachedPaths,
            memoIsPdf = memoIsPdf,
            questionFragments = questionFragments,
            answerFragments = answerFragments,
            labelInput = labelInput,
            selectedMarks = selectedMarks,
            selectedPaperYear = selectedPaperYear,
            selectedPaperType = selectedPaperType,
            qTrimTop = qTrimTop,
            qTrimBottom = qTrimBottom,
            aTrimTop = aTrimTop,
            aTrimBottom = aTrimBottom,
            activeTab = if (activeTab == EditorDocTab.MEMO) 1 else 0,
            inReviewStep = inReviewStep,
            replaceQuestionId = replaceQuestionId,
            isReplacingAnswer = isReplacingAnswer,
            savedCountInSession = savedSessionCount,
            updatedAt = System.currentTimeMillis()
        )
        withContext(Dispatchers.IO) {
            ImportSessionManager.saveSession(context, snapshot)
        }
        onSessionSaved()
    }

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
                paperRenderer.openFromCachedPaths(
                    paths = paperCachedPaths,
                    isPdfHint = paperIsPdf,
                    titleOverride = paperDisplayTitle.ifBlank { null }
                )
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
                memoRenderer.openFromCachedPaths(
                    paths = memoCachedPaths,
                    isPdfHint = memoIsPdf,
                    titleOverride = memoDisplayTitle.ifBlank { null }
                )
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
            val newlyCreatedSessionPaths = mutableListOf<String>()
            try {
                val spaceCheck = withContext(Dispatchers.IO) {
                    val estimatedBytes = StorageManager.estimateUriSizeBytes(context, uris)
                    StorageManager.checkFreeSpace(context, estimatedBytes)
                }
                if (!spaceCheck.hasEnoughSpace) {
                    isLoadingDocument = false
                    onLowStorage(spaceCheck)
                    return@launch
                }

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

                    val pickedTitle = run {
                        val rawName = AiImportStorageManager.resolveDisplayName(
                            context = context,
                            uri = uris.first(),
                            fallback = if (inferredPdf) "Paper" else "Images"
                        )
                        val stem = rawName.substringBeforeLast('.').ifBlank { rawName }
                        if (!inferredPdf && uris.size > 1) "$stem (${uris.size} pages)" else stem
                    }

                    val cachedFiles = ImportCacheManager.copyUrisToCache(
                        context = context,
                        uris = uris,
                        isPdfHint = inferredPdf
                    )

                    val durablePaths = ImportSessionManager.copyFilesIntoSession(
                        context = context,
                        sessionId = sessionId,
                        sourcePaths = cachedFiles.map { it.absolutePath },
                        rolePrefix = if (forMemo) "memo" else "paper"
                    ).ifEmpty { cachedFiles.map { it.absolutePath } }
                    newlyCreatedSessionPaths.addAll(durablePaths)
                    val durableFiles = durablePaths.map { File(it) }

                    val actualIsPdf = inferredPdf ||
                        (durableFiles.size == 1 && durableFiles.first().extension.equals("pdf", ignoreCase = true))
                    val result = if (actualIsPdf) {
                        targetRenderer.openCachedPdf(durableFiles.first(), titleOverride = pickedTitle)
                    } else {
                        targetRenderer.openCachedImages(durableFiles, title = pickedTitle)
                    }
                    Pair(Triple(result, durablePaths, actualIsPdf), pickedTitle)
                }

                val (tripleOutcome, pickedTitle) = loadOutcome
                val (result, paths, actualIsPdf) = tripleOutcome
                when (result) {
                    is DocumentLoadResult.Success -> {
                        if (forMemo) {
                            memoCachedPaths = paths
                            memoDisplayTitle = pickedTitle
                            memoIsPdf = actualIsPdf
                            answerFragments = emptyList()
                            aTrimTop = 0f
                            aTrimBottom = 1f
                            memoDocVersion++
                            activeTabName = EditorDocTab.MEMO.name
                        } else {
                            paperCachedPaths = paths
                            paperDisplayTitle = pickedTitle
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
                        withContext(Dispatchers.IO) {
                            StorageManager.deletePartialFiles(newlyCreatedSessionPaths)
                        }
                        isLoadingDocument = false
                        passwordProtectedError = true
                    }
                    is DocumentLoadResult.Error -> {
                        withContext(Dispatchers.IO) {
                            StorageManager.deletePartialFiles(newlyCreatedSessionPaths)
                        }
                        Log.e(IMPORT_LOG_TAG, "DocumentLoadResult.Error: ${result.message}")
                        isLoadingDocument = false
                        errorMessage = result.message
                    }
                }
            } catch (e: SecurityException) {
                withContext(Dispatchers.IO) {
                    StorageManager.deletePartialFiles(newlyCreatedSessionPaths)
                }
                Log.e(IMPORT_LOG_TAG, "File access denied", e)
                isLoadingDocument = false
                errorMessage = "File access permission was denied. Please grant access or choose another file from Gallery or Storage."
            } catch (e: Exception) {
                withContext(Dispatchers.IO) {
                    StorageManager.deletePartialFiles(newlyCreatedSessionPaths)
                }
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

    // Prepare stitched previews whenever entering TRIM or REVIEW step:
    // Pass 1 builds fast low-res preview (420px) immediately;
    // Pass 2 upgrades seamlessly in the background to full sharp resolution without flashing a spinner.
    LaunchedEffect(
        isAiReviewMode,
        inTrimStep,
        inReviewStep,
        questionFragments,
        answerFragments,
        paperDocVersion,
        memoDocVersion
    ) {
        if (inTrimStep || inReviewStep) {
            if (inReviewStep && labelInput.isBlank() && replaceQuestionId == null && !isAiReviewMode) {
                labelInput = suggestLabelForTopic(currentTopicId)
            }

            isBuildingInitialPreview = true
            isUpgradingPreview = false
            qPreviewError = null
            aPreviewError = null
            saveErrorMessage = null
            val cacheDir = ImportCacheManager.getCacheDir(context)
            val answerRenderer = if (hasSeparateMemo) memoRenderer else paperRenderer
            val useAutoTrim = !isAiGuidedMode

            // Pass 1: Fast low-resolution preview
            val (fastQOut, fastAOut) = withContext(Dispatchers.IO) {
                val qFast = if (!replaceOnlyAnswer && questionFragments.isNotEmpty()) {
                    PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = paperRenderer,
                        fragments = questionFragments,
                        targetDir = cacheDir,
                        prefix = "preview_q_fast",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        quality = 65,
                        deduplicateExisting = false,
                        maxWidthPx = 420,
                        autoTrimMargins = useAutoTrim
                    )
                } else null

                val aFast = if (!replaceOnlyQuestion && answerFragments.isNotEmpty()) {
                    PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = answerRenderer,
                        fragments = answerFragments,
                        targetDir = cacheDir,
                        prefix = "preview_a_fast",
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        quality = 65,
                        deduplicateExisting = false,
                        maxWidthPx = 420,
                        autoTrimMargins = useAutoTrim
                    )
                } else null

                Pair(qFast, aFast)
            }

            if (!isActive) return@LaunchedEffect

            qPreviewFile = fastQOut?.result?.filePath?.let { File(it) }
            qPreviewError = fastQOut?.errorReason
            aPreviewFile = fastAOut?.result?.filePath?.let { File(it) }
            aPreviewError = fastAOut?.errorReason
            isBuildingInitialPreview = false

            // Pass 2: Seamless sharp preview upgrade in background
            if ((fastQOut?.result != null) || (fastAOut?.result != null)) {
                isUpgradingPreview = true
                val (sharpQOut, sharpAOut) = withContext(Dispatchers.IO) {
                    val qSharp = if (fastQOut?.result != null) {
                        PageStitcher.stitchFragmentsAndSaveToWebP(
                            renderer = paperRenderer,
                            fragments = questionFragments,
                            targetDir = cacheDir,
                            prefix = "preview_q_sharp",
                            topTrimFraction = 0f,
                            bottomTrimFraction = 1f,
                            quality = 82,
                            deduplicateExisting = false,
                            maxWidthPx = StorageSettings.TARGET_MAX_WIDTH_PX,
                            autoTrimMargins = useAutoTrim
                        )
                    } else null

                    val aSharp = if (fastAOut?.result != null) {
                        PageStitcher.stitchFragmentsAndSaveToWebP(
                            renderer = answerRenderer,
                            fragments = answerFragments,
                            targetDir = cacheDir,
                            prefix = "preview_a_sharp",
                            topTrimFraction = 0f,
                            bottomTrimFraction = 1f,
                            quality = 82,
                            deduplicateExisting = false,
                            maxWidthPx = StorageSettings.TARGET_MAX_WIDTH_PX,
                            autoTrimMargins = useAutoTrim
                        )
                    } else null

                    Pair(qSharp, aSharp)
                }

                if (isActive) {
                    sharpQOut?.result?.filePath?.let { File(it) }?.let { qPreviewFile = it }
                    sharpAOut?.result?.filePath?.let { File(it) }?.let { aPreviewFile = it }
                    isUpgradingPreview = false
                }
            }
        } else {
            isBuildingInitialPreview = false
            isUpgradingPreview = false
        }
    }

    fun resetCurrentQuestionDraft() {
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
        saveErrorMessage = null
        isSavingPages = false
        inReviewStep = false
        activeTabName = EditorDocTab.PAPER.name
    }

    suspend fun finalizeSave(
        qPath: String,
        aPath: String?,
        savedLabel: String?,
        savedMarks: Int?,
        savedPaperYear: Int?,
        savedPaperType: String?
    ) {
        val dbResult = onSaveQuestion(
            subjectId,
            currentTopicId,
            qPath,
            aPath,
            savedLabel,
            savedMarks,
            savedPaperYear,
            savedPaperType
        )
        if (dbResult.isFailure) {
            isSavingPages = false
            saveErrorMessage = dbResult.exceptionOrNull()?.localizedMessage
                ?: "Failed to save database record. Your cropped image files are preserved safely."
            return
        }

        val savedQuestionId = dbResult.getOrNull() ?: 0L
        if (aiReviewData != null && savedQuestionId > 0L) {
            onAiReviewAccepted(aiReviewData.result.id, savedQuestionId)
            withContext(Dispatchers.Main) {
                onSaveDestination(subjectId, currentTopicId)
                isSavingPages = false
                sessionCompletedOrDiscarded = true
                runCatching {
                    Toast.makeText(context, "Accepted and saved to $currentTopicName", Toast.LENGTH_SHORT).show()
                }
                onBack()
            }
            return
        }

        withContext(Dispatchers.Main) {
            onSaveDestination(subjectId, currentTopicId)
            if (!savedLabel.isNullOrBlank()) {
                lastSavedLabelByTopic = lastSavedLabelByTopic + (currentTopicId to savedLabel)
            }
            if (savedMarks != null) {
                lastSuggestedMarks = savedMarks
                TimerSettings.setLastSuggestedMarks(context, savedMarks)
            }
            savedSessionCount += 1
            savedSessionNotice = "Saved ${savedLabel ?: "Question"} to $currentTopicName"
            runCatching {
                Toast.makeText(context, "Saved ${savedLabel ?: "Question"} to $currentTopicName", Toast.LENGTH_SHORT).show()
            }

            // Reset only current crop fragments — keep Paper, Memo & Year/Paper tags loaded for Q2..Q5!
            resetCurrentQuestionDraft()
        }
    }

    fun saveStitchedQuestion() {
        val vaultDir = File(context.filesDir, "question_vault")
        val quality = StorageSettings.getQuality(context).webpQuality
        saveErrorMessage = null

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

            scope.launch {
                val spaceCheck = withContext(Dispatchers.IO) {
                    val estimatedBytes = targetFragments.size.coerceAtLeast(1) * 4L * 1024L * 1024L
                    StorageManager.checkFreeSpace(context, estimatedBytes)
                }
                if (!spaceCheck.hasEnoughSpace) {
                    onLowStorage(spaceCheck)
                    return@launch
                }

                isSavingPages = true
                savingProgressText = "Saving question part 1 of 1..."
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
                    if (outcome.result != null) {
                        val dbResult = onReplaceCrop(replaceQuestionId, outcome.result.filePath, isReplacingAnswer)
                        isSavingPages = false
                        if (dbResult.isSuccess) {
                            sessionCompletedOrDiscarded = true
                            withContext(Dispatchers.IO) {
                                ImportSessionManager.discardSession(context, sessionId)
                            }
                            withContext(Dispatchers.Main) {
                                onSessionFinishedOrDiscarded()
                                runCatching {
                                    Toast.makeText(context, "Pages successfully replaced!", Toast.LENGTH_SHORT).show()
                                }
                                onBack()
                            }
                        } else {
                            saveErrorMessage = dbResult.exceptionOrNull()?.localizedMessage
                                ?: "Failed to update database record. Your cropped image file was preserved."
                        }
                    } else {
                        isSavingPages = false
                        saveErrorMessage = outcome.errorReason ?: "Could not stitch and save replacement crop."
                    }
                } catch (e: Exception) {
                    Log.e(IMPORT_LOG_TAG, "Replacement save failed", e)
                    isSavingPages = false
                    saveErrorMessage = "Failed to save: ${e.localizedMessage ?: "Unknown error"}"
                }
            }
            return
        }

        if (questionFragments.isEmpty()) {
            Toast.makeText(context, "Crop at least one question region", Toast.LENGTH_SHORT).show()
            return
        }

        val finalLabel: String? = if (isAiReviewMode) {
            labelInput.trim().ifBlank { null }
        } else {
            labelInput.trim().ifBlank { suggestLabelForTopic(currentTopicId) }
        }
        val answerRenderer = if (hasSeparateMemo) memoRenderer else paperRenderer
        val includeAnswer = answerFragments.isNotEmpty() && answerRenderer.pageCount > 0
        val totalParts = if (includeAnswer) 2 else 1

        scope.launch {
            val spaceCheck = withContext(Dispatchers.IO) {
                val fragCount = (questionFragments.size + if (includeAnswer) answerFragments.size else 0).coerceAtLeast(1)
                StorageManager.checkFreeSpace(context, fragCount * 4L * 1024L * 1024L)
            }
            if (!spaceCheck.hasEnoughSpace) {
                onLowStorage(spaceCheck)
                return@launch
            }

            isSavingPages = true
            savingProgressText = "Saving question part 1 of $totalParts..."
            var newlyWrittenQPath: String? = null
            try {
                val existingVaultPaths = withContext(Dispatchers.IO) {
                    vaultDir.listFiles()?.map { it.absolutePath }?.toSet() ?: emptySet()
                }
                val qOut = withContext(Dispatchers.IO) {
                    PageStitcher.stitchFragmentsAndSaveToWebP(
                        renderer = paperRenderer,
                        fragments = questionFragments,
                        targetDir = vaultDir,
                        prefix = "q_strand",
                        topTrimFraction = qTrimTop,
                        bottomTrimFraction = qTrimBottom,
                        quality = quality,
                        deduplicateExisting = true,
                        autoTrimMargins = !isAiGuidedMode
                    )
                }

                if (qOut.result == null) {
                    isSavingPages = false
                    saveErrorMessage = qOut.errorReason ?: "Could not stitch and save question strand."
                    return@launch
                }
                if (qOut.result.filePath !in existingVaultPaths) {
                    newlyWrittenQPath = qOut.result.filePath
                }

                val aOut = if (includeAnswer) {
                    savingProgressText = "Saving question part 2 of $totalParts..."
                    withContext(Dispatchers.IO) {
                        PageStitcher.stitchFragmentsAndSaveToWebP(
                            renderer = answerRenderer,
                            fragments = answerFragments,
                            targetDir = vaultDir,
                            prefix = "a_strand",
                            topTrimFraction = aTrimTop,
                            bottomTrimFraction = aTrimBottom,
                            quality = quality,
                            deduplicateExisting = true,
                            autoTrimMargins = !isAiGuidedMode
                        )
                    }
                } else null

                if (includeAnswer && aOut?.result == null) {
                    withContext(Dispatchers.IO) {
                        StorageManager.deletePartialFiles(listOf(newlyWrittenQPath))
                    }
                    isSavingPages = false
                    saveErrorMessage = aOut?.errorReason ?: "Could not stitch and save answer memo strand."
                    return@launch
                }

                val matchedDup = withContext(Dispatchers.IO) {
                    onCheckTopicDuplicate?.invoke(currentTopicId, qOut.result.sha256Hash)
                        ?: if (onCheckDuplicate(subjectId, qOut.result.sha256Hash)) {
                            QuestionEntity(id = -1L, topicId = currentTopicId, label = null)
                        } else {
                            null
                        }
                }

                val marksToSave = selectedMarks
                val yearToSave = selectedPaperYear
                val paperTypeToSave = selectedPaperType
                if (matchedDup != null) {
                    isSavingPages = false
                    duplicateMatchedQuestion = matchedDup
                    duplicatePendingAction = {
                        isSavingPages = true
                        savingProgressText = "Saving to database..."
                        finalizeSave(qOut.result.filePath, aOut?.result?.filePath, finalLabel, marksToSave, yearToSave, paperTypeToSave)
                    }
                    duplicateSkipAction = {
                        if (isAiReviewMode) {
                            Toast.makeText(context, "Cancelled saving duplicate", Toast.LENGTH_SHORT).show()
                        } else {
                            resetCurrentQuestionDraft()
                            Toast.makeText(context, "Skipped duplicate question", Toast.LENGTH_SHORT).show()
                        }
                    }
                    showDuplicateWarningDialog = true
                } else {
                    savingProgressText = "Saving to database..."
                    finalizeSave(qOut.result.filePath, aOut?.result?.filePath, finalLabel, marksToSave, yearToSave, paperTypeToSave)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.IO) {
                    StorageManager.deletePartialFiles(listOf(newlyWrittenQPath))
                }
                Log.e(IMPORT_LOG_TAG, "Save stitched question failed", e)
                isSavingPages = false
                saveErrorMessage = "Failed to save question: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    BackHandler {
        when {
            cropDialogPageIndex != null -> cropDialogPageIndex = null
            inReviewStep -> {
                saveErrorMessage = null
                inReviewStep = false
                if (isAiReviewMode) {
                    inTrimStep = true
                }
            }
            inTrimStep -> {
                inTrimStep = false
            }
            hasConfirmedDestination && needsDestinationStep &&
                paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty() -> {
                hasConfirmedDestination = false
            }
            else -> onBack()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = when {
                                !hasConfirmedDestination -> "Where is this going?"
                                inReviewStep -> "Review & Save"
                                inTrimStep -> "Trim Cut Lines"
                                isAiReviewMode -> "Select Pages (${aiReviewData?.result?.questionLabel ?: "AI"})"
                                isAiFailedManualMode -> "Select Pages"
                                replaceOnlyAnswer -> "Replace Answer Memo"
                                replaceOnlyQuestion -> "Replace Question Crop"
                                else -> "Past Paper Studio"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isAiReviewMode && aiReviewData != null) {
                            MiddleEllipsisText(
                                text = aiReviewData.paper.displayName,
                                suffix = " · ${aiReviewData.result.questionLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (isAiFailedManualMode && aiFailedPaper != null) {
                            MiddleEllipsisText(
                                text = aiFailedPaper.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (hasConfirmedDestination && savedSessionCount > 0 && !inReviewStep && !inTrimStep) {
                            Text(
                                text = "$savedSessionCount saved this session",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when {
                                inReviewStep -> {
                                    saveErrorMessage = null
                                    inReviewStep = false
                                    if (isAiReviewMode) {
                                        inTrimStep = true
                                    }
                                }
                                inTrimStep -> {
                                    inTrimStep = false
                                }
                                hasConfirmedDestination && needsDestinationStep &&
                                    paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty() -> {
                                    hasConfirmedDestination = false
                                }
                                else -> onBack()
                            }
                        },
                        modifier = Modifier.testTag("doc_viewer_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (hasConfirmedDestination && !inReviewStep && !inTrimStep && savedSessionCount > 0) {
                        TextButton(
                            onClick = {
                                sessionCompletedOrDiscarded = true
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        ImportSessionManager.discardSession(context, sessionId)
                                    }
                                    onSessionFinishedOrDiscarded()
                                    onBack()
                                }
                            },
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
            if (!hasConfirmedDestination) {
                val canContinue = hasSelectedTopic && activeTopics.any { it.id == currentTopicId }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = {
                                if (canContinue) {
                                    hasConfirmedDestination = true
                                    onSaveDestination(subjectId, currentTopicId)
                                    if (paperCachedPaths.isEmpty() && memoCachedPaths.isEmpty()) {
                                        sourceSelectorIsForMemo = false
                                        showSourceSelector = true
                                    }
                                }
                            },
                            enabled = canContinue,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (canContinue) currentTopicColor else DeepTeal
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("destination_continue_button")
                        ) {
                            Text(
                                text = "Continue",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                        }
                    }
                }
            } else if (!isLoadingDocument && errorMessage == null) {
                if (inTrimStep) {
                    val hasReadyTrimPreview = qPreviewFile != null || (answerFragments.isNotEmpty() && aPreviewFile != null)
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
                                onClick = { inTrimStep = false },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("step2_back_button")
                            ) {
                                Text("Back")
                            }

                            Button(
                                onClick = {
                                    inTrimStep = false
                                    inReviewStep = true
                                },
                                enabled = hasReadyTrimPreview,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("step2_review_save_button")
                            ) {
                                Text(
                                    text = "Review & Save",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                            }
                        }
                    }
                } else if (inReviewStep) {
                    val hasReadyPreview = if (replaceOnlyAnswer) {
                        aPreviewFile != null
                    } else {
                        qPreviewFile != null
                    }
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
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isSavingPages) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = currentTopicColor,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = savingProgressText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = currentTopicColor,
                                        modifier = Modifier.testTag("saving_progress_text")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        saveErrorMessage = null
                                        inReviewStep = false
                                        if (isAiReviewMode) {
                                            inTrimStep = true
                                        }
                                    },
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
                                    enabled = !isSavingPages && hasReadyPreview,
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
                                        text = when {
                                            isSavingPages -> savingProgressText
                                            replaceQuestionId != null -> "Save Replacement"
                                            else -> "Save to $currentTopicName"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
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
                            if (isAiGuidedMode) {
                                qTrimTop = 0f
                                qTrimBottom = 1f
                            }
                        },
                        onRemoveAnswerFragment = { id ->
                            answerFragments = answerFragments.filterNot { it.id == id }
                            if (isAiGuidedMode) {
                                aTrimTop = 0f
                                aTrimBottom = 1f
                            }
                        },
                        onReviewAndSave = {
                            savedSessionNotice = null
                            if (isAiReviewMode) {
                                trimTabName = if (questionFragments.isEmpty() && answerFragments.isNotEmpty()) {
                                    EditorDocTab.MEMO.name
                                } else {
                                    EditorDocTab.PAPER.name
                                }
                                inTrimStep = true
                            } else {
                                inReviewStep = true
                            }
                        },
                        reviewButtonLabel = if (isAiReviewMode) "Trim" else "Review",
                        reviewButtonTag = if (isAiReviewMode) "step1_trim_button" else "step1_next_button"
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            if (!hasConfirmedDestination) {
                DestinationPickerStep(
                    subjectName = currentSubjectName,
                    subjectColor = currentSubjectColor,
                    topics = activeTopics,
                    questionCountByTopic = questionCountByTopic,
                    selectedTopicId = if (hasSelectedTopic) currentTopicId else null,
                    onSelectTopic = { tId ->
                        currentTopicId = tId
                        hasSelectedTopic = true
                    },
                    onAddNewTopic = { name ->
                        onAddNewTopic(subjectId, name) { newId ->
                            currentTopicId = newId
                            hasSelectedTopic = true
                        }
                    }
                )
            } else if (isLoadingDocument || isSavingPages) {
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
                            text = if (isSavingPages) savingProgressText else loadingMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("import_loading_status_text")
                        )
                    }
                }
            } else if (errorMessage != null) {
                val isAccessDenied = (errorMessage ?: "").let {
                    it.contains("permission", ignoreCase = true) ||
                        it.contains("access denied", ignoreCase = true) ||
                        it.contains("security", ignoreCase = true)
                }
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
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (isAccessDenied) WarmAmber else DangerRed,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isAccessDenied) "File Access Denied" else "Could Not Process File",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isAccessDenied) WarmAmber else DangerRed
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
                            if (isAccessDenied) {
                                OutlinedButton(
                                    onClick = { openAppPermissionSettings(context) },
                                    modifier = Modifier.testTag("error_open_settings_button")
                                ) {
                                    Text("Open settings")
                                }
                            } else {
                                OutlinedButton(onClick = { errorMessage = null }) {
                                    Text("Dismiss")
                                }
                            }
                            Button(
                                onClick = {
                                    errorMessage = null
                                    sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
                                    showSourceSelector = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                            ) {
                                Text(if (isAccessDenied) "Choose another file" else "Choose File")
                            }
                        }
                    }
                }
            } else if (!inTrimStep && !inReviewStep) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (replaceQuestionId == null) {
                        SavingToDestinationBanner(
                            subjectName = currentSubjectName,
                            topicName = currentTopicName,
                            topicColor = currentTopicColor,
                            onChangeClick = { showDestinationDialog = true }
                        )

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
                    } else {
                        LockedQuestionDestinationBanner(
                            targetQuestionLabel = targetQuestionLabel,
                            questionId = replaceQuestionId,
                            isReplacingAnswer = isReplacingAnswer
                        )
                    }

                    // Non-blocking multi-question save confirmation banner
                    savedSessionNotice?.let { notice ->
                        Surface(
                            color = currentTopicColor.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saved_session_notice_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = currentTopicColor, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = notice,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = currentTopicColor
                                    )
                                }
                                TextButton(onClick = { savedSessionNotice = null }) {
                                    Text("Hide", style = MaterialTheme.typography.labelSmall, color = currentTopicColor)
                                }
                            }
                        }
                    }

                    if (activeStepRenderer.pageCount > 0) {
                        val activeDocTitle = when (activeTab) {
                            EditorDocTab.PAPER -> paperDisplayTitle.ifBlank { activeStepRenderer.documentTitle }
                            EditorDocTab.MEMO -> if (hasSeparateMemo) {
                                memoDisplayTitle.ifBlank { activeStepRenderer.documentTitle }
                            } else {
                                paperDisplayTitle.ifBlank { activeStepRenderer.documentTitle }
                            }
                        }
                        LoadedDocStatusStrip(
                            activeTab = activeTab,
                            docTitle = activeDocTitle,
                            pageCount = activeStepRenderer.pageCount,
                            hasSeparateMemo = hasSeparateMemo,
                            hasPaperLoaded = paperRenderer.pageCount > 0,
                            onPickFile = {
                                sourceSelectorIsForMemo = (activeTab == EditorDocTab.MEMO)
                                showSourceSelector = true
                            },
                            onUseSamePaperForMemo = {
                                memoCachedPaths = emptyList()
                                memoDisplayTitle = ""
                                memoRenderer.close()
                                answerFragments = emptyList()
                                memoDocVersion++
                            }
                        )

                        val isMemoActive = activeTab == EditorDocTab.MEMO
                        val activeFragments = if (isMemoActive) answerFragments else questionFragments
                        val badgeColor = if (isMemoActive) WarmAmber else DeepTeal
                        val totalPages = activeStepRenderer.pageCount

                        val paperGridState = rememberLazyGridState()
                        val memoGridState = rememberLazyGridState()
                        val gridState = if (isMemoActive) memoGridState else paperGridState
                        val thumbnailSemaphore = remember { Semaphore(2) }

                        var rangeAnchorPageIndex by remember { mutableStateOf<Int?>(null) }
                        var showJumpToPageDialog by remember { mutableStateOf(false) }

                        LaunchedEffect(activeTab, activeStepDocVersion) {
                            rangeAnchorPageIndex = null
                        }

                        val currentVisiblePage by remember(gridState, totalPages) {
                            derivedStateOf {
                                (gridState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
                            }
                        }

                        // Big PDF navigation bar: live page counter + Jump to page wheel
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("big_pdf_toolbar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = badgeColor.copy(alpha = 0.12f),
                                    modifier = Modifier.testTag("page_counter_pill")
                                ) {
                                    Text(
                                        text = "Page $currentVisiblePage of $totalPages",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (rangeAnchorPageIndex == null && totalPages > 1) {
                                        Text(
                                            text = "Hold page for range",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (totalPages > 1) {
                                        OutlinedButton(
                                            onClick = { showJumpToPageDialog = true },
                                            shape = RoundedCornerShape(50),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("jump_to_page_button")
                                        ) {
                                            Text(
                                                text = "Jump to page",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = badgeColor
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Range selection instruction banner
                        rangeAnchorPageIndex?.let { anchorIdx ->
                            Surface(
                                color = badgeColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("range_select_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Range start: P.${anchorIdx + 1} • Tap another page to select range",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { rangeAnchorPageIndex = null },
                                        modifier = Modifier.testTag("cancel_range_select_button")
                                    ) {
                                        Text("Cancel", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 152.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("page_selection_grid"),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                count = totalPages,
                                key = { idx -> "${activeTab.name}_${activeStepDocVersion}_$idx" }
                            ) { pageIndex ->
                                val countOnPage = activeFragments.count { it.pageIndex == pageIndex }
                                val isRangeAnchor = rangeAnchorPageIndex == pageIndex
                                PageThumbnailTile(
                                    renderer = activeStepRenderer,
                                    docVersion = activeStepDocVersion,
                                    pageIndex = pageIndex,
                                    cropCountOnPage = countOnPage,
                                    isRangeAnchor = isRangeAnchor,
                                    accentColor = badgeColor,
                                    thumbnailSemaphore = thumbnailSemaphore,
                                    showCheckWhenSelected = isAiGuidedMode,
                                    onTileClick = {
                                        val anchor = rangeAnchorPageIndex
                                        if (anchor != null) {
                                            val indices = PageStitcher.computePageRangeIndices(
                                                anchorPageIndex = anchor,
                                                targetPageIndex = pageIndex,
                                                pageCount = totalPages
                                            )
                                            if (isMemoActive) {
                                                if (isAiGuidedMode) {
                                                    val existingPages = answerFragments.map { it.pageIndex }.toSet()
                                                    val missing = indices.filterNot { it in existingPages }
                                                        .map { CropFragment(pageIndex = it) }
                                                    if (missing.isNotEmpty()) {
                                                        answerFragments = (answerFragments + missing).sortedBy { it.pageIndex }
                                                        aTrimTop = 0f
                                                        aTrimBottom = 1f
                                                    }
                                                } else {
                                                    answerFragments = answerFragments + indices.map { CropFragment(pageIndex = it) }
                                                }
                                            } else {
                                                if (isAiGuidedMode) {
                                                    val existingPages = questionFragments.map { it.pageIndex }.toSet()
                                                    val missing = indices.filterNot { it in existingPages }
                                                        .map { CropFragment(pageIndex = it) }
                                                    if (missing.isNotEmpty()) {
                                                        questionFragments = (questionFragments + missing).sortedBy { it.pageIndex }
                                                        qTrimTop = 0f
                                                        qTrimBottom = 1f
                                                    }
                                                } else {
                                                    questionFragments = questionFragments + indices.map { CropFragment(pageIndex = it) }
                                                }
                                            }
                                            rangeAnchorPageIndex = null
                                            Toast.makeText(
                                                context,
                                                "Added ${indices.size} pages (P.${indices.first() + 1}–P.${indices.last() + 1}) to ${if (isMemoActive) "Memo" else "Question"}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            cropDialogPageIndex = pageIndex
                                        }
                                    },
                                    onRangeLongPress = {
                                        rangeAnchorPageIndex = pageIndex
                                        Toast.makeText(
                                            context,
                                            "Range start set at P.${pageIndex + 1}. Tap end page.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onQuickAddFullPage = {
                                        if (isAiGuidedMode) {
                                            val alreadySelected = activeFragments.any { it.pageIndex == pageIndex }
                                            if (alreadySelected) {
                                                if (isMemoActive) {
                                                    answerFragments = answerFragments.filterNot { it.pageIndex == pageIndex }
                                                    aTrimTop = 0f
                                                    aTrimBottom = 1f
                                                } else {
                                                    questionFragments = questionFragments.filterNot { it.pageIndex == pageIndex }
                                                    qTrimTop = 0f
                                                    qTrimBottom = 1f
                                                }
                                            } else {
                                                val frag = CropFragment(pageIndex = pageIndex)
                                                if (isMemoActive) {
                                                    answerFragments = upsertAiFragmentInPlace(answerFragments, frag)
                                                    aTrimTop = 0f
                                                    aTrimBottom = 1f
                                                } else {
                                                    questionFragments = upsertAiFragmentInPlace(questionFragments, frag)
                                                    qTrimTop = 0f
                                                    qTrimBottom = 1f
                                                }
                                            }
                                        } else {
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
                                    }
                                )
                            }
                        }

                        if (showJumpToPageDialog) {
                            JumpToPageWheelDialog(
                                initialPage = currentVisiblePage,
                                totalPages = totalPages,
                                accentColor = badgeColor,
                                onDismiss = { showJumpToPageDialog = false },
                                onJumpToPage = { pickedPage ->
                                    showJumpToPageDialog = false
                                    scope.launch {
                                        gridState.scrollToItem((pickedPage - 1).coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
                                    }
                                }
                            )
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
            } else if (inTrimStep) {
                // Step 2 (AI Review mode): Trim with top and bottom lines already positioned at the cut
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .testTag("ai_review_trim_step")
                ) {
                    SavingToDestinationBanner(
                        subjectName = currentSubjectName,
                        topicName = currentTopicName,
                        topicColor = currentTopicColor,
                        onChangeClick = { showDestinationDialog = true }
                    )

                    activeOutlineNotice?.takeIf { it.isNotBlank() }?.let { outlineMsg ->
                        ReviewOutlineNoticeBanner(outlineMsg)
                    }

                    val trimRefNotice = activeRefNotice
                    val trimRefPage = activeSuggestedRefPage
                    if (!trimRefNotice.isNullOrBlank() && trimRefPage != null) {
                        ReviewReferenceNoticeBanner(
                            notice = trimRefNotice,
                            onAddPage = { applyAddReferencePage(trimRefPage) }
                        )
                    }

                    aiReviewData?.result?.numberingNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                        ReviewNumberingNoticeBanner(notice)
                    }

                    if (answerFragments.isNotEmpty() && questionFragments.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isQuestionTrimTab = activeTrimTab == EditorDocTab.PAPER
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isQuestionTrimTab) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { trimTabName = EditorDocTab.PAPER.name }
                                    .testTag("trim_tab_question")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Question",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isQuestionTrimTab) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (!isQuestionTrimTab) WarmAmber else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { trimTabName = EditorDocTab.MEMO.name }
                                    .testTag("trim_tab_memo")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Memo",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (!isQuestionTrimTab) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    val showMemoTrim = (activeTrimTab == EditorDocTab.MEMO && answerFragments.isNotEmpty()) ||
                        (questionFragments.isEmpty() && answerFragments.isNotEmpty())

                    if (!showMemoTrim) {
                        val qFile = qPreviewFile
                        when {
                            isBuildingInitialPreview && qFile == null -> {
                                ReviewPreviewSkeleton(label = "Question", accentColor = DeepTeal)
                            }
                            qFile != null && qFile.exists() -> {
                                CutOverview(
                                    renderer = paperRenderer,
                                    fragments = questionFragments,
                                    trimTop = qTrimTop,
                                    trimBottom = qTrimBottom,
                                    accentColor = DeepTeal
                                )
                                VerticalTrimPreview(
                                    previewFile = qFile,
                                    title = "Question Cut (${questionFragments.size} page${if (questionFragments.size == 1) "" else "s"})",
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
                                    tagSuffix = "question",
                                    initialIsTrimming = true
                                )
                            }
                            qPreviewError != null -> {
                                ReviewErrorBanner(
                                    title = "Question Preview Failed",
                                    message = qPreviewError ?: "Could not render question.",
                                    onEdit = { inTrimStep = false; activeTabName = EditorDocTab.PAPER.name }
                                )
                            }
                        }
                    } else {
                        val aFile = aPreviewFile
                        when {
                            isBuildingInitialPreview && aFile == null -> {
                                ReviewPreviewSkeleton(label = "Answer Memo", accentColor = WarmAmber)
                            }
                            aFile != null && aFile.exists() -> {
                                CutOverview(
                                    renderer = if (hasSeparateMemo) memoRenderer else paperRenderer,
                                    fragments = answerFragments,
                                    trimTop = aTrimTop,
                                    trimBottom = aTrimBottom,
                                    accentColor = WarmAmber
                                )
                                VerticalTrimPreview(
                                    previewFile = aFile,
                                    title = "Memo Cut (${answerFragments.size} page${if (answerFragments.size == 1) "" else "s"})",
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
                                    tagSuffix = "answer",
                                    initialIsTrimming = true
                                )
                            }
                            aPreviewError != null -> {
                                ReviewErrorBanner(
                                    title = "Answer Memo Preview Failed",
                                    message = aPreviewError ?: "Could not render memo.",
                                    onEdit = { inTrimStep = false; activeTabName = EditorDocTab.MEMO.name }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            } else {
                // Review & Save Step
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .testTag("review_save_scroll")
                ) {
                    if (replaceQuestionId == null) {
                        SavingToDestinationBanner(
                            subjectName = currentSubjectName,
                            topicName = currentTopicName,
                            topicColor = currentTopicColor,
                            onChangeClick = { showDestinationDialog = true }
                        )
                    } else {
                        LockedQuestionDestinationBanner(
                            targetQuestionLabel = targetQuestionLabel,
                            questionId = replaceQuestionId,
                            isReplacingAnswer = isReplacingAnswer
                        )
                    }

                    activeOutlineNotice?.takeIf { it.isNotBlank() }?.let { outlineMsg ->
                        ReviewOutlineNoticeBanner(outlineMsg)
                    }

                    val revRefNotice = activeRefNotice
                    val revRefPage = activeSuggestedRefPage
                    if (!revRefNotice.isNullOrBlank() && revRefPage != null) {
                        ReviewReferenceNoticeBanner(
                            notice = revRefNotice,
                            onAddPage = { applyAddReferencePage(revRefPage) }
                        )
                    }

                    aiReviewData?.result?.numberingNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                        ReviewNumberingNoticeBanner(notice)
                    }

                    // Non-destructive Save Error Banner with "Try again" keeping all selected fragments intact
                    saveErrorMessage?.let { errMsg ->
                        ReviewSaveErrorCard(
                            message = errMsg,
                            onTryAgain = { saveStitchedQuestion() },
                            onDismiss = { saveErrorMessage = null }
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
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
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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

                            PaperYearTagPickerCard(
                                selectedYear = selectedPaperYear,
                                selectedPaperType = selectedPaperType,
                                onYearChange = { selectedPaperYear = it },
                                onPaperTypeChange = { selectedPaperType = it }
                            )
                        }
                    }

                    // Question Preview: skeleton while creating fast preview -> fast preview -> seamless sharp upgrade
                    if (!replaceOnlyAnswer) {
                        val qFile = qPreviewFile
                        when {
                            isBuildingInitialPreview && qFile == null -> {
                                ReviewPreviewSkeleton(
                                    label = "Question",
                                    accentColor = DeepTeal
                                )
                            }
                            qFile != null && qFile.exists() -> {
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
                            }
                            qPreviewError != null -> {
                                ReviewErrorBanner(
                                    title = "Question Preview Failed",
                                    message = qPreviewError ?: "Could not render question.",
                                    onEdit = { inReviewStep = false; activeTabName = EditorDocTab.PAPER.name }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Answer Memo Preview
                    if (!replaceOnlyQuestion) {
                        val aFile = aPreviewFile
                        when {
                            isBuildingInitialPreview && answerFragments.isNotEmpty() && aFile == null -> {
                                ReviewPreviewSkeleton(
                                    label = "Answer Memo",
                                    accentColor = WarmAmber
                                )
                            }
                            aFile != null && aFile.exists() -> {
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
                            }
                            aPreviewError != null -> {
                                ReviewErrorBanner(
                                    title = "Answer Memo Preview Failed",
                                    message = aPreviewError ?: "Could not render memo.",
                                    onEdit = { inReviewStep = false; activeTabName = EditorDocTab.MEMO.name }
                                )
                            }
                            replaceQuestionId == null -> {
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
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    // Interactive Box Crop Dialog for tapped page
    val activeCropPage = cropDialogPageIndex
    if (activeCropPage != null && activeCropPage in 0 until activeStepRenderer.pageCount) {
        val isMemoTab = activeTab == EditorDocTab.MEMO
        val existingFragmentForPage = if (isAiGuidedMode) {
            if (isMemoTab) {
                answerFragments.firstOrNull { it.pageIndex == activeCropPage }
            } else {
                questionFragments.firstOrNull { it.pageIndex == activeCropPage }
            }
        } else {
            null
        }
        BoxCropDialog(
            renderer = activeStepRenderer,
            pageIndex = activeCropPage,
            docVersion = activeStepDocVersion,
            slotLabel = if (isMemoTab) "Memo" else "Paper",
            accentColor = if (isMemoTab) WarmAmber else DeepTeal,
            initialFragment = existingFragmentForPage,
            onRotatePage = { clockwise ->
                activeStepRenderer.rotateImagePage(activeCropPage, clockwise)
                if (isMemoTab && hasSeparateMemo) memoDocVersion++ else paperDocVersion++
            },
            onAddFragment = { fragment ->
                if (isMemoTab) {
                    if (isAiGuidedMode) {
                        val updated = upsertAiFragmentInPlace(answerFragments, fragment)
                        if (updated != answerFragments) {
                            answerFragments = updated
                            aTrimTop = 0f
                            aTrimBottom = 1f
                        }
                    } else {
                        answerFragments = answerFragments + fragment
                    }
                } else {
                    if (isAiGuidedMode) {
                        val updated = upsertAiFragmentInPlace(questionFragments, fragment)
                        if (updated != questionFragments) {
                            questionFragments = updated
                            qTrimTop = 0f
                            qTrimBottom = 1f
                        }
                    } else {
                        questionFragments = questionFragments + fragment
                    }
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
        val dup = duplicateMatchedQuestion
        val existingLabel = dup?.label?.takeIf { it.isNotBlank() } ?: "an existing question"
        AlertDialog(
            onDismissRequest = {
                showDuplicateWarningDialog = false
                duplicateMatchedQuestion = null
                duplicatePendingAction = null
                duplicateSkipAction = null
            },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Duplicate Question Found", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "This looks like $existingLabel, which is already saved",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("duplicate_warning_message")
                    )
                    if (dup != null && dup.id > 0L && onViewExistingQuestion != null) {
                        OutlinedButton(
                            onClick = {
                                showDuplicateWarningDialog = false
                                duplicateMatchedQuestion = null
                                duplicatePendingAction = null
                                duplicateSkipAction = null
                                onViewExistingQuestion(subjectId, dup.topicId, dup.id)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("duplicate_view_existing_button")
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("View existing", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDuplicateWarningDialog = false
                        val action = duplicatePendingAction
                        duplicateMatchedQuestion = null
                        duplicatePendingAction = null
                        duplicateSkipAction = null
                        if (action != null) {
                            scope.launch { action() }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                    modifier = Modifier.testTag("duplicate_save_anyway_button")
                ) {
                    Text("Save anyway")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDuplicateWarningDialog = false
                        val skip = duplicateSkipAction
                        duplicateMatchedQuestion = null
                        duplicatePendingAction = null
                        duplicateSkipAction = null
                        skip?.invoke()
                    },
                    modifier = Modifier.testTag("duplicate_skip_button")
                ) {
                    Text("Skip")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showDestinationDialog) {
        DestinationSelectorDialog(
            currentSubject = currentSubject,
            topicsForSubject = activeTopics,
            questionCountByTopic = questionCountByTopic,
            selectedTopicId = if (hasSelectedTopic) currentTopicId else null,
            onTopicSelected = { newTopId ->
                currentTopicId = newTopId
                hasSelectedTopic = true
            },
            onAddNewTopic = { name, onCreated ->
                onAddNewTopic(subjectId, name, onCreated)
            },
            onConfirm = { newTopId ->
                val topicChanged = newTopId != currentTopicId
                currentTopicId = newTopId
                hasSelectedTopic = true
                onSaveDestination(subjectId, newTopId)
                if (topicChanged && replaceQuestionId == null) {
                    labelInput = suggestLabelForTopic(newTopId)
                }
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
                    if (needsDestinationStep) {
                        hasConfirmedDestination = false
                    } else {
                        onBack()
                    }
                }
            },
            onDocumentsSelected = { uris, isPdf ->
                showSourceSelector = false
                loadUris(uris, isPdfHint = isPdf, forMemo = sourceSelectorIsForMemo)
            },
            onTypeOrPaste = if (!sourceSelectorIsForMemo && replaceQuestionId == null && onOpenTypeOrPaste != null && currentTopicId > 0L) {
                {
                    showSourceSelector = false
                    onSaveDestination(subjectId, currentTopicId)
                    onOpenTypeOrPaste(currentTopicId)
                }
            } else null,
            onImportError = { msg ->
                showSourceSelector = false
                errorMessage = msg
            }
        )
    }
}

@Composable
private fun DestinationPickerStep(
    subjectName: String,
    subjectColor: Color,
    topics: List<TopicEntity>,
    questionCountByTopic: Map<Long, Int>,
    selectedTopicId: Long?,
    onSelectTopic: (Long) -> Unit,
    onAddNewTopic: (String) -> Unit
) {
    var showNewTopicDialog by remember { mutableStateOf(false) }
    var newTopicName by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("where_is_this_going_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "locked_subject_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Locked to Subject",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = subjectColor,
                    modifier = Modifier.testTag("destination_locked_subject_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Book,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = subjectName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Subject locked",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (selectedTopicId == null) {
                        "Tap a topic below to choose where questions will be saved"
                    } else {
                        "Selected topic (or tap another topic below)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        items(
            items = topics,
            key = { it.id }
        ) { topic ->
            val topicColor = Color(topic.color)
            val isSelected = topic.id == selectedTopicId
            val qCount = questionCountByTopic[topic.id] ?: 0
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectTopic(topic.id) }
                    .testTag("destination_topic_card_${topic.id}"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) topicColor else topicColor.copy(alpha = 0.14f)
                ),
                border = BorderStroke(
                    width = if (isSelected) 2.5.dp else 1.5.dp,
                    color = topicColor
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Color.White else topicColor)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = topic.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "$qCount ${if (qCount == 1) "question" else "questions"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Selected topic",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        item(key = "add_new_topic_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { showNewTopicDialog = true }
                    .testTag("destination_new_topic_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, DeepTeal.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "+ New topic",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = DeepTeal
                    )
                }
            }
        }
    }

    if (showNewTopicDialog) {
        AlertDialog(
            onDismissRequest = { showNewTopicDialog = false },
            title = { Text("New Topic in $subjectName", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newTopicName,
                    onValueChange = { newTopicName = it },
                    label = { Text("Topic name") },
                    placeholder = { Text("e.g. Topic 2") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("destination_new_topic_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newTopicName.trim()
                        if (trimmed.isNotBlank()) {
                            onAddNewTopic(trimmed)
                            newTopicName = ""
                            showNewTopicDialog = false
                        }
                    },
                    enabled = newTopicName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("destination_new_topic_confirm")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showNewTopicDialog = false }) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun SavingToDestinationBanner(
    subjectName: String,
    topicName: String,
    topicColor: Color,
    onChangeClick: () -> Unit
) {
    Surface(
        color = topicColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saving_to_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Saving to: $subjectName > $topicName",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onChangeClick)
                    .testTag("destination_header_button")
            ) {
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ReviewPreviewSkeleton(
    label: String,
    accentColor: Color
) {
    val transition = rememberInfiniteTransition(label = "previewSkeleton")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("review_preview_skeleton")
    ) {
        Surface(
            color = accentColor.copy(alpha = 0.10f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Preparing $label preview...",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .alpha(pulseAlpha)
                    .background(Color(0xFFE2E8F0))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .alpha(pulseAlpha)
                    .background(Color(0xFFE2E8F0))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .alpha(pulseAlpha)
                    .background(Color(0xFFE2E8F0))
            )
        }
    }
}

@Composable
private fun ReviewSaveErrorCard(
    message: String,
    onTryAgain: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("save_error_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DangerRed.copy(alpha = 0.08f)),
        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = DangerRed)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Save failed (your crops are safe)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = DangerRed
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onTryAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("save_try_again_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Try again", fontWeight = FontWeight.Bold)
                }
            }
        }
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

@Composable
private fun LockedQuestionDestinationBanner(
    targetQuestionLabel: String?,
    questionId: Long,
    isReplacingAnswer: Boolean
) {
    val labelText = targetQuestionLabel?.takeIf { it.isNotBlank() } ?: "Question #$questionId"
    val verb = if (isReplacingAnswer) "Destination locked (Answer)" else "Destination locked (Question)"
    Surface(
        color = DeepTeal,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("locked_question_destination_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Destination locked",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$verb: $labelText",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun JumpToPageWheelDialog(
    initialPage: Int,
    totalPages: Int,
    accentColor: Color,
    onDismiss: () -> Unit,
    onJumpToPage: (Int) -> Unit
) {
    val safeTotal = totalPages.coerceAtLeast(1)
    var selectedPage by remember { mutableIntStateOf(initialPage.coerceIn(1, safeTotal)) }
    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedPage - 1).coerceIn(0, safeTotal - 1))
    val snapFling = rememberSnapFlingBehavior(lazyListState = wheelState)
    val scope = rememberCoroutineScope()

    val itemHeightDp = 40.dp
    val wheelHeightDp = 160.dp

    val centeredPage by remember {
        derivedStateOf {
            val layoutInfo = wheelState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                selectedPage
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                val closest = visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }
                ((closest?.index ?: (selectedPage - 1)) + 1).coerceIn(1, safeTotal)
            }
        }
    }

    LaunchedEffect(wheelState.isScrollInProgress) {
        if (!wheelState.isScrollInProgress) {
            selectedPage = centeredPage
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Jump to Page (1–$safeTotal)", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .width(148.dp)
                        .height(wheelHeightDp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TealContainer,
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .height(itemHeightDp)
                        ) {}

                        LazyColumn(
                            state = wheelState,
                            flingBehavior = snapFling,
                            contentPadding = PaddingValues(vertical = 60.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("jump_page_wheel_picker")
                        ) {
                            items(safeTotal) { idx ->
                                val pageNum = idx + 1
                                val isCurrent = pageNum == centeredPage
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(itemHeightDp)
                                        .clickable {
                                            selectedPage = pageNum
                                            scope.launch { wheelState.animateScrollToItem(idx) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Page $pageNum",
                                        style = if (isCurrent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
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
                onClick = { onJumpToPage(selectedPage) },
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                modifier = Modifier.testTag("confirm_jump_to_page_button")
            ) {
                Text("Go to Page $selectedPage", fontWeight = FontWeight.Bold)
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageThumbnailTile(
    renderer: DocumentRenderer,
    docVersion: Int,
    pageIndex: Int,
    cropCountOnPage: Int,
    isRangeAnchor: Boolean,
    accentColor: Color,
    thumbnailSemaphore: Semaphore,
    showCheckWhenSelected: Boolean = false,
    onTileClick: () -> Unit,
    onRangeLongPress: () -> Unit,
    onQuickAddFullPage: () -> Unit
) {
    var thumbnail by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var loadFinished by remember(docVersion, pageIndex) { mutableStateOf(false) }

    LaunchedEffect(docVersion, pageIndex) {
        loadFinished = false
        val bmp = thumbnailSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                renderer.renderThumbnail(pageIndex, targetWidthPx = 260)
            }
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
                width = if (isRangeAnchor) 3.5.dp else if (hasCrops) 3.dp else 1.dp,
                color = if (isRangeAnchor || hasCrops) accentColor else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .combinedClickable(
                onClick = onTileClick,
                onLongClick = onRangeLongPress
            )
            .testTag("page_thumb_$pageIndex"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isRangeAnchor || hasCrops) 4.dp else 1.dp)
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

            // Top-right: Quick Full-Page "+" button or active crop count / check badge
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
                    if (hasCrops && showCheckWhenSelected && cropCountOnPage == 1) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Page ${pageIndex + 1} selected",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (hasCrops) {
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

internal fun upsertAiFragmentInPlace(
    existingList: List<CropFragment>,
    newFragment: CropFragment
): List<CropFragment> {
    val existing = existingList.firstOrNull { it.pageIndex == newFragment.pageIndex }
    val normalized = if (existing != null) {
        newFragment.copy(id = existing.id)
    } else {
        newFragment
    }
    return (existingList.filterNot { it.pageIndex == newFragment.pageIndex } + normalized)
        .sortedBy { it.pageIndex }
}

@Composable
private fun ReviewOutlineNoticeBanner(notice: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = LightAmber,
        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("ai_review_outline_notice")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = OnAmberText,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = OnAmberText
            )
        }
    }
}

@Composable
private fun ReviewReferenceNoticeBanner(
    notice: String,
    onAddPage: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = LightAmber,
        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("ai_review_ref_notice")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = OnAmberText,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = OnAmberText,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onAddPage,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("doc_viewer_add_ref_page_button")
            ) {
                Text(
                    text = "Add page",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = DeepTeal
                )
            }
        }
    }
}

@Composable
private fun ReviewNumberingNoticeBanner(notice: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = LightAmber,
        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("ai_review_numbering_notice")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = OnAmberText,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = OnAmberText
            )
        }
    }
}


/**
 * The original pages with the kept area boxed and everything that was cut off darkened.
 * [trimTop] and [trimBottom] are fractions of all the pieces stacked together.
 */
@Composable
private fun CutOverview(
    renderer: DocumentRenderer,
    fragments: List<CropFragment>,
    trimTop: Float,
    trimBottom: Float,
    accentColor: Color
) {
    var pages by remember(renderer, fragments) { mutableStateOf<List<Pair<CropFragment, Bitmap>>>(emptyList()) }
    LaunchedEffect(renderer, fragments) {
        pages = withContext(Dispatchers.IO) {
            fragments.mapNotNull { f -> renderer.renderThumbnail(f.pageIndex, 520)?.let { f to it } }
        }
    }
    if (pages.isEmpty()) return

    // Height of each piece relative to the page width, to map the strand trim onto pages.
    val heights = pages.map { (f, b) ->
        (f.bottom - f.top) * b.height / b.width / (f.right - f.left).coerceAtLeast(0.01f)
    }
    val total = heights.sum().coerceAtLeast(0.001f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .testTag("cut_overview"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Where it was cut", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            var offset = 0f
            pages.forEachIndexed { index, (f, bmp) ->
                val start = offset / total
                val span = (heights[index] / total).coerceAtLeast(0.001f)
                offset += heights[index]
                val from = ((trimTop - start) / span).coerceIn(0f, 1f)
                val to = ((trimBottom - start) / span).coerceIn(0f, 1f)
                val keptTop = f.top + (f.bottom - f.top) * from
                val keptBottom = f.top + (f.bottom - f.top) * to
                Column {
                    Text("Page ${f.pageIndex + 1}", style = MaterialTheme.typography.labelSmall)
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Cut on page ${f.pageIndex + 1}",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .width(220.dp)
                            .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                            .drawWithContent {
                                drawContent()
                                val scrim = Color.Black.copy(alpha = 0.55f)
                                val l = f.left * size.width
                                val r = f.right * size.width
                                val t = keptTop * size.height
                                val b = keptBottom.coerceAtLeast(keptTop) * size.height
                                drawRect(scrim, Offset.Zero, Size(size.width, t))
                                drawRect(scrim, Offset(0f, b), Size(size.width, size.height - b))
                                drawRect(scrim, Offset(0f, t), Size(l, b - t))
                                drawRect(scrim, Offset(r, t), Size(size.width - r, b - t))
                                drawRect(accentColor, Offset(l, t), Size(r - l, b - t), style = Stroke(3.dp.toPx()))
                            }
                    )
                }
            }
        }
    }
}

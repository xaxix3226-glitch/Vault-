package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiImportNotificationManager
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiSettingsState
import com.example.data.ai.MemoPairingMatcher
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.ai.TesseractDownloadUiState
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.components.MiddleEllipsisText
import com.example.ui.components.PaperFolderPickerSection
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CardSurface
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DarkTeal
import com.example.data.local.entity.PaperEntity
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.InkText
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.LineBorder
import com.example.ui.theme.MutedText
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private data class DraftPaperPairRow(
    val rowId: String = UUID.randomUUID().toString(),
    val questionDoc: StagedAiDocument,
    val memoDoc: StagedAiDocument? = null,
    val isMemoConfirmed: Boolean = false,
    val isAutoSuggested: Boolean = false,
    val saveAsFullPaper: Boolean = false,
    val customPaperName: String = "",
    val libraryPaperId: Long? = null
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiImportFlowScreen(
    subjectId: Long,
    subject: SubjectEntity?,
    topics: List<TopicEntity>,
    initialTopicId: Long?,
    aiSettings: AiSettingsState,
    tesseractState: TesseractDownloadUiState = TesseractDownloadUiState(),
    activeQueueCount: Int = 0,
    initialDraftPapers: List<StagedPaperDraftInput> = emptyList(),
    initialUnattachedMemos: List<StagedAiDocument> = emptyList(),
    paperFolders: List<PaperFolderEntity> = emptyList(),
    initialPaperFolderId: Long? = null,
    onCreatePaperFolder: (name: String, onCreated: (Long) -> Unit) -> Unit = { _, _ -> },
    libraryPapers: List<PaperEntity> = emptyList(),
    initialLibraryPaperId: Long? = null,
    onBack: () -> Unit,
    onAddNewTopic: (subjectId: Long, name: String, onAdded: (Long) -> Unit) -> Unit,
    onAcceptPrivacyConsent: () -> Unit,
    onMarkTesseractPromptHandled: () -> Unit = {},
    onDownloadTesseractPack: () -> Unit = {},
    onMarkNotificationPermissionAsked: () -> Unit = {},
    onStartJob: (
        subjectId: Long,
        topicId: Long,
        promptText: String,
        draftPapers: List<StagedPaperDraftInput>,
        onResult: (Result<Long>) -> Unit
    ) -> Unit,
    onStartJobWithRequests: (
        (
            subjectId: Long,
            topicId: Long,
            promptText: String,
            promptRequests: List<String>,
            draftPapers: List<StagedPaperDraftInput>,
            onResult: (Result<Long>) -> Unit
        ) -> Unit
    )? = null,
    onStartJobWithFullPaperSave: (
        (
            subjectId: Long,
            topicId: Long,
            promptText: String,
            promptRequests: List<String>,
            draftPapers: List<StagedPaperDraftInput>,
            fullPaperFolderId: Long?,
            onResult: (Result<Long>) -> Unit
        ) -> Unit
    )? = null,
    onJobGenerated: (Long) -> Unit = { onBack() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draftId = remember { UUID.randomUUID().toString().take(12) }

    // Destination topic state
    var selectedTopicId by remember(initialTopicId, topics) {
        mutableStateOf(
            initialTopicId?.takeIf { id -> topics.any { it.id == id } }
                ?: topics.firstOrNull()?.id
        )
    }
    LaunchedEffect(topics) {
        if (selectedTopicId == null || topics.none { it.id == selectedTopicId }) {
            selectedTopicId = topics.firstOrNull()?.id
        }
    }
    // Destination paper folder state (used when any pair has "Also save as a full paper" enabled)
    var selectedPaperFolderId by remember(initialPaperFolderId, paperFolders) {
        mutableStateOf(
            initialPaperFolderId?.takeIf { id -> paperFolders.any { it.id == id } }
                ?: paperFolders.firstOrNull()?.id
        )
    }
    LaunchedEffect(paperFolders) {
        if (selectedPaperFolderId == null || paperFolders.none { it.id == selectedPaperFolderId }) {
            selectedPaperFolderId = paperFolders.firstOrNull { it.id == initialPaperFolderId }?.id
                ?: paperFolders.firstOrNull()?.id
        }
    }
    var showTopicPickerSheet by remember { mutableStateOf(false) }
    var showCreateTopicDialog by remember { mutableStateOf(false) }
    var newTopicName by remember { mutableStateOf("") }

    // Papers & memos state (1..50 papers + optional memos)
    var paperRows by remember {
        mutableStateOf(
            initialDraftPapers.map { draft ->
                DraftPaperPairRow(
                    questionDoc = draft.questionDoc,
                    memoDoc = draft.memoDoc,
                    isMemoConfirmed = draft.memoDoc != null,
                    isAutoSuggested = false,
                    saveAsFullPaper = draft.saveAsFullPaper,
                    customPaperName = draft.customPaperName.orEmpty(),
                    libraryPaperId = draft.libraryPaperId
                )
            }
        )
    }
    var unattachedMemoPool by remember { mutableStateOf(initialUnattachedMemos) }
    var isStagingFiles by remember { mutableStateOf(false) }
    var stagingError by remember { mutableStateOf<String?>(null) }
    var activeMemoTargetRowId by remember { mutableStateOf<String?>(null) }

    // Sub-screens & picker sheets
    var showCheckMemosScreen by remember { mutableStateOf(false) }
    var showAddPapersSheet by remember { mutableStateOf(false) }
    var showAddMemosSheet by remember { mutableStateOf(false) }
    var memoSlotSheetRow by remember { mutableStateOf<DraftPaperPairRow?>(null) }

    // Request prompt state (single-request input or multi-request chips)
    var requestText by remember { mutableStateOf("") }
    var requestChips by remember { mutableStateOf<List<String>>(emptyList()) }

    // Consent, Tesseract prompt & Notification rationale state
    var showConsentDialog by remember { mutableStateOf(false) }
    var showTesseractPromptDialog by remember { mutableStateOf(false) }
    var launchAfterTesseractPrompt by remember { mutableStateOf(false) }
    var showNotificationRationaleDialog by remember { mutableStateOf(false) }
    var isStartingJob by remember { mutableStateOf(false) }

    LaunchedEffect(
        aiSettings.consentAccepted,
        aiSettings.tesseractPromptHandled,
        tesseractState.isAnyDownloaded
    ) {
        if (aiSettings.consentAccepted &&
            !aiSettings.tesseractPromptHandled &&
            !tesseractState.isAnyDownloaded
        ) {
            launchAfterTesseractPrompt = false
            showTesseractPromptDialog = true
        }
    }

    fun handleCloseWithCleanup() {
        if (paperRows.isNotEmpty() || unattachedMemoPool.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                AiImportStorageManager.deleteDraftDir(context, draftId)
            }
        }
        onBack()
    }

    BackHandler {
        if (showCheckMemosScreen) {
            showCheckMemosScreen = false
        } else {
            handleCloseWithCleanup()
        }
    }

    fun applyMemoSuggestions(
        currentRows: List<DraftPaperPairRow>,
        availableMemos: List<StagedAiDocument>
    ): Pair<List<DraftPaperPairRow>, List<StagedAiDocument>> {
        if (availableMemos.isEmpty()) return currentRows to emptyList()
        val usedIndices = mutableSetOf<Int>()
        currentRows.forEach { row ->
            if (row.memoDoc != null) {
                val idx = availableMemos.indexOfFirst { it.id == row.memoDoc.id }
                if (idx >= 0) usedIndices.add(idx)
            }
        }
        val updatedRows = currentRows.map { row ->
            if (row.memoDoc != null) {
                row
            } else {
                val matchIdx = MemoPairingMatcher.suggestBestMemo(
                    paperFileName = row.questionDoc.displayName,
                    candidates = availableMemos,
                    candidateName = { it.displayName },
                    alreadyAssignedIndices = usedIndices
                )
                if (matchIdx != null) {
                    usedIndices.add(matchIdx)
                    row.copy(
                        memoDoc = availableMemos[matchIdx],
                        isMemoConfirmed = false,
                        isAutoSuggested = true
                    )
                } else {
                    row
                }
            }
        }
        val remaining = availableMemos.filterIndexed { idx, _ -> idx !in usedIndices }
        return updatedRows to remaining
    }

    var showPapersChooser by remember { mutableStateOf(false) }

    fun addFromPapers(chosen: List<PaperEntity>) {
        stagingError = null
        val alreadyAdded = paperRows.mapNotNull { it.libraryPaperId }.toSet()
        val wanted = chosen.filter { it.id !in alreadyAdded }
            .take((50 - paperRows.size).coerceAtLeast(0))
        if (wanted.isEmpty()) return
        isStagingFiles = true
        scope.launch {
            val staged = withContext(Dispatchers.IO) {
                wanted.map { paper ->
                    paper to AiImportStorageManager.stageLibraryPaper(context, draftId, paper)
                }
            }
            isStagingFiles = false
            paperRows = paperRows + staged.mapNotNull { (paper, docs) ->
                docs.getOrNull()?.let { (question, memo) ->
                    DraftPaperPairRow(
                        questionDoc = question,
                        memoDoc = memo,
                        isMemoConfirmed = memo != null,
                        libraryPaperId = paper.id
                    )
                }
            }
            val failed = staged.filter { it.second.isFailure }.map { it.first.name }
            if (failed.isNotEmpty()) {
                stagingError = "Couldn't open: ${failed.joinToString(", ")}"
            }
        }
    }

    // "Find questions with AI" from a paper's menu: add that paper once it has loaded.
    var initialPaperAdded by remember { mutableStateOf(false) }
    LaunchedEffect(libraryPapers, initialLibraryPaperId) {
        if (initialPaperAdded || initialLibraryPaperId == null) return@LaunchedEffect
        val paper = libraryPapers.firstOrNull { it.id == initialLibraryPaperId } ?: return@LaunchedEffect
        initialPaperAdded = true
        addFromPapers(listOf(paper))
    }

    // Launchers
    val pickPaperPdfsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        stagingError = null
        val remainingSlots = (50 - paperRows.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            stagingError = "Maximum of 50 papers reached."
            return@rememberLauncherForActivityResult
        }
        val existingHashes = (
            paperRows.map { it.questionDoc.sha256Hash } +
                paperRows.mapNotNull { it.memoDoc?.sha256Hash } +
                unattachedMemoPool.map { it.sha256Hash }
            ).filter { it.isNotBlank() }.toSet()
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedPdfBatch(context, draftId, uris, existingHashes)
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { batch ->
                    val docs = batch.docs
                    val likelyMemos = docs.filter { MemoPairingMatcher.isLikelyMemoFileName(it.displayName) }
                    val likelyPapers = docs.filterNot { MemoPairingMatcher.isLikelyMemoFileName(it.displayName) }
                    val papersToAdd = if (likelyPapers.isNotEmpty()) likelyPapers else docs
                    val memosToPair = if (likelyPapers.isNotEmpty()) likelyMemos else emptyList()

                    val cappedPapers = papersToAdd.take((50 - paperRows.size).coerceAtLeast(0))
                    val newRows = cappedPapers.map { DraftPaperPairRow(questionDoc = it) }
                    val mergedRows = paperRows + newRows
                    val combinedMemos = unattachedMemoPool + memosToPair
                    val (pairedRows, remainingMemos) = applyMemoSuggestions(mergedRows, combinedMemos)
                    paperRows = pairedRows
                    unattachedMemoPool = remainingMemos
                    val allNotices = buildList {
                        addAll(batch.notices)
                        if (papersToAdd.size > cappedPapers.size) {
                            add("Added ${cappedPapers.size} papers (50 paper batch limit).")
                        }
                    }
                    if (allNotices.isNotEmpty()) {
                        stagingError = allNotices.joinToString("\n")
                    }
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying PDFs."
                }
            )
        }
    }

    val pickPaperImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        stagingError = null
        val remainingSlots = (50 - paperRows.size).coerceAtLeast(0)
        if (remainingSlots == 0) {
            stagingError = "Maximum of 50 papers reached."
            return@rememberLauncherForActivityResult
        }
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedImageUris(
                    context = context,
                    draftId = draftId,
                    uris = uris,
                    groupAsSinglePaper = uris.size > 1
                )
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { docs ->
                    val newRows = docs.take(remainingSlots).map { DraftPaperPairRow(questionDoc = it) }
                    val mergedRows = paperRows + newRows
                    val (pairedRows, remainingMemos) = applyMemoSuggestions(mergedRows, unattachedMemoPool)
                    paperRows = pairedRows
                    unattachedMemoPool = remainingMemos
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying selected images."
                }
            )
        }
    }

    val batchAddMemosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        stagingError = null
        val existingHashes = (
            paperRows.map { it.questionDoc.sha256Hash } +
                paperRows.mapNotNull { it.memoDoc?.sha256Hash } +
                unattachedMemoPool.map { it.sha256Hash }
            ).filter { it.isNotBlank() }.toSet()
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedPdfBatch(context, draftId, uris, existingHashes)
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { batch ->
                    val combined = unattachedMemoPool + batch.docs
                    val (pairedRows, remaining) = applyMemoSuggestions(paperRows, combined)
                    paperRows = pairedRows
                    unattachedMemoPool = remaining
                    if (batch.notices.isNotEmpty()) {
                        stagingError = batch.notices.joinToString("\n")
                    }
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying memo PDFs."
                }
            )
        }
    }

    val batchAddMemoImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        stagingError = null
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedImageUris(
                    context = context,
                    draftId = draftId,
                    uris = uris,
                    groupAsSinglePaper = uris.size > 1
                )
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { memos ->
                    val combined = unattachedMemoPool + memos
                    val (pairedRows, remaining) = applyMemoSuggestions(paperRows, combined)
                    paperRows = pairedRows
                    unattachedMemoPool = remaining
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying memo images."
                }
            )
        }
    }

    val pickSingleMemoPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val rowId = activeMemoTargetRowId ?: return@rememberLauncherForActivityResult
        activeMemoTargetRowId = null
        if (uri == null) return@rememberLauncherForActivityResult
        stagingError = null
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedPdfBatch(context, draftId, listOf(uri))
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { batch ->
                    if (batch.notices.isNotEmpty()) {
                        stagingError = batch.notices.joinToString("\n")
                    }
                    val memoDoc = batch.docs.firstOrNull() ?: return@fold
                    var replacedMemo: StagedAiDocument? = null
                    paperRows = paperRows.map { row ->
                        if (row.rowId == rowId) {
                            replacedMemo = row.memoDoc
                            row.copy(
                                memoDoc = memoDoc,
                                isMemoConfirmed = true,
                                isAutoSuggested = false
                            )
                        } else row
                    }
                    replacedMemo?.let { prev ->
                        if (unattachedMemoPool.none { it.id == prev.id }) {
                            unattachedMemoPool = unattachedMemoPool + prev
                        }
                    }
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying memo PDF."
                }
            )
        }
    }

    val pickSingleMemoImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris: List<Uri> ->
        val rowId = activeMemoTargetRowId ?: return@rememberLauncherForActivityResult
        activeMemoTargetRowId = null
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        stagingError = null
        isStagingFiles = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AiImportStorageManager.stagePickedImageUris(
                    context = context,
                    draftId = draftId,
                    uris = uris,
                    groupAsSinglePaper = true
                )
            }
            isStagingFiles = false
            result.fold(
                onSuccess = { docs ->
                    val memoDoc = docs.firstOrNull() ?: return@fold
                    var replacedMemo: StagedAiDocument? = null
                    paperRows = paperRows.map { row ->
                        if (row.rowId == rowId) {
                            replacedMemo = row.memoDoc
                            row.copy(
                                memoDoc = memoDoc,
                                isMemoConfirmed = true,
                                isAutoSuggested = false
                            )
                        } else row
                    }
                    replacedMemo?.let { prev ->
                        if (unattachedMemoPool.none { it.id == prev.id }) {
                            unattachedMemoPool = unattachedMemoPool + prev
                        }
                    }
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Failed copying memo images."
                }
            )
        }
    }

    val subjectName = subject?.name ?: "Subject"
    val selectedTopic = topics.firstOrNull { it.id == selectedTopicId }
    val topicColor = selectedTopic?.let { Color(it.color) } ?: DeepTeal
    val attachedMemoCount = paperRows.count { it.memoDoc != null }
    val totalMemosCount = attachedMemoCount + unattachedMemoPool.size
    val unconfirmedSuggestionsCount = paperRows.count { it.memoDoc != null && !it.isMemoConfirmed }
    val saveAsFullPaperCount = paperRows.count { it.saveAsFullPaper }
    val savablePaperCount = paperRows.count { it.libraryPaperId == null }

    fun addCurrentRequestChip() {
        val trimmed = requestText.trim()
        if (trimmed.isNotEmpty() && requestChips.none { it.equals(trimmed, ignoreCase = true) }) {
            requestChips = requestChips + trimmed
        }
        requestText = ""
    }

    fun launchJobNow() {
        val topicId = selectedTopicId ?: return
        isStartingJob = true
        val inputs = paperRows.map { row ->
            val cleanedName = row.customPaperName.trim().ifBlank {
                MemoPairingMatcher.cleanPaperTitle(row.questionDoc.displayName)
            }
            val parsedYear = MemoPairingMatcher.extractYear(cleanedName)?.toIntOrNull()
                ?: MemoPairingMatcher.extractYear(row.questionDoc.displayName)?.toIntOrNull()
            StagedPaperDraftInput(
                questionDoc = row.questionDoc,
                memoDoc = row.memoDoc,
                saveAsFullPaper = row.saveAsFullPaper,
                customPaperName = if (row.saveAsFullPaper) cleanedName else null,
                paperYear = if (row.saveAsFullPaper) parsedYear else null,
                libraryPaperId = row.libraryPaperId
            )
        }
        val pendingTrimmed = requestText.trim()
        val combinedRequests = buildList<String> {
            requestChips.forEach { chip ->
                val clean = chip.trim()
                if (clean.isNotEmpty() && none { it.equals(clean, ignoreCase = true) }) {
                    add(clean)
                }
            }
            if (pendingTrimmed.isNotEmpty() && none { it.equals(pendingTrimmed, ignoreCase = true) }) {
                add(pendingTrimmed)
            }
        }
        val effectivePrompt = if (combinedRequests.isNotEmpty()) {
            combinedRequests.joinToString(", ")
        } else {
            requestText
        }
        val handleResult: (Result<Long>) -> Unit = { res ->
            isStartingJob = false
            res.fold(
                onSuccess = { jobId ->
                    paperRows = emptyList()
                    unattachedMemoPool = emptyList()
                    requestText = ""
                    requestChips = emptyList()
                    onJobGenerated(jobId)
                },
                onFailure = { err ->
                    stagingError = err.localizedMessage ?: "Could not start AI import."
                }
            )
        }
        val startWithFullPaper = onStartJobWithFullPaperSave
        val startWithRequests = onStartJobWithRequests
        when {
            startWithFullPaper != null -> {
                startWithFullPaper(
                    subjectId,
                    topicId,
                    effectivePrompt,
                    combinedRequests,
                    inputs,
                    selectedPaperFolderId,
                    handleResult
                )
            }
            startWithRequests != null -> {
                startWithRequests(subjectId, topicId, effectivePrompt, combinedRequests, inputs, handleResult)
            }
            else -> {
                onStartJob(subjectId, topicId, effectivePrompt, inputs, handleResult)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        launchJobNow()
    }

    fun proceedWithNotificationCheckOrLaunch() {
        val shouldAskNotification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !aiSettings.notificationPermissionAsked &&
            !AiImportNotificationManager.hasNotificationPermission(context)
        if (shouldAskNotification) {
            showNotificationRationaleDialog = true
        } else {
            launchJobNow()
        }
    }

    if (showCheckMemosScreen) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Check memos",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${paperRows.size} ${if (paperRows.size == 1) "paper" else "papers"} · $totalMemosCount ${if (totalMemosCount == 1) "memo" else "memos"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { showCheckMemosScreen = false },
                            modifier = Modifier.testTag("ai_check_memos_back_button")
                        ) {
                            Icon(AppIcons.Back, contentDescription = "Back to Import with AI")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = {
                            paperRows = paperRows.map { r ->
                                if (r.memoDoc != null) r.copy(isMemoConfirmed = true) else r
                            }
                            showCheckMemosScreen = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("ai_check_memos_looks_right_button")
                    ) {
                        Text(
                            text = "Looks right",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("ai_check_memos_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (paperRows.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Document,
                                    contentDescription = null,
                                    tint = DeepTeal,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "No question papers added yet",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Go back and tap Add more under Question papers first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    item(key = "save_full_papers_bulk_actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Keep in Papers ($saveAsFullPaperCount of $savablePaperCount)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        paperRows = paperRows.map { r ->
                                            if (r.libraryPaperId != null) r else r.copy(
                                                saveAsFullPaper = true,
                                                customPaperName = r.customPaperName.ifBlank {
                                                    MemoPairingMatcher.cleanPaperTitle(r.questionDoc.displayName)
                                                }
                                            )
                                        }
                                    },
                                    enabled = saveAsFullPaperCount < savablePaperCount,
                                    border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_check_memos_select_all")
                                ) {
                                    Text(
                                        text = "Select all",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepTeal
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        paperRows = paperRows.map { it.copy(saveAsFullPaper = false) }
                                    },
                                    enabled = saveAsFullPaperCount > 0,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_check_memos_clear_all")
                                ) {
                                    Text(
                                        text = "Clear",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(paperRows, key = { _, row -> row.rowId }) { idx, row ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_draft_paper_row_$idx")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(LightTeal),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (row.questionDoc.isPdf) AppIcons.Document else AppIcons.Image,
                                            contentDescription = null,
                                            tint = DeepTeal,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        MiddleEllipsisText(
                                            text = row.questionDoc.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = "${row.questionDoc.pageCount} ${if (row.questionDoc.pageCount == 1) "page" else "pages"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val removedMemo = row.memoDoc
                                            paperRows = paperRows.filterNot { it.rowId == row.rowId }
                                            if (removedMemo != null) {
                                                unattachedMemoPool = unattachedMemoPool + removedMemo
                                            }
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Close,
                                            contentDescription = "Remove paper",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.SubdirectoryArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )

                                    if (row.memoDoc != null) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            MiddleEllipsisText(
                                                text = row.memoDoc.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = LightSuccess
                                            ) {
                                                Text(
                                                    text = "Matched",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SuccessGreen,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { memoSlotSheetRow = row },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.SwapHoriz,
                                                contentDescription = "Change memo",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "No memo for this paper",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = LightAmber
                                        ) {
                                            Text(
                                                text = "No memo",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = OnAmberText,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                        Button(
                                            onClick = { memoSlotSheetRow = row },
                                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                            shape = RoundedCornerShape(999.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Add,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Add memo",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                if (row.libraryPaperId != null) {
                                    Text(
                                        text = "From Papers · already saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Also save as a full paper",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (row.memoDoc != null) {
                                                    "Keeps paper with memo attached in Papers"
                                                } else {
                                                    "Keeps paper without a memo in Papers"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Switch(
                                            checked = row.saveAsFullPaper,
                                            onCheckedChange = { checked ->
                                                paperRows = paperRows.map { r ->
                                                    if (r.rowId == row.rowId) {
                                                        r.copy(
                                                            saveAsFullPaper = checked,
                                                            customPaperName = if (checked && r.customPaperName.isBlank()) {
                                                                MemoPairingMatcher.cleanPaperTitle(r.questionDoc.displayName)
                                                            } else {
                                                                r.customPaperName
                                                            }
                                                        )
                                                    } else r
                                                }
                                            },
                                            colors = SwitchDefaults.colors(checkedTrackColor = DeepTeal),
                                            modifier = Modifier.testTag("ai_save_full_paper_switch_$idx")
                                        )
                                    }
                                }

                                if (row.saveAsFullPaper) {
                                    val detectedYear = MemoPairingMatcher.extractYear(
                                        row.customPaperName.ifBlank { row.questionDoc.displayName }
                                    )
                                    OutlinedTextField(
                                        value = row.customPaperName,
                                        onValueChange = { updatedName ->
                                            paperRows = paperRows.map { r ->
                                                if (r.rowId == row.rowId) r.copy(customPaperName = updatedName) else r
                                            }
                                        },
                                        label = {
                                            Text(
                                                if (detectedYear != null) "Paper name ($detectedYear)" else "Paper name"
                                            )
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_save_full_paper_name_$idx")
                                    )
                                }
                            }
                        }
                    }

                    item(key = "check_memos_paper_folder_picker") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_check_memos_folder_picker_card")
                        ) {
                            PaperFolderPickerSection(
                                folders = paperFolders,
                                selectedFolderId = selectedPaperFolderId,
                                onSelectFolder = { selectedPaperFolderId = it },
                                onCreateFolder = onCreatePaperFolder,
                                title = "Folder for saved full papers",
                                testTagPrefix = "ai_paper_folder",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            )
                        }
                    }
                }
            }
        }
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Import with AI",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            MiddleEllipsisText(
                                text = subjectName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { handleCloseWithCleanup() },
                            modifier = Modifier.testTag("ai_import_back_button")
                        ) {
                            Icon(AppIcons.Close, contentDescription = "Close")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .testTag("ai_flow_lazy_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (activeQueueCount > 0) {
                    item(key = "active_queue_status_banner") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LightAmber,
                            border = BorderStroke(1.dp, WarmAmber),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_flow_queue_status_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(WarmAmber.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Schedule,
                                        contentDescription = null,
                                        tint = OnAmberText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (activeQueueCount == 1) {
                                            "1 AI job is running right now"
                                        } else {
                                            "$activeQueueCount AI jobs running or waiting"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = OnAmberText
                                    )
                                    Text(
                                        text = "You can set up another batch now — it will start next in line automatically.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OnAmberText.copy(alpha = 0.88f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. Dark-teal Topic Banner: "Saving to" + Change button
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = DarkTeal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_topic_color_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = AppIcons.Topic,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saving to",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(topicColor)
                                    )
                                    MiddleEllipsisText(
                                        text = selectedTopic?.name ?: "Choose a topic",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 2,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showTopicPickerSheet = true }
                                    .testTag("ai_change_topic_button")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Change",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Two equal tiles side by side: Question papers (Q) & Memos (M)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Teal Question papers tile
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.5.dp, DeepTeal.copy(alpha = 0.65f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(DeepTeal),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Q",
                                        color = Color.White,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = "Question papers",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = LightTeal
                                ) {
                                    Text(
                                        text = "${paperRows.size} ${if (paperRows.size == 1) "paper" else "papers"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepTeal,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "PDF or images",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showAddPapersSheet = true },
                                    enabled = !isStagingFiles && paperRows.size < 50,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_add_more_papers_button")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Add more",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // Amber Memos tile
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.5.dp, WarmAmber.copy(alpha = 0.85f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(WarmAmber),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "M",
                                        color = OnAmberText,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = "Memos",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = LightAmber
                                ) {
                                    Text(
                                        text = "$totalMemosCount ${if (totalMemosCount == 1) "memo" else "memos"}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = OnAmberText,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "PDF or images",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showAddMemosSheet = true },
                                    enabled = !isStagingFiles,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_add_more_memos_button")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Add more",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                if (isStagingFiles) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                color = DeepTeal,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Copying files into StudyVault...",
                                style = MaterialTheme.typography.bodySmall,
                                color = DeepTeal
                            )
                        }
                    }
                }

                if (stagingError != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LightDanger,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stagingError ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = DangerRed,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // 2b. Inline Paper & Memo Pairs (edit, add, swap, or remove pairs directly on this screen)
                if (paperRows.isNotEmpty()) {
                    item(key = "inline_pairs_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Paper & memo pairs (${paperRows.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (attachedMemoCount == paperRows.size) LightSuccess else LightTeal
                            ) {
                                Text(
                                    text = "$attachedMemoCount of ${paperRows.size} paired",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (attachedMemoCount == paperRows.size) SuccessGreen else DeepTeal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(paperRows, key = { _, row -> row.rowId }) { idx, row ->
                        InlinePaperMemoPairCard(
                            index = idx,
                            row = row,
                            onChangeMemo = { memoSlotSheetRow = row },
                            onRemovePair = {
                                val removedMemo = row.memoDoc
                                paperRows = paperRows.filterNot { it.rowId == row.rowId }
                                if (removedMemo != null && unattachedMemoPool.none { it.id == removedMemo.id }) {
                                    unattachedMemoPool = unattachedMemoPool + removedMemo
                                }
                            }
                        )
                    }

                    if (paperRows.size < 50) {
                        item(key = "inline_add_another_paper") {
                            OutlinedButton(
                                onClick = { showAddPapersSheet = true },
                                enabled = !isStagingFiles,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("ai_inline_add_another_paper_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = null,
                                    tint = DeepTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Add another paper pair",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal
                                )
                            }
                        }
                    }
                }

                if (unattachedMemoPool.isNotEmpty()) {
                    item(key = "inline_unmatched_memos") {
                        val firstUnpairedRow = paperRows.firstOrNull { it.memoDoc == null }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = LightAmber.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, WarmAmber),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_unmatched_memos_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Unmatched memos (${unattachedMemoPool.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = OnAmberText
                                )
                                Text(
                                    text = if (firstUnpairedRow != null) {
                                        "Tap Pair to attach a memo to an open paper, or use Swap on any paper above."
                                    } else {
                                        "Add a question paper or tap Swap on any pair above to attach these."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnAmberText.copy(alpha = 0.85f)
                                )
                                unattachedMemoPool.forEachIndexed { memoIdx, memo ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(WarmAmber),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "M",
                                                color = OnAmberText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        MiddleEllipsisText(
                                            text = memo.displayName,
                                            suffix = " (${memo.pageCount}p)",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = InkText,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (firstUnpairedRow != null) {
                                            TextButton(
                                                onClick = {
                                                    val target = paperRows.firstOrNull { it.memoDoc == null } ?: return@TextButton
                                                    paperRows = paperRows.map { r ->
                                                        if (r.rowId == target.rowId) {
                                                            r.copy(
                                                                memoDoc = memo,
                                                                isMemoConfirmed = true,
                                                                isAutoSuggested = false
                                                            )
                                                        } else r
                                                    }
                                                    unattachedMemoPool = unattachedMemoPool.filterNot { it.id == memo.id }
                                                },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("ai_unmatched_pair_button_$memoIdx")
                                            ) {
                                                Text(
                                                    text = "Pair",
                                                    fontWeight = FontWeight.Bold,
                                                    color = DeepTeal
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                unattachedMemoPool = unattachedMemoPool.filterNot { it.id == memo.id }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("ai_unmatched_remove_button_$memoIdx")
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Close,
                                                contentDescription = "Remove unmatched memo",
                                                tint = OnAmberText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bulk add papers that are already saved in the app
                item(key = "ai_bulk_from_papers") {
                    OutlinedButton(
                        onClick = { showPapersChooser = true },
                        enabled = libraryPapers.isNotEmpty() && !isStagingFiles,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("ai_bulk_from_papers_button")
                    ) {
                        Icon(AppIcons.Document, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (libraryPapers.isEmpty()) {
                                "No saved papers to add yet"
                            } else {
                                "Add from Papers (${libraryPapers.size} saved)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // 3. Link row: Check which memo goes with which paper (full-screen overview)
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (unconfirmedSuggestionsCount > 0) 1.5.dp else 1.dp,
                            color = if (unconfirmedSuggestionsCount > 0) WarmAmber else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showCheckMemosScreen = true }
                            .testTag("ai_check_memos_row")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.SwapHoriz,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Check which memo goes with which paper",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (unconfirmedSuggestionsCount > 0 || saveAsFullPaperCount > 0) {
                                    val subParts = buildList {
                                        if (unconfirmedSuggestionsCount > 0) {
                                            add("$unconfirmedSuggestionsCount auto-matched ${if (unconfirmedSuggestionsCount == 1) "pair" else "pairs"} ready")
                                        }
                                        if (saveAsFullPaperCount > 0) {
                                            add("$saveAsFullPaperCount also saved to Papers")
                                        }
                                    }
                                    Text(
                                        text = subParts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (unconfirmedSuggestionsCount > 0) OnAmberText else DeepTeal
                                    )
                                }
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = "Open Check memos",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 4. What do you want? request input + Add button + removable chips
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "What do you want?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (requestChips.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_request_chips_row"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                requestChips.forEachIndexed { idx, chipText ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = LightTeal,
                                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.5f)),
                                        modifier = Modifier.testTag("ai_request_chip_$idx")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(start = 12.dp, end = 2.dp)
                                        ) {
                                            Text(
                                                text = chipText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = DeepTeal
                                            )
                                            IconButton(
                                                onClick = {
                                                    requestChips = requestChips.filterIndexed { i, _ -> i != idx }
                                                },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("ai_request_chip_remove_$idx")
                                            ) {
                                                Icon(
                                                    imageVector = AppIcons.Close,
                                                    contentDescription = "Remove $chipText",
                                                    tint = DeepTeal,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = requestText,
                                onValueChange = { requestText = it },
                                placeholder = { Text("e.g. Question 2") },
                                singleLine = false,
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = DeepTeal,
                                    unfocusedBorderColor = DeepTeal,
                                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    cursorColor = DeepTeal
                                ),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ai_request_text_field")
                            )
                            OutlinedButton(
                                onClick = { addCurrentRequestChip() },
                                enabled = requestText.isNotBlank(),
                                border = BorderStroke(
                                    width = 1.25.dp,
                                    color = if (requestText.isNotBlank()) DeepTeal else MaterialTheme.colorScheme.outlineVariant
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ai_add_question_button")
                            ) {
                                Text(
                                    text = "Add",
                                    fontWeight = FontWeight.Bold,
                                    color = if (requestText.isNotBlank()) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "Examples: Question 2 · 1.1 · Vertical projectile motion. Tap Add for multiple questions, or tap Run job directly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 5. Bottom summary + 68dp Run job button
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "${paperRows.size} ${if (paperRows.size == 1) "paper" else "papers"} will be read on your phone. Only text goes to Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("ai_pages_summary_text")
                        )

                        val canStart = selectedTopicId != null &&
                            paperRows.isNotEmpty() &&
                            !isStagingFiles &&
                            !isStartingJob

                        Button(
                            onClick = {
                                if (!aiSettings.consentAccepted) {
                                    showConsentDialog = true
                                } else {
                                    proceedWithNotificationCheckOrLaunch()
                                }
                            },
                            enabled = canStart,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DarkTeal,
                                disabledContainerColor = DarkTeal.copy(alpha = 0.45f),
                                disabledContentColor = Color.White.copy(alpha = 0.8f)
                            ),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .testTag("ai_start_job_button")
                        ) {
                            if (isStartingJob) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            } else {
                                Icon(
                                    imageVector = AppIcons.AiSparkle,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = "Run job",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    // Topic picker bottom sheet (via "Change" on topic banner)
    if (showTopicPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTopicPickerSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Saving to topic",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                topics.forEach { topic ->
                    val isSelected = topic.id == selectedTopicId
                    val tColor = Color(topic.color)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) LightTeal.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) DeepTeal else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedTopicId = topic.id
                                showTopicPickerSheet = false
                            }
                            .testTag("ai_topic_chip_${topic.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(tColor)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = topic.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = "Selected",
                                    tint = DeepTeal
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        showTopicPickerSheet = false
                        showCreateTopicDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("ai_new_topic_button")
                ) {
                    Icon(AppIcons.Add, contentDescription = null, tint = DeepTeal)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New topic", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // Add Question papers picker sheet
    if (showAddPapersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddPapersSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Add question papers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        showAddPapersSheet = false
                        pickPaperPdfsLauncher.launch(arrayOf("application/pdf"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_pick_pdfs_button")
                ) {
                    Icon(AppIcons.Pdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose PDFs", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        showAddPapersSheet = false
                        pickPaperImagesLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_pick_images_button")
                ) {
                    Icon(AppIcons.Image, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose images", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        showAddPapersSheet = false
                        showPapersChooser = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_pick_from_papers_button")
                ) {
                    Icon(AppIcons.Document, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose from Papers", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showPapersChooser) {
        ChooseFromPapersDialog(
            papers = libraryPapers.filter { p -> paperRows.none { it.libraryPaperId == p.id } },
            onDismiss = { showPapersChooser = false },
            onChosen = { chosen ->
                showPapersChooser = false
                addFromPapers(chosen)
            }
        )
    }

    // Add Memos picker sheet
    if (showAddMemosSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddMemosSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Add memos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        showAddMemosSheet = false
                        batchAddMemosLauncher.launch(arrayOf("application/pdf"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_batch_add_memos_button")
                ) {
                    Icon(AppIcons.Pdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose memo PDFs", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        showAddMemosSheet = false
                        batchAddMemoImagesLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_batch_add_memo_images_button")
                ) {
                    Icon(AppIcons.Image, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose memo images", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showCreateTopicDialog) {
        AlertDialog(
            onDismissRequest = { showCreateTopicDialog = false },
            title = { Text("New topic", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newTopicName,
                    onValueChange = { newTopicName = it },
                    label = { Text("Topic name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_create_topic_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newTopicName.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddNewTopic(subjectId, trimmed) { newId ->
                                selectedTopicId = newId
                            }
                            newTopicName = ""
                            showCreateTopicDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Create", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateTopicDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    memoSlotSheetRow?.let { targetRow ->
        ModalBottomSheet(
            onDismissRequest = { memoSlotSheetRow = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MiddleEllipsisText(
                    text = targetRow.questionDoc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        activeMemoTargetRowId = targetRow.rowId
                        memoSlotSheetRow = null
                        pickSingleMemoPdfLauncher.launch(arrayOf("application/pdf"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Icon(AppIcons.Pdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose memo PDF", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        activeMemoTargetRowId = targetRow.rowId
                        memoSlotSheetRow = null
                        pickSingleMemoImagesLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Icon(AppIcons.Image, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose memo images", color = DeepTeal, fontWeight = FontWeight.Bold)
                }

                if (unattachedMemoPool.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Pick from added memos:",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    unattachedMemoPool.forEach { poolMemo ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val previousMemo = targetRow.memoDoc
                                    paperRows = paperRows.map { r ->
                                        if (r.rowId == targetRow.rowId) {
                                            r.copy(memoDoc = poolMemo, isMemoConfirmed = true, isAutoSuggested = false)
                                        } else r
                                    }
                                    unattachedMemoPool = unattachedMemoPool.filterNot { it.id == poolMemo.id } +
                                        listOfNotNull(previousMemo)
                                    memoSlotSheetRow = null
                                }
                        ) {
                            MiddleEllipsisText(
                                text = poolMemo.displayName,
                                suffix = " (${poolMemo.pageCount}p)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp)
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val removedMemo = targetRow.memoDoc
                        paperRows = paperRows.map { r ->
                            if (r.rowId == targetRow.rowId) {
                                r.copy(memoDoc = null, isMemoConfirmed = false, isAutoSuggested = false)
                            } else r
                        }
                        if (removedMemo != null) {
                            unattachedMemoPool = unattachedMemoPool + removedMemo
                        }
                        memoSlotSheetRow = null
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Text("No memo", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // 4. First-use consent ModalBottomSheet
    if (showConsentDialog) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showConsentDialog = false },
            sheetState = sheetState,
            containerColor = CardSurface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .testTag("ai_first_use_consent_sheet"),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LightTeal),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.VerifiedUser,
                            contentDescription = null,
                            tint = DeepTeal,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Before your first AI import",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = InkText
                    )
                }

                ConsentCheckRow(
                    text = buildAnnotatedString {
                        append("Gemini reads the ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = InkText)) {
                            append("text")
                        }
                        append(" of your papers, using your own Google key. Pages and pictures are not sent.")
                    }
                )

                ConsentCheckRow(
                    text = buildAnnotatedString {
                        append("On Google's free tier, Google may use it to improve its products. A paid key avoids that.")
                    }
                )

                ConsentCheckRow(
                    text = buildAnnotatedString {
                        append("Nothing is saved to a topic until you accept it.")
                    }
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            showConsentDialog = false
                            onAcceptPrivacyConsent()
                            if (!aiSettings.tesseractPromptHandled && !tesseractState.isAnyDownloaded) {
                                launchAfterTesseractPrompt = true
                                showTesseractPromptDialog = true
                            } else {
                                proceedWithNotificationCheckOrLaunch()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("ai_consent_agree_button")
                    ) {
                        Text(
                            text = "Agree and continue",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    OutlinedButton(
                        onClick = { showConsentDialog = false },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, DeepTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("ai_consent_not_now_button")
                    ) {
                        Text(
                            text = "Not now",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (showTesseractPromptDialog) {
        AlertDialog(
            onDismissRequest = {
                showTesseractPromptDialog = false
                onMarkTesseractPromptHandled()
                if (launchAfterTesseractPrompt) {
                    launchAfterTesseractPrompt = false
                    proceedWithNotificationCheckOrLaunch()
                }
            },
            title = {
                Text(
                    text = "Backup reader (Tesseract)",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Download the backup reader (Tesseract)? It helps read scanned papers. About 6 MB, Wi-Fi only."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTesseractPromptDialog = false
                        onMarkTesseractPromptHandled()
                        onDownloadTesseractPack()
                        if (launchAfterTesseractPrompt) {
                            launchAfterTesseractPrompt = false
                            proceedWithNotificationCheckOrLaunch()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("tesseract_prompt_download_now")
                ) {
                    Text("Download now", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showTesseractPromptDialog = false
                        onMarkTesseractPromptHandled()
                        if (launchAfterTesseractPrompt) {
                            launchAfterTesseractPrompt = false
                            proceedWithNotificationCheckOrLaunch()
                        }
                    },
                    modifier = Modifier.testTag("tesseract_prompt_later")
                ) {
                    Text("Later")
                }
            },
            modifier = Modifier.testTag("ai_first_use_tesseract_dialog")
        )
    }

    if (showNotificationRationaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showNotificationRationaleDialog = false
                onMarkNotificationPermissionAsked()
                launchJobNow()
            },
            icon = {
                Icon(AppIcons.AiSparkle, contentDescription = null, tint = DeepTeal)
            },
            title = {
                Text("Get notified when results are ready?", fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "StudyVault runs AI jobs in the background and sends a notification when results are ready to review. Everything keeps working even if you turn notifications off."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNotificationRationaleDialog = false
                        onMarkNotificationPermissionAsked()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            launchJobNow()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("ai_notif_rationale_allow_button")
                ) {
                    Text("Allow notifications", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showNotificationRationaleDialog = false
                        onMarkNotificationPermissionAsked()
                        launchJobNow()
                    },
                    modifier = Modifier.testTag("ai_notif_rationale_skip_button")
                ) {
                    Text("Not now")
                }
            }
        )
    }
}

@Composable
private fun ConsentCheckRow(text: androidx.compose.ui.text.AnnotatedString) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(DeepTeal),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MutedText,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun InlinePaperMemoPairCard(
    index: Int,
    row: DraftPaperPairRow,
    onChangeMemo: () -> Unit,
    onRemovePair: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_inline_pair_row_$index")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(DeepTeal),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Q",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    MiddleEllipsisText(
                        text = row.questionDoc.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${row.questionDoc.pageCount} ${if (row.questionDoc.pageCount == 1) "page" else "pages"} · ${if (row.questionDoc.isPdf) "PDF" else "Images"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRemovePair,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_inline_remove_pair_$index")
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Remove paper pair",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.SubdirectoryArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (row.memoDoc != null) WarmAmber else LightAmber),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "M",
                        color = OnAmberText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (row.memoDoc != null) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MiddleEllipsisText(
                            text = row.memoDoc.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LightSuccess
                        ) {
                            Text(
                                text = if (row.isMemoConfirmed) "Matched" else "Auto-matched",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreen,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onChangeMemo,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("ai_inline_swap_memo_$index")
                    ) {
                        Icon(
                            imageVector = AppIcons.SwapHoriz,
                            contentDescription = "Swap memo",
                            tint = DeepTeal
                        )
                    }
                } else {
                    Text(
                        text = "No memo attached",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onChangeMemo,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_inline_add_memo_$index")
                    ) {
                        Icon(
                            imageVector = AppIcons.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add memo",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

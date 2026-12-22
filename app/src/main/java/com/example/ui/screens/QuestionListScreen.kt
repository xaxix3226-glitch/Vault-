package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.QuestionCompletionSummary
import com.example.data.repository.QuestionTrimUndoState
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.QuestionShareManager
import com.example.ui.components.DeleteQuestionConfirmDialog
import com.example.ui.components.EditQuestionHubDialog
import com.example.ui.components.EditQuestionLabelAndMarksDialog
import com.example.ui.components.EditQuestionLabelDialog
import com.example.ui.components.EditQuestionMarksDialog
import com.example.ui.components.FloatingReferenceSheetPanel
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.MemoMarkDoneFooter
import com.example.ui.components.MoveQuestionTopicDialog
import com.example.ui.components.QuestionDoneChip
import com.example.ui.components.QuestionShareDialog
import com.example.ui.components.ReferenceSheetPickerDialog
import com.example.ui.components.StrandImageDisplay
import com.example.ui.components.TrimSavedQuestionDialog
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

private val longSetSaver = listSaver<Set<Long>, Long>(
    save = { it.toList() },
    restore = { it.toSet() }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionListScreen(
    topicName: String,
    currentTopicId: Long,
    allTopics: List<TopicEntity>,
    questions: List<QuestionEntity>,
    suggestedMarks: Int? = null,
    onBack: () -> Unit,
    onQuestionClick: (questionId: Long, index: Int) -> Unit,
    onOpenImportEngine: () -> Unit,
    onReplaceQuestionCrop: (questionId: Long) -> Unit,
    onReplaceAnswerCrop: (questionId: Long) -> Unit,
    onAttachTextAnswer: (questionId: Long) -> Unit = {},
    onEditTextQuestion: (questionId: Long) -> Unit = {},
    onToggleFavourite: (QuestionEntity) -> Unit,
    onToggleRevisit: (QuestionEntity) -> Unit = {},
    @Suppress("UNUSED_PARAMETER")
    onToggleDone: (QuestionEntity) -> Unit = {},
    completionSummaries: Map<Long, QuestionCompletionSummary> = emptyMap(),
    onMarkQuestionDone: suspend (Long) -> Long = { -1L },
    onUndoMarkQuestionDone: (questionId: Long, completionId: Long) -> Unit = { _, _ -> },
    referenceSheets: List<ReferenceSheetEntity> = emptyList(),
    onUpdateReferenceSheetIndex: (sheetId: Long, newIndex: Int) -> Unit = { _, _ -> },
    onUpdateLabel: (id: Long, label: String?) -> Unit,
    onUpdateMarks: (id: Long, marks: Int?) -> Unit = { _, _ -> },
    onUpdateLabelAndMarks: (id: Long, label: String?, marks: Int?) -> Unit = { id, label, marks ->
        onUpdateLabel(id, label)
        onUpdateMarks(id, marks)
    },
    onUpdateQuestionDetails: ((id: Long, label: String?, marks: Int?, paperYear: Int?, paperType: String?) -> Unit)? = null,
    onTrimQuestion: (questionId: Long, topFraction: Float, bottomFraction: Float, onResult: (Result<QuestionTrimUndoState>) -> Unit) -> Unit = { _, _, _, onRes ->
        onRes(Result.failure(IllegalStateException("Trim not configured")))
    },
    onUndoTrim: (QuestionTrimUndoState, onResult: (Result<Unit>) -> Unit) -> Unit = { _, _ -> },
    onMoveTopic: (id: Long, newTopicId: Long) -> Unit,
    onDeleteQuestion: (QuestionEntity) -> Unit,
    onMoveQuestionsToTopic: (List<Long>, Long) -> Unit = { ids, targetId ->
        ids.forEach { onMoveTopic(it, targetId) }
    },
    onSetQuestionsFavourite: (List<Long>, Boolean) -> Unit = { _, _ -> },
    onSetQuestionsRevisit: (List<Long>, Boolean) -> Unit = { _, _ -> },
    onBulkDeleteQuestions: (List<QuestionEntity>) -> Unit = { list -> list.forEach(onDeleteQuestion) },
    onExportQuestionsPdf: (List<QuestionEntity>, Uri, (Result<Unit>) -> Unit) -> Unit = { _, _, cb ->
        cb(Result.failure(IllegalStateException("Export not configured")))
    },
    onLowStorage: (LowStorageCheckResult) -> Unit = {},
    @Suppress("UNUSED_PARAMETER")
    onRandomQuestionClick: ((filteredQuestions: List<QuestionEntity>, pickedQuestion: QuestionEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    var editingQuestionLabel by remember { mutableStateOf<QuestionEntity?>(null) }
    var editingQuestionMarks by remember { mutableStateOf<QuestionEntity?>(null) }
    var editingQuestionHub by remember { mutableStateOf<QuestionEntity?>(null) }
    var editingLabelAndMarksQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var trimmingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var sharingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var movingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var deletingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var expandedAnswerIds by rememberSaveable(stateSaver = longSetSaver) { mutableStateOf(emptySet()) }
    var selectedQuestionIds by rememberSaveable(stateSaver = longSetSaver) { mutableStateOf(emptySet()) }
    var showBulkMoveDialog by remember { mutableStateOf(false) }
    var showBulkDeleteConfirmDialog by remember { mutableStateOf(false) }
    var pendingExportQuestions by remember { mutableStateOf<List<QuestionEntity>>(emptyList()) }
    var zoomTarget by remember { mutableStateOf<Pair<File, String>?>(null) }
    var addingAnswerQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var activeReferenceSheetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showReferenceSheetPicker by remember { mutableStateOf(false) }

    val applicableReferenceSheets = remember(referenceSheets, currentTopicId) {
        referenceSheets.filter { it.matchesTopic(currentTopicId) && it.getImagePaths().isNotEmpty() }
    }
    val activeReferenceSheet = remember(applicableReferenceSheets, activeReferenceSheetId) {
        applicableReferenceSheets.firstOrNull { it.id == activeReferenceSheetId }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var showFloatingBackButton by remember { mutableStateOf(true) }

    LaunchedEffect(listState) {
        var prevIndex = listState.firstVisibleItemIndex
        var prevOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                if (index == 0 && offset <= 24) {
                    showFloatingBackButton = true
                } else if (index > prevIndex || (index == prevIndex && offset > prevOffset + 12)) {
                    showFloatingBackButton = false
                } else if (index < prevIndex || (index == prevIndex && offset < prevOffset - 10)) {
                    showFloatingBackButton = true
                }
                prevIndex = index
                prevOffset = offset
            }
    }

    val isMultiSelectMode = selectedQuestionIds.isNotEmpty()
    BackHandler {
        if (isMultiSelectMode) {
            selectedQuestionIds = emptySet()
        } else {
            onBack()
        }
    }

    val exportSelectedPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val items = pendingExportQuestions
        pendingExportQuestions = emptyList()
        if (destUri != null && items.isNotEmpty()) {
            onExportQuestionsPdf(items, destUri) { res ->
                res.onSuccess {
                    selectedQuestionIds = emptySet()
                    Toast.makeText(context, "Exported ${items.size} questions to PDF", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.localizedMessage ?: "Export failed",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val selectedQuestions = remember(questions, selectedQuestionIds) {
        questions.filter { it.id in selectedQuestionIds }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        },
        topBar = {
            if (isMultiSelectMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = "${selectedQuestions.size} selected",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("multi_select_count_title")
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { selectedQuestionIds = emptySet() },
                            modifier = Modifier.testTag("multi_select_close_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "Exit selection mode"
                            )
                        }
                    },
                    actions = {
                        val allSelected = questions.isNotEmpty() &&
                            questions.all { it.id in selectedQuestionIds }
                        IconButton(
                            onClick = {
                                selectedQuestionIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    questions.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("multi_select_select_all")
                        ) {
                            Icon(
                                imageVector = AppIcons.SelectAll,
                                contentDescription = if (allSelected) "Deselect all" else "Select all"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.testTag("multi_select_top_bar")
                )
            }
        },
        bottomBar = {
            if (isMultiSelectMode) {
                val selectedIds = selectedQuestions.map { it.id }
                val allFav = selectedQuestions.isNotEmpty() && selectedQuestions.all { it.isFavourite }
                val allRevisit = selectedQuestions.isNotEmpty() && selectedQuestions.all { it.isRevisit }
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .testTag("multi_select_bottom_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BulkActionIconLabelButton(
                            icon = AppIcons.Move,
                            label = "Move",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = { showBulkMoveDialog = true },
                            testTag = "bulk_action_move"
                        )
                        BulkActionIconLabelButton(
                            icon = if (allFav) AppIcons.FavouriteFilled else AppIcons.FavouriteOutline,
                            label = "Favourite",
                            tint = if (allFav) DangerRed else MaterialTheme.colorScheme.primary,
                            onClick = {
                                onSetQuestionsFavourite(selectedIds, !allFav)
                                selectedQuestionIds = emptySet()
                            },
                            testTag = "bulk_action_favourite"
                        )
                        BulkActionIconLabelButton(
                            icon = if (allRevisit) AppIcons.FlagFilled else AppIcons.FlagOutline,
                            label = "Revisit",
                            tint = WarmAmber,
                            onClick = {
                                onSetQuestionsRevisit(selectedIds, !allRevisit)
                                selectedQuestionIds = emptySet()
                            },
                            testTag = "bulk_action_revisit"
                        )
                        BulkActionIconLabelButton(
                            icon = AppIcons.Pdf,
                            label = "Export",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = {
                                val spaceCheck = QuestionShareManager.estimatePdfFreeSpace(context, selectedQuestions)
                                if (!spaceCheck.hasEnoughSpace) {
                                    onLowStorage(spaceCheck)
                                } else {
                                    pendingExportQuestions = selectedQuestions
                                    val safeTopic = topicName.replace(Regex("[^A-Za-z0-9_.-]+"), "_").ifBlank { "questions" }
                                    exportSelectedPdfLauncher.launch("StudyVault_${safeTopic}_${selectedQuestions.size}.pdf")
                                }
                            },
                            testTag = "bulk_action_export"
                        )
                        BulkActionIconLabelButton(
                            icon = AppIcons.Delete,
                            label = "Trash",
                            tint = DangerRed,
                            onClick = { showBulkDeleteConfirmDialog = true },
                            testTag = "bulk_action_trash"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (questions.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp)
                        .testTag("empty_questions_container"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Document,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No questions in this topic yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Import questions from a past paper on Subject Home or tap below to start.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = onOpenImportEngine,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DeepTeal,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(56.dp)
                            .testTag("empty_import_questions_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.ImportFile,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Import questions",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("questions_scroll_list"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        items = questions,
                        key = { _, q -> q.id }
                    ) { index, question ->
                        val isAnswerExpanded = question.id in expandedAnswerIds
                        val isSelected = question.id in selectedQuestionIds
                        val completionSummary = completionSummaries[question.id] ?: QuestionCompletionSummary()
                        val toggleSelect = {
                            selectedQuestionIds = if (isSelected) {
                                selectedQuestionIds - question.id
                            } else {
                                selectedQuestionIds + question.id
                            }
                        }
                        PastPaperFeedItem(
                            question = question,
                            canMoveTopic = allTopics.size > 1,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = isSelected,
                            completionSummary = completionSummary,
                            hasReferenceSheets = applicableReferenceSheets.isNotEmpty(),
                            isAnswerExpanded = isAnswerExpanded,
                            showBottomDivider = false,
                            onToggleSelect = toggleSelect,
                            onMarkDone = {
                                scope.launch {
                                    val newCompletionId = onMarkQuestionDone(question.id)
                                    if (newCompletionId > 0L) {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        val action = snackbarHostState.showSnackbar(
                                            message = "Marked as done",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (action == SnackbarResult.ActionPerformed) {
                                            onUndoMarkQuestionDone(question.id, newCompletionId)
                                        }
                                    }
                                }
                            },
                            onOpenReferenceSheets = {
                                if (applicableReferenceSheets.size == 1) {
                                    activeReferenceSheetId = applicableReferenceSheets.first().id
                                } else if (applicableReferenceSheets.size > 1) {
                                    showReferenceSheetPicker = true
                                }
                            },
                            onToggleExpandAnswer = {
                                expandedAnswerIds = if (isAnswerExpanded) {
                                    expandedAnswerIds - question.id
                                } else {
                                    expandedAnswerIds + question.id
                                }
                            },
                            onZoomImage = { file, title ->
                                if (isMultiSelectMode) toggleSelect() else zoomTarget = Pair(file, title)
                            },
                            onOpenFocusViewer = {
                                if (isMultiSelectMode) toggleSelect() else onQuestionClick(question.id, index)
                            },
                            onLongPressQuestion = {
                                selectedQuestionIds = selectedQuestionIds + question.id
                            },
                            onToggleFavourite = { onToggleFavourite(question) },
                            onToggleRevisit = { onToggleRevisit(question) },
                            onShareQuestion = { sharingQuestion = question },
                            onEditQuestion = { editingQuestionHub = question },
                            onEditText = if (question.isTextQuestion()) {
                                { onEditTextQuestion(question.id) }
                            } else null,
                            onAddAnswer = if (question.answerImagePath.isNullOrBlank()) {
                                { addingAnswerQuestion = question }
                            } else null,
                            onReplaceQuestionCrop = { onReplaceQuestionCrop(question.id) },
                            onMoveTopic = { movingQuestion = question },
                            onDelete = { deletingQuestion = question }
                        )
                    }
                    item {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .height(12.dp)
                        )
                    }
                }
            }

            // Tap top-start corner reveal zone when the floating back button is hidden while scrolling down
            if (!showFloatingBackButton && !isMultiSelectMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .size(56.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showFloatingBackButton = true }
                        .testTag("practice_top_tap_reveal")
                )
            }

            // Small translucent round back button at top-left that hides while scrolling down
            AnimatedVisibility(
                visible = (showFloatingBackButton || questions.isEmpty()) && !isMultiSelectMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.42f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("question_list_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }

    // Non-modal movable & zoomable Reference Sheet Panel (only X closes; outside taps pass through)
    if (activeReferenceSheet != null) {
        FloatingReferenceSheetPanel(
            sheet = activeReferenceSheet,
            onClose = { activeReferenceSheetId = null },
            onPageChanged = onUpdateReferenceSheetIndex
        )
    }
    }

    if (showReferenceSheetPicker && applicableReferenceSheets.isNotEmpty()) {
        ReferenceSheetPickerDialog(
            sheets = applicableReferenceSheets,
            onSelectSheet = { sheet ->
                showReferenceSheetPicker = false
                activeReferenceSheetId = sheet.id
            },
            onDismiss = { showReferenceSheetPicker = false }
        )
    }

    zoomTarget?.let { (file, label) ->
        FullScreenZoomViewer(
            imageFile = file,
            contentDescription = label,
            onDismiss = { zoomTarget = null }
        )
    }

    sharingQuestion?.let { question ->
        QuestionShareDialog(
            question = question,
            onLowStorage = onLowStorage,
            onDismiss = { sharingQuestion = null }
        )
    }

    if (showBulkMoveDialog) {
        MoveQuestionTopicDialog(
            topics = allTopics,
            currentTopicId = currentTopicId,
            onDismiss = { showBulkMoveDialog = false },
            onConfirm = { targetTopicId ->
                val ids = selectedQuestions.map { it.id }
                showBulkMoveDialog = false
                selectedQuestionIds = emptySet()
                onMoveQuestionsToTopic(ids, targetTopicId)
            }
        )
    }

    if (showBulkDeleteConfirmDialog) {
        val count = selectedQuestions.size
        val memoCount = selectedQuestions.count { !it.answerImagePath.isNullOrBlank() }
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirmDialog = false },
            icon = { Icon(AppIcons.Delete, contentDescription = null, tint = DangerRed) },
            title = { Text("Move $count ${if (count == 1) "question" else "questions"} to Trash?") },
            text = {
                val memoPart = if (memoCount > 0) " and $memoCount ${if (memoCount == 1) "memo" else "memos"}" else ""
                Text("$count ${if (count == 1) "question" else "questions"}$memoPart will move to Trash. Files stay safe until you delete them forever in Settings > Trash.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = selectedQuestions.toList()
                        showBulkDeleteConfirmDialog = false
                        selectedQuestionIds = emptySet()
                        onBulkDeleteQuestions(targets)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_bulk_trash_button")
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showBulkDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    editingQuestionMarks?.let { question ->
        EditQuestionMarksDialog(
            initialMarks = question.marks,
            suggestedMarks = suggestedMarks,
            onDismiss = { editingQuestionMarks = null },
            onConfirm = { newMarks ->
                onUpdateMarks(question.id, newMarks)
                editingQuestionMarks = null
            }
        )
    }

    editingQuestionLabel?.let { question ->
        EditQuestionLabelDialog(
            initialLabel = question.label,
            onDismiss = { editingQuestionLabel = null },
            onConfirm = { newLabel ->
                onUpdateLabel(question.id, newLabel)
                editingQuestionLabel = null
            }
        )
    }

    movingQuestion?.let { question ->
        MoveQuestionTopicDialog(
            topics = allTopics,
            currentTopicId = currentTopicId,
            onDismiss = { movingQuestion = null },
            onConfirm = { targetTopicId ->
                onMoveTopic(question.id, targetTopicId)
                movingQuestion = null
            }
        )
    }

    deletingQuestion?.let { question ->
        DeleteQuestionConfirmDialog(
            question = question,
            onDismiss = { deletingQuestion = null },
            onConfirm = {
                onDeleteQuestion(question)
                deletingQuestion = null
            }
        )
    }

    editingQuestionHub?.let { question ->
        val qPath = question.questionImagePath
        val hasQ = !qPath.isNullOrBlank() && File(qPath).exists()
        val hasA = !question.answerImagePath.isNullOrBlank()
        EditQuestionHubDialog(
            questionLabel = question.label ?: "Question",
            hasQuestionImage = hasQ,
            hasAnswerImage = hasA,
            hasTextSource = question.isTextQuestion(),
            onDismiss = { editingQuestionHub = null },
            onEditText = { onEditTextQuestion(question.id) },
            onTrim = { trimmingQuestion = question },
            onReplaceQuestion = { onReplaceQuestionCrop(question.id) },
            onReplaceAnswer = {
                if (hasA) onReplaceAnswerCrop(question.id)
                else addingAnswerQuestion = question
            },
            onEditLabelAndMarks = { editingLabelAndMarksQuestion = question }
        )
    }

    addingAnswerQuestion?.let { question ->
        com.example.ui.components.AddAnswerMethodDialog(
            onDismiss = { addingAnswerQuestion = null },
            onImportPages = { onReplaceAnswerCrop(question.id) },
            onTypeOrPasteAnswer = { onAttachTextAnswer(question.id) }
        )
    }

    editingLabelAndMarksQuestion?.let { question ->
        EditQuestionLabelAndMarksDialog(
            initialLabel = question.label,
            initialMarks = question.marks,
            suggestedMarks = suggestedMarks,
            initialPaperYear = question.paperYear,
            initialPaperType = question.paperType,
            onDismiss = { editingLabelAndMarksQuestion = null },
            onConfirmWithTags = onUpdateQuestionDetails?.let { fn ->
                { newLabel, newMarks, newYear, newPaperType ->
                    fn(question.id, newLabel, newMarks, newYear, newPaperType)
                    editingLabelAndMarksQuestion = null
                }
            },
            onConfirm = { newLabel, newMarks ->
                onUpdateLabelAndMarks(question.id, newLabel, newMarks)
                editingLabelAndMarksQuestion = null
            }
        )
    }

    trimmingQuestion?.let { question ->
        val qFile = question.questionImagePath?.let { File(it) }?.takeIf { it.exists() }
        if (qFile != null) {
            TrimSavedQuestionDialog(
                questionFile = qFile,
                questionLabel = question.label ?: "Question",
                onDismiss = { trimmingQuestion = null },
                onApplyTrim = { topFrac, bottomFrac ->
                    trimmingQuestion = null
                    onTrimQuestion(question.id, topFrac, bottomFrac) { res ->
                        res.onSuccess { undoState ->
                            scope.launch {
                                val action = snackbarHostState.showSnackbar(
                                    message = "Question trimmed • Original saved in Trash",
                                    actionLabel = "Undo",
                                    duration = SnackbarDuration.Long
                                )
                                if (action == SnackbarResult.ActionPerformed) {
                                    onUndoTrim(undoState) { undoRes ->
                                        undoRes.onFailure { err ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    err.localizedMessage ?: "Could not undo trim"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }.onFailure { err ->
                            scope.launch {
                                snackbarHostState.showSnackbar(err.localizedMessage ?: "Trim failed")
                            }
                        }
                    }
                }
            )
        } else {
            trimmingQuestion = null
        }
    }
}

@Composable
private fun BulkActionIconLabelButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PastPaperFeedItem(
    question: QuestionEntity,
    canMoveTopic: Boolean,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    completionSummary: QuestionCompletionSummary = QuestionCompletionSummary(),
    hasReferenceSheets: Boolean = false,
    isAnswerExpanded: Boolean,
    showBottomDivider: Boolean,
    onToggleSelect: () -> Unit,
    onMarkDone: () -> Unit,
    onOpenReferenceSheets: () -> Unit,
    onToggleExpandAnswer: () -> Unit,
    onZoomImage: (File, String) -> Unit,
    onOpenFocusViewer: () -> Unit,
    onLongPressQuestion: () -> Unit,
    onToggleFavourite: () -> Unit,
    onToggleRevisit: () -> Unit,
    onShareQuestion: () -> Unit,
    onEditQuestion: () -> Unit,
    onEditText: (() -> Unit)? = null,
    onAddAnswer: (() -> Unit)? = null,
    onReplaceQuestionCrop: () -> Unit,
    onMoveTopic: () -> Unit,
    onDelete: () -> Unit
) {
    val menuContext = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val rowBackground by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "practiceRowBackground"
    )

    val cardShape = RoundedCornerShape(18.dp)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .testTag("question_item_${question.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
        ) {
        if (isMultiSelectMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    .clickable(onClick = onToggleSelect)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isSelected) AppIcons.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .testTag("question_select_checkbox_${question.id}")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSelected) "Selected" else "Tap to select",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        } else if (completionSummary.validCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuestionDoneChip(
                    summary = completionSummary,
                    modifier = Modifier.testTag("question_done_badge_${question.id}")
                )
            }
        }

        // 1. Edge-to-edge full-width Question strand (single tap -> zoom viewer)
        val qPath = question.questionImagePath
        val qFile = qPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (qFile != null && qFile.exists()) {
            StrandImageDisplay(
                imageFile = qFile,
                contentDescription = question.sourceText?.takeIf { it.isNotBlank() } ?: "Question image",
                onClick = {
                    if (isMultiSelectMode) onToggleSelect() else onZoomImage(qFile, "Question")
                },
                onLongClick = onLongPressQuestion,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feed_question_image_${question.id}")
            )
        } else {
            val isMissingFile = !qPath.isNullOrBlank()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isMissingFile) WarmAmber.copy(alpha = 0.08f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .combinedClickable(
                        onClick = { if (isMultiSelectMode) onToggleSelect() },
                        onLongClick = onLongPressQuestion
                    )
                    .padding(horizontal = 24.dp, vertical = 28.dp)
                    .testTag("feed_question_missing_${question.id}"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = if (isMissingFile) AppIcons.Warning else AppIcons.Document,
                    contentDescription = if (isMissingFile) "Image missing" else "No question image",
                    tint = if (isMissingFile) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isMissingFile) "Image missing" else "No question image saved",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                if (isMissingFile) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your database record is preserved. Replace the crop to restore this image.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onReplaceQuestionCrop,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("replace_missing_question_${question.id}")
                    ) {
                        Icon(AppIcons.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Replace question", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. Slim row directly under the question with ONLY the heart and the three-dot menu on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(rowBackground)
                .combinedClickable(
                    onClick = { if (isMultiSelectMode) onToggleSelect() },
                    onLongClick = onLongPressQuestion
                )
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = onToggleFavourite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("favourite_button_${question.id}")
            ) {
                Icon(
                    imageVector = if (question.isFavourite) AppIcons.FavouriteFilled else AppIcons.FavouriteOutline,
                    contentDescription = if (question.isFavourite) "Remove favourite" else "Add to favourites",
                    tint = if (question.isFavourite) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("question_more_options_${question.id}")
                ) {
                    Icon(
                        imageVector = AppIcons.MoreVert,
                        contentDescription = "Options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (hasReferenceSheets) {
                        DropdownMenuItem(
                            text = { Text("Reference sheets") },
                            leadingIcon = {
                                Icon(
                                    imageVector = AppIcons.Functions,
                                    contentDescription = null,
                                    tint = DeepTeal
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenReferenceSheets()
                            },
                            modifier = Modifier.testTag("menu_reference_sheets_${question.id}")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (question.isRevisit) "Remove revisit flag" else "Flag to revisit") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (question.isRevisit) AppIcons.FlagFilled else AppIcons.FlagOutline,
                                contentDescription = null,
                                tint = WarmAmber
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleRevisit()
                        },
                        modifier = Modifier.testTag("menu_toggle_revisit_${question.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Focus viewer & timer") },
                        leadingIcon = {
                            Icon(Icons.Rounded.OpenInFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenFocusViewer()
                        },
                        modifier = Modifier.testTag("menu_focus_viewer_${question.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = {
                            Icon(AppIcons.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            menuExpanded = false
                            onShareQuestion()
                        },
                        modifier = Modifier.testTag("menu_share_question_${question.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Edit question") },
                        leadingIcon = {
                            Icon(AppIcons.Sliders, contentDescription = null, tint = DeepTeal)
                        },
                        onClick = {
                            menuExpanded = false
                            onEditQuestion()
                        },
                        modifier = Modifier.testTag("menu_edit_question_${question.id}")
                    )
                    if (question.isTextQuestion()) {
                        val copyTextBody = buildString {
                            append(question.sourceText.orEmpty().trim())
                            question.answerSourceText?.takeIf { it.isNotBlank() }?.let { ans ->
                                if (isNotEmpty()) append("\n\nAnswer:\n")
                                append(ans.trim())
                            }
                        }
                        if (copyTextBody.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Copy text") },
                                leadingIcon = {
                                    Icon(AppIcons.Copy, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    copyPlainTextToClipboard(menuContext, copyTextBody)
                                },
                                modifier = Modifier.testTag("menu_copy_text_${question.id}")
                            )
                        }
                        if (qFile != null && qFile.exists()) {
                            DropdownMenuItem(
                                text = { Text("Share as image") },
                                leadingIcon = {
                                    Icon(AppIcons.Image, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    shareRawStrandImage(menuContext, qFile.absolutePath, "Share question image")
                                },
                                modifier = Modifier.testTag("menu_share_image_${question.id}")
                            )
                        }
                    }
                    if (onEditText != null) {
                        DropdownMenuItem(
                            text = { Text("Edit text") },
                            leadingIcon = {
                                Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditText()
                            },
                            modifier = Modifier.testTag("menu_edit_text_${question.id}")
                        )
                    }
                    if (onAddAnswer != null) {
                        DropdownMenuItem(
                            text = { Text("Add answer") },
                            leadingIcon = {
                                Icon(AppIcons.Lightbulb, contentDescription = null, tint = WarmAmber)
                            },
                            onClick = {
                                menuExpanded = false
                                onAddAnswer()
                            },
                            modifier = Modifier.testTag("menu_add_answer_${question.id}")
                        )
                    }
                    if (canMoveTopic) {
                        DropdownMenuItem(
                            text = { Text("Move to another topic") },
                            leadingIcon = {
                                Icon(AppIcons.Move, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveTopic()
                            },
                            modifier = Modifier.testTag("menu_move_topic_${question.id}")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = DangerRed) },
                        leadingIcon = {
                            Icon(AppIcons.Delete, contentDescription = null, tint = DangerRed)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("menu_delete_question_${question.id}")
                    )
                }
            }
        }

        // 3. Full-width View Answers / Hide Answers button (68dp high, bold, eye icon)
        Button(
            onClick = onToggleExpandAnswer,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isAnswerExpanded) MaterialTheme.colorScheme.surfaceVariant else DeepTeal,
                contentColor = if (isAnswerExpanded) MaterialTheme.colorScheme.onSurfaceVariant else Color.White
            ),
            shape = RectangleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .testTag("view_answers_button_${question.id}")
        ) {
            Icon(
                imageVector = if (isAnswerExpanded) AppIcons.VisibilityOff else AppIcons.Visibility,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isAnswerExpanded) "Hide Answers" else "View Answers",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 4. Inline full-width Answer strand directly below the button
        AnimatedVisibility(
            visible = isAnswerExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag("inline_answer_container_${question.id}")
            ) {
                val aPath = question.answerImagePath
                val aFile = aPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                if (aFile != null && aFile.exists()) {
                    StrandImageDisplay(
                        imageFile = aFile,
                        contentDescription = question.answerSourceText?.takeIf { it.isNotBlank() } ?: "Answer image",
                        onClick = { onZoomImage(aFile, "Answer") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feed_answer_image_${question.id}")
                    )
                } else {
                    val isMissingAnswerFile = !aPath.isNullOrBlank()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isMissingAnswerFile) WarmAmber.copy(alpha = 0.08f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                            .testTag("feed_answer_missing_${question.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isMissingAnswerFile) {
                            Icon(
                                imageVector = AppIcons.Warning,
                                contentDescription = "Answer image missing",
                                tint = WarmAmber,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = if (isMissingAnswerFile) {
                                "Answer image missing • Database record preserved"
                            } else {
                                "No answer saved for this question yet."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isMissingAnswerFile) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isMissingAnswerFile) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                MemoMarkDoneFooter(
                    questionId = question.id,
                    summary = completionSummary,
                    onMarkDoneClick = onMarkDone,
                    buttonTestTag = "mark_done_button_${question.id}"
                )
            }
        }

        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }
        }
    }
}

private fun copyPlainTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Question", text))
    Toast.makeText(context, "Text copied", Toast.LENGTH_SHORT).show()
}

private fun shareRawStrandImage(context: Context, imagePath: String, title: String) {
    com.example.data.util.QuestionShareManager
        .buildRawImageShareIntent(context, imagePath, title)
        .onSuccess { intent ->
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(context, "No app available to share image.", Toast.LENGTH_SHORT).show()
            }
        }
        .onFailure { err ->
            Toast.makeText(context, err.localizedMessage ?: "Unable to share image.", Toast.LENGTH_SHORT).show()
        }
}

package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Score
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.QuestionTrimUndoState
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.QuestionShareManager
import com.example.data.util.TimerSettings
import com.example.ui.components.DeleteQuestionConfirmDialog
import com.example.ui.components.EditQuestionHubDialog
import com.example.ui.components.EditQuestionLabelAndMarksDialog
import com.example.ui.components.EditQuestionLabelDialog
import com.example.ui.components.EditQuestionMarksDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.MoveQuestionTopicDialog
import com.example.ui.components.QuestionShareDialog
import com.example.ui.components.StrandImageDisplay
import com.example.ui.components.TrimSavedQuestionDialog
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val NavyAnswerButton = Color(0xFF0E2A42)

private enum class QuestionTopicFilter {
    ALL,
    HAS_ANSWER,
    NO_ANSWER,
    FAVOURITES,
    REVISIT,
    NOT_PRACTISED
}

private enum class QuestionTopicSort {
    LABEL,
    NEWEST,
    MARKS
}

private fun compareNaturalLabels(a: String, b: String): Int {
    val numRegex = Regex("(\\d+|\\D+)")
    val partsA = numRegex.findAll(a.lowercase()).map { it.value }.toList()
    val partsB = numRegex.findAll(b.lowercase()).map { it.value }.toList()
    val minSize = minOf(partsA.size, partsB.size)
    for (i in 0 until minSize) {
        val pa = partsA[i]
        val pb = partsB[i]
        val na = pa.toIntOrNull()
        val nb = pb.toIntOrNull()
        val cmp = if (na != null && nb != null) {
            na.compareTo(nb)
        } else {
            pa.compareTo(pb)
        }
        if (cmp != 0) return cmp
    }
    return partsA.size.compareTo(partsB.size)
}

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
    onToggleFavourite: (QuestionEntity) -> Unit,
    onToggleRevisit: (QuestionEntity) -> Unit = {},
    onMarkAnswerRevealed: (QuestionEntity) -> Unit = {},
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
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilterName by rememberSaveable { mutableStateOf(QuestionTopicFilter.ALL.name) }
    val activeFilter = remember(activeFilterName) {
        runCatching { QuestionTopicFilter.valueOf(activeFilterName) }.getOrDefault(QuestionTopicFilter.ALL)
    }
    var selectedYearFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    var activeSortName by rememberSaveable { mutableStateOf(QuestionTopicSort.LABEL.name) }
    val activeSort = remember(activeSortName) {
        runCatching { QuestionTopicSort.valueOf(activeSortName) }.getOrDefault(QuestionTopicSort.LABEL)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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

    val hasAnswerCount = remember(questions) { questions.count { !it.answerImagePath.isNullOrBlank() } }
    val noAnswerCount = remember(questions) { questions.count { it.answerImagePath.isNullOrBlank() } }
    val favCount = remember(questions) { questions.count { it.isFavourite } }
    val revisitCount = remember(questions) { questions.count { it.isRevisit } }
    val notPractisedCount = remember(questions) { questions.count { it.practisedAt == null } }
    val availableYears = remember(questions) {
        questions.mapNotNull { it.paperYear }.distinct().sortedDescending()
    }
    val filteredQuestions = remember(questions, searchQuery, activeFilter, selectedYearFilter, activeSort) {
        val trimmed = searchQuery.trim().lowercase()
        val afterFilter = questions.filter { q ->
            val matchesFilter = when (activeFilter) {
                QuestionTopicFilter.ALL -> true
                QuestionTopicFilter.HAS_ANSWER -> !q.answerImagePath.isNullOrBlank()
                QuestionTopicFilter.NO_ANSWER -> q.answerImagePath.isNullOrBlank()
                QuestionTopicFilter.FAVOURITES -> q.isFavourite
                QuestionTopicFilter.REVISIT -> q.isRevisit
                QuestionTopicFilter.NOT_PRACTISED -> q.practisedAt == null
            }
            val matchesYear = selectedYearFilter == null || q.paperYear == selectedYearFilter
            val matchesSearch = if (trimmed.isBlank()) {
                true
            } else {
                val labelText = q.label.orEmpty().lowercase()
                val tagText = q.formattedPaperTag().orEmpty().lowercase()
                val yearText = q.paperYear?.toString().orEmpty()
                labelText.contains(trimmed) || tagText.contains(trimmed) || yearText.contains(trimmed)
            }
            matchesFilter && matchesYear && matchesSearch
        }
        when (activeSort) {
            QuestionTopicSort.LABEL -> afterFilter.sortedWith { a, b ->
                val la = a.label?.takeIf { it.isNotBlank() } ?: "Q${a.id}"
                val lb = b.label?.takeIf { it.isNotBlank() } ?: "Q${b.id}"
                compareNaturalLabels(la, lb)
            }
            QuestionTopicSort.NEWEST -> afterFilter.sortedByDescending { it.id }
            QuestionTopicSort.MARKS -> afterFilter.sortedWith(
                compareByDescending<QuestionEntity> { it.marks ?: -1 }.thenBy { it.id }
            )
        }
    }

    val currentTopicColor = remember(allTopics, currentTopicId) {
        allTopics.firstOrNull { it.id == currentTopicId }?.color
    }

    val selectedQuestions = remember(questions, selectedQuestionIds) {
        questions.filter { it.id in selectedQuestionIds }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                                imageVector = Icons.Default.Close,
                                contentDescription = "Exit selection mode"
                            )
                        }
                    },
                    actions = {
                        val allSelected = filteredQuestions.isNotEmpty() &&
                            filteredQuestions.all { it.id in selectedQuestionIds }
                        IconButton(
                            onClick = {
                                selectedQuestionIds = if (allSelected) {
                                    emptySet()
                                } else {
                                    filteredQuestions.map { it.id }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("multi_select_select_all")
                        ) {
                            Icon(
                                imageVector = Icons.Default.SelectAll,
                                contentDescription = if (allSelected) "Deselect all" else "Select all"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.testTag("multi_select_top_bar")
                )
            } else {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (currentTopicColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(currentTopicColor))
                                        .testTag("question_list_topic_color_dot")
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Column {
                                Text(
                                    text = topicName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${questions.size} practice ${if (questions.size == 1) "question" else "questions"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("question_list_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to topics"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.testTag("question_list_top_bar")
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
                            icon = Icons.AutoMirrored.Filled.DriveFileMove,
                            label = "Move",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = { showBulkMoveDialog = true },
                            testTag = "bulk_action_move"
                        )
                        BulkActionIconLabelButton(
                            icon = if (allFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            label = "Favourite",
                            tint = if (allFav) DangerRed else MaterialTheme.colorScheme.primary,
                            onClick = {
                                onSetQuestionsFavourite(selectedIds, !allFav)
                                selectedQuestionIds = emptySet()
                            },
                            testTag = "bulk_action_favourite"
                        )
                        BulkActionIconLabelButton(
                            icon = if (allRevisit) Icons.Default.Flag else Icons.Outlined.Flag,
                            label = "Revisit",
                            tint = WarmAmber,
                            onClick = {
                                onSetQuestionsRevisit(selectedIds, !allRevisit)
                                selectedQuestionIds = emptySet()
                            },
                            testTag = "bulk_action_revisit"
                        )
                        BulkActionIconLabelButton(
                            icon = Icons.Default.PictureAsPdf,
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
                            icon = Icons.Default.Delete,
                            label = "Trash",
                            tint = DangerRed,
                            onClick = { showBulkDeleteConfirmDialog = true },
                            testTag = "bulk_action_trash"
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (!isMultiSelectMode) {
                ExtendedFloatingActionButton(
                    onClick = onOpenImportEngine,
                    containerColor = DeepTeal,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Crop, contentDescription = "Import & Crop") },
                    text = { Text("Import & Crop", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("add_question_fab")
                )
            }
        }
    ) { innerPadding ->
        if (questions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
                    .testTag("empty_questions_container"),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = Icons.Default.Crop,
                    title = "No questions yet",
                    message = "Import a Paper & Memo PDF or screenshots to crop and practice questions in this topic.",
                    actionLabel = "Import & Crop",
                    onActionClick = onOpenImportEngine
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Search by label (or paper tag)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search by label or paper tag...") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, tint = DeepTeal)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("question_search_clear")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("question_search_input")
                )

                // Filter chips: All, Has answer, No answer, Favourites, Revisit, Not practised
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                        .testTag("question_filter_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.ALL,
                        onClick = { activeFilterName = QuestionTopicFilter.ALL.name },
                        label = { Text("All (${questions.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealContainer,
                            selectedLabelColor = DeepTeal
                        ),
                        modifier = Modifier.testTag("filter_chip_all")
                    )
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.HAS_ANSWER,
                        onClick = { activeFilterName = QuestionTopicFilter.HAS_ANSWER.name },
                        label = { Text("Has answer ($hasAnswerCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealContainer,
                            selectedLabelColor = DeepTeal
                        ),
                        modifier = Modifier.testTag("filter_chip_has_answer")
                    )
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.NO_ANSWER,
                        onClick = { activeFilterName = QuestionTopicFilter.NO_ANSWER.name },
                        label = { Text("No answer ($noAnswerCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WarmAmber.copy(alpha = 0.2f),
                            selectedLabelColor = WarmAmber
                        ),
                        modifier = Modifier.testTag("filter_chip_no_answer")
                    )
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.FAVOURITES,
                        onClick = { activeFilterName = QuestionTopicFilter.FAVOURITES.name },
                        label = { Text("Favourites ($favCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealContainer,
                            selectedLabelColor = DeepTeal
                        ),
                        modifier = Modifier.testTag("filter_chip_favourites")
                    )
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.REVISIT,
                        onClick = { activeFilterName = QuestionTopicFilter.REVISIT.name },
                        label = { Text("Revisit ($revisitCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WarmAmber.copy(alpha = 0.2f),
                            selectedLabelColor = WarmAmber
                        ),
                        modifier = Modifier.testTag("filter_chip_revisit")
                    )
                    FilterChip(
                        selected = activeFilter == QuestionTopicFilter.NOT_PRACTISED,
                        onClick = { activeFilterName = QuestionTopicFilter.NOT_PRACTISED.name },
                        label = { Text("Not practised ($notPractisedCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealContainer,
                            selectedLabelColor = DeepTeal
                        ),
                        modifier = Modifier.testTag("filter_chip_not_practised")
                    )
                }

                // Year filter chips (only shown when questions have year tags)
                if (availableYears.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .testTag("question_year_filter_bar"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Year:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilterChip(
                            selected = selectedYearFilter == null,
                            onClick = { selectedYearFilter = null },
                            label = { Text("All") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealContainer,
                                selectedLabelColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("year_filter_chip_all")
                        )
                        availableYears.forEach { yr ->
                            FilterChip(
                                selected = selectedYearFilter == yr,
                                onClick = {
                                    selectedYearFilter = if (selectedYearFilter == yr) null else yr
                                },
                                label = { Text("$yr") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealContainer,
                                    selectedLabelColor = DeepTeal
                                ),
                                modifier = Modifier.testTag("year_filter_chip_$yr")
                            )
                        }
                    }
                }

                // Sort row + Random question button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                            .testTag("question_sort_bar"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sort:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilterChip(
                            selected = activeSort == QuestionTopicSort.LABEL,
                            onClick = { activeSortName = QuestionTopicSort.LABEL.name },
                            label = { Text("Label") },
                            modifier = Modifier.testTag("sort_chip_label")
                        )
                        FilterChip(
                            selected = activeSort == QuestionTopicSort.NEWEST,
                            onClick = { activeSortName = QuestionTopicSort.NEWEST.name },
                            label = { Text("Newest") },
                            modifier = Modifier.testTag("sort_chip_newest")
                        )
                        FilterChip(
                            selected = activeSort == QuestionTopicSort.MARKS,
                            onClick = { activeSortName = QuestionTopicSort.MARKS.name },
                            label = { Text("Marks") },
                            modifier = Modifier.testTag("sort_chip_marks")
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    OutlinedButton(
                        onClick = {
                            if (filteredQuestions.isNotEmpty()) {
                                val picked = filteredQuestions.random()
                                if (onRandomQuestionClick != null) {
                                    onRandomQuestionClick(filteredQuestions, picked)
                                } else {
                                    val idx = questions.indexOfFirst { it.id == picked.id }.coerceAtLeast(0)
                                    onQuestionClick(picked.id, idx)
                                }
                            }
                        },
                        enabled = filteredQuestions.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("random_question_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Random question",
                            tint = DeepTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Random", color = DeepTeal, fontWeight = FontWeight.Bold)
                    }
                }

                if (filteredQuestions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No questions match \"$searchQuery\"."
                                    selectedYearFilter != null -> "No questions match $selectedYearFilter under this filter."
                                    activeFilter == QuestionTopicFilter.HAS_ANSWER -> "No questions with answer memos under this filter."
                                    activeFilter == QuestionTopicFilter.NO_ANSWER -> "Every question in this topic has an answer memo."
                                    activeFilter == QuestionTopicFilter.FAVOURITES -> "No starred questions in this topic yet."
                                    activeFilter == QuestionTopicFilter.REVISIT -> "No questions flagged to revisit yet."
                                    activeFilter == QuestionTopicFilter.NOT_PRACTISED -> "All questions in this topic have been practised."
                                    else -> "No questions yet."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            TextButton(
                                onClick = {
                                    searchQuery = ""
                                    selectedYearFilter = null
                                    activeFilterName = QuestionTopicFilter.ALL.name
                                }
                            ) {
                                Text("Show all questions", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWideGrid = maxWidth >= 600.dp
                        val gridCols = if (isWideGrid) 2 else 1
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridCols),
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surface)
                                .testTag("questions_scroll_list"),
                            contentPadding = PaddingValues(
                                start = if (isWideGrid) 12.dp else 0.dp,
                                end = if (isWideGrid) 12.dp else 0.dp,
                                top = 4.dp,
                                bottom = 92.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (isWideGrid) 12.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isWideGrid) 12.dp else 0.dp)
                        ) {
                            gridItemsIndexed(
                                items = filteredQuestions,
                                key = { _, q -> q.id }
                            ) { index, question ->
                                val isAnswerExpanded = question.id in expandedAnswerIds
                                val isSelected = question.id in selectedQuestionIds
                                val originalIndex = questions.indexOfFirst { it.id == question.id }.coerceAtLeast(index)
                                val toggleSelect = {
                                    selectedQuestionIds = if (isSelected) {
                                        selectedQuestionIds - question.id
                                    } else {
                                        selectedQuestionIds + question.id
                                    }
                                }
                                PastPaperFeedItem(
                                    question = question,
                                    index = originalIndex,
                                    isWideCard = isWideGrid,
                                    isMultiSelectMode = isMultiSelectMode,
                                    isSelected = isSelected,
                                    isAnswerExpanded = isAnswerExpanded,
                                    showBottomDivider = !isWideGrid && index < filteredQuestions.lastIndex,
                                    onToggleSelect = toggleSelect,
                                    onToggleExpandAnswer = {
                                        if (!isAnswerExpanded) {
                                            onMarkAnswerRevealed(question)
                                        }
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
                                        if (isMultiSelectMode) toggleSelect() else onQuestionClick(question.id, originalIndex)
                                    },
                                    onLongPressQuestion = {
                                        selectedQuestionIds = selectedQuestionIds + question.id
                                    },
                                    onToggleFavourite = { onToggleFavourite(question) },
                                    onToggleRevisit = { onToggleRevisit(question) },
                                    onShareQuestion = { sharingQuestion = question },
                                    onEditQuestion = { editingQuestionHub = question },
                                    onEditMarks = { editingQuestionMarks = question },
                                    onEditLabel = { editingQuestionLabel = question },
                                    onReplaceQuestionCrop = { onReplaceQuestionCrop(question.id) },
                                    onReplaceAnswerCrop = { onReplaceAnswerCrop(question.id) },
                                    onMoveTopic = { movingQuestion = question },
                                    onDelete = { deletingQuestion = question }
                                )
                            }
                        }
                    }
                }
            }
        }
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
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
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
            questionLabel = question.label ?: "Question #${question.id}",
            hasQuestionImage = hasQ,
            hasAnswerImage = hasA,
            onDismiss = { editingQuestionHub = null },
            onTrim = { trimmingQuestion = question },
            onReplaceQuestion = { onReplaceQuestionCrop(question.id) },
            onReplaceAnswer = { onReplaceAnswerCrop(question.id) },
            onEditLabelAndMarks = { editingLabelAndMarksQuestion = question }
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
                questionLabel = question.label ?: "Question #${question.id}",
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PastPaperFeedItem(
    question: QuestionEntity,
    index: Int,
    isWideCard: Boolean = false,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    isAnswerExpanded: Boolean,
    showBottomDivider: Boolean,
    onToggleSelect: () -> Unit,
    onToggleExpandAnswer: () -> Unit,
    onZoomImage: (File, String) -> Unit,
    onOpenFocusViewer: () -> Unit,
    onLongPressQuestion: () -> Unit,
    onToggleFavourite: () -> Unit,
    onToggleRevisit: () -> Unit,
    onShareQuestion: () -> Unit,
    onEditQuestion: () -> Unit,
    onEditMarks: () -> Unit,
    onEditLabel: () -> Unit,
    onReplaceQuestionCrop: () -> Unit,
    onReplaceAnswerCrop: () -> Unit,
    onMoveTopic: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val displayLabel = question.label ?: "Q${index + 1}"
    val hasNoAnswer = question.answerImagePath.isNullOrBlank()

    val cardModifier = Modifier
        .fillMaxWidth()
        .then(
            if (isWideCard) {
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
            } else if (isSelected) {
                Modifier.border(2.dp, MaterialTheme.colorScheme.primary)
            } else {
                Modifier
            }
        )
        .background(
            if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.surface
        )
        .combinedClickable(
            onClick = { if (isMultiSelectMode) onToggleSelect() else onOpenFocusViewer() },
            onLongClick = onLongPressQuestion
        )
        .testTag("question_item_${question.id}")

    Column(modifier = cardModifier) {
        if (isMultiSelectMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .testTag("question_select_checkbox_${question.id}")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSelected) "$displayLabel selected" else "Tap to select $displayLabel",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // 1. Edge-to-edge full-width Question image (clean paper sheet look matching video)
        val qPath = question.questionImagePath
        val qFile = qPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (qFile != null && qFile.exists()) {
            StrandImageDisplay(
                imageFile = qFile,
                contentDescription = displayLabel,
                onClick = { if (isMultiSelectMode) onToggleSelect() else onZoomImage(qFile, displayLabel) },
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
                    .background(if (isMissingFile) WarmAmber.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 20.dp, vertical = 22.dp)
                    .testTag("feed_question_missing_${question.id}"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = if (isMissingFile) "Image missing" else "No question image",
                    tint = if (isMissingFile) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isMissingFile) "Image missing • $displayLabel" else "$displayLabel (No question image)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                if (isMissingFile) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your database record is preserved. Replace crop to restore this image.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onReplaceQuestionCrop,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("replace_missing_question_${question.id}")
                ) {
                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Replace Question", fontWeight = FontWeight.Bold)
                }
            }
        }

        // 2. Minimal action strip directly under the image: subtle label + marks badge + heart + overflow menu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FlowRow(
                verticalArrangement = Arrangement.Center,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                question.formattedPaperTag()?.let { paperTag ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.testTag("question_paper_tag_badge_${question.id}")
                    ) {
                        Text(
                            text = paperTag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                question.marks?.let { marks ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TealContainer,
                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onEditMarks() }
                            .testTag("question_marks_badge_${question.id}")
                    ) {
                        Text(
                            text = "$marks ${if (marks == 1) "mark" else "marks"}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                if (hasNoAnswer) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = WarmAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onReplaceAnswerCrop() }
                            .testTag("question_no_answer_chip_${question.id}")
                    ) {
                        Text(
                            text = "No answer",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = WarmAmber,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                question.timeTakenSeconds?.let { seconds ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.testTag("question_last_time_badge_${question.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Last time: ${TimerSettings.formatSecondsMmSs(seconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleRevisit,
                    modifier = Modifier.testTag("revisit_button_${question.id}")
                ) {
                    Icon(
                        imageVector = if (question.isRevisit) Icons.Default.Flag else Icons.Outlined.Flag,
                        contentDescription = if (question.isRevisit) "Remove revisit flag" else "Flag to revisit",
                        tint = if (question.isRevisit) WarmAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = onToggleFavourite,
                    modifier = Modifier.testTag("favourite_button_${question.id}")
                ) {
                    Icon(
                        imageVector = if (question.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (question.isFavourite) "Remove favourite" else "Add to favourites",
                        tint = if (question.isFavourite) DangerRed else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("question_more_options_${question.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        question.timeTakenSeconds?.let { seconds ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Last time: ${TimerSettings.formatSecondsMmSs(seconds)}",
                                        fontWeight = FontWeight.SemiBold,
                                        color = DeepTeal
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Schedule, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenFocusViewer()
                                },
                                modifier = Modifier.testTag("menu_last_time_${question.id}")
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text(if (question.isRevisit) "Remove revisit flag" else "Flag to revisit") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (question.isRevisit) Icons.Default.Flag else Icons.Outlined.Flag,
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
                            text = { Text("Focus Viewer & Timer") },
                            leadingIcon = {
                                Icon(Icons.Default.OpenInFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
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
                                Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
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
                                Icon(Icons.Default.Tune, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditQuestion()
                            },
                            modifier = Modifier.testTag("menu_edit_question_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit marks") },
                            leadingIcon = {
                                Icon(Icons.Default.Score, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditMarks()
                            },
                            modifier = Modifier.testTag("menu_edit_marks_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Replace Question Crop") },
                            leadingIcon = {
                                Icon(Icons.Default.Crop, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onReplaceQuestionCrop()
                            },
                            modifier = Modifier.testTag("menu_replace_question_crop_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text(if (hasNoAnswer) "Add answer" else "Replace Answer Memo") },
                            leadingIcon = {
                                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = WarmAmber)
                            },
                            onClick = {
                                menuExpanded = false
                                onReplaceAnswerCrop()
                            },
                            modifier = Modifier.testTag("menu_replace_answer_crop_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Label") },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditLabel()
                            },
                            modifier = Modifier.testTag("menu_edit_label_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Another Topic") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveTopic()
                            },
                            modifier = Modifier.testTag("menu_move_topic_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Question", color = DangerRed) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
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
        }

        // 3. Full-width solid dark navy "View Answers" button matching reference video
        Button(
            onClick = onToggleExpandAnswer,
            colors = ButtonDefaults.buttonColors(
                containerColor = NavyAnswerButton,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .height(44.dp)
                .testTag("view_answers_button_${question.id}")
        ) {
            Text(
                text = if (isAnswerExpanded) "Hide Answers" else "View Answers",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // 4. Inline Expandable Memo Image directly below "View Answers"
        AnimatedVisibility(
            visible = isAnswerExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(top = 6.dp)
                    .testTag("inline_answer_container_${question.id}")
            ) {
                val aPath = question.answerImagePath
                val aFile = aPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                if (aFile != null && aFile.exists()) {
                    StrandImageDisplay(
                        imageFile = aFile,
                        contentDescription = "Answer for $displayLabel",
                        onClick = { onZoomImage(aFile, "Answer • $displayLabel") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feed_answer_image_${question.id}")
                    )
                } else {
                    val isMissingAnswerFile = !aPath.isNullOrBlank()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isMissingAnswerFile) WarmAmber.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant)
                            .padding(18.dp)
                            .testTag("feed_answer_missing_${question.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (isMissingAnswerFile) {
                            Icon(
                                imageVector = Icons.Default.BrokenImage,
                                contentDescription = "Answer image missing",
                                tint = WarmAmber,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = if (isMissingAnswerFile) {
                                "Image missing • Memo for $displayLabel"
                            } else {
                                "No memo attached for $displayLabel yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isMissingAnswerFile) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isMissingAnswerFile) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onReplaceAnswerCrop,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyAnswerButton),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("attach_inline_answer_${question.id}")
                        ) {
                            Icon(
                                imageVector = if (isMissingAnswerFile) Icons.Default.Crop else Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isMissingAnswerFile) "Replace Memo" else "Attach Memo Crop",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        if (showBottomDivider) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

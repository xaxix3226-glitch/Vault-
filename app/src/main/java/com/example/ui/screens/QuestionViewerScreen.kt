package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Score
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.QuestionCompletionSummary
import com.example.data.repository.QuestionTrimUndoState
import com.example.data.util.AppearanceSettings
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.LocalPaperDisplayMode
import com.example.data.util.LowStorageCheckResult
import com.example.ui.theme.AppIcons
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerCompletionSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.timer.ExamTimerNotificationManager
import com.example.ui.components.DeleteQuestionConfirmDialog
import com.example.ui.components.EditQuestionHubDialog
import com.example.ui.components.EditQuestionLabelAndMarksDialog
import com.example.ui.components.EditQuestionLabelDialog
import com.example.ui.components.EditQuestionMarksDialog
import com.example.ui.components.FloatingExamTimer
import com.example.ui.components.FloatingReferenceSheetPanel
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.MemoMarkDoneFooter
import com.example.ui.components.MoveQuestionTopicDialog
import com.example.ui.components.QuestionDoneChip
import com.example.ui.components.QuestionShareDialog
import com.example.ui.components.ReferenceSheetPickerDialog
import com.example.ui.components.StrandImageDisplay
import com.example.ui.components.TimerResultCardDialog
import com.example.ui.components.TrimSavedQuestionDialog
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun QuestionViewerScreen(
    title: String,
    questions: List<QuestionEntity>,
    topics: List<TopicEntity> = emptyList(),
    initialIndex: Int = 0,
    tappedQuestionId: Long? = null,
    isLoading: Boolean = false,
    timerPreferences: TimerPreferences = TimerPreferences(),
    onQuestionOpened: (QuestionEntity) -> Unit = {},
    onPersistMarksSuggestion: (Int) -> Unit = {},
    onRecordAttempt: (questionId: Long, timeTakenSeconds: Int, targetSeconds: Int?, marks: Int?) -> Unit = { _, _, _, _ -> },
    onUpdateMarks: (id: Long, marks: Int?) -> Unit = { _, _ -> },
    onUpdateLabel: (id: Long, label: String?) -> Unit = { _, _ -> },
    onUpdateLabelAndMarks: (id: Long, label: String?, marks: Int?) -> Unit = { id, label, marks ->
        onUpdateLabel(id, label)
        onUpdateMarks(id, marks)
    },
    onUpdateQuestionDetails: ((id: Long, label: String?, marks: Int?, paperYear: Int?, paperType: String?) -> Unit)? = null,
    onTrimQuestion: (questionId: Long, topFraction: Float, bottomFraction: Float, onResult: (Result<QuestionTrimUndoState>) -> Unit) -> Unit = { _, _, _, onRes ->
        onRes(Result.failure(IllegalStateException("Trim not configured")))
    },
    onUndoTrim: (QuestionTrimUndoState, onResult: (Result<Unit>) -> Unit) -> Unit = { _, _ -> },
    onMoveTopic: (id: Long, newTopicId: Long) -> Unit = { _, _ -> },
    onDeleteQuestion: (QuestionEntity) -> Unit = {},
    onReplaceQuestionCrop: (questionId: Long) -> Unit = {},
    onReplaceAnswerCrop: (questionId: Long) -> Unit = {},
    onBack: () -> Unit,
    onToggleFavourite: (QuestionEntity) -> Unit,
    onToggleRevisit: (QuestionEntity) -> Unit = {},
    completionSummaries: Map<Long, QuestionCompletionSummary> = emptyMap(),
    onMarkQuestionDone: suspend (Long) -> Long = { -1L },
    onUndoMarkQuestionDone: (questionId: Long, completionId: Long) -> Unit = { _, _ -> },
    referenceSheets: List<ReferenceSheetEntity> = emptyList(),
    onUpdateReferenceSheetIndex: (sheetId: Long, newIndex: Int) -> Unit = { _, _ -> },
    onAttachAnswer: (questionId: Long) -> Unit = {},
    onAttachTextAnswer: (questionId: Long) -> Unit = {},
    onEditTextQuestion: (questionId: Long) -> Unit = {},
    onLowStorage: (LowStorageCheckResult) -> Unit = {}
) {
    BackHandler { onBack() }

    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    if (questions.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.42f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            }
            Text(
                text = "No questions to display.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        return
    }

    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val paperMode = LocalPaperDisplayMode.current
    val lowMemoryProfile = remember(context) { DeviceCapabilityUtils.getProfile(context) }

    // Keep the screen awake while a question is open or a timer runs
    DisposableEffect(view) {
        val activity = context.findActivity()
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val resolvedInitialIndex = remember(tappedQuestionId, initialIndex, questions) {
        if (tappedQuestionId != null) {
            val found = questions.indexOfFirst { it.id == tappedQuestionId }
            if (found >= 0) found else initialIndex.coerceIn(0, questions.size - 1)
        } else {
            initialIndex.coerceIn(0, questions.size - 1)
        }
    }

    var currentIndex by rememberSaveable(tappedQuestionId, questions.isNotEmpty()) {
        mutableIntStateOf(resolvedInitialIndex)
    }
    val safeIndex = currentIndex.coerceIn(0, questions.size - 1)
    val currentQuestion = questions[safeIndex]

    // Answer hidden by default on question change
    var showAnswer by rememberSaveable(safeIndex, currentQuestion.id) { mutableStateOf(false) }

    // Scroll state + persisted scroll position per question
    val scrollState = rememberScrollState()
    var hasRestoredScrollForQuestion by remember(currentQuestion.id) { mutableStateOf(false) }
    var preRevealScrollY by remember(currentQuestion.id) { mutableIntStateOf(0) }
    var answerTopY by remember(currentQuestion.id) { mutableIntStateOf(0) }
    var showFloatingBackButton by remember(currentQuestion.id) { mutableStateOf(true) }

    // Restore persisted scroll position when opening/returning to a question
    LaunchedEffect(currentQuestion.id, scrollState.maxValue) {
        if (!hasRestoredScrollForQuestion) {
            val savedY = TimerSettings.getQuestionScrollY(context, currentQuestion.id)
            if (savedY <= 0) {
                hasRestoredScrollForQuestion = true
            } else if (scrollState.maxValue >= savedY || scrollState.maxValue > 0) {
                scrollState.scrollTo(savedY.coerceIn(0, scrollState.maxValue))
                if (scrollState.maxValue >= savedY) {
                    hasRestoredScrollForQuestion = true
                }
            }
        }
    }

    // Track scroll direction for back button fade in/out + persist settled scroll position
    LaunchedEffect(scrollState, currentQuestion.id) {
        var previousY = scrollState.value
        snapshotFlow { scrollState.value to scrollState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (y, scrolling) ->
                if (y <= 24) {
                    showFloatingBackButton = true
                } else if (y > previousY + 10) {
                    showFloatingBackButton = false
                } else if (y < previousY - 8) {
                    showFloatingBackButton = true
                }
                previousY = y
                if (!scrolling && hasRestoredScrollForQuestion) {
                    TimerSettings.setQuestionScrollY(context, currentQuestion.id, y)
                }
            }
    }

    DisposableEffect(currentQuestion.id) {
        onDispose {
            TimerSettings.setQuestionScrollY(context, currentQuestion.id, scrollState.value)
        }
    }

    // Smooth scroll to top of answer when revealed, or back to question when hidden
    var previousShowAnswer by remember(currentQuestion.id) { mutableStateOf(showAnswer) }
    LaunchedEffect(showAnswer, answerTopY) {
        if (showAnswer != previousShowAnswer) {
            previousShowAnswer = showAnswer
            if (showAnswer) {
                preRevealScrollY = scrollState.value
                delay(120L)
                val targetY = (answerTopY - with(density) { 12.dp.roundToPx() })
                    .coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
                if (targetY > 0) {
                    scrollState.animateScrollTo(targetY)
                }
            } else {
                val restoreY = preRevealScrollY.coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
                scrollState.animateScrollTo(restoreY)
            }
        }
    }

    // Full-screen zoom viewer state
    var zoomTarget by remember { mutableStateOf<Pair<File, String>?>(null) }

    // Action dialogs & 3-dot menu
    var menuExpanded by remember { mutableStateOf(false) }
    var showEditHub by remember { mutableStateOf(false) }
    var showTrimDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var editingLabelAndMarks by remember { mutableStateOf(false) }
    var editingMarks by remember { mutableStateOf(false) }
    var editingLabel by remember { mutableStateOf(false) }
    var movingTopic by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var addingAnswerQuestionId by remember { mutableStateOf<Long?>(null) }
    var activeReferenceSheetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showReferenceSheetPicker by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val currentCompletionSummary = completionSummaries[currentQuestion.id] ?: QuestionCompletionSummary()
    val applicableReferenceSheets = remember(referenceSheets, currentQuestion.topicId) {
        referenceSheets.filter { it.matchesTopic(currentQuestion.topicId) && it.getImagePaths().isNotEmpty() }
    }
    val activeReferenceSheet = remember(referenceSheets, activeReferenceSheetId) {
        referenceSheets.firstOrNull { it.id == activeReferenceSheetId && it.getImagePaths().isNotEmpty() }
    }

    LaunchedEffect(currentQuestion.id) {
        onQuestionOpened(currentQuestion)
    }

    // Timer state & completion summary
    var persistedTimer by remember { mutableStateOf(TimerSettings.getPersistedTimer(context)) }
    var timerStartTrigger by rememberSaveable(currentQuestion.id) { mutableIntStateOf(0) }
    var completedTimerSummary by remember { mutableStateOf<TimerCompletionSummary?>(null) }
    // Null -> no dialog; Int >= 0 -> pending switch to index; Int == -1 -> active timer belongs to another question on entry
    var pendingStopTimerTargetIndex by remember { mutableStateOf<Int?>(null) }

    fun updatePersistedTimer(next: PersistedQuestionTimer) {
        persistedTimer = next
        TimerSettings.savePersistedTimer(context, next)
        val timerLabel = questions.firstOrNull { it.id == next.questionId }?.label ?: title
        ExamTimerNotificationManager.syncServiceAndAlarm(context, next, timerLabel)
    }

    fun resetTimerForQuestion(targetQuestion: QuestionEntity) {
        val defaultMarks = targetQuestion.marks
            ?: timerPreferences.lastSuggestedMarks
            ?: TimerSettings.DEFAULT_PICKER_MARKS
        TimerSettings.clearPersistedTimer(context, targetQuestion.id, defaultMarks)
        val cleared = TimerSettings.getPersistedTimer(context)
        persistedTimer = cleared
        ExamTimerNotificationManager.syncServiceAndAlarm(
            context,
            cleared,
            targetQuestion.label ?: title
        )
    }

    fun isTimerActivelyRunning(saved: PersistedQuestionTimer): Boolean {
        return when (saved.status) {
            QuestionTimerStatus.RUNNING -> TimerSettings.computeRemainingMs(saved) > 0L
            QuestionTimerStatus.OVERTIME -> true
            else -> false
        }
    }

    // Reconcile persisted timer on entry / question change
    LaunchedEffect(currentQuestion.id) {
        val saved = TimerSettings.getPersistedTimer(context)
        persistedTimer = saved
        if (saved.questionId != -1L && saved.questionId != currentQuestion.id) {
            if (isTimerActivelyRunning(saved)) {
                pendingStopTimerTargetIndex = -1
            } else {
                resetTimerForQuestion(currentQuestion)
            }
        } else if (saved.questionId == -1L) {
            resetTimerForQuestion(currentQuestion)
        }
    }

    fun requestSwitchToIndex(targetIndex: Int) {
        if (targetIndex !in questions.indices) return
        val saved = TimerSettings.getPersistedTimer(context)
        if (saved.questionId == currentQuestion.id && isTimerActivelyRunning(saved)) {
            pendingStopTimerTargetIndex = targetIndex
        } else {
            resetTimerForQuestion(questions[targetIndex])
            currentIndex = targetIndex
        }
    }

    val isTimerActiveOnThisQuestion = persistedTimer.questionId == currentQuestion.id &&
        persistedTimer.status != QuestionTimerStatus.IDLE

    val sheetBackgroundColor = AppearanceSettings.paperSheetBackground(paperMode)
    // Low-RAM awareness note: adjacent preloading stays disabled when lowMemoryProfile.enablePreloading == false
    val allowPreloading = lowMemoryProfile.enablePreloading

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Main full-screen edge-to-edge scrolling column (under status bar)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .testTag("viewer_scroll_container"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Edge-to-edge Question Strand under the status bar (double-tap toggles 1x <-> 2.5x)
            val qPath = currentQuestion.questionImagePath
            val qFile = qPath?.takeIf { it.isNotBlank() }?.let { File(it) }
            if (qFile != null && qFile.exists()) {
                InlineZoomableStrand(
                    imageFile = qFile,
                    contentDescription = currentQuestion.sourceText?.takeIf { it.isNotBlank() }
                        ?: (currentQuestion.label ?: "Question"),
                    onOpenFullScreen = { zoomTarget = Pair(qFile, currentQuestion.label ?: "Question") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_image_strand")
                )
            } else {
                val isMissingFile = !qPath.isNullOrBlank()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isMissingFile) WarmAmber.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant)
                        .statusBarsPadding()
                        .padding(32.dp)
                        .testTag("viewer_question_missing"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isMissingFile) {
                            Icon(
                                imageVector = Icons.Default.BrokenImage,
                                contentDescription = "Image missing",
                                tint = WarmAmber,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        Text(
                            text = if (isMissingFile) "Image missing" else (currentQuestion.label ?: "Question #${safeIndex + 1}"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isMissingFile) {
                                "${currentQuestion.label ?: "Question #${safeIndex + 1}"} • Database record preserved"
                            } else {
                                "(No question image attached)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { onReplaceQuestionCrop(currentQuestion.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("viewer_replace_missing_question_button")
                        ) {
                            Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Replace Question")
                        }
                    }
                }
            }

            // 2. Centered max-width controls row directly under the question
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .widthIn(max = 640.dp)
                        .testTag("viewer_question_controls_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onToggleFavourite(currentQuestion) },
                        modifier = Modifier.testTag("viewer_toggle_favourite_button")
                    ) {
                        Icon(
                            imageVector = if (currentQuestion.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (currentQuestion.isFavourite) "Remove favourite" else "Add to favourites",
                            tint = if (currentQuestion.isFavourite) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { onToggleRevisit(currentQuestion) },
                        modifier = Modifier.testTag("viewer_toggle_revisit_button")
                    ) {
                        Icon(
                            imageVector = if (currentQuestion.isRevisit) Icons.Default.Flag else Icons.Outlined.Flag,
                            contentDescription = if (currentQuestion.isRevisit) "Remove revisit flag" else "Flag to revisit",
                            tint = if (currentQuestion.isRevisit) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { if (safeIndex > 0) requestSwitchToIndex(safeIndex - 1) },
                        enabled = safeIndex > 0,
                        modifier = Modifier.testTag("viewer_previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Previous question",
                            tint = if (safeIndex > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${safeIndex + 1} of ${questions.size}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("viewer_question_counter")
                        )
                        val metaLine = buildList {
                            currentQuestion.label?.takeIf { it.isNotBlank() }?.let { add(it) }
                            currentQuestion.formattedPaperTag()?.let { add(it) }
                            currentQuestion.marks?.let { add("$it ${if (it == 1) "mark" else "marks"}") }
                            currentQuestion.timeTakenSeconds?.let {
                                add("Last: ${TimerSettings.formatSecondsMmSs(it)}")
                            }
                        }.joinToString(" • ")
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { if (safeIndex < questions.size - 1) requestSwitchToIndex(safeIndex + 1) },
                        enabled = safeIndex < questions.size - 1,
                        modifier = Modifier.testTag("viewer_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Next question",
                            tint = if (safeIndex < questions.size - 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("viewer_more_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (applicableReferenceSheets.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Reference sheets") },
                                    leadingIcon = {
                                        Icon(AppIcons.Functions, contentDescription = null, tint = DeepTeal)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        if (applicableReferenceSheets.size == 1) {
                                            activeReferenceSheetId = applicableReferenceSheets.first().id
                                        } else {
                                            showReferenceSheetPicker = true
                                        }
                                    },
                                    modifier = Modifier.testTag("viewer_menu_reference_sheets")
                                )
                            }
                            currentQuestion.timeTakenSeconds?.let { seconds ->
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
                                    onClick = { menuExpanded = false },
                                    modifier = Modifier.testTag("viewer_menu_last_time")
                                )
                                HorizontalDivider()
                            }
                            DropdownMenuItem(
                                text = { Text("Start timer") },
                                leadingIcon = {
                                    Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    timerStartTrigger += 1
                                },
                                modifier = Modifier.testTag("viewer_menu_start_timer")
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = {
                                    Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                },
                                onClick = {
                                    menuExpanded = false
                                    showShareDialog = true
                                },
                                modifier = Modifier.testTag("viewer_menu_share")
                            )
                            DropdownMenuItem(
                                text = { Text(if (currentQuestion.isRevisit) "Remove revisit flag" else "Flag to revisit") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (currentQuestion.isRevisit) Icons.Default.Flag else Icons.Outlined.Flag,
                                        contentDescription = null,
                                        tint = WarmAmber
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleRevisit(currentQuestion)
                                },
                                modifier = Modifier.testTag("viewer_menu_toggle_revisit")
                            )
                            DropdownMenuItem(
                                text = { Text("Edit question") },
                                leadingIcon = {
                                    Icon(Icons.Default.Tune, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    showEditHub = true
                                },
                                modifier = Modifier.testTag("viewer_menu_edit_question")
                            )
                            DropdownMenuItem(
                                text = { Text("Edit marks") },
                                leadingIcon = {
                                    Icon(Icons.Default.Score, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    editingMarks = true
                                },
                                modifier = Modifier.testTag("viewer_menu_edit_marks")
                            )
                            if (currentQuestion.isTextQuestion()) {
                                val textCopyPayload = buildString {
                                    append(currentQuestion.sourceText.orEmpty().trim())
                                    currentQuestion.answerSourceText?.takeIf { it.isNotBlank() }?.let { ans ->
                                        if (isNotEmpty()) append("\n\nAnswer:\n")
                                        append(ans.trim())
                                    }
                                }
                                if (textCopyPayload.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("Copy text") },
                                        leadingIcon = {
                                            Icon(AppIcons.Copy, contentDescription = null, tint = DeepTeal)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText("Question", textCopyPayload))
                                            Toast.makeText(context, "Text copied", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.testTag("viewer_menu_copy_text")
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
                                            com.example.data.util.QuestionShareManager
                                                .buildRawImageShareIntent(context, qFile.absolutePath, "Share question image")
                                                .onSuccess { intent ->
                                                    runCatching { context.startActivity(intent) }.onFailure {
                                                        Toast.makeText(context, "No app available to share image.", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                                .onFailure { err ->
                                                    Toast.makeText(context, err.localizedMessage ?: "Unable to share image.", Toast.LENGTH_SHORT).show()
                                                }
                                        },
                                        modifier = Modifier.testTag("viewer_menu_share_image")
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Edit text") },
                                    leadingIcon = {
                                        Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onEditTextQuestion(currentQuestion.id)
                                    },
                                    modifier = Modifier.testTag("viewer_menu_edit_text")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Edit label") },
                                leadingIcon = {
                                    Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    editingLabel = true
                                },
                                modifier = Modifier.testTag("viewer_menu_edit_label")
                            )
                            DropdownMenuItem(
                                text = { Text("Replace question crop") },
                                leadingIcon = {
                                    Icon(Icons.Default.Crop, contentDescription = null, tint = DeepTeal)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onReplaceQuestionCrop(currentQuestion.id)
                                },
                                modifier = Modifier.testTag("viewer_menu_replace_question")
                            )
                            val hasNoAnswer = currentQuestion.answerImagePath.isNullOrBlank()
                            DropdownMenuItem(
                                text = { Text(if (hasNoAnswer) "Add answer" else "Replace answer memo") },
                                leadingIcon = {
                                    Icon(Icons.Default.Lightbulb, contentDescription = null, tint = WarmAmber)
                                },
                                onClick = {
                                    menuExpanded = false
                                    if (hasNoAnswer) {
                                        addingAnswerQuestionId = currentQuestion.id
                                    } else {
                                        onReplaceAnswerCrop(currentQuestion.id)
                                    }
                                },
                                modifier = Modifier.testTag("viewer_menu_replace_answer")
                            )
                            if (topics.size > 1) {
                                DropdownMenuItem(
                                    text = { Text("Move to another topic") },
                                    leadingIcon = {
                                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = DeepTeal)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        movingTopic = true
                                    },
                                    modifier = Modifier.testTag("viewer_menu_move_topic")
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Delete question", color = DangerRed) },
                                leadingIcon = {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
                                },
                                onClick = {
                                    menuExpanded = false
                                    confirmingDelete = true
                                },
                                modifier = Modifier.testTag("viewer_menu_delete_question")
                            )
                        }
                    }
                }
            }

            // 3. Taller and wider centered "View Answers / Hide Answers" button (>= 64dp height, 16dp side margins, bold 18sp, eye icon)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = {
                        showAnswer = !showAnswer
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (showAnswer) MaterialTheme.colorScheme.surfaceVariant else DeepTeal,
                        contentColor = if (showAnswer) MaterialTheme.colorScheme.onSurfaceVariant else Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .testTag("toggle_answer_button")
                ) {
                    Icon(
                        imageVector = if (showAnswer) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (showAnswer) "Hide Answers" else "View Answers",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Anchor for smooth scrolling to top of answer when revealed
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .onGloballyPositioned { coords ->
                        answerTopY = coords.positionInParent().y.roundToInt()
                    }
            )
            AnimatedVisibility(
                visible = showAnswer,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(sheetBackgroundColor)
                        .testTag("answer_strand_container")
                ) {
                    HorizontalDivider(thickness = 2.dp, color = WarmAmber.copy(alpha = 0.6f))
                    val aPath = currentQuestion.answerImagePath
                    val aFile = aPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                    if (aFile != null && aFile.exists()) {
                        InlineZoomableStrand(
                            imageFile = aFile,
                            contentDescription = currentQuestion.answerSourceText?.takeIf { it.isNotBlank() }
                                ?: "Answer & Solution",
                            onOpenFullScreen = { zoomTarget = Pair(aFile, "Answer • ${currentQuestion.label ?: ""}") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("answer_image_strand")
                        )
                    } else {
                        val isMissingAnswerFile = !aPath.isNullOrBlank()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isMissingAnswerFile) WarmAmber.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant)
                                .padding(24.dp)
                                .testTag("viewer_answer_missing"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (isMissingAnswerFile) Icons.Default.BrokenImage else Icons.Default.Lightbulb,
                                contentDescription = if (isMissingAnswerFile) "Image missing" else null,
                                tint = WarmAmber,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (isMissingAnswerFile) "Image missing" else "No answer yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isMissingAnswerFile) {
                                    "Memo file for ${currentQuestion.label ?: "this question"} is missing on disk. Database record preserved."
                                } else {
                                    "This question was saved without an answer memo. Select answer pages now to attach it."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = {
                                    if (isMissingAnswerFile) {
                                        onReplaceAnswerCrop(currentQuestion.id)
                                    } else {
                                        addingAnswerQuestionId = currentQuestion.id
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("attach_answer_button")
                            ) {
                                Icon(
                                    imageVector = if (isMissingAnswerFile) Icons.Default.Crop else Icons.Default.Add,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isMissingAnswerFile) "Replace Memo" else "Attach Answer")
                            }
                        }
                    }

                    MemoMarkDoneFooter(
                        questionId = currentQuestion.id,
                        summary = currentCompletionSummary,
                        onMarkDoneClick = {
                            val targetQId = currentQuestion.id
                            scope.launch {
                                val newCompletionId = onMarkQuestionDone(targetQId)
                                if (newCompletionId > 0L) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val action = snackbarHostState.showSnackbar(
                                        message = "Marked as done",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (action == SnackbarResult.ActionPerformed) {
                                        onUndoMarkQuestionDone(targetQId, newCompletionId)
                                    }
                                }
                            }
                        },
                        buttonTestTag = "viewer_mark_done_button"
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        // Tap-top reveal zone when the floating back button has faded out on scroll down
        if (!showFloatingBackButton) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(84.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showFloatingBackButton = true }
                    .testTag("viewer_top_tap_reveal")
            )
        }

        // Small semi-transparent round back button at top-left
        AnimatedVisibility(
            visible = showFloatingBackButton,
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
                        .size(44.dp)
                        .testTag("viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
            }
        }

        // Green "Done" chip at the top of the question card when valid marks exist
        if (currentCompletionSummary.validCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp)
            ) {
                QuestionDoneChip(
                    summary = currentCompletionSummary,
                    modifier = Modifier.testTag("viewer_done_chip")
                )
            }
        }

        // Floating Exam Timer overlaid above scrolling content (always visible once started)
        if (timerPreferences.showTimerOnQuestions || isTimerActiveOnThisQuestion) {
            FloatingExamTimer(
                questionId = currentQuestion.id,
                questionLabel = currentQuestion.label ?: title,
                questionMarks = currentQuestion.marks,
                timerPrefs = timerPreferences,
                persistedState = persistedTimer,
                externalStartTrigger = timerStartTrigger,
                onPersistedStateChange = { updated -> updatePersistedTimer(updated) },
                onPersistMarksSuggestion = onPersistMarksSuggestion,
                onCompleteTimer = { summary ->
                    onRecordAttempt(
                        currentQuestion.id,
                        summary.elapsedSeconds,
                        summary.targetSeconds,
                        summary.marks
                    )
                    completedTimerSummary = summary
                }
            )
        }

        // Non-modal movable & zoomable Reference Sheet Panel (stays open when stepping between questions)
        if (activeReferenceSheet != null) {
            FloatingReferenceSheetPanel(
                sheet = activeReferenceSheet,
                onClose = { activeReferenceSheetId = null },
                onPageChanged = onUpdateReferenceSheetIndex
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        )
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

    // Completion Result Card ("Finished in 21:10 of 38:24" + spare/overtime badge)
    completedTimerSummary?.let { summary ->
        TimerResultCardDialog(
            summary = summary,
            onDismiss = { completedTimerSummary = null }
        )
    }

    // 3-Option Confirmation Dialog when switching questions while timer runs
    val switchTarget = pendingStopTimerTargetIndex
    if (switchTarget != null) {
        AlertDialog(
            onDismissRequest = {
                pendingStopTimerTargetIndex = null
                if (switchTarget == -1) onBack()
            },
            icon = { Icon(Icons.Default.Schedule, contentDescription = null, tint = DeepTeal) },
            title = { Text("Stop the timer for this question?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "A timer is currently running. Save this attempt as Done, Discard it, or Keep running.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            val activeTimer = TimerSettings.getPersistedTimer(context)
                            val summary = TimerSettings.computeCompletionSummary(activeTimer)
                            if (activeTimer.questionId > 0L) {
                                onRecordAttempt(
                                    activeTimer.questionId,
                                    summary.elapsedSeconds,
                                    summary.targetSeconds,
                                    summary.marks
                                )
                            }
                            pendingStopTimerTargetIndex = null
                            if (switchTarget >= 0 && switchTarget in questions.indices) {
                                resetTimerForQuestion(questions[switchTarget])
                                currentIndex = switchTarget
                            } else {
                                resetTimerForQuestion(currentQuestion)
                            }
                            completedTimerSummary = summary
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("timer_switch_done_button")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            pendingStopTimerTargetIndex = null
                            if (switchTarget >= 0 && switchTarget in questions.indices) {
                                resetTimerForQuestion(questions[switchTarget])
                                currentIndex = switchTarget
                            } else {
                                resetTimerForQuestion(currentQuestion)
                            }
                        },
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("timer_switch_discard_button")
                    ) {
                        Text("Discard", color = DangerRed, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = {
                            pendingStopTimerTargetIndex = null
                            if (switchTarget == -1) onBack()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("keep_running_timer_button")
                    ) {
                        Text("Keep running", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            confirmButton = {},
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (editingMarks) {
        EditQuestionMarksDialog(
            initialMarks = currentQuestion.marks,
            suggestedMarks = timerPreferences.lastSuggestedMarks,
            onDismiss = { editingMarks = false },
            onConfirm = { newMarks ->
                onUpdateMarks(currentQuestion.id, newMarks)
                editingMarks = false
            }
        )
    }

    if (editingLabel) {
        EditQuestionLabelDialog(
            initialLabel = currentQuestion.label,
            onDismiss = { editingLabel = false },
            onConfirm = { newLabel ->
                onUpdateLabel(currentQuestion.id, newLabel)
                editingLabel = false
            }
        )
    }

    if (movingTopic && topics.isNotEmpty()) {
        MoveQuestionTopicDialog(
            topics = topics,
            currentTopicId = currentQuestion.topicId,
            onDismiss = { movingTopic = false },
            onConfirm = { newTopicId ->
                onMoveTopic(currentQuestion.id, newTopicId)
                movingTopic = false
            }
        )
    }

    if (confirmingDelete) {
        DeleteQuestionConfirmDialog(
            question = currentQuestion,
            onDismiss = { confirmingDelete = false },
            onConfirm = {
                confirmingDelete = false
                onDeleteQuestion(currentQuestion)
            }
        )
    }

    // Full-screen zoom viewer
    val activeZoom = zoomTarget
    if (activeZoom != null) {
        FullScreenZoomViewer(
            imageFile = activeZoom.first,
            contentDescription = activeZoom.second,
            onDismiss = { zoomTarget = null }
        )
    }

    if (showEditHub) {
        val qPath = currentQuestion.questionImagePath
        val hasQ = !qPath.isNullOrBlank() && File(qPath).exists()
        val hasA = !currentQuestion.answerImagePath.isNullOrBlank()
        EditQuestionHubDialog(
            questionLabel = currentQuestion.label ?: "Question #${safeIndex + 1}",
            hasQuestionImage = hasQ,
            hasAnswerImage = hasA,
            hasTextSource = currentQuestion.isTextQuestion(),
            onDismiss = { showEditHub = false },
            onEditText = { onEditTextQuestion(currentQuestion.id) },
            onTrim = { showTrimDialog = true },
            onReplaceQuestion = { onReplaceQuestionCrop(currentQuestion.id) },
            onReplaceAnswer = {
                if (hasA) onReplaceAnswerCrop(currentQuestion.id)
                else addingAnswerQuestionId = currentQuestion.id
            },
            onEditLabelAndMarks = { editingLabelAndMarks = true }
        )
    }

    addingAnswerQuestionId?.let { targetQId ->
        com.example.ui.components.AddAnswerMethodDialog(
            onDismiss = { addingAnswerQuestionId = null },
            onImportPages = { onAttachAnswer(targetQId) },
            onTypeOrPasteAnswer = { onAttachTextAnswer(targetQId) }
        )
    }

    if (editingLabelAndMarks) {
        EditQuestionLabelAndMarksDialog(
            initialLabel = currentQuestion.label,
            initialMarks = currentQuestion.marks,
            suggestedMarks = timerPreferences.lastSuggestedMarks,
            initialPaperYear = currentQuestion.paperYear,
            initialPaperType = currentQuestion.paperType,
            onDismiss = { editingLabelAndMarks = false },
            onConfirmWithTags = onUpdateQuestionDetails?.let { fn ->
                { newLabel, newMarks, newYear, newPaperType ->
                    fn(currentQuestion.id, newLabel, newMarks, newYear, newPaperType)
                    editingLabelAndMarks = false
                }
            },
            onConfirm = { newLabel, newMarks ->
                onUpdateLabelAndMarks(currentQuestion.id, newLabel, newMarks)
                editingLabelAndMarks = false
            }
        )
    }

    if (showTrimDialog) {
        val qFile = currentQuestion.questionImagePath?.let { File(it) }?.takeIf { it.exists() }
        if (qFile != null) {
            TrimSavedQuestionDialog(
                questionFile = qFile,
                questionLabel = currentQuestion.label ?: "Question #${safeIndex + 1}",
                onDismiss = { showTrimDialog = false },
                onApplyTrim = { topFrac, bottomFrac ->
                    showTrimDialog = false
                    onTrimQuestion(currentQuestion.id, topFrac, bottomFrac) { res ->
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
            showTrimDialog = false
        }
    }

    if (showShareDialog) {
        QuestionShareDialog(
            question = currentQuestion,
            onLowStorage = onLowStorage,
            onDismiss = { showShareDialog = false }
        )
    }

    // Read allowPreloading to confirm low-RAM device profile is active without background prefetching
    if (allowPreloading && safeIndex + 1 in questions.indices) {
        // Preloading disabled automatically on low-RAM devices via DeviceCapabilityUtils
    }
}

@Composable
private fun InlineZoomableStrand(
    imageFile: File,
    contentDescription: String,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val paperMode = LocalPaperDisplayMode.current
    var scale by remember(imageFile.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(imageFile.absolutePath) { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { size = it }
            .then(
                if (scale > 1.05f) {
                    Modifier.pointerInput(scale, size) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val maxX = ((size.width * (scale - 1f)) / 2f).coerceAtLeast(0f)
                            val maxY = ((size.height * (scale - 1f)) / 2f).coerceAtLeast(0f)
                            offset = Offset(
                                x = (offset.x + dragAmount.x).coerceIn(-maxX, maxX),
                                y = (offset.y + dragAmount.y).coerceIn(-maxY, maxY)
                            )
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        StrandImageDisplay(
            imageFile = imageFile,
            contentDescription = contentDescription,
            onClick = {
                if (scale > 1.05f) {
                    scale = 1f
                    offset = Offset.Zero
                } else {
                    onOpenFullScreen()
                }
            },
            onDoubleClick = {
                if (scale > 1.2f) {
                    scale = 1f
                    offset = Offset.Zero
                } else {
                    scale = 2.5f
                    offset = Offset.Zero
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

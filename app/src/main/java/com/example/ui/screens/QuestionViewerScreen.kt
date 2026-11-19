package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.components.FloatingExamTimer
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.StrandImageDisplay
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.WarmAmber
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionViewerScreen(
    title: String,
    questions: List<QuestionEntity>,
    initialIndex: Int = 0,
    tappedQuestionId: Long? = null,
    isLoading: Boolean = false,
    timerPreferences: TimerPreferences = TimerPreferences(),
    onPersistMarksSuggestion: (Int) -> Unit = {},
    onBack: () -> Unit,
    onToggleFavourite: (QuestionEntity) -> Unit,
    onAttachAnswer: (questionId: Long) -> Unit = {}
) {
    BackHandler { onBack() }

    if (isLoading) {
        Scaffold(
            containerColor = OffWhiteBackground,
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = DeepTeal)
            }
        }
        return
    }

    if (questions.isEmpty()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No questions to display.")
            }
        }
        return
    }

    val context = LocalContext.current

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

    // Answer is hidden by default every time question changes
    var showAnswer by rememberSaveable(safeIndex, currentQuestion.id) { mutableStateOf(false) }

    // Full-screen zoom viewer state (null when closed -> resets zoom automatically)
    var zoomTarget by remember { mutableStateOf<Pair<File, String>?>(null) }

    // Wall-clock persisted floating timer state
    var persistedTimer by remember { mutableStateOf(TimerSettings.getPersistedTimer(context)) }
    // Null -> no dialog; Int >= 0 -> pending switch to index; Int == -1 -> switching onto new question upon entry
    var pendingStopTimerTargetIndex by remember { mutableStateOf<Int?>(null) }

    fun updatePersistedTimer(next: PersistedQuestionTimer) {
        persistedTimer = next
        TimerSettings.savePersistedTimer(context, next)
    }

    fun resetTimerForQuestion(targetQuestion: QuestionEntity) {
        val defaultMarks = targetQuestion.marks
            ?: timerPreferences.lastSuggestedMarks
            ?: TimerSettings.DEFAULT_PICKER_MARKS
        TimerSettings.clearPersistedTimer(context, targetQuestion.id, defaultMarks)
        persistedTimer = TimerSettings.getPersistedTimer(context)
    }

    // Reconcile persisted timer on entry / question change
    LaunchedEffect(currentQuestion.id) {
        val saved = TimerSettings.getPersistedTimer(context)
        persistedTimer = saved
        if (saved.questionId != -1L && saved.questionId != currentQuestion.id) {
            val isAnotherRunning = saved.status == QuestionTimerStatus.RUNNING &&
                TimerSettings.computeRemainingMs(saved) > 0L
            if (isAnotherRunning) {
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
        val isRunningForCurrent = saved.questionId == currentQuestion.id &&
            saved.status == QuestionTimerStatus.RUNNING &&
            TimerSettings.computeRemainingMs(saved) > 0L
        if (isRunningForCurrent) {
            pendingStopTimerTargetIndex = targetIndex
        } else {
            resetTimerForQuestion(questions[targetIndex])
            currentIndex = targetIndex
        }
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = currentQuestion.label ?: "Question ${safeIndex + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val marksSuffix = currentQuestion.marks?.let {
                            " • $it ${if (it == 1) "mark" else "marks"}"
                        } ?: ""
                        Text(
                            text = "${safeIndex + 1} of ${questions.size}$marksSuffix",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("viewer_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onToggleFavourite(currentQuestion) },
                        modifier = Modifier.testTag("viewer_toggle_favourite_button")
                    ) {
                        Icon(
                            imageVector = if (currentQuestion.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favourite",
                            tint = if (currentQuestion.isFavourite) DangerRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("viewer_top_bar")
            )
        },
        bottomBar = {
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
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            if (safeIndex > 0) requestSwitchToIndex(safeIndex - 1)
                        },
                        enabled = safeIndex > 0,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("viewer_previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Previous")
                    }

                    Box(
                        modifier = Modifier
                            .weight(0.75f)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "${safeIndex + 1} / ${questions.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (safeIndex < questions.size - 1) requestSwitchToIndex(safeIndex + 1)
                        },
                        enabled = safeIndex < questions.size - 1,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("viewer_next_button")
                    ) {
                        Text("Next")
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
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
                .background(Color.White)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .testTag("viewer_scroll_container")
            ) {
                // 1. Edge-to-edge full-width Question strand
                val qFile = currentQuestion.questionImagePath?.let { File(it) }
                if (qFile != null && qFile.exists()) {
                    StrandImageDisplay(
                        imageFile = qFile,
                        contentDescription = currentQuestion.label ?: "Question",
                        onClick = { zoomTarget = Pair(qFile, currentQuestion.label ?: "Question") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("question_image_strand")
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OffWhiteBackground)
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = currentQuestion.label ?: "Question #${safeIndex + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "(No question image attached)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 2. "Show Answers" / "Hide Answers" button directly below the question strand
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OffWhiteBackground)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Button(
                        onClick = { showAnswer = !showAnswer },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showAnswer) MaterialTheme.colorScheme.surfaceVariant else WarmAmber,
                            contentColor = if (showAnswer) MaterialTheme.colorScheme.onSurfaceVariant else Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("toggle_answer_button")
                    ) {
                        Icon(
                            imageVector = if (showAnswer) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (showAnswer) "Hide Answers" else "Show Answers",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // 3. Edge-to-edge Answer strand directly below in the same scroll
                AnimatedVisibility(
                    visible = showAnswer,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .testTag("answer_strand_container")
                    ) {
                        HorizontalDivider(thickness = 2.dp, color = WarmAmber.copy(alpha = 0.6f))
                        val aFile = currentQuestion.answerImagePath?.let { File(it) }
                        if (aFile != null && aFile.exists()) {
                            StrandImageDisplay(
                                imageFile = aFile,
                                contentDescription = "Answer & Solution",
                                onClick = { zoomTarget = Pair(aFile, "Answer • ${currentQuestion.label ?: ""}") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("answer_image_strand")
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(OffWhiteBackground)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    tint = WarmAmber,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "No answer yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "This question was saved without an answer memo. Select answer pages now to attach it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { onAttachAnswer(currentQuestion.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = WarmAmber),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("attach_answer_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Attach Answer")
                                }
                            }
                        }
                    }
                }
            }

            // Floating Exam Timer overlaid above the scrolling question image
            if (timerPreferences.showTimerOnQuestions) {
                FloatingExamTimer(
                    questionId = currentQuestion.id,
                    questionMarks = currentQuestion.marks,
                    timerPrefs = timerPreferences,
                    persistedState = persistedTimer,
                    onPersistedStateChange = { updated -> updatePersistedTimer(updated) },
                    onPersistMarksSuggestion = onPersistMarksSuggestion
                )
            }
        }
    }

    // Confirmation dialog when switching away while a timer is running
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
                Text(
                    text = "A countdown timer is currently running. Switching questions will stop it and reset the timer.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingStopTimerTargetIndex = null
                        if (switchTarget >= 0 && switchTarget in questions.indices) {
                            resetTimerForQuestion(questions[switchTarget])
                            currentIndex = switchTarget
                        } else {
                            resetTimerForQuestion(currentQuestion)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_stop_timer_button")
                ) {
                    Text("Stop Timer")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        pendingStopTimerTargetIndex = null
                        if (switchTarget == -1) onBack()
                    },
                    modifier = Modifier.testTag("keep_running_timer_button")
                ) {
                    Text("Keep Running")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Full-screen zoom viewer (black background, pinch, double-tap, pan, swipe-down/close)
    val activeZoom = zoomTarget
    if (activeZoom != null) {
        FullScreenZoomViewer(
            imageFile = activeZoom.first,
            contentDescription = activeZoom.second,
            onDismiss = { zoomTarget = null }
        )
    }
}

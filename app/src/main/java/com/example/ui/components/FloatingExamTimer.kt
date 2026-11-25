package com.example.ui.components

import android.Manifest
import android.content.Context
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerColorBand
import com.example.data.util.TimerCompletionSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.timer.ExamTimerNotificationManager
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmberDark
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val SuccessGreen = Color(0xFF059669)
private val SuccessGreenBg = Color(0xFFDCFCE7)
private val AmberOverBg = Color(0xFFFEF3C7)

/**
 * Floating draggable exam timer pill + expandable control card for QuestionViewerScreen.
 * Supports countdown, overtime ("Keep going"), early completion ("Done") with result summary,
 * and wall-clock persistence across lock screen, leaving/returning, rotation, and process death.
 */
@Composable
fun FloatingExamTimer(
    questionId: Long,
    questionMarks: Int?,
    questionLabel: String = "Question",
    timerPrefs: TimerPreferences,
    persistedState: PersistedQuestionTimer,
    externalStartTrigger: Int = 0,
    onPersistedStateChange: (PersistedQuestionTimer) -> Unit,
    onPersistMarksSuggestion: (Int) -> Unit,
    onCompleteTimer: (TimerCompletionSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isExpanded by rememberSaveable(questionId) { mutableStateOf(false) }
    var lastHandledStartTrigger by rememberSaveable(questionId) { mutableIntStateOf(externalStartTrigger) }
    var completionAutoExpanded by rememberSaveable(questionId, persistedState.endEpochMs) { mutableStateOf(false) }

    var hasNotifPermission by remember {
        mutableStateOf(ExamTimerNotificationManager.hasNotificationPermission(context))
    }
    var hasAskedNotifPermission by remember {
        mutableStateOf(TimerSettings.hasRequestedNotificationPermission(context))
    }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    val initialMarks = remember(questionId, questionMarks, persistedState.questionId) {
        when {
            persistedState.questionId == questionId -> persistedState.marks
            questionMarks != null -> questionMarks.coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
            else -> (timerPrefs.lastSuggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS)
                .coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
        }
    }
    var selectedMarks by rememberSaveable(questionId) { mutableIntStateOf(initialMarks) }

    LaunchedEffect(questionId, questionMarks, persistedState.status) {
        if (persistedState.questionId == questionId) {
            selectedMarks = persistedState.marks
        } else if (questionMarks != null) {
            selectedMarks = questionMarks.coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
        }
    }

    val effectiveState = if (persistedState.questionId == questionId) {
        persistedState
    } else {
        PersistedQuestionTimer(
            questionId = questionId,
            marks = selectedMarks,
            status = QuestionTimerStatus.IDLE
        )
    }

    val calculatedTotalMs = remember(selectedMarks, timerPrefs.minutesPerMarkTenths) {
        TimerSettings.calculateTotalDurationMs(selectedMarks, timerPrefs.minutesPerMarkTenths)
    }

    fun maybeAskNotificationPermissionFirstTime() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotifPermission &&
            !hasAskedNotifPermission
        ) {
            hasAskedNotifPermission = true
            TimerSettings.setNotificationPermissionRequested(context, true)
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun startNewTimer(marksToUse: Int) {
        maybeAskNotificationPermissionFirstTime()
        val totalMs = TimerSettings.calculateTotalDurationMs(marksToUse, timerPrefs.minutesPerMarkTenths)
        val now = System.currentTimeMillis()
        onPersistMarksSuggestion(marksToUse)
        onPersistedStateChange(
            PersistedQuestionTimer(
                questionId = questionId,
                marks = marksToUse,
                totalDurationMs = totalMs,
                endEpochMs = now + totalMs,
                pausedRemainingMs = totalMs,
                status = QuestionTimerStatus.RUNNING,
                completionAlerted = false,
                isOvertime = false
            )
        )
        isExpanded = false
    }

    // Handle external "Start timer" trigger from the 3-dot menu
    LaunchedEffect(externalStartTrigger) {
        if (externalStartTrigger > lastHandledStartTrigger) {
            lastHandledStartTrigger = externalStartTrigger
            if (effectiveState.status == QuestionTimerStatus.IDLE) {
                if (questionMarks != null) {
                    startNewTimer(questionMarks.coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS))
                } else {
                    isExpanded = true
                }
            } else {
                isExpanded = true
            }
        }
    }

    var remainingMs by remember(effectiveState, calculatedTotalMs) {
        mutableLongStateOf(
            if (effectiveState.status == QuestionTimerStatus.IDLE) {
                calculatedTotalMs
            } else {
                TimerSettings.computeRemainingMs(effectiveState)
            }
        )
    }

    var overtimeMs by remember(effectiveState) {
        mutableLongStateOf(TimerSettings.computeOvertimeMs(effectiveState))
    }

    val pulseScale = remember { Animatable(1f) }

    fun triggerTimeUpFeedback() {
        if (timerPrefs.vibrationEnabled) {
            triggerGentleVibration(context)
        }
        if (timerPrefs.soundEnabled) {
            triggerGentleSound(context)
        }
    }

    fun finishEarlyOrAfterOvertime() {
        val summary = TimerSettings.computeCompletionSummary(effectiveState)
        isExpanded = false
        onPersistedStateChange(
            PersistedQuestionTimer(
                questionId = questionId,
                marks = selectedMarks,
                totalDurationMs = 0L,
                endEpochMs = 0L,
                pausedRemainingMs = 0L,
                status = QuestionTimerStatus.IDLE,
                completionAlerted = false,
                isOvertime = false
            )
        )
        onCompleteTimer(summary)
    }

    // Reconcile immediately when resuming from screen lock or background
    DisposableEffect(lifecycleOwner, effectiveState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = ExamTimerNotificationManager.hasNotificationPermission(context)
                if (effectiveState.status == QuestionTimerStatus.RUNNING) {
                    val rem = TimerSettings.computeRemainingMs(effectiveState)
                    remainingMs = rem
                    if (rem <= 0L) {
                        val finished = effectiveState.copy(
                            status = QuestionTimerStatus.FINISHED,
                            pausedRemainingMs = 0L,
                            completionAlerted = true
                        )
                        if (!effectiveState.completionAlerted) {
                            triggerTimeUpFeedback()
                        }
                        onPersistedStateChange(finished)
                    }
                } else if (effectiveState.status == QuestionTimerStatus.OVERTIME) {
                    overtimeMs = TimerSettings.computeOvertimeMs(effectiveState)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live countdown / overtime ticker while running
    LaunchedEffect(
        effectiveState.status,
        effectiveState.endEpochMs,
        effectiveState.questionId,
        effectiveState.isOvertime
    ) {
        when (effectiveState.status) {
            QuestionTimerStatus.RUNNING -> {
                while (true) {
                    val rem = TimerSettings.computeRemainingMs(effectiveState)
                    remainingMs = rem
                    if (rem <= 0L) {
                        if (!effectiveState.completionAlerted) {
                            triggerTimeUpFeedback()
                        }
                        val finished = effectiveState.copy(
                            status = QuestionTimerStatus.FINISHED,
                            pausedRemainingMs = 0L,
                            completionAlerted = true
                        )
                        onPersistedStateChange(finished)
                        break
                    }
                    delay(200L)
                }
            }
            QuestionTimerStatus.OVERTIME -> {
                while (true) {
                    overtimeMs = TimerSettings.computeOvertimeMs(effectiveState)
                    remainingMs = 0L
                    delay(200L)
                }
            }
            QuestionTimerStatus.IDLE -> {
                remainingMs = calculatedTotalMs
                overtimeMs = 0L
            }
            QuestionTimerStatus.PAUSED, QuestionTimerStatus.FINISHED -> {
                remainingMs = TimerSettings.computeRemainingMs(effectiveState)
                overtimeMs = TimerSettings.computeOvertimeMs(effectiveState)
            }
        }
    }

    // Pulse once and present "Keep going" or "Done" when time expires
    LaunchedEffect(effectiveState.status, effectiveState.completionAlerted) {
        if (effectiveState.status == QuestionTimerStatus.FINISHED) {
            if (!completionAutoExpanded) {
                completionAutoExpanded = true
                isExpanded = true
            }
            pulseScale.snapTo(1f)
            pulseScale.animateTo(1.24f, animationSpec = tween(220))
            pulseScale.animateTo(1f, animationSpec = tween(260))
        }
    }

    val activeTotalMs = if (effectiveState.totalDurationMs > 0L && effectiveState.status != QuestionTimerStatus.IDLE) {
        effectiveState.totalDurationMs
    } else {
        calculatedTotalMs
    }
    val colorBand = TimerSettings.timerColorBand(remainingMs, activeTotalMs)
    val pillColor = when {
        effectiveState.status == QuestionTimerStatus.IDLE -> Color(0xFF1E293B)
        effectiveState.status == QuestionTimerStatus.OVERTIME ||
            effectiveState.status == QuestionTimerStatus.FINISHED ||
            (effectiveState.status == QuestionTimerStatus.PAUSED && effectiveState.isOvertime) -> DangerRed
        colorBand == TimerColorBand.RED -> DangerRed
        colorBand == TimerColorBand.AMBER -> WarmAmberDark
        else -> DeepTeal
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val parentWidthPx = with(density) { maxWidth.toPx() }
        val parentHeightPx = with(density) { maxHeight.toPx() }
        val edgeMarginPx = with(density) { 10.dp.toPx() }

        var pillWidthPx by remember { mutableIntStateOf(with(density) { 48.dp.roundToPx() }) }
        var pillHeightPx by remember { mutableIntStateOf(with(density) { 44.dp.roundToPx() }) }

        var dockedOnRight by rememberSaveable { mutableStateOf(timerPrefs.pillOnRightEdge) }
        var yFraction by rememberSaveable { mutableFloatStateOf(timerPrefs.pillYFraction) }
        var isDragging by remember { mutableStateOf(false) }
        var dragX by remember { mutableFloatStateOf(0f) }
        var dragY by remember { mutableFloatStateOf(0f) }

        val minY = edgeMarginPx
        val maxY = (parentHeightPx - pillHeightPx - edgeMarginPx).coerceAtLeast(minY)
        val restingX = if (dockedOnRight) {
            (parentWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        } else {
            edgeMarginPx
        }
        val restingY = (minY + (maxY - minY) * yFraction).coerceIn(minY, maxY)

        val animatedX by animateFloatAsState(
            targetValue = if (isDragging) dragX else restingX,
            animationSpec = tween(durationMillis = if (isDragging) 0 else 200),
            label = "pillX"
        )
        val animatedY by animateFloatAsState(
            targetValue = if (isDragging) dragY else restingY,
            animationSpec = tween(durationMillis = if (isDragging) 0 else 200),
            label = "pillY"
        )

        // Expanded card overlay
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { isExpanded = false }
                    .testTag("timer_expanded_scrim"),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .padding(20.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { /* consume clicks inside card */ }
                        .testTag("timer_expanded_card"),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = pillColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Exam Timer",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = { isExpanded = false },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("timer_collapse_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Minimize timer")
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            hasAskedNotifPermission &&
                            !hasNotifPermission
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("timer_notif_denied_hint")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Notifications are off, so background alerts won't appear. Your timer still works inside StudyVault.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(
                                        onClick = { openAppPermissionSettings(context) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("timer_open_settings_button")
                                    ) {
                                        Text("Open settings", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        when (effectiveState.status) {
                            QuestionTimerStatus.IDLE -> {
                                if (questionMarks != null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = TealContainer.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Question marks",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "$selectedMarks ${if (selectedMarks == 1) "mark" else "marks"}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = DeepTeal
                                            )
                                        }
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Set marks for timer (1–150)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        MarksWheelStepper(
                                            marks = selectedMarks,
                                            onMarksChange = { selectedMarks = it },
                                            compact = true
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Pace: ${timerPrefs.formattedMinutesPerMark()} min / mark",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$selectedMarks marks × ${timerPrefs.formattedMinutesPerMark()} = ${TimerSettings.formatCountdownMs(calculatedTotalMs)}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepTeal,
                                            modifier = Modifier.testTag("timer_calculation_text")
                                        )
                                    }
                                }

                                Button(
                                    onClick = { startNewTimer(selectedMarks) },
                                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("timer_start_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Start",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            QuestionTimerStatus.FINISHED -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Time's up!",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = DangerRed,
                                        modifier = Modifier.testTag("timer_expanded_countdown")
                                    )
                                    Text(
                                        text = "Allocated time (${TimerSettings.formatCountdownMs(activeTotalMs)}) has finished.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                Button(
                                    onClick = { finishEarlyOrAfterOvertime() },
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("timer_done_button")
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Done",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        val now = System.currentTimeMillis()
                                        onPersistedStateChange(
                                            effectiveState.copy(
                                                status = QuestionTimerStatus.OVERTIME,
                                                endEpochMs = now,
                                                pausedRemainingMs = 0L,
                                                isOvertime = true,
                                                completionAlerted = true
                                            )
                                        )
                                        isExpanded = false
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("timer_keep_going_button")
                                ) {
                                    Icon(Icons.Default.Timer, contentDescription = null, tint = WarmAmberDark)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Keep going (count overtime)",
                                        fontWeight = FontWeight.Bold,
                                        color = WarmAmberDark
                                    )
                                }
                            }

                            QuestionTimerStatus.RUNNING,
                            QuestionTimerStatus.PAUSED,
                            QuestionTimerStatus.OVERTIME -> {
                                val inOvertime = effectiveState.status == QuestionTimerStatus.OVERTIME ||
                                    (effectiveState.status == QuestionTimerStatus.PAUSED && effectiveState.isOvertime)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (inOvertime) {
                                            "+${TimerSettings.formatOvertimeMs(overtimeMs)}"
                                        } else {
                                            TimerSettings.formatCountdownMs(remainingMs)
                                        },
                                        style = MaterialTheme.typography.displaySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = pillColor,
                                        modifier = Modifier.testTag("timer_expanded_countdown")
                                    )
                                    Text(
                                        text = if (inOvertime) {
                                            "Overtime • Target ${TimerSettings.formatCountdownMs(activeTotalMs)}"
                                        } else {
                                            "${effectiveState.marks} marks × ${timerPrefs.formattedMinutesPerMark()} = ${TimerSettings.formatCountdownMs(activeTotalMs)}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Large primary Done button for finishing early or ending overtime
                                Button(
                                    onClick = { finishEarlyOrAfterOvertime() },
                                    colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("timer_done_button")
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Done",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                // Secondary row: Pause / Resume and Reset
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (effectiveState.status == QuestionTimerStatus.PAUSED) {
                                        Button(
                                            onClick = {
                                                val now = System.currentTimeMillis()
                                                val resumeStatus = if (effectiveState.isOvertime) {
                                                    QuestionTimerStatus.OVERTIME
                                                } else {
                                                    QuestionTimerStatus.RUNNING
                                                }
                                                onPersistedStateChange(
                                                    effectiveState.copy(
                                                        status = resumeStatus,
                                                        endEpochMs = now + effectiveState.pausedRemainingMs
                                                    )
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("timer_resume_button")
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Resume", fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                val pausedValue = if (inOvertime) {
                                                    -TimerSettings.computeOvertimeMs(effectiveState)
                                                } else {
                                                    TimerSettings.computeRemainingMs(effectiveState)
                                                }
                                                onPersistedStateChange(
                                                    effectiveState.copy(
                                                        status = QuestionTimerStatus.PAUSED,
                                                        pausedRemainingMs = pausedValue,
                                                        isOvertime = inOvertime
                                                    )
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = WarmAmberDark),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("timer_pause_button")
                                        ) {
                                            Icon(Icons.Default.Pause, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Pause", fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onPersistedStateChange(
                                                PersistedQuestionTimer(
                                                    questionId = questionId,
                                                    marks = selectedMarks,
                                                    totalDurationMs = 0L,
                                                    endEpochMs = 0L,
                                                    pausedRemainingMs = 0L,
                                                    status = QuestionTimerStatus.IDLE,
                                                    completionAlerted = false,
                                                    isOvertime = false
                                                )
                                            )
                                            isExpanded = false
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("timer_reset_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Reset", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Draggable Floating Pill (always above scrolling content)
        val isIdle = effectiveState.status == QuestionTimerStatus.IDLE
        val pillInOvertime = effectiveState.status == QuestionTimerStatus.OVERTIME ||
            (effectiveState.status == QuestionTimerStatus.PAUSED && effectiveState.isOvertime)

        Surface(
            shape = RoundedCornerShape(50),
            color = pillColor,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
            modifier = Modifier
                .offset { IntOffset(animatedX.roundToInt(), animatedY.roundToInt()) }
                .scale(pulseScale.value)
                .alpha(if (isIdle && !isDragging) 0.72f else 0.94f)
                .onSizeChanged { size ->
                    pillWidthPx = size.width
                    pillHeightPx = size.height
                }
                .pointerInput(parentWidthPx, parentHeightPx) {
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            dragX = restingX
                            dragY = restingY
                        },
                        onDragEnd = {
                            val centerX = dragX + pillWidthPx / 2f
                            val snapRight = centerX >= parentWidthPx / 2f
                            val clampedY = dragY.coerceIn(minY, maxY)
                            val newFrac = if (maxY > minY) (clampedY - minY) / (maxY - minY) else 0.5f
                            dockedOnRight = snapRight
                            yFraction = newFrac
                            TimerSettings.setPillPosition(context, snapRight, newFrac)
                            isDragging = false
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val maxDragX = (parentWidthPx - pillWidthPx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                            dragX = (dragX + dragAmount.x).coerceIn(edgeMarginPx, maxDragX)
                            dragY = (dragY + dragAmount.y).coerceIn(minY, maxY)
                        }
                    )
                }
                .clickable { isExpanded = !isExpanded }
                .testTag("floating_timer_pill")
        ) {
            Row(
                modifier = Modifier.padding(
                    horizontal = if (isIdle) 10.dp else 12.dp,
                    vertical = 8.dp
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = "Exam timer",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                if (!isIdle) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            effectiveState.status == QuestionTimerStatus.FINISHED -> "00:00"
                            pillInOvertime -> "+${TimerSettings.formatOvertimeMs(overtimeMs)}"
                            else -> TimerSettings.formatCountdownMs(remainingMs)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.testTag("floating_timer_pill_time")
                    )
                }
            }
        }
    }
}

@Composable
fun TimerResultCardDialog(
    summary: TimerCompletionSummary,
    onDismiss: () -> Unit
) {
    val elapsedText = TimerSettings.formatSecondsMmSs(summary.elapsedSeconds)
    val targetText = TimerSettings.formatSecondsMmSs(summary.targetSeconds)
    val deltaText = TimerSettings.formatSecondsMmSs(summary.deltaSeconds)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (summary.isOvertime) WarmAmberDark else SuccessGreen,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                text = "Finished in $elapsedText of $targetText",
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("timer_result_headline")
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (summary.isOvertime) AmberOverBg else SuccessGreenBg,
                    modifier = Modifier.testTag("timer_result_delta_badge")
                ) {
                    Text(
                        text = if (summary.isOvertime) {
                            "Over by $deltaText"
                        } else {
                            "$deltaText to spare"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.isOvertime) WarmAmberDark else SuccessGreen,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = "Saved as last time for this question.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("timer_result_close_button")
            ) {
                Text("OK", fontWeight = FontWeight.Bold)
            }
        },
        shape = RoundedCornerShape(22.dp)
    )
}

private fun triggerGentleVibration(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            val vibrator = manager?.defaultVibrator
            vibrator?.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(450L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(450L)
            }
        }
    }
}

private fun triggerGentleSound(context: Context) {
    runCatching {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (uri != null) {
            RingtoneManager.getRingtone(context, uri)?.play()
        }
    }
}

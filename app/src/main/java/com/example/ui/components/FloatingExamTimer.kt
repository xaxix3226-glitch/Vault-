package com.example.ui.components

import android.content.Context
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.TimerColorBand
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmberDark
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Floating draggable exam timer pill + expandable compact control card for QuestionViewerScreen.
 * Persists state to wall-clock time so screen locks, leaving the screen, rotation, and
 * process death preserve the running countdown cleanly.
 */
@Composable
fun FloatingExamTimer(
    questionId: Long,
    questionMarks: Int?,
    timerPrefs: TimerPreferences,
    persistedState: PersistedQuestionTimer,
    onPersistedStateChange: (PersistedQuestionTimer) -> Unit,
    onPersistMarksSuggestion: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isExpanded by rememberSaveable(questionId) { mutableStateOf(false) }

    val initialMarks = remember(questionId, questionMarks, persistedState.questionId) {
        when {
            persistedState.questionId == questionId -> persistedState.marks
            questionMarks != null -> questionMarks.coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
            else -> (timerPrefs.lastSuggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS)
                .coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
        }
    }
    var selectedMarks by rememberSaveable(questionId) { mutableIntStateOf(initialMarks) }

    // Keep selectedMarks synced if user updates marks externally when idle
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

    var remainingMs by remember(effectiveState, calculatedTotalMs) {
        mutableLongStateOf(
            if (effectiveState.status == QuestionTimerStatus.IDLE) {
                calculatedTotalMs
            } else {
                TimerSettings.computeRemainingMs(effectiveState)
            }
        )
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

    // Reconcile immediately when resuming from screen lock or background
    DisposableEffect(lifecycleOwner, effectiveState) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && effectiveState.status == QuestionTimerStatus.RUNNING) {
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
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Live countdown ticker while running
    LaunchedEffect(effectiveState.status, effectiveState.endEpochMs, effectiveState.questionId) {
        if (effectiveState.status == QuestionTimerStatus.RUNNING) {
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
        } else {
            remainingMs = if (effectiveState.status == QuestionTimerStatus.IDLE) {
                calculatedTotalMs
            } else {
                TimerSettings.computeRemainingMs(effectiveState)
            }
        }
    }

    // Single pulse animation when timer finishes
    LaunchedEffect(effectiveState.status, effectiveState.completionAlerted) {
        if (effectiveState.status == QuestionTimerStatus.FINISHED) {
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

        // Tap-outside scrim when expanded
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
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
                                    .size(36.dp)
                                    .testTag("timer_collapse_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Minimize timer")
                            }
                        }

                        if (effectiveState.status == QuestionTimerStatus.IDLE) {
                            // Marks display or wheel when question has no marks set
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

                            // Minutes per mark & calculated time line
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
                                onClick = {
                                    val now = System.currentTimeMillis()
                                    onPersistMarksSuggestion(selectedMarks)
                                    onPersistedStateChange(
                                        PersistedQuestionTimer(
                                            questionId = questionId,
                                            marks = selectedMarks,
                                            totalDurationMs = calculatedTotalMs,
                                            endEpochMs = now + calculatedTotalMs,
                                            pausedRemainingMs = calculatedTotalMs,
                                            status = QuestionTimerStatus.RUNNING,
                                            completionAlerted = false
                                        )
                                    )
                                    isExpanded = false
                                },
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
                        } else {
                            // Active / Paused / Finished view
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (effectiveState.status == QuestionTimerStatus.FINISHED) {
                                        "Time's up!"
                                    } else {
                                        TimerSettings.formatCountdownMs(remainingMs)
                                    },
                                    style = MaterialTheme.typography.displaySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = pillColor,
                                    modifier = Modifier.testTag("timer_expanded_countdown")
                                )
                                Text(
                                    text = "${effectiveState.marks} marks × ${timerPrefs.formattedMinutesPerMark()} = ${TimerSettings.formatCountdownMs(activeTotalMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                when (effectiveState.status) {
                                    QuestionTimerStatus.RUNNING -> {
                                        Button(
                                            onClick = {
                                                val rem = TimerSettings.computeRemainingMs(effectiveState)
                                                onPersistedStateChange(
                                                    effectiveState.copy(
                                                        status = QuestionTimerStatus.PAUSED,
                                                        pausedRemainingMs = rem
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
                                    QuestionTimerStatus.PAUSED -> {
                                        Button(
                                            onClick = {
                                                val now = System.currentTimeMillis()
                                                onPersistedStateChange(
                                                    effectiveState.copy(
                                                        status = QuestionTimerStatus.RUNNING,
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
                                            Text("Start", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    QuestionTimerStatus.FINISHED, QuestionTimerStatus.IDLE -> Unit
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
                                                completionAlerted = false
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

        // Draggable Floating Pill (always on top of scrolling content)
        val isIdle = effectiveState.status == QuestionTimerStatus.IDLE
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
                        text = if (effectiveState.status == QuestionTimerStatus.FINISHED) {
                            "00:00"
                        } else {
                            TimerSettings.formatCountdownMs(remainingMs)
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

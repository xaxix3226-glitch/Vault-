package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Score
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.util.TimerSettings
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Reusable wheel + stepper (- / +) selector for marks (1..150) requiring zero keyboard input.
 */
@Composable
fun MarksWheelStepper(
    marks: Int,
    onMarksChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val safeMarks = marks.coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = safeMarks - 1)
    val snapFling = rememberSnapFlingBehavior(lazyListState = wheelState)
    val scope = rememberCoroutineScope()

    val itemHeightDp = if (compact) 34.dp else 40.dp
    val wheelHeightDp = if (compact) 102.dp else 120.dp

    val centeredMarks by remember {
        derivedStateOf {
            val layoutInfo = wheelState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                safeMarks
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                val closest = visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }
                ((closest?.index ?: (safeMarks - 1)) + 1).coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
            }
        }
    }

    LaunchedEffect(wheelState.isScrollInProgress) {
        if (!wheelState.isScrollInProgress && centeredMarks != safeMarks) {
            onMarksChange(centeredMarks)
        }
    }

    LaunchedEffect(safeMarks) {
        if (!wheelState.isScrollInProgress && centeredMarks != safeMarks) {
            wheelState.scrollToItem(safeMarks - 1)
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(if (compact) 42.dp else 48.dp)
        ) {
            IconButton(
                onClick = {
                    val next = (safeMarks - 1).coerceAtLeast(TimerSettings.MIN_MARKS)
                    onMarksChange(next)
                    scope.launch { wheelState.animateScrollToItem(next - 1) }
                },
                enabled = safeMarks > TimerSettings.MIN_MARKS,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("marks_decrement_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Decrease marks",
                    tint = if (safeMarks > TimerSettings.MIN_MARKS) DeepTeal else MaterialTheme.colorScheme.outline
                )
            }
        }

        Spacer(modifier = Modifier.width(if (compact) 10.dp else 14.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .width(if (compact) 104.dp else 132.dp)
                .height(wheelHeightDp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                // Center highlight band
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TealContainer,
                    border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .height(itemHeightDp)
                ) {}

                LazyColumn(
                    state = wheelState,
                    flingBehavior = snapFling,
                    contentPadding = PaddingValues(vertical = itemHeightDp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("marks_wheel_picker")
                ) {
                    items(TimerSettings.MAX_MARKS) { idx ->
                        val value = idx + 1
                        val isSelected = value == centeredMarks
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeightDp)
                                .clickable {
                                    onMarksChange(value)
                                    scope.launch { wheelState.animateScrollToItem(idx) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$value",
                                style = if (isSelected) {
                                    if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(if (compact) 10.dp else 14.dp))

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(if (compact) 42.dp else 48.dp)
        ) {
            IconButton(
                onClick = {
                    val next = (safeMarks + 1).coerceAtMost(TimerSettings.MAX_MARKS)
                    onMarksChange(next)
                    scope.launch { wheelState.animateScrollToItem(next - 1) }
                },
                enabled = safeMarks < TimerSettings.MAX_MARKS,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("marks_increment_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Increase marks",
                    tint = if (safeMarks < TimerSettings.MAX_MARKS) DeepTeal else MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
fun EditQuestionMarksDialog(
    initialMarks: Int?,
    suggestedMarks: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit
) {
    var selectedMarks by remember {
        mutableIntStateOf(
            (initialMarks ?: suggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS)
                .coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Score, contentDescription = null, tint = DeepTeal)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Edit Marks", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Roll the wheel or tap - / + (1 to 150 marks)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (suggestedMarks != null && suggestedMarks != selectedMarks) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TealContainer,
                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { selectedMarks = suggestedMarks }
                    ) {
                        Text(
                            text = "Use last: $suggestedMarks marks",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                MarksWheelStepper(
                    marks = selectedMarks,
                    onMarksChange = { selectedMarks = it }
                )

                Text(
                    text = "$selectedMarks ${if (selectedMarks == 1) "mark" else "marks"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DeepTeal
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMarks) },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("confirm_edit_marks_button")
            ) {
                Text("Save Marks")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (initialMarks != null) {
                    TextButton(
                        onClick = { onConfirm(null) },
                        modifier = Modifier.testTag("clear_edit_marks_button")
                    ) {
                        Text("Clear", color = DangerRed)
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("cancel_edit_marks_button")
                ) {
                    Text("Cancel")
                }
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun QuestionLongPressActionsDialog(
    questionLabel: String,
    currentMarks: Int?,
    lastTimeSeconds: Int? = null,
    onDismiss: () -> Unit,
    onEditMarks: () -> Unit,
    onEditLabel: () -> Unit,
    onReplaceQuestionCrop: () -> Unit,
    onReplaceAnswerCrop: () -> Unit,
    onMoveTopic: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = questionLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                val metaParts = buildList {
                    if (currentMarks != null) {
                        add("$currentMarks ${if (currentMarks == 1) "mark" else "marks"}")
                    }
                    if (lastTimeSeconds != null) {
                        add("Last time: ${TimerSettings.formatSecondsMmSs(lastTimeSeconds)}")
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = DeepTeal,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ActionSheetRow(
                    icon = Icons.Default.Score,
                    label = "Edit marks",
                    tint = DeepTeal,
                    testTag = "long_press_edit_marks",
                    onClick = {
                        onDismiss()
                        onEditMarks()
                    }
                )
                ActionSheetRow(
                    icon = Icons.Default.Edit,
                    label = "Edit label",
                    tint = DeepTeal,
                    testTag = "long_press_edit_label",
                    onClick = {
                        onDismiss()
                        onEditLabel()
                    }
                )
                ActionSheetRow(
                    icon = Icons.Default.Crop,
                    label = "Replace question crop",
                    tint = DeepTeal,
                    testTag = "long_press_replace_question",
                    onClick = {
                        onDismiss()
                        onReplaceQuestionCrop()
                    }
                )
                ActionSheetRow(
                    icon = Icons.Default.Lightbulb,
                    label = "Replace answer memo",
                    tint = WarmAmber,
                    testTag = "long_press_replace_answer",
                    onClick = {
                        onDismiss()
                        onReplaceAnswerCrop()
                    }
                )
                ActionSheetRow(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = "Move to another topic",
                    tint = DeepTeal,
                    testTag = "long_press_move_topic",
                    onClick = {
                        onDismiss()
                        onMoveTopic()
                    }
                )
                ActionSheetRow(
                    icon = Icons.Default.Delete,
                    label = "Delete question",
                    tint = DangerRed,
                    testTag = "long_press_delete_question",
                    onClick = {
                        onDismiss()
                        onDelete()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (tint == DangerRed) DangerRed else MaterialTheme.colorScheme.onSurface
        )
    }
}

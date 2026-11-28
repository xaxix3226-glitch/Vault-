package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.util.TimerSettings
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File
import kotlin.math.roundToInt

/**
 * Hub dialog launched from the 3-dot menu > "Edit question".
 * Exposes Trim, Replace question, Replace/Add answer, and Edit label and marks.
 */
@Composable
fun EditQuestionHubDialog(
    questionLabel: String,
    hasQuestionImage: Boolean,
    hasAnswerImage: Boolean,
    hasTextSource: Boolean = false,
    onDismiss: () -> Unit,
    onEditText: (() -> Unit)? = null,
    onTrim: () -> Unit,
    onReplaceQuestion: () -> Unit,
    onReplaceAnswer: () -> Unit,
    onEditLabelAndMarks: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Edit question",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = questionLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (hasTextSource && onEditText != null) {
                    HubActionRow(
                        icon = Icons.Default.Edit,
                        title = "Edit text",
                        subtitle = "Edit typed text & maths (previous version kept in Trash)",
                        tint = DeepTeal,
                        testTag = "edit_hub_edit_text",
                        onClick = {
                            onDismiss()
                            onEditText()
                        }
                    )
                }
                if (hasQuestionImage) {
                    HubActionRow(
                        icon = Icons.Default.ContentCut,
                        title = "Trim",
                        subtitle = "Adjust top & bottom lines (keeps original in Trash)",
                        tint = DeepTeal,
                        testTag = "edit_hub_trim",
                        onClick = {
                            onDismiss()
                            onTrim()
                        }
                    )
                }
                HubActionRow(
                    icon = Icons.Default.Crop,
                    title = "Replace question",
                    subtitle = "Re-crop from a PDF or image",
                    tint = DeepTeal,
                    testTag = "edit_hub_replace_question",
                    onClick = {
                        onDismiss()
                        onReplaceQuestion()
                    }
                )
                HubActionRow(
                    icon = Icons.Default.Lightbulb,
                    title = if (hasAnswerImage) "Replace answer" else "Add answer",
                    subtitle = if (hasAnswerImage) "Re-crop the memo for this question" else "Import pages or type/paste an answer",
                    tint = WarmAmber,
                    testTag = "edit_hub_replace_answer",
                    onClick = {
                        onDismiss()
                        onReplaceAnswer()
                    }
                )
                HubActionRow(
                    icon = Icons.Default.Edit,
                    title = "Edit label and marks",
                    subtitle = "Rename question or set mark allocation",
                    tint = DeepTeal,
                    testTag = "edit_hub_label_marks",
                    onClick = {
                        onDismiss()
                        onEditLabelAndMarks()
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
private fun HubActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Combined dialog for editing a question's label and optional marks (1..150).
 */
@Composable
fun EditQuestionLabelAndMarksDialog(
    initialLabel: String?,
    initialMarks: Int?,
    suggestedMarks: Int?,
    initialPaperYear: Int? = null,
    initialPaperType: String? = null,
    onDismiss: () -> Unit,
    onConfirmWithTags: ((newLabel: String?, newMarks: Int?, newPaperYear: Int?, newPaperType: String?) -> Unit)? = null,
    onConfirm: (newLabel: String?, newMarks: Int?) -> Unit
) {
    var label by remember { mutableStateOf(initialLabel ?: "") }
    var marksEnabled by remember { mutableStateOf(initialMarks != null) }
    var selectedMarks by remember {
        mutableIntStateOf(
            (initialMarks ?: suggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS)
                .coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
        )
    }
    var selectedYear by remember { mutableStateOf(initialPaperYear) }
    var selectedPaperType by remember { mutableStateOf(initialPaperType) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit label and marks", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    placeholder = { Text("e.g. Q5 Paper 2") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_label_marks_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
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
                                    text = if (marksEnabled) {
                                        "$selectedMarks ${if (selectedMarks == 1) "mark" else "marks"}"
                                    } else {
                                        "Not set"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (marksEnabled) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (marksEnabled) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }

                            if (marksEnabled) {
                                TextButton(
                                    onClick = { marksEnabled = false },
                                    modifier = Modifier.testTag("clear_combined_marks_button")
                                ) {
                                    Text("Clear", color = DangerRed)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        selectedMarks = (suggestedMarks ?: TimerSettings.DEFAULT_PICKER_MARKS)
                                            .coerceIn(TimerSettings.MIN_MARKS, TimerSettings.MAX_MARKS)
                                        marksEnabled = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("set_combined_marks_button")
                                ) {
                                    Text("Set Marks")
                                }
                            }
                        }

                        if (marksEnabled) {
                            MarksWheelStepper(
                                marks = selectedMarks,
                                onMarksChange = { selectedMarks = it },
                                compact = true
                            )
                        }
                    }
                }

                if (onConfirmWithTags != null) {
                    PaperYearTagPickerCard(
                        selectedYear = selectedYear,
                        selectedPaperType = selectedPaperType,
                        onYearChange = { selectedYear = it },
                        onPaperTypeChange = { selectedPaperType = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanLabel = label.trim().ifBlank { null }
                    val cleanMarks = if (marksEnabled) selectedMarks else null
                    if (onConfirmWithTags != null) {
                        onConfirmWithTags(cleanLabel, cleanMarks, selectedYear, selectedPaperType)
                    } else {
                        onConfirm(cleanLabel, cleanMarks)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("confirm_edit_label_marks_button")
            ) {
                Text("Save")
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

/**
 * Full-screen dialog with draggable Top and Bottom horizontal trim lines on a saved question strand.
 * Trimming saves a new cropped WebP and moves the untrimmed original into Trash for Undo/restore safety.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimSavedQuestionDialog(
    questionFile: File,
    questionLabel: String,
    onDismiss: () -> Unit,
    onApplyTrim: (topFraction: Float, bottomFraction: Float) -> Unit
) {
    var topFraction by remember { mutableFloatStateOf(0f) }
    var bottomFraction by remember { mutableFloatStateOf(1f) }
    var boxHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val handleHitHeightPx = with(density) { 48.dp.roundToPx() }

    val latestTop by rememberUpdatedState(topFraction)
    val latestBottom by rememberUpdatedState(bottomFraction)
    val latestBoxHeight by rememberUpdatedState(boxHeightPx)

    val hasChanges = topFraction > 0.005f || bottomFraction < 0.995f

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Trim Question", fontWeight = FontWeight.Bold)
                            Text(
                                text = questionLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_trim_saved_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close trim")
                        }
                    },
                    actions = {
                        if (hasChanges) {
                            TextButton(
                                onClick = {
                                    topFraction = 0f
                                    bottomFraction = 1f
                                },
                                modifier = Modifier.testTag("reset_trim_saved_button")
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val topPct = (topFraction * 100).roundToInt()
                        val botPct = ((1f - bottomFraction) * 100).roundToInt()
                        Text(
                            text = if (hasChanges) {
                                "Cutting ${topPct}% from top and ${botPct}% from bottom • Untrimmed original moves to Trash"
                            } else {
                                "Drag Top Trim and Bottom Trim lines to cut excess space"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = { onApplyTrim(topFraction, bottomFraction) },
                                enabled = hasChanges,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("confirm_trim_question_button")
                            ) {
                                Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save Trim", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { boxHeightPx = it.height }
                        .testTag("trim_saved_container")
                ) {
                    StrandImageDisplay(
                        imageFile = questionFile,
                        contentDescription = questionLabel,
                        keepPreviousWhileLoading = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (boxHeightPx > 0) {
                        val topY = (topFraction * boxHeightPx).roundToInt().coerceIn(0, boxHeightPx)
                        val bottomY = (bottomFraction * boxHeightPx).roundToInt().coerceIn(topY, boxHeightPx)
                        val halfHandle = handleHitHeightPx / 2

                        if (topY > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(with(density) { topY.toDp() })
                                    .background(Color.Black.copy(alpha = 0.56f))
                            )
                        }

                        val bottomCutPx = (boxHeightPx - bottomY).coerceAtLeast(0)
                        if (bottomCutPx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset { IntOffset(0, bottomY) }
                                    .height(with(density) { bottomCutPx.toDp() })
                                    .background(Color.Black.copy(alpha = 0.56f))
                            )
                        }

                        // Top draggable trim line
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, topY - halfHandle) }
                                .height(48.dp)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { change, dragAmount ->
                                        change.consume()
                                        val h = latestBoxHeight.coerceAtLeast(1)
                                        val minGap = (64f / h.toFloat()).coerceIn(0.04f, 0.25f)
                                        val deltaFrac = dragAmount / h.toFloat()
                                        topFraction = (latestTop + deltaFrac)
                                            .coerceIn(0f, (latestBottom - minGap).coerceAtLeast(0f))
                                    }
                                }
                                .testTag("saved_top_trim_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            HorizontalDivider(thickness = 2.5.dp, color = DeepTeal)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = DeepTeal,
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Drag top trim line",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Top Trim",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Bottom draggable trim line
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset { IntOffset(0, bottomY - halfHandle) }
                                .height(48.dp)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { change, dragAmount ->
                                        change.consume()
                                        val h = latestBoxHeight.coerceAtLeast(1)
                                        val minGap = (64f / h.toFloat()).coerceIn(0.04f, 0.25f)
                                        val deltaFrac = dragAmount / h.toFloat()
                                        bottomFraction = (latestBottom + deltaFrac)
                                            .coerceIn((latestTop + minGap).coerceAtMost(1f), 1f)
                                    }
                                }
                                .testTag("saved_bottom_trim_handle"),
                            contentAlignment = Alignment.Center
                        ) {
                            HorizontalDivider(thickness = 2.5.dp, color = WarmAmber)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = WarmAmber,
                                shadowElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Drag bottom trim line",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Bottom Trim",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber

@Composable
fun AddQuestionDialog(
    onDismiss: () -> Unit,
    onConfirm: (questionUri: Uri?, answerUri: Uri?, label: String?) -> Unit
) {
    var questionUri by remember { mutableStateOf<Uri?>(null) }
    var answerUri by remember { mutableStateOf<Uri?>(null) }
    var label by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    val questionPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            questionUri = uri
            isError = false
        }
    }

    val answerPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            answerUri = uri
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Add Practice Question",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_question_form")
            ) {
                Text(
                    text = "Pick question and answer images from device. They will be saved securely to app storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Question Image Picker Card
                ImagePickerSlot(
                    title = "Question Image *",
                    selectedUri = questionUri,
                    onClick = {
                        questionPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    testTag = "pick_question_image_button"
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Answer Image Picker Card
                ImagePickerSlot(
                    title = "Answer / Solution Image (Optional)",
                    selectedUri = answerUri,
                    onClick = {
                        answerPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    testTag = "pick_answer_image_button"
                )

                if (isError) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Please select at least a question image or provide a label",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = label,
                    onValueChange = {
                        label = it
                        if (isError) isError = false
                    },
                    label = { Text("Label (optional)") },
                    placeholder = { Text("e.g. Q2.1 June 2023, Mechanics") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_label_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (questionUri == null && label.isBlank()) {
                        isError = true
                    } else {
                        onConfirm(questionUri, answerUri, label.trim().ifBlank { null })
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("dialog_confirm_add_question_button")
            ) {
                Text("Add Question")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_dismiss_add_question_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
private fun ImagePickerSlot(
    title: String,
    selectedUri: Uri?,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                1.dp,
                if (selectedUri != null) DeepTeal else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .testTag(testTag),
        color = if (selectedUri != null) TealContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedUri != null) {
                    AsyncImage(
                        model = selectedUri,
                        contentDescription = "Selected image preview",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddPhotoAlternate,
                            contentDescription = null,
                            tint = DeepTeal,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (selectedUri != null) "Image selected (tap to change)" else "Tap to choose from Gallery",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selectedUri != null) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (selectedUri != null) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = DeepTeal,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun EditQuestionLabelDialog(
    initialLabel: String?,
    onDismiss: () -> Unit,
    onConfirm: (newLabel: String?) -> Unit
) {
    var label by remember { mutableStateOf(initialLabel ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Question Label") },
        text = {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label") },
                placeholder = { Text("e.g. Q4 Paper 2, Section B") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_question_label_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(label.trim().ifBlank { null }) },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("confirm_edit_label_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_edit_label_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun MoveQuestionTopicDialog(
    topics: List<TopicEntity>,
    currentTopicId: Long,
    onDismiss: () -> Unit,
    onConfirm: (targetTopicId: Long) -> Unit
) {
    var selectedTopicId by remember {
        mutableLongStateOf(
            topics.firstOrNull { it.id != currentTopicId }?.id ?: currentTopicId
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = DeepTeal)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Move to Another Topic")
            }
        },
        text = {
            if (topics.isEmpty()) {
                Text("No other topics available in this subject.")
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(topics) { topic ->
                        val isSelected = topic.id == selectedTopicId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedTopicId = topic.id }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedTopicId = topic.id }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = topic.name + if (topic.id == currentTopicId) " (Current)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedTopicId) },
                enabled = selectedTopicId != currentTopicId,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("confirm_move_topic_button")
            ) {
                Text("Move Question")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_move_topic_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun DeleteQuestionConfirmDialog(
    question: QuestionEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed)
        },
        title = { Text("Delete Question?") },
        text = {
            Text(
                text = "Are you sure you want to permanently delete this practice question and its stored images?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                modifier = Modifier.testTag("confirm_delete_question_button")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_question_button")
            ) {
                Text("Keep")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal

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
        title = { Text("Move Question to Trash?") },
        text = {
            Text(
                text = "This question and its stored images will move to Trash. Files stay on disk until you delete them forever in Settings > Trash.",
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
                Text("Move to Trash")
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

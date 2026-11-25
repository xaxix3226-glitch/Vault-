package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber

@Composable
fun DestinationSelectorDialog(
    currentSubject: SubjectEntity?,
    topicsForSubject: List<TopicEntity>,
    questionCountByTopic: Map<Long, Int> = emptyMap(),
    selectedTopicId: Long?,
    onTopicSelected: (Long) -> Unit,
    onAddNewTopic: (name: String, onCreated: (Long) -> Unit) -> Unit,
    onConfirm: (topicId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenTopicId by remember(selectedTopicId) { mutableStateOf(selectedTopicId) }

    var showNewTopicField by remember { mutableStateOf(false) }
    var newTopicName by remember { mutableStateOf("") }

    val subjectColor = currentSubject?.let { Color(it.color) } ?: DeepTeal
    val subjectName = currentSubject?.name ?: "Subject"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Select Destination Topic",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = DeepTeal
                )
                Text(
                    text = "Questions cropped will be saved into this topic",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Locked Subject Chip (subject cannot be changed during import)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = subjectColor,
                    modifier = Modifier.testTag("locked_subject_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Book,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = subjectName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Subject locked",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Topic Selector Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Topic in $subjectName",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "+ New topic",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = DeepTeal,
                        modifier = Modifier
                            .clickable { showNewTopicField = !showNewTopicField }
                            .padding(4.dp)
                            .testTag("inline_add_topic_toggle")
                    )
                }

                if (showNewTopicField) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newTopicName,
                            onValueChange = { newTopicName = it },
                            placeholder = { Text("e.g. Topic 2") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("new_topic_name_input")
                        )
                        Button(
                            onClick = {
                                val trimmed = newTopicName.trim()
                                if (trimmed.isNotBlank()) {
                                    onAddNewTopic(trimmed) { createdId ->
                                        chosenTopicId = createdId
                                        onTopicSelected(createdId)
                                    }
                                    newTopicName = ""
                                    showNewTopicField = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("save_new_topic_inline_button")
                        ) {
                            Text("Add")
                        }
                    }
                }

                if (topicsForSubject.isEmpty()) {
                    Text(
                        text = "No topics in this subject yet. Tap '+ New topic' above to create one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmAmber
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        topicsForSubject.forEach { topic ->
                            val isSelected = topic.id == chosenTopicId
                            val topicColor = Color(topic.color)
                            val qCount = questionCountByTopic[topic.id] ?: 0
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        chosenTopicId = topic.id
                                        onTopicSelected(topic.id)
                                    }
                                    .testTag("topic_option_${topic.id}"),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) {
                                        topicColor.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    }
                                ),
                                border = if (isSelected) BorderStroke(2.dp, topicColor) else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(topicColor)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = topic.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "$qCount ${if (qCount == 1) "question" else "questions"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = topicColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val activeTopicId = chosenTopicId?.takeIf { id -> topicsForSubject.any { it.id == id } }
            Button(
                onClick = {
                    if (activeTopicId != null) {
                        onConfirm(activeTopicId)
                    }
                },
                enabled = activeTopicId != null,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("confirm_destination_button")
            ) {
                Text("Confirm Topic")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}


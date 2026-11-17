package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber

@Composable
fun DestinationSelectorDialog(
    subjects: List<SubjectEntity>,
    topicsForSubject: List<TopicEntity>,
    selectedSubjectId: Long,
    selectedTopicId: Long?,
    onSubjectSelected: (Long) -> Unit,
    onTopicSelected: (Long) -> Unit,
    onAddNewTopic: (name: String) -> Unit,
    onConfirm: (subjectId: Long, topicId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var chosenSubjectId by remember { mutableStateOf(selectedSubjectId) }
    var chosenTopicId by remember { mutableStateOf(selectedTopicId) }

    var showNewTopicField by remember { mutableStateOf(false) }
    var newTopicName by remember { mutableStateOf("") }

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
                    text = "Questions cropped will be saved into this Topic",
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
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Subject Selector
                Text(
                    text = "1. Subject",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subjects.forEach { subject ->
                        val isSelected = subject.id == chosenSubjectId
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                chosenSubjectId = subject.id
                                onSubjectSelected(subject.id)
                            },
                            label = { Text(subject.name) },
                            leadingIcon = {
                                Icon(Icons.Default.Book, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(subject.color),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // 2. Topic Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "2. Topic",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "+ New Topic",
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
                            placeholder = { Text("e.g. Chapter 4 - Geometry") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("new_topic_name_input")
                        )
                        Button(
                            onClick = {
                                if (newTopicName.isNotBlank()) {
                                    onAddNewTopic(newTopicName.trim())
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
                        text = "No topics in this subject yet. Tap '+ New Topic' above to create one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarmAmber
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        topicsForSubject.forEach { topic ->
                            val isSelected = topic.id == chosenTopicId
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        chosenTopicId = topic.id
                                        onTopicSelected(topic.id)
                                    }
                                    .testTag("topic_option_${topic.id}"),
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) TealContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                ),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, DeepTeal) else null
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = if (isSelected) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = topic.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) DeepTeal else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val topicId = chosenTopicId ?: topicsForSubject.firstOrNull()?.id
                    if (topicId != null) {
                        onConfirm(chosenSubjectId, topicId)
                    }
                },
                enabled = (chosenTopicId != null || topicsForSubject.isNotEmpty()),
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("confirm_destination_button")
            ) {
                Text("Confirm Destination")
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

package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.PaperFolderEntity
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal

/**
 * Shared paper-folder selector (chips + "New folder" chip and dialog) reused by
 * both AddPaperScreen and the "Check memos" screen in Import with AI.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperFolderPickerSection(
    folders: List<PaperFolderEntity>,
    selectedFolderId: Long?,
    onSelectFolder: (Long) -> Unit,
    onCreateFolder: (name: String, onCreated: (Long) -> Unit) -> Unit,
    enabled: Boolean = true,
    title: String = "Folder",
    testTagPrefix: String = "paper_folder",
    modifier: Modifier = Modifier
) {
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderNameInput by remember { mutableStateOf("") }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_chips"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            folders.forEach { folder ->
                val isSel = selectedFolderId == folder.id
                FilterChip(
                    selected = isSel,
                    onClick = { if (enabled) onSelectFolder(folder.id) },
                    enabled = enabled,
                    shape = RoundedCornerShape(50),
                    label = {
                        Text(
                            text = folder.name,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DeepTeal,
                        selectedLabelColor = Color.White,
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_chip_${folder.id}")
                )
            }

            AssistChip(
                onClick = {
                    if (enabled) {
                        newFolderNameInput = ""
                        showNewFolderDialog = true
                    }
                },
                enabled = enabled,
                shape = RoundedCornerShape(50),
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = "New folder",
                        fontWeight = FontWeight.SemiBold,
                        color = DeepTeal
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = LightTeal.copy(alpha = 0.5f)
                ),
                border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.3f)),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_new_button")
            )
        }

        if (folders.isEmpty()) {
            Text(
                text = "No folders yet — a \"My papers\" folder will be created automatically, or tap New folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New folder", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderNameInput,
                    onValueChange = { newFolderNameInput = it },
                    label = { Text("Folder name") },
                    placeholder = { Text("e.g. Term 1, June exam, Trials, Finals") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderNameInput.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateFolder(trimmed) { createdId ->
                                onSelectFolder(createdId)
                            }
                            showNewFolderDialog = false
                        }
                    },
                    enabled = newFolderNameInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Create", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showNewFolderDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

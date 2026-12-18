package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.SubjectDeleteImpact
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.pickFurthestUnusedColor

@Composable
fun AddEditSubjectDialog(
    initialSubject: SubjectEntity? = null,
    existingColors: Collection<Long> = emptyList(),
    previousColor: Long? = null,
    onDismiss: () -> Unit,
    onConfirm: (name: String, color: Long) -> Unit
) {
    var name by remember { mutableStateOf(initialSubject?.name ?: "") }
    var selectedColor by remember {
        mutableLongStateOf(
            initialSubject?.color ?: pickFurthestUnusedColor(existingColors, previousColor)
        )
    }
    var isError by remember { mutableStateOf(false) }

    val isEditing = initialSubject != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Edit Subject" else "New Subject",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (isError && it.isNotBlank()) isError = false
                    },
                    label = { Text("Subject Name") },
                    placeholder = { Text("e.g. Physics, Calculus, History") },
                    isError = isError,
                    supportingText = {
                        if (isError) {
                            Text("Name cannot be empty", color = MaterialTheme.colorScheme.error)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subject_name_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                ColorPicker(
                    selectedColor = selectedColor,
                    onColorSelected = { selectedColor = it },
                    label = "Subject Color",
                    usedColors = existingColors.toSet(),
                    editableOwnColor = initialSubject?.color
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        isError = true
                    } else {
                        onConfirm(name.trim(), selectedColor)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("dialog_confirm_subject_button")
            ) {
                Text(if (isEditing) "Save Changes" else "Create Subject")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_dismiss_subject_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun DeleteSubjectConfirmDialog(
    subject: SubjectEntity,
    impact: SubjectDeleteImpact = SubjectDeleteImpact(),
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = DangerRed
            )
        },
        title = {
            Text(
                text = "Move \"${subject.name}\" to Trash?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = impact.buildMessage(subject.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                modifier = Modifier.testTag("confirm_delete_subject_button")
            ) {
                Text("Move to Trash")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_subject_button")
            ) {
                Text("Keep")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

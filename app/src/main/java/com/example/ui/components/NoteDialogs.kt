package com.example.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteEntity
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.StorageManager
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AddEditNoteDialog(
    initialNote: NoteEntity? = null,
    onDismiss: () -> Unit,
    onConfirm: (title: String, body: String, attachments: List<NoteAttachment>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf(initialNote?.title ?: "") }
    var body by remember { mutableStateOf(initialNote?.body ?: "") }
    var attachments by remember { mutableStateOf(initialNote?.getAttachments() ?: emptyList()) }
    var isCopyingPdf by remember { mutableStateOf(false) }
    var isError by remember { mutableStateOf(false) }
    val isEditing = initialNote != null

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isCopyingPdf = true
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    NoteAttachmentManager.copyAttachmentToInternal(context, uri, "application/pdf")
                }
                isCopyingPdf = false
                if (copied != null) {
                    attachments = attachments + copied
                    if (title.isBlank()) {
                        title = copied.displayName.removeSuffix(".pdf")
                    }
                    isError = false
                } else {
                    Toast.makeText(context, "Could not attach PDF file.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Edit Note" else "New Note",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (isError && (it.isNotBlank() || body.isNotBlank() || attachments.isNotEmpty())) isError = false
                    },
                    label = { Text("Title") },
                    placeholder = { Text("e.g. Formula Sheet, Lecture 4 PDF") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_title_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = body,
                    onValueChange = {
                        body = it
                        if (isError && (it.isNotBlank() || title.isNotBlank() || attachments.isNotEmpty())) isError = false
                    },
                    label = { Text("Note Content") },
                    placeholder = { Text("Write formulas, explanations, and key takeaways...") },
                    minLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 180.dp)
                        .testTag("note_body_input"),
                    shape = RoundedCornerShape(12.dp),
                    isError = isError,
                    supportingText = {
                        if (isError) {
                            Text("Please enter a title, note content, or attach a PDF", color = MaterialTheme.colorScheme.error)
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    enabled = !isCopyingPdf,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attach_pdf_to_note_button")
                ) {
                    if (isCopyingPdf) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = DeepTeal)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Copying PDF...")
                    } else {
                        Icon(Icons.Default.AttachFile, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Attach PDF Document", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (attachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        attachments.forEach { att ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = TealContainer.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureAsPdf,
                                        contentDescription = null,
                                        tint = DangerRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = att.displayName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = StorageManager.formatBytes(att.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { attachments = attachments.filterNot { it.id == att.id } },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove attachment",
                                            modifier = Modifier.size(16.dp)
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
            Button(
                onClick = {
                    if (title.isBlank() && body.isBlank() && attachments.isEmpty()) {
                        isError = true
                    } else {
                        onConfirm(title.trim(), body.trim(), attachments)
                    }
                },
                enabled = !isCopyingPdf,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("dialog_confirm_note_button")
            ) {
                Text(if (isEditing) "Save Changes" else "Add Note")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_dismiss_note_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun DeleteNoteConfirmDialog(
    note: NoteEntity,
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
                text = "Move \"${note.title.ifBlank { "Note" }}\" to Trash?",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            val attCount = note.getAttachments().size
            val attSuffix = if (attCount > 0) " and its $attCount attached PDF${if (attCount == 1) "" else "s"}" else ""
            Text(
                text = "This study note$attSuffix will move to Trash. Files stay safe on disk until you empty Trash.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                modifier = Modifier.testTag("confirm_delete_note_button")
            ) {
                Text("Move to Trash")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_note_button")
            ) {
                Text("Keep")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

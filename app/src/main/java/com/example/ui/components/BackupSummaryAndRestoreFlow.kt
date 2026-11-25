package com.example.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.util.BackupArchiveInfo
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.StorageManager
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupRestoreController(
    val launchRestorePicker: () -> Unit,
    val isBusy: Boolean
)

/**
 * Shared restore-from-backup host supporting:
 * 1) Archive validation (rejects invalid or newer-version archives without modifying live DB)
 * 2) Pre-restore summary (subjects, topics, questions, notes/PDFs counts, archive size, backup date)
 * 3) Mode selection: "Add to existing data" vs "Replace"
 * 4) Progress dialog during unpacking/merging
 */
@Composable
fun rememberBackupRestoreController(
    defaultMode: BackupRestoreMode = BackupRestoreMode.ADD_TO_EXISTING,
    onImportBackupWithMode: (
        sourceUri: Uri,
        mode: BackupRestoreMode,
        onProgress: (String, Float?) -> Unit,
        onResult: (Result<Int>) -> Unit
    ) -> Unit,
    onRestoreSuccess: (Int) -> Unit = {},
    onRestoreStatusMessage: (message: String, isError: Boolean) -> Unit = { _, _ -> }
): BackupRestoreController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isChecking by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf("Restoring backup...") }
    var progressFraction by remember { mutableStateOf<Float?>(null) }

    var pendingRestore by remember { mutableStateOf<Pair<Uri, BackupArchiveInfo>?>(null) }
    var selectedMode by remember { mutableStateOf(defaultMode) }
    var inspectOrRestoreError by remember { mutableStateOf<String?>(null) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isChecking = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    BackupManager.inspectBackupArchive(context, uri)
                }
                isChecking = false
                res.fold(
                    onSuccess = { info ->
                        selectedMode = defaultMode
                        pendingRestore = uri to info
                    },
                    onFailure = { err ->
                        val isAccessDenied = err is SecurityException ||
                            (err.localizedMessage?.contains("permission", ignoreCase = true) == true) ||
                            (err.localizedMessage?.contains("access denied", ignoreCase = true) == true)
                        val msg = if (isAccessDenied) {
                            "ACCESS_DENIED:StudyVault couldn't read the selected backup file because access was denied."
                        } else {
                            err.localizedMessage ?: "Selected file is not a valid StudyVault backup."
                        }
                        inspectOrRestoreError = msg
                        onRestoreStatusMessage(msg.removePrefix("ACCESS_DENIED:"), true)
                    }
                )
            }
        }
    }

    if (isChecking) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Checking Backup", fontWeight = FontWeight.Bold) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(color = DeepTeal, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Validating archive structure & database version...")
                }
            },
            confirmButton = {},
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (isRestoring) {
        AlertDialog(
            onDismissRequest = {},
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = DeepTeal)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restoring Backup", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_restore_progress_dialog"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = progressMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val frac = progressFraction
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = DeepTeal,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(
                            color = DeepTeal,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {},
            shape = RoundedCornerShape(20.dp)
        )
    }

    pendingRestore?.let { (uri, info) ->
        val dateText = remember(info.createdAt) {
            val ts = info.createdAt
            if (ts != null && ts > 0L) {
                SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(ts))
            } else {
                "Unknown date"
            }
        }
        val sizeText = remember(info.archiveSizeBytes) {
            if (info.archiveSizeBytes > 0L) StorageManager.formatBytes(info.archiveSizeBytes) else "Unknown"
        }

        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            icon = { Icon(Icons.Default.FolderZip, contentDescription = null, tint = DeepTeal) },
            title = { Text("Restore Backup", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("backup_restore_summary_dialog"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Summary metrics box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SummaryLine("Backup date", dateText)
                            SummaryLine("Archive size", sizeText)
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                            SummaryLine("Subjects", "${info.subjectCount}")
                            SummaryLine("Topics", "${info.topicCount}")
                            SummaryLine("Questions", "${info.questionCount}")
                            SummaryLine("Notes & PDFs", "${info.totalNotesAndPdfsCount()}")
                        }
                    }

                    Text(
                        text = "How would you like to restore?",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )

                    RestoreModeOptionCard(
                        title = "Add to existing data",
                        subtitle = "Keep your current vault and merge subjects, questions, notes, and PDFs from the backup.",
                        selected = selectedMode == BackupRestoreMode.ADD_TO_EXISTING,
                        onClick = { selectedMode = BackupRestoreMode.ADD_TO_EXISTING },
                        testTag = "restore_mode_add_option"
                    )

                    RestoreModeOptionCard(
                        title = "Replace",
                        subtitle = "Saves a local safety copy first, then replaces your current vault with this backup.",
                        selected = selectedMode == BackupRestoreMode.REPLACE,
                        accentWarn = true,
                        onClick = { selectedMode = BackupRestoreMode.REPLACE },
                        testTag = "restore_mode_replace_option"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val modeToRun = selectedMode
                        pendingRestore = null
                        isRestoring = true
                        progressFraction = null
                        progressMessage = if (modeToRun == BackupRestoreMode.ADD_TO_EXISTING) {
                            "Merging backup into your vault..."
                        } else {
                            "Saving safety copy and restoring backup..."
                        }
                        onImportBackupWithMode(
                            uri,
                            modeToRun,
                            { msg, frac ->
                                progressMessage = msg
                                progressFraction = frac
                            }
                        ) { result ->
                            isRestoring = false
                            result.fold(
                                onSuccess = { count ->
                                    val msg = if (modeToRun == BackupRestoreMode.ADD_TO_EXISTING) {
                                        "Added $count items from backup."
                                    } else {
                                        "Restored $count items from backup."
                                    }
                                    onRestoreStatusMessage(msg, false)
                                    onRestoreSuccess(count)
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                },
                                onFailure = { err ->
                                    val msg = err.localizedMessage ?: "Restore failed."
                                    inspectOrRestoreError = msg
                                    onRestoreStatusMessage(msg, true)
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedMode == BackupRestoreMode.REPLACE) WarmAmber else DeepTeal
                    ),
                    modifier = Modifier.testTag("confirm_restore_backup_button")
                ) {
                    Text("Restore", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingRestore = null },
                    modifier = Modifier.testTag("cancel_restore_backup_button")
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    inspectOrRestoreError?.let { errMsg ->
        if (errMsg.startsWith("ACCESS_DENIED:")) {
            PermissionDeniedDialog(
                title = "File Access Denied",
                message = "StudyVault doesn't have permission to read that backup file anymore. You can open Settings or choose another backup file.",
                icon = Icons.Default.ErrorOutline,
                alternativeLabel = "Choose another backup",
                onAlternativeClick = {
                    openDocLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                },
                onDismiss = { inspectOrRestoreError = null }
            )
        } else {
            AlertDialog(
                onDismissRequest = { inspectOrRestoreError = null },
                icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = DangerRed) },
                title = { Text("Cannot Restore Backup", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = errMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("backup_inspect_error_message")
                    )
                },
                confirmButton = {
                    Button(
                        onClick = { inspectOrRestoreError = null },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        modifier = Modifier.testTag("backup_inspect_error_ok")
                    ) {
                        Text("OK")
                    }
                },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.testTag("backup_inspect_error_dialog")
            )
        }
    }

    return remember(openDocLauncher, isChecking, isRestoring) {
        BackupRestoreController(
            launchRestorePicker = {
                openDocLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            isBusy = isChecking || isRestoring
        )
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun RestoreModeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    accentWarn: Boolean = false
) {
    val activeColor = if (accentWarn) WarmAmber else DeepTeal
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            if (accentWarn) WarmAmber.copy(alpha = 0.12f) else TealContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) activeColor else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = activeColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

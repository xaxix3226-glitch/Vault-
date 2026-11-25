package com.example.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.util.BackupPrefsState
import com.example.data.util.BackupRestoreMode
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupDialog(
    backupPrefs: BackupPrefsState = BackupPrefsState(),
    onDismiss: () -> Unit,
    onExportBackup: (Uri, (Result<Int>) -> Unit) -> Unit,
    onImportBackup: (Uri, (Result<Int>) -> Unit) -> Unit = { _, _ -> },
    onImportBackupWithMode: (
        Uri,
        BackupRestoreMode,
        (String, Float?) -> Unit,
        (Result<Int>) -> Unit
    ) -> Unit = { uri, _, _, cb -> onImportBackup(uri, cb) },
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onSelectBackupFolder: (Uri) -> Unit = {},
    onRunBackupToFolder: ((Result<Int>) -> Unit) -> Unit = {},
    onMarkUninstallWarningShown: () -> Unit = {}
) {
    val context = LocalContext.current
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val restoreController = rememberBackupRestoreController(
        defaultMode = BackupRestoreMode.ADD_TO_EXISTING,
        onImportBackupWithMode = onImportBackupWithMode,
        onRestoreStatusMessage = { msg, isErr ->
            statusMessage = msg
            statusIsError = isErr
        }
    )

    // SAF Folder Picker for Automatic Backups
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSelectBackupFolder(treeUri)
            onMarkUninstallWarningShown()
            statusIsError = false
            statusMessage = "Auto-backup folder saved."
        }
    }

    // Export Document Launcher (.zip)
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            isProcessing = true
            statusIsError = false
            statusMessage = "Exporting StudyVault archive..."
            onExportBackup(uri) { result ->
                isProcessing = false
                result.fold(
                    onSuccess = { count ->
                        onMarkUninstallWarningShown()
                        statusIsError = false
                        statusMessage = "Backup saved successfully ($count items)."
                        Toast.makeText(context, "Backup exported successfully!", Toast.LENGTH_LONG).show()
                    },
                    onFailure = { err ->
                        statusIsError = true
                        statusMessage = "Export failed: ${err.localizedMessage}"
                    }
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isProcessing && !restoreController.isBusy) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TealContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderZip,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Backup & Restore",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = backupPrefs.formattedLastBackup(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("backup_dialog_last_date")
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("backup_dialog_content"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WarmAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = WarmAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Uninstalling or losing your phone removes local files. Save backups to Google Drive or another cloud-synced folder so your vault can always be restored.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Automatic backup toggle + SAF folder picker
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Automatic backup",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Every 7 days or 10 new questions (keeps last 3)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = backupPrefs.autoBackupEnabled,
                                onCheckedChange = { checked ->
                                    if (checked && backupPrefs.folderUri.isNullOrBlank()) {
                                        onToggleAutoBackup(true)
                                        folderPickerLauncher.launch(null)
                                    } else {
                                        onToggleAutoBackup(checked)
                                    }
                                    onMarkUninstallWarningShown()
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = DeepTeal
                                ),
                                modifier = Modifier.testTag("dialog_auto_backup_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !isProcessing) {
                                    folderPickerLauncher.launch(null)
                                }
                                .padding(vertical = 6.dp)
                                .testTag("dialog_pick_backup_folder"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Backup folder",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = backupPrefs.folderDisplayName ?: "Tap to choose folder",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (backupPrefs.folderDisplayName != null) {
                                        DeepTeal
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isProcessing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = DeepTeal, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = statusMessage ?: "Processing...",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (statusMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (statusIsError) DangerRed.copy(alpha = 0.1f) else TealContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusIsError) DangerRed else DeepTeal,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Back up now button
                Button(
                    onClick = {
                        if (!backupPrefs.folderUri.isNullOrBlank()) {
                            isProcessing = true
                            statusIsError = false
                            statusMessage = "Backing up to ${backupPrefs.folderDisplayName ?: "folder"}..."
                            onRunBackupToFolder { result ->
                                isProcessing = false
                                result.fold(
                                    onSuccess = { count ->
                                        onMarkUninstallWarningShown()
                                        statusIsError = false
                                        statusMessage = "Backup saved to folder ($count items)."
                                        Toast.makeText(context, "Backup complete!", Toast.LENGTH_SHORT).show()
                                    },
                                    onFailure = { err ->
                                        statusIsError = true
                                        statusMessage = "Backup failed: ${err.localizedMessage}"
                                    }
                                )
                            }
                        } else {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            exportLauncher.launch("studyvault_backup_$timestamp.zip")
                        }
                    },
                    enabled = !isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("export_backup_button")
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Back up now", fontWeight = FontWeight.Bold)
                }

                if (!backupPrefs.folderUri.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
                            exportLauncher.launch("studyvault_backup_$timestamp.zip")
                        },
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("export_custom_zip_button")
                    ) {
                        Text("Export .zip elsewhere", color = DeepTeal)
                    }
                }

                // Restore Button
                OutlinedButton(
                    onClick = {
                        restoreController.launchRestorePicker()
                    },
                    enabled = !isProcessing && !restoreController.isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_backup_button")
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, tint = DeepTeal)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restore from backup", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.testTag("close_backup_dialog_button")
            ) {
                Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

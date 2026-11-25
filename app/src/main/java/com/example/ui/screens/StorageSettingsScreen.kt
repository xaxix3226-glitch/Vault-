package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.util.CompressionQuality
import com.example.data.util.RecoveredFileInfo
import com.example.data.util.StorageManager
import com.example.data.util.StorageSummary
import com.example.data.util.StoredPdfUsage
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import com.example.ui.viewmodel.CompressionUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSettingsScreen(
    storageSummary: StorageSummary,
    selectedQuality: CompressionQuality,
    compressionState: CompressionUiState,
    onRefreshStats: () -> Unit,
    onSelectQuality: (CompressionQuality) -> Unit,
    onCompressExisting: () -> Unit,
    onClearCache: ((Long) -> Unit) -> Unit,
    onRemoveStoredPdf: (documentId: Long, onRemoved: () -> Unit) -> Unit = { _, _ -> },
    onDeleteRecoveredFile: (path: String) -> Unit = {},
    onDeleteAllRecoveredFiles: ((Int) -> Unit) -> Unit = {},
    onExportRecoveredFile: (sourcePath: String, destUri: Uri, (Result<Unit>) -> Unit) -> Unit = { _, _, _ -> },
    onBack: () -> Unit
) {
    BackHandler(enabled = !compressionState.isRunning) { onBack() }

    val context = LocalContext.current
    var pendingDeletePdf by remember { mutableStateOf<StoredPdfUsage?>(null) }
    var showReviewRecoveredDialog by remember { mutableStateOf(false) }
    var confirmingDeleteAllRecovered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshStats()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Storage",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Settings > Storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { if (!compressionState.isRunning) onBack() },
                        modifier = Modifier.testTag("storage_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Settings"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("storage_top_bar")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Total App Storage Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TealContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Storage, contentDescription = null, tint = DeepTeal)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Total App Storage Used",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = StorageManager.formatBytes(storageSummary.totalBytes),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal,
                                    modifier = Modifier.testTag("total_storage_text")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(12.dp))

                        StorageBreakdownRow("Question & Answer Images", storageSummary.vaultBytes)
                        StorageBreakdownRow("Notes PDFs & Attachments", storageSummary.notesBytes)
                        StorageBreakdownRow("Database", storageSummary.databaseBytes)
                        if (storageSummary.recoveredBytes > 0L) {
                            StorageBreakdownRow("Unlinked Recovered Files", storageSummary.recoveredBytes)
                        }
                        StorageBreakdownRow("Temporary Cache (Import Only)", storageSummary.cacheBytes)
                    }
                }
            }

            // 1b. Unlinked Files Card (recovered/ quarantine)
            item {
                val recoveredCount = storageSummary.recoveredFiles.size
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unlinked_recovered_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (recoveredCount > 0) WarmAmber.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(WarmAmber.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FolderSpecial,
                                    contentDescription = null,
                                    tint = WarmAmber
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$recoveredCount unlinked ${if (recoveredCount == 1) "file" else "files"} found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("unlinked_files_count_text")
                                )
                                Text(
                                    text = if (recoveredCount == 0) {
                                        "Files not linked to the database are moved safely to recovered/ instead of being deleted."
                                    } else {
                                        "Stored safely in recovered/ (${StorageManager.formatBytes(storageSummary.recoveredBytes)}). Review before deleting."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (recoveredCount > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showReviewRecoveredDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("review_unlinked_files_button")
                                ) {
                                    Icon(Icons.Default.Visibility, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Review", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                                }

                                Button(
                                    onClick = { confirmingDeleteAllRecovered = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .testTag("delete_all_unlinked_files_button")
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Delete", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 2. Per-Subject Storage Breakdown
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Storage per Subject",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        if (storageSummary.subjectBreakdown.isEmpty()) {
                            Text(
                                text = "No subjects created yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            storageSummary.subjectBreakdown.forEachIndexed { idx, item ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("subject_storage_row_${item.subjectId}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(item.subjectColor))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.subjectName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val qLabel = "${item.questionCount} ${if (item.questionCount == 1) "question" else "questions"}"
                                        val pdfLabel = if (item.pdfCount > 0) {
                                            " • ${item.pdfCount} ${if (item.pdfCount == 1) "PDF" else "PDFs"} (${StorageManager.formatBytes(item.notesBytesUsed)})"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "$qLabel$pdfLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = StorageManager.formatBytes(item.bytesUsed + item.notesBytesUsed),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2b. Notes PDF Library Breakdown & Large PDFs Cleanup
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notes_storage_library_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = DangerRed,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Notes PDF Library",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = StorageManager.formatBytes(storageSummary.notesBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = DeepTeal,
                                modifier = Modifier.testTag("notes_library_total_bytes")
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val noteSubjects = storageSummary.subjectBreakdown.filter { it.pdfCount > 0 || it.notesBytesUsed > 0L }
                        if (noteSubjects.isNotEmpty()) {
                            noteSubjects.forEach { subj ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${subj.subjectName} (${subj.pdfCount} ${if (subj.pdfCount == 1) "PDF" else "PDFs"})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = StorageManager.formatBytes(subj.notesBytesUsed),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        if (storageSummary.largePdfs.isEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "No PDFs stored in Notes yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Stored PDFs (Largest first)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            storageSummary.largePdfs.take(15).forEachIndexed { idx, pdf ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("large_pdf_row_${pdf.documentId}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(Color(pdf.subjectColor))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pdf.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${pdf.subjectName} • ${pdf.pageCount} p • ${StorageManager.formatBytes(pdf.sizeBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = { pendingDeletePdf = pdf },
                                        enabled = !compressionState.isRunning,
                                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.6f)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("remove_large_pdf_${pdf.documentId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = null,
                                            tint = DangerRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Move to Trash", color = DangerRed, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. WebP Quality Setting Selector
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Image Compression Quality",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Controls WebP quality for new imports and optimization (max width 1400px, automatic grayscale for B&W pages).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        CompressionQuality.entries.forEach { quality ->
                            val isSelected = selectedQuality == quality
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !compressionState.isRunning) {
                                        onSelectQuality(quality)
                                    }
                                    .testTag("quality_option_${quality.name}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) TealContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) DeepTeal else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { if (!compressionState.isRunning) onSelectQuality(quality) },
                                        colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${quality.label} (Quality ${quality.webpQuality})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = quality.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Compress Existing Questions + Progress + Clear Cache Actions
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Optimization & Maintenance",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        if (compressionState.isRunning) {
                            val fraction = if (compressionState.total > 0) {
                                compressionState.processed.toFloat() / compressionState.total.toFloat()
                            } else {
                                0f
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("compression_progress_container"),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Compressing images (${compressionState.processed} / ${compressionState.total})...",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepTeal
                                )
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = DeepTeal
                                )
                            }
                        } else if (compressionState.lastReport != null) {
                            val report = compressionState.lastReport
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = TealContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = DeepTeal,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (report.compressedCount > 0) {
                                            "Optimized ${report.compressedCount} of ${report.processedCount} image(s) • Saved ${StorageManager.formatBytes(report.bytesSaved)}"
                                        } else {
                                            "Checked ${report.processedCount} image(s) — already at optimal size."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DeepTeal
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onCompressExisting,
                            enabled = !compressionState.isRunning,
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("compress_existing_button")
                        ) {
                            Icon(Icons.Default.Compress, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Compress existing questions",
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                onClearCache { freed ->
                                    Toast.makeText(
                                        context,
                                        "Temporary import cache cleared (${StorageManager.formatBytes(freed)})",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !compressionState.isRunning,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("clear_cache_button")
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, tint = DeepTeal)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Clear temp import cache (${StorageManager.formatBytes(storageSummary.cacheBytes)})",
                                color = DeepTeal,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeletePdf?.let { pdf ->
        AlertDialog(
            onDismissRequest = { pendingDeletePdf = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Move \"${pdf.displayName}\" to Trash?") },
            text = {
                Text(
                    "\"${pdf.displayName}\" (${StorageManager.formatBytes(pdf.sizeBytes)}) from ${pdf.subjectName} will move to Trash. The PDF stays on disk until you delete it forever in Settings > Trash."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val docId = pdf.documentId
                        val name = pdf.displayName
                        pendingDeletePdf = null
                        onRemoveStoredPdf(docId) {
                            Toast.makeText(context, "Moved \"$name\" to Trash", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_remove_large_pdf")
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeletePdf = null }) {
                    Text("Keep")
                }
            }
        )
    }

    if (confirmingDeleteAllRecovered) {
        val count = storageSummary.recoveredFiles.size
        AlertDialog(
            onDismissRequest = { confirmingDeleteAllRecovered = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Delete $count unlinked ${if (count == 1) "file" else "files"}?") },
            text = {
                Text(
                    "This will permanently delete all $count unlinked files (${StorageManager.formatBytes(storageSummary.recoveredBytes)}) in recovered/. This cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmingDeleteAllRecovered = false
                        onDeleteAllRecoveredFiles { deleted ->
                            Toast.makeText(context, "Deleted $deleted unlinked files", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_delete_all_recovered_button")
                ) {
                    Text("Delete forever")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmingDeleteAllRecovered = false }) {
                    Text("Keep")
                }
            }
        )
    }

    if (showReviewRecoveredDialog) {
        RecoveredFilesReviewDialog(
            recoveredFiles = storageSummary.recoveredFiles,
            onDismiss = { showReviewRecoveredDialog = false },
            onDeleteFile = onDeleteRecoveredFile,
            onExportFile = onExportRecoveredFile
        )
    }
}

@Composable
private fun RecoveredFilesReviewDialog(
    recoveredFiles: List<RecoveredFileInfo>,
    onDismiss: () -> Unit,
    onDeleteFile: (String) -> Unit,
    onExportFile: (sourcePath: String, destUri: Uri, (Result<Unit>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var exportingFile by remember { mutableStateOf<RecoveredFileInfo?>(null) }
    var previewImage by remember { mutableStateOf<Pair<File, String>?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val target = exportingFile
        exportingFile = null
        if (uri != null && target != null) {
            onExportFile(target.path, uri) { res ->
                res.fold(
                    onSuccess = {
                        Toast.makeText(context, "Saved \"${target.name}\"", Toast.LENGTH_SHORT).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(context, "Save failed: ${err.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unlinked Files (${recoveredFiles.size})") },
        text = {
            if (recoveredFiles.isEmpty()) {
                Text(
                    text = "No unlinked files left in recovered/.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .testTag("recovered_files_dialog_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recoveredFiles, key = { it.path }) { info ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val f = File(info.path)
                                if (info.isImage && f.exists()) {
                                    AsyncImage(
                                        model = f,
                                        contentDescription = info.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { previewImage = f to info.name }
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(TealContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (info.categoryHint.contains("PDF")) {
                                                Icons.Default.PictureAsPdf
                                            } else {
                                                Icons.Default.Image
                                            },
                                            contentDescription = null,
                                            tint = DeepTeal
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = info.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${info.categoryHint} • ${StorageManager.formatBytes(info.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        exportingFile = info
                                        exportLauncher.launch(info.name)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SaveAlt,
                                        contentDescription = "Save a copy",
                                        tint = DeepTeal,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteFile(info.path) },
                                    modifier = Modifier.testTag("delete_recovered_file_${info.name}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete unlinked file",
                                        tint = DangerRed,
                                        modifier = Modifier.size(20.dp)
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
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
            ) {
                Text("Done")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )

    previewImage?.let { (file, label) ->
        FullScreenZoomViewer(
            imageFile = file,
            contentDescription = label,
            onDismiss = { previewImage = null }
        )
    }
}

@Composable
private fun StorageBreakdownRow(label: String, bytes: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = StorageManager.formatBytes(bytes),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

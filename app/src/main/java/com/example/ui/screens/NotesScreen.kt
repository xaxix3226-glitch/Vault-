package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PdfPrefsManager
import com.example.data.util.StorageManager
import com.example.ui.components.AddEditNoteDialog
import com.example.ui.components.DeleteNoteConfirmDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PermissionDeniedDialog
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OnAmberContainer
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import com.example.ui.viewmodel.PdfImportUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class PdfSortOrder(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    LAST_OPENED("Last opened")
}

private sealed interface FolderFilter {
    data object All : FolderFilter
    data object Unfiled : FolderFilter
    data class Folder(val folderId: Long) : FolderFilter
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    subject: SubjectEntity?,
    documents: List<NoteDocumentEntity>,
    folders: List<NoteFolderEntity>,
    allSubjects: List<SubjectEntity>,
    notes: List<NoteEntity>,
    pdfImportState: PdfImportUiState,
    onBack: () -> Unit,
    onImportPdfs: (folderId: Long?, uris: List<Uri>) -> Unit,
    onResolveDuplicatePdf: (addAnyway: Boolean) -> Unit,
    onClearImportErrors: () -> Unit,
    onOpenDocument: (NoteDocumentEntity) -> Unit,
    onRenameDocument: (documentId: Long, newName: String) -> Unit,
    onMoveDocumentToFolder: (documentId: Long, folderId: Long?) -> Unit,
    onMoveDocumentToSubject: (documentId: Long, targetSubjectId: Long) -> Unit,
    onDeleteDocument: (documentId: Long) -> Unit,
    onCreateFolder: (name: String) -> Unit,
    onRenameFolder: (folderId: Long, newName: String) -> Unit,
    onDeleteFolder: (folderId: Long) -> Unit,
    onAddNote: (title: String, body: String, attachments: List<NoteAttachment>) -> Unit,
    onUpdateNote: (id: Long, title: String, body: String, attachments: List<NoteAttachment>) -> Unit,
    onDeleteNote: (NoteEntity) -> Unit,
    onOpenPdfAttachment: (noteId: Long, attachment: NoteAttachment) -> Unit = { _, _ -> },
    onLowStorage: (LowStorageCheckResult) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Documents, 1 = Written notes
    var docSearchQuery by remember { mutableStateOf("") }
    var docSortOrder by rememberSaveable { mutableStateOf(PdfSortOrder.NEWEST) }
    var folderFilter by remember { mutableStateOf<FolderFilter>(FolderFilter.All) }

    var noteSearchQuery by remember { mutableStateOf("") }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var deletingNote by remember { mutableStateOf<NoteEntity?>(null) }

    // Folder dialogs
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<NoteFolderEntity?>(null) }
    var deletingFolder by remember { mutableStateOf<NoteFolderEntity?>(null) }

    // Document organize dialogs
    var renamingDocument by remember { mutableStateOf<NoteDocumentEntity?>(null) }
    var movingToFolderDoc by remember { mutableStateOf<NoteDocumentEntity?>(null) }
    var movingToSubjectDoc by remember { mutableStateOf<NoteDocumentEntity?>(null) }
    var deletingDocument by remember { mutableStateOf<NoteDocumentEntity?>(null) }
    var exportingDocument by remember { mutableStateOf<NoteDocumentEntity?>(null) }

    val multiPdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val activeFolderId = (folderFilter as? FolderFilter.Folder)?.folderId
            onImportPdfs(activeFolderId, uris)
        }
    }

    val exportCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val doc = exportingDocument
        exportingDocument = null
        if (destUri != null && doc != null) {
            scope.launch {
                val spaceCheck = withContext(Dispatchers.IO) {
                    val fileSize = File(doc.filePath).length().coerceAtLeast(doc.sizeBytes).coerceAtLeast(1024L * 1024L)
                    StorageManager.checkFreeSpace(context, fileSize)
                }
                if (!spaceCheck.hasEnoughSpace) {
                    onLowStorage(spaceCheck)
                    return@launch
                }
                val res = withContext(Dispatchers.IO) {
                    NoteAttachmentManager.exportPdfCopyToUri(context, doc.filePath, destUri)
                }
                if (res.isSuccess) {
                    Toast.makeText(context, "Exported copy of \"${doc.displayName}\"", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Export failed: ${res.exceptionOrNull()?.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val subjectName = subject?.name ?: "Subject"
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    // Ensure selected folder filter still exists if a folder was deleted
    val activeFolderFilter = when (val f = folderFilter) {
        is FolderFilter.Folder -> if (folderMap.containsKey(f.folderId)) f else FolderFilter.All
        else -> f
    }

    val filteredDocuments = remember(documents, docSearchQuery, docSortOrder, activeFolderFilter) {
        val byFolder = when (activeFolderFilter) {
            FolderFilter.All -> documents
            FolderFilter.Unfiled -> documents.filter { it.folderId == null }
            is FolderFilter.Folder -> documents.filter { it.folderId == activeFolderFilter.folderId }
        }
        val bySearch = if (docSearchQuery.isBlank()) {
            byFolder
        } else {
            byFolder.filter { it.displayName.contains(docSearchQuery, ignoreCase = true) }
        }
        when (docSortOrder) {
            PdfSortOrder.NEWEST -> bySearch.sortedByDescending { it.addedAt }
            PdfSortOrder.NAME -> bySearch.sortedBy { it.displayName.lowercase() }
            PdfSortOrder.LAST_OPENED -> bySearch.sortedWith(
                compareByDescending<NoteDocumentEntity> { it.lastOpenedAt }
                    .thenByDescending { it.addedAt }
            )
        }
    }

    val filteredNotes = remember(notes, noteSearchQuery) {
        if (noteSearchQuery.isBlank()) {
            notes
        } else {
            notes.filter { note ->
                note.title.contains(noteSearchQuery, ignoreCase = true) ||
                    note.body.contains(noteSearchQuery, ignoreCase = true) ||
                    note.getAttachments().any { it.displayName.contains(noteSearchQuery, ignoreCase = true) }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Notes",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subjectName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("notes_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to subject home"
                        )
                    }
                },
                actions = {
                    if (selectedTab == 0) {
                        IconButton(
                            onClick = { showCreateFolderDialog = true },
                            modifier = Modifier.testTag("create_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = "Create folder",
                                tint = DeepTeal
                            )
                        }
                    }
                    TextButton(
                        onClick = { multiPdfPickerLauncher.launch(arrayOf("application/pdf")) },
                        enabled = !pdfImportState.isImporting,
                        modifier = Modifier.testTag("add_pdf_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = DeepTeal,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add PDF", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("notes_top_bar")
            )
        },
        floatingActionButton = {
            if (selectedTab == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (!pdfImportState.isImporting) {
                            multiPdfPickerLauncher.launch(arrayOf("application/pdf"))
                        }
                    },
                    containerColor = DeepTeal,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.PictureAsPdf, contentDescription = "Add PDF") },
                    text = { Text("Add PDF", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("add_pdf_fab")
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = { showAddNoteDialog = true },
                    containerColor = DeepTeal,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, contentDescription = "Add Note") },
                    text = { Text("Add Note", fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("add_note_fab")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Switch between "Documents" (PDF library) and "Written notes"
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = DeepTeal,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTab),
                        color = DeepTeal,
                        width = 64.dp
                    )
                }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            text = "Documents (${documents.size})",
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    modifier = Modifier.testTag("notes_tab_documents")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            text = "Written notes (${notes.size})",
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    modifier = Modifier.testTag("notes_tab_written")
                )
            }

            // Copy & cover generation progress bar
            if (pdfImportState.isImporting) {
                Surface(
                    color = TealContainer.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_import_progress_banner")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        val total = pdfImportState.total.coerceAtLeast(1)
                        val step = (pdfImportState.processed + 1).coerceAtMost(total)
                        Text(
                            text = "Copying PDF ($step / $total): ${pdfImportState.currentFileName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = DeepTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { pdfImportState.processed.toFloat() / total.toFloat() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = DeepTeal
                        )
                    }
                }
            }

            if (selectedTab == 0) {
                // ---------------- DOCUMENTS (PDF LIBRARY) TAB ----------------
                DocumentsLibraryTab(
                    subjectName = subjectName,
                    documents = documents,
                    filteredDocuments = filteredDocuments,
                    folders = folders,
                    folderMap = folderMap,
                    activeFolderFilter = activeFolderFilter,
                    searchQuery = docSearchQuery,
                    sortOrder = docSortOrder,
                    onSearchChange = { docSearchQuery = it },
                    onSortChange = { docSortOrder = it },
                    onFolderFilterChange = { folderFilter = it },
                    onCreateFolderClick = { showCreateFolderDialog = true },
                    onRenameFolderClick = { renamingFolder = it },
                    onDeleteFolderClick = { deletingFolder = it },
                    onAddPdfClick = { multiPdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    onOpenDocument = onOpenDocument,
                    onRenameDocument = { renamingDocument = it },
                    onMoveToFolder = { movingToFolderDoc = it },
                    onMoveToSubject = { movingToSubjectDoc = it },
                    onShareDocument = { doc ->
                        NoteAttachmentManager.sharePdfAttachment(context, doc.filePath, doc.displayName)
                    },
                    onExportDocument = { doc ->
                        exportingDocument = doc
                        exportCopyLauncher.launch(doc.displayName)
                    },
                    onDeleteDocument = { deletingDocument = it }
                )
            } else {
                // ---------------- WRITTEN NOTES TAB ----------------
                WrittenNotesTab(
                    subjectName = subjectName,
                    notes = notes,
                    filteredNotes = filteredNotes,
                    searchQuery = noteSearchQuery,
                    onSearchChange = { noteSearchQuery = it },
                    onAddNoteClick = { showAddNoteDialog = true },
                    onEditNote = { editingNote = it },
                    onDeleteNote = { deletingNote = it },
                    onOpenPdfAttachment = onOpenPdfAttachment
                )
            }
        }
    }

    // Duplicate PDF Warning ("Already added. Add anyway?")
    val currentDup = pdfImportState.pendingDuplicates.firstOrNull()
    if (currentDup != null) {
        AlertDialog(
            onDismissRequest = { onResolveDuplicatePdf(false) },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Already added. Add anyway?") },
            text = {
                Text(
                    "\"${currentDup.prepared.displayName}\" is identical to a PDF already stored in $subjectName."
                )
            },
            confirmButton = {
                Button(
                    onClick = { onResolveDuplicatePdf(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("duplicate_pdf_add_anyway_button")
                ) {
                    Text("Add anyway")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onResolveDuplicatePdf(false) },
                    modifier = Modifier.testTag("duplicate_pdf_skip_button")
                ) {
                    Text("Skip")
                }
            }
        )
    }

    // Import Error Dialog (Password-protected, File access denied, or Corrupted PDFs)
    if (pdfImportState.importErrors.isNotEmpty() && currentDup == null) {
        val hasAccessError = pdfImportState.importErrors.any {
            it.contains("permission", ignoreCase = true) ||
                it.contains("access denied", ignoreCase = true) ||
                it.contains("security", ignoreCase = true)
        }
        if (hasAccessError) {
            PermissionDeniedDialog(
                title = "File Access Denied",
                message = "StudyVault couldn't read the selected file because access was denied or revoked by your device. You can open Settings to review permissions, or choose another PDF directly.",
                icon = Icons.Default.ErrorOutline,
                alternativeLabel = "Choose another PDF",
                onAlternativeClick = {
                    onClearImportErrors()
                    multiPdfPickerLauncher.launch(arrayOf("application/pdf"))
                },
                onDismiss = onClearImportErrors
            )
        } else {
            AlertDialog(
                onDismissRequest = onClearImportErrors,
                icon = { Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = DangerRed) },
                title = { Text("Could Not Import PDF") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pdfImportState.importErrors.forEach { err ->
                            Text(err, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onClearImportErrors,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                    ) {
                        Text("OK")
                    }
                }
            )
        }
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name (e.g. Term 1, Summaries)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_folder_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (folderName.isNotBlank()) {
                            onCreateFolder(folderName.trim())
                            showCreateFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("confirm_create_folder_button")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Rename Folder Dialog
    renamingFolder?.let { folder ->
        var folderName by remember(folder.id) { mutableStateOf(folder.name) }
        AlertDialog(
            onDismissRequest = { renamingFolder = null },
            title = { Text("Rename Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (folderName.isNotBlank()) {
                            onRenameFolder(folder.id, folderName.trim())
                            renamingFolder = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renamingFolder = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Folder Dialog
    deletingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { deletingFolder = null },
            icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
            title = { Text("Move folder \"${folder.name}\" to Trash?") },
            text = { Text("The folder will move to Trash. PDFs inside it will be kept and moved to Unfiled.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder.id)
                        if (folderFilter is FolderFilter.Folder && (folderFilter as FolderFilter.Folder).folderId == folder.id) {
                            folderFilter = FolderFilter.All
                        }
                        deletingFolder = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingFolder = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Rename PDF Dialog
    renamingDocument?.let { doc ->
        var newName by remember(doc.id) { mutableStateOf(doc.displayName) }
        AlertDialog(
            onDismissRequest = { renamingDocument = null },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Document name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newName.trim()
                        if (trimmed.isNotBlank()) {
                            onRenameDocument(doc.id, trimmed)
                            renamingDocument = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renamingDocument = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Move PDF to Folder Dialog
    movingToFolderDoc?.let { doc ->
        var chosenFolderId by remember(doc.id) { mutableStateOf(doc.folderId) }
        AlertDialog(
            onDismissRequest = { movingToFolderDoc = null },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { chosenFolderId = null }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = chosenFolderId == null,
                            onClick = { chosenFolderId = null },
                            colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unfiled (No folder)", fontWeight = FontWeight.Medium)
                    }
                    folders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { chosenFolderId = folder.id }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = chosenFolderId == folder.id,
                                onClick = { chosenFolderId = folder.id },
                                colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(Icons.Default.Folder, contentDescription = null, tint = WarmAmber, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(folder.name, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMoveDocumentToFolder(doc.id, chosenFolderId)
                        movingToFolderDoc = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Move")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { movingToFolderDoc = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Move PDF to Another Subject Dialog
    movingToSubjectDoc?.let { doc ->
        val otherSubjects = allSubjects.filter { it.id != doc.subjectId }
        var targetSubjectId by remember(doc.id) {
            mutableStateOf(otherSubjects.firstOrNull()?.id)
        }
        AlertDialog(
            onDismissRequest = { movingToSubjectDoc = null },
            title = { Text("Move to Subject") },
            text = {
                if (otherSubjects.isEmpty()) {
                    Text("Create another subject first to move PDFs between subjects.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        otherSubjects.forEach { target ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { targetSubjectId = target.id }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = targetSubjectId == target.id,
                                    onClick = { targetSubjectId = target.id },
                                    colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(target.color))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(target.name, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (otherSubjects.isNotEmpty()) {
                    Button(
                        onClick = {
                            targetSubjectId?.let { sId ->
                                onMoveDocumentToSubject(doc.id, sId)
                                Toast.makeText(context, "Moved \"${doc.displayName}\"", Toast.LENGTH_SHORT).show()
                            }
                            movingToSubjectDoc = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                    ) {
                        Text("Move")
                    }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { movingToSubjectDoc = null }) {
                    Text(if (otherSubjects.isEmpty()) "Close" else "Cancel")
                }
            }
        )
    }

    // Delete PDF Confirm Dialog
    deletingDocument?.let { doc ->
        AlertDialog(
            onDismissRequest = { deletingDocument = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Move \"${doc.displayName}\" to Trash?") },
            text = { Text("This PDF (${StorageManager.formatBytes(doc.sizeBytes)}) will move to Trash. The file stays safe on disk until you delete it forever in Settings > Trash.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDocument(doc.id)
                        deletingDocument = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_delete_pdf_button")
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingDocument = null }) {
                    Text("Keep")
                }
            }
        )
    }

    // Written Notes Add/Edit/Delete Dialogs
    if (showAddNoteDialog) {
        AddEditNoteDialog(
            initialNote = null,
            onDismiss = { showAddNoteDialog = false },
            onConfirm = { title, body, attachments ->
                onAddNote(title, body, attachments)
                showAddNoteDialog = false
            }
        )
    }

    editingNote?.let { note ->
        AddEditNoteDialog(
            initialNote = note,
            onDismiss = { editingNote = null },
            onConfirm = { title, body, attachments ->
                onUpdateNote(note.id, title, body, attachments)
                editingNote = null
            }
        )
    }

    deletingNote?.let { note ->
        DeleteNoteConfirmDialog(
            note = note,
            onDismiss = { deletingNote = null },
            onConfirm = {
                onDeleteNote(note)
                deletingNote = null
            }
        )
    }
}

@Composable
private fun DocumentsLibraryTab(
    subjectName: String,
    documents: List<NoteDocumentEntity>,
    filteredDocuments: List<NoteDocumentEntity>,
    folders: List<NoteFolderEntity>,
    folderMap: Map<Long, NoteFolderEntity>,
    activeFolderFilter: FolderFilter,
    searchQuery: String,
    sortOrder: PdfSortOrder,
    onSearchChange: (String) -> Unit,
    onSortChange: (PdfSortOrder) -> Unit,
    onFolderFilterChange: (FolderFilter) -> Unit,
    onCreateFolderClick: () -> Unit,
    onRenameFolderClick: (NoteFolderEntity) -> Unit,
    onDeleteFolderClick: (NoteFolderEntity) -> Unit,
    onAddPdfClick: () -> Unit,
    onOpenDocument: (NoteDocumentEntity) -> Unit,
    onRenameDocument: (NoteDocumentEntity) -> Unit,
    onMoveToFolder: (NoteDocumentEntity) -> Unit,
    onMoveToSubject: (NoteDocumentEntity) -> Unit,
    onShareDocument: (NoteDocumentEntity) -> Unit,
    onExportDocument: (NoteDocumentEntity) -> Unit,
    onDeleteDocument: (NoteDocumentEntity) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 158.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("pdf_documents_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Search by PDF name
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search PDFs by name...") },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = "Search PDFs", tint = DeepTeal)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("clear_pdf_search_button")
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = DeepTeal,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_search_input")
            )
        }

        // Optional Sort Chips (Newest / Name / Last opened)
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Sort,
                    contentDescription = "Sort by",
                    tint = DeepTeal,
                    modifier = Modifier.size(18.dp)
                )
                PdfSortOrder.entries.forEach { order ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = { onSortChange(order) },
                        label = { Text(order.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TealContainer,
                            selectedLabelColor = DeepTeal
                        ),
                        modifier = Modifier.testTag("sort_chip_${order.name}")
                    )
                }
            }
        }

        // Optional Folders Row
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeFolderFilter is FolderFilter.All,
                    onClick = { onFolderFilterChange(FolderFilter.All) },
                    label = { Text("All (${documents.size})") },
                    leadingIcon = {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberContainer,
                        selectedLabelColor = OnAmberContainer
                    )
                )

                if (folders.isNotEmpty()) {
                    val unfiledCount = documents.count { it.folderId == null }
                    FilterChip(
                        selected = activeFolderFilter is FolderFilter.Unfiled,
                        onClick = { onFolderFilterChange(FolderFilter.Unfiled) },
                        label = { Text("Unfiled ($unfiledCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberContainer,
                            selectedLabelColor = OnAmberContainer
                        )
                    )
                }

                folders.forEach { folder ->
                    var folderMenuOpen by remember { mutableStateOf(false) }
                    val isSelected = activeFolderFilter is FolderFilter.Folder && activeFolderFilter.folderId == folder.id
                    Box {
                        FilterChip(
                            selected = isSelected,
                            onClick = { onFolderFilterChange(FolderFilter.Folder(folder.id)) },
                            label = { Text(folder.name) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = if (isSelected) OnAmberContainer else WarmAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = "Folder options",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { folderMenuOpen = true }
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = OnAmberContainer
                            ),
                            modifier = Modifier.testTag("folder_chip_${folder.id}")
                        )
                        DropdownMenu(
                            expanded = folderMenuOpen,
                            onDismissRequest = { folderMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Rename folder") },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    folderMenuOpen = false
                                    onRenameFolderClick(folder)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete folder", color = DangerRed) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                                onClick = {
                                    folderMenuOpen = false
                                    onDeleteFolderClick(folder)
                                }
                            )
                        }
                    }
                }

                FilterChip(
                    selected = false,
                    onClick = onCreateFolderClick,
                    label = { Text("+ Folder") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        }

        if (documents.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStateView(
                    icon = Icons.Default.PictureAsPdf,
                    title = "No PDFs in $subjectName",
                    message = "Add textbooks, past papers, lecture slides, or study summaries. Multiple PDFs can be selected at once and stored privately offline.",
                    actionLabel = "Add PDF",
                    onActionClick = onAddPdfClick
                )
            }
        } else if (filteredDocuments.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No matching PDFs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Clear the search or switch folders to view your stored documents.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(
                items = filteredDocuments,
                key = { it.id }
            ) { doc ->
                PdfDocumentGridCard(
                    document = doc,
                    folderName = doc.folderId?.let { folderMap[it]?.name },
                    onClick = { onOpenDocument(doc) },
                    onRename = { onRenameDocument(doc) },
                    onMoveToFolder = { onMoveToFolder(doc) },
                    onMoveToSubject = { onMoveToSubject(doc) },
                    onShare = { onShareDocument(doc) },
                    onExportCopy = { onExportDocument(doc) },
                    onDelete = { onDeleteDocument(doc) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PdfDocumentGridCard(
    document: NoteDocumentEntity,
    folderName: String?,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMoveToFolder: () -> Unit,
    onMoveToSubject: () -> Unit,
    onShare: () -> Unit,
    onExportCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverFile = remember(document.coverPath) {
        document.coverPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("pdf_document_card_${document.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Cover thumbnail box (3:4 aspect)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .background(Color(0xFFF1F5F9)),
                contentAlignment = Alignment.Center
            ) {
                if (coverFile != null) {
                    Image(
                        painter = rememberAsyncImagePainter(model = coverFile),
                        contentDescription = "${document.displayName} cover",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            tint = DangerRed.copy(alpha = 0.75f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                // Overflow menu button at top-right (also triggered via long press)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.size(30.dp)
                    ) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(30.dp)
                                .testTag("pdf_card_menu_${document.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Document options",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to folder") },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, tint = WarmAmber) },
                            onClick = {
                                menuExpanded = false
                                onMoveToFolder()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to subject") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                menuExpanded = false
                                onMoveToSubject()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Default.IosShare, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export a copy") },
                            leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                menuExpanded = false
                                onExportCopy()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = DangerRed) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }

                // Resume page badge at bottom-left if already read
                if (document.lastPage > 0) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = DeepTeal.copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = "p. ${document.lastPage + 1} / ${document.pageCount}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Metadata footer
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = document.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    minLines = 2
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${document.pageCount} ${if (document.pageCount == 1) "page" else "pages"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DeepTeal,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = StorageManager.formatBytes(document.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!folderName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = AmberContainer
                    ) {
                        Text(
                            text = folderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = OnAmberContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WrittenNotesTab(
    subjectName: String,
    notes: List<NoteEntity>,
    filteredNotes: List<NoteEntity>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onAddNoteClick: () -> Unit,
    onEditNote: (NoteEntity) -> Unit,
    onDeleteNote: (NoteEntity) -> Unit,
    onOpenPdfAttachment: (noteId: Long, attachment: NoteAttachment) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("notes_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search written notes...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = DeepTeal
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchChange("") },
                            modifier = Modifier.testTag("clear_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = DeepTeal,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("notes_search_input")
            )
        }

        item {
            Text(
                text = if (searchQuery.isBlank()) "Written Notes (${notes.size})" else "Search Results (${filteredNotes.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (notes.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Default.Description,
                    title = "No Written Notes Yet",
                    message = "Capture key formulas, summary sheets, or lecture takeaways for \"$subjectName\".",
                    actionLabel = "Create First Note",
                    onActionClick = onAddNoteClick
                )
            }
        } else if (filteredNotes.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No notes matched \"$searchQuery\"",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Try searching with different terms or clear the search field.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(
                items = filteredNotes,
                key = { it.id }
            ) { note ->
                NoteCard(
                    note = note,
                    onEdit = { onEditNote(note) },
                    onDelete = { onDeleteNote(note) },
                    onOpenPdfAttachment = { attachment ->
                        onOpenPdfAttachment(note.id, attachment)
                    }
                )
            }
        }
    }
}

@Composable
private fun NoteCard(
    note: NoteEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenPdfAttachment: (NoteAttachment) -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val attachments = remember(note.attachmentsJson) { note.getAttachments() }
    val pdfAttachments = remember(attachments) { attachments.filter { it.isPdf() } }

    val formattedDate = remember(note.updatedAt) {
        val formatter = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
        formatter.format(Date(note.updatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (pdfAttachments.size == 1 && note.body.isBlank()) {
                    onOpenPdfAttachment(pdfAttachments.first())
                } else {
                    onEdit()
                }
            }
            .testTag("note_card_${note.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    val hasPdfOnly = pdfAttachments.isNotEmpty() && note.body.isBlank()
                    Surface(
                        modifier = Modifier.size(32.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = if (hasPdfOnly) DangerRed.copy(alpha = 0.1f) else Color(0xFF2563EB).copy(alpha = 0.1f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (hasPdfOnly) Icons.Default.PictureAsPdf else Icons.Default.Description,
                                contentDescription = null,
                                tint = if (hasPdfOnly) DangerRed else Color(0xFF2563EB),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = note.title.ifBlank { "Untitled Note" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("note_options_${note.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Note options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit Note") },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                            modifier = Modifier.testTag("menu_edit_note_${note.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Note", color = DangerRed) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("menu_delete_note_${note.id}")
                        )
                    }
                }
            }

            if (note.body.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (pdfAttachments.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pdfAttachments.forEach { pdf ->
                        val lastPage = remember(pdf.id) { PdfPrefsManager.getLastPage(context, pdf.id) }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenPdfAttachment(pdf) }
                                .testTag("pdf_attachment_card_${pdf.id}"),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PictureAsPdf,
                                    contentDescription = "PDF Document",
                                    tint = DangerRed,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pdf.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val metaText = buildString {
                                        append(StorageManager.formatBytes(pdf.sizeBytes))
                                        if (lastPage > 0) {
                                            append(" • Resume page ${lastPage + 1}")
                                        }
                                    }
                                    Text(
                                        text = metaText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DeepTeal
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Open PDF",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Updated $formattedDate",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

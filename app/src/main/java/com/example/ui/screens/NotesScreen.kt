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
import androidx.compose.foundation.border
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
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PdfPrefsManager
import com.example.data.util.StorageManager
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
    onCreateNote: () -> Unit,
    onOpenNote: (NoteEntity) -> Unit,
    onEditNote: (NoteEntity) -> Unit,
    onDeleteNote: (NoteEntity) -> Unit,
    onOpenPdfAttachment: (noteId: Long, attachment: NoteAttachment) -> Unit = { _, _ -> },
    onLowStorage: (LowStorageCheckResult) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Documents, 1 = Written notes
    var docSearchQuery by remember { mutableStateOf("") }
    var docSortOrder by rememberSaveable { mutableStateOf(PdfSortOrder.NEWEST) }
    var openedFolder by remember { mutableStateOf<FolderFilter?>(null) }

    var noteSearchQuery by remember { mutableStateOf("") }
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

    val folderMap = remember(folders) { folders.associateBy { it.id } }

    // Ensure opened folder resets cleanly to folder list if deleted externally
    val resolvedOpenedFolder = when (val f = openedFolder) {
        is FolderFilter.Folder -> if (folderMap.containsKey(f.folderId)) f else null
        else -> f
    }

    BackHandler {
        if (selectedTab == 0 && resolvedOpenedFolder != null) {
            openedFolder = null
        } else {
            onBack()
        }
    }

    val multiPdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val activeFolderId = (resolvedOpenedFolder as? FolderFilter.Folder)?.folderId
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

    val filteredDocuments = remember(documents, docSearchQuery, docSortOrder, resolvedOpenedFolder) {
        val activeFilter = resolvedOpenedFolder ?: FolderFilter.All
        val byFolder = when (activeFilter) {
            FolderFilter.All -> documents
            FolderFilter.Unfiled -> documents.filter { it.folderId == null }
            is FolderFilter.Folder -> documents.filter { it.folderId == activeFilter.folderId }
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
                val blockText = NoteBlockCodec.extractPlainText(note.getBlocks())
                note.title.contains(noteSearchQuery, ignoreCase = true) ||
                    note.body.contains(noteSearchQuery, ignoreCase = true) ||
                    blockText.contains(noteSearchQuery, ignoreCase = true) ||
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
                        onClick = {
                            if (selectedTab == 0 && resolvedOpenedFolder != null) {
                                openedFolder = null
                            } else {
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("notes_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to subject home"
                        )
                    }
                },
                actions = {},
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
                    onClick = onCreateNote,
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
                    openedFolder = resolvedOpenedFolder,
                    searchQuery = docSearchQuery,
                    sortOrder = docSortOrder,
                    onSearchChange = { docSearchQuery = it },
                    onSortChange = { docSortOrder = it },
                    onOpenFolder = {
                        docSearchQuery = ""
                        openedFolder = it
                    },
                    onBackToFolders = {
                        docSearchQuery = ""
                        openedFolder = null
                    },
                    onCreateFolderClick = { showCreateFolderDialog = true },
                    onRenameFolderClick = { renamingFolder = it },
                    onDeleteFolderClick = { deletingFolder = it },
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
                    onOpenNote = onOpenNote,
                    onEditNote = onEditNote,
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

    // Import Error Dialog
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_folder_input")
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
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("confirm_rename_folder_button")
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
                        if (openedFolder is FolderFilter.Folder &&
                            (openedFolder as FolderFilter.Folder).folderId == folder.id
                        ) {
                            openedFolder = null
                        }
                        deletingFolder = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_delete_folder_button")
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
    openedFolder: FolderFilter?,
    searchQuery: String,
    sortOrder: PdfSortOrder,
    onSearchChange: (String) -> Unit,
    onSortChange: (PdfSortOrder) -> Unit,
    onOpenFolder: (FolderFilter) -> Unit,
    onBackToFolders: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onRenameFolderClick: (NoteFolderEntity) -> Unit,
    onDeleteFolderClick: (NoteFolderEntity) -> Unit,
    onOpenDocument: (NoteDocumentEntity) -> Unit,
    onRenameDocument: (NoteDocumentEntity) -> Unit,
    onMoveToFolder: (NoteDocumentEntity) -> Unit,
    onMoveToSubject: (NoteDocumentEntity) -> Unit,
    onShareDocument: (NoteDocumentEntity) -> Unit,
    onExportDocument: (NoteDocumentEntity) -> Unit,
    onDeleteDocument: (NoteDocumentEntity) -> Unit
) {
    if (openedFolder == null) {
        // Folder list layout (same full-width card layout as SubjectCard on Home)
        val unfiledCount = remember(documents) { documents.count { it.folderId == null } }
        val countByFolderId = remember(documents) {
            documents.filter { it.folderId != null }.groupingBy { it.folderId!! }.eachCount()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pdf_folders_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "folder_all") {
                NotesFolderListRow(
                    title = "All",
                    pdfCount = documents.size,
                    accentColor = DeepTeal,
                    isAllOrUnfiled = true,
                    onClick = { onOpenFolder(FolderFilter.All) },
                    modifier = Modifier.testTag("folder_row_all")
                )
            }

            item(key = "folder_unfiled") {
                NotesFolderListRow(
                    title = "Unfiled",
                    pdfCount = unfiledCount,
                    accentColor = WarmAmber,
                    isAllOrUnfiled = true,
                    onClick = { onOpenFolder(FolderFilter.Unfiled) },
                    modifier = Modifier.testTag("folder_row_unfiled")
                )
            }

            items(
                items = folders,
                key = { it.id }
            ) { folder ->
                NotesFolderListRow(
                    title = folder.name,
                    pdfCount = countByFolderId[folder.id] ?: 0,
                    accentColor = DeepTeal,
                    isAllOrUnfiled = false,
                    onClick = { onOpenFolder(FolderFilter.Folder(folder.id)) },
                    onRename = { onRenameFolderClick(folder) },
                    onDelete = { onDeleteFolderClick(folder) },
                    folderIdForTag = folder.id,
                    modifier = Modifier.testTag("folder_row_${folder.id}")
                )
            }

            item(key = "new_folder_row") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onCreateFolderClick)
                        .testTag("new_folder_row"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(TealContainer.copy(alpha = 0.6f))
                                .border(1.5.dp, DeepTeal, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CreateNewFolder,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "+ New folder",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = DeepTeal.copy(alpha = 0.65f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (documents.isEmpty()) {
                item(key = "documents_empty_box") {
                    EmptyStateView(
                        icon = Icons.Default.PictureAsPdf,
                        title = "No PDFs in $subjectName",
                        message = "Tap Add PDF to start",
                        actionLabel = null,
                        onActionClick = null
                    )
                }
            }
        }
        return
    }

    // Opened folder view: back arrow + folder name, search box, sort chips, and PDF grid
    val openedFolderTitle = when (openedFolder) {
        FolderFilter.All -> "All"
        FolderFilter.Unfiled -> "Unfiled"
        is FolderFilter.Folder -> folderMap[openedFolder.folderId]?.name ?: "Folder"
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 158.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("pdf_documents_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Folder sub-header with back arrow to the folder list
        item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBackToFolders,
                        modifier = Modifier.testTag("folder_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to folders",
                            tint = DeepTeal
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = openedFolderTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("opened_folder_title")
                        )
                        Text(
                            text = "${filteredDocuments.size} ${if (filteredDocuments.size == 1) "PDF" else "PDFs"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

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

        // Sort Chips (Newest / Name / Last opened)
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

        if (filteredDocuments.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (searchQuery.isBlank()) {
                    EmptyStateView(
                        icon = Icons.Default.PictureAsPdf,
                        title = "No PDFs in $openedFolderTitle",
                        message = "Tap Add PDF to start",
                        actionLabel = null,
                        onActionClick = null
                    )
                } else {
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
                                text = "Clear the search to view PDFs in \"$openedFolderTitle\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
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
private fun NotesFolderListRow(
    title: String,
    pdfCount: Int,
    accentColor: Color,
    isAllOrUnfiled: Boolean,
    onClick: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    folderIdForTag: Long? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (!isAllOrUnfiled) menuExpanded = true }
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .border(2.dp, accentColor, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isAllOrUnfiled) Icons.Default.FolderOpen else Icons.Default.Folder,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$pdfCount ${if (pdfCount == 1) "PDF" else "PDFs"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!isAllOrUnfiled && onRename != null && onDelete != null) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag(
                            if (folderIdForTag != null) "folder_options_$folderIdForTag" else "folder_options"
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Folder options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                            },
                            modifier = Modifier.testTag(
                                if (folderIdForTag != null) "menu_rename_folder_$folderIdForTag" else "menu_rename_folder"
                            )
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Trash", color = DangerRed) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag(
                                if (folderIdForTag != null) "menu_delete_folder_$folderIdForTag" else "menu_delete_folder"
                            )
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(18.dp)
            )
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

                // Overflow menu button at top-right with 48.dp interactive target
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                ) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("pdf_card_menu_${document.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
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
    onOpenNote: (NoteEntity) -> Unit,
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
                    message = "Tap Add Note to start writing notes, drawings, or study pages for \"$subjectName\".",
                    actionLabel = null,
                    onActionClick = null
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
                    onOpen = { onOpenNote(note) },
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
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenPdfAttachment: (NoteAttachment) -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val blocks = remember(note.blocksJson, note.body) { note.getBlocks() }
    val previewText = remember(blocks, note.body) {
        NoteBlockCodec.extractPlainText(blocks).ifBlank { note.body }
    }
    val drawingCount = remember(blocks) {
        blocks.count { it is NoteBlock.Drawing && it.strokes.isNotEmpty() }
    }
    val pictureCount = remember(blocks) {
        blocks.count { it is NoteBlock.Picture }
    }
    val attachments = remember(note.attachmentsJson) { note.getAttachments() }
    val pdfAttachments = remember(attachments) { attachments.filter { it.isPdf() } }
    val hasVisualBlocks = drawingCount > 0 || pictureCount > 0

    val formattedDate = remember(note.updatedAt) {
        val formatter = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
        formatter.format(Date(note.updatedAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (pdfAttachments.size == 1 && previewText.isBlank() && !hasVisualBlocks) {
                    onOpenPdfAttachment(pdfAttachments.first())
                } else {
                    onOpen()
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
                    val hasPdfOnly = pdfAttachments.isNotEmpty() && previewText.isBlank() && !hasVisualBlocks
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

            if (previewText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasVisualBlocks) {
                Spacer(modifier = Modifier.height(8.dp))
                val metaParts = buildList {
                    if (drawingCount > 0) add("$drawingCount ${if (drawingCount == 1) "drawing" else "drawings"}")
                    if (pictureCount > 0) add("$pictureCount ${if (pictureCount == 1) "picture" else "pictures"}")
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TealContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DeepTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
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

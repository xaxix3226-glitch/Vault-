package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.QuestionShareManager
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen

private val QUICK_FOLDER_SUGGESTIONS = listOf("Term 1", "June exam", "Trials", "Finals")

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class
)
@Composable
fun PapersScreen(
    subject: SubjectEntity?,
    folders: List<PaperFolderEntity>,
    papers: List<PaperEntity>,
    selectedFolderId: Long?,
    onSelectFolder: (Long) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (Long, String) -> Unit,
    onDeleteFolder: (PaperFolderEntity) -> Unit,
    onBack: () -> Unit,
    onPaperClick: (PaperEntity) -> Unit,
    onAddPaper: (activeFolderId: Long?) -> Unit,
    onRenamePaper: (PaperEntity, String) -> Unit,
    onMovePaperToFolder: (PaperEntity, Long) -> Unit,
    onReplaceMemo: (paperId: Long, memoUri: Uri, onResult: (Result<Unit>) -> Unit) -> Unit,
    onDeletePaper: (PaperEntity) -> Unit,
    onFindQuestions: (PaperEntity) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val subjectName = subject?.name ?: "Subject"

    val effectiveFolder = remember(folders, selectedFolderId) {
        folders.firstOrNull { it.id == selectedFolderId } ?: folders.firstOrNull()
    }

    LaunchedEffect(effectiveFolder?.id, selectedFolderId) {
        if (effectiveFolder != null && selectedFolderId != effectiveFolder.id) {
            onSelectFolder(effectiveFolder.id)
        }
    }

    val paperCountByFolder = remember(papers) {
        papers.groupingBy { it.folderId }.eachCount()
    }

    val folderPapers = remember(papers, effectiveFolder) {
        val fid = effectiveFolder?.id ?: return@remember emptyList()
        papers.filter { it.folderId == fid }
    }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderNameInput by remember { mutableStateOf("") }

    var pendingRenameFolder by remember { mutableStateOf<PaperFolderEntity?>(null) }
    var renameFolderInput by remember { mutableStateOf("") }

    var pendingRenamePaper by remember { mutableStateOf<PaperEntity?>(null) }
    var renamePaperInput by remember { mutableStateOf("") }

    var pendingMovePaper by remember { mutableStateOf<PaperEntity?>(null) }
    var pendingSharePaper by remember { mutableStateOf<PaperEntity?>(null) }
    var pendingReplaceMemoPaperId by remember { mutableStateOf<Long?>(null) }

    val replaceMemoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetPaperId = pendingReplaceMemoPaperId
        pendingReplaceMemoPaperId = null
        if (uri != null && targetPaperId != null) {
            onReplaceMemo(targetPaperId, uri) { result ->
                result.onSuccess {
                    Toast.makeText(context, "Memo updated", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    if (err !is InsufficientStorageException) {
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "Failed to replace memo PDF.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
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
                            text = "Papers",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "$subjectName · ${papers.size} ${if (papers.size == 1) "paper" else "papers"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("papers_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to subject home"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier.testTag("papers_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAddPaper(effectiveFolder?.id) },
                containerColor = DeepTeal,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                icon = {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = "Add paper"
                    )
                },
                text = {
                    Text(
                        text = "Add paper",
                        fontWeight = FontWeight.Bold
                    )
                },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_paper_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (folders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .testTag("papers_empty_folders_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(LightTeal),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = AppIcons.FolderOpen,
                                    contentDescription = null,
                                    tint = DeepTeal,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            Text(
                                text = "Create your first folder",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Group past papers into folders like Term 1, June exam, Trials, or Finals.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                QUICK_FOLDER_SUGGESTIONS.forEach { preset ->
                                    AssistChip(
                                        onClick = { onCreateFolder(preset) },
                                        label = { Text(preset, fontWeight = FontWeight.SemiBold) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = AppIcons.Add,
                                                contentDescription = null,
                                                tint = DeepTeal,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        colors = AssistChipDefaults.assistChipColors(
                                            containerColor = LightTeal.copy(alpha = 0.55f),
                                            labelColor = DeepTeal
                                        ),
                                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.25f))
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Button(
                                onClick = {
                                    newFolderNameInput = ""
                                    showNewFolderDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("empty_create_folder_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("New folder", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "FOLDERS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
                )

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paper_folders_row"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(folders, key = { it.id }) { folder ->
                        val isSelected = effectiveFolder?.id == folder.id
                        val count = paperCountByFolder[folder.id] ?: 0
                        FolderCard(
                            folder = folder,
                            paperCount = count,
                            isSelected = isSelected,
                            onSelect = { onSelectFolder(folder.id) },
                            onRename = {
                                pendingRenameFolder = folder
                                renameFolderInput = folder.name
                            },
                            onDelete = { onDeleteFolder(folder) }
                        )
                    }

                    item(key = "new_folder_card") {
                        NewFolderDashedCard(
                            onClick = {
                                newFolderNameInput = ""
                                showNewFolderDialog = true
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                effectiveFolder?.let { activeFolder ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeFolder.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "${folderPapers.size} ${if (folderPapers.size == 1) "paper" else "papers"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (folderPapers.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .widthIn(max = 520.dp)
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(LightTeal),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Document,
                                            contentDescription = null,
                                            tint = DeepTeal,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Text(
                                        text = "No papers in ${activeFolder.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Add a past paper PDF and optional memo to this folder.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Button(
                                        onClick = { onAddPaper(activeFolder.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add a paper", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("papers_banner_list"),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(folderPapers, key = { it.id }) { paper ->
                                PaperBannerRow(
                                    paper = paper,
                                    onOpen = { onPaperClick(paper) },
                                    onRename = {
                                        pendingRenamePaper = paper
                                        renamePaperInput = paper.name
                                    },
                                    onFindQuestions = { onFindQuestions(paper) },
                                    onMoveToFolder = {
                                        pendingMovePaper = paper
                                    },
                                    onReplaceMemo = {
                                        pendingReplaceMemoPaperId = paper.id
                                        replaceMemoLauncher.launch(arrayOf("application/pdf"))
                                    },
                                    onShare = {
                                        if (paper.hasMemo()) {
                                            pendingSharePaper = paper
                                        } else {
                                            QuestionShareManager.sharePaperDocumentOrStrand(
                                                context = context,
                                                filePath = paper.paperPdfPath,
                                                displayName = paper.name
                                            )
                                        }
                                    },
                                    onMoveToTrash = {
                                        onDeletePaper(paper)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // New Folder Dialog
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_folder_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderNameInput.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateFolder(trimmed)
                            showNewFolderDialog = false
                        }
                    },
                    enabled = newFolderNameInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_create_folder_button")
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

    // Rename Folder Dialog
    pendingRenameFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { pendingRenameFolder = null },
            title = { Text("Rename folder", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameFolderInput,
                    onValueChange = { renameFolderInput = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_folder_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameFolderInput.trim()
                        if (trimmed.isNotBlank()) {
                            onRenameFolder(folder.id, trimmed)
                            pendingRenameFolder = null
                        }
                    },
                    enabled = renameFolderInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRenameFolder = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Rename Paper Dialog
    pendingRenamePaper?.let { paper ->
        AlertDialog(
            onDismissRequest = { pendingRenamePaper = null },
            title = { Text("Rename paper", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renamePaperInput,
                    onValueChange = { renamePaperInput = it },
                    label = { Text("Paper name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_paper_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renamePaperInput.trim()
                        if (trimmed.isNotBlank()) {
                            onRenamePaper(paper, trimmed)
                            pendingRenamePaper = null
                        }
                    },
                    enabled = renamePaperInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRenamePaper = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Move Paper to Folder Dialog
    pendingMovePaper?.let { paper ->
        AlertDialog(
            onDismissRequest = { pendingMovePaper = null },
            title = { Text("Move to folder", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    folders.forEach { targetFolder ->
                        val isCurrent = targetFolder.id == paper.folderId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) LightTeal else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) DeepTeal else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isCurrent) {
                                    onMovePaperToFolder(paper, targetFolder.id)
                                    pendingMovePaper = null
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Folder,
                                        contentDescription = null,
                                        tint = DeepTeal,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = targetFolder.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                                if (isCurrent) {
                                    Text(
                                        text = "Current",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = DeepTeal
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { pendingMovePaper = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Share Paper PDF Options Dialog (shown when paper has a memo)
    pendingSharePaper?.let { paper ->
        AlertDialog(
            onDismissRequest = { pendingSharePaper = null },
            title = { Text("Share \"${paper.name}\"", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            pendingSharePaper = null
                            QuestionShareManager.sharePaperDocumentOrStrand(
                                context = context,
                                filePath = paper.paperPdfPath,
                                displayName = "${paper.name} (Paper)"
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Question paper", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = {
                            val memoPath = paper.memoPdfPath
                            pendingSharePaper = null
                            if (!memoPath.isNullOrBlank()) {
                                QuestionShareManager.sharePaperDocumentOrStrand(
                                    context = context,
                                    filePath = memoPath,
                                    displayName = "${paper.name} (Memo)"
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Memo", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            val paths = listOfNotNull(paper.paperPdfPath, paper.memoPdfPath)
                            pendingSharePaper = null
                            QuestionShareManager.sharePaperDocuments(
                                context = context,
                                filePaths = paths,
                                title = paper.name
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Both", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { pendingSharePaper = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCard(
    folder: PaperFolderEntity,
    paperCount: Int,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    Box {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isSelected) DeepTeal else MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp),
            border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .width(124.dp)
                .height(112.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    onClick = onSelect,
                    onLongClick = { showMenu = true }
                )
                .testTag("paper_folder_card_${folder.id}")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSelected) Color.White.copy(alpha = 0.16f) else LightTeal
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Folder,
                        contentDescription = "${folder.name} folder",
                        tint = if (isSelected) Color.White else DeepTeal,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$paperCount ${if (paperCount == 1) "paper" else "papers"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) {
                            Color.White.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false }
        ) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal) },
                onClick = {
                    showMenu = false
                    onRename()
                }
            )
            DropdownMenuItem(
                text = { Text("Move to Trash", color = DangerRed) },
                leadingIcon = { Icon(AppIcons.DeleteOutline, contentDescription = null, tint = DangerRed) },
                onClick = {
                    showMenu = false
                    onDelete()
                },
                modifier = Modifier.testTag("folder_menu_delete_${folder.id}")
            )
        }
    }
}

@Composable
private fun NewFolderDashedCard(
    onClick: () -> Unit
) {
    val strokeColor = MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .width(124.dp)
            .height(112.dp)
            .clip(RoundedCornerShape(18.dp))
            .drawBehind {
                val stroke = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                        0f
                    )
                )
                drawRoundRect(
                    color = strokeColor,
                    cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                    style = stroke
                )
            }
            .clickable(onClick = onClick)
            .testTag("new_folder_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LightTeal.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = "New folder",
                    tint = DeepTeal,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column {
                Text(
                    text = "New folder",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = DeepTeal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Add group",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PaperBannerRow(
    paper: PaperEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onMoveToFolder: () -> Unit,
    onReplaceMemo: () -> Unit,
    onShare: () -> Unit,
    onMoveToTrash: () -> Unit,
    onFindQuestions: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val hasMemo = paper.hasMemo()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("paper_banner_${paper.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(LightTeal),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Document,
                    contentDescription = null,
                    tint = DeepTeal,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = paper.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (hasMemo) LightSuccess else LightAmber
                ) {
                    Text(
                        text = if (hasMemo) "Memo added" else "No memo",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (hasMemo) SuccessGreen else OnAmberText,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("paper_menu_${paper.id}")
                ) {
                    Icon(
                        imageVector = AppIcons.MoreVert,
                        contentDescription = "More options for ${paper.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Find questions with AI") },
                        leadingIcon = { Icon(AppIcons.Topic, contentDescription = null, tint = DeepTeal) },
                        onClick = {
                            showMenu = false
                            onFindQuestions()
                        },
                        modifier = Modifier.testTag("paper_menu_find_questions_${paper.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal) },
                        onClick = {
                            showMenu = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to folder") },
                        leadingIcon = { Icon(AppIcons.Move, contentDescription = null, tint = DeepTeal) },
                        onClick = {
                            showMenu = false
                            onMoveToFolder()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Replace memo") },
                        leadingIcon = { Icon(AppIcons.Upload, contentDescription = null, tint = DeepTeal) },
                        onClick = {
                            showMenu = false
                            onReplaceMemo()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share") },
                        leadingIcon = { Icon(AppIcons.Share, contentDescription = null, tint = DeepTeal) },
                        onClick = {
                            showMenu = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = DangerRed) },
                        leadingIcon = { Icon(AppIcons.DeleteOutline, contentDescription = null, tint = DangerRed) },
                        onClick = {
                            showMenu = false
                            onMoveToTrash()
                        },
                        modifier = Modifier.testTag("paper_menu_delete_${paper.id}")
                    )
                }
            }
        }
    }
}

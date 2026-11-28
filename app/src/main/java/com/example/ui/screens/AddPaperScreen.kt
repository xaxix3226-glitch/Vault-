package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.MathTextStrandRenderer
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.SavedTextDraft
import com.example.data.util.StorageManager
import com.example.data.util.TextDraftManager
import com.example.ui.components.ImportSourceSelectorDialog
import com.example.ui.components.MathTextEditorPanel
import com.example.ui.components.TextEditorPaneMode
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import com.example.ui.viewmodel.PaperSlotSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class PaperSlotKind {
    NONE,
    PDF,
    IMAGES,
    TEXT
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddPaperScreen(
    subject: SubjectEntity?,
    folders: List<PaperFolderEntity>,
    initialFolderId: Long?,
    onBack: () -> Unit,
    onCreateFolder: (name: String, onCreated: (Long) -> Unit) -> Unit,
    onImportPaper: (
        folderId: Long?,
        paperSource: PaperSlotSource,
        memoSource: PaperSlotSource?,
        name: String,
        compressPdf: Boolean,
        onProgress: (String) -> Unit,
        onResult: (Result<Long>) -> Unit
    ) -> Unit,
    onSavedSuccess: (Long) -> Unit,
    onLowStorage: (LowStorageCheckResult) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subjectId = subject?.id ?: 0L
    val subjectName = subject?.name ?: "Subject"

    // Question paper slot state
    var paperKindName by rememberSaveable { mutableStateOf(PaperSlotKind.NONE.name) }
    var paperUriStrings by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var paperStagedWebp by rememberSaveable { mutableStateOf<String?>(null) }
    var paperStagedCover by rememberSaveable { mutableStateOf<String?>(null) }
    var paperRawText by rememberSaveable { mutableStateOf("") }
    var paperAutoMath by rememberSaveable { mutableStateOf(true) }
    var paperDisplayName by rememberSaveable { mutableStateOf<String?>(null) }
    var paperSize by rememberSaveable { mutableStateOf(0L) }

    // Memo slot state
    var memoKindName by rememberSaveable { mutableStateOf(PaperSlotKind.NONE.name) }
    var memoUriStrings by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var memoStagedWebp by rememberSaveable { mutableStateOf<String?>(null) }
    var memoStagedCover by rememberSaveable { mutableStateOf<String?>(null) }
    var memoRawText by rememberSaveable { mutableStateOf("") }
    var memoAutoMath by rememberSaveable { mutableStateOf(true) }
    var memoDisplayName by rememberSaveable { mutableStateOf<String?>(null) }
    var memoSize by rememberSaveable { mutableStateOf(0L) }

    var paperName by rememberSaveable { mutableStateOf("") }
    var nameEditedManually by rememberSaveable { mutableStateOf(false) }
    var compressPdf by rememberSaveable { mutableStateOf(false) }

    var selectedFolderId by rememberSaveable { mutableStateOf(initialFolderId) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderNameInput by remember { mutableStateOf("") }

    var sourceDialogSlotIsMemo by remember { mutableStateOf<Boolean?>(null) }
    var textEditorSlotIsMemo by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(folders, initialFolderId) {
        val currentValid = selectedFolderId?.let { id -> folders.any { it.id == id } } == true
        if (!currentValid) {
            selectedFolderId = folders.firstOrNull { it.id == initialFolderId }?.id
                ?: folders.firstOrNull()?.id
        }
    }

    var isSaving by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !isSaving && textEditorSlotIsMemo == null) { onBack() }

    fun buildSlotSource(
        kindName: String,
        uris: List<String>,
        stagedWebp: String?,
        stagedCover: String?,
        rawText: String,
        autoMath: Boolean,
        displayName: String?,
        sizeBytes: Long
    ): PaperSlotSource? {
        return when (runCatching { PaperSlotKind.valueOf(kindName) }.getOrDefault(PaperSlotKind.NONE)) {
            PaperSlotKind.NONE -> null
            PaperSlotKind.PDF -> uris.firstOrNull()?.let {
                PaperSlotSource.PdfUri(Uri.parse(it), displayName ?: "document.pdf", sizeBytes)
            }
            PaperSlotKind.IMAGES -> uris.takeIf { it.isNotEmpty() }?.let {
                PaperSlotSource.ImageUris(it.map(Uri::parse), displayName ?: "Images", sizeBytes)
            }
            PaperSlotKind.TEXT -> stagedWebp?.let {
                PaperSlotSource.TextStrand(
                    stagedWebpPath = it,
                    stagedCoverPath = stagedCover,
                    rawText = rawText,
                    autoDetectMath = autoMath,
                    displayName = displayName ?: "Typed text",
                    sizeBytes = sizeBytes
                )
            }
        }
    }

    val paperSource = remember(
        paperKindName, paperUriStrings, paperStagedWebp, paperStagedCover,
        paperRawText, paperAutoMath, paperDisplayName, paperSize
    ) {
        buildSlotSource(
            paperKindName, paperUriStrings, paperStagedWebp, paperStagedCover,
            paperRawText, paperAutoMath, paperDisplayName, paperSize
        )
    }

    val memoSource = remember(
        memoKindName, memoUriStrings, memoStagedWebp, memoStagedCover,
        memoRawText, memoAutoMath, memoDisplayName, memoSize
    ) {
        buildSlotSource(
            memoKindName, memoUriStrings, memoStagedWebp, memoStagedCover,
            memoRawText, memoAutoMath, memoDisplayName, memoSize
        )
    }

    val paperKind = runCatching { PaperSlotKind.valueOf(paperKindName) }.getOrDefault(PaperSlotKind.NONE)
    val memoKind = runCatching { PaperSlotKind.valueOf(memoKindName) }.getOrDefault(PaperSlotKind.NONE)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Add paper",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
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
                        onClick = { if (!isSaving) onBack() },
                        enabled = !isSaving,
                        modifier = Modifier.testTag("add_paper_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to papers"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("add_paper_top_bar")
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isSaving) {
                        Text(
                            text = progressMessage.ifBlank { "Saving paper..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = DeepTeal,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        LinearProgressIndicator(
                            color = DeepTeal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        )
                    }

                    Button(
                        onClick = {
                            val activePaperSource = paperSource ?: return@Button
                            isSaving = true
                            errorMessage = null
                            progressMessage = "Preparing paper..."
                            onImportPaper(
                                selectedFolderId,
                                activePaperSource,
                                memoSource,
                                paperName.trim(),
                                compressPdf,
                                { msg -> progressMessage = msg },
                                { result ->
                                    isSaving = false
                                    result.onSuccess { paperId ->
                                        TextDraftManager.clearDraft(
                                            context,
                                            TextDraftManager.keyForPaperSlot(subjectId, isMemo = false)
                                        )
                                        TextDraftManager.clearDraft(
                                            context,
                                            TextDraftManager.keyForPaperSlot(subjectId, isMemo = true)
                                        )
                                        Toast.makeText(context, "Paper saved", Toast.LENGTH_SHORT).show()
                                        onSavedSuccess(paperId)
                                    }.onFailure { err ->
                                        if (err !is InsufficientStorageException) {
                                            errorMessage = err.localizedMessage ?: "Failed to save paper."
                                        }
                                    }
                                }
                            )
                        },
                        enabled = paperSource != null && !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("save_paper_button")
                    ) {
                        Text(
                            text = if (isSaving) "Saving..." else "Save paper",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Error,
                                contentDescription = null,
                                tint = DangerRed,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // 1. Question Paper picker (PDF, Images, or Type or paste)
                PaperSlotPickerCard(
                    title = "Question paper",
                    requiredBadge = "Required",
                    helperText = "Tap to choose PDF, Images, or Type or paste",
                    slotKind = paperKind,
                    selectedDisplayName = paperDisplayName,
                    selectedSizeBytes = paperSize,
                    isAdded = paperSource != null,
                    enabled = !isSaving,
                    onPickClick = { sourceDialogSlotIsMemo = false },
                    onClearClick = null,
                    modifier = Modifier.testTag("pick_paper_pdf_button")
                )

                // 2. Memo picker (optional: PDF, Images, or Type or paste)
                PaperSlotPickerCard(
                    title = "Memo (optional)",
                    requiredBadge = null,
                    helperText = "Optional — PDF, Images, or Type or paste",
                    slotKind = memoKind,
                    selectedDisplayName = memoDisplayName,
                    selectedSizeBytes = memoSize,
                    isAdded = memoSource != null,
                    enabled = !isSaving,
                    onPickClick = { sourceDialogSlotIsMemo = true },
                    onClearClick = if (memoSource != null) {
                        {
                            memoKindName = PaperSlotKind.NONE.name
                            memoUriStrings = emptyList()
                            memoStagedWebp = null
                            memoStagedCover = null
                            memoRawText = ""
                            memoDisplayName = null
                            memoSize = 0L
                        }
                    } else null,
                    modifier = Modifier.testTag("pick_memo_pdf_button")
                )

                // 3. Compress PDF option (when paper is a PDF or not yet picked)
                if (paperKind == PaperSlotKind.PDF || paperKind == PaperSlotKind.NONE) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Compress paper PDF",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Saves storage; keeps original safely in Trash.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = compressPdf,
                                onCheckedChange = { if (!isSaving) compressPdf = it },
                                colors = SwitchDefaults.colors(checkedTrackColor = DeepTeal),
                                modifier = Modifier.testTag("compress_paper_switch")
                            )
                        }
                    }
                }

                // 4. Details: Name & Folder only
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OutlinedTextField(
                            value = paperName,
                            onValueChange = {
                                paperName = it
                                nameEditedManually = true
                            },
                            label = { Text("Name") },
                            placeholder = { Text("e.g. November 2020 Paper 1") },
                            singleLine = true,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("paper_name_input")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Folder",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("paper_folder_chips"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                folders.forEach { folder ->
                                    val isSel = selectedFolderId == folder.id
                                    FilterChip(
                                        selected = isSel,
                                        onClick = { if (!isSaving) selectedFolderId = folder.id },
                                        enabled = !isSaving,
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
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    )
                                }

                                AssistChip(
                                    onClick = {
                                        if (!isSaving) {
                                            newFolderNameInput = ""
                                            showNewFolderDialog = true
                                        }
                                    },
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
                                    modifier = Modifier.heightIn(min = 38.dp)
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
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // Source selector dialog for Question paper or Memo
    val dialogSlotIsMemo = sourceDialogSlotIsMemo
    if (dialogSlotIsMemo != null) {
        ImportSourceSelectorDialog(
            slotTitle = if (dialogSlotIsMemo) "Memo" else "Question paper",
            onDismiss = { sourceDialogSlotIsMemo = null },
            onDocumentsSelected = { uris, isPdf ->
                sourceDialogSlotIsMemo = null
                if (uris.isEmpty()) return@ImportSourceSelectorDialog
                if (isPdf) {
                    val uri = uris.first()
                    val display = NoteAttachmentManager.resolvePdfDisplayName(context, uri)
                    val size = StorageManager.estimateUriSizeBytes(context, listOf(uri))
                    if (dialogSlotIsMemo) {
                        memoKindName = PaperSlotKind.PDF.name
                        memoUriStrings = listOf(uri.toString())
                        memoStagedWebp = null
                        memoStagedCover = null
                        memoDisplayName = display
                        memoSize = size
                    } else {
                        paperKindName = PaperSlotKind.PDF.name
                        paperUriStrings = listOf(uri.toString())
                        paperStagedWebp = null
                        paperStagedCover = null
                        paperDisplayName = display
                        paperSize = size
                        if (!nameEditedManually || paperName.isBlank()) {
                            paperName = cleanPdfDisplayTitle(display)
                        }
                    }
                } else {
                    val display = "Images (${uris.size} ${if (uris.size == 1) "page" else "pages"})"
                    val size = StorageManager.estimateUriSizeBytes(context, uris)
                    if (dialogSlotIsMemo) {
                        memoKindName = PaperSlotKind.IMAGES.name
                        memoUriStrings = uris.map { it.toString() }
                        memoStagedWebp = null
                        memoStagedCover = null
                        memoDisplayName = display
                        memoSize = size
                    } else {
                        paperKindName = PaperSlotKind.IMAGES.name
                        paperUriStrings = uris.map { it.toString() }
                        paperStagedWebp = null
                        paperStagedCover = null
                        paperDisplayName = display
                        paperSize = size
                        if (!nameEditedManually || paperName.isBlank()) {
                            paperName = display
                        }
                    }
                }
                errorMessage = null
            },
            onTypeOrPaste = {
                sourceDialogSlotIsMemo = null
                textEditorSlotIsMemo = dialogSlotIsMemo
            },
            typeOrPasteSubtitle = if (dialogSlotIsMemo) {
                "Type or paste memo text & maths"
            } else {
                "Type or paste paper text & maths"
            },
            onImportError = { msg ->
                sourceDialogSlotIsMemo = null
                errorMessage = msg
            }
        )
    }

    // Full-screen offline Type or Paste editor dialog for Question paper or Memo
    val editorIsMemo = textEditorSlotIsMemo
    if (editorIsMemo != null) {
        PaperTextSlotEditorDialog(
            subjectId = subjectId,
            isMemo = editorIsMemo,
            initialText = if (editorIsMemo) memoRawText else paperRawText,
            initialAutoDetectMath = if (editorIsMemo) memoAutoMath else paperAutoMath,
            onDismiss = { textEditorSlotIsMemo = null },
            onLowStorage = onLowStorage,
            onConfirmed = { stagedWebpPath, stagedCoverPath, rawText, autoMath, byteSize ->
                val labelText = suggestPaperTitleFromText(rawText, editorIsMemo)
                if (editorIsMemo) {
                    memoKindName = PaperSlotKind.TEXT.name
                    memoUriStrings = emptyList()
                    memoStagedWebp = stagedWebpPath
                    memoStagedCover = stagedCoverPath
                    memoRawText = rawText
                    memoAutoMath = autoMath
                    memoDisplayName = "Typed memo"
                    memoSize = byteSize
                } else {
                    paperKindName = PaperSlotKind.TEXT.name
                    paperUriStrings = emptyList()
                    paperStagedWebp = stagedWebpPath
                    paperStagedCover = stagedCoverPath
                    paperRawText = rawText
                    paperAutoMath = autoMath
                    paperDisplayName = "Typed paper"
                    paperSize = byteSize
                    if (!nameEditedManually || paperName.isBlank()) {
                        paperName = labelText
                    }
                }
                errorMessage = null
                textEditorSlotIsMemo = null
            }
        )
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
                                selectedFolderId = createdId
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaperTextSlotEditorDialog(
    subjectId: Long,
    isMemo: Boolean,
    initialText: String,
    initialAutoDetectMath: Boolean,
    onDismiss: () -> Unit,
    onLowStorage: (LowStorageCheckResult) -> Unit,
    onConfirmed: (
        stagedWebpPath: String,
        stagedCoverPath: String?,
        rawText: String,
        autoDetectMath: Boolean,
        byteSize: Long
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draftKey = remember(subjectId, isMemo) {
        TextDraftManager.keyForPaperSlot(subjectId, isMemo)
    }

    val loadedDraft = remember(draftKey, initialText) {
        if (initialText.isNotBlank()) null
        else TextDraftManager.loadDraft(context, draftKey)
    }

    var textFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = initialText.ifBlank { loadedDraft?.questionText.orEmpty() }
            )
        )
    }
    var autoDetectMath by remember {
        mutableStateOf(
            if (initialText.isNotBlank()) initialAutoDetectMath
            else loadedDraft?.autoDetectMath ?: initialAutoDetectMath
        )
    }
    var joinBrokenLines by remember { mutableStateOf(loadedDraft?.joinBrokenLines ?: true) }
    var showAsPlainText by remember { mutableStateOf(loadedDraft?.showAsPlainText ?: false) }
    var headerRowEnabled by remember { mutableStateOf(loadedDraft?.headerRowEnabled ?: false) }
    var paneMode by remember { mutableStateOf(TextEditorPaneMode.EDIT) }
    var isRendering by remember { mutableStateOf(false) }

    LaunchedEffect(
        textFieldValue.text,
        autoDetectMath,
        joinBrokenLines,
        showAsPlainText,
        headerRowEnabled
    ) {
        delay(250L)
        TextDraftManager.saveDraft(
            context = context,
            key = draftKey,
            draft = SavedTextDraft(
                questionText = textFieldValue.text,
                answerText = "",
                autoDetectMath = autoDetectMath,
                joinBrokenLines = joinBrokenLines,
                showAsPlainText = showAsPlainText,
                headerRowEnabled = headerRowEnabled
            )
        )
    }

    Dialog(
        onDismissRequest = { if (!isRendering) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (isMemo) "Type or paste memo" else "Type or paste paper",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = { if (!isRendering) onDismiss() },
                            enabled = !isRendering,
                            modifier = Modifier.testTag("paper_text_editor_close")
                        ) {
                            Icon(AppIcons.Close, contentDescription = "Close editor")
                        }
                    },
                    actions = {
                        Button(
                            onClick = {
                                if (isRendering || textFieldValue.text.isBlank()) return@Button
                                if (textFieldValue.text.length > com.example.data.util.TextNormalizationUtils.MAX_TEXT_PAGE_CHARS) {
                                    Toast.makeText(
                                        context,
                                        "Page limit is ${com.example.data.util.TextNormalizationUtils.MAX_TEXT_PAGE_CHARS} characters.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    return@Button
                                }
                                scope.launch {
                                    val check = StorageManager.checkFreeSpace(context, 4L * 1024L * 1024L)
                                    if (!check.hasEnoughSpace) {
                                        onLowStorage(check)
                                        return@launch
                                    }
                                    isRendering = true
                                    val stageDir = File(context.cacheDir, "text_paper_stage").apply { mkdirs() }
                                    val stageCoversDir = File(stageDir, "covers").apply { mkdirs() }
                                    val rendered = MathTextStrandRenderer.renderTextToWebP(
                                        context = context,
                                        rawText = textFieldValue.text,
                                        autoDetectMath = autoDetectMath,
                                        targetDir = stageDir,
                                        prefix = if (isMemo) "stage_memo" else "stage_paper",
                                        coversDir = stageCoversDir,
                                        showAsPlainText = showAsPlainText,
                                        headerRowEnabled = headerRowEnabled,
                                        isAnswerPage = isMemo
                                    )
                                    isRendering = false
                                    rendered.onSuccess { res ->
                                        onConfirmed(
                                            res.filePath,
                                            res.coverPath,
                                            textFieldValue.text,
                                            autoDetectMath,
                                            res.sizeBytes
                                        )
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            err.localizedMessage ?: "Failed to render text.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            enabled = textFieldValue.text.isNotBlank() && !isRendering,
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .heightIn(min = 48.dp)
                                .testTag("paper_text_editor_done_button")
                        ) {
                            if (isRendering) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Text("Use text", fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            val slotNotices = remember(textFieldValue.text, showAsPlainText) {
                if (showAsPlainText || textFieldValue.text.isBlank()) emptyList()
                else com.example.data.util.ExamQuestionParser.parseExamDocument(textFieldValue.text).numberingNotices
            }
            MathTextEditorPanel(
                value = textFieldValue,
                onValueChange = { textFieldValue = it },
                autoDetectMath = autoDetectMath,
                onAutoDetectMathChange = { autoDetectMath = it },
                mode = paneMode,
                onModeChange = { paneMode = it },
                placeholderText = if (isMemo) {
                    "Type or paste marking guidelines & solutions..."
                } else {
                    "Type or paste the exam paper text & maths..."
                },
                joinBrokenLines = joinBrokenLines,
                onJoinBrokenLinesChange = { joinBrokenLines = it },
                showAsPlainText = showAsPlainText,
                onShowAsPlainTextChange = { showAsPlainText = it },
                headerRowEnabled = headerRowEnabled,
                onHeaderRowEnabledChange = { headerRowEnabled = it },
                numberingNotices = slotNotices,
                isAnswerTab = isMemo,
                historyResetKey = draftKey,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }
}

private fun suggestPaperTitleFromText(rawText: String, isMemo: Boolean): String {
    val firstLine = rawText.lineSequence()
        .map { it.trim().replace("$", "").replace("\\", "") }
        .firstOrNull { it.isNotBlank() }
        ?: return if (isMemo) "Typed memo" else "Typed paper"
    val clipped = if (firstLine.length > 42) firstLine.take(42).trim() else firstLine
    return clipped.ifBlank { if (isMemo) "Typed memo" else "Typed paper" }
}

private fun cleanPdfDisplayTitle(displayName: String): String {
    return displayName
        .removeSuffix(".pdf")
        .removeSuffix(".PDF")
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
}

@Composable
private fun PaperSlotPickerCard(
    title: String,
    requiredBadge: String?,
    helperText: String,
    slotKind: PaperSlotKind,
    selectedDisplayName: String?,
    selectedSizeBytes: Long,
    isAdded: Boolean,
    enabled: Boolean,
    onPickClick: () -> Unit,
    onClearClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val leadingIcon = when {
        isAdded -> AppIcons.CheckCircle
        slotKind == PaperSlotKind.TEXT -> AppIcons.Edit
        slotKind == PaperSlotKind.IMAGES -> AppIcons.Image
        else -> AppIcons.Pdf
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (isAdded) DeepTeal.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onPickClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isAdded) LightSuccess else LightTeal,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = if (isAdded) SuccessGreen else DeepTeal,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (requiredBadge != null && !isAdded) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = LightAmber
                        ) {
                            Text(
                                text = requiredBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isAdded && !selectedDisplayName.isNullOrBlank()) {
                        val sizePart = if (selectedSizeBytes > 0L) " · ${StorageManager.formatBytes(selectedSizeBytes)}" else ""
                        "$selectedDisplayName$sizePart"
                    } else {
                        helperText
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onClearClick != null) {
                IconButton(
                    onClick = onClearClick,
                    enabled = enabled,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Clear selected memo",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

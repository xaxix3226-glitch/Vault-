package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.LowStorageCheckResult
import com.example.data.util.ReferenceSheetStorage
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal
import com.example.ui.theme.TealContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class ReferenceSheetDraft(
    val sheetId: Long?,
    val initialName: String,
    val initialAllTopics: Boolean,
    val initialTopicIds: List<Long>,
    val initialImagePaths: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReferenceSheetsScreen(
    subject: SubjectEntity?,
    sheets: List<ReferenceSheetEntity>,
    topics: List<TopicEntity>,
    onBack: () -> Unit,
    onImportImages: suspend (List<Uri>) -> Result<List<String>>,
    onCreateSheet: (name: String, allTopics: Boolean, topicIds: List<Long>, imagePaths: List<String>) -> Unit,
    onUpdateSheet: (sheetId: Long, name: String, allTopics: Boolean, topicIds: List<Long>, imagePaths: List<String>) -> Unit,
    onRenameSheet: (sheetId: Long, newName: String) -> Unit,
    onDeleteSheet: (sheetId: Long) -> Unit,
    onLowStorage: (LowStorageCheckResult) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showPickSourceDialog by remember { mutableStateOf(false) }
    var isAppendingToEditor by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var activeDraft by remember { mutableStateOf<ReferenceSheetDraft?>(null) }
    var editorAddedPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var renamingSheet by remember { mutableStateOf<ReferenceSheetEntity?>(null) }

    fun handlePickedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            isImporting = true
            val res = onImportImages(uris)
            isImporting = false
            res.onSuccess { paths ->
                if (paths.isEmpty()) return@onSuccess
                if (isAppendingToEditor && activeDraft != null) {
                    editorAddedPaths = editorAddedPaths + paths
                } else {
                    activeDraft = ReferenceSheetDraft(
                        sheetId = null,
                        initialName = "Formula sheet",
                        initialAllTopics = true,
                        initialTopicIds = emptyList(),
                        initialImagePaths = paths
                    )
                    editorAddedPaths = emptyList()
                }
            }.onFailure { err ->
                if (err is InsufficientStorageException) {
                    onLowStorage(err.checkResult)
                } else {
                    Toast.makeText(
                        context,
                        err.localizedMessage ?: "Could not import selected image(s).",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        handlePickedUris(uris)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        handlePickedUris(uris)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Reference sheets",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subject?.name ?: "Subject",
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
                        modifier = Modifier.testTag("ref_sheets_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("ref_sheets_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    isAppendingToEditor = false
                    showPickSourceDialog = true
                },
                containerColor = DeepTeal,
                contentColor = Color.White,
                icon = {
                    Icon(
                        imageVector = AppIcons.AddPhoto,
                        contentDescription = null
                    )
                },
                text = { Text("Add reference sheet", fontWeight = FontWeight.Bold) },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_reference_sheet_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (sheets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("ref_sheets_empty_container"),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStateView(
                        icon = AppIcons.Functions,
                        title = "No reference sheets yet",
                        message = "Add formula sheets, data booklets, or quick summaries to open as a movable panel while practising.",
                        actionLabel = "Add reference sheet",
                        onActionClick = {
                            isAppendingToEditor = false
                            showPickSourceDialog = true
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("ref_sheets_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = sheets,
                        key = { it.id }
                    ) { sheet ->
                        ReferenceSheetCard(
                            sheet = sheet,
                            topics = topics,
                            onClick = {
                                editorAddedPaths = emptyList()
                                activeDraft = ReferenceSheetDraft(
                                    sheetId = sheet.id,
                                    initialName = sheet.name,
                                    initialAllTopics = sheet.allTopics,
                                    initialTopicIds = sheet.getTopicIds(),
                                    initialImagePaths = sheet.getImagePaths()
                                )
                            },
                            onRename = { renamingSheet = sheet },
                            onDelete = { onDeleteSheet(sheet.id) }
                        )
                    }
                    item {
                        Text(
                            text = "These show in the three-dot menu while practising, for the topics you choose.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (isImporting) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = DeepTeal
                        )
                        Text(
                            text = "Preparing images...",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (showPickSourceDialog) {
        AlertDialog(
            onDismissRequest = { showPickSourceDialog = false },
            title = { Text("Select images", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pick one or more formula sheet photos or images.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            showPickSourceDialog = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ref_sheet_pick_photos_button")
                    ) {
                        Icon(AppIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose photos", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            showPickSourceDialog = false
                            documentPickerLauncher.launch(arrayOf("image/*"))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("ref_sheet_pick_files_button")
                    ) {
                        Icon(AppIcons.FolderOpen, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose from files", color = DeepTeal, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showPickSourceDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.testTag("ref_sheet_source_dialog")
        )
    }

    activeDraft?.let { draft ->
        ReferenceSheetEditorScreen(
            subjectName = subject?.name ?: "Subject",
            draft = draft,
            appendedPaths = editorAddedPaths,
            onConsumeAppendedPaths = { editorAddedPaths = emptyList() },
            topics = topics,
            isImporting = isImporting,
            onRequestAddImages = {
                isAppendingToEditor = true
                showPickSourceDialog = true
            },
            onDismiss = {
                activeDraft = null
                editorAddedPaths = emptyList()
            },
            onSave = { name, allTopics, selectedTopicIds, orderedPaths ->
                if (draft.sheetId == null) {
                    onCreateSheet(name, allTopics, selectedTopicIds, orderedPaths)
                } else {
                    onUpdateSheet(draft.sheetId, name, allTopics, selectedTopicIds, orderedPaths)
                }
                activeDraft = null
                editorAddedPaths = emptyList()
            }
        )
    }

    renamingSheet?.let { sheet ->
        var text by remember(sheet.id) { mutableStateOf(sheet.name) }
        AlertDialog(
            onDismissRequest = { renamingSheet = null },
            title = { Text("Rename reference sheet", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ref_sheet_rename_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = text.trim()
                        if (trimmed.isNotEmpty()) {
                            onRenameSheet(sheet.id, trimmed)
                            renamingSheet = null
                        }
                    },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ref_sheet_rename_confirm")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingSheet = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun ReferenceSheetCard(
    sheet: ReferenceSheetEntity,
    topics: List<TopicEntity>,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val paths = remember(sheet.imagePathsJson) { sheet.getImagePaths() }
    val topicIds = remember(sheet.topicIdsJson) { sheet.getTopicIds() }
    val activeTopicIds = remember(topics) { topics.map { it.id }.toSet() }
    val matchedTopicCount = remember(topicIds, activeTopicIds) {
        topicIds.count { it in activeTopicIds }
    }
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbBitmap by produceState<Bitmap?>(initialValue = null, paths.firstOrNull()) {
        val rel = paths.firstOrNull()
        value = if (rel != null) {
            withContext(Dispatchers.IO) {
                ReferenceSheetStorage.decodeSampledBitmap(context, rel, 240)
            }
        } else null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("ref_sheet_card_${sheet.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val bmp = thumbBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = sheet.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(TealContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Functions,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sheet.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val scopeLabel = if (sheet.allTopics) {
                    "All topics"
                } else {
                    "$matchedTopicCount ${if (matchedTopicCount == 1) "topic" else "topics"}"
                }
                Text(
                    text = "${paths.size} ${if (paths.size == 1) "image" else "images"} · $scopeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ref_sheet_menu_${sheet.id}")
                ) {
                    Icon(
                        imageVector = AppIcons.MoreVert,
                        contentDescription = "Sheet options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = {
                            Icon(AppIcons.Edit, contentDescription = null, tint = DeepTeal)
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("ref_sheet_menu_rename_${sheet.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Trash", color = DangerRed) },
                        leadingIcon = {
                            Icon(AppIcons.Delete, contentDescription = null, tint = DangerRed)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("ref_sheet_menu_delete_${sheet.id}")
                    )
                }
            }
        }
    }
}

private data class IndexedImageEntry(
    val key: String,
    val relPath: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReferenceSheetEditorScreen(
    subjectName: String,
    draft: ReferenceSheetDraft,
    appendedPaths: List<String>,
    onConsumeAppendedPaths: () -> Unit,
    topics: List<TopicEntity>,
    isImporting: Boolean,
    onRequestAddImages: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, allTopics: Boolean, selectedTopicIds: List<Long>, orderedPaths: List<String>) -> Unit
) {
    BackHandler { onDismiss() }

    var name by remember(draft.sheetId, draft.initialName) { mutableStateOf(draft.initialName) }
    var allTopics by remember(draft.sheetId, draft.initialAllTopics) { mutableStateOf(draft.initialAllTopics) }
    var selectedTopicIds by remember(draft.sheetId, draft.initialTopicIds) {
        mutableStateOf(draft.initialTopicIds.toSet())
    }

    var keyCounter by remember(draft.sheetId) { mutableStateOf(draft.initialImagePaths.size) }
    val imageEntries = remember(draft.sheetId, draft.initialImagePaths) {
        mutableStateListOf<IndexedImageEntry>().apply {
            draft.initialImagePaths.forEachIndexed { idx, path ->
                add(IndexedImageEntry(key = "${idx}_$path", relPath = path))
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(appendedPaths) {
        if (appendedPaths.isNotEmpty()) {
            appendedPaths.forEach { path ->
                val key = "${keyCounter++}_$path"
                imageEntries.add(IndexedImageEntry(key = key, relPath = path))
            }
            onConsumeAppendedPaths()
        }
    }

    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragTranslation by remember { mutableStateOf(Offset.Zero) }
    val itemBoundsMap = remember { mutableStateMapOf<String, Rect>() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (draft.sheetId == null) "New reference sheet" else "Edit reference sheet",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = subjectName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ref_sheet_editor_close")
                        ) {
                            Icon(AppIcons.Back, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = {
                                val resolvedName = name.trim().ifBlank { "Formula sheet" }
                                onSave(
                                    resolvedName,
                                    allTopics,
                                    if (allTopics) emptyList() else selectedTopicIds.toList(),
                                    imageEntries.map { it.relPath }
                                )
                            },
                            enabled = imageEntries.isNotEmpty() && !isImporting,
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("sheet_editor_save_button")
                        ) {
                            Text("Save reference sheet", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("ref_sheet_editor_dialog")
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Name",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("Formula sheet") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_editor_name_input")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (imageEntries.size > 1) "Images (drag to reorder)" else "Images",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    if (imageEntries.isEmpty()) {
                        Text(
                            text = "Add at least one image before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRed
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val updatedBounds = rememberUpdatedState(itemBoundsMap.toMap())
                        imageEntries.toList().forEachIndexed { idx, entry ->
                            val isDragging = draggingKey == entry.key
                            Box(
                                modifier = Modifier
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .graphicsLayer {
                                        if (isDragging) {
                                            translationX = dragTranslation.x
                                            scaleX = 1.04f
                                            scaleY = 1.04f
                                        }
                                    }
                                    .onGloballyPositioned { coords ->
                                        itemBoundsMap[entry.key] = coords.boundsInParent()
                                    }
                                    .then(
                                        if (imageEntries.size > 1) {
                                            Modifier.pointerInput(entry.key) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        draggingKey = entry.key
                                                        dragTranslation = Offset.Zero
                                                    },
                                                    onDragCancel = {
                                                        draggingKey = null
                                                        dragTranslation = Offset.Zero
                                                    },
                                                    onDragEnd = {
                                                        draggingKey = null
                                                        dragTranslation = Offset.Zero
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragTranslation += dragAmount
                                                        val currentIdx = imageEntries.indexOfFirst { it.key == entry.key }
                                                        val bounds = updatedBounds.value[entry.key]
                                                        if (currentIdx >= 0 && bounds != null) {
                                                            val draggedCenter = Offset(
                                                                bounds.center.x + dragTranslation.x,
                                                                bounds.center.y
                                                            )
                                                            val target = updatedBounds.value.entries.firstOrNull { (otherKey, otherRect) ->
                                                                otherKey != entry.key &&
                                                                    otherRect.contains(draggedCenter) &&
                                                                    imageEntries.any { it.key == otherKey }
                                                            }
                                                            if (target != null) {
                                                                val targetIdx = imageEntries.indexOfFirst { it.key == target.key }
                                                                if (targetIdx >= 0 && targetIdx != currentIdx) {
                                                                    val moved = imageEntries.removeAt(currentIdx)
                                                                    imageEntries.add(targetIdx, moved)
                                                                    dragTranslation = Offset(
                                                                        dragTranslation.x - (target.value.center.x - bounds.center.x),
                                                                        dragTranslation.y
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        } else Modifier
                                    )
                            ) {
                                EditorThumbnailCard(
                                    index = idx,
                                    relPath = entry.relPath,
                                    isDragging = isDragging,
                                    onRemove = {
                                        val curIdx = imageEntries.indexOfFirst { it.key == entry.key }
                                        if (curIdx >= 0) {
                                            imageEntries.removeAt(curIdx)
                                        }
                                    }
                                )
                            }
                        }

                        // "+" add image card at the end of the horizontal strip
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .size(width = 96.dp, height = 132.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isImporting, onClick = onRequestAddImages)
                                .testTag("sheet_editor_add_images_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AppIcons.Add,
                                    contentDescription = "Add images",
                                    tint = DeepTeal,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Show it in",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable { allTopics = !allTopics }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "All topics",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (allTopics) "Available across every topic in this subject" else "Choose which topics show this sheet",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = allTopics,
                                onCheckedChange = { allTopics = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = DeepTeal
                                ),
                                modifier = Modifier.testTag("sheet_editor_all_topics_switch")
                            )
                        }
                    }

                    if (!allTopics) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (topics.isEmpty()) {
                                    Text(
                                        text = "No topics in this subject yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                } else {
                                    topics.forEach { topic ->
                                        val isChecked = topic.id in selectedTopicIds
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    selectedTopicIds = if (isChecked) {
                                                        selectedTopicIds - topic.id
                                                    } else {
                                                        selectedTopicIds + topic.id
                                                    }
                                                }
                                                .padding(horizontal = 4.dp)
                                                .testTag("sheet_topic_row_${topic.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                onCheckedChange = { checked ->
                                                    selectedTopicIds = if (checked) {
                                                        selectedTopicIds + topic.id
                                                    } else {
                                                        selectedTopicIds - topic.id
                                                    }
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = DeepTeal),
                                                modifier = Modifier.testTag("sheet_topic_checkbox_${topic.id}")
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = topic.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorThumbnailCard(
    index: Int,
    relPath: String,
    isDragging: Boolean,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    val thumbBitmap by produceState<Bitmap?>(initialValue = null, relPath) {
        value = withContext(Dispatchers.IO) {
            ReferenceSheetStorage.decodeSampledBitmap(context, relPath, 240)
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = if (isDragging) 8.dp else 1.dp,
        border = BorderStroke(
            width = if (isDragging) 2.dp else 1.dp,
            color = if (isDragging) DeepTeal else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .size(width = 96.dp, height = 132.dp)
            .testTag("sheet_editor_image_row_$index")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = thumbBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Image ${index + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Order badge ("1", "2", ...) at top-end
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Accessible 48dp touch-target remove button at top-start
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clickable(onClick = onRemove)
                    .testTag("sheet_remove_image_$index"),
                contentAlignment = Alignment.TopStart
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .padding(6.dp)
                        .size(22.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Remove image ${index + 1}",
                            tint = DangerRed,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.entity.DrawingToolType
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteDrawingColorPalette
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NotePenSize
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.NoteDraftManager
import com.example.data.util.NotePdfExporter
import com.example.data.util.NotePictureStorage
import com.example.data.util.NoteReadingPrefs
import com.example.data.util.PdfPrefsManager
import com.example.data.util.SavedNoteDraft
import com.example.data.util.StorageManager
import com.example.ui.components.DeleteNoteConfirmDialog
import com.example.ui.components.NoteDrawingBlockCard
import com.example.ui.components.NoteEditableTextBlockCard
import com.example.ui.components.NotePictureBlockCard
import com.example.ui.components.NotePictureFullscreenViewerDialog
import com.example.ui.components.NoteReadingTextBlockView
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_NOTE_UNDO_STEPS = 50

private data class NoteEditorSnapshot(
    val title: String,
    val blocks: List<NoteBlock>,
    val attachments: List<NoteAttachment>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    subjectId: Long,
    subjectName: String,
    initialNoteId: Long?,
    existingNote: NoteEntity?,
    initialStartInEditMode: Boolean,
    onSaveNote: suspend (noteId: Long?, title: String, blocks: List<NoteBlock>, attachments: List<NoteAttachment>) -> Long,
    onDeleteNote: (noteId: Long) -> Unit,
    onOpenPdfAttachment: (noteId: Long, attachment: NoteAttachment) -> Unit,
    onBack: () -> Unit,
    onMovePictureToTrash: suspend (NoteBlock.Picture) -> Long = { 0L },
    onUndoTrashedPicture: suspend (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var persistedNoteId by rememberSaveable { mutableStateOf(initialNoteId) }
    var isEditing by rememberSaveable { mutableStateOf(initialStartInEditMode) }
    var initializedFromNote by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf("") }
    var blocks by remember { mutableStateOf<List<NoteBlock>>(listOf(NoteBlock.Text(text = ""))) }
    var attachments by remember { mutableStateOf<List<NoteAttachment>>(emptyList()) }

    val textFieldStates = remember { mutableStateMapOf<String, TextFieldValue>() }
    var focusedTextBlockId by remember { mutableStateOf<String?>(null) }

    // 50-step Undo/Redo history
    var undoStack by remember { mutableStateOf<List<NoteEditorSnapshot>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<NoteEditorSnapshot>>(emptyList()) }
    var lastTypingSnapshotAt by remember { mutableLongStateOf(0L) }
    var editRevision by remember { mutableIntStateOf(0) }
    var lastPersistedRevision by remember { mutableIntStateOf(0) }

    // Drawing tool state shared cleanly across drawing blocks
    var activeDrawingTool by remember { mutableStateOf(DrawingToolType.PEN) }
    var activeDrawingColor by remember { mutableLongStateOf(NoteDrawingColorPalette.first()) }
    var activePenSize by remember { mutableStateOf(NotePenSize.MEDIUM) }
    var stylusDetected by remember { mutableStateOf(false) }
    var touchScrollMode by remember { mutableStateOf(false) }

    // Reading font size preference
    var readingFontSizeSp by remember {
        mutableFloatStateOf(NoteReadingPrefs.getFontSizeSp(context))
    }

    // Viewport bounds for stroke culling
    var listViewportTopY by remember { mutableFloatStateOf(0f) }
    var listViewportBottomY by remember { mutableFloatStateOf(0f) }

    // UI dialogs & menus
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showPictureSourceDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var fullscreenZoomPath by remember { mutableStateOf<String?>(null) }
    var selectedPictureBlockId by remember { mutableStateOf<String?>(null) }
    var replacePictureBlockId by remember { mutableStateOf<String?>(null) }
    var captionEditorBlockId by remember { mutableStateOf<String?>(null) }
    var captionDraftText by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var isClosing by remember { mutableStateOf(false) }

    fun syncTextFieldStates(nextBlocks: List<NoteBlock>) {
        val validIds = nextBlocks.filterIsInstance<NoteBlock.Text>().map { it.id }.toSet()
        textFieldStates.keys.filter { it !in validIds }.forEach { textFieldStates.remove(it) }
        nextBlocks.filterIsInstance<NoteBlock.Text>().forEach { tb ->
            val current = textFieldStates[tb.id]
            if (current == null || current.text != tb.text) {
                val safeCursor = (current?.selection?.end ?: tb.text.length).coerceIn(0, tb.text.length)
                textFieldStates[tb.id] = TextFieldValue(tb.text, TextRange(safeCursor))
            }
        }
        if (focusedTextBlockId == null || focusedTextBlockId !in validIds) {
            focusedTextBlockId = nextBlocks.filterIsInstance<NoteBlock.Text>().firstOrNull()?.id
        }
    }

    // Initialize from Room entity + restore newer crash/process-death draft if present
    LaunchedEffect(initialNoteId, existingNote?.id) {
        if (!initializedFromNote) {
            val draftKey = NoteDraftManager.keyFor(subjectId, persistedNoteId ?: initialNoteId)
            val draft = NoteDraftManager.loadDraft(context, draftKey)
            val baseNote = existingNote
            when {
                draft != null && (baseNote == null || draft.updatedAt > baseNote.updatedAt) -> {
                    title = draft.title
                    blocks = draft.getBlocks()
                    attachments = draft.getAttachments()
                    syncTextFieldStates(blocks)
                    initializedFromNote = true
                    editRevision++
                }
                baseNote != null -> {
                    title = baseNote.title
                    blocks = baseNote.getBlocks()
                    attachments = baseNote.getAttachments()
                    syncTextFieldStates(blocks)
                    initializedFromNote = true
                }
                initialNoteId == null -> {
                    blocks = listOf(NoteBlock.Text(text = ""))
                    syncTextFieldStates(blocks)
                    initializedFromNote = true
                }
            }
        }
    }

    fun currentSnapshot() = NoteEditorSnapshot(
        title = title,
        blocks = blocks,
        attachments = attachments
    )

    fun pushUndoSnapshot(coalesceTyping: Boolean = false) {
        val now = System.currentTimeMillis()
        if (coalesceTyping && undoStack.isNotEmpty() && (now - lastTypingSnapshotAt) < 700L) {
            lastTypingSnapshotAt = now
            return
        }
        lastTypingSnapshotAt = now
        val snap = currentSnapshot()
        if (undoStack.lastOrNull() == snap) return
        val next = undoStack + snap
        undoStack = if (next.size > MAX_NOTE_UNDO_STEPS) next.drop(next.size - MAX_NOTE_UNDO_STEPS) else next
        redoStack = emptyList()
    }

    fun applySnapshot(snap: NoteEditorSnapshot) {
        title = snap.title
        blocks = snap.blocks
        attachments = snap.attachments
        if (selectedPictureBlockId != null &&
            snap.blocks.none { it is NoteBlock.Picture && it.id == selectedPictureBlockId }
        ) {
            selectedPictureBlockId = null
        }
        syncTextFieldStates(snap.blocks)
        editRevision++
    }

    fun performUndo() {
        val prev = undoStack.lastOrNull() ?: return
        val cur = currentSnapshot()
        undoStack = undoStack.dropLast(1)
        val nextRedo = redoStack + cur
        redoStack = if (nextRedo.size > MAX_NOTE_UNDO_STEPS) nextRedo.drop(nextRedo.size - MAX_NOTE_UNDO_STEPS) else nextRedo
        applySnapshot(prev)
    }

    fun performRedo() {
        val next = redoStack.lastOrNull() ?: return
        val cur = currentSnapshot()
        redoStack = redoStack.dropLast(1)
        val nextUndo = undoStack + cur
        undoStack = if (nextUndo.size > MAX_NOTE_UNDO_STEPS) nextUndo.drop(nextUndo.size - MAX_NOTE_UNDO_STEPS) else nextUndo
        applySnapshot(next)
    }

    fun saveDraftNow(synchronous: Boolean) {
        val activeKey = NoteDraftManager.keyFor(subjectId, persistedNoteId ?: initialNoteId)
        if (!NoteBlockCodec.hasContent(title, blocks, attachments)) {
            NoteDraftManager.clearDraft(context, activeKey, synchronous = synchronous)
            return
        }
        val draft = SavedNoteDraft(
            subjectId = subjectId,
            noteId = persistedNoteId,
            title = title,
            blocksJson = NoteBlockCodec.toJsonString(blocks),
            attachmentsJson = NoteAttachment.listToJsonString(attachments),
            updatedAt = System.currentTimeMillis()
        )
        NoteDraftManager.saveDraft(context, activeKey, draft, synchronous = synchronous)
    }

    suspend fun persistToDatabase(clearDraftAfter: Boolean) {
        if (!NoteBlockCodec.hasContent(title, blocks, attachments)) {
            if (clearDraftAfter) {
                NoteDraftManager.clearDraft(context, NoteDraftManager.keyFor(subjectId, persistedNoteId ?: initialNoteId))
            }
            return
        }
        val oldNewKey = NoteDraftManager.keyForNewNote(subjectId)
        val targetRev = editRevision
        val savedId = withContext(NonCancellable) {
            onSaveNote(persistedNoteId, title, blocks, attachments)
        }
        persistedNoteId = savedId
        lastPersistedRevision = targetRev
        if (clearDraftAfter) {
            NoteDraftManager.clearDraft(context, oldNewKey)
            NoteDraftManager.clearDraft(context, NoteDraftManager.keyForExistingNote(savedId))
        } else {
            NoteDraftManager.clearDraft(context, oldNewKey)
            saveDraftNow(synchronous = false)
        }
    }

    // Debounced autosave every 2s while editing
    LaunchedEffect(editRevision, isEditing) {
        if (initializedFromNote && editRevision > lastPersistedRevision) {
            saveDraftNow(synchronous = false)
            delay(2000L)
            persistToDatabase(clearDraftAfter = false)
        }
    }

    // Synchronously flush draft + launch Room save when backgrounded or paused
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (initializedFromNote && editRevision > lastPersistedRevision) {
                    saveDraftNow(synchronous = true)
                    scope.launch(NonCancellable) {
                        persistToDatabase(clearDraftAfter = false)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun handleSaveAndClose() {
        if (isClosing) return
        isClosing = true
        scope.launch {
            if (editRevision > lastPersistedRevision) {
                persistToDatabase(clearDraftAfter = true)
            } else {
                NoteDraftManager.clearDraft(context, NoteDraftManager.keyFor(subjectId, persistedNoteId ?: initialNoteId))
            }
            onBack()
        }
    }

    BackHandler {
        if (selectedPictureBlockId != null) {
            selectedPictureBlockId = null
        } else {
            handleSaveAndClose()
        }
    }

    // Picture gallery & camera launchers
    fun importAndInsertPicture(uri: Uri, deleteSourceCacheFile: File? = null) {
        val targetReplaceId = replacePictureBlockId
        replacePictureBlockId = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                NotePictureStorage.importPictureFromUri(context, uri)
            }
            if (deleteSourceCacheFile != null) {
                withContext(Dispatchers.IO) { runCatching { deleteSourceCacheFile.delete() } }
            }
            result.onSuccess { pic ->
                pushUndoSnapshot(coalesceTyping = false)
                val replacingExisting = targetReplaceId != null &&
                    blocks.any { it is NoteBlock.Picture && it.id == targetReplaceId }
                if (replacingExisting) {
                    blocks = blocks.map { b ->
                        if (b is NoteBlock.Picture && b.id == targetReplaceId) {
                            b.copy(
                                relativePath = pic.relativePath,
                                widthPx = pic.widthPx,
                                heightPx = pic.heightPx
                            )
                        } else {
                            b
                        }
                    }
                    selectedPictureBlockId = targetReplaceId
                } else {
                    val newBlock = NoteBlock.Picture(
                        relativePath = pic.relativePath,
                        widthPx = pic.widthPx,
                        heightPx = pic.heightPx
                    )
                    val updated = insertBlockAfterActive(blocks, focusedTextBlockId, newBlock)
                    blocks = updated
                    syncTextFieldStates(updated)
                }
                editRevision++
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "Could not add picture: ${err.localizedMessage ?: "unknown error"}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            importAndInsertPicture(uri)
        } else {
            replacePictureBlockId = null
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        pendingCameraUri = null
        pendingCameraFile = null
        if (success && uri != null) {
            importAndInsertPicture(uri, deleteSourceCacheFile = file)
        } else {
            replacePictureBlockId = null
            if (file != null) {
                runCatching { file.delete() }
            }
        }
    }

    fun launchCameraCapture() {
        runCatching {
            val (uri, file) = NoteAttachmentManager.createCameraPhotoTarget(context)
            pendingCameraUri = uri
            pendingCameraFile = file
            takePictureLauncher.launch(uri)
        }.onFailure {
            replacePictureBlockId = null
            Toast.makeText(context, "Unable to open camera on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            replacePictureBlockId = null
            Toast.makeText(context, "Camera permission is required to take a photo.", Toast.LENGTH_SHORT).show()
        }
    }

    val exportNotePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    NotePdfExporter.exportNoteToPdf(context, title, blocks, destUri)
                }
                if (res.isSuccess) {
                    Toast.makeText(context, "Note exported as PDF", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        context,
                        "Export failed: ${res.exceptionOrNull()?.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun applyTextTransform(transform: (TextFieldValue) -> TextFieldValue) {
        val targetId = focusedTextBlockId ?: blocks.filterIsInstance<NoteBlock.Text>().firstOrNull()?.id
        val currentBlocks = if (targetId == null) {
            val fresh = NoteBlock.Text(text = "")
            val appended = blocks + fresh
            blocks = appended
            syncTextFieldStates(appended)
            focusedTextBlockId = fresh.id
            appended
        } else {
            blocks
        }
        val activeId = focusedTextBlockId ?: currentBlocks.filterIsInstance<NoteBlock.Text>().first().id
        val curTfv = textFieldStates[activeId]
            ?: TextFieldValue(
                (currentBlocks.firstOrNull { it.id == activeId } as? NoteBlock.Text)?.text ?: ""
            )
        pushUndoSnapshot(coalesceTyping = false)
        val transformed = transform(curTfv)
        textFieldStates[activeId] = transformed
        blocks = currentBlocks.map { b ->
            if (b is NoteBlock.Text && b.id == activeId) b.copy(text = transformed.text) else b
        }
        editRevision++
    }

    fun insertBlockRelativeToActive(newBlock: NoteBlock, ensureTrailingText: Boolean = false) {
        pushUndoSnapshot(coalesceTyping = false)
        var next = insertBlockAfterActive(blocks, focusedTextBlockId, newBlock)
        if (ensureTrailingText) {
            val insertedIdx = next.indexOfFirst { it.id == newBlock.id }
            val hasTextAfter = insertedIdx >= 0 && next.getOrNull(insertedIdx + 1) is NoteBlock.Text
            if (!hasTextAfter) {
                val trailing = NoteBlock.Text(text = "")
                val mutable = next.toMutableList()
                mutable.add(insertedIdx + 1, trailing)
                next = mutable
            }
        }
        blocks = next
        syncTextFieldStates(next)
        if (newBlock is NoteBlock.Text) {
            focusedTextBlockId = newBlock.id
        }
        editRevision++
    }

    fun moveBlock(index: Int, delta: Int) {
        val targetIdx = index + delta
        if (index !in blocks.indices || targetIdx !in blocks.indices) return
        pushUndoSnapshot(coalesceTyping = false)
        val mutable = blocks.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(targetIdx, item)
        blocks = mutable
        editRevision++
    }

    fun removeBlock(blockId: String) {
        pushUndoSnapshot(coalesceTyping = false)
        val filtered = blocks.filterNot { it.id == blockId }
        val safeList = if (filtered.isEmpty()) listOf(NoteBlock.Text(text = "")) else filtered
        blocks = safeList
        if (selectedPictureBlockId == blockId) selectedPictureBlockId = null
        syncTextFieldStates(safeList)
        editRevision++
    }

    fun updatePictureWidth(blockId: String, newFraction: Float) {
        val clamped = newFraction.coerceIn(
            NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
            NoteBlock.MAX_PICTURE_WIDTH_FRACTION
        )
        pushUndoSnapshot(coalesceTyping = false)
        blocks = blocks.map { b ->
            if (b is NoteBlock.Picture && b.id == blockId) b.copy(widthFraction = clamped) else b
        }
        editRevision++
    }

    fun deletePictureToTrash(pictureBlock: NoteBlock.Picture) {
        val removedIndex = blocks.indexOfFirst { it.id == pictureBlock.id }
        if (removedIndex < 0) return
        pushUndoSnapshot(coalesceTyping = false)
        val filtered = blocks.filterNot { it.id == pictureBlock.id }
        val safeList = if (filtered.isEmpty()) listOf(NoteBlock.Text(text = "")) else filtered
        blocks = safeList
        selectedPictureBlockId = null
        syncTextFieldStates(safeList)
        editRevision++

        scope.launch {
            val trashedId = withContext(NonCancellable) {
                onMovePictureToTrash(pictureBlock)
            }
            val result = snackbarHostState.showSnackbar(
                message = "Picture moved to Trash",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                val mutable = blocks.toMutableList()
                if (mutable.none { it.id == pictureBlock.id }) {
                    val insertAt = removedIndex.coerceIn(0, mutable.size)
                    mutable.add(insertAt, pictureBlock)
                    blocks = mutable
                    selectedPictureBlockId = pictureBlock.id
                    syncTextFieldStates(mutable)
                    editRevision++
                }
                if (trashedId > 0L) {
                    withContext(NonCancellable) {
                        onUndoTrashedPicture(trashedId)
                    }
                }
            }
        }
    }

    val selectedPictureIndex = if (isEditing && selectedPictureBlockId != null) {
        blocks.indexOfFirst { it is NoteBlock.Picture && it.id == selectedPictureBlockId }
    } else {
        -1
    }
    val selectedPictureBlock = if (selectedPictureIndex >= 0) {
        blocks[selectedPictureIndex] as? NoteBlock.Picture
    } else {
        null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (isEditing) {
                                if (persistedNoteId == null) "New Note" else "Editing Note"
                            } else {
                                title.ifBlank { "Untitled Note" }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                        onClick = { handleSaveAndClose() },
                        modifier = Modifier.testTag("note_editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Save and go back"
                        )
                    }
                },
                actions = {
                    if (!isEditing) {
                        TextButton(
                            onClick = {
                                readingFontSizeSp = NoteReadingPrefs.setFontSizeSp(
                                    context,
                                    readingFontSizeSp - NoteReadingPrefs.STEP_SP
                                )
                            },
                            enabled = readingFontSizeSp > NoteReadingPrefs.MIN_FONT_SIZE_SP,
                            modifier = Modifier.testTag("note_font_decrease_button")
                        ) {
                            Text("A-", fontWeight = FontWeight.Bold, color = DeepTeal)
                        }
                        TextButton(
                            onClick = {
                                readingFontSizeSp = NoteReadingPrefs.setFontSizeSp(
                                    context,
                                    readingFontSizeSp + NoteReadingPrefs.STEP_SP
                                )
                            },
                            enabled = readingFontSizeSp < NoteReadingPrefs.MAX_FONT_SIZE_SP,
                            modifier = Modifier.testTag("note_font_increase_button")
                        ) {
                            Text("A+", fontWeight = FontWeight.Bold, color = DeepTeal)
                        }
                        IconButton(
                            onClick = { isEditing = true },
                            modifier = Modifier.testTag("note_edit_mode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit note",
                                tint = DeepTeal
                            )
                        }
                    } else {
                        TextButton(
                            onClick = {
                                selectedPictureBlockId = null
                                scope.launch {
                                    persistToDatabase(clearDraftAfter = true)
                                    isEditing = false
                                }
                            },
                            modifier = Modifier.testTag("note_done_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Done", fontWeight = FontWeight.Bold, color = DeepTeal)
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("note_editor_overflow_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Note actions"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Export as PDF") },
                                leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showOverflowMenu = false
                                    val defaultName = title.trim().ifBlank { "StudyVault_Note" } + ".pdf"
                                    exportNotePdfLauncher.launch(defaultName)
                                },
                                modifier = Modifier.testTag("note_export_pdf_menu_item")
                            )
                            DropdownMenuItem(
                                text = { Text("Share as PDF") },
                                leadingIcon = { Icon(Icons.Default.IosShare, contentDescription = null, tint = DeepTeal) },
                                onClick = {
                                    showOverflowMenu = false
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            NotePdfExporter.shareNoteAsPdf(context, title, blocks)
                                        }
                                        res.onFailure {
                                            Toast.makeText(
                                                context,
                                                "Could not share PDF: ${it.localizedMessage}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("note_share_pdf_menu_item")
                            )
                            if (persistedNoteId != null) {
                                DropdownMenuItem(
                                    text = { Text("Move to Trash", color = DangerRed) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteConfirmDialog = true
                                    },
                                    modifier = Modifier.testTag("note_delete_menu_item")
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("note_editor_top_bar")
            )
        },
        bottomBar = {
            if (isEditing && selectedPictureBlock != null) {
                NotePictureControlsToolbar(
                    selectedPicture = selectedPictureBlock,
                    canMoveUp = selectedPictureIndex > 0,
                    canMoveDown = selectedPictureIndex in 0 until blocks.lastIndex,
                    onSizeSelected = { fraction ->
                        updatePictureWidth(selectedPictureBlock.id, fraction)
                    },
                    onMoveUp = { moveBlock(selectedPictureIndex, -1) },
                    onMoveDown = { moveBlock(selectedPictureIndex, 1) },
                    onReplace = {
                        replacePictureBlockId = selectedPictureBlock.id
                        showPictureSourceDialog = true
                    },
                    onCaption = {
                        captionDraftText = selectedPictureBlock.caption
                        captionEditorBlockId = selectedPictureBlock.id
                    },
                    onDelete = {
                        deletePictureToTrash(selectedPictureBlock)
                    }
                )
            } else if (isEditing) {
                NoteEditorDockedToolbar(
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    onAddText = { insertBlockRelativeToActive(NoteBlock.Text(text = "")) },
                    onAddDrawing = {
                        insertBlockRelativeToActive(NoteBlock.Drawing(), ensureTrailingText = true)
                    },
                    onAddPicture = {
                        replacePictureBlockId = null
                        showPictureSourceDialog = true
                    },
                    onBold = { applyTextTransform(::toggleBoldFormatting) },
                    onItalic = { applyTextTransform(::toggleItalicFormatting) },
                    onHeading = { applyTextTransform(::toggleHeadingFormatting) },
                    onBulletList = { applyTextTransform(::toggleBulletFormatting) },
                    onUndo = { performUndo() },
                    onRedo = { performRedo() }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    listViewportTopY = b.top
                    listViewportBottomY = b.bottom
                },
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 700.dp)
                    .fillMaxSize()
                    .testTag(if (isEditing) "note_editor_list" else "note_reader_list"),
                contentPadding = PaddingValues(
                    horizontal = if (isEditing) 18.dp else 24.dp,
                    vertical = if (isEditing) 18.dp else 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isEditing) 16.dp else 18.dp)
            ) {
                // Note Title header
                item(key = "note_title_header") {
                    if (isEditing) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "Note title",
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                                }
                                BasicTextField(
                                    value = title,
                                    onValueChange = { next ->
                                        pushUndoSnapshot(coalesceTyping = true)
                                        title = next
                                        editRevision++
                                    },
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    ),
                                    cursorBrush = SolidColor(DeepTeal),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("note_editor_title_input")
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = title.ifBlank { "Untitled Note" },
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = (readingFontSizeSp + 9f).sp,
                                    lineHeight = ((readingFontSizeSp + 9f) * 1.25f).sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.testTag("note_reader_title")
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        }
                    }
                }

                // Content blocks
                itemsIndexed(
                    items = blocks,
                    key = { _, item -> item.id }
                ) { idx, block ->
                    val onMoveUp = if (idx > 0) ({ moveBlock(idx, -1) }) else null
                    val onMoveDown = if (idx < blocks.lastIndex) ({ moveBlock(idx, 1) }) else null

                    when (block) {
                        is NoteBlock.Text -> {
                            if (isEditing) {
                                val tfv = textFieldStates[block.id] ?: TextFieldValue(block.text)
                                NoteEditableTextBlockCard(
                                    blockId = block.id,
                                    value = tfv,
                                    fontSizeSp = readingFontSizeSp,
                                    isFocused = focusedTextBlockId == block.id,
                                    showRemoveButton = blocks.size > 1,
                                    onFocusChanged = {
                                        focusedTextBlockId = block.id
                                        selectedPictureBlockId = null
                                    },
                                    onValueChange = { nextTfv ->
                                        val prevText = tfv.text
                                        textFieldStates[block.id] = nextTfv
                                        if (nextTfv.text != prevText) {
                                            pushUndoSnapshot(coalesceTyping = true)
                                            blocks = blocks.map { b ->
                                                if (b is NoteBlock.Text && b.id == block.id) {
                                                    b.copy(text = nextTfv.text)
                                                } else {
                                                    b
                                                }
                                            }
                                            editRevision++
                                        }
                                    },
                                    onMoveUp = onMoveUp,
                                    onMoveDown = onMoveDown,
                                    onRemove = { removeBlock(block.id) }
                                )
                            } else {
                                NoteReadingTextBlockView(
                                    text = block.text,
                                    fontSizeSp = readingFontSizeSp
                                )
                            }
                        }

                        is NoteBlock.Drawing -> {
                            NoteDrawingBlockCard(
                                block = block,
                                isEditing = isEditing,
                                activeTool = activeDrawingTool,
                                activeColorArgb = activeDrawingColor,
                                activePenSize = activePenSize,
                                stylusDetected = stylusDetected,
                                touchScrollMode = touchScrollMode,
                                viewportTopWindowY = listViewportTopY,
                                viewportBottomWindowY = listViewportBottomY,
                                onToolSelected = { activeDrawingTool = it },
                                onColorSelected = { activeDrawingColor = it },
                                onPenSizeSelected = { activePenSize = it },
                                onStylusDetected = { stylusDetected = true },
                                onToggleTouchScrollMode = { touchScrollMode = !touchScrollMode },
                                onStrokesChanged = { updatedStrokes ->
                                    pushUndoSnapshot(coalesceTyping = false)
                                    blocks = blocks.map { b ->
                                        if (b is NoteBlock.Drawing && b.id == block.id) {
                                            b.copy(strokes = updatedStrokes)
                                        } else {
                                            b
                                        }
                                    }
                                    editRevision++
                                },
                                onExpandHeight = {
                                    pushUndoSnapshot(coalesceTyping = false)
                                    blocks = blocks.map { b ->
                                        if (b is NoteBlock.Drawing && b.id == block.id) {
                                            b.copy(
                                                heightDp = (b.heightDp + NoteBlock.EXPAND_STEP_DP)
                                                    .coerceAtMost(NoteBlock.MAX_DRAWING_HEIGHT_DP)
                                            )
                                        } else {
                                            b
                                        }
                                    }
                                    editRevision++
                                },
                                onMoveUp = onMoveUp,
                                onMoveDown = onMoveDown,
                                onRemove = { removeBlock(block.id) }
                            )
                        }

                        is NoteBlock.Picture -> {
                            NotePictureBlockCard(
                                block = block,
                                isEditing = isEditing,
                                isSelected = isEditing && selectedPictureBlockId == block.id,
                                onSelect = {
                                    selectedPictureBlockId = block.id
                                    focusedTextBlockId = null
                                },
                                onResizeCommitted = { newFraction ->
                                    updatePictureWidth(block.id, newFraction)
                                },
                                onTapZoom = { fullscreenZoomPath = block.relativePath }
                            )
                        }
                    }
                }

                // Existing attached PDFs (preserved from earlier note format)
                val pdfAttachments = attachments.filter { it.isPdf() }
                if (pdfAttachments.isNotEmpty()) {
                    item(key = "note_pdf_attachments") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Attached PDFs",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            pdfAttachments.forEach { pdf ->
                                val lastPage = remember(pdf.id) { PdfPrefsManager.getLastPage(context, pdf.id) }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val idForPdf = persistedNoteId ?: initialNoteId ?: 0L
                                            onOpenPdfAttachment(idForPdf, pdf)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PictureAsPdf,
                                            contentDescription = "PDF Document",
                                            tint = DangerRed,
                                            modifier = Modifier.size(24.dp)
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
                                            val meta = buildString {
                                                append(StorageManager.formatBytes(pdf.sizeBytes))
                                                if (lastPage > 0) append(" • Resume page ${lastPage + 1}")
                                            }
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DeepTeal
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = "Open PDF",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom breathing room for comfortable book-like scrolling
                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(64.dp))
                }
            }
        }
    }

    // Picture source chooser (Gallery vs Camera)
    if (showPictureSourceDialog) {
        val isReplacing = replacePictureBlockId != null
        AlertDialog(
            onDismissRequest = {
                showPictureSourceDialog = false
                replacePictureBlockId = null
            },
            icon = { Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = DeepTeal) },
            title = { Text(if (isReplacing) "Replace Picture" else "Insert Picture") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            showPictureSourceDialog = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_picture_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = DeepTeal)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose from Gallery")
                    }
                    OutlinedButton(
                        onClick = {
                            showPictureSourceDialog = false
                            val hasCamera = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasCamera) {
                                launchCameraCapture()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("take_picture_camera_button")
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, tint = DeepTeal)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Take a Photo")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        showPictureSourceDialog = false
                        replacePictureBlockId = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Picture Caption editor dialog
    captionEditorBlockId?.let { targetBlockId ->
        AlertDialog(
            onDismissRequest = { captionEditorBlockId = null },
            title = { Text("Picture caption") },
            text = {
                OutlinedTextField(
                    value = captionDraftText,
                    onValueChange = { captionDraftText = it },
                    label = { Text("Caption") },
                    placeholder = { Text("Short description under the picture") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("picture_caption_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = captionDraftText.trim()
                        pushUndoSnapshot(coalesceTyping = false)
                        blocks = blocks.map { b ->
                            if (b is NoteBlock.Picture && b.id == targetBlockId) {
                                b.copy(caption = cleaned)
                            } else {
                                b
                            }
                        }
                        editRevision++
                        captionEditorBlockId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("picture_caption_save_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { captionEditorBlockId = null }) {
                    Text("Cancel")
                }
            },
            modifier = Modifier.testTag("picture_caption_dialog")
        )
    }

    // Full-screen pinch-to-zoom picture viewer
    fullscreenZoomPath?.let { path ->
        NotePictureFullscreenViewerDialog(
            relativePath = path,
            onDismiss = { fullscreenZoomPath = null }
        )
    }

    // Delete Note confirmation -> moves to Trash cleanly
    if (showDeleteConfirmDialog) {
        val previewEntity = NoteEntity(
            id = persistedNoteId ?: 0L,
            subjectId = subjectId,
            title = title,
            body = NoteBlockCodec.extractPlainText(blocks),
            attachmentsJson = NoteAttachment.listToJsonString(attachments)
        )
        DeleteNoteConfirmDialog(
            note = previewEntity,
            onDismiss = { showDeleteConfirmDialog = false },
            onConfirm = {
                showDeleteConfirmDialog = false
                val targetId = persistedNoteId
                NoteDraftManager.clearDraft(
                    context,
                    NoteDraftManager.keyFor(subjectId, targetId ?: initialNoteId),
                    synchronous = true
                )
                if (targetId != null && targetId > 0L) {
                    onDeleteNote(targetId)
                }
                onBack()
            }
        )
    }
}

@Composable
private fun NotePictureControlsToolbar(
    selectedPicture: NoteBlock.Picture,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSizeSelected: (Float) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onReplace: () -> Unit,
    onCaption: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .testTag("picture_controls_toolbar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Drag a corner to resize",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val sizePresets = listOf(
                    Triple("S", NoteBlock.PICTURE_SIZE_S, "picture_size_s"),
                    Triple("M", NoteBlock.PICTURE_SIZE_M, "picture_size_m"),
                    Triple("L", NoteBlock.PICTURE_SIZE_L, "picture_size_l"),
                    Triple("Full", NoteBlock.PICTURE_SIZE_FULL, "picture_size_full")
                )
                sizePresets.forEach { (label, fraction, tag) ->
                    val isActive = abs(selectedPicture.widthFraction - fraction) < 0.05f
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSizeSelected(fraction) }
                            .testTag(tag),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isActive) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isActive) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = canMoveUp,
                            modifier = Modifier.testTag("picture_toolbar_move_up")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Move picture up",
                                tint = if (canMoveUp) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            )
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = canMoveDown,
                            modifier = Modifier.testTag("picture_toolbar_move_down")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Move picture down",
                                tint = if (canMoveDown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PictureToolbarActionButton(
                    icon = Icons.Default.Refresh,
                    label = "Replace",
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onReplace,
                    testTag = "picture_toolbar_replace",
                    modifier = Modifier.weight(1f)
                )
                PictureToolbarActionButton(
                    icon = Icons.Default.TextFields,
                    label = "Caption",
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onCaption,
                    testTag = "picture_toolbar_caption",
                    modifier = Modifier.weight(1f)
                )
                PictureToolbarActionButton(
                    icon = Icons.Default.Delete,
                    label = "Delete",
                    contentColor = DangerRed,
                    onClick = onDelete,
                    testTag = "picture_toolbar_delete",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PictureToolbarActionButton(
    icon: ImageVector,
    label: String,
    contentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NoteEditorDockedToolbar(
    canUndo: Boolean,
    canRedo: Boolean,
    onAddText: () -> Unit,
    onAddDrawing: () -> Unit,
    onAddPicture: () -> Unit,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onHeading: () -> Unit,
    onBulletList: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .testTag("note_editor_toolbar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarChipAction(
                icon = Icons.Default.TextFields,
                label = "Text",
                onClick = onAddText,
                testTag = "toolbar_add_text_button"
            )
            ToolbarChipAction(
                icon = Icons.Default.Brush,
                label = "Draw",
                onClick = onAddDrawing,
                testTag = "toolbar_add_draw_button"
            )
            ToolbarChipAction(
                icon = Icons.Default.AddPhotoAlternate,
                label = "Picture",
                onClick = onAddPicture,
                testTag = "toolbar_add_picture_button"
            )
            ToolbarIconAction(
                icon = Icons.Default.FormatBold,
                contentDescription = "Bold",
                enabled = true,
                onClick = onBold,
                testTag = "toolbar_bold_button"
            )
            ToolbarIconAction(
                icon = Icons.Default.FormatItalic,
                contentDescription = "Italic",
                enabled = true,
                onClick = onItalic,
                testTag = "toolbar_italic_button"
            )
            ToolbarIconAction(
                icon = Icons.Default.Title,
                contentDescription = "Heading",
                enabled = true,
                onClick = onHeading,
                testTag = "toolbar_heading_button"
            )
            ToolbarIconAction(
                icon = Icons.AutoMirrored.Filled.FormatListBulleted,
                contentDescription = "Bullet list",
                enabled = true,
                onClick = onBulletList,
                testTag = "toolbar_bullet_button"
            )
            ToolbarIconAction(
                icon = Icons.AutoMirrored.Filled.Undo,
                contentDescription = "Undo",
                enabled = canUndo,
                onClick = onUndo,
                testTag = "toolbar_undo_button"
            )
            ToolbarIconAction(
                icon = Icons.AutoMirrored.Filled.Redo,
                contentDescription = "Redo",
                enabled = canRedo,
                onClick = onRedo,
                testTag = "toolbar_redo_button"
            )
        }
    }
}

@Composable
private fun ToolbarChipAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TealContainer.copy(alpha = 0.5f),
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = DeepTeal
            )
        }
    }
}

@Composable
private fun ToolbarIconAction(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    }
}

private fun insertBlockAfterActive(
    blocks: List<NoteBlock>,
    activeId: String?,
    newBlock: NoteBlock
): List<NoteBlock> {
    val mutable = blocks.toMutableList()
    val idx = if (activeId != null) mutable.indexOfFirst { it.id == activeId } else -1
    if (idx >= 0) {
        mutable.add(idx + 1, newBlock)
    } else {
        mutable.add(newBlock)
    }
    return mutable
}

internal fun toggleBoldFormatting(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    return if (start < end) {
        val selected = text.substring(start, end)
        if (selected.startsWith("**") && selected.endsWith("**") && selected.length >= 4) {
            val unwrapped = selected.removePrefix("**").removeSuffix("**")
            val next = text.replaceRange(start, end, unwrapped)
            TextFieldValue(next, TextRange(start, start + unwrapped.length))
        } else {
            val wrapped = "**$selected**"
            val next = text.replaceRange(start, end, wrapped)
            TextFieldValue(next, TextRange(start + 2, start + 2 + selected.length))
        }
    } else {
        val placeholder = "**bold**"
        val next = text.replaceRange(start, start, placeholder)
        TextFieldValue(next, TextRange(start + 2, start + 6))
    }
}

internal fun toggleItalicFormatting(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min.coerceIn(0, text.length)
    val end = value.selection.max.coerceIn(0, text.length)
    return if (start < end) {
        val selected = text.substring(start, end)
        val isTripleWrapped = selected.startsWith("***") && selected.endsWith("***") && selected.length >= 6
        val isSingleItalicOnly = selected.startsWith("*") && selected.endsWith("*") &&
            selected.length >= 3 &&
            !(selected.startsWith("**") && selected.endsWith("**") && selected.length >= 4)
        if (isTripleWrapped || isSingleItalicOnly) {
            val unwrapped = selected.removePrefix("*").removeSuffix("*")
            val next = text.replaceRange(start, end, unwrapped)
            TextFieldValue(next, TextRange(start, start + unwrapped.length))
        } else {
            val wrapped = "*$selected*"
            val next = text.replaceRange(start, end, wrapped)
            TextFieldValue(next, TextRange(start + 1, start + 1 + selected.length))
        }
    } else {
        val placeholder = "*italic*"
        val next = text.replaceRange(start, start, placeholder)
        TextFieldValue(next, TextRange(start + 1, start + 7))
    }
}

internal fun toggleHeadingFormatting(value: TextFieldValue): TextFieldValue {
    return toggleLinePrefixFormatting(value, "# ")
}

internal fun toggleBulletFormatting(value: TextFieldValue): TextFieldValue {
    return toggleLinePrefixFormatting(value, "- ")
}

private fun toggleLinePrefixFormatting(value: TextFieldValue, prefix: String): TextFieldValue {
    val text = value.text
    val cursor = value.selection.end.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)).let {
        if (cursor == 0 || it < 0) 0 else it + 1
    }
    return if (text.startsWith(prefix, startIndex = lineStart)) {
        val next = text.removeRange(lineStart, lineStart + prefix.length)
        val newCursor = (cursor - prefix.length).coerceAtLeast(lineStart)
        TextFieldValue(next, TextRange(newCursor))
    } else {
        val next = text.substring(0, lineStart) + prefix + text.substring(lineStart)
        val newCursor = cursor + prefix.length
        TextFieldValue(next, TextRange(newCursor))
    }
}

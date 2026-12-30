package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.local.dao.SubjectCardCounts
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.SubjectDeleteImpact
import com.example.data.util.BackupPreferences
import com.example.data.util.BackupPrefsState
import com.example.data.util.BackupRestoreMode
import com.example.data.util.SavedImportSession
import com.example.data.util.SubjectPins
import com.example.data.util.TimerSettings
import com.example.ui.components.AddEditSubjectDialog
import com.example.ui.components.BackupDialog
import com.example.ui.components.DeleteSubjectConfirmDialog
import com.example.ui.components.rememberBackupRestoreController
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import com.example.ui.viewmodel.ContinueStudyInfo
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Search only shows once the list is long enough to need it. */
private const val SEARCH_THRESHOLD = 6

/** How much of each card sits under the card below it. */
private val CardOverlap = 80.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainHomeScreen(
    stats: StudyVaultStats,
    subjects: List<SubjectEntity>,
    backupPrefs: BackupPrefsState = BackupPrefsState(),
    hasAnyData: Boolean = subjects.isNotEmpty(),
    activeImportSession: SavedImportSession? = null,
    continueStudyItem: ContinueStudyInfo? = null,
    continueStudyItems: List<ContinueStudyInfo> = emptyList(),
    onResumeImportSession: (SavedImportSession) -> Unit = {},
    onDiscardImportSession: () -> Unit = {},
    onContinueStudyClick: (ContinueStudyInfo) -> Unit = {},
    onContinueStudyStartAgain: (ContinueStudyInfo) -> Unit = onContinueStudyClick,
    onDismissContinueStudyItem: (Long) -> Unit = {},
    onGetSubjectDeleteImpact: suspend (Long) -> SubjectDeleteImpact = { SubjectDeleteImpact() },
    onSubjectClick: (SubjectEntity) -> Unit,
    onAddSubject: (name: String, color: Long) -> Unit,
    onUpdateSubject: (id: Long, name: String, color: Long) -> Unit,
    onDeleteSubject: (SubjectEntity) -> Unit,
    onArchiveSubject: (SubjectEntity) -> Unit = {},
    onReorderSubjects: (List<Long>) -> Unit = {},
    onPopulateSampleData: () -> Unit,
    onExportBackup: (Uri, (Result<Int>) -> Unit) -> Unit = { _, _ -> },
    onImportBackup: (Uri, (Result<Int>) -> Unit) -> Unit = { _, _ -> },
    onImportBackupWithMode: (Uri, BackupRestoreMode, (String, Float?) -> Unit, (Result<Int>) -> Unit) -> Unit = { uri, _, _, cb ->
        onImportBackup(uri, cb)
    },
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onSelectBackupFolder: (Uri) -> Unit = {},
    onRunBackupToFolder: ((Result<Int>) -> Unit) -> Unit = {},
    onDismissBackupReminder: () -> Unit = {},
    onMarkUninstallWarningShown: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    cardCounts: Map<Long, SubjectCardCounts> = emptyMap(),
    listState: LazyListState = rememberLazyListState()
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var deletingSubject by remember { mutableStateOf<Pair<SubjectEntity, SubjectDeleteImpact>?>(null) }
    var subjectSearchQuery by remember { mutableStateOf("") }

    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var pinnedIds by remember { mutableStateOf(SubjectPins.load(context)) }
    fun pinnedFirst(list: List<SubjectEntity>) = list.sortedByDescending { it.id in pinnedIds }

    val orderedSubjects = remember {
        mutableStateListOf<SubjectEntity>().apply { addAll(pinnedFirst(subjects)) }
    }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var draggedTop by remember { mutableFloatStateOf(0f) }
    var dragTotal by remember { mutableFloatStateOf(0f) }
    var dragFurthest by remember { mutableFloatStateOf(0f) }
    var settlingId by remember { mutableStateOf<Long?>(null) }
    var settleOffset by remember { mutableFloatStateOf(0f) }
    var menuSubjectId by remember { mutableStateOf<Long?>(null) }

    // The gesture handlers outlive a recomposition, so they read the list through this.
    val latestSubjects by rememberUpdatedState(subjects)
    fun resetOrder() {
        orderedSubjects.clear()
        orderedSubjects.addAll(pinnedFirst(latestSubjects))
    }
    // Not keyed on the drag itself: resetting on drop would flash the old order before the save lands.
    LaunchedEffect(subjects, pinnedIds) {
        if (draggingId == null) resetOrder()
    }

    val showSearch = subjects.size > SEARCH_THRESHOLD
    val query = if (showSearch) subjectSearchQuery.trim() else ""
    val shownSubjects = if (query.isBlank()) {
        orderedSubjects.toList()
    } else {
        orderedSubjects.filter { it.name.contains(query, ignoreCase = true) }
    }
    val canDrag by rememberUpdatedState(query.isBlank() && orderedSubjects.size > 1)

    fun itemInfo(id: Long) = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    fun moveIfPassed(id: Long) {
        val dragged = itemInfo(id) ?: return
        val center = draggedTop + dragged.size / 2f
        val from = orderedSubjects.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
            val otherId = info.key as? Long
            otherId != null && otherId != id &&
                (otherId in pinnedIds) == (id in pinnedIds) &&
                center >= info.offset && center <= info.offset + info.size
        } ?: return
        val to = orderedSubjects.indexOfFirst { it.id == target.key }
        if (to < 0) return
        val middle = target.offset + target.size / 2f
        if ((to > from && center > middle) || (to < from && center < middle)) {
            // Hold the scroll position still, otherwise the list follows a moved first item.
            listState.requestScrollToItem(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
            orderedSubjects.add(to, orderedSubjects.removeAt(from))
        }
    }

    fun startDrag(id: Long) {
        val info = itemInfo(id) ?: return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        draggedTop = info.offset.toFloat()
        dragTotal = 0f
        dragFurthest = 0f
        settlingId = null
        draggingId = id
    }

    fun endDrag(cancelled: Boolean) {
        val id = draggingId ?: return
        val offset = itemInfo(id)?.let { draggedTop - it.offset } ?: 0f
        val moved = dragFurthest > with(density) { 12.dp.toPx() }
        settlingId = id
        settleOffset = offset
        draggingId = null
        when {
            cancelled -> resetOrder()
            !moved -> menuSubjectId = id
            canDrag -> onReorderSubjects(orderedSubjects.map { it.id })
        }
        scope.launch {
            animate(offset, 0f) { value, _ -> if (settlingId == id) settleOffset = value }
            if (settlingId == id) settlingId = null
        }
    }

    // Scroll the list while a card is held against the top or bottom edge.
    LaunchedEffect(draggingId) {
        val id = draggingId ?: return@LaunchedEffect
        val slop = with(density) { 24.dp.toPx() }
        while (draggingId == id) {
            val info = itemInfo(id)
            if (info != null) {
                val below = draggedTop + info.size - listState.layoutInfo.viewportEndOffset
                val above = draggedTop - listState.layoutInfo.viewportStartOffset
                val step = when {
                    dragTotal > slop && below > 0f -> (below * 0.2f).coerceAtMost(28f)
                    dragTotal < -slop && above < 0f -> (above * 0.2f).coerceAtLeast(-28f)
                    else -> 0f
                }
                if (step != 0f && listState.scrollBy(step) != 0f) moveIfPassed(id)
            }
            withFrameNanos { }
        }
    }

    val emptyHomeRestoreController = rememberBackupRestoreController(
        defaultMode = BackupRestoreMode.ADD_TO_EXISTING,
        onImportBackupWithMode = onImportBackupWithMode
    )

    val hasData = hasAnyData || subjects.isNotEmpty()
    val showFourteenDayReminder = remember(backupPrefs, hasData) {
        BackupPreferences.shouldShowFourteenDayReminder(backupPrefs, hasData)
    }
    var showUninstallWarning by remember(hasData, backupPrefs.hasShownUninstallWarning, backupPrefs.lastBackupAt) {
        mutableStateOf(
            hasData && !backupPrefs.hasShownUninstallWarning && backupPrefs.lastBackupAt == 0L
        )
    }

    var pendingDeleteTarget by remember { mutableStateOf<SubjectEntity?>(null) }
    LaunchedEffect(pendingDeleteTarget) {
        val target = pendingDeleteTarget ?: return@LaunchedEffect
        val impact = onGetSubjectDeleteImpact(target.id)
        deletingSubject = target to impact
        pendingDeleteTarget = null
    }

    val resolvedContinueItems = if (continueStudyItems.isNotEmpty()) {
        continueStudyItems
    } else {
        listOfNotNull(continueStudyItem)
    }

    VaultTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("main_content_list"),
                contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 32.dp, bottom = 20.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                            .testTag("main_top_bar"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Your subjects",
                            fontSize = 40.sp,
                            lineHeight = 46.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1.5).sp,
                            color = VaultColors.Ink,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(shape = CircleShape, color = Color.White, shadowElevation = 2.dp) {
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.size(52.dp).testTag("settings_button")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = VaultColors.Ink)
                            }
                        }
                    }
                }

            // Gentle 14-day no-backup reminder banner
            if (showFourteenDayReminder) {
                item(key = "backup_reminder_banner") {
                    Box(Modifier.padding(bottom = 16.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = WarmAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fourteen_day_backup_reminder")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = WarmAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (backupPrefs.lastBackupAt > 0L) {
                                        "It's been over 14 days since your last backup"
                                    } else {
                                        "No backup saved yet"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Back up your StudyVault archive to protect against device loss or uninstall.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = onDismissBackupReminder) {
                                    Text("Later")
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = { showBackupDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("reminder_backup_now_button")
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Back up now", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    }
                }
            }

            // Interrupted import resume banner
            activeImportSession?.let { session ->
                item(key = "resume_import_banner") {
                    Box(Modifier.padding(bottom = 16.dp)) {
                        ResumeImportCard(
                            session = session,
                            onResume = { onResumeImportSession(session) },
                            onDiscard = onDiscardImportSession
                        )
                    }
                }
            }

                if (showSearch) {
                    item(key = "subject_search") {
                        OutlinedTextField(
                            value = subjectSearchQuery,
                            onValueChange = { subjectSearchQuery = it },
                            placeholder = { Text("Search subjects") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (subjectSearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { subjectSearchQuery = "" },
                                        modifier = Modifier.testTag("clear_subject_search_button")
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear subject search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                                .testTag("subject_search_input")
                        )
                    }
                }

                if (subjects.isEmpty()) {
                    item(key = "empty_home_hero") {
                        EmptyHomeHeroCard(
                            onCreateFirstSubject = { showAddDialog = true },
                            onRestoreFromBackup = { emptyHomeRestoreController.launchRestorePicker() },
                            onPopulateSampleData = onPopulateSampleData
                        )
                    }
                } else if (shownSubjects.isEmpty() && query.isNotBlank()) {
                    item(key = "empty_subject_search") {
                        Text(
                            text = "No subjects match \"$query\"",
                            color = VaultColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                } else {
                    items(items = shownSubjects, key = { it.id }) { subject ->
                        val id = subject.id
                        val isDragging = draggingId == id
                        val isSettling = settlingId == id
                        val index = shownSubjects.indexOfFirst { it.id == id }
                        // Colour follows the saved order, so it doesn't change under the finger.
                        val styleIndex = pinnedFirst(subjects).indexOfFirst { it.id == id }.coerceAtLeast(0)
                        Box(
                            modifier = Modifier
                                .then(if (isDragging || isSettling) Modifier else Modifier.animateItem())
                                .fillMaxWidth()
                                .zIndex(if (isDragging || isSettling) 1f else 0f)
                                .graphicsLayer {
                                    if (draggingId == id) {
                                        translationY = itemInfo(id)?.let { draggedTop - it.offset } ?: 0f
                                        scaleX = 1.03f
                                        scaleY = 1.03f
                                    } else if (settlingId == id) {
                                        translationY = settleOffset
                                    }
                                }
                                .overlapNext(if (index == shownSubjects.lastIndex) 0.dp else CardOverlap)
                        ) {
                            StackCard(
                                subject = subject,
                                counts = cardCounts[id],
                                styleIndex = styleIndex,
                                height = if (index == 0) 250.dp else 220.dp,
                                isPinned = id in pinnedIds,
                                isDragging = isDragging,
                                menuExpanded = menuSubjectId == id,
                                onMenuChange = { open -> menuSubjectId = if (open) id else null },
                                dragModifier = Modifier.pointerInput(id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { startDrag(id) },
                                        onDragEnd = { endDrag(cancelled = false) },
                                        onDragCancel = { endDrag(cancelled = true) },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragTotal += amount.y
                                            dragFurthest = maxOf(dragFurthest, abs(dragTotal))
                                            if (canDrag && draggingId == id) {
                                                draggedTop += amount.y
                                                moveIfPassed(id)
                                            }
                                        }
                                    )
                                },
                                onClick = { onSubjectClick(subject) },
                                onTogglePin = {
                                    val updated = if (id in pinnedIds) pinnedIds - id else pinnedIds + id
                                    SubjectPins.save(context, updated)
                                    pinnedIds = updated
                                },
                                onRename = { editingSubject = subject },
                                onArchive = { onArchiveSubject(subject) },
                                onDelete = { pendingDeleteTarget = subject }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val latest = resolvedContinueItems.firstOrNull()
                if (latest != null) {
                    ContinuePill(
                        info = latest,
                        onOpen = {
                            if (latest.isCompleted) onContinueStudyStartAgain(latest) else onContinueStudyClick(latest)
                        },
                        onDismiss = { onDismissContinueStudyItem(latest.topicId) },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(14.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Surface(shape = CircleShape, color = Color.White, shadowElevation = 6.dp) {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.size(72.dp).testTag("add_subject_fab")
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Add Subject",
                            tint = VaultColors.Violet,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
    }

    val usedSubjectColors = remember(subjects) { subjects.map { it.color } }
    val previousSubjectColor = remember(subjects) { subjects.maxByOrNull { it.id }?.color }

    // Add Subject Dialog
    if (showAddDialog) {
        AddEditSubjectDialog(
            initialSubject = null,
            existingColors = usedSubjectColors,
            previousColor = previousSubjectColor,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, color ->
                onAddSubject(name, color)
                showAddDialog = false
            }
        )
    }

    // Rename / Edit Subject Dialog
    editingSubject?.let { subject ->
        AddEditSubjectDialog(
            initialSubject = subject,
            existingColors = usedSubjectColors,
            onDismiss = { editingSubject = null },
            onConfirm = { name, color ->
                onUpdateSubject(subject.id, name, color)
                editingSubject = null
            }
        )
    }

    // Delete Subject Confirmation Dialog (Move to Trash + Impact counts)
    deletingSubject?.let { (subject, impact) ->
        DeleteSubjectConfirmDialog(
            subject = subject,
            impact = impact,
            onDismiss = { deletingSubject = null },
            onConfirm = {
                onDeleteSubject(subject)
                deletingSubject = null
            }
        )
    }

    // Backup & Restore Dialog
    if (showBackupDialog) {
        BackupDialog(
            backupPrefs = backupPrefs,
            onDismiss = { showBackupDialog = false },
            onExportBackup = onExportBackup,
            onImportBackup = onImportBackup,
            onImportBackupWithMode = onImportBackupWithMode,
            onToggleAutoBackup = onToggleAutoBackup,
            onSelectBackupFolder = onSelectBackupFolder,
            onRunBackupToFolder = onRunBackupToFolder,
            onMarkUninstallWarningShown = onMarkUninstallWarningShown
        )
    }

    // One-time uninstall data-safety warning
    if (showUninstallWarning) {
        AlertDialog(
            onDismissRequest = {
                showUninstallWarning = false
                onMarkUninstallWarningShown()
            },
            icon = { Icon(Icons.Default.Shield, contentDescription = null, tint = DeepTeal) },
            title = { Text("Keep your study data safe") },
            text = {
                Text(
                    "StudyVault keeps all your papers, memos, and notes offline on this device. Uninstalling the app will erase local data unless you save a backup outside the app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUninstallWarning = false
                        onMarkUninstallWarningShown()
                        showBackupDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    modifier = Modifier.testTag("uninstall_warning_setup_backup_button")
                ) {
                    Text("Set up backup")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showUninstallWarning = false
                        onMarkUninstallWarningShown()
                    },
                    modifier = Modifier.testTag("uninstall_warning_dismiss_button")
                ) {
                    Text("Got it")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

/** Takes up less height than it draws, so the next card in the list sits on top of its bottom edge. */
private fun Modifier.overlapNext(overlap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val height = (placeable.height - overlap.roundToPx()).coerceAtLeast(0)
    layout(placeable.width, height) { placeable.place(0, 0) }
}

@Composable
private fun StackCard(
    subject: SubjectEntity,
    counts: SubjectCardCounts?,
    styleIndex: Int,
    height: Dp,
    isPinned: Boolean,
    isDragging: Boolean,
    menuExpanded: Boolean,
    onMenuChange: (Boolean) -> Unit,
    dragModifier: Modifier,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val style = styleIndex % 3
    val top by animateColorAsState(
        when (style) { 0 -> VaultColors.Violet; 1 -> VaultColors.Night; else -> Color.White },
        label = "cardTop"
    )
    val bottom by animateColorAsState(
        when (style) { 0 -> VaultColors.Indigo; 1 -> VaultColors.Night; else -> Color.White },
        label = "cardBottom"
    )
    val content by animateColorAsState(if (style == 2) VaultColors.Ink else Color.White, label = "cardText")
    val secondary = when (style) {
        0 -> Color.White.copy(alpha = 0.9f)
        1 -> VaultColors.NightMuted
        else -> VaultColors.Muted
    }
    val shape = RoundedCornerShape(36.dp)

    val parts = buildList {
        if (counts != null) {
            add("${counts.questionCount} ${if (counts.questionCount == 1) "question" else "questions"}")
            if (counts.paperCount > 0) {
                add("${counts.paperCount} ${if (counts.paperCount == 1) "paper" else "papers"}")
            }
        }
        TimerSettings.formatLastPractisedAgo(subject.lastPractisedAt)
            ?.let { add("Practised " + it.removePrefix("Last practised: ").lowercase()) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .shadow(if (isDragging) 28.dp else 14.dp, shape)
            .clip(shape)
            .background(Brush.linearGradient(listOf(top, bottom)))
            .clickable(onClick = onClick)
            // After clickable, so a long press is consumed here and never also counts as a tap.
            .then(dragModifier)
            .testTag("subject_card_${subject.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 30.dp, end = 14.dp, top = 26.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f).padding(top = 2.dp)) {
                Text(
                    text = subject.name,
                    fontSize = 34.sp,
                    lineHeight = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = parts.joinToString(" · ").ifBlank { "Nothing added yet" },
                    fontSize = 16.sp,
                    color = secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("subject_last_practised_${subject.id}")
                )
            }
            if (isPinned) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = "Pinned",
                    tint = content,
                    modifier = Modifier.padding(top = 14.dp).size(20.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { onMenuChange(true) },
                    modifier = Modifier.testTag("subject_options_${subject.id}")
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Subject options", tint = content)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { onMenuChange(false) }) {
                    DropdownMenuItem(
                        text = { Text(if (isPinned) "Unpin" else "Pin to top") },
                        leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                        onClick = { onMenuChange(false); onTogglePin() },
                        modifier = Modifier.testTag("menu_pin_subject_${subject.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Rename Subject") },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                        onClick = { onMenuChange(false); onRename() },
                        modifier = Modifier.testTag("menu_rename_subject_${subject.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Archive subject") },
                        leadingIcon = { Icon(Icons.Default.Archive, contentDescription = null) },
                        onClick = { onMenuChange(false); onArchive() },
                        modifier = Modifier.testTag("menu_archive_subject_${subject.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Delete Subject", color = DangerRed) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) },
                        onClick = { onMenuChange(false); onDelete() },
                        modifier = Modifier.testTag("menu_delete_subject_${subject.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinuePill(
    info: ContinueStudyInfo,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = VaultColors.Ink,
        shadowElevation = 6.dp,
        modifier = modifier.testTag("continue_studying_section")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .heightIn(min = 72.dp)
                .padding(start = 28.dp, end = 8.dp)
                .testTag("continue_study_card_${info.topicId}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (info.isCompleted) {
                    "${info.topicName} done · Start again"
                } else {
                    "Continue ${info.topicName} · ${info.questionNumber} of ${info.totalQuestions}"
                },
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("continue_study_dismiss_${info.topicId}")
            ) {
                Icon(
                    Icons.Default.Clear,
                    contentDescription = "Remove ${info.topicName} from Continue studying",
                    tint = VaultColors.NightMuted
                )
            }
        }
    }
}

@Composable
private fun ResumeImportCard(
    session: SavedImportSession,
    onResume: () -> Unit,
    onDiscard: () -> Unit
) {
    val fileCount = session.paperPaths.size + session.memoPaths.size
    val cropCount = session.questionFragments.size + session.answerFragments.size
    val detailParts = buildList {
        if (fileCount > 0) add("$fileCount loaded file${if (fileCount == 1) "" else "s"}")
        if (cropCount > 0) add("$cropCount queued crop${if (cropCount == 1) "" else "s"}")
        if (session.savedCountInSession > 0) add("${session.savedCountInSession} saved")
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("resume_import_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, WarmAmber.copy(alpha = 0.65f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = WarmAmber
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Resume import?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (detailParts.isNotEmpty()) {
                            detailParts.joinToString(" • ")
                        } else {
                            "Unfinished paper import session ready"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDiscard,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("discard_import_button")
                ) {
                    Text("Discard", color = DangerRed, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("resume_import_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Resume", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EmptyHomeHeroCard(
    onCreateFirstSubject: () -> Unit,
    onRestoreFromBackup: () -> Unit,
    onPopulateSampleData: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("create_first_subject_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoStories,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Create your first subject",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Organise your past papers, answer memos, and notes offline in one place.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onCreateFirstSubject,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("create_first_subject_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Create your first subject", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onRestoreFromBackup,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_home_restore_button")
            ) {
                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp), tint = DeepTeal)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Restore from backup", fontWeight = FontWeight.SemiBold, color = DeepTeal)
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onPopulateSampleData,
                modifier = Modifier.testTag("empty_home_starter_subjects_button")
            ) {
                Text("Or add sample subjects to explore", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

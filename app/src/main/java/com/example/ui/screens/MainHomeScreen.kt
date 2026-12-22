package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.SubjectDeleteImpact
import com.example.data.util.BackupPreferences
import com.example.data.util.BackupPrefsState
import com.example.data.util.BackupRestoreMode
import com.example.data.util.SavedImportSession
import com.example.data.util.TimerSettings
import com.example.ui.components.AddEditSubjectDialog
import com.example.ui.components.BackupDialog
import com.example.ui.components.DeleteSubjectConfirmDialog
import com.example.ui.components.StatsStrip
import com.example.ui.components.rememberBackupRestoreController
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import com.example.ui.viewmodel.ContinueStudyInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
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
    onOpenSettings: () -> Unit = {}
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var deletingSubject by remember { mutableStateOf<Pair<SubjectEntity, SubjectDeleteImpact>?>(null) }
    var subjectSearchQuery by remember { mutableStateOf("") }

    val orderedSubjects = remember { mutableStateListOf<SubjectEntity>() }
    var draggingSubjectId by remember { mutableStateOf<Long?>(null) }
    var dragTranslation by remember { mutableStateOf(Offset.Zero) }
    val cardBoundsMap = remember { mutableStateMapOf<Long, Rect>() }

    LaunchedEffect(subjects, draggingSubjectId) {
        if (draggingSubjectId == null) {
            orderedSubjects.clear()
            orderedSubjects.addAll(subjects)
        }
    }

    val filteredSubjects = remember(orderedSubjects.toList(), subjectSearchQuery) {
        val q = subjectSearchQuery.trim()
        if (q.isBlank()) {
            orderedSubjects.toList()
        } else {
            orderedSubjects.filter { it.name.contains(q, ignoreCase = true) }
        }
    }
    val canDragReorder = subjectSearchQuery.isBlank() && orderedSubjects.size > 1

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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(DeepTeal),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "StudyVault",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Offline Knowledge Repository",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showBackupDialog = true },
                        modifier = Modifier.testTag("backup_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderZip,
                            contentDescription = "Backup & Restore",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("main_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = DeepTeal,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = "Add Subject") },
                text = { Text("Add Subject", fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("add_subject_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("main_content_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Gentle 14-day no-backup reminder banner
            if (showFourteenDayReminder) {
                item(key = "backup_reminder_banner") {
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

            // Interrupted import resume banner
            activeImportSession?.let { session ->
                item(key = "resume_import_banner") {
                    ResumeImportCard(
                        session = session,
                        onResume = { onResumeImportSession(session) },
                        onDiscard = onDiscardImportSession
                    )
                }
            }

            // Continue studying list (up to 5 most recent, newest first, never expiring)
            val resolvedContinueItems = if (continueStudyItems.isNotEmpty()) {
                continueStudyItems
            } else {
                listOfNotNull(continueStudyItem)
            }
            if (resolvedContinueItems.isNotEmpty()) {
                item(key = "continue_studying_section") {
                    ContinueStudyingSection(
                        items = resolvedContinueItems,
                        onOpen = { info ->
                            if (info.isCompleted) {
                                onContinueStudyStartAgain(info)
                            } else {
                                onContinueStudyClick(info)
                            }
                        },
                        onStartAgain = onContinueStudyStartAgain,
                        onDismiss = { info -> onDismissContinueStudyItem(info.topicId) }
                    )
                }
            }

            // Stats Strip (Live from DB)
            item {
                StatsStrip(stats = stats)
            }

            // Section Header + Subject Search
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "My Subjects",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (subjects.isNotEmpty()) {
                            Text(
                                text = if (canDragReorder) "${subjects.size} enrolled • Drag handle to reorder" else "${subjects.size} enrolled",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (subjects.isNotEmpty()) {
                        OutlinedTextField(
                            value = subjectSearchQuery,
                            onValueChange = { subjectSearchQuery = it },
                            placeholder = { Text("Search subjects...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search subjects",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            trailingIcon = {
                                if (subjectSearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { subjectSearchQuery = "" },
                                        modifier = Modifier.testTag("clear_subject_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Clear subject search"
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("subject_search_input")
                        )
                    }
                }
            }

            // Empty State, Search Empty State, or Full-Width Subject Cards (1 per row)
            if (subjects.isEmpty()) {
                item(key = "empty_home_hero") {
                    EmptyHomeHeroCard(
                        onCreateFirstSubject = { showAddDialog = true },
                        onRestoreFromBackup = { emptyHomeRestoreController.launchRestorePicker() },
                        onPopulateSampleData = onPopulateSampleData
                    )
                }
            } else if (filteredSubjects.isEmpty()) {
                item(key = "empty_subject_search") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No subjects match \"$subjectSearchQuery\"",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { subjectSearchQuery = "" }) {
                                Text("Clear search")
                            }
                        }
                    }
                }
            } else {
                items(
                    items = filteredSubjects,
                    key = { it.id }
                ) { subject ->
                    val isDragging = draggingSubjectId == subject.id
                    val updatedBounds = rememberUpdatedState(cardBoundsMap.toMap())
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = dragTranslation.y
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            }
                            .onGloballyPositioned { coords ->
                                cardBoundsMap[subject.id] = coords.boundsInParent()
                            }
                    ) {
                        SubjectCard(
                            subject = subject,
                            canReorder = canDragReorder,
                            isDragging = isDragging,
                            dragHandleModifier = if (canDragReorder) {
                                Modifier.pointerInput(subject.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingSubjectId = subject.id
                                            dragTranslation = Offset.Zero
                                        },
                                        onDragCancel = {
                                            draggingSubjectId = null
                                            dragTranslation = Offset.Zero
                                        },
                                        onDragEnd = {
                                            val finalOrder = orderedSubjects.map { it.id }
                                            draggingSubjectId = null
                                            dragTranslation = Offset.Zero
                                            if (finalOrder.isNotEmpty()) {
                                                onReorderSubjects(finalOrder)
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragTranslation += dragAmount
                                            val currentIdx = orderedSubjects.indexOfFirst { it.id == subject.id }
                                            val bounds = updatedBounds.value[subject.id]
                                            if (currentIdx >= 0 && bounds != null) {
                                                val draggedCenter = Offset(bounds.center.x, bounds.center.y + dragTranslation.y)
                                                val target = updatedBounds.value.entries.firstOrNull { (otherId, otherRect) ->
                                                    otherId != subject.id &&
                                                        otherRect.contains(draggedCenter) &&
                                                        orderedSubjects.any { it.id == otherId }
                                                }
                                                if (target != null) {
                                                    val targetIdx = orderedSubjects.indexOfFirst { it.id == target.key }
                                                    if (targetIdx >= 0 && targetIdx != currentIdx) {
                                                        val moved = orderedSubjects.removeAt(currentIdx)
                                                        orderedSubjects.add(targetIdx, moved)
                                                        dragTranslation = Offset(
                                                            dragTranslation.x,
                                                            dragTranslation.y - (target.value.center.y - bounds.center.y)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            } else {
                                Modifier
                            },
                            onClick = { onSubjectClick(subject) },
                            onRename = { editingSubject = subject },
                            onArchive = { onArchiveSubject(subject) },
                            onDelete = { pendingDeleteTarget = subject }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubjectCard(
    subject: SubjectEntity,
    canReorder: Boolean = false,
    isDragging: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val subjectColor = Color(subject.color)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("subject_card_${subject.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 8.dp else 2.dp),
        border = BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canReorder) {
                Box(
                    modifier = dragHandleModifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("subject_drag_handle_${subject.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Drag to reorder ${subject.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(subjectColor.copy(alpha = 0.15f))
                    .border(2.dp, subjectColor, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = subjectColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = subject.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val lastPractisedText = remember(subject.lastPractisedAt) {
                    TimerSettings.formatLastPractisedAgo(subject.lastPractisedAt)
                }
                val subtitleText = lastPractisedText ?: "Tap to open • Long press for options"
                var subtitleFontSize by remember(subtitleText) {
                    mutableStateOf(if (lastPractisedText != null) 13.sp else 12.sp)
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = subtitleFontSize),
                    color = if (lastPractisedText != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (lastPractisedText != null) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (result.didOverflowWidth && subtitleFontSize > 9.sp) {
                            subtitleFontSize = (subtitleFontSize.value - 0.5f).sp
                        }
                    },
                    modifier = Modifier.testTag("subject_last_practised_${subject.id}")
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("subject_options_${subject.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Subject options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename Subject") },
                        leadingIcon = {
                            Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("menu_rename_subject_${subject.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Archive subject") },
                        leadingIcon = {
                            Icon(Icons.Default.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            menuExpanded = false
                            onArchive()
                        },
                        modifier = Modifier.testTag("menu_archive_subject_${subject.id}")
                    )
                    DropdownMenuItem(
                        text = { Text("Delete Subject", color = DangerRed) },
                        leadingIcon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("menu_delete_subject_${subject.id}")
                    )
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
private fun ContinueStudyingSection(
    items: List<ContinueStudyInfo>,
    onOpen: (ContinueStudyInfo) -> Unit,
    onStartAgain: (ContinueStudyInfo) -> Unit,
    onDismiss: (ContinueStudyInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("continue_studying_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Continue studying",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        items.forEach { info ->
            ContinueStudyCard(
                info = info,
                onClick = { onOpen(info) },
                onStartAgain = { onStartAgain(info) },
                onDismiss = { onDismiss(info) }
            )
        }
    }
}

@Composable
private fun ContinueStudyCard(
    info: ContinueStudyInfo,
    onClick: () -> Unit,
    onStartAgain: () -> Unit,
    onDismiss: () -> Unit
) {
    val barColor = Color(info.topicColor)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("continue_study_card_${info.topicId}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(barColor)
                    .testTag("continue_study_color_bar_${info.topicId}")
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = info.subjectName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = info.topicName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (info.isCompleted) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Done",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .testTag("continue_study_done_${info.topicId}")
                            )
                        }
                        Text(
                            text = "Start again",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(onClick = onStartAgain)
                                .testTag("continue_study_start_again_${info.topicId}")
                        )
                    }
                } else {
                    Text(
                        text = "Question ${info.questionNumber} of ${info.totalQuestions}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("continue_study_position_${info.topicId}")
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("continue_study_dismiss_${info.topicId}")
            ) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = "Remove ${info.topicName} from Continue studying",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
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

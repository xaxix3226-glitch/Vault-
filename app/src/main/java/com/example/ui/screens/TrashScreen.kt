package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.Composable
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
import com.example.data.repository.TrashEntry
import com.example.data.repository.TrashSubjectGroup
import com.example.data.util.ReferenceSheetStorage
import com.example.data.util.StorageManager
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    trashGroups: List<TrashSubjectGroup>,
    onBack: () -> Unit,
    onRestoreSubject: (Long) -> Unit,
    onRestoreTopic: (Long) -> Unit,
    onRestoreQuestion: (Long) -> Unit,
    onRestorePaper: (Long) -> Unit = {},
    onRestorePaperFolder: (Long) -> Unit = {},
    onRestoreNote: (Long) -> Unit,
    onRestoreDocument: (Long) -> Unit,
    onRestoreFolder: (Long) -> Unit,
    onRestoreAiJob: (Long) -> Unit = {},
    onRestoreReferenceSheet: (Long) -> Unit = {},
    onDeleteSubjectForever: (Long) -> Unit,
    onDeleteTopicForever: (Long) -> Unit,
    onDeleteQuestionForever: (Long) -> Unit,
    onDeletePaperForever: (Long) -> Unit = {},
    onDeletePaperFolderForever: (Long) -> Unit = {},
    onDeleteNoteForever: (Long) -> Unit,
    onDeleteDocumentForever: (Long) -> Unit,
    onDeleteFolderForever: (Long) -> Unit,
    onDeleteAiJobForever: (Long) -> Unit = {},
    onDeleteReferenceSheetForever: (Long) -> Unit = {},
    onEmptyTrash: () -> Unit
) {
    BackHandler { onBack() }

    val totalEntries = remember(trashGroups) { trashGroups.sumOf { it.entries.size } }
    var pendingDeleteForever by remember { mutableStateOf<TrashEntry?>(null) }
    var confirmingEmptyTrash by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Trash",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (totalEntries == 0) {
                                "No deleted items"
                            } else {
                                "Items stay here until you restore or delete forever"
                            },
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
                        modifier = Modifier.testTag("trash_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (totalEntries > 0) {
                        TextButton(
                            onClick = { confirmingEmptyTrash = true },
                            modifier = Modifier.testTag("empty_trash_button")
                        ) {
                            Text(
                                text = "Empty trash",
                                color = DangerRed,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("trash_top_bar")
            )
        }
    ) { innerPadding ->
        if (trashGroups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("empty_trash_container"),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = AppIcons.DeleteOutline,
                    title = "Trash is Empty",
                    message = "Deleted subjects, topics, questions, notes, and PDFs move here first so nothing is ever lost by mistake.",
                    actionLabel = "Go back",
                    onActionClick = onBack
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .testTag("trash_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                trashGroups.forEach { group ->
                    item(key = "group_header_${group.subjectId}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(group.subjectColor))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = group.subjectName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (group.isSubjectTrashed) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = DangerRed.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "Subject deleted",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DangerRed,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = group.entries,
                        key = { it.key }
                    ) { entry ->
                        TrashEntryCard(
                            entry = entry,
                            onRestore = {
                                when (entry) {
                                    is TrashEntry.SubjectEntry -> onRestoreSubject(entry.subject.id)
                                    is TrashEntry.TopicEntry -> onRestoreTopic(entry.topic.id)
                                    is TrashEntry.QuestionEntry -> onRestoreQuestion(entry.question.id)
                                    is TrashEntry.PaperEntry -> onRestorePaper(entry.paper.id)
                                    is TrashEntry.PaperFolderEntry -> onRestorePaperFolder(entry.folder.id)
                                    is TrashEntry.NoteEntry -> onRestoreNote(entry.note.id)
                                    is TrashEntry.DocumentEntry -> onRestoreDocument(entry.document.id)
                                    is TrashEntry.FolderEntry -> onRestoreFolder(entry.folder.id)
                                    is TrashEntry.AiJobEntry -> onRestoreAiJob(entry.job.id)
                                    is TrashEntry.ReferenceSheetEntry -> onRestoreReferenceSheet(entry.sheet.id)
                                }
                            },
                            onDeleteForever = { pendingDeleteForever = entry }
                        )
                    }
                }
            }
        }
    }

    pendingDeleteForever?.let { entry ->
        val itemName = describeEntryTitle(entry)
        AlertDialog(
            onDismissRequest = { pendingDeleteForever = null },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Delete \"$itemName\" forever?") },
            text = {
                Text(
                    "This will permanently erase \"$itemName\" and its stored files from your device. This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (entry) {
                            is TrashEntry.SubjectEntry -> onDeleteSubjectForever(entry.subject.id)
                            is TrashEntry.TopicEntry -> onDeleteTopicForever(entry.topic.id)
                            is TrashEntry.QuestionEntry -> onDeleteQuestionForever(entry.question.id)
                            is TrashEntry.PaperEntry -> onDeletePaperForever(entry.paper.id)
                            is TrashEntry.PaperFolderEntry -> onDeletePaperFolderForever(entry.folder.id)
                            is TrashEntry.NoteEntry -> onDeleteNoteForever(entry.note.id)
                            is TrashEntry.DocumentEntry -> onDeleteDocumentForever(entry.document.id)
                            is TrashEntry.FolderEntry -> onDeleteFolderForever(entry.folder.id)
                            is TrashEntry.AiJobEntry -> onDeleteAiJobForever(entry.job.id)
                            is TrashEntry.ReferenceSheetEntry -> onDeleteReferenceSheetForever(entry.sheet.id)
                        }
                        pendingDeleteForever = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_delete_forever_button")
                ) {
                    Text("Delete forever")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeleteForever = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Keep in Trash")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (confirmingEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmingEmptyTrash = false },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Empty Trash?") },
            text = {
                Text(
                    "Permanently delete all $totalEntries ${if (totalEntries == 1) "item" else "items"} in Trash and remove their stored files? This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmingEmptyTrash = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("confirm_empty_trash_button")
                ) {
                    Text("Empty trash")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmingEmptyTrash = false }) {
                    Text("Cancel")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun TrashEntryCard(
    entry: TrashEntry,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val dateLabel = remember(entry.deletedAt) {
        if (entry.deletedAt > 0L) {
            "Deleted ${SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(entry.deletedAt))}"
        } else {
            "In Trash"
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trash_item_${entry.key}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TrashThumbnailOrIcon(entry)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = describeEntryTitle(entry),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${describeEntrySubtitle(entry)} • $dateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDeleteForever,
                    border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("trash_delete_forever_${entry.key}")
                ) {
                    Icon(
                        imageVector = AppIcons.DeleteForever,
                        contentDescription = null,
                        tint = DangerRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Delete forever", color = DangerRed, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onRestore,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("trash_restore_${entry.key}")
                ) {
                    Icon(
                        imageVector = AppIcons.RestoreFromTrash,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TrashThumbnailOrIcon(entry: TrashEntry) {
    val context = LocalContext.current
    val thumbFile: File? = when (entry) {
        is TrashEntry.QuestionEntry -> entry.question.questionImagePath?.let { File(it) }?.takeIf { it.exists() }
        is TrashEntry.PaperEntry -> entry.paper.coverPath?.let { File(it) }?.takeIf { it.exists() }
        is TrashEntry.DocumentEntry -> entry.document.coverPath?.let { File(it) }?.takeIf { it.exists() }
        is TrashEntry.ReferenceSheetEntry -> entry.sheet.getImagePaths().firstOrNull()?.let { rel ->
            ReferenceSheetStorage.resolveSheetFile(context, rel)
        }?.takeIf { it.exists() }
        else -> null
    }
    if (thumbFile != null) {
        AsyncImage(
            model = thumbFile,
            contentDescription = describeEntryTitle(entry),
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        val (icon, bg, tint) = when (entry) {
            is TrashEntry.SubjectEntry -> Triple(AppIcons.Folder, TealContainer, DeepTeal)
            is TrashEntry.TopicEntry -> Triple(AppIcons.FolderOpen, TealContainer, DeepTeal)
            is TrashEntry.QuestionEntry -> Triple(AppIcons.Help, TealContainer, DeepTeal)
            is TrashEntry.PaperEntry -> Triple(AppIcons.Pdf, TealContainer, DeepTeal)
            is TrashEntry.PaperFolderEntry -> Triple(AppIcons.Folder, TealContainer, DeepTeal)
            is TrashEntry.NoteEntry -> Triple(AppIcons.Document, WarmAmber.copy(alpha = 0.16f), WarmAmber)
            is TrashEntry.DocumentEntry -> Triple(AppIcons.Pdf, DangerRed.copy(alpha = 0.12f), DangerRed)
            is TrashEntry.FolderEntry -> Triple(AppIcons.Folder, WarmAmber.copy(alpha = 0.16f), WarmAmber)
            is TrashEntry.AiJobEntry -> Triple(AppIcons.AiSparkle, TealContainer, DeepTeal)
            is TrashEntry.ReferenceSheetEntry -> Triple(AppIcons.Functions, TealContainer, DeepTeal)
        }
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

private fun describeEntryTitle(entry: TrashEntry): String = when (entry) {
    is TrashEntry.SubjectEntry -> "Subject: ${entry.subject.name}"
    is TrashEntry.TopicEntry -> "Topic: ${entry.topic.name}"
    is TrashEntry.QuestionEntry -> entry.question.label ?: "Question #${entry.question.id}"
    is TrashEntry.PaperEntry -> "Paper: ${entry.paper.name}"
    is TrashEntry.PaperFolderEntry -> "Paper folder: ${entry.folder.name}"
    is TrashEntry.NoteEntry -> entry.note.title.ifBlank { "Untitled Note" }
    is TrashEntry.DocumentEntry -> entry.document.displayName
    is TrashEntry.FolderEntry -> "Folder: ${entry.folder.name}"
    is TrashEntry.AiJobEntry -> "AI job: ${entry.job.promptText}"
    is TrashEntry.ReferenceSheetEntry -> "Reference sheet: ${entry.sheet.name}"
}

private fun describeEntrySubtitle(entry: TrashEntry): String = when (entry) {
    is TrashEntry.SubjectEntry -> buildList {
        if (entry.topicCount > 0) add("${entry.topicCount} topics")
        if (entry.questionCount > 0) add("${entry.questionCount} questions")
        if (entry.noteCount > 0) add("${entry.noteCount} notes")
        if (entry.pdfCount > 0) add("${entry.pdfCount} PDFs")
        if (entry.paperCount > 0) add("${entry.paperCount} papers")
    }.joinToString(" · ").ifEmpty { "Empty subject" }
    is TrashEntry.TopicEntry -> "${entry.questionCount} ${if (entry.questionCount == 1) "question" else "questions"}" +
        if (entry.memoCount > 0) " (${entry.memoCount} memos)" else ""
    is TrashEntry.QuestionEntry -> "In ${entry.topicName}"
    is TrashEntry.PaperEntry -> "${entry.paper.pageCount} p · ${StorageManager.formatBytes(entry.paper.paperSizeBytes + entry.paper.memoSizeBytes)}" +
        if (entry.paper.hasMemo()) " (+ memo)" else ""
    is TrashEntry.PaperFolderEntry -> "${entry.paperCount} ${if (entry.paperCount == 1) "paper" else "papers"}"
    is TrashEntry.NoteEntry -> "Written note"
    is TrashEntry.DocumentEntry -> "${entry.document.pageCount} p · ${StorageManager.formatBytes(entry.document.sizeBytes)}"
    is TrashEntry.FolderEntry -> "Notes folder"
    is TrashEntry.AiJobEntry -> "In ${entry.topicName} · ${entry.paperCount} ${if (entry.paperCount == 1) "paper" else "papers"}"
    is TrashEntry.ReferenceSheetEntry -> "${entry.imageCount} ${if (entry.imageCount == 1) "image" else "images"} · " +
        if (entry.sheet.allTopics) "All topics" else "${entry.topicCount} topics"
}

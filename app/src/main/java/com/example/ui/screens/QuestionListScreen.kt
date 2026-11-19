package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Score
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.components.DeleteQuestionConfirmDialog
import com.example.ui.components.EditQuestionLabelDialog
import com.example.ui.components.EditQuestionMarksDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FullScreenZoomViewer
import com.example.ui.components.MoveQuestionTopicDialog
import com.example.ui.components.QuestionLongPressActionsDialog
import com.example.ui.components.StrandImageDisplay
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File

private val NavyAnswerButton = Color(0xFF0E2A42)

private val longSetSaver = listSaver<Set<Long>, Long>(
    save = { it.toList() },
    restore = { it.toSet() }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionListScreen(
    topicName: String,
    currentTopicId: Long,
    allTopics: List<TopicEntity>,
    questions: List<QuestionEntity>,
    suggestedMarks: Int? = null,
    onBack: () -> Unit,
    onQuestionClick: (questionId: Long, index: Int) -> Unit,
    onOpenImportEngine: () -> Unit,
    onReplaceQuestionCrop: (questionId: Long) -> Unit,
    onReplaceAnswerCrop: (questionId: Long) -> Unit,
    onToggleFavourite: (QuestionEntity) -> Unit,
    onUpdateLabel: (id: Long, label: String?) -> Unit,
    onUpdateMarks: (id: Long, marks: Int?) -> Unit = { _, _ -> },
    onMoveTopic: (id: Long, newTopicId: Long) -> Unit,
    onDeleteQuestion: (QuestionEntity) -> Unit
) {
    BackHandler { onBack() }

    var editingQuestionLabel by remember { mutableStateOf<QuestionEntity?>(null) }
    var editingQuestionMarks by remember { mutableStateOf<QuestionEntity?>(null) }
    var longPressActionQuestion by remember { mutableStateOf<Pair<QuestionEntity, String>?>(null) }
    var movingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var deletingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var expandedAnswerIds by rememberSaveable(stateSaver = longSetSaver) { mutableStateOf(emptySet()) }
    var zoomTarget by remember { mutableStateOf<Pair<File, String>?>(null) }

    val currentTopicColor = remember(allTopics, currentTopicId) {
        allTopics.firstOrNull { it.id == currentTopicId }?.color
    }

    Scaffold(
        containerColor = Color.White,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentTopicColor != null) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(currentTopicColor))
                                    .testTag("question_list_topic_color_dot")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Column {
                            Text(
                                text = topicName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${questions.size} practice ${if (questions.size == 1) "question" else "questions"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("question_list_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to topics"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("question_list_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenImportEngine,
                containerColor = DeepTeal,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Crop, contentDescription = "Import & Crop") },
                text = { Text("Import & Crop", fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("add_question_fab")
            )
        }
    ) { innerPadding ->
        if (questions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(OffWhiteBackground)
                    .testTag("empty_questions_container"),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = Icons.Default.Crop,
                    title = "No questions yet",
                    message = "Import a Paper & Memo PDF or screenshots to crop and practice questions in this topic.",
                    actionLabel = "Import & Crop",
                    onActionClick = onOpenImportEngine
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(Color.White)
                    .testTag("questions_scroll_list"),
                contentPadding = PaddingValues(top = 6.dp, bottom = 92.dp)
            ) {
                itemsIndexed(
                    items = questions,
                    key = { _, q -> q.id }
                ) { index, question ->
                    val isAnswerExpanded = question.id in expandedAnswerIds
                    PastPaperFeedItem(
                        question = question,
                        index = index,
                        isAnswerExpanded = isAnswerExpanded,
                        showBottomDivider = index < questions.lastIndex,
                        onToggleExpandAnswer = {
                            expandedAnswerIds = if (isAnswerExpanded) {
                                expandedAnswerIds - question.id
                            } else {
                                expandedAnswerIds + question.id
                            }
                        },
                        onZoomImage = { file, title -> zoomTarget = Pair(file, title) },
                        onOpenFocusViewer = { onQuestionClick(question.id, index) },
                        onLongPressQuestion = {
                            longPressActionQuestion = Pair(question, question.label ?: "Q${index + 1}")
                        },
                        onToggleFavourite = { onToggleFavourite(question) },
                        onEditMarks = { editingQuestionMarks = question },
                        onEditLabel = { editingQuestionLabel = question },
                        onReplaceQuestionCrop = { onReplaceQuestionCrop(question.id) },
                        onReplaceAnswerCrop = { onReplaceAnswerCrop(question.id) },
                        onMoveTopic = { movingQuestion = question },
                        onDelete = { deletingQuestion = question }
                    )
                }
            }
        }
    }

    zoomTarget?.let { (file, label) ->
        FullScreenZoomViewer(
            imageFile = file,
            contentDescription = label,
            onDismiss = { zoomTarget = null }
        )
    }

    longPressActionQuestion?.let { (question, displayLabel) ->
        QuestionLongPressActionsDialog(
            questionLabel = displayLabel,
            currentMarks = question.marks,
            onDismiss = { longPressActionQuestion = null },
            onEditMarks = { editingQuestionMarks = question },
            onEditLabel = { editingQuestionLabel = question },
            onReplaceQuestionCrop = { onReplaceQuestionCrop(question.id) },
            onReplaceAnswerCrop = { onReplaceAnswerCrop(question.id) },
            onMoveTopic = { movingQuestion = question },
            onDelete = { deletingQuestion = question }
        )
    }

    editingQuestionMarks?.let { question ->
        EditQuestionMarksDialog(
            initialMarks = question.marks,
            suggestedMarks = suggestedMarks,
            onDismiss = { editingQuestionMarks = null },
            onConfirm = { newMarks ->
                onUpdateMarks(question.id, newMarks)
                editingQuestionMarks = null
            }
        )
    }

    editingQuestionLabel?.let { question ->
        EditQuestionLabelDialog(
            initialLabel = question.label,
            onDismiss = { editingQuestionLabel = null },
            onConfirm = { newLabel ->
                onUpdateLabel(question.id, newLabel)
                editingQuestionLabel = null
            }
        )
    }

    movingQuestion?.let { question ->
        MoveQuestionTopicDialog(
            topics = allTopics,
            currentTopicId = currentTopicId,
            onDismiss = { movingQuestion = null },
            onConfirm = { targetTopicId ->
                onMoveTopic(question.id, targetTopicId)
                movingQuestion = null
            }
        )
    }

    deletingQuestion?.let { question ->
        DeleteQuestionConfirmDialog(
            question = question,
            onDismiss = { deletingQuestion = null },
            onConfirm = {
                onDeleteQuestion(question)
                deletingQuestion = null
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PastPaperFeedItem(
    question: QuestionEntity,
    index: Int,
    isAnswerExpanded: Boolean,
    showBottomDivider: Boolean,
    onToggleExpandAnswer: () -> Unit,
    onZoomImage: (File, String) -> Unit,
    onOpenFocusViewer: () -> Unit,
    onLongPressQuestion: () -> Unit,
    onToggleFavourite: () -> Unit,
    onEditMarks: () -> Unit,
    onEditLabel: () -> Unit,
    onReplaceQuestionCrop: () -> Unit,
    onReplaceAnswerCrop: () -> Unit,
    onMoveTopic: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val displayLabel = question.label ?: "Q${index + 1}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White)
            .combinedClickable(
                onClick = onOpenFocusViewer,
                onLongClick = onLongPressQuestion
            )
            .testTag("question_item_${question.id}")
    ) {
        // 1. Edge-to-edge full-width Question image (clean paper sheet look matching video)
        val qFile = question.questionImagePath?.let { File(it) }
        if (qFile != null && qFile.exists()) {
            StrandImageDisplay(
                imageFile = qFile,
                contentDescription = displayLabel,
                onClick = { onZoomImage(qFile, displayLabel) },
                onLongClick = onLongPressQuestion,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("feed_question_image_${question.id}")
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OffWhiteBackground)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$displayLabel (Question image missing)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. Minimal action strip directly under the image: subtle label + marks badge + heart + overflow menu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                question.marks?.let { marks ->
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = TealContainer,
                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onEditMarks() }
                            .testTag("question_marks_badge_${question.id}")
                    ) {
                        Text(
                            text = "$marks ${if (marks == 1) "mark" else "marks"}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleFavourite,
                    modifier = Modifier.testTag("favourite_button_${question.id}")
                ) {
                    Icon(
                        imageVector = if (question.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (question.isFavourite) "Remove favourite" else "Add to favourites",
                        tint = if (question.isFavourite) DangerRed else Color(0xFF1E293B),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("question_more_options_${question.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Focus Viewer & Timer") },
                            leadingIcon = {
                                Icon(Icons.Default.OpenInFull, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenFocusViewer()
                            },
                            modifier = Modifier.testTag("menu_focus_viewer_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit marks") },
                            leadingIcon = {
                                Icon(Icons.Default.Score, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditMarks()
                            },
                            modifier = Modifier.testTag("menu_edit_marks_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Replace Question Crop") },
                            leadingIcon = {
                                Icon(Icons.Default.Crop, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onReplaceQuestionCrop()
                            },
                            modifier = Modifier.testTag("menu_replace_question_crop_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Replace Answer Memo") },
                            leadingIcon = {
                                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = WarmAmber)
                            },
                            onClick = {
                                menuExpanded = false
                                onReplaceAnswerCrop()
                            },
                            modifier = Modifier.testTag("menu_replace_answer_crop_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Label") },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onEditLabel()
                            },
                            modifier = Modifier.testTag("menu_edit_label_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Another Topic") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, tint = DeepTeal)
                            },
                            onClick = {
                                menuExpanded = false
                                onMoveTopic()
                            },
                            modifier = Modifier.testTag("menu_move_topic_${question.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Question", color = DangerRed) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("menu_delete_question_${question.id}")
                        )
                    }
                }
            }
        }

        // 3. Full-width solid dark navy "View Answers" button matching reference video
        Button(
            onClick = onToggleExpandAnswer,
            colors = ButtonDefaults.buttonColors(
                containerColor = NavyAnswerButton,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .height(44.dp)
                .testTag("view_answers_button_${question.id}")
        ) {
            Text(
                text = if (isAnswerExpanded) "Hide Answers" else "View Answers",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // 4. Inline Expandable Memo Image directly below "View Answers"
        AnimatedVisibility(
            visible = isAnswerExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(top = 6.dp)
                    .testTag("inline_answer_container_${question.id}")
            ) {
                val aFile = question.answerImagePath?.let { File(it) }
                if (aFile != null && aFile.exists()) {
                    StrandImageDisplay(
                        imageFile = aFile,
                        contentDescription = "Answer for $displayLabel",
                        onClick = { onZoomImage(aFile, "Answer • $displayLabel") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feed_answer_image_${question.id}")
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OffWhiteBackground)
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No memo attached for $displayLabel yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onReplaceAnswerCrop,
                            colors = ButtonDefaults.buttonColors(containerColor = NavyAnswerButton),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .height(42.dp)
                                .testTag("attach_inline_answer_${question.id}")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Attach Memo Crop", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showBottomDivider) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = Color(0xFFE2E8F0))
            Spacer(modifier = Modifier.height(8.dp))
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

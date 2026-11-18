package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.components.DeleteQuestionConfirmDialog
import com.example.ui.components.EditQuestionLabelDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MoveQuestionTopicDialog
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuestionListScreen(
    topicName: String,
    currentTopicId: Long,
    allTopics: List<TopicEntity>,
    questions: List<QuestionEntity>,
    onBack: () -> Unit,
    onQuestionClick: (questionId: Long, index: Int) -> Unit,
    onOpenImportEngine: () -> Unit,
    onReplaceQuestionCrop: (questionId: Long) -> Unit,
    onReplaceAnswerCrop: (questionId: Long) -> Unit,
    onToggleFavourite: (QuestionEntity) -> Unit,
    onUpdateLabel: (id: Long, label: String?) -> Unit,
    onMoveTopic: (id: Long, newTopicId: Long) -> Unit,
    onDeleteQuestion: (QuestionEntity) -> Unit
) {
    BackHandler { onBack() }

    var editingQuestionLabel by remember { mutableStateOf<QuestionEntity?>(null) }
    var movingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }
    var deletingQuestion by remember { mutableStateOf<QuestionEntity?>(null) }

    val currentTopicColor = remember(allTopics, currentTopicId) {
        allTopics.firstOrNull { it.id == currentTopicId }?.color
    }

    Scaffold(
        containerColor = OffWhiteBackground,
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
                    .testTag("empty_questions_container"),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = Icons.Default.Crop,
                    title = "No questions yet",
                    message = "Import a PDF or images to add practice questions and answers to this topic.",
                    actionLabel = "Import & Crop",
                    onActionClick = onOpenImportEngine
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("questions_scroll_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = questions,
                    key = { _, q -> q.id }
                ) { index, question ->
                    QuestionListItem(
                        question = question,
                        index = index,
                        onClick = { onQuestionClick(question.id, index) },
                        onToggleFavourite = { onToggleFavourite(question) },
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
private fun QuestionListItem(
    question: QuestionEntity,
    index: Int,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onEditLabel: () -> Unit,
    onReplaceQuestionCrop: () -> Unit,
    onReplaceAnswerCrop: () -> Unit,
    onMoveTopic: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("question_item_${question.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val imageFile = question.questionImagePath?.let { File(it) }
            if (imageFile != null && imageFile.exists()) {
                AsyncImage(
                    model = imageFile,
                    contentDescription = "Question thumbnail",
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TealContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = question.label ?: "Question ${index + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (question.answerImagePath != null) "Answer attached • Tap to view" else "No answer attached • Tap to practice",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (question.answerImagePath != null) MaterialTheme.colorScheme.onSurfaceVariant else WarmAmber
                )
            }

            IconButton(
                onClick = onToggleFavourite,
                modifier = Modifier.testTag("favourite_button_${question.id}")
            ) {
                Icon(
                    imageVector = if (question.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (question.isFavourite) "Remove favourite" else "Add to favourites",
                    tint = if (question.isFavourite) DangerRed else MaterialTheme.colorScheme.outlineVariant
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Replace Question Pages") },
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
                        text = { Text("Replace Answer Pages") },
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
                            Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = DeepTeal)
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
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.TopicDeleteImpact
import com.example.data.repository.TopicPracticeStats
import com.example.ui.components.AddEditTopicDialog
import com.example.ui.components.DeleteTopicConfirmDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeProblemsScreen(
    subject: SubjectEntity?,
    topics: List<TopicEntity>,
    topicPracticeStats: Map<Long, TopicPracticeStats> = emptyMap(),
    onGetTopicDeleteImpact: suspend (Long) -> TopicDeleteImpact = { TopicDeleteImpact() },
    onBack: () -> Unit,
    onTopicClick: (TopicEntity) -> Unit,
    onAddTopic: (name: String, color: Long) -> Unit,
    onUpdateTopic: (id: Long, name: String, color: Long) -> Unit,
    onDeleteTopic: (TopicEntity) -> Unit,
    onReorderTopics: (List<Long>) -> Unit = {},
    onImportPaper: () -> Unit = {}
) {
    BackHandler { onBack() }

    var showAddDialog by remember { mutableStateOf(false) }
    var editingTopic by remember { mutableStateOf<TopicEntity?>(null) }
    var pendingDeleteTopicTarget by remember { mutableStateOf<TopicEntity?>(null) }
    var deletingTopic by remember { mutableStateOf<Pair<TopicEntity, TopicDeleteImpact>?>(null) }

    val orderedTopics = remember { mutableStateListOf<TopicEntity>() }
    var draggingTopicId by remember { mutableStateOf<Long?>(null) }
    var dragTranslation by remember { mutableStateOf(Offset.Zero) }
    val cardBoundsMap = remember { mutableStateMapOf<Long, Rect>() }

    LaunchedEffect(topics, draggingTopicId) {
        if (draggingTopicId == null) {
            orderedTopics.clear()
            orderedTopics.addAll(topics)
        }
    }
    val canDragReorder = orderedTopics.size > 1

    LaunchedEffect(pendingDeleteTopicTarget) {
        val target = pendingDeleteTopicTarget ?: return@LaunchedEffect
        val impact = onGetTopicDeleteImpact(target.id)
        deletingTopic = target to impact
        pendingDeleteTopicTarget = null
    }

    val subjectName = subject?.name ?: "Subject"
    val usedTopicColors = remember(topics) { topics.map { it.color }.toSet() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Practice Problems",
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
                        onClick = onBack,
                        modifier = Modifier.testTag("practice_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to subject home"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("practice_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = DeepTeal,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, contentDescription = "Add Topic") },
                text = { Text("Add Topic", fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag("add_topic_fab")
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideLayout = maxWidth >= 600.dp
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("topics_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Topics (${topics.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (canDragReorder) {
                            Text(
                                text = "Drag handle to reorder",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (topics.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Default.Category,
                            title = "No Topics Created",
                            message = "Break down \"$subjectName\" into study units (e.g. chapters, concepts, problem types) to practice questions.",
                            actionLabel = "Add a topic",
                            onActionClick = { showAddDialog = true },
                            secondaryActionLabel = "Import a paper",
                            onSecondaryActionClick = onImportPaper
                        )
                    }
                } else {
                    val columnCount = if (isWideLayout) 2 else 1
                    val rows = orderedTopics.toList().chunked(columnCount)
                    itemsIndexed(
                        items = rows,
                        key = { _, row -> row.joinToString("_") { it.id.toString() } }
                    ) { _, rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowItems.forEach { topic ->
                                val isDragging = draggingTopicId == topic.id
                                val updatedBounds = rememberUpdatedState(cardBoundsMap.toMap())
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .zIndex(if (isDragging) 1f else 0f)
                                        .graphicsLayer {
                                            if (isDragging) {
                                                translationX = dragTranslation.x
                                                translationY = dragTranslation.y
                                                scaleX = 1.02f
                                                scaleY = 1.02f
                                            }
                                        }
                                        .onGloballyPositioned { coords ->
                                            cardBoundsMap[topic.id] = coords.boundsInParent()
                                        }
                                ) {
                                    TopicCard(
                                        topic = topic,
                                        stats = topicPracticeStats[topic.id] ?: TopicPracticeStats(),
                                        canReorder = canDragReorder,
                                        isDragging = isDragging,
                                        dragHandleModifier = if (canDragReorder) {
                                            Modifier.pointerInput(topic.id) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        draggingTopicId = topic.id
                                                        dragTranslation = Offset.Zero
                                                    },
                                                    onDragCancel = {
                                                        draggingTopicId = null
                                                        dragTranslation = Offset.Zero
                                                    },
                                                    onDragEnd = {
                                                        val finalOrder = orderedTopics.map { it.id }
                                                        draggingTopicId = null
                                                        dragTranslation = Offset.Zero
                                                        if (finalOrder.isNotEmpty()) {
                                                            onReorderTopics(finalOrder)
                                                        }
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragTranslation += dragAmount
                                                        val currentIdx = orderedTopics.indexOfFirst { it.id == topic.id }
                                                        val bounds = updatedBounds.value[topic.id]
                                                        if (currentIdx >= 0 && bounds != null) {
                                                            val draggedCenter = bounds.center + dragTranslation
                                                            val target = updatedBounds.value.entries.firstOrNull { (otherId, otherRect) ->
                                                                otherId != topic.id && otherRect.contains(draggedCenter)
                                                            }
                                                            if (target != null) {
                                                                val targetIdx = orderedTopics.indexOfFirst { it.id == target.key }
                                                                if (targetIdx >= 0 && targetIdx != currentIdx) {
                                                                    val moved = orderedTopics.removeAt(currentIdx)
                                                                    orderedTopics.add(targetIdx, moved)
                                                                    dragTranslation -= (target.value.center - bounds.center)
                                                                }
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        } else {
                                            Modifier
                                        },
                                        onClick = { onTopicClick(topic) },
                                        onEdit = { editingTopic = topic },
                                        onDelete = { pendingDeleteTopicTarget = topic }
                                    )
                                }
                            }
                            if (columnCount == 2 && rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddEditTopicDialog(
            initialTopic = null,
            existingTopicColors = usedTopicColors,
            previousTopicColor = topics.maxByOrNull { it.id }?.color,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, color ->
                onAddTopic(name, color)
                showAddDialog = false
            }
        )
    }

    editingTopic?.let { topic ->
        AddEditTopicDialog(
            initialTopic = topic,
            existingTopicColors = usedTopicColors,
            onDismiss = { editingTopic = null },
            onConfirm = { name, color ->
                onUpdateTopic(topic.id, name, color)
                editingTopic = null
            }
        )
    }

    deletingTopic?.let { (topic, impact) ->
        DeleteTopicConfirmDialog(
            topic = topic,
            impact = impact,
            onDismiss = { deletingTopic = null },
            onConfirm = {
                onDeleteTopic(topic)
                deletingTopic = null
            }
        )
    }
}

@Composable
private fun TopicCard(
    topic: TopicEntity,
    stats: TopicPracticeStats,
    canReorder: Boolean = false,
    isDragging: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val topicColor = Color(topic.color)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .testTag("topic_card_${topic.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 6.dp else 1.dp),
        border = androidx.compose.foundation.BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left colour stripe
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(topicColor)
                    .testTag("topic_color_stripe_${topic.id}")
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canReorder) {
                    Box(
                        modifier = dragHandleModifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("topic_drag_handle_${topic.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DragHandle,
                            contentDescription = "Drag to reorder ${topic.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .border(1.5.dp, topicColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                    shape = RoundedCornerShape(10.dp),
                    color = topicColor.copy(alpha = 0.14f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(topicColor)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = topic.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (stats.totalCount > 0) {
                            "${stats.practisedCount} of ${stats.totalCount} practised"
                        } else {
                            "Tap to view questions"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (stats.totalCount > 0 && stats.practisedCount == stats.totalCount) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (stats.totalCount > 0) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier.testTag("topic_practised_count_${topic.id}")
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("topic_options_${topic.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Topic options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit Topic & Colour") },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                            modifier = Modifier.testTag("menu_rename_topic_${topic.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Topic", color = DangerRed) },
                            leadingIcon = {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed)
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            modifier = Modifier.testTag("menu_delete_topic_${topic.id}")
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

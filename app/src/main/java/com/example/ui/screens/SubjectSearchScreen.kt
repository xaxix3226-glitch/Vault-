package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import com.example.ui.theme.LightAmber
import com.example.ui.theme.OnAmberText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber

/**
 * Subject-wide search screen: searches all questions across every topic in a subject by label,
 * topic name, year/paper tag ("2024 - P1"), or marks, and opens the matching question in context.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubjectSearchScreen(
    subject: SubjectEntity?,
    topics: List<TopicEntity>,
    questions: List<QuestionEntity>,
    initialRevisitOnly: Boolean = false,
    onBack: () -> Unit,
    onQuestionClick: (question: QuestionEntity, topicName: String, topicQuestionIds: List<Long>) -> Unit
) {
    BackHandler { onBack() }

    var query by rememberSaveable { mutableStateOf("") }
    var revisitOnly by rememberSaveable(initialRevisitOnly) { mutableStateOf(initialRevisitOnly) }
    val topicById = remember(topics) { topics.associateBy { it.id } }

    val matchingQuestions = remember(questions, topicById, query, revisitOnly) {
        val trimmed = query.trim().lowercase()
        val base = if (revisitOnly) questions.filter { it.isRevisit } else questions
        if (trimmed.isBlank()) {
            base
        } else {
            base.filter { q ->
                val topicName = topicById[q.topicId]?.name.orEmpty()
                val labelText = q.label.orEmpty()
                val tagText = q.formattedPaperTag().orEmpty()
                val yearText = q.paperYear?.toString().orEmpty()
                val marksText = q.marks?.let { "$it marks" }.orEmpty()
                labelText.lowercase().contains(trimmed) ||
                    topicName.lowercase().contains(trimmed) ||
                    tagText.lowercase().contains(trimmed) ||
                    yearText.contains(trimmed) ||
                    marksText.lowercase().contains(trimmed)
            }
        }
    }

    val questionIdsByTopic = remember(questions) {
        questions.groupBy { it.topicId }.mapValues { (_, list) -> list.map { it.id } }
    }

    val subjectName = subject?.name ?: "Subject"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Search $subjectName",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${matchingQuestions.size} of ${questions.size} questions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("subject_search_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("subject_search_top_bar")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search by label, topic, year, or paper...") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = DeepTeal)
                        },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = { query = "" },
                                    modifier = Modifier.testTag("subject_search_clear")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
                            .testTag("subject_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !revisitOnly,
                            onClick = { revisitOnly = false },
                            label = { Text("All (${questions.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealContainer,
                                selectedLabelColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("subject_search_filter_all")
                        )
                        val revisitCount = remember(questions) { questions.count { it.isRevisit } }
                        FilterChip(
                            selected = revisitOnly,
                            onClick = { revisitOnly = true },
                            label = { Text("To revisit ($revisitCount)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Flag,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LightAmber,
                                selectedLabelColor = OnAmberText
                            ),
                            modifier = Modifier.testTag("subject_search_filter_revisit")
                        )
                    }
                }
            }

            if (matchingQuestions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStateView(
                        icon = Icons.Default.Search,
                        title = if (questions.isEmpty()) "No questions in $subjectName" else "No matching questions",
                        message = if (questions.isEmpty()) {
                            "Import past papers into topics to search them here."
                        } else if (revisitOnly && query.isBlank()) {
                            "No questions are flagged to revisit in $subjectName yet."
                        } else {
                            "Try searching another label, topic name, or paper year."
                        },
                        actionLabel = if (query.isNotBlank() || revisitOnly) "Clear filters" else "Back",
                        onActionClick = {
                            if (query.isNotBlank() || revisitOnly) {
                                query = ""
                                revisitOnly = false
                            } else {
                                onBack()
                            }
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("subject_search_results"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(matchingQuestions, key = { it.id }) { question ->
                        val topic = topicById[question.topicId]
                        val topicName = topic?.name ?: "Topic"
                        val topicColor = topic?.let { Color(it.color) } ?: DeepTeal
                        val displayLabel = question.label?.takeIf { it.isNotBlank() } ?: "Question #${question.id}"
                        val paperTag = question.formattedPaperTag()
                        val topicQIds = questionIdsByTopic[question.topicId] ?: listOf(question.id)

                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onQuestionClick(question, topicName, topicQIds) }
                                .testTag("subject_search_item_${question.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(topicColor)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = topicName,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = topicColor,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = displayLabel,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        paperTag?.let { tag ->
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                            ) {
                                                Text(
                                                    text = tag,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        question.marks?.let { marks ->
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = TealContainer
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
                                        if (question.practisedAt != null) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = Color(0xFFDCFCE7)
                                            ) {
                                                Text(
                                                    text = "Practised",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFF166534),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (question.isRevisit) {
                                    Icon(
                                        imageVector = Icons.Default.Flag,
                                        contentDescription = "Flagged to revisit",
                                        tint = WarmAmber,
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .size(18.dp)
                                    )
                                }
                                if (question.isFavourite) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = "Favourite",
                                        tint = DangerRed,
                                        modifier = Modifier
                                            .padding(end = 6.dp)
                                            .size(18.dp)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Open question",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

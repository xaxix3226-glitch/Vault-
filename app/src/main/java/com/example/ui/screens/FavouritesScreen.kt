package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.util.TimerSettings
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavouritesScreen(
    subjectName: String,
    favouriteQuestions: List<QuestionWithTopicInfo>,
    onBack: () -> Unit,
    onQuestionClick: (index: Int) -> Unit,
    onToggleFavourite: (questionId: Long) -> Unit
) {
    BackHandler { onBack() }

    // Group questions by topic
    val groupedByTopic = remember(favouriteQuestions) {
        favouriteQuestions.groupBy { it.topicName }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Favourites",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$subjectName • ${favouriteQuestions.size} starred",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("favourites_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to subject"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("favourites_top_bar")
            )
        }
    ) { innerPadding ->
        if (favouriteQuestions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("empty_favourites_container"),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    icon = Icons.Default.Bookmark,
                    title = "No Favourites Yet",
                    message = "Tap the heart icon on any practice question in $subjectName to add it to your high-yield revision list.",
                    actionLabel = "Back to Subject",
                    onActionClick = onBack
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("favourites_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                groupedByTopic.forEach { (topicName, questionsInTopic) ->
                    item(key = "header_$topicName") {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TealContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Category,
                                    contentDescription = null,
                                    tint = DeepTeal,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = topicName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = DeepTeal
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Text(
                                    text = "${questionsInTopic.size} ${if (questionsInTopic.size == 1) "question" else "questions"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DeepTeal
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = questionsInTopic,
                        key = { _, item -> item.id }
                    ) { _, questionInfo ->
                        // Calculate global index in favouriteQuestions list
                        val globalIndex = favouriteQuestions.indexOfFirst { it.id == questionInfo.id }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onQuestionClick(globalIndex.coerceAtLeast(0)) }
                                .testTag("favourite_item_${questionInfo.id}"),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val qPath = questionInfo.questionImagePath
                                val imageFile = qPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                                val isMissingImage = !qPath.isNullOrBlank() && (imageFile == null || !imageFile.exists())
                                if (imageFile != null && imageFile.exists()) {
                                    AsyncImage(
                                        model = imageFile,
                                        contentDescription = "Question preview",
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isMissingImage) WarmAmber.copy(alpha = 0.16f) else TealContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isMissingImage) Icons.Default.BrokenImage else Icons.Default.Image,
                                            contentDescription = if (isMissingImage) "Image missing" else null,
                                            tint = if (isMissingImage) WarmAmber else DeepTeal,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = questionInfo.label ?: "Question #${questionInfo.id}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val marksText = questionInfo.marks?.let {
                                        " • $it ${if (it == 1) "mark" else "marks"}"
                                    } ?: ""
                                    val lastTimeText = questionInfo.timeTakenSeconds?.let {
                                        " • Last time: ${TimerSettings.formatSecondsMmSs(it)}"
                                    } ?: ""
                                    val missingText = if (isMissingImage) " • Image missing" else ""
                                    Text(
                                        text = "In ${questionInfo.topicName}$marksText$lastTimeText$missingText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isMissingImage) WarmAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { onToggleFavourite(questionInfo.id) },
                                    modifier = Modifier.testTag("unfavourite_button_${questionInfo.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Favorite,
                                        contentDescription = "Remove from favourites",
                                        tint = DangerRed
                                    )
                                }

                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

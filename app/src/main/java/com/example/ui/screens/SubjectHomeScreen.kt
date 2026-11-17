package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.UploadFile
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.SubjectStudyMeta
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.WarmAmber

private data class SubjectGridItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconTint: Color,
    val bgTint: Color,
    val isComingSoon: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectHomeScreen(
    subject: SubjectEntity?,
    studyMeta: SubjectStudyMeta,
    onBack: () -> Unit,
    onNavigateToPractice: () -> Unit,
    onNavigateToNotes: () -> Unit,
    onNavigateToQuiz: () -> Unit,
    onNavigateToFavourites: () -> Unit,
    onNavigateToImportPaper: () -> Unit
) {
    BackHandler { onBack() }

    val subjectName = subject?.name ?: "Subject"
    val subjectColor = subject?.let { Color(it.color) } ?: DeepTeal

    val gridItems = listOf(
        SubjectGridItem(
            id = "practice_problems",
            title = "Practice Problems",
            subtitle = "Organized by topics",
            icon = Icons.Default.Assignment,
            iconTint = DeepTeal,
            bgTint = DeepTeal.copy(alpha = 0.12f),
            isComingSoon = false,
            onClick = onNavigateToPractice
        ),
        SubjectGridItem(
            id = "notes",
            title = "Notes",
            subtitle = "Summaries & formulas",
            icon = Icons.Default.EditNote,
            iconTint = Color(0xFF2563EB),
            bgTint = Color(0xFF2563EB).copy(alpha = 0.12f),
            isComingSoon = false,
            onClick = onNavigateToNotes
        ),
        SubjectGridItem(
            id = "quiz",
            title = "Quiz",
            subtitle = "Timed self-assessment",
            icon = Icons.Default.Quiz,
            iconTint = Color(0xFF7C3AED),
            bgTint = Color(0xFF7C3AED).copy(alpha = 0.12f),
            isComingSoon = false,
            onClick = onNavigateToQuiz
        ),
        SubjectGridItem(
            id = "favourites",
            title = "Favourites",
            subtitle = "Starred questions",
            icon = Icons.Default.Bookmark,
            iconTint = WarmAmber,
            bgTint = WarmAmber.copy(alpha = 0.15f),
            isComingSoon = false,
            onClick = onNavigateToFavourites
        ),
        SubjectGridItem(
            id = "import_paper",
            title = "Import Paper",
            subtitle = "Crop questions from PDF or camera",
            icon = Icons.Default.UploadFile,
            iconTint = Color(0xFF059669),
            bgTint = Color(0xFF059669).copy(alpha = 0.12f),
            isComingSoon = false,
            onClick = onNavigateToImportPaper
        )
    )

    Scaffold(
        containerColor = OffWhiteBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(subjectColor)
                        )
                        Spacer(modifier = Modifier.size(10.dp))
                        Text(
                            text = subjectName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("subject_home_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to home"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("subject_home_top_bar")
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("subject_grid"),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Subject Banner Header with Live Questions Count & Last Quiz Score
            item(span = { GridItemSpan(2) }) {
                SubjectBanner(
                    subjectName = subjectName,
                    subjectColor = subjectColor,
                    studyMeta = studyMeta
                )
            }

            // 2-Column Grid Cards
            items(gridItems, key = { it.id }) { item ->
                SubjectOptionCard(item = item)
            }
        }
    }
}

@Composable
private fun SubjectBanner(
    subjectName: String,
    subjectColor: Color,
    studyMeta: SubjectStudyMeta
) {
    val lastQuizText = if (studyMeta.lastQuizResult != null) {
        val pct = if (studyMeta.lastQuizResult.total > 0) {
            ((studyMeta.lastQuizResult.score.toFloat() / studyMeta.lastQuizResult.total) * 100).toInt()
        } else 0
        "Last quiz: ${studyMeta.lastQuizResult.score}/${studyMeta.lastQuizResult.total} ($pct%)"
    } else {
        "No quiz taken yet"
    }

    val questionsCountText = "${studyMeta.questionCount} ${if (studyMeta.questionCount == 1) "question" else "questions"}"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_banner"),
        shape = RoundedCornerShape(20.dp),
        color = subjectColor.copy(alpha = 0.1f),
        border = androidx.compose.foundation.BorderStroke(1.dp, subjectColor.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "Subject Dashboard",
                style = MaterialTheme.typography.labelMedium,
                color = subjectColor,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subjectName,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Stats Indicator Line: Questions count & Last quiz score
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = androidx.compose.foundation.BorderStroke(1.dp, subjectColor.copy(alpha = 0.2f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.HelpOutline,
                        contentDescription = null,
                        tint = subjectColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = questionsCountText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.width(8.dp))

                    Icon(
                        imageVector = Icons.Default.Scoreboard,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = lastQuizText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun SubjectOptionCard(item: SubjectGridItem) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable { item.onClick() }
            .testTag("grid_card_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(item.bgTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = item.iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }

                if (item.isComingSoon) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Soon",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

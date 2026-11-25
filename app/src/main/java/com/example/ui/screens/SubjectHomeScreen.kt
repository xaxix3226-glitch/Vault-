package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.SubjectEntity
import com.example.data.repository.SubjectStudyMeta
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.WarmAmber

private data class SubjectGridItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val iconTint: Color,
    val bgTint: Color,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectHomeScreen(
    subject: SubjectEntity?,
    studyMeta: SubjectStudyMeta,
    onBack: () -> Unit,
    onNavigateToPractice: () -> Unit,
    onNavigateToPapers: () -> Unit = {},
    onNavigateToNotes: () -> Unit,
    onNavigateToFavourites: () -> Unit,
    onNavigateToImportPaper: () -> Unit,
    onAddTopicClick: () -> Unit = onNavigateToPractice,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToRevisit: () -> Unit = {},
    onNavigateToExportPdf: () -> Unit = {}
) {
    BackHandler { onBack() }

    val subjectName = subject?.name ?: "Subject"
    val subjectColor = subject?.let { Color(it.color) } ?: DeepTeal

    val gridItems = listOf(
        SubjectGridItem(
            id = "practice_problems",
            title = "Practice Problems",
            subtitle = "${studyMeta.topicCount} ${if (studyMeta.topicCount == 1) "topic" else "topics"} · ${studyMeta.questionCount} Qs",
            icon = AppIcons.ListBullets,
            iconTint = DeepTeal,
            bgTint = DeepTeal.copy(alpha = 0.12f),
            onClick = onNavigateToPractice
        ),
        SubjectGridItem(
            id = "papers",
            title = "Papers",
            subtitle = "${studyMeta.paperCount} full ${if (studyMeta.paperCount == 1) "paper" else "papers"}",
            icon = AppIcons.Pdf,
            iconTint = Color(0xFF059669),
            bgTint = Color(0xFF059669).copy(alpha = 0.12f),
            onClick = onNavigateToPapers
        ),
        SubjectGridItem(
            id = "notes",
            title = "Notes",
            subtitle = "${studyMeta.notesPdfCount + studyMeta.writtenNotesCount} items",
            icon = AppIcons.Book,
            iconTint = Color(0xFF2563EB),
            bgTint = Color(0xFF2563EB).copy(alpha = 0.12f),
            onClick = onNavigateToNotes
        ),
        SubjectGridItem(
            id = "favourites",
            title = "Favourites",
            subtitle = "${studyMeta.favouritesCount} starred",
            icon = AppIcons.FavouriteFilled,
            iconTint = WarmAmber,
            bgTint = WarmAmber.copy(alpha = 0.15f),
            onClick = onNavigateToFavourites
        )
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("subject_home_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to home"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onNavigateToExportPdf,
                        modifier = Modifier.testTag("subject_export_pdf_top_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.ExportFile,
                            contentDescription = "Export as PDF",
                            tint = DeepTeal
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
            // Subject Banner Header with Live Questions + Papers Count
            item(span = { GridItemSpan(2) }) {
                SubjectBanner(
                    subjectName = subjectName,
                    subjectColor = subjectColor,
                    studyMeta = studyMeta
                )
            }

            // Subject-wide Search Bar Trigger
            item(span = { GridItemSpan(2) }) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onNavigateToSearch() }
                        .testTag("subject_search_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = "Search questions",
                            tint = DeepTeal,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Search all questions in $subjectName...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Friendly next-step prompt when subject has no topics or no questions yet
            if (studyMeta.topicCount == 0 || studyMeta.questionCount == 0) {
                item(span = { GridItemSpan(2) }) {
                    val needsTopic = studyMeta.topicCount == 0
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, subjectColor.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subject_next_step_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (needsTopic) "Next step: Add a topic" else "Next step: Import a paper",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (needsTopic) {
                                        "Create a topic so you can organize past questions."
                                    } else {
                                        "Crop your first past-paper question & memo."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = if (needsTopic) onAddTopicClick else onNavigateToImportPaper,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag(
                                    if (needsTopic) "subject_next_step_add_topic_button"
                                    else "subject_next_step_import_button"
                                )
                            ) {
                                Icon(
                                    imageVector = if (needsTopic) AppIcons.Add else AppIcons.ImportFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (needsTopic) "Add a topic" else "Import a paper", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 2x2 Grid Cards: Practice Problems, Papers, Notes, Favourites
            items(gridItems, key = { it.id }) { item ->
                SubjectOptionCard(item = item)
            }

            // Full-width Import Paper CTA
            item(span = { GridItemSpan(2) }) {
                Button(
                    onClick = onNavigateToImportPaper,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("grid_card_import_paper")
                ) {
                    Icon(
                        imageVector = AppIcons.ImportFile,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Import Paper to Topics",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Questions to revisit card
            if (studyMeta.revisitCount > 0) {
                item(span = { GridItemSpan(2) }) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LightAmber,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onNavigateToRevisit() }
                            .testTag("subject_revisit_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = AppIcons.FlagFilled,
                                    contentDescription = null,
                                    tint = OnAmberText,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "${studyMeta.revisitCount} ${if (studyMeta.revisitCount == 1) "question" else "questions"} to revisit",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = OnAmberText
                                    )
                                    Text(
                                        text = "Tap to review flagged questions",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OnAmberText.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = "Open revisit questions",
                                tint = OnAmberText
                            )
                        }
                    }
                }
            }

            // Export as PDF row card
            if (studyMeta.questionCount > 0 || studyMeta.paperCount > 0) {
                item(span = { GridItemSpan(2) }) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onNavigateToExportPdf() }
                            .testTag("subject_export_pdf_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = LightTeal,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = AppIcons.ExportFile,
                                            contentDescription = null,
                                            tint = DeepTeal,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Export as PDF",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Combine topics, questions, memos, or papers",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = "Open Export as PDF",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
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
    val metaLine = "${studyMeta.questionCount} ${if (studyMeta.questionCount == 1) "question" else "questions"} · " +
        "${studyMeta.paperCount} ${if (studyMeta.paperCount == 1) "paper" else "papers"}"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("subject_banner"),
        shape = RoundedCornerShape(20.dp),
        color = subjectColor.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, subjectColor.copy(alpha = 0.3f))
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

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, subjectColor.copy(alpha = 0.2f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Help,
                        contentDescription = null,
                        tint = subjectColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = metaLine,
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
            .height(152.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable { item.onClick() }
            .testTag("grid_card_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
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

            Column {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

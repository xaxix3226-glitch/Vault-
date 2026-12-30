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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.SubjectStudyMeta
import com.example.data.repository.TopicPracticeStats
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal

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
    hasAiApiKey: Boolean = false,
    pendingAiInboxCount: Int = 0,
    aiJobsSummary: String? = null,
    showAiJobsRow: Boolean = pendingAiInboxCount > 0,
    showAddedToAiJobsBanner: Boolean = false,
    onDismissAddedToAiJobsBanner: () -> Unit = {},
    onNavigateToAiImport: () -> Unit = {},
    onNavigateToAiJobs: () -> Unit = {},
    onNavigateToAiInbox: () -> Unit = {},
    onNavigateToAiSettings: () -> Unit = {},
    onAddTopicClick: () -> Unit = onNavigateToPractice,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToRevisit: () -> Unit = {},
    onNavigateToExportPdf: () -> Unit = {},
    onNavigateToReferenceSheets: () -> Unit = {},
    topics: List<TopicEntity> = emptyList(),
    topicStats: Map<Long, TopicPracticeStats> = emptyMap(),
    onTopicClick: (TopicEntity) -> Unit = {},
    onPractiseAll: () -> Unit = {},
    listState: LazyListState = rememberLazyListState()
) {
    BackHandler { onBack() }
    var showMissingKeySheet by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }

    val subjectName = subject?.name ?: "Subject"

    VaultTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background)
        ) {
            // Stays put while the rest scrolls, so the status bar icons always have a dark backing.
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(VaultColors.Violet)
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("subject_grid"),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "header") {
                    SheetHeader(
                        subjectName = subjectName,
                        paperCount = studyMeta.paperCount,
                        canPractise = studyMeta.questionCount > 0,
                        onBack = onBack,
                        onSearch = onNavigateToSearch,
                        onMore = { showMoreSheet = true },
                        onPractiseAll = onPractiseAll,
                        onPapers = onNavigateToPapers
                    )
                }

                item(key = "topics_title") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Topics",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = VaultColors.Ink,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onNavigateToPractice,
                            modifier = Modifier.testTag("grid_card_practice_problems")
                        ) {
                            Text("Manage", color = VaultColors.Violet, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }

                items(items = topics, key = { it.id }) { topic ->
                    val stats = topicStats[topic.id] ?: TopicPracticeStats()
                    TopicRow(
                        topic = topic,
                        stats = stats,
                        onClick = { onTopicClick(topic) },
                        modifier = Modifier.animateItem().padding(start = 28.dp, end = 28.dp, bottom = 14.dp)
                    )
                }

                // What to do next while the subject is still empty
                if (studyMeta.topicCount == 0 || studyMeta.questionCount == 0) {
                    item(key = "next_step") {
                        val needsTopic = studyMeta.topicCount == 0
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 28.dp)
                                .testTag("subject_next_step_card"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (needsTopic) "Start by adding a topic." else "No questions yet.",
                                color = VaultColors.Muted,
                                fontSize = 16.sp
                            )
                            Button(
                                onClick = if (needsTopic) onAddTopicClick else ({ showAddSheet = true }),
                                colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Violet),
                                modifier = Modifier
                                    .heightIn(min = 52.dp)
                                    .testTag(
                                        if (needsTopic) "subject_next_step_add_topic_button"
                                        else "subject_next_step_import_button"
                                    )
                            ) {
                                Text(if (needsTopic) "Add a topic" else "Add questions", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
        if (showAddedToAiJobsBanner) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF192725),
                shadowElevation = 8.dp,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("subject_ai_added_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.AiSparkle,
                        contentDescription = null,
                        tint = Color(0xFF4FD1C5),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Added to AI jobs",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            onDismissAddedToAiJobsBanner()
                            onNavigateToAiJobs()
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("subject_ai_added_open_button")
                    ) {
                        Text(
                            text = "Open",
                            color = Color(0xFF4FD1C5),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismissAddedToAiJobsBanner,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Dismiss added bar",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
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
                    if (showAiJobsRow) {
                        val chipText = when {
                            pendingAiInboxCount > 0 -> "$pendingAiInboxCount to review"
                            else -> aiJobsSummary?.takeIf { it.isNotBlank() } ?: "AI jobs"
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = VaultColors.Amber,
                            modifier = Modifier
                                .heightIn(min = 64.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onNavigateToAiJobs() }
                                .testTag("subject_ai_jobs_row")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = chipText,
                                    color = VaultColors.AmberInk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .widthIn(max = 180.dp)
                                        .padding(horizontal = 22.dp, vertical = 20.dp)
                                        .testTag("ai_jobs_waiting_badge")
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                    }
                    Button(
                        onClick = { showAddSheet = true },
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Ink),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .testTag("subject_add_questions_button")
                    ) {
                        Icon(AppIcons.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add questions", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (showAddSheet) {
            VaultSheet(title = "Add questions", onDismiss = { showAddSheet = false }) {
                SheetRow(AppIcons.AiSparkle, "Import with AI", "Find questions in your papers", "grid_card_import_ai") {
                    showAddSheet = false
                    if (!hasAiApiKey) showMissingKeySheet = true else onNavigateToAiImport()
                }
                SheetRow(AppIcons.ImportFile, "Import Paper", "Add questions and memos yourself", "grid_card_import_paper") {
                    showAddSheet = false
                    onNavigateToImportPaper()
                }
            }
        }

        if (showMoreSheet) {
            VaultSheet(title = "More", onDismiss = { showMoreSheet = false }) {
                fun open(action: () -> Unit) {
                    showMoreSheet = false
                    action()
                }
                if (studyMeta.revisitCount > 0) {
                    SheetRow(
                        AppIcons.FlagFilled,
                        "To revisit",
                        "${studyMeta.revisitCount} flagged ${if (studyMeta.revisitCount == 1) "question" else "questions"}",
                        "subject_revisit_card"
                    ) { open(onNavigateToRevisit) }
                }
                val notes = studyMeta.notesPdfCount + studyMeta.writtenNotesCount
                SheetRow(AppIcons.Book, "Notes", "$notes ${if (notes == 1) "item" else "items"}", "grid_card_notes") {
                    open(onNavigateToNotes)
                }
                SheetRow(AppIcons.FavouriteFilled, "Favourites", "${studyMeta.favouritesCount} starred", "grid_card_favourites") {
                    open(onNavigateToFavourites)
                }
                val sheets = studyMeta.referenceSheetCount
                SheetRow(
                    AppIcons.Functions,
                    "Reference sheets",
                    "$sheets ${if (sheets == 1) "sheet" else "sheets"}",
                    "subject_reference_sheets_row"
                ) { open(onNavigateToReferenceSheets) }
                SheetRow(AppIcons.Schedule, "AI jobs", "Imports running or waiting", "subject_more_ai_jobs") {
                    open(onNavigateToAiJobs)
                }
                SheetRow(AppIcons.ExportFile, "Export to PDF", "Questions, memos or papers", "subject_export_pdf_card") {
                    open(onNavigateToExportPdf)
                }
            }
        }

    if (showMissingKeySheet) {
        ModalBottomSheet(
            onDismissRequest = { showMissingKeySheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .testTag("ai_missing_key_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LightTeal),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.AiSparkle,
                            contentDescription = null,
                            tint = DeepTeal
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Add your Gemini key first",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "Import with AI uses your own Google Gemini API key to find questions in papers you choose. Everything else in StudyVault stays offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = {
                        showMissingKeySheet = false
                        onNavigateToAiSettings()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("missing_key_open_settings_button")
                ) {
                    Icon(
                        imageVector = AppIcons.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Settings > AI import", fontWeight = FontWeight.Bold)
                }

                if (showAiJobsRow) {
                    OutlinedButton(
                        onClick = {
                            showMissingKeySheet = false
                            if (pendingAiInboxCount > 0) onNavigateToAiJobs() else onNavigateToAiInbox()
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (pendingAiInboxCount > 0) "Open AI jobs ($pendingAiInboxCount waiting)" else "Open AI jobs",
                            color = DeepTeal,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                TextButton(
                    onClick = { showMissingKeySheet = false },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
    }
}

@Composable
private fun SheetHeader(
    subjectName: String,
    paperCount: Int,
    canPractise: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onMore: () -> Unit,
    onPractiseAll: () -> Unit,
    onPapers: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(VaultColors.Violet, VaultColors.Indigo)))
            .testTag("subject_banner")
    ) {
        Column(modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 32.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().testTag("subject_home_top_bar"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderButton(AppIcons.Back, "Back to home", "subject_home_back_button", onBack)
                Spacer(Modifier.weight(1f))
                HeaderButton(AppIcons.Search, "Search questions", "subject_search_card", onSearch)
                Spacer(Modifier.width(12.dp))
                HeaderButton(AppIcons.MoreVert, "More", "subject_more_button", onMore)
            }
            val titleSize = when {
                subjectName.length <= 8 -> 64
                subjectName.length <= 16 -> 48
                else -> 38
            }
            Text(
                text = subjectName,
                fontSize = titleSize.sp,
                lineHeight = (titleSize + 8).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-2).sp,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 20.dp, bottom = 24.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(
                    onClick = onPractiseAll,
                    enabled = canPractise,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = VaultColors.Violet,
                        disabledContainerColor = Color.White.copy(alpha = 0.4f),
                        disabledContentColor = Color.White
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f).height(64.dp).testTag("subject_practise_all_button")
                ) {
                    Text("Practise all", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Button(
                    onClick = onPapers,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.weight(1f).height(64.dp).testTag("grid_card_papers")
                ) {
                    Text("Papers · $paperCount", fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        // The rounded top edge of the sheet the topics sit on
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(VaultColors.Background, RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp))
        )
    }
}

@Composable
private fun HeaderButton(icon: ImageVector, description: String, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
    ) {
        IconButton(onClick = onClick, modifier = Modifier.fillMaxSize().testTag(tag)) {
            Icon(icon, contentDescription = description, tint = Color.White)
        }
    }
}

@Composable
private fun TopicRow(
    topic: TopicEntity,
    stats: TopicPracticeStats,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(3.dp, shape)
            .clip(shape)
            .background(Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 20.dp)
            .testTag("subject_topic_${topic.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = topic.name,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = VaultColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val count = "${stats.totalCount} ${if (stats.totalCount == 1) "question" else "questions"}"
            Text(
                text = if (stats.practisedCount > 0) "$count · ${stats.practisedCount} practised" else count,
                fontSize = 15.sp,
                color = VaultColors.Muted
            )
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = VaultColors.Muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        scrimColor = VaultColors.Scrim,
        shape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 28.dp, end = 28.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = VaultColors.Ink)
            content()
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, title: String, subtitle: String, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(shape)
            .background(VaultColors.Background)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = VaultColors.Violet, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = VaultColors.Ink)
            Text(subtitle, fontSize = 14.sp, color = VaultColors.Muted)
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = VaultColors.Muted)
    }
}

package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PapersScreen(
    subject: SubjectEntity?,
    papers: List<PaperEntity>,
    timerPreferences: TimerPreferences = TimerPreferences(),
    onBack: () -> Unit,
    onPaperClick: (PaperEntity) -> Unit,
    onAddPaper: () -> Unit,
    onDeletePaper: (PaperEntity) -> Unit,
    onExportPdf: () -> Unit = {}
) {
    BackHandler { onBack() }

    val subjectName = subject?.name ?: "Subject"
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var showYearMenu by remember { mutableStateOf(false) }
    var pendingDeletePaper by remember { mutableStateOf<PaperEntity?>(null) }

    val availableYears = remember(papers) {
        papers.mapNotNull { it.paperYear }.distinct().sortedDescending()
    }

    val filteredPapers = remember(papers, searchQuery, selectedYear) {
        val q = searchQuery.trim().lowercase()
        papers.filter { paper ->
            val matchesYear = selectedYear == null || paper.paperYear == selectedYear
            val matchesQuery = q.isBlank() ||
                paper.name.lowercase().contains(q) ||
                (paper.formattedTag()?.lowercase()?.contains(q) == true) ||
                (paper.paperYear?.toString()?.contains(q) == true)
            matchesYear && matchesQuery
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Papers",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$subjectName • ${papers.size} ${if (papers.size == 1) "paper" else "papers"}",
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
                        modifier = Modifier.testTag("papers_back_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = "Back to subject home"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onExportPdf,
                        modifier = Modifier.testTag("papers_export_pdf_button")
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
                modifier = Modifier.testTag("papers_top_bar")
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddPaper,
                containerColor = DeepTeal,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                icon = {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = "Add paper"
                    )
                },
                text = {
                    Text(
                        text = "Add paper",
                        fontWeight = FontWeight.Bold
                    )
                },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_paper_fab")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (papers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search papers") },
                        leadingIcon = {
                            Icon(
                                imageVector = AppIcons.Search,
                                contentDescription = null,
                                tint = DeepTeal
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("papers_search_clear")
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = "Clear search"
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("papers_search_input")
                    )

                    Box {
                        val isYearActive = selectedYear != null
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isYearActive) LightTeal else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isYearActive) DeepTeal else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { showYearMenu = true }
                                .testTag("papers_year_filter_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedYear?.toString() ?: "Year",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isYearActive) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isYearActive) DeepTeal else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = AppIcons.ExpandMore,
                                    contentDescription = "Filter by year",
                                    tint = if (isYearActive) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showYearMenu,
                            onDismissRequest = { showYearMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All years", fontWeight = if (selectedYear == null) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    selectedYear = null
                                    showYearMenu = false
                                }
                            )
                            availableYears.forEach { yr ->
                                DropdownMenuItem(
                                    text = { Text("$yr", fontWeight = if (selectedYear == yr) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        selectedYear = yr
                                        showYearMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (filteredPapers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (papers.isEmpty()) {
                        EmptyStateView(
                            icon = AppIcons.Pdf,
                            title = "No Papers Added Yet",
                            message = "Add full past exam papers and memos to practise under realistic timed conditions.",
                            actionLabel = "Add a paper",
                            onActionClick = onAddPaper
                        )
                    } else {
                        EmptyStateView(
                            icon = AppIcons.Search,
                            title = "No matching papers",
                            message = "Try a different paper name or clear the year filter.",
                            actionLabel = "Reset filters",
                            onActionClick = {
                                searchQuery = ""
                                selectedYear = null
                            }
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = if (maxWidth >= 600.dp) 3 else 2
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("papers_grid"),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredPapers, key = { it.id }) { paper ->
                            FullPaperGridCard(
                                paper = paper,
                                timerPreferences = timerPreferences,
                                onOpen = { onPaperClick(paper) },
                                onExportPdf = onExportPdf,
                                onDeleteRequest = { pendingDeletePaper = paper }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeletePaper?.let { paper ->
        AlertDialog(
            onDismissRequest = { pendingDeletePaper = null },
            icon = {
                Icon(
                    imageVector = AppIcons.Warning,
                    contentDescription = null,
                    tint = DangerRed
                )
            },
            title = {
                Text(
                    text = "Move \"${paper.name}\" to Trash?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This paper and its stored PDFs will move to Trash. You can restore it anytime from Settings > Trash.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePaper(paper)
                        pendingDeletePaper = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("confirm_move_paper_trash_button")
                ) {
                    Text("Move to Trash", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeletePaper = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Keep")
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

@Composable
private fun FullPaperGridCard(
    paper: PaperEntity,
    timerPreferences: TimerPreferences,
    onOpen: () -> Unit,
    onExportPdf: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    val allowedSeconds = remember(paper.totalMarks, timerPreferences.minutesPerMarkTenths) {
        (TimerSettings.calculateTotalDurationMs(
            marks = paper.totalMarks.coerceAtLeast(1),
            minutesPerMarkTenths = timerPreferences.minutesPerMarkTenths
        ) / 1000L).toInt()
    }
    val coverFile = remember(paper.coverPath) {
        paper.coverPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
    }
    val tag = remember(paper.paperYear, paper.paperType) { paper.formattedTag() }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("paper_card_${paper.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (coverFile != null) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = "${paper.name} preview",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Pdf,
                            contentDescription = null,
                            tint = DeepTeal.copy(alpha = 0.7f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                if (!tag.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                ) {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("paper_menu_${paper.id}")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                        ) {
                            Icon(
                                imageVector = AppIcons.MoreVert,
                                contentDescription = "More options for ${paper.name}",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(6.dp).size(18.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open paper") },
                            leadingIcon = { Icon(AppIcons.AutoStories, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                showMenu = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export as PDF") },
                            leadingIcon = { Icon(AppIcons.ExportFile, contentDescription = null, tint = DeepTeal) },
                            onClick = {
                                showMenu = false
                                onExportPdf()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Trash", color = DangerRed) },
                            leadingIcon = { Icon(AppIcons.Delete, contentDescription = null, tint = DangerRed) },
                            onClick = {
                                showMenu = false
                                onDeleteRequest()
                            },
                            modifier = Modifier.testTag("paper_menu_delete_${paper.id}")
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = paper.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Text(
                    text = "${paper.totalMarks} marks · ${formatExamTimeCompact(allowedSeconds)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val (pillText, pillBg, pillFg) = when {
                    paper.lastTimeTakenSeconds != null -> Triple(
                        "Last ${formatExamTimeCompact(paper.lastTimeTakenSeconds)}",
                        LightSuccess,
                        SuccessGreen
                    )
                    !paper.hasMemo() -> Triple(
                        "No memo",
                        LightAmber,
                        OnAmberText
                    )
                    else -> Triple(
                        "Not attempted",
                        LightTeal,
                        DeepTeal
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = pillBg
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = pillFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

internal fun formatExamTimeCompact(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

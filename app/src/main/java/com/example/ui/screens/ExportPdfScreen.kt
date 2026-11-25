package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.InsufficientStorageException
import com.example.data.util.PdfExportContent
import com.example.data.util.PdfExportOptions
import com.example.data.util.PdfExportOrder
import com.example.data.util.PdfExportPageSize
import com.example.data.util.PdfExportPlanSummary
import com.example.data.util.PdfExportQuality
import com.example.data.util.QuestionShareManager
import com.example.data.util.StorageManager
import com.example.data.util.TopicExportBundle
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText

private enum class ExportSourceMode {
    TOPICS,
    FULL_PAPERS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportPdfScreen(
    subject: SubjectEntity?,
    topics: List<TopicEntity>,
    questionsByTopic: Map<Long, List<QuestionEntity>>,
    papers: List<PaperEntity>,
    initialTopicId: Long? = null,
    onBack: () -> Unit,
    onExportTopicsPdf: (
        subjectName: String,
        topicIdsInOrder: List<Long>,
        allTopics: List<TopicEntity>,
        options: PdfExportOptions,
        destinationUri: Uri,
        onResult: (Result<PdfExportPlanSummary>) -> Unit
    ) -> Unit,
    onExportFullPapersPdf: (
        papersInOrder: List<PaperEntity>,
        options: PdfExportOptions,
        destinationUri: Uri,
        onResult: (Result<Int>) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val subjectName = subject?.name ?: "Subject"

    var sourceMode by rememberSaveable {
        mutableStateOf(
            if (topics.isEmpty() && papers.isNotEmpty()) ExportSourceMode.FULL_PAPERS
            else ExportSourceMode.TOPICS
        )
    }

    var selectedTopicIds by rememberSaveable {
        mutableStateOf(
            when {
                initialTopicId != null -> setOf(initialTopicId)
                else -> topics.filter { !questionsByTopic[it.id].isNullOrEmpty() }.map { it.id }.toSet()
            }
        )
    }

    // Ensure non-empty default once topics finish loading
    var initializedTopicDefaults by remember { mutableStateOf(false) }
    LaunchedEffect(topics, questionsByTopic, initialTopicId) {
        if (!initializedTopicDefaults && topics.isNotEmpty()) {
            selectedTopicIds = when {
                initialTopicId != null && topics.any { it.id == initialTopicId } -> setOf(initialTopicId)
                else -> topics.filter { !questionsByTopic[it.id].isNullOrEmpty() }.map { it.id }.toSet()
            }
            initializedTopicDefaults = true
        }
    }

    var selectedPaperIds by rememberSaveable {
        mutableStateOf(papers.map { it.id }.toSet())
    }
    var initializedPaperDefaults by remember { mutableStateOf(false) }
    LaunchedEffect(papers) {
        if (!initializedPaperDefaults && papers.isNotEmpty()) {
            selectedPaperIds = papers.map { it.id }.toSet()
            initializedPaperDefaults = true
        }
    }

    var contentOption by rememberSaveable { mutableStateOf(PdfExportContent.BOTH) }
    var orderOption by rememberSaveable { mutableStateOf(PdfExportOrder.EACH_THEN_MEMO) }
    var includeLabelsAndMarks by rememberSaveable { mutableStateOf(true) }
    var pageSizeOption by rememberSaveable { mutableStateOf(PdfExportPageSize.A4) }
    var qualityOption by rememberSaveable { mutableStateOf(PdfExportQuality.SHARP) }

    var isExporting by remember { mutableStateOf(false) }

    BackHandler(enabled = !isExporting) { onBack() }

    val options = remember(
        contentOption,
        orderOption,
        includeLabelsAndMarks,
        pageSizeOption,
        qualityOption
    ) {
        PdfExportOptions(
            content = contentOption,
            order = orderOption,
            includeLabelsAndMarks = includeLabelsAndMarks,
            pageSize = pageSizeOption,
            quality = qualityOption
        )
    }

    val orderedSelectedTopicIds = remember(topics, selectedTopicIds) {
        topics.map { it.id }.filter { it in selectedTopicIds }
    }
    val selectedBundles = remember(orderedSelectedTopicIds, topics, questionsByTopic) {
        orderedSelectedTopicIds.mapNotNull { tid ->
            val topic = topics.firstOrNull { it.id == tid } ?: return@mapNotNull null
            val qs = questionsByTopic[tid].orEmpty()
            TopicExportBundle(topic = topic, questionsInOrder = qs)
        }
    }
    val topicPlan = remember(selectedBundles, options) {
        QuestionShareManager.buildTopicExportPlanSummary(selectedBundles, options)
    }

    val orderedSelectedPapers = remember(papers, selectedPaperIds) {
        papers.filter { it.id in selectedPaperIds }
    }
    val papersPlan = remember(orderedSelectedPapers, options) {
        QuestionShareManager.buildFullPapersPlanSummary(orderedSelectedPapers, options)
    }

    val canCreatePdf = !isExporting && when (sourceMode) {
        ExportSourceMode.TOPICS -> topicPlan.steps.isNotEmpty()
        ExportSourceMode.FULL_PAPERS -> papersPlan.first > 0
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri == null) return@rememberLauncherForActivityResult
        isExporting = true
        when (sourceMode) {
            ExportSourceMode.TOPICS -> {
                onExportTopicsPdf(
                    subjectName,
                    orderedSelectedTopicIds,
                    topics,
                    options,
                    destUri
                ) { result ->
                    isExporting = false
                    result.onSuccess { summary ->
                        Toast.makeText(
                            context,
                            "Exported ${summary.estimatedPages} pages to PDF",
                            Toast.LENGTH_SHORT
                        ).show()
                        onBack()
                    }.onFailure { err ->
                        if (err !is InsufficientStorageException) {
                            Toast.makeText(
                                context,
                                err.localizedMessage ?: "Export failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
            ExportSourceMode.FULL_PAPERS -> {
                onExportFullPapersPdf(
                    orderedSelectedPapers,
                    options,
                    destUri
                ) { result ->
                    isExporting = false
                    result.onSuccess { totalPages ->
                        Toast.makeText(
                            context,
                            "Exported $totalPages pages to PDF",
                            Toast.LENGTH_SHORT
                        ).show()
                        onBack()
                    }.onFailure { err ->
                        if (err !is InsufficientStorageException) {
                            Toast.makeText(
                                context,
                                err.localizedMessage ?: "Export failed",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Export as PDF",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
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
                        onClick = { if (!isExporting) onBack() },
                        enabled = !isExporting,
                        modifier = Modifier.testTag("export_pdf_back_button")
                    ) {
                        Icon(AppIcons.Back, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag("export_pdf_top_bar")
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = {
                            val cleanSubject = subjectName
                                .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
                                .trim('_')
                                .ifBlank { "StudyVault" }
                            val suffix = if (sourceMode == ExportSourceMode.FULL_PAPERS) "Papers" else "Questions"
                            createDocumentLauncher.launch("${cleanSubject}_${suffix}.pdf")
                        },
                        enabled = canCreatePdf,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("create_export_pdf_button")
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Creating PDF...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                imageVector = AppIcons.ExportFile,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create PDF", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (papers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = sourceMode == ExportSourceMode.TOPICS,
                            onClick = { if (!isExporting) sourceMode = ExportSourceMode.TOPICS },
                            label = {
                                Text(
                                    "Practice Topics",
                                    fontWeight = if (sourceMode == ExportSourceMode.TOPICS) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LightTeal,
                                selectedLabelColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("export_mode_topics")
                        )
                        FilterChip(
                            selected = sourceMode == ExportSourceMode.FULL_PAPERS,
                            onClick = { if (!isExporting) sourceMode = ExportSourceMode.FULL_PAPERS },
                            label = {
                                Text(
                                    "Full Papers (${papers.size})",
                                    fontWeight = if (sourceMode == ExportSourceMode.FULL_PAPERS) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LightTeal,
                                selectedLabelColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("export_mode_papers")
                        )
                    }
                }

                if (sourceMode == ExportSourceMode.TOPICS) {
                    // TOPICS CHECKLIST
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TOPICS",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = {
                                    val allIds = topics.filter { !questionsByTopic[it.id].isNullOrEmpty() }
                                        .map { it.id }.toSet()
                                    selectedTopicIds = if (selectedTopicIds.size == allIds.size && allIds.isNotEmpty()) {
                                        emptySet()
                                    } else {
                                        allIds
                                    }
                                }
                            ) {
                                Text(
                                    text = if (selectedTopicIds.isNotEmpty()) "Toggle all" else "Select all",
                                    color = DeepTeal,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (topics.isEmpty()) {
                            Text(
                                text = "No topics available in $subjectName yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    topics.forEach { topic ->
                                        val count = questionsByTopic[topic.id]?.size ?: 0
                                        val checked = topic.id in selectedTopicIds
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clickable(enabled = !isExporting) {
                                                    selectedTopicIds = if (checked) {
                                                        selectedTopicIds - topic.id
                                                    } else {
                                                        selectedTopicIds + topic.id
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = null,
                                                colors = CheckboxDefaults.colors(checkedColor = DeepTeal)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(topic.color))
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = topic.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "$count ${if (count == 1) "Q" else "Qs"}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // FULL PAPERS CHECKLIST
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "FULL PAPERS",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                papers.forEach { paper ->
                                    val checked = paper.id in selectedPaperIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clickable(enabled = !isExporting) {
                                                selectedPaperIds = if (checked) {
                                                    selectedPaperIds - paper.id
                                                } else {
                                                    selectedPaperIds + paper.id
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = null,
                                            colors = CheckboxDefaults.colors(checkedColor = DeepTeal)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = paper.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${paper.pageCount}p" + if (paper.hasMemo()) " + ${paper.memoPageCount.coerceAtLeast(1)}p memo" else " (no memo)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // CONTENT PILLS
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CONTENT",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PdfExportContent.entries.forEach { entry ->
                            val isSel = contentOption == entry
                            FilterChip(
                                selected = isSel,
                                onClick = { if (!isExporting) contentOption = entry },
                                label = {
                                    Text(
                                        text = entry.label,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = LightTeal,
                                    selectedLabelColor = DeepTeal
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // ORDER CARD (shown when exporting Topics + Both)
                if (sourceMode == ExportSourceMode.TOPICS && contentOption == PdfExportContent.BOTH) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "ORDER",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PdfExportOrder.entries.forEach { order ->
                                    val isSel = orderOption == order
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = !isExporting) { orderOption = order }
                                            .padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSel,
                                            onClick = null,
                                            colors = RadioButtonDefaults.colors(selectedColor = DeepTeal)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = order.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = order.previewText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // OPTIONS CARD
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "OPTIONS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (sourceMode == ExportSourceMode.TOPICS) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Question labels and marks",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Switch(
                                        checked = includeLabelsAndMarks,
                                        onCheckedChange = { if (!isExporting) includeLabelsAndMarks = it },
                                        colors = SwitchDefaults.colors(checkedTrackColor = DeepTeal)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Page size",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfExportPageSize.entries.forEach { sz ->
                                        FilterChip(
                                            selected = pageSizeOption == sz,
                                            onClick = { if (!isExporting) pageSizeOption = sz },
                                            label = { Text(sz.label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = LightTeal,
                                                selectedLabelColor = DeepTeal
                                            )
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Quality",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfExportQuality.entries.forEach { q ->
                                        FilterChip(
                                            selected = qualityOption == q,
                                            onClick = { if (!isExporting) qualityOption = q },
                                            label = { Text(q.label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = LightTeal,
                                                selectedLabelColor = DeepTeal
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // LIVE SUMMARY BOX
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = LightAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_summary_box")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (sourceMode == ExportSourceMode.TOPICS) {
                            Text(
                                text = "${topicPlan.questionCount} questions • ${topicPlan.memoCount} memos • ~${topicPlan.estimatedPages} pages",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText
                            )
                            Text(
                                text = "Estimated file size: ${StorageManager.formatBytes(topicPlan.estimatedBytes)}" +
                                    if (topicPlan.skippedNoMemoCount > 0) " (${topicPlan.skippedNoMemoCount} without memo)" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnAmberText.copy(alpha = 0.85f)
                            )
                        } else {
                            val (pages, bytes) = papersPlan
                            Text(
                                text = "${orderedSelectedPapers.size} ${if (orderedSelectedPapers.size == 1) "paper" else "papers"} • $pages pages",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText
                            )
                            Text(
                                text = "Estimated file size: ${StorageManager.formatBytes(bytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnAmberText.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

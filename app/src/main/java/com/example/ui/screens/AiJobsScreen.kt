package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import com.example.data.ai.isJobClearableByClearFinished
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.components.MiddleEllipsisText
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiJobsScreen(
    subjectName: String,
    jobs: List<AiImportJobEntity>,
    papersForSubject: List<AiImportPaperEntity>,
    resultsForSubject: List<AiImportResultEntity>,
    topics: List<TopicEntity>,
    showTesseractHint: Boolean = false,
    onDismissTesseractHint: () -> Unit = {},
    onBack: () -> Unit,
    onNewAiJob: () -> Unit,
    onPauseJob: (Long) -> Unit,
    onResumeJob: (Long) -> Unit,
    onTryNowDailyPaused: () -> Unit,
    onOpenSettings: () -> Unit,
    onCancelJob: (Long) -> Unit,
    onReviewJobResults: (Long) -> Unit,
    onRetryPaper: (Long) -> Unit,
    onOpenFailedPaperPages: (AiImportPaperEntity) -> Unit = {},
    onClearFinishedJob: (Long) -> Unit,
    onStopAndClearJob: (Long) -> Unit = onClearFinishedJob,
    onClearAllFinished: () -> Unit = {}
) {
    BackHandler { onBack() }

    val topicsById = remember(topics) { topics.associateBy { it.id } }
    val papersByJobId = remember(papersForSubject) {
        papersForSubject.groupBy { it.jobId }.mapValues { (_, list) -> list.sortedBy { it.sortOrder } }
    }
    val resultsByJobId = remember(resultsForSubject) {
        resultsForSubject.groupBy { it.jobId }
    }

    // Newest first
    val sortedJobs = remember(jobs) {
        jobs.sortedWith(compareByDescending<AiImportJobEntity> { it.createdAt }.thenByDescending { it.id })
    }

    val clearableFinishedJobs = remember(sortedJobs, papersByJobId, resultsByJobId) {
        sortedJobs.filter { job ->
            isJobClearableByClearFinished(
                job = job,
                papers = papersByJobId[job.id].orEmpty(),
                results = resultsByJobId[job.id].orEmpty()
            )
        }
    }

    val (finishedJobs, activeJobs) = remember(sortedJobs, papersByJobId, resultsByJobId) {
        sortedJobs.partition { job ->
            val jobPapers = papersByJobId[job.id].orEmpty()
            val hasFailedPaper = jobPapers.any { it.status == AiImportPaperEntity.STATUS_FAILED }
            val jobResults = resultsByJobId[job.id].orEmpty()
            val pendingCount = jobResults.count { it.status == AiImportResultEntity.STATUS_PENDING }
            val isTerminalStatus = job.status == AiImportJobEntity.STATUS_COMPLETED ||
                job.status == AiImportJobEntity.STATUS_CANCELLED ||
                job.status == AiImportJobEntity.STATUS_FAILED
            isTerminalStatus && !hasFailedPaper && pendingCount == 0
        }
    }

    val dailyPausedJob = remember(activeJobs) {
        activeJobs.firstOrNull {
            it.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
                it.status == AiImportJobEntity.STATUS_PAUSED_QUOTA
        }
    }
    val keyPausedExists = remember(activeJobs) {
        activeJobs.any { it.status == AiImportJobEntity.STATUS_PAUSED_KEY }
    }

    var expandedOverrides by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    var showFinishedGroup by remember { mutableStateOf(false) }
    var confirmCancelJob by remember { mutableStateOf<AiImportJobEntity?>(null) }
    var confirmClearTarget by remember { mutableStateOf<Pair<AiImportJobEntity, Int>?>(null) }

    fun handleRequestClearJob(job: AiImportJobEntity, pendingCount: Int) {
        if (pendingCount > 0) {
            confirmClearTarget = job to pendingCount
        } else if (job.status == AiImportJobEntity.STATUS_RUNNING) {
            onStopAndClearJob(job.id)
        } else {
            onClearFinishedJob(job.id)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "AI jobs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        MiddleEllipsisText(
                            text = subjectName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("ai_jobs_back_button")
                    ) {
                        Icon(AppIcons.Back, contentDescription = "Back")
                    }
                },
                actions = {
                    if (sortedJobs.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAllFinished,
                            enabled = clearableFinishedJobs.isNotEmpty(),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ai_jobs_clear_finished_button")
                        ) {
                            Text(
                                text = "Clear finished",
                                fontWeight = FontWeight.Bold,
                                color = if (clearableFinishedJobs.isNotEmpty()) {
                                    DeepTeal
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                },
                                maxLines = 1
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                OutlinedButton(
                    onClick = onNewAiJob,
                    border = BorderStroke(1.5.dp, DeepTeal),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_jobs_new_job_button")
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "New AI job",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = DeepTeal
                    )
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("ai_jobs_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showTesseractHint) {
                item(key = "tesseract_backup_hint_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = LightTeal,
                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_backup_reader_hint_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Info,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "A backup reader can help. Download it in Settings.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onDismissTesseractHint()
                                    onOpenSettings()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ai_backup_reader_hint_settings")
                            ) {
                                Text("Settings", fontWeight = FontWeight.Bold, color = DeepTeal)
                            }
                            IconButton(
                                onClick = onDismissTesseractHint,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ai_backup_reader_hint_dismiss")
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = "Dismiss hint",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (dailyPausedJob != null) {
                item(key = "daily_limit_banner") {
                    val timeMatch = Regex("""\b(\d{1,2}:\d{2})\b""")
                        .find(dailyPausedJob.statusMessage.orEmpty())
                        ?.groupValues
                        ?.getOrNull(1)
                    val subtitle = if (timeMatch != null) {
                        "All jobs continue at $timeMatch"
                    } else {
                        dailyPausedJob.statusMessage?.takeIf { it.isNotBlank() }
                            ?: "Paused until the daily quota resets"
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LightAmber,
                        border = BorderStroke(1.5.dp, WarmAmber),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_jobs_daily_limit_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(WarmAmber.copy(alpha = 0.24f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = AppIcons.Schedule,
                                    contentDescription = null,
                                    tint = OnAmberText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Daily limit reached",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = OnAmberText
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnAmberText.copy(alpha = 0.85f)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onTryNowDailyPaused,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WarmAmber,
                                    contentColor = OnAmberText
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ai_jobs_daily_try_now_button")
                            ) {
                                Text("Try now", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (keyPausedExists) {
                item(key = "key_paused_banner") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = LightDanger,
                        border = BorderStroke(1.5.dp, DangerRed.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Error,
                                contentDescription = null,
                                tint = DangerRed,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Check your Gemini key in Settings to resume paused jobs.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = DangerRed,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onOpenSettings,
                                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Settings", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (activeJobs.isEmpty() && finishedJobs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No AI jobs in this subject yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (activeJobs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active AI jobs. Tap New AI job below to start one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            items(activeJobs, key = { it.id }) { job ->
                val jobPapers = papersByJobId[job.id].orEmpty()
                val jobResults = resultsByJobId[job.id].orEmpty()
                val pendingCount = jobResults.count { it.status == AiImportResultEntity.STATUS_PENDING }
                val isExpanded = expandedOverrides[job.id] ?: (job.status == AiImportJobEntity.STATUS_RUNNING)
                AiJobCard(
                    job = job,
                    topic = topicsById[job.topicId],
                    papers = jobPapers,
                    pendingResultCount = pendingCount,
                    totalResultCount = jobResults.size,
                    isExpanded = isExpanded,
                    onToggleExpand = {
                        expandedOverrides = expandedOverrides + (job.id to !isExpanded)
                    },
                    onPause = { onPauseJob(job.id) },
                    onResume = { onResumeJob(job.id) },
                    onTryNow = onTryNowDailyPaused,
                    onOpenSettings = onOpenSettings,
                    onRequestCancel = { confirmCancelJob = job },
                    onReviewResults = { onReviewJobResults(job.id) },
                    onRetryPaper = onRetryPaper,
                    onOpenFailedPaperPages = onOpenFailedPaperPages,
                    onRequestClear = { handleRequestClearJob(job, pendingCount) }
                )
            }

            if (dailyPausedJob != null) {
                item(key = "daily_limit_note") {
                    Text(
                        text = "Reading on your phone carries on while jobs are paused. The time is the next midnight in California, shown in your time zone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            if (finishedJobs.isNotEmpty()) {
                item(key = "finished_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showFinishedGroup = !showFinishedGroup }
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                            .testTag("ai_jobs_finished_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Finished (${finishedJobs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (showFinishedGroup) AppIcons.ExpandLess else AppIcons.ChevronRight,
                            contentDescription = if (showFinishedGroup) "Collapse Finished" else "Expand Finished",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (showFinishedGroup) {
                    items(finishedJobs, key = { "finished_${it.id}" }) { job ->
                        val jobPapers = papersByJobId[job.id].orEmpty()
                        val jobResults = resultsByJobId[job.id].orEmpty()
                        val pendingCount = jobResults.count { it.status == AiImportResultEntity.STATUS_PENDING }
                        val isExpanded = expandedOverrides[job.id] ?: false
                        AiJobCard(
                            job = job,
                            topic = topicsById[job.topicId],
                            papers = jobPapers,
                            pendingResultCount = pendingCount,
                            totalResultCount = jobResults.size,
                            isExpanded = isExpanded,
                            onToggleExpand = {
                                expandedOverrides = expandedOverrides + (job.id to !isExpanded)
                            },
                            onPause = {},
                            onResume = {},
                            onTryNow = {},
                            onOpenSettings = onOpenSettings,
                            onRequestCancel = {},
                            onReviewResults = {},
                            onRetryPaper = onRetryPaper,
                            onOpenFailedPaperPages = onOpenFailedPaperPages,
                            onRequestClear = { handleRequestClearJob(job, pendingCount) }
                        )
                    }
                }
            }
        }
    }

    confirmCancelJob?.let { jobToCancel ->
        AlertDialog(
            onDismissRequest = { confirmCancelJob = null },
            title = { Text("Cancel this AI job?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remaining papers will stop, and any results already found will be kept for review."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCancelJob(jobToCancel.id)
                        confirmCancelJob = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("ai_job_confirm_cancel_button")
                ) {
                    Text("Cancel job", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancelJob = null }) {
                    Text("Keep job")
                }
            },
            modifier = Modifier.testTag("ai_job_cancel_confirm_dialog")
        )
    }

    confirmClearTarget?.let { (jobToClear, unreviewedCount) ->
        val resultWord = if (unreviewedCount == 1) "result" else "results"
        AlertDialog(
            onDismissRequest = { confirmClearTarget = null },
            title = { Text("Clear this AI job?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This job has $unreviewedCount $resultWord you haven't reviewed. Clear anyway?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearTarget = null
                        if (jobToClear.status == AiImportJobEntity.STATUS_RUNNING) {
                            onStopAndClearJob(jobToClear.id)
                        } else {
                            onClearFinishedJob(jobToClear.id)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                    modifier = Modifier.testTag("ai_job_confirm_clear_button")
                ) {
                    Text("Clear", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmClearTarget = null },
                    modifier = Modifier.testTag("ai_job_keep_clear_button")
                ) {
                    Text("Keep")
                }
            },
            modifier = Modifier.testTag("ai_job_clear_confirm_dialog")
        )
    }
}

@Composable
private fun AiJobCard(
    job: AiImportJobEntity,
    topic: TopicEntity?,
    papers: List<AiImportPaperEntity>,
    pendingResultCount: Int,
    totalResultCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onTryNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestCancel: () -> Unit,
    onReviewResults: () -> Unit,
    onRetryPaper: (Long) -> Unit,
    onOpenFailedPaperPages: (AiImportPaperEntity) -> Unit = {},
    onRequestClear: () -> Unit
) {
    val totalCount = job.totalPapers.coerceAtLeast(papers.size).coerceAtLeast(1)
    val finishedCount = job.completedPapers.coerceIn(0, totalCount)
    val hasFailedPaper = papers.any { it.status == AiImportPaperEntity.STATUS_FAILED }
    val paperCountLabel = "$totalCount ${if (totalCount == 1) "paper" else "papers"}"

    val askingPaperIdx = papers.indexOfFirst { it.status == AiImportPaperEntity.STATUS_ASKING_GEMINI }
    val readingPaperIdx = papers.indexOfFirst { it.status == AiImportPaperEntity.STATUS_READING }

    val statusText = when {
        job.status == AiImportJobEntity.STATUS_QUEUED -> AiImportJobEntity.MESSAGE_WAITING_IN_LINE
        job.status == AiImportJobEntity.STATUS_RUNNING -> {
            when {
                !job.statusMessage.isNullOrBlank() &&
                    (job.statusMessage.startsWith("Reading on your phone") ||
                        job.statusMessage.startsWith("Asking Gemini")) -> job.statusMessage
                askingPaperIdx >= 0 -> "Asking Gemini, paper ${askingPaperIdx + 1} of $totalCount"
                readingPaperIdx >= 0 -> "Reading on your phone, paper ${readingPaperIdx + 1} of $totalCount"
                else -> "Reading on your phone, paper ${(finishedCount + 1).coerceAtMost(totalCount)} of $totalCount"
            }
        }
        job.status == AiImportJobEntity.STATUS_PAUSED_USER -> AiImportJobEntity.MESSAGE_PAUSED_BY_USER
        job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
            job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA ->
            job.statusMessage?.takeIf { it.isNotBlank() } ?: AiImportJobEntity.MESSAGE_PAUSED_QUOTA
        job.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ->
            job.statusMessage?.takeIf { it.isNotBlank() } ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET
        job.status == AiImportJobEntity.STATUS_PAUSED_KEY -> AiImportJobEntity.MESSAGE_CHECK_KEY
        job.status == AiImportJobEntity.STATUS_CANCELLED -> "Cancelled"
        job.status == AiImportJobEntity.STATUS_FAILED -> job.statusMessage?.takeIf { it.isNotBlank() } ?: "Failed"
        hasFailedPaper -> "Needs attention"
        job.status == AiImportJobEntity.STATUS_COMPLETED -> {
            when {
                pendingResultCount > 0 ->
                    "$pendingResultCount ${if (pendingResultCount == 1) "result" else "results"} to review"
                totalResultCount == 0 -> "Nothing found"
                else -> "Nothing waiting to review"
            }
        }
        else -> AiImportJobEntity.MESSAGE_WAITING_IN_LINE
    }

    val isPausedStatus = job.status == AiImportJobEntity.STATUS_PAUSED_USER ||
        job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
        job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA ||
        job.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ||
        job.status == AiImportJobEntity.STATUS_PAUSED_KEY

    val isDailyOrQuota = job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
        job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA

    val (tagLabel, tagBg, tagFg) = when {
        job.status == AiImportJobEntity.STATUS_RUNNING -> Triple("Running", LightTeal, DeepTeal)
        job.status == AiImportJobEntity.STATUS_QUEUED -> Triple("Queued", LightAmber, OnAmberText)
        isPausedStatus -> Triple("Paused", LightAmber, OnAmberText)
        job.status == AiImportJobEntity.STATUS_CANCELLED ->
            Triple("Cancelled", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        job.status == AiImportJobEntity.STATUS_FAILED -> Triple("Failed", LightDanger, DangerRed)
        hasFailedPaper -> Triple("Needs attention", LightDanger, DangerRed)
        job.status == AiImportJobEntity.STATUS_COMPLETED -> Triple("Done", LightSuccess, SuccessGreen)
        else -> Triple("Queued", LightAmber, OnAmberText)
    }

    val statusColor = when {
        hasFailedPaper || job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY -> DangerRed
        isPausedStatus -> Color(0xFF9A5B00)
        job.status == AiImportJobEntity.STATUS_RUNNING || pendingResultCount > 0 -> DeepTeal
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val progressFraction = when {
        job.status == AiImportJobEntity.STATUS_COMPLETED -> 1f
        else -> (finishedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    }

    val topicColor = topic?.let { Color(it.color) } ?: DeepTeal
    val topicName = topic?.name ?: "Topic"
    var menuExpanded by remember(job.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (hasFailedPaper || job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY) 1.5.dp else 1.dp,
            color = if (hasFailedPaper || job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY) {
                DangerRed.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onToggleExpand() }
            .testTag("ai_job_card_${job.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Title + status pill tag + 48dp three-dot menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MiddleEllipsisText(
                        text = job.promptText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(topicColor)
                        )
                        MiddleEllipsisText(
                            text = topicName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = paperCountLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = tagBg
                    ) {
                        Text(
                            text = tagLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = tagFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ai_job_menu_${job.id}")
                        ) {
                            Icon(
                                imageVector = AppIcons.MoreVert,
                                contentDescription = "Job actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            val isRunning = job.status == AiImportJobEntity.STATUS_RUNNING
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (isRunning) "Stop and clear" else "Clear job",
                                        color = DangerRed,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRequestClear()
                                },
                                modifier = Modifier.testTag("ai_job_menu_clear_${job.id}")
                            )
                        }
                    }
                }
            }

            // Status line
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
                modifier = Modifier.testTag("ai_job_status_${job.id}")
            )

            if (job.pauseRequested && job.status == AiImportJobEntity.STATUS_RUNNING) {
                Text(
                    text = "Pausing after current Gemini request...",
                    style = MaterialTheme.typography.labelSmall,
                    color = OnAmberText
                )
            }

            // Progress bar
            LinearProgressIndicator(
                progress = { progressFraction },
                color = if (isPausedStatus || hasFailedPaper) WarmAmber else DeepTeal,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            // Expanded per-paper breakdown
            AnimatedVisibility(visible = isExpanded && papers.isNotEmpty()) {
                val activeAndFinishedPapers = papers.filter { it.status != AiImportPaperEntity.STATUS_WAITING }
                val waitingPapers = papers.filter { it.status == AiImportPaperEntity.STATUS_WAITING }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                    activeAndFinishedPapers.forEach { paper ->
                        AiJobPaperRow(
                            paper = paper,
                            onRetryPaper = { onRetryPaper(paper.id) },
                            onOpenPages = { onOpenFailedPaperPages(paper) }
                        )
                    }

                    if (waitingPapers.size == 1) {
                        AiJobPaperRow(
                            paper = waitingPapers.single(),
                            onRetryPaper = {},
                            onOpenPages = {}
                        )
                    } else if (waitingPapers.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.UncheckedCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "${waitingPapers.size} more waiting",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Action buttons
            if (pendingResultCount > 0 && job.status == AiImportJobEntity.STATUS_COMPLETED) {
                val reviewText = "Review $pendingResultCount ${if (pendingResultCount == 1) "result" else "results"}"
                Button(
                    onClick = onReviewResults,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_job_review_${job.id}")
                ) {
                    Text(
                        text = reviewText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (pendingResultCount > 0) {
                val reviewText = "Review $pendingResultCount ${if (pendingResultCount == 1) "result" else "results"}"
                Button(
                    onClick = onReviewResults,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("ai_job_review_${job.id}")
                ) {
                    Text(
                        text = reviewText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            when (job.status) {
                AiImportJobEntity.STATUS_QUEUED,
                AiImportJobEntity.STATUS_RUNNING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPause,
                            enabled = !job.pauseRequested,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("ai_job_pause_${job.id}")
                        ) {
                            Icon(
                                imageVector = AppIcons.Pause,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (job.pauseRequested) "Pausing..." else "Pause",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        OutlinedButton(
                            onClick = onRequestCancel,
                            border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("ai_job_cancel_${job.id}")
                        ) {
                            Text("Cancel", color = DangerRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                AiImportJobEntity.STATUS_PAUSED_USER,
                AiImportJobEntity.STATUS_PAUSED_NETWORK,
                AiImportJobEntity.STATUS_PAUSED_DAILY,
                AiImportJobEntity.STATUS_PAUSED_QUOTA -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { if (isDailyOrQuota) onTryNow() else onResume() },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag(if (isDailyOrQuota) "ai_job_try_now_${job.id}" else "ai_job_resume_${job.id}")
                        ) {
                            Icon(
                                imageVector = AppIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onRequestCancel,
                            border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("ai_job_cancel_${job.id}")
                        ) {
                            Text("Cancel", color = DangerRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                AiImportJobEntity.STATUS_PAUSED_KEY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onOpenSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("ai_job_open_settings_${job.id}")
                        ) {
                            Text("Open Settings", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onRequestCancel,
                            border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .testTag("ai_job_cancel_${job.id}")
                        ) {
                            Text("Cancel", color = DangerRed, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiJobPaperRow(
    paper: AiImportPaperEntity,
    onRetryPaper: () -> Unit,
    onOpenPages: () -> Unit = {}
) {
    val (badgeText, badgeBg, badgeFg) = when (paper.status) {
        AiImportPaperEntity.STATUS_WAITING ->
            Triple("Waiting", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        AiImportPaperEntity.STATUS_READING ->
            Triple("Reading", LightTeal, DeepTeal)
        AiImportPaperEntity.STATUS_ASKING_GEMINI ->
            Triple("Asking Gemini", LightTeal, DeepTeal)
        AiImportPaperEntity.STATUS_DONE,
        AiImportPaperEntity.STATUS_NEEDS_CHECK -> {
            val foundText = if (paper.foundCount > 0) "${paper.foundCount} found" else "Done"
            Triple(foundText, LightSuccess, SuccessGreen)
        }
        AiImportPaperEntity.STATUS_NOTHING_FOUND ->
            Triple("Nothing found", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        AiImportPaperEntity.STATUS_FAILED ->
            Triple("Failed", LightDanger, DangerRed)
        else ->
            Triple(paper.status, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }

    val readStatsText = remember(paper.readEngineLabel, paper.secondsPerPage) {
        buildString {
            paper.readEngineLabel?.takeIf { it.isNotBlank() }?.let { append(it) }
            paper.secondsPerPage?.let { sec ->
                val formatted = if (sec < 0.1) {
                    String.format(java.util.Locale.US, "%.2f s/page", sec)
                } else {
                    String.format(java.util.Locale.US, "%.1f s/page", sec)
                }
                if (isNotEmpty()) append(" · ")
                append(formatted)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .testTag("ai_paper_row_${paper.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (paper.status) {
                AiImportPaperEntity.STATUS_DONE,
                AiImportPaperEntity.STATUS_NEEDS_CHECK -> {
                    Icon(
                        imageVector = AppIcons.CheckCircle,
                        contentDescription = null,
                        tint = SuccessGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AiImportPaperEntity.STATUS_READING,
                AiImportPaperEntity.STATUS_ASKING_GEMINI -> {
                    CircularProgressIndicator(
                        color = DeepTeal,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AiImportPaperEntity.STATUS_FAILED -> {
                    Icon(
                        imageVector = AppIcons.Error,
                        contentDescription = null,
                        tint = DangerRed,
                        modifier = Modifier.size(20.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = AppIcons.UncheckedCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            MiddleEllipsisText(
                text = paper.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = badgeBg
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            if (paper.status == AiImportPaperEntity.STATUS_FAILED) {
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = onOpenPages,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_paper_open_pages_${paper.id}")
                ) {
                    Text("Open pages", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(2.dp))
                TextButton(
                    onClick = onRetryPaper,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_paper_retry_${paper.id}")
                ) {
                    Icon(AppIcons.Refresh, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 30.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (!paper.outlineSummary.isNullOrBlank()) {
                Text(
                    text = paper.outlineSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("ai_paper_outline_${paper.id}")
                )
            }
            if (readStatsText.isNotBlank()) {
                Text(
                    text = readStatsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (paper.readEngineLabel == "Read by Tesseract") DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (paper.readEngineLabel == "Read by Tesseract") FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.testTag("ai_paper_read_stats_${paper.id}")
                )
            }
            if (paper.status == AiImportPaperEntity.STATUS_FAILED) {
                Text(
                    text = paper.errorMessage ?: "Failed",
                    style = MaterialTheme.typography.labelSmall,
                    color = DangerRed
                )
            } else if (!paper.notes.isNullOrBlank()) {
                Text(
                    text = paper.notes,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

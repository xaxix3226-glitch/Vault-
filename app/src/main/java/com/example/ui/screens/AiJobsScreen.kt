package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.AiAcceptProgress
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.BulkAcceptReport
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
import kotlinx.coroutines.launch

private val QueuedGreyDot = Color(0xFF9CA3AF)
private val QueuedPillBg = Color(0xFFF3F4F6)
private val QueuedPillFg = Color(0xFF4B5563)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiJobsScreen(
    subjectName: String,
    jobs: List<AiImportJobEntity>,
    papersForSubject: List<AiImportPaperEntity>,
    resultsForSubject: List<AiImportResultEntity>,
    topics: List<TopicEntity>,
    acceptProgress: AiAcceptProgress = AiAcceptProgress(),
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
    onReviewQuestionResults: (jobId: Long, questionLabel: String) -> Unit = { jobId, _ ->
        onReviewJobResults(jobId)
    },
    onSaveAllToTopics: (
        jobId: Long,
        topicByLabel: Map<String, Long>,
        joinSameTopic: Boolean,
        onReport: (BulkAcceptReport) -> Unit
    ) -> Unit = { _, _, _, onReport -> onReport(BulkAcceptReport(0, 0, 0, 0)) },
    onAcceptAllHighConfidenceQuestion: (
        jobId: Long,
        questionLabel: String,
        onReport: (BulkAcceptReport) -> Unit
    ) -> Unit = { _, _, onReport -> onReport(BulkAcceptReport(0, 0, 0, 0)) },
    onRetryPaper: (Long) -> Unit,
    onOpenFailedPaperPages: (AiImportPaperEntity) -> Unit = {},
    onClearFinishedJob: (Long) -> Unit,
    onStopAndClearJob: (Long) -> Unit = onClearFinishedJob,
    onClearAllFinished: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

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

    val dailyPausedJob = remember(sortedJobs) {
        sortedJobs.firstOrNull {
            it.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
                it.status == AiImportJobEntity.STATUS_PAUSED_QUOTA
        }
    }
    val keyPausedExists = remember(sortedJobs) {
        sortedJobs.any { it.status == AiImportJobEntity.STATUS_PAUSED_KEY }
    }

    var selectedJobId by remember { mutableStateOf<Long?>(null) }
    val jobPagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { sortedJobs.size.coerceAtLeast(1) }
    )
    val jobsRowState = rememberLazyListState()

    // Keep selected job anchored when jobs are added, cleared, or undone
    LaunchedEffect(sortedJobs) {
        if (sortedJobs.isEmpty()) {
            selectedJobId = null
        } else {
            val idx = selectedJobId?.let { id -> sortedJobs.indexOfFirst { it.id == id } } ?: -1
            if (idx >= 0) {
                if (jobPagerState.currentPage != idx && idx < sortedJobs.size) {
                    jobPagerState.scrollToPage(idx)
                }
            } else {
                val clamped = jobPagerState.currentPage.coerceIn(0, sortedJobs.lastIndex)
                selectedJobId = sortedJobs[clamped].id
                if (jobPagerState.currentPage != clamped) {
                    jobPagerState.scrollToPage(clamped)
                }
            }
        }
    }

    LaunchedEffect(jobPagerState.currentPage, sortedJobs) {
        val currentJob = sortedJobs.getOrNull(jobPagerState.currentPage)
        if (currentJob != null) {
            selectedJobId = currentJob.id
            if (sortedJobs.size >= 2) {
                jobsRowState.animateScrollToItem(jobPagerState.currentPage)
            }
        }
    }

    var expandedOverrides by remember { mutableStateOf<Map<Long, Boolean>>(emptyMap()) }
    val selectedQuestionLabelByJobId = remember { mutableStateMapOf<Long, String>() }
    var confirmCancelJob by remember { mutableStateOf<AiImportJobEntity?>(null) }
    var confirmClearTarget by remember { mutableStateOf<Pair<AiImportJobEntity, Int>?>(null) }
    var isBulkAcceptBusy by remember { mutableStateOf(false) }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (showTesseractHint) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    TesseractBackupHintBanner(
                        onOpenSettings = {
                            onDismissTesseractHint()
                            onOpenSettings()
                        },
                        onDismiss = onDismissTesseractHint
                    )
                }
            }

            if (dailyPausedJob != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    DailyLimitReachedBanner(
                        dailyPausedJob = dailyPausedJob,
                        onTryNow = onTryNowDailyPaused
                    )
                }
            }

            if (keyPausedExists) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    KeyPausedBanner(onOpenSettings = onOpenSettings)
                }
            }

            if (acceptProgress.isRunning) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LightTeal,
                        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_jobs_accept_progress")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = DeepTeal,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = acceptProgress.currentLabel.ifBlank { "Saving question strand..." },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = DeepTeal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (sortedJobs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("ai_jobs_list"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No AI jobs in this subject yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                // Top JOBS swipeable chip bar — shown ONLY when there are 2 or more jobs
                if (sortedJobs.size >= 2) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "JOBS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                        LazyRow(
                            state = jobsRowState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_jobs_chip_bar")
                        ) {
                            itemsIndexed(
                                items = sortedJobs,
                                key = { _, item -> item.id }
                            ) { index, job ->
                                val isSelected = index == jobPagerState.currentPage
                                val jobPapers = papersByJobId[job.id].orEmpty()
                                val jobResults = resultsByJobId[job.id].orEmpty()
                                val dotColor = resolveJobDotColor(job, jobPapers, jobResults)

                                JobSelectorChip(
                                    label = "Job ${index + 1}",
                                    isSelected = isSelected,
                                    dotColor = dotColor,
                                    onClick = {
                                        selectedJobId = job.id
                                        coroutineScope.launch {
                                            jobPagerState.animateScrollToPage(index)
                                        }
                                    },
                                    modifier = Modifier.testTag("ai_job_chip_${job.id}")
                                )
                            }
                        }
                    }
                }

                if (sortedJobs.size == 1) {
                    val onlyJob = sortedJobs.first()
                    AiJobSelectedPageContent(
                        job = onlyJob,
                        isActivePage = true,
                        topic = topicsById[onlyJob.topicId],
                        papers = papersByJobId[onlyJob.id].orEmpty(),
                        results = resultsByJobId[onlyJob.id].orEmpty(),
                        isExpanded = expandedOverrides[onlyJob.id] ?: defaultExpandedForJob(
                            onlyJob,
                            papersByJobId[onlyJob.id].orEmpty(),
                            resultsByJobId[onlyJob.id].orEmpty()
                        ),
                        selectedQuestionLabel = selectedQuestionLabelByJobId[onlyJob.id],
                        onSelectQuestionLabel = { qLabel ->
                            selectedQuestionLabelByJobId[onlyJob.id] = qLabel
                        },
                        onToggleExpand = {
                            val current = expandedOverrides[onlyJob.id] ?: defaultExpandedForJob(
                                onlyJob,
                                papersByJobId[onlyJob.id].orEmpty(),
                                resultsByJobId[onlyJob.id].orEmpty()
                            )
                            expandedOverrides = expandedOverrides + (onlyJob.id to !current)
                        },
                        onPause = { onPauseJob(onlyJob.id) },
                        onResume = { onResumeJob(onlyJob.id) },
                        onTryNow = onTryNowDailyPaused,
                        onOpenSettings = onOpenSettings,
                        onRequestCancel = { confirmCancelJob = onlyJob },
                        onReviewJobResults = { onReviewJobResults(onlyJob.id) },
                        onReviewQuestionResults = { qLabel ->
                            onReviewQuestionResults(onlyJob.id, qLabel)
                        },
                        isBulkAcceptBusy = isBulkAcceptBusy || acceptProgress.isRunning,
                        topics = topics,
                        onSaveAll = { topicByLabel, join ->
                            isBulkAcceptBusy = true
                            onSaveAllToTopics(onlyJob.id, topicByLabel, join) { report ->
                                isBulkAcceptBusy = false
                                Toast.makeText(context, buildBulkAcceptToastMessage(report), Toast.LENGTH_LONG).show()
                            }
                        },
                        onAcceptAllHighConfidenceQuestion = { qLabel ->
                            isBulkAcceptBusy = true
                            onAcceptAllHighConfidenceQuestion(onlyJob.id, qLabel) { report ->
                                isBulkAcceptBusy = false
                                val msg = buildBulkAcceptToastMessage(report)
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                        onRetryPaper = onRetryPaper,
                        onOpenFailedPaperPages = onOpenFailedPaperPages,
                        onRequestClear = { pendingCount ->
                            handleRequestClearJob(onlyJob, pendingCount)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    HorizontalPager(
                        state = jobPagerState,
                        key = { index -> sortedJobs.getOrNull(index)?.id ?: index.toLong() },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("ai_jobs_pager")
                    ) { pageIndex ->
                        val job = sortedJobs.getOrNull(pageIndex) ?: return@HorizontalPager
                        val jobPapers = papersByJobId[job.id].orEmpty()
                        val jobResults = resultsByJobId[job.id].orEmpty()
                        val isActivePage = pageIndex == jobPagerState.currentPage
                        val defaultExpanded = defaultExpandedForJob(job, jobPapers, jobResults)
                        val isExpanded = expandedOverrides[job.id] ?: defaultExpanded

                        AiJobSelectedPageContent(
                            job = job,
                            isActivePage = isActivePage,
                            topic = topicsById[job.topicId],
                            papers = jobPapers,
                            results = jobResults,
                            isExpanded = isExpanded,
                            selectedQuestionLabel = selectedQuestionLabelByJobId[job.id],
                            onSelectQuestionLabel = { qLabel ->
                                selectedQuestionLabelByJobId[job.id] = qLabel
                            },
                            onToggleExpand = {
                                expandedOverrides = expandedOverrides + (job.id to !isExpanded)
                            },
                            onPause = { onPauseJob(job.id) },
                            onResume = { onResumeJob(job.id) },
                            onTryNow = onTryNowDailyPaused,
                            onOpenSettings = onOpenSettings,
                            onRequestCancel = { confirmCancelJob = job },
                            onReviewJobResults = { onReviewJobResults(job.id) },
                            onReviewQuestionResults = { qLabel ->
                                onReviewQuestionResults(job.id, qLabel)
                            },
                            isBulkAcceptBusy = isBulkAcceptBusy || acceptProgress.isRunning,
                            topics = topics,
                            onSaveAll = { topicByLabel, join ->
                                isBulkAcceptBusy = true
                                onSaveAllToTopics(job.id, topicByLabel, join) { report ->
                                    isBulkAcceptBusy = false
                                    Toast.makeText(context, buildBulkAcceptToastMessage(report), Toast.LENGTH_LONG).show()
                                }
                            },
                            onAcceptAllHighConfidenceQuestion = { qLabel ->
                                isBulkAcceptBusy = true
                                onAcceptAllHighConfidenceQuestion(job.id, qLabel) { report ->
                                    isBulkAcceptBusy = false
                                    val msg = buildBulkAcceptToastMessage(report)
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            onRetryPaper = onRetryPaper,
                            onOpenFailedPaperPages = onOpenFailedPaperPages,
                            onRequestClear = { pendingCount ->
                                handleRequestClearJob(job, pendingCount)
                            },
                            modifier = Modifier.fillMaxSize()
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

private fun buildBulkAcceptToastMessage(report: BulkAcceptReport): String = buildString {
    append("Accepted ${report.acceptedCount} high confidence")
    if (report.skippedDuplicateCount > 0) {
        append(" • ${report.skippedDuplicateCount} duplicates skipped")
    }
    if (report.skippedNeedsCheckCount > 0) {
        append(" • ${report.skippedNeedsCheckCount} need check")
    }
}

private fun defaultExpandedForJob(
    job: AiImportJobEntity,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>
): Boolean {
    val hasNeedsAttentionPaper = papers.any { paper ->
        paper.status == AiImportPaperEntity.STATUS_FAILED ||
            results.any {
                it.paperItemId == paper.id &&
                    (it.hasPageError || it.checkMessage?.startsWith("Contains Question ") == true)
            }
    }
    return job.status == AiImportJobEntity.STATUS_RUNNING || hasNeedsAttentionPaper
}

private fun resolveJobDotColor(
    job: AiImportJobEntity,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>
): Color {
    val isPausedStatus = job.status == AiImportJobEntity.STATUS_PAUSED_USER ||
        job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
        job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA ||
        job.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ||
        job.status == AiImportJobEntity.STATUS_PAUSED_KEY
    val hasNeedsAttention = papers.any { paper ->
        paper.status == AiImportPaperEntity.STATUS_FAILED ||
            results.any {
                it.paperItemId == paper.id &&
                    (it.hasPageError || it.checkMessage?.startsWith("Contains Question ") == true)
            }
    }
    return when {
        job.status == AiImportJobEntity.STATUS_RUNNING -> DeepTeal
        hasNeedsAttention || job.status == AiImportJobEntity.STATUS_FAILED || isPausedStatus -> WarmAmber
        job.status == AiImportJobEntity.STATUS_QUEUED || job.status == AiImportJobEntity.STATUS_CANCELLED -> QueuedGreyDot
        job.status == AiImportJobEntity.STATUS_COMPLETED -> SuccessGreen
        else -> QueuedGreyDot
    }
}

private fun formatNeedsAttentionReason(
    paper: AiImportPaperEntity,
    questionLabel: String? = null
): String {
    val base = when {
        paper.status == AiImportPaperEntity.STATUS_FAILED ->
            paper.errorMessage?.takeIf { it.isNotBlank() } ?: "Could not read this paper"
        questionLabel != null ->
            "Couldn't find $questionLabel"
        else ->
            paper.errorMessage?.takeIf { it.isNotBlank() } ?: "Check pages"
    }.trimEnd('.')
    val engine = paper.readEngineLabel?.takeIf { it.isNotBlank() }
    val shouldAppendEngine = engine != null &&
        !base.contains("Read by", ignoreCase = true) &&
        !base.contains("locked", ignoreCase = true) &&
        !base.contains("opened", ignoreCase = true)
    return if (shouldAppendEngine) {
        "$base. $engine."
    } else {
        base
    }
}

@Composable
private fun JobSelectorChip(
    label: String,
    isSelected: Boolean,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) DeepTeal else MaterialTheme.colorScheme.surface
    val contentColor = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
    val border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = border
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val ringModifier = if (isSelected) {
                    Modifier.border(1.5.dp, Color.White, CircleShape)
                } else {
                    Modifier
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .then(ringModifier)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun QuestionSelectorChip(
    label: String,
    foundCount: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSelected) DeepTeal else MaterialTheme.colorScheme.surface
    val contentColor = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
    val border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val badgeBg = if (isSelected) Color.White.copy(alpha = 0.22f) else LightTeal
    val badgeFg = if (isSelected) Color.White else DeepTeal

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = containerColor,
            border = border
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = foundCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TesseractBackupHintBanner(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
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
                onClick = onOpenSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("ai_backup_reader_hint_settings")
            ) {
                Text("Settings", fontWeight = FontWeight.Bold, color = DeepTeal)
            }
            IconButton(
                onClick = onDismiss,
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

@Composable
private fun DailyLimitReachedBanner(
    dailyPausedJob: AiImportJobEntity,
    onTryNow: () -> Unit
) {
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
                onClick = onTryNow,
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

@Composable
private fun KeyPausedBanner(onOpenSettings: () -> Unit) {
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

@Composable
private fun AiJobSelectedPageContent(
    job: AiImportJobEntity,
    isActivePage: Boolean,
    topic: TopicEntity?,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>,
    isExpanded: Boolean,
    selectedQuestionLabel: String?,
    onSelectQuestionLabel: (String) -> Unit,
    onToggleExpand: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onTryNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestCancel: () -> Unit,
    onReviewJobResults: () -> Unit,
    onReviewQuestionResults: (String) -> Unit,
    isBulkAcceptBusy: Boolean,
    onAcceptAllHighConfidenceQuestion: (String) -> Unit,
    topics: List<TopicEntity>,
    onSaveAll: (Map<String, Long>, Boolean) -> Unit,
    onRetryPaper: (Long) -> Unit,
    onOpenFailedPaperPages: (AiImportPaperEntity) -> Unit,
    onRequestClear: (pendingCount: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val requestedLabels = remember(job.promptText, job.promptRequestsJson) {
        AiQuestionFinder.parseRequestedQuestions(job.promptText, job.promptRequestsJson)
    }
    val isMultiQuestionJob = requestedLabels.size >= 2

    val totalPendingCount = remember(results) {
        results.count { it.status == AiImportResultEntity.STATUS_PENDING }
    }
    val foundPendingCount = remember(results) {
        results.count { it.status == AiImportResultEntity.STATUS_PENDING && !it.hasPageError }
    }
    val needsAttentionPaperCount = remember(papers, results) {
        papers.count { paper ->
            paper.status == AiImportPaperEntity.STATUS_FAILED ||
                results.any {
                    it.paperItemId == paper.id &&
                        (it.hasPageError || it.checkMessage?.startsWith("Contains Question ") == true)
                }
        }
    }
    val isDailyOrQuota = job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
        job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA

    val coroutineScope = rememberCoroutineScope()
    val questionsRowState = rememberLazyListState()
    val initialQuestionIdx = remember(requestedLabels, selectedQuestionLabel) {
        if (selectedQuestionLabel == null) 0
        else requestedLabels.indexOf(selectedQuestionLabel).coerceAtLeast(0)
    }
    val questionPagerState = rememberPagerState(
        initialPage = initialQuestionIdx,
        pageCount = { requestedLabels.size.coerceAtLeast(1) }
    )

    LaunchedEffect(requestedLabels, selectedQuestionLabel) {
        if (requestedLabels.isNotEmpty() && selectedQuestionLabel != null) {
            val targetIdx = requestedLabels.indexOf(selectedQuestionLabel)
            if (targetIdx >= 0 && questionPagerState.currentPage != targetIdx) {
                questionPagerState.scrollToPage(targetIdx)
            }
        }
    }

    LaunchedEffect(questionPagerState.currentPage, requestedLabels) {
        val currentQ = requestedLabels.getOrNull(questionPagerState.currentPage)
        if (currentQ != null) {
            onSelectQuestionLabel(currentQ)
            if (isMultiQuestionJob) {
                questionsRowState.animateScrollToItem(questionPagerState.currentPage)
            }
        }
    }

    LazyColumn(
        modifier = modifier.then(
            if (isActivePage) Modifier.testTag("ai_jobs_list") else Modifier
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "job_card_${job.id}") {
            AiJobCard(
                job = job,
                topic = topic,
                papers = papers,
                results = results,
                foundPendingResultCount = foundPendingCount,
                totalResultCount = results.size,
                needsAttentionPaperCount = needsAttentionPaperCount,
                isMultiQuestionJob = isMultiQuestionJob,
                isExpanded = isExpanded,
                onToggleExpand = onToggleExpand,
                onPause = onPause,
                onResume = onResume,
                onTryNow = onTryNow,
                onOpenSettings = onOpenSettings,
                onRequestCancel = onRequestCancel,
                onReviewResults = onReviewJobResults,
                onRetryPaper = onRetryPaper,
                onOpenFailedPaperPages = onOpenFailedPaperPages,
                onRequestClear = { onRequestClear(totalPendingCount) }
            )
        }

        val saveable = results.filter {
            it.status == AiImportResultEntity.STATUS_PENDING && !it.hasPageError && !it.needsCheck
        }
        if (saveable.isNotEmpty()) {
            item(key = "save_all_${job.id}") {
                SaveAllButton(
                    results = saveable,
                    topics = topics,
                    enabled = !isBulkAcceptBusy,
                    onSaveAll = onSaveAll
                )
            }
        }

        if (isDailyOrQuota) {
            item(key = "daily_limit_note_${job.id}") {
                Text(
                    text = "Reading on your phone carries on while jobs are paused. The time is the next midnight in California, shown in your time zone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        if (isMultiQuestionJob) {
            item(key = "questions_bar_${job.id}") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "QUESTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        state = questionsRowState,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (isActivePage) Modifier.testTag("ai_questions_chip_bar") else Modifier)
                    ) {
                        itemsIndexed(
                            items = requestedLabels,
                            key = { _, label -> "${job.id}_$label" }
                        ) { qIdx, qLabel ->
                            val foundPaperCount = remember(results, papers, qLabel) {
                                results.filter { res ->
                                    !res.hasPageError &&
                                        AiQuestionFinder.matchesRequestedResult(res, qLabel)
                                }.map { it.paperItemId }.distinct().size
                            }
                            QuestionSelectorChip(
                                label = qLabel,
                                foundCount = foundPaperCount,
                                isSelected = qIdx == questionPagerState.currentPage,
                                onClick = {
                                    onSelectQuestionLabel(qLabel)
                                    coroutineScope.launch {
                                        questionPagerState.animateScrollToPage(qIdx)
                                    }
                                },
                                modifier = if (isActivePage) {
                                    Modifier.testTag("ai_question_chip_$qLabel")
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }

            item(key = "question_pager_${job.id}") {
                HorizontalPager(
                    state = questionPagerState,
                    key = { qIdx -> "${job.id}_${requestedLabels.getOrNull(qIdx) ?: qIdx}" },
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isActivePage) Modifier.testTag("ai_questions_pager") else Modifier)
                ) { qIdx ->
                    val qLabel = requestedLabels.getOrNull(qIdx) ?: return@HorizontalPager
                    val isActiveQuestion = isActivePage && qIdx == questionPagerState.currentPage
                    MultiQuestionDetailCard(
                        job = job,
                        questionLabel = qLabel,
                        isActiveQuestion = isActiveQuestion,
                        papers = papers,
                        results = results,
                        isBulkAcceptBusy = isBulkAcceptBusy,
                        onReviewQuestion = { onReviewQuestionResults(qLabel) },
                        onAcceptAllHighConfidence = { onAcceptAllHighConfidenceQuestion(qLabel) },
                        onRetryPaper = onRetryPaper,
                        onOpenFailedPaperPages = onOpenFailedPaperPages
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiQuestionDetailCard(
    job: AiImportJobEntity,
    questionLabel: String,
    isActiveQuestion: Boolean,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>,
    isBulkAcceptBusy: Boolean,
    onReviewQuestion: () -> Unit,
    onAcceptAllHighConfidence: () -> Unit,
    onRetryPaper: (Long) -> Unit,
    onOpenFailedPaperPages: (AiImportPaperEntity) -> Unit
) {
    val totalPapers = job.totalPapers.coerceAtLeast(papers.size).coerceAtLeast(1)
    val resultsForQuestion = remember(results, questionLabel) {
        results.filter { AiQuestionFinder.matchesRequestedResult(it, questionLabel) }
    }
    val foundResultsForQuestion = remember(resultsForQuestion) {
        resultsForQuestion.filter { !it.hasPageError }
    }
    val foundByPaperId = remember(foundResultsForQuestion) {
        foundResultsForQuestion.groupBy { it.paperItemId }
    }
    val errorByPaperId = remember(resultsForQuestion) {
        resultsForQuestion.filter { it.hasPageError }.associateBy { it.paperItemId }
    }

    val foundPaperCount = remember(foundByPaperId) { foundByPaperId.size }
    val pendingFoundCount = remember(foundResultsForQuestion) {
        foundResultsForQuestion.count { it.status == AiImportResultEntity.STATUS_PENDING }
    }
    val highConfidenceCount = remember(foundResultsForQuestion) {
        foundResultsForQuestion.count {
            it.status == AiImportResultEntity.STATUS_PENDING &&
                !it.needsCheck &&
                it.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true)
        }
    }

    val paperRowsOrdered = remember(papers, foundByPaperId, errorByPaperId) {
        val attentionPapers = mutableListOf<AiImportPaperEntity>()
        val foundPapers = mutableListOf<AiImportPaperEntity>()
        val otherPapers = mutableListOf<AiImportPaperEntity>()
        for (paper in papers) {
            val foundList = foundByPaperId[paper.id].orEmpty()
            val hasForeignHeadingWarning = foundList.any {
                it.checkMessage?.startsWith("Contains Question ") == true
            }
            val isTerminalProcessed = paper.status == AiImportPaperEntity.STATUS_DONE ||
                paper.status == AiImportPaperEntity.STATUS_NEEDS_CHECK ||
                paper.status == AiImportPaperEntity.STATUS_NOTHING_FOUND
            val missingAfterProcess = isTerminalProcessed && foundList.isEmpty()
            val needsAttention = paper.status == AiImportPaperEntity.STATUS_FAILED ||
                errorByPaperId.containsKey(paper.id) ||
                hasForeignHeadingWarning ||
                missingAfterProcess
            when {
                needsAttention -> attentionPapers.add(paper)
                foundList.isNotEmpty() -> foundPapers.add(paper)
                else -> otherPapers.add(paper)
            }
        }
        attentionPapers + foundPapers + otherPapers
    }

    val hasAnyAttention = paperRowsOrdered.any { paper ->
        val foundList = foundByPaperId[paper.id].orEmpty()
        val hasForeignHeadingWarning = foundList.any {
            it.checkMessage?.startsWith("Contains Question ") == true
        }
        paper.status == AiImportPaperEntity.STATUS_FAILED ||
            errorByPaperId.containsKey(paper.id) ||
            hasForeignHeadingWarning ||
            ((paper.status == AiImportPaperEntity.STATUS_DONE ||
                paper.status == AiImportPaperEntity.STATUS_NEEDS_CHECK ||
                paper.status == AiImportPaperEntity.STATUS_NOTHING_FOUND) &&
                foundList.isEmpty())
    }
    val allFoundClean = foundPaperCount == totalPapers && !hasAnyAttention

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isActiveQuestion) Modifier.testTag("ai_question_detail_card") else Modifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = questionLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (allFoundClean) LightSuccess else LightAmber
                ) {
                    Text(
                        text = "$foundPaperCount of $totalPapers found",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (allFoundClean) SuccessGreen else OnAmberText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (pendingFoundCount > 0) {
                val reviewText = "Review $pendingFoundCount ${if (pendingFoundCount == 1) "result" else "results"}"
                Button(
                    onClick = onReviewQuestion,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .then(if (isActiveQuestion) Modifier.testTag("ai_question_review_button") else Modifier)
                ) {
                    Text(
                        text = reviewText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (highConfidenceCount > 0) {
                OutlinedButton(
                    onClick = onAcceptAllHighConfidence,
                    enabled = !isBulkAcceptBusy,
                    border = BorderStroke(1.25.dp, DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .then(if (isActiveQuestion) Modifier.testTag("ai_question_accept_high_button") else Modifier)
                ) {
                    Text(
                        text = "Accept all high confidence ($highConfidenceCount)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = DeepTeal
                    )
                }
            }

            if (paperRowsOrdered.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                paperRowsOrdered.forEachIndexed { idx, paper ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                    val foundList = foundByPaperId[paper.id].orEmpty()
                    val errorRes = errorByPaperId[paper.id]
                    val foreignWarning = foundList.firstOrNull {
                        it.checkMessage?.startsWith("Contains Question ") == true
                    }
                    val isTerminalProcessed = paper.status == AiImportPaperEntity.STATUS_DONE ||
                        paper.status == AiImportPaperEntity.STATUS_NEEDS_CHECK ||
                        paper.status == AiImportPaperEntity.STATUS_NOTHING_FOUND
                    val isNeedsAttention = paper.status == AiImportPaperEntity.STATUS_FAILED ||
                        errorRes != null ||
                        foreignWarning != null ||
                        (isTerminalProcessed && foundList.isEmpty())

                    if (isNeedsAttention) {
                        val reason = foreignWarning?.checkMessage
                            ?: formatNeedsAttentionReason(paper, questionLabel)
                        NeedsAttentionPaperRow(
                            paper = paper,
                            reason = reason,
                            showTagIds = isActiveQuestion,
                            onOpenPages = { onOpenFailedPaperPages(paper) },
                            onRetryPaper = { onRetryPaper(paper.id) }
                        )
                    } else if (foundList.isNotEmpty()) {
                        val primaryResult = foundList.first()
                        val pageRangeText = if (primaryResult.qFromPage == primaryResult.qToPage) {
                            "Found p.${primaryResult.qFromPage}"
                        } else {
                            "Found p.${primaryResult.qFromPage}-${primaryResult.qToPage}"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .then(
                                    if (isActiveQuestion) {
                                        Modifier.testTag("ai_question_paper_row_${paper.id}")
                                    } else {
                                        Modifier
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(20.dp)
                            )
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
                                color = LightSuccess
                            ) {
                                Text(
                                    text = pageRangeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SuccessGreen,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    } else {
                        val statusBadge = when (paper.status) {
                            AiImportPaperEntity.STATUS_READING -> "Reading" to LightTeal
                            AiImportPaperEntity.STATUS_ASKING_GEMINI -> "Asking Gemini" to LightTeal
                            else -> "Waiting" to MaterialTheme.colorScheme.surfaceVariant
                        }
                        val statusFg = if (paper.status == AiImportPaperEntity.STATUS_READING ||
                            paper.status == AiImportPaperEntity.STATUS_ASKING_GEMINI
                        ) {
                            DeepTeal
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (paper.status == AiImportPaperEntity.STATUS_READING ||
                                paper.status == AiImportPaperEntity.STATUS_ASKING_GEMINI
                            ) {
                                CircularProgressIndicator(
                                    color = DeepTeal,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = AppIcons.UncheckedCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(20.dp)
                                )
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
                                color = statusBadge.second
                            ) {
                                Text(
                                    text = statusBadge.first,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedsAttentionPaperRow(
    paper: AiImportPaperEntity,
    reason: String,
    showTagIds: Boolean,
    onOpenPages: () -> Unit,
    onRetryPaper: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(if (showTagIds) Modifier.testTag("ai_paper_row_${paper.id}") else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = "Needs attention",
                tint = WarmAmber,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                        color = LightAmber
                    ) {
                        Text(
                            text = "Needs attention",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnAmberText,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnAmberText
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onOpenPages,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .then(if (showTagIds) Modifier.testTag("ai_paper_open_pages_${paper.id}") else Modifier)
            ) {
                Text("Open pages", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onRetryPaper,
                border = BorderStroke(1.25.dp, DeepTeal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .then(if (showTagIds) Modifier.testTag("ai_paper_retry_${paper.id}") else Modifier)
            ) {
                Text("Retry", color = DeepTeal, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AiJobCard(
    job: AiImportJobEntity,
    topic: TopicEntity?,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>,
    foundPendingResultCount: Int,
    totalResultCount: Int,
    needsAttentionPaperCount: Int,
    isMultiQuestionJob: Boolean,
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
    val hasNeedsAttention = needsAttentionPaperCount > 0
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
        hasNeedsAttention -> {
            val attentionPart = if (needsAttentionPaperCount == 1) {
                "1 paper needs you"
            } else {
                "$needsAttentionPaperCount papers need you"
            }
            if (foundPendingResultCount > 0) {
                val resWord = if (foundPendingResultCount == 1) "result" else "results"
                "$foundPendingResultCount $resWord to review. $attentionPart"
            } else {
                attentionPart
            }
        }
        job.status == AiImportJobEntity.STATUS_COMPLETED -> {
            when {
                foundPendingResultCount > 0 ->
                    "$foundPendingResultCount ${if (foundPendingResultCount == 1) "result" else "results"} to review"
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
        job.status == AiImportJobEntity.STATUS_QUEUED -> Triple("Queued", QueuedPillBg, QueuedPillFg)
        isPausedStatus -> Triple("Paused", LightAmber, OnAmberText)
        job.status == AiImportJobEntity.STATUS_CANCELLED ->
            Triple("Cancelled", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        job.status == AiImportJobEntity.STATUS_FAILED -> Triple("Failed", LightDanger, DangerRed)
        hasNeedsAttention -> Triple("Needs attention", LightAmber, OnAmberText)
        job.status == AiImportJobEntity.STATUS_COMPLETED -> Triple("Done", LightSuccess, SuccessGreen)
        else -> Triple("Queued", QueuedPillBg, QueuedPillFg)
    }

    val statusColor = when {
        job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY -> DangerRed
        hasNeedsAttention -> DangerRed
        isPausedStatus -> Color(0xFF9A5B00)
        job.status == AiImportJobEntity.STATUS_RUNNING -> DeepTeal
        foundPendingResultCount > 0 -> SuccessGreen
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val progressFraction = when {
        job.status == AiImportJobEntity.STATUS_COMPLETED -> 1f
        else -> (finishedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
    }

    val progressBarColor = when {
        isPausedStatus || hasNeedsAttention || job.status == AiImportJobEntity.STATUS_FAILED -> WarmAmber
        job.status == AiImportJobEntity.STATUS_COMPLETED -> SuccessGreen
        else -> DeepTeal
    }

    val topicColor = topic?.let { Color(it.color) } ?: DeepTeal
    val topicName = topic?.name ?: "Topic"
    var menuExpanded by remember(job.id) { mutableStateOf(false) }

    val cardModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .then(
            if (!isMultiQuestionJob) {
                Modifier.clickable { onToggleExpand() }
            } else {
                Modifier
            }
        )
        .testTag("ai_job_card_${job.id}")

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY) 1.5.dp else 1.dp,
            color = if (job.status == AiImportJobEntity.STATUS_FAILED || job.status == AiImportJobEntity.STATUS_PAUSED_KEY) {
                DangerRed.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = cardModifier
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

            // Status summary line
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

            val flaggedFullPaperCount = remember(papers) { papers.count { it.saveAsFullPaper } }
            val pendingFullPaperSaveCount = remember(papers) {
                papers.count {
                    it.saveAsFullPaper && (
                        it.fullPaperSaveStatus == null ||
                            it.fullPaperSaveStatus == AiImportPaperEntity.SAVE_STATUS_PENDING
                        )
                }
            }
            val savedFullPaperCount = remember(papers, job.savedFullPapersCount) {
                maxOf(
                    job.savedFullPapersCount,
                    papers.count { it.fullPaperSaveStatus == AiImportPaperEntity.SAVE_STATUS_SAVED }
                )
            }
            val skippedFullPaperCount = remember(papers, job.skippedFullPapersCount) {
                maxOf(
                    job.skippedFullPapersCount,
                    papers.count { it.fullPaperSaveStatus == AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS }
                )
            }
            val failedFullPaperCount = remember(papers) {
                papers.count { it.fullPaperSaveStatus == AiImportPaperEntity.SAVE_STATUS_FAILED }
            }
            val fullPaperSummaryText = when {
                flaggedFullPaperCount == 0 && savedFullPaperCount == 0 && skippedFullPaperCount == 0 -> null
                pendingFullPaperSaveCount > 0 && job.status != AiImportJobEntity.STATUS_CANCELLED -> "Saving papers..."
                savedFullPaperCount > 0 && skippedFullPaperCount > 0 ->
                    "$savedFullPaperCount ${if (savedFullPaperCount == 1) "paper" else "papers"} saved · Already in Papers"
                savedFullPaperCount > 0 ->
                    "$savedFullPaperCount ${if (savedFullPaperCount == 1) "paper" else "papers"} saved"
                skippedFullPaperCount > 0 -> "Already in Papers"
                failedFullPaperCount > 0 -> "Couldn't save paper"
                else -> null
            }
            if (fullPaperSummaryText != null) {
                val summaryBg = when {
                    savedFullPaperCount > 0 && pendingFullPaperSaveCount == 0 -> LightSuccess
                    skippedFullPaperCount > 0 -> LightAmber
                    failedFullPaperCount > 0 -> LightDanger
                    else -> LightTeal
                }
                val summaryFg = when {
                    savedFullPaperCount > 0 && pendingFullPaperSaveCount == 0 -> SuccessGreen
                    skippedFullPaperCount > 0 -> OnAmberText
                    failedFullPaperCount > 0 -> DangerRed
                    else -> DeepTeal
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = summaryBg,
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag("ai_job_full_papers_summary_${job.id}")
                ) {
                    Text(
                        text = fullPaperSummaryText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = summaryFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Progress bar
            LinearProgressIndicator(
                progress = { progressFraction },
                color = progressBarColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            // Per-paper breakdown for Topic / Single-Question jobs (multi-question jobs show per-paper rows inside Question card)
            if (!isMultiQuestionJob) {
                AnimatedVisibility(visible = isExpanded && papers.isNotEmpty()) {
                    val attentionPapers = papers.filter { paper ->
                        paper.status == AiImportPaperEntity.STATUS_FAILED ||
                            results.any { it.paperItemId == paper.id && it.hasPageError }
                    }
                    val otherActiveAndFinished = papers.filter { paper ->
                        paper.status != AiImportPaperEntity.STATUS_WAITING && !attentionPapers.contains(paper)
                    }
                    val orderedVisible = attentionPapers + otherActiveAndFinished
                    val waitingPapers = papers.filter {
                        it.status == AiImportPaperEntity.STATUS_WAITING && !attentionPapers.contains(it)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

                        orderedVisible.forEach { paper ->
                            val paperHasErrorResult = results.any { it.paperItemId == paper.id && it.hasPageError }
                            if (paper.status == AiImportPaperEntity.STATUS_FAILED || paperHasErrorResult) {
                                NeedsAttentionPaperRow(
                                    paper = paper,
                                    reason = formatNeedsAttentionReason(paper),
                                    showTagIds = true,
                                    onOpenPages = { onOpenFailedPaperPages(paper) },
                                    onRetryPaper = { onRetryPaper(paper.id) }
                                )
                            } else {
                                AiJobPaperRow(paper = paper)
                            }
                        }

                        if (waitingPapers.size == 1) {
                            AiJobPaperRow(paper = waitingPapers.single())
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

                if (foundPendingResultCount > 0) {
                    val reviewText = "Review $foundPendingResultCount ${if (foundPendingResultCount == 1) "result" else "results"}"
                    Button(
                        onClick = onReviewResults,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("ai_job_review_${job.id}")
                    ) {
                        Text(
                            text = reviewText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                                .height(52.dp)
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
                                .height(52.dp)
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
                                .height(52.dp)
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
                                .height(52.dp)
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
                                .height(52.dp)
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
                                .height(52.dp)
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
    paper: AiImportPaperEntity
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
            if (!paper.notes.isNullOrBlank()) {
                Text(
                    text = paper.notes,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (paper.fullPaperSaveStatus) {
                AiImportPaperEntity.SAVE_STATUS_SAVED -> {
                    Text(
                        text = "Saved in Papers",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = SuccessGreen,
                        modifier = Modifier.testTag("ai_paper_saved_status_${paper.id}")
                    )
                }
                AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS -> {
                    Text(
                        text = "Already in Papers",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = OnAmberText,
                        modifier = Modifier.testTag("ai_paper_saved_status_${paper.id}")
                    )
                }
                AiImportPaperEntity.SAVE_STATUS_FAILED -> {
                    Text(
                        text = "Couldn't save paper",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DangerRed,
                        modifier = Modifier.testTag("ai_paper_saved_status_${paper.id}")
                    )
                }
            }
        }
    }
}

/** "Save all" button plus a dialog to pick the topic each question is saved to. */
@Composable
private fun SaveAllButton(
    results: List<AiImportResultEntity>,
    topics: List<TopicEntity>,
    enabled: Boolean,
    onSaveAll: (Map<String, Long>, Boolean) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var joinSameTopic by remember { mutableStateOf(false) }
    val chosen = remember { mutableStateMapOf<String, Long>() }
    val byLabel = results.groupBy { it.questionLabel }.toSortedMap()

    Button(
        onClick = { showDialog = true },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("ai_jobs_save_all")
    ) {
        Text("Save all (${results.size})", fontWeight = FontWeight.Bold)
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Save each question to") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(
                            "Includes results marked \"Check cut\".",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { joinSameTopic = !joinSameTopic },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = joinSameTopic, onCheckedChange = { joinSameTopic = it })
                            Text("Join questions with the same topic into one card")
                        }
                    }
                    byLabel.forEach { (label, items) ->
                        item(key = label) {
                            var expanded by remember { mutableStateOf(false) }
                            val topicId = chosen[label] ?: items.first().topicId
                            val topicName = topics.firstOrNull { it.id == topicId }?.name ?: "Choose topic"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("$label (${items.size})", modifier = Modifier.weight(1f))
                                Box {
                                    OutlinedButton(onClick = { expanded = true }) { Text(topicName) }
                                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                        topics.forEach { topic ->
                                            DropdownMenuItem(
                                                text = { Text(topic.name) },
                                                onClick = {
                                                    chosen[label] = topic.id
                                                    expanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        onSaveAll(
                            byLabel.mapValues { (label, items) -> chosen[label] ?: items.first().topicId },
                            joinSameTopic
                        )
                    }
                ) { Text("Save all") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }
}

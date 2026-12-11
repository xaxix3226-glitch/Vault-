package com.example.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.VisibleForTesting
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.CompressionQuality
import com.example.data.util.CropFragment
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.PageStitcher
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

data class StagedPaperDraftInput(
    val questionDoc: StagedAiDocument,
    val memoDoc: StagedAiDocument? = null
)

data class AiAcceptProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val currentLabel: String = ""
)

sealed interface AcceptAiResultOutcome {
    data class Saved(val questionId: Long) : AcceptAiResultOutcome
    data class NeedsCheckBlocked(val message: String) : AcceptAiResultOutcome
    data class DuplicateDetected(val existingQuestion: QuestionEntity) : AcceptAiResultOutcome
    data class Failed(val message: String) : AcceptAiResultOutcome
}

data class BulkAcceptReport(
    val acceptedCount: Int,
    val skippedDuplicateCount: Int,
    val skippedNeedsCheckCount: Int,
    val failedCount: Int
)

data class NetworkAllowanceCheck(
    val allowed: Boolean,
    val reason: String? = null
)

class AiImportRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val vaultRepository: StudyVaultRepository
) {
    private val aiImportDao = database.aiImportDao()
    private val queueMutex = Mutex()

    @Volatile
    private var geminiClientOverride: GeminiClient? = null

    @VisibleForTesting
    fun setGeminiClientForTesting(client: GeminiClient?) {
        geminiClientOverride = client
    }

    fun getGeminiClient(): GeminiClient {
        return geminiClientOverride ?: GeminiClient()
    }

    private val readingDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AiBackgroundReader").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    suspend fun readPaperDocs(
        paper: AiImportPaperEntity
    ): Pair<ExtractedPaperDocument, ExtractedPaperDocument?> = withContext(readingDispatcher) {
        val questionFiles = paper.getQuestionPaths().map { File(it) }
        val memoFiles = paper.getMemoPaths().map { File(it) }

        val qDoc = AiPdfCutLocator.readOrLoadCachedDocument(
            context = context,
            dao = aiImportDao,
            files = questionFiles,
            isPdf = paper.questionIsPdf
        )
        val mDoc = if (memoFiles.isNotEmpty() && paper.memoPageCount > 0) {
            AiPdfCutLocator.readOrLoadCachedDocument(
                context = context,
                dao = aiImportDao,
                files = memoFiles,
                isPdf = paper.memoIsPdf
            )
        } else {
            null
        }
        qDoc to mDoc
    }

    // ---------------- Queries ----------------
    fun getJobsForSubject(subjectId: Long): Flow<List<AiImportJobEntity>> =
        aiImportDao.getJobsForSubject(subjectId)

    fun getRunnableJobCount(): Flow<Int> =
        aiImportDao.getRunnableJobCount()

    suspend fun hasRunnableJobsSync(): Boolean =
        aiImportDao.getRunnableJobsSync().isNotEmpty()

    fun getJobById(jobId: Long): Flow<AiImportJobEntity?> =
        aiImportDao.getJobById(jobId)

    fun getPapersForSubject(subjectId: Long): Flow<List<AiImportPaperEntity>> =
        aiImportDao.getPapersForSubject(subjectId)

    fun getPapersForJob(jobId: Long): Flow<List<AiImportPaperEntity>> =
        aiImportDao.getPapersForJob(jobId)

    fun getPendingResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiImportDao.getPendingResultsForSubject(subjectId)

    fun getPendingResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>> =
        aiImportDao.getPendingResultsForJob(jobId)

    fun getDismissedResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiImportDao.getDismissedResultsForSubject(subjectId)

    fun getDismissedResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>> =
        aiImportDao.getDismissedResultsForJob(jobId)

    fun getAllResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>> =
        aiImportDao.getAllResultsForSubject(subjectId)

    fun getPendingResultCountForSubject(subjectId: Long): Flow<Int> =
        aiImportDao.getPendingResultCountForSubject(subjectId)

    suspend fun getPaperByIdSync(paperId: Long): AiImportPaperEntity? =
        aiImportDao.getPaperByIdSync(paperId)

    suspend fun getResultByIdSync(resultId: Long): AiImportResultEntity? =
        aiImportDao.getResultByIdSync(resultId)

    suspend fun markResultAcceptedFromManualReview(resultId: Long, savedQuestionId: Long) =
        withContext(Dispatchers.IO) {
            val result = aiImportDao.getResultByIdSync(resultId) ?: return@withContext
            aiImportDao.markResultAccepted(resultId, savedQuestionId)
        }

    // ---------------- Job Creation & Queue Actions ----------------
    suspend fun createAndStartJob(
        subjectId: Long,
        topicId: Long,
        promptText: String,
        draftPapers: List<StagedPaperDraftInput>,
        enqueueWorker: Boolean = true
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            if (promptText.isBlank()) {
                throw IllegalArgumentException("Enter what you want Gemini to find.")
            }
            if (draftPapers.isEmpty()) {
                throw IllegalArgumentException("Add at least one question paper.")
            }
            if (draftPapers.size > 50) {
                throw IllegalArgumentException("You can queue up to 50 papers per batch.")
            }
            if (!AiKeyStoreManager.hasApiKey(context)) {
                throw IllegalStateException("Add your Gemini key in Settings > AI import first.")
            }

            val modelId = AiKeyStoreManager.getSelectedModelId(context)
                .ifBlank { "gemini-2.5-flash" }

            val createdJobId = database.withTransaction {
                val jobId = aiImportDao.insertJob(
                    AiImportJobEntity(
                        subjectId = subjectId,
                        topicId = topicId,
                        promptText = promptText,
                        modelId = modelId,
                        status = AiImportJobEntity.STATUS_QUEUED,
                        statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                        totalPapers = draftPapers.size,
                        completedPapers = 0
                    )
                )
                val paperEntities = draftPapers.mapIndexed { idx, pair ->
                    val movedQPaths = AiImportStorageManager.moveStagedPathsIntoJobDir(
                        context = context,
                        jobId = jobId,
                        sourcePaths = pair.questionDoc.filePaths
                    )
                    val movedMemoPaths = pair.memoDoc?.let { memo ->
                        AiImportStorageManager.moveStagedPathsIntoJobDir(
                            context = context,
                            jobId = jobId,
                            sourcePaths = memo.filePaths
                        )
                    }.orEmpty()

                    AiImportPaperEntity(
                        jobId = jobId,
                        sortOrder = idx,
                        displayName = pair.questionDoc.displayName,
                        questionPathsJson = AiImportPaperEntity.encodePaths(movedQPaths),
                        questionIsPdf = pair.questionDoc.isPdf,
                        questionPageCount = pair.questionDoc.pageCount,
                        memoPathsJson = if (movedMemoPaths.isNotEmpty()) {
                            AiImportPaperEntity.encodePaths(movedMemoPaths)
                        } else {
                            null
                        },
                        memoDisplayName = pair.memoDoc?.displayName,
                        memoIsPdf = pair.memoDoc?.isPdf ?: false,
                        memoPageCount = pair.memoDoc?.pageCount ?: 0,
                        status = AiImportPaperEntity.STATUS_WAITING
                    )
                }
                aiImportDao.insertPapers(paperEntities)
                jobId
            }

            if (enqueueWorker) {
                AiImportQueueManager.enqueueProcessing(context)
            }
            createdJobId
        }
    }

    suspend fun pauseJob(jobId: Long) = withContext(Dispatchers.IO) {
        val job = aiImportDao.getJobByIdSync(jobId) ?: return@withContext
        if (job.isCancelled || job.deletedAt != null) return@withContext
        when (job.status) {
            AiImportJobEntity.STATUS_RUNNING -> {
                aiImportDao.setJobPauseRequested(jobId, true)
            }
            AiImportJobEntity.STATUS_QUEUED,
            AiImportJobEntity.STATUS_PAUSED_NETWORK -> {
                aiImportDao.updateJobStatusFull(
                    jobId = jobId,
                    status = AiImportJobEntity.STATUS_PAUSED_USER,
                    statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                    pausedUntilEpochMs = null
                )
            }
        }
    }

    suspend fun cancelJob(jobId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.cancelJob(jobId)
    }

    suspend fun clearJobToTrash(jobId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.softDeleteJobById(jobId, System.currentTimeMillis())
    }

    suspend fun resumeJob(jobId: Long, enqueueWorker: Boolean = true) = withContext(Dispatchers.IO) {
        val job = aiImportDao.getJobByIdSync(jobId) ?: return@withContext
        if (job.isCancelled || job.deletedAt != null) return@withContext
        aiImportDao.resetInFlightReadingPapers(jobId)
        aiImportDao.updateJobStatusFull(
            jobId = jobId,
            status = AiImportJobEntity.STATUS_QUEUED,
            statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
            pausedUntilEpochMs = null
        )
        if (enqueueWorker) {
            AiImportQueueManager.enqueueProcessing(context)
        }
    }

    suspend fun resumeAllKeyPausedJobs(enqueueWorker: Boolean = true) = withContext(Dispatchers.IO) {
        val keyPaused = aiImportDao.getKeyPausedJobsSync()
        if (keyPaused.isEmpty()) return@withContext
        keyPaused.forEach { job ->
            aiImportDao.resetInFlightReadingPapers(job.id)
            aiImportDao.updateJobStatusFull(
                jobId = job.id,
                status = AiImportJobEntity.STATUS_QUEUED,
                statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                pausedUntilEpochMs = null
            )
        }
        if (enqueueWorker) {
            AiImportQueueManager.enqueueProcessing(context)
        }
    }

    suspend fun tryDailyLimitJobsNow(enqueueWorker: Boolean = true) = withContext(Dispatchers.IO) {
        val dailyPaused = aiImportDao.getDailyPausedJobsSync()
        if (dailyPaused.isEmpty()) return@withContext
        dailyPaused.forEach { job ->
            aiImportDao.resetInFlightReadingPapers(job.id)
            aiImportDao.updateJobStatusFull(
                jobId = job.id,
                status = AiImportJobEntity.STATUS_QUEUED,
                statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                pausedUntilEpochMs = null
            )
        }
        if (enqueueWorker) {
            AiImportQueueManager.enqueueImmediateTryNow(context)
        }
    }

    suspend fun resumeExpiredDailyLimitJobs(nowEpochMs: Long = System.currentTimeMillis()): Int =
        withContext(Dispatchers.IO) {
            val dailyPaused = aiImportDao.getDailyPausedJobsSync()
            var count = 0
            dailyPaused.forEach { job ->
                val until = job.pausedUntilEpochMs
                if (until == null || until <= nowEpochMs) {
                    aiImportDao.resetInFlightReadingPapers(job.id)
                    aiImportDao.updateJobStatusFull(
                        jobId = job.id,
                        status = AiImportJobEntity.STATUS_QUEUED,
                        statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                        pausedUntilEpochMs = null
                    )
                    count++
                }
            }
            count
        }

    suspend fun retryFailedPaper(paperId: Long, enqueueWorker: Boolean = true) = withContext(Dispatchers.IO) {
        val paper = aiImportDao.getPaperByIdSync(paperId) ?: return@withContext
        aiImportDao.resetPaperForRetry(paperId)
        aiImportDao.updateJobStatusFull(
            jobId = paper.jobId,
            status = AiImportJobEntity.STATUS_QUEUED,
            statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
            pausedUntilEpochMs = null
        )
        if (enqueueWorker) {
            AiImportQueueManager.enqueueProcessing(context)
        }
    }

    /**
     * Reading on the phone uses zero Gemini quota and continues even while jobs are
     * paused for the daily Gemini limit.
     */
    suspend fun processLocalReadingForPausedJobs() = withContext(Dispatchers.IO) {
        val jobs = aiImportDao.getDailyPausedJobsSync() + aiImportDao.getRunnableJobsSync()
        for (job in jobs.distinctBy { it.id }) {
            if (job.isCancelled || job.deletedAt != null) continue
            val papers = aiImportDao.getPapersForJobSync(job.id)
            for (paper in papers) {
                if (paper.status != AiImportPaperEntity.STATUS_WAITING) continue
                val questionFiles = paper.getQuestionPaths().map { File(it) }
                AiPdfCutLocator.readOrLoadCachedDocument(
                    context = context,
                    dao = aiImportDao,
                    files = questionFiles,
                    isPdf = paper.questionIsPdf
                )
                val memoFiles = paper.getMemoPaths().map { File(it) }
                if (memoFiles.isNotEmpty() && paper.memoPageCount > 0) {
                    AiPdfCutLocator.readOrLoadCachedDocument(
                        context = context,
                        dao = aiImportDao,
                        files = memoFiles,
                        isPdf = paper.memoIsPdf
                    )
                }
            }
        }
    }

    // ---------------- Queue Execution Engine (Used by WorkManager & Tests) ----------------
    suspend fun processNextPendingJobs(
        networkChecker: () -> NetworkAllowanceCheck = { checkCurrentNetworkAllowance() },
        sleepFn: suspend (Long) -> Unit = { ms -> delay(ms) },
        nowProvider: () -> Long = { System.currentTimeMillis() },
        localTimeZone: TimeZone = TimeZone.getDefault(),
        onReadProgress: suspend (currentPaperIndex: Int, totalPapers: Int, statusText: String) -> Unit = { _, _, _ -> },
        onProgress: suspend (currentPaperIndex: Int, totalPapers: Int, paperName: String) -> Unit = { _, _, _ -> }
    ): JobQueueExecutionOutcome = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val client = getGeminiClient()
            val apiKey = AiKeyStoreManager.getApiKey(context)
            resumeExpiredDailyLimitJobs(nowProvider())

        while (true) {
            val nextJob = aiImportDao.getRunnableJobsSync().firstOrNull() ?: break
            var job = aiImportDao.getJobByIdSync(nextJob.id) ?: continue
            if (job.isCancelled || job.deletedAt != null) continue
            if (job.pauseRequested) {
                aiImportDao.updateJobStatusFull(
                    jobId = job.id,
                    status = AiImportJobEntity.STATUS_PAUSED_USER,
                    statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                    pausedUntilEpochMs = null
                )
                continue
            }

            aiImportDao.resetInFlightReadingPapers(job.id)

            val papers = aiImportDao.getPapersForJobSync(job.id)
            val total = papers.size.coerceAtLeast(job.totalPapers)
            var currentModel = job.modelId.ifBlank {
                AiKeyStoreManager.getSelectedModelId(context).ifBlank { "gemini-2.5-flash" }
            }

            // Check network allowance: if offline, read waiting papers locally on device
            // and save lines in Room, then pause with STATUS_PAUSED_NETWORK.
            val initialNetCheck = networkChecker()
            if (!initialNetCheck.allowed) {
                for ((index, paper) in papers.withIndex()) {
                    if (paper.status != AiImportPaperEntity.STATUS_WAITING) continue
                    val readMsg = "Reading on your phone, paper ${index + 1} of $total"
                    aiImportDao.updateJobStatus(
                        jobId = job.id,
                        status = AiImportJobEntity.STATUS_RUNNING,
                        statusMessage = readMsg
                    )
                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_READING, null, null)
                    onReadProgress(index + 1, total, readMsg)

                    readPaperDocs(paper)
                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                }

                aiImportDao.updateJobStatusFull(
                    jobId = job.id,
                    status = AiImportJobEntity.STATUS_PAUSED_NETWORK,
                    statusMessage = initialNetCheck.reason ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET,
                    pausedUntilEpochMs = null
                )
                return@withLock JobQueueExecutionOutcome.RetryWhenNetworkAvailable
            }

            if (apiKey.isEmpty()) {
                aiImportDao.getRunnableJobsSync().forEach { activeJob ->
                    aiImportDao.updateJobStatusFull(
                        jobId = activeJob.id,
                        status = AiImportJobEntity.STATUS_PAUSED_KEY,
                        statusMessage = AiImportJobEntity.MESSAGE_CHECK_KEY,
                        pausedUntilEpochMs = null
                    )
                }
                return@withLock JobQueueExecutionOutcome.Done
            }

            // Read-ahead pipeline on single background thread (readingDispatcher):
            // While one paper waits for Gemini, phone reads ahead the next 2 papers so Gemini never waits.
            val readAheadJobs = HashMap<Long, Deferred<Pair<ExtractedPaperDocument, ExtractedPaperDocument?>>>()
            var stoppedJobEarly = false

            val earlyOutcome: JobQueueExecutionOutcome? = try {
                supervisorScope<JobQueueExecutionOutcome?> {
                    fun schedulePaperRead(
                        targetPaper: AiImportPaperEntity
                    ): Deferred<Pair<ExtractedPaperDocument, ExtractedPaperDocument?>> {
                        return readAheadJobs.getOrPut(targetPaper.id) {
                            async(readingDispatcher) {
                                readPaperDocs(targetPaper)
                            }
                        }
                    }

                    for ((index, paper) in papers.withIndex()) {
                        job = aiImportDao.getJobByIdSync(job.id) ?: run {
                            stoppedJobEarly = true
                            break
                        }
                        if (job.isCancelled || job.deletedAt != null || job.status == AiImportJobEntity.STATUS_CANCELLED) {
                            stoppedJobEarly = true
                            break
                        }
                        if (job.pauseRequested) {
                            aiImportDao.updateJobStatusFull(
                                jobId = job.id,
                                status = AiImportJobEntity.STATUS_PAUSED_USER,
                                statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                                pausedUntilEpochMs = null
                            )
                            stoppedJobEarly = true
                            break
                        }
                        if (paper.status != AiImportPaperEntity.STATUS_WAITING) {
                            continue
                        }

                        val netCheck = networkChecker()
                        if (!netCheck.allowed) {
                            aiImportDao.updateJobStatusFull(
                                jobId = job.id,
                                status = AiImportJobEntity.STATUS_PAUSED_NETWORK,
                                statusMessage = netCheck.reason ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET,
                                pausedUntilEpochMs = null
                            )
                            return@supervisorScope JobQueueExecutionOutcome.RetryWhenNetworkAvailable
                        }

                        // Pre-read ahead the next 2 waiting papers on single background thread!
                        val upcomingWaiting = papers.drop(index + 1).filter { it.status == AiImportPaperEntity.STATUS_WAITING }
                        upcomingWaiting.take(2).forEach { schedulePaperRead(it) }

                        // Current paper: ensure scheduled & get extracted docs
                        val readMsg = "Reading on your phone, paper ${index + 1} of $total"
                        val deferred = schedulePaperRead(paper)
                        if (!deferred.isCompleted) {
                            aiImportDao.updateJobStatus(
                                jobId = job.id,
                                status = AiImportJobEntity.STATUS_RUNNING,
                                statusMessage = readMsg
                            )
                            aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_READING, null, null)
                            onReadProgress(index + 1, total, readMsg)
                        }

                        val readOutcome = runCatching { deferred.await() }
                        if (readOutcome.isFailure) {
                            val err = readOutcome.exceptionOrNull()
                            if (err is CancellationException) throw err
                            aiImportDao.updatePaperStatusWithFound(
                                paperId = paper.id,
                                status = AiImportPaperEntity.STATUS_FAILED,
                                errorMessage = err?.localizedMessage ?: "Could not read this paper on your phone.",
                                notes = null,
                                foundCount = 0
                            )
                            aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                            continue
                        }
                        val (qDoc, mDoc) = readOutcome.getOrThrow()

                // Fallback whole pages check: if PDFBox or OCR failed to start and extracted 0 lines
                if (qDoc.fallbackWholePagesOnly && qDoc.lineById.isEmpty()) {
                    handleWholePagesFallback(job, paper, qDoc, mDoc)
                    val doneCount = countTerminalPapers(job.id)
                    aiImportDao.updateJobCompletedPapers(job.id, doneCount)
                    continue
                }

                onProgress(index + 1, total, paper.displayName)
                aiImportDao.updateJobStatus(
                    jobId = job.id,
                    status = AiImportJobEntity.STATUS_RUNNING,
                    statusMessage = "Asking Gemini, paper ${index + 1} of $total"
                )
                aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_ASKING_GEMINI, null, null)

                val numberedPaperText = AiPdfCutLocator.formatPromptText(qDoc, mDoc)

                var retryCount = 0
                val maxRetries = 2
                var invalidJsonRetryCount = 0
                var modelFallbackAttempted = false
                var finishedPaper = false

                while (!finishedPaper) {
                    job = aiImportDao.getJobByIdSync(job.id) ?: run {
                        stoppedJobEarly = true
                        break
                    }
                    if (job.isCancelled || job.deletedAt != null || job.status == AiImportJobEntity.STATUS_CANCELLED) {
                        aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                        stoppedJobEarly = true
                        break
                    }
                    if (job.pauseRequested) {
                        aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                        aiImportDao.updateJobStatusFull(
                            jobId = job.id,
                            status = AiImportJobEntity.STATUS_PAUSED_USER,
                            statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                            pausedUntilEpochMs = null
                        )
                        stoppedJobEarly = true
                        break
                    }

                    val allowThinking = !AiKeyStoreManager.isThinkingUnsupportedForModel(context, currentModel)
                    val response = client.analyzePaperText(
                        apiKey = apiKey,
                        modelId = currentModel,
                        userRequest = job.promptText,
                        numberedPaperText = numberedPaperText,
                        allowThinkingConfig = allowThinking,
                        onThinkingConfigUnsupported = { unsupportedModel ->
                            AiKeyStoreManager.markThinkingUnsupportedForModel(context, unsupportedModel)
                        }
                    )

                    when (response) {
                        is GeminiAnalyzeResult.Success -> {
                            handleSuccessfulPaperResponse(
                                job = job,
                                paper = paper,
                                locate = response.response,
                                qDoc = qDoc,
                                mDoc = mDoc
                            )
                            val doneCount = countTerminalPapers(job.id)
                            aiImportDao.updateJobCompletedPapers(job.id, doneCount)
                            finishedPaper = true
                        }

                        is GeminiAnalyzeResult.InvalidJson -> {
                            if (invalidJsonRetryCount < 1) {
                                invalidJsonRetryCount++
                                continue
                            } else {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_FAILED,
                                    errorMessage = response.reason,
                                    notes = null,
                                    foundCount = 0
                                )
                                aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                finishedPaper = true
                            }
                        }

                        is GeminiAnalyzeResult.PaperTooLong -> {
                            aiImportDao.updatePaperStatusWithFound(
                                paperId = paper.id,
                                status = AiImportPaperEntity.STATUS_FAILED,
                                errorMessage = response.reason,
                                notes = null,
                                foundCount = 0
                            )
                            aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                            finishedPaper = true
                        }

                        is GeminiAnalyzeResult.ModelUnavailable -> {
                            if (!modelFallbackAttempted) {
                                modelFallbackAttempted = true
                                val refreshed = client.testKeyAndListModels(apiKey)
                                if (refreshed is GeminiModelsResult.Success) {
                                    val fallback = AiKeyStoreManager.selectNewestFlashModel(refreshed.models)
                                    if (fallback != null && fallback.id != currentModel) {
                                        currentModel = fallback.id
                                        AiKeyStoreManager.recordModelAutoSwitch(context, fallback)
                                        aiImportDao.updateJobModelId(job.id, currentModel)
                                        continue
                                    }
                                }
                            }
                            aiImportDao.updatePaperStatusWithFound(
                                paperId = paper.id,
                                status = AiImportPaperEntity.STATUS_FAILED,
                                errorMessage = response.reason,
                                notes = null,
                                foundCount = 0
                            )
                            aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                            finishedPaper = true
                        }

                        is GeminiAnalyzeResult.RateLimited -> {
                            if (response.isDailyQuota) {
                                aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                                val (resumeAtMs, hhMm) = computeNextPacificMidnight(
                                    nowEpochMs = nowProvider(),
                                    localTimeZone = localTimeZone
                                )
                                val msg = "Daily limit reached. Continues at $hhMm"
                                aiImportDao.getRunnableJobsSync().forEach { activeJob ->
                                    aiImportDao.updateJobStatusFull(
                                        jobId = activeJob.id,
                                        status = AiImportJobEntity.STATUS_PAUSED_DAILY,
                                        statusMessage = msg,
                                        pausedUntilEpochMs = resumeAtMs
                                    )
                                }
                                processLocalReadingForPausedJobs()
                                return@supervisorScope JobQueueExecutionOutcome.DailyQuotaPaused(resumeAtMs)
                            } else {
                                retryCount++
                                if (retryCount > maxRetries) {
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_FAILED,
                                        errorMessage = response.reason,
                                        notes = null,
                                        foundCount = 0
                                    )
                                    aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                    finishedPaper = true
                                } else {
                                    val expBackoffSec = (5L shl (retryCount - 1)).coerceAtMost(300L)
                                    val waitSeconds = maxOf(response.retryAfterSeconds ?: 0L, expBackoffSec).coerceAtLeast(1L)
                                    aiImportDao.updateJobStatus(
                                        jobId = job.id,
                                        status = AiImportJobEntity.STATUS_RUNNING,
                                        statusMessage = "Rate limited. Waiting ${waitSeconds}s before retrying..."
                                    )
                                    sleepFn(waitSeconds * 1000L)
                                }
                            }
                        }

                        is GeminiAnalyzeResult.TransientServerError -> {
                            retryCount++
                            if (retryCount > maxRetries) {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_FAILED,
                                    errorMessage = response.reason,
                                    notes = null,
                                    foundCount = 0
                                )
                                aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                finishedPaper = true
                            } else {
                                val expBackoffSec = (5L shl (retryCount - 1)).coerceAtMost(300L)
                                val waitSeconds = maxOf(response.retryAfterSeconds ?: 0L, expBackoffSec).coerceAtLeast(1L)
                                sleepFn(waitSeconds * 1000L)
                            }
                        }

                        is GeminiAnalyzeResult.NoInternet -> {
                            aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                            val netMsg = resolveOfflineMessage()
                            aiImportDao.updateJobStatusFull(
                                jobId = job.id,
                                status = AiImportJobEntity.STATUS_PAUSED_NETWORK,
                                statusMessage = netMsg,
                                pausedUntilEpochMs = null
                            )
                            return@supervisorScope JobQueueExecutionOutcome.RetryWhenNetworkAvailable
                        }

                        is GeminiAnalyzeResult.InvalidKey -> {
                            aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, null)
                            aiImportDao.getRunnableJobsSync().forEach { activeJob ->
                                aiImportDao.updateJobStatusFull(
                                    jobId = activeJob.id,
                                    status = AiImportJobEntity.STATUS_PAUSED_KEY,
                                    statusMessage = AiImportJobEntity.MESSAGE_CHECK_KEY,
                                    pausedUntilEpochMs = null
                                )
                            }
                            return@supervisorScope JobQueueExecutionOutcome.Done
                        }

                        is GeminiAnalyzeResult.Failure -> {
                            aiImportDao.updatePaperStatusWithFound(
                                paperId = paper.id,
                                status = AiImportPaperEntity.STATUS_FAILED,
                                errorMessage = response.reason,
                                notes = null,
                                foundCount = 0
                            )
                            aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                            finishedPaper = true
                        }
                    }
                }

                if (stoppedJobEarly) break

                // Honor Pause request cleanly after current Gemini request finishes, then move to next job
                val postRequestJob = aiImportDao.getJobByIdSync(job.id)
                if (postRequestJob == null || postRequestJob.isCancelled || postRequestJob.deletedAt != null || postRequestJob.status == AiImportJobEntity.STATUS_CANCELLED) {
                    stoppedJobEarly = true
                    break
                }
                if (postRequestJob.pauseRequested) {
                    aiImportDao.updateJobStatusFull(
                        jobId = job.id,
                        status = AiImportJobEntity.STATUS_PAUSED_USER,
                        statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                        pausedUntilEpochMs = null
                    )
                    stoppedJobEarly = true
                    break
                }
            }
                    null
                }
            } finally {
                readAheadJobs.values.forEach { it.cancel() }
            }

            if (earlyOutcome != null) {
                return@withLock earlyOutcome
            }

            if (!stoppedJobEarly) {
                val updatedJob = aiImportDao.getJobByIdSync(job.id)
                if (updatedJob != null && !updatedJob.isCancelled && updatedJob.deletedAt == null) {
                    val finalPapers = aiImportDao.getPapersForJobSync(job.id)
                    val finishedCount = finalPapers.count {
                        it.status == AiImportPaperEntity.STATUS_DONE ||
                            it.status == AiImportPaperEntity.STATUS_NOTHING_FOUND ||
                            it.status == AiImportPaperEntity.STATUS_NEEDS_CHECK ||
                            it.status == AiImportPaperEntity.STATUS_FAILED
                    }
                    val failedCount = finalPapers.count { it.status == AiImportPaperEntity.STATUS_FAILED }
                    val pendingResults = aiImportDao.countPendingResultsForJobSync(job.id)
                    val summaryMsg = when {
                        failedCount > 0 -> "Needs attention"
                        pendingResults > 0 -> if (pendingResults == 1) "1 result to review" else "$pendingResults results to review"
                        else -> "Nothing found"
                    }
                    aiImportDao.updateJobCompletedPapers(job.id, finishedCount)
                    aiImportDao.updateJobStatusFull(
                        jobId = job.id,
                        status = AiImportJobEntity.STATUS_COMPLETED,
                        statusMessage = summaryMsg,
                        pausedUntilEpochMs = null
                    )
                    if (pendingResults > 0) {
                        AiImportNotificationManager.postJobReadyNotification(
                            context = context,
                            subjectId = updatedJob.subjectId,
                            jobId = updatedJob.id,
                            promptText = updatedJob.promptText,
                            pendingCount = pendingResults
                        )
                    }
                }
            }
        }
        JobQueueExecutionOutcome.Done
        }
    }

    private suspend fun countTerminalPapers(jobId: Long): Int {
        return aiImportDao.getPapersForJobSync(jobId).count {
            it.status == AiImportPaperEntity.STATUS_DONE ||
                it.status == AiImportPaperEntity.STATUS_NOTHING_FOUND ||
                it.status == AiImportPaperEntity.STATUS_NEEDS_CHECK ||
                it.status == AiImportPaperEntity.STATUS_FAILED
        }
    }

    private fun resolveOfflineMessage(): String {
        val check = checkCurrentNetworkAllowance()
        return check.reason ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET
    }

    companion object {
        /**
         * Computes the next midnight (00:00) in `America/Los_Angeles` after [nowEpochMs],
         * converted into [localTimeZone] and formatted in 24-hour `HH:mm`.
         */
        fun computeNextPacificMidnight(
            nowEpochMs: Long,
            localTimeZone: TimeZone = TimeZone.getDefault()
        ): Pair<Long, String> {
            val laTz = TimeZone.getTimeZone("America/Los_Angeles")
            val cal = Calendar.getInstance(laTz).apply {
                timeInMillis = nowEpochMs
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val resumeAtMs = cal.timeInMillis
            val fmt = SimpleDateFormat("HH:mm", Locale.US).apply {
                timeZone = localTimeZone
            }
            val hhMm = fmt.format(Date(resumeAtMs))
            return resumeAtMs to hhMm
        }
    }

    private suspend fun handleWholePagesFallback(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?
    ) {
        val qPages = paper.questionPageCount.coerceAtLeast(qDoc.pageCount).coerceAtLeast(1)
        val safeQPages = qPages.coerceIn(1, AiImportValidator.MAX_RANGE_PAGES)
        val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
        val mPages = if (hasMemo) paper.memoPageCount.coerceAtLeast(mDoc?.pageCount ?: 0).coerceAtLeast(1) else null
        val safeMPages = mPages?.coerceIn(1, AiImportValidator.MAX_RANGE_PAGES)

        val fallbackResult = AiImportResultEntity(
            jobId = job.id,
            paperItemId = paper.id,
            subjectId = job.subjectId,
            topicId = job.topicId,
            paperName = paper.displayName,
            questionLabel = "Question",
            topicGuess = job.promptText,
            qFromPage = 1,
            qToPage = safeQPages,
            memoFromPage = if (hasMemo) 1 else null,
            memoToPage = safeMPages,
            confidence = AiImportResultEntity.CONFIDENCE_MEDIUM,
            reason = "Scanned paper whole pages fallback",
            needsCheck = true,
            checkMessage = "Check cut",
            status = AiImportResultEntity.STATUS_PENDING,
            trimTop = 0f,
            trimBottom = 1f,
            memoTrimTop = 0f,
            memoTrimBottom = 1f,
            qStartLine = "p1-l1",
            qStartYPercent = 0.0,
            qNextLine = null,
            qEndYPercent = 100.0,
            qStartYFraction = 0f,
            qEndYFraction = 1f,
            memoStartLine = if (hasMemo) "p1-l1" else null,
            memoStartYPercent = null,
            memoNextLine = null,
            memoEndYPercent = null,
            memoStartYFraction = 0f,
            memoEndYFraction = 1f,
            hasPageError = false,
            isCutUncertain = true,
            qCutPreviewPath = null,
            memoCutPreviewPath = null,
            qStartLineId = "p1-l1",
            qNextLineId = null,
            memoStartLineId = if (hasMemo) "p1-l1" else null,
            memoNextLineId = null,
            isWholePages = true,
            numberingNotice = null
        )
        aiImportDao.insertResults(listOf(fallbackResult))
        aiImportDao.updatePaperStatusWithFound(
            paperId = paper.id,
            status = AiImportPaperEntity.STATUS_NEEDS_CHECK,
            errorMessage = null,
            notes = "Check cut",
            foundCount = 1
        )
    }

    private suspend fun handleSuccessfulPaperResponse(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        locate: GeminiLocateResponse,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?
    ) {
        val qPaths = paper.getQuestionPaths()
        val mPaths = paper.getMemoPaths()
        val hasMemo = paper.memoPageCount > 0 && mPaths.isNotEmpty() && (mDoc != null && mDoc.pageCount > 0)

        if (locate.items.isEmpty()) {
            aiImportDao.updatePaperStatus(
                paperId = paper.id,
                status = AiImportPaperEntity.STATUS_NOTHING_FOUND,
                errorMessage = null,
                notes = locate.notes.ifBlank { "Nothing found" }
            )
            return
        }

        val cutAutomatically = AiKeyStoreManager.isCutQuestionsAutomatically(context)
        val qRenderer = openRendererOrNull(qPaths, paper.questionIsPdf)
        val mRenderer = if (hasMemo) openRendererOrNull(mPaths, paper.memoIsPdf) else null
        val emptyDoc = ExtractedPaperDocument("", false, 0, false, emptyList(), emptyMap())

        val entities = try {
            locate.items.map { item ->
                val qSpan = item.question
                val mSpan = item.memo

                val qCut = AiPdfCutLocator.resolveLineSpanCut(
                    span = qSpan,
                    doc = qDoc,
                    hasDocument = qDoc.pageCount > 0,
                    cutAutomatically = cutAutomatically,
                    roleLabel = "Question"
                )
                val mCut = if (mSpan != null) {
                    AiPdfCutLocator.resolveLineSpanCut(
                        span = mSpan,
                        doc = mDoc ?: emptyDoc,
                        hasDocument = hasMemo,
                        cutAutomatically = cutAutomatically,
                        roleLabel = "Memo"
                    )
                } else {
                    null
                }

                val pageErrorParts = listOfNotNull(
                    if (!qCut.isValid) qCut.errorMessage else null,
                    if (mCut != null && !mCut.isValid) mCut.errorMessage else null
                )
                val hasPageError = pageErrorParts.isNotEmpty()
                val isCutUncertain = !hasPageError && (qCut.isCutUncertain || (mCut?.isCutUncertain == true) || qDoc.fallbackWholePagesOnly || (mDoc?.fallbackWholePagesOnly == true))
                val needsCheck = hasPageError || isCutUncertain
                val checkMessage = when {
                    hasPageError -> "Check pages: ${pageErrorParts.joinToString(" ")}"
                    isCutUncertain -> listOfNotNull(qCut.uncertainReason, mCut?.uncertainReason)
                        .joinToString(" ")
                        .ifBlank { "Check cut" }
                    else -> null
                }

                val qFrom = if (qCut.isValid) qCut.startPage else -1
                val qTo = if (qCut.isValid) qCut.endPage else -1
                val mFrom = if (mSpan == null) null else if (mCut?.isValid == true) mCut.startPage else -1
                val mTo = if (mSpan == null) null else if (mCut?.isValid == true) mCut.endPage else -1
                val isWholePages = !cutAutomatically || qDoc.fallbackWholePagesOnly || (mDoc?.fallbackWholePagesOnly == true)

                val (qTrimTop, qTrimBottom) = if (!hasPageError && cutAutomatically && qRenderer != null) {
                    AiPdfCutLocator.computeCombinedStrandTrimFractions(
                        renderer = qRenderer,
                        startPage = qFrom,
                        endPage = qTo,
                        startYFraction = qCut.startYFraction,
                        endYFraction = qCut.endYFraction
                    )
                } else {
                    0f to 1f
                }

                val (mTrimTop, mTrimBottom) = if (!hasPageError && cutAutomatically && mRenderer != null && mCut != null && mFrom != null && mTo != null) {
                    AiPdfCutLocator.computeCombinedStrandTrimFractions(
                        renderer = mRenderer,
                        startPage = mFrom,
                        endPage = mTo,
                        startYFraction = mCut.startYFraction,
                        endYFraction = mCut.endYFraction
                    )
                } else {
                    0f to 1f
                }

                // Pure on-device numbering check comparing question and memo lines
                val numberingReport = AiNumberingChecker.checkResultNumbering(
                    qDoc = qDoc,
                    qStartLineId = qSpan.startLineId,
                    qNextLineId = qSpan.nextLineId,
                    mDoc = mDoc,
                    mStartLineId = mSpan?.startLineId,
                    mNextLineId = mSpan?.nextLineId
                )

                // Numbering notice downgrades confidence to "medium" so bulk accept skips it, but never blocks saving
                val finalConfidence = if (numberingReport.hasIssues && item.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true)) {
                    AiImportResultEntity.CONFIDENCE_MEDIUM
                } else {
                    item.confidence
                }

                AiImportResultEntity(
                    jobId = job.id,
                    paperItemId = paper.id,
                    subjectId = job.subjectId,
                    topicId = job.topicId,
                    paperName = paper.displayName,
                    questionLabel = item.label,
                    topicGuess = item.topicGuess.ifBlank { job.promptText },
                    qFromPage = qFrom,
                    qToPage = qTo,
                    memoFromPage = mFrom,
                    memoToPage = mTo,
                    confidence = finalConfidence,
                    reason = item.reason,
                    needsCheck = needsCheck,
                    checkMessage = checkMessage,
                    status = AiImportResultEntity.STATUS_PENDING,
                    trimTop = qTrimTop,
                    trimBottom = qTrimBottom,
                    memoTrimTop = mTrimTop,
                    memoTrimBottom = mTrimBottom,
                    qStartLine = qSpan.startLineId,
                    qStartYPercent = 0.0,
                    qNextLine = qSpan.nextLineId,
                    qEndYPercent = 100.0,
                    qStartYFraction = qCut.startYFraction,
                    qEndYFraction = qCut.endYFraction,
                    memoStartLine = mSpan?.startLineId,
                    memoStartYPercent = null,
                    memoNextLine = mSpan?.nextLineId,
                    memoEndYPercent = null,
                    memoStartYFraction = mCut?.startYFraction ?: 0f,
                    memoEndYFraction = mCut?.endYFraction ?: 1f,
                    hasPageError = hasPageError,
                    isCutUncertain = isCutUncertain,
                    qCutPreviewPath = null, // Results hold cut positions only during job; lazy thumbnail on first show
                    memoCutPreviewPath = null,
                    qStartLineId = qSpan.startLineId,
                    qNextLineId = qSpan.nextLineId,
                    memoStartLineId = mSpan?.startLineId,
                    memoNextLineId = mSpan?.nextLineId,
                    isWholePages = isWholePages,
                    numberingNotice = numberingReport.notice
                )
            }
        } finally {
            qRenderer?.close()
            mRenderer?.close()
        }

        aiImportDao.insertResults(entities)
        val anyNeedsCheck = entities.any { it.needsCheck }
        aiImportDao.updatePaperStatusWithFound(
            paperId = paper.id,
            status = if (anyNeedsCheck) AiImportPaperEntity.STATUS_NEEDS_CHECK else AiImportPaperEntity.STATUS_DONE,
            errorMessage = null,
            notes = locate.notes.takeIf { it.isNotBlank() },
            foundCount = entities.size
        )
    }

    private fun openRendererOrNull(paths: List<String>, isPdf: Boolean): DocumentRenderer? {
        if (paths.isEmpty()) return null
        val renderer = DocumentRenderer(context)
        val load = renderer.openFromCachedPaths(paths, isPdfHint = isPdf)
        return if (load is DocumentLoadResult.Success) {
            renderer
        } else {
            renderer.close()
            null
        }
    }

    fun checkCurrentNetworkAllowance(): NetworkAllowanceCheck {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkAllowanceCheck(true)
            val network = cm.activeNetwork
                ?: return NetworkAllowanceCheck(false, AiImportJobEntity.MESSAGE_WAITING_INTERNET)
            val caps = cm.getNetworkCapabilities(network)
                ?: return NetworkAllowanceCheck(false, AiImportJobEntity.MESSAGE_WAITING_INTERNET)
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!hasInternet) {
                return NetworkAllowanceCheck(false, AiImportJobEntity.MESSAGE_WAITING_INTERNET)
            }
            val wifiOnly = AiKeyStoreManager.isWifiOnly(context)
            val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (wifiOnly && !isUnmetered) {
                return NetworkAllowanceCheck(false, AiImportJobEntity.MESSAGE_WAITING_WIFI)
            }
            NetworkAllowanceCheck(true)
        }.getOrDefault(NetworkAllowanceCheck(true))
    }

    // ---------------- Inbox Review & Local Cutting ----------------
    suspend fun updateResultPages(
        resultId: Long,
        qFrom: Int,
        qTo: Int,
        memoFrom: Int?,
        memoTo: Int?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val result = aiImportDao.getResultByIdSync(resultId)
                ?: throw IllegalStateException("Result not found.")
            val paper = aiImportDao.getPaperByIdSync(result.paperItemId)
                ?: throw IllegalStateException("Source paper not found.")
            val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
            val cleanMemoFrom = if (hasMemo) memoFrom else null
            val cleanMemoTo = if (hasMemo) memoTo else null

            val validation = AiImportValidator.validateRanges(
                qFromPage = qFrom,
                qToPage = qTo,
                questionPageCount = paper.questionPageCount,
                memoFromPage = cleanMemoFrom,
                memoToPage = cleanMemoTo,
                hasMemo = hasMemo,
                memoPageCount = paper.memoPageCount
            )

            val previewDir = AiImportStorageManager.getJobDir(context, result.jobId)
            val qPreviewPath = if (!validation.needsCheck) {
                stitchFromCutOrTrim(
                    paths = paper.getQuestionPaths(),
                    isPdf = paper.questionIsPdf,
                    fromPage = qFrom,
                    toPage = qTo,
                    startYFraction = 0f,
                    endYFraction = 1f,
                    trimTop = 0f,
                    trimBottom = 1f,
                    targetDir = previewDir,
                    prefix = "inbox_q",
                    quality = CompressionQuality.BALANCED.webpQuality,
                    deduplicateExisting = false
                ).result?.filePath
            } else null

            val memoPreviewPath = if (!validation.needsCheck && hasMemo && cleanMemoFrom != null && cleanMemoTo != null) {
                stitchFromCutOrTrim(
                    paths = paper.getMemoPaths(),
                    isPdf = paper.memoIsPdf,
                    fromPage = cleanMemoFrom,
                    toPage = cleanMemoTo,
                    startYFraction = 0f,
                    endYFraction = 1f,
                    trimTop = 0f,
                    trimBottom = 1f,
                    targetDir = previewDir,
                    prefix = "inbox_m",
                    quality = CompressionQuality.BALANCED.webpQuality,
                    deduplicateExisting = false
                ).result?.filePath
            } else null

            aiImportDao.updateResultPages(
                resultId = resultId,
                qFrom = qFrom,
                qTo = qTo,
                memoFrom = cleanMemoFrom,
                memoTo = cleanMemoTo,
                needsCheck = validation.needsCheck,
                checkMessage = validation.checkMessage,
                hasPageError = validation.needsCheck,
                isCutUncertain = false,
                qCutPreviewPath = qPreviewPath,
                memoCutPreviewPath = memoPreviewPath
            )

            val jobResults = aiImportDao.getAllResultsForJobSync(result.jobId)
                .filter { it.paperItemId == paper.id && it.status == AiImportResultEntity.STATUS_PENDING }
            val stillNeedsCheck = jobResults.any { it.needsCheck }
            if (paper.status == AiImportPaperEntity.STATUS_NEEDS_CHECK || paper.status == AiImportPaperEntity.STATUS_DONE) {
                aiImportDao.updatePaperStatus(
                    paperId = paper.id,
                    status = if (stillNeedsCheck) AiImportPaperEntity.STATUS_NEEDS_CHECK else AiImportPaperEntity.STATUS_DONE,
                    errorMessage = paper.errorMessage,
                    notes = paper.notes
                )
            }
        }
    }

    suspend fun updateResultTrim(
        resultId: Long,
        qTrimTop: Float,
        qTrimBottom: Float,
        memoTrimTop: Float,
        memoTrimBottom: Float
    ) = withContext(Dispatchers.IO) {
        val result = aiImportDao.getResultByIdSync(resultId) ?: return@withContext
        val paper = aiImportDao.getPaperByIdSync(result.paperItemId)
        val safeQTop = qTrimTop.coerceIn(0f, 0.985f)
        val safeQBottom = qTrimBottom.coerceIn((safeQTop + 0.01f).coerceAtMost(1f), 1f)
        val safeMTop = memoTrimTop.coerceIn(0f, 0.985f)
        val safeMBottom = memoTrimBottom.coerceIn((safeMTop + 0.01f).coerceAtMost(1f), 1f)

        var qPreviewPath = result.qCutPreviewPath
        var mPreviewPath = result.memoCutPreviewPath
        if (paper != null && !result.hasPageError) {
            val previewDir = AiImportStorageManager.getJobDir(context, result.jobId)
            qPreviewPath = stitchFromCutOrTrim(
                paths = paper.getQuestionPaths(),
                isPdf = paper.questionIsPdf,
                fromPage = result.qFromPage,
                toPage = result.qToPage,
                startYFraction = 0f,
                endYFraction = 1f,
                trimTop = safeQTop,
                trimBottom = safeQBottom,
                targetDir = previewDir,
                prefix = "inbox_q",
                quality = CompressionQuality.BALANCED.webpQuality,
                deduplicateExisting = false
            ).result?.filePath ?: qPreviewPath

            val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
            if (hasMemo && result.memoFromPage != null && result.memoToPage != null) {
                mPreviewPath = stitchFromCutOrTrim(
                    paths = paper.getMemoPaths(),
                    isPdf = paper.memoIsPdf,
                    fromPage = result.memoFromPage,
                    toPage = result.memoToPage,
                    startYFraction = 0f,
                    endYFraction = 1f,
                    trimTop = safeMTop,
                    trimBottom = safeMBottom,
                    targetDir = previewDir,
                    prefix = "inbox_m",
                    quality = CompressionQuality.BALANCED.webpQuality,
                    deduplicateExisting = false
                ).result?.filePath ?: mPreviewPath
            }
        }

        aiImportDao.updateResultTrim(
            resultId = resultId,
            qTrimTop = safeQTop,
            qTrimBottom = safeQBottom,
            memoTrimTop = safeMTop,
            memoTrimBottom = safeMBottom,
            qCutPreviewPath = qPreviewPath,
            memoCutPreviewPath = mPreviewPath
        )
    }

    suspend fun renderResultStrandPreview(
        resultId: Long,
        forMemo: Boolean,
        useCutBounds: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val result = aiImportDao.getResultByIdSync(resultId)
                ?: throw IllegalStateException("Result not found.")
            val paper = aiImportDao.getPaperByIdSync(result.paperItemId)
                ?: throw IllegalStateException("Paper files not found.")

            val targetPaths = if (forMemo) paper.getMemoPaths() else paper.getQuestionPaths()
            val isPdf = if (forMemo) paper.memoIsPdf else paper.questionIsPdf
            val fromPage = if (forMemo) result.memoFromPage else result.qFromPage
            val toPage = if (forMemo) result.memoToPage else result.qToPage
            if (targetPaths.isEmpty() || fromPage == null || toPage == null) {
                throw IllegalStateException("No pages selected.")
            }

            val startY = if (useCutBounds) {
                if (forMemo) result.memoStartYFraction else result.qStartYFraction
            } else 0f
            val endY = if (useCutBounds) {
                if (forMemo) result.memoEndYFraction else result.qEndYFraction
            } else 1f
            val topTrim = if (useCutBounds) {
                if (forMemo) result.memoTrimTop else result.trimTop
            } else 0f
            val bottomTrim = if (useCutBounds) {
                if (forMemo) result.memoTrimBottom else result.trimBottom
            } else 1f

            val previewDir = File(context.cacheDir, "ai_trim_preview").apply { mkdirs() }
            val outcome = stitchFromCutOrTrim(
                paths = targetPaths,
                isPdf = isPdf,
                fromPage = fromPage,
                toPage = toPage,
                startYFraction = startY,
                endYFraction = endY,
                trimTop = topTrim,
                trimBottom = bottomTrim,
                targetDir = previewDir,
                prefix = if (forMemo) "preview_m" else "preview_q",
                quality = CompressionQuality.BALANCED.webpQuality,
                deduplicateExisting = false
            )
            outcome.result?.filePath
                ?: throw IllegalStateException(outcome.errorReason ?: "Could not render preview.")
        }
    }

    suspend fun ensureLowResCutPreviewCached(resultId: Long, forMemo: Boolean): String? = withContext(Dispatchers.IO) {
        val result = aiImportDao.getResultByIdSync(resultId) ?: return@withContext null
        val currentPath = if (forMemo) result.memoCutPreviewPath else result.qCutPreviewPath
        if (!currentPath.isNullOrBlank()) {
            val f = File(currentPath)
            if (f.exists() && f.length() > 0L) {
                return@withContext currentPath
            }
        }
        val paper = aiImportDao.getPaperByIdSync(result.paperItemId) ?: return@withContext null
        val targetPaths = if (forMemo) paper.getMemoPaths() else paper.getQuestionPaths()
        val isPdf = if (forMemo) paper.memoIsPdf else paper.questionIsPdf
        val fromPage = if (forMemo) result.memoFromPage else result.qFromPage
        val toPage = if (forMemo) result.memoToPage else result.qToPage
        if (targetPaths.isEmpty() || fromPage == null || toPage == null || fromPage <= 0 || toPage <= 0) {
            return@withContext null
        }

        val previewDir = AiImportStorageManager.getJobDir(context, result.jobId)
        val startY = if (forMemo) result.memoStartYFraction else result.qStartYFraction
        val endY = if (forMemo) result.memoEndYFraction else result.qEndYFraction
        val topTrim = if (forMemo) result.memoTrimTop else result.trimTop
        val bottomTrim = if (forMemo) result.memoTrimBottom else result.trimBottom

        val outcome = stitchLowResPreview(
            paths = targetPaths,
            isPdf = isPdf,
            fromPage = fromPage,
            toPage = toPage,
            startYFraction = startY,
            endYFraction = endY,
            trimTop = topTrim,
            trimBottom = bottomTrim,
            targetDir = previewDir,
            prefix = if (forMemo) "thumb_m_${result.id}" else "thumb_q_${result.id}",
            isWholePages = result.isWholePages
        )
        val savedPath = outcome.result?.filePath
        if (!savedPath.isNullOrBlank()) {
            if (forMemo) {
                aiImportDao.updateMemoCutPreviewPath(result.id, savedPath)
            } else {
                aiImportDao.updateQuestionCutPreviewPath(result.id, savedPath)
            }
        }
        savedPath
    }

    private fun stitchLowResPreview(
        paths: List<String>,
        isPdf: Boolean,
        fromPage: Int,
        toPage: Int,
        startYFraction: Float,
        endYFraction: Float,
        trimTop: Float,
        trimBottom: Float,
        targetDir: File,
        prefix: String,
        isWholePages: Boolean
    ): com.example.data.util.StitchOutcome {
        val renderer = DocumentRenderer(context)
        return try {
            val load = renderer.openFromCachedPaths(paths, isPdfHint = isPdf)
            if (load !is DocumentLoadResult.Success) {
                val msg = (load as? DocumentLoadResult.Error)?.message ?: "Could not open stored paper file."
                return com.example.data.util.StitchOutcome(errorReason = msg)
            }
            val validIndices = ((fromPage - 1)..(toPage - 1)).filter { it in 0 until renderer.pageCount }
            if (validIndices.isEmpty()) {
                return com.example.data.util.StitchOutcome(errorReason = "Selected pages are outside document bounds.")
            }
            val hasPageLevelCut = !isWholePages && (startYFraction > 0.001f || endYFraction < 0.999f)
            val fragments = if (hasPageLevelCut) {
                AiPdfCutLocator.buildPageFragmentsForCut(
                    startPage = fromPage,
                    endPage = toPage,
                    startYFraction = startYFraction,
                    endYFraction = endYFraction
                )
            } else {
                validIndices.map { CropFragment(pageIndex = it) }
            }
            val tTop = trimTop.coerceIn(0f, 0.99f)
            val tBottom = trimBottom.coerceIn((tTop + 0.01f).coerceAtMost(1f), 1f)

            PageStitcher.stitchFragmentsAndSaveToWebP(
                renderer = renderer,
                fragments = fragments,
                targetDir = targetDir,
                prefix = prefix,
                topTrimFraction = tTop,
                bottomTrimFraction = tBottom,
                quality = 65,
                deduplicateExisting = false,
                maxWidthPx = 420,
                autoTrimMargins = !(hasPageLevelCut || isWholePages)
            )
        } finally {
            renderer.close()
        }
    }

    suspend fun acceptResult(
        resultId: Long,
        allowDuplicate: Boolean = false,
        onProgress: ((AiAcceptProgress) -> Unit)? = null
    ): AcceptAiResultOutcome = withContext(Dispatchers.IO) {
        onProgress?.invoke(
            AiAcceptProgress(
                isRunning = true,
                processed = 0,
                total = 1,
                currentLabel = "Creating question strand..."
            )
        )
        val result = aiImportDao.getResultByIdSync(resultId)
            ?: run {
                onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
                return@withContext AcceptAiResultOutcome.Failed("Result no longer exists.")
            }

        val paper = aiImportDao.getPaperByIdSync(result.paperItemId)
            ?: run {
                onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
                return@withContext AcceptAiResultOutcome.Failed("Source paper files could not be found.")
            }

        val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
        val recheck = AiImportValidator.validateRanges(
            qFromPage = result.qFromPage,
            qToPage = result.qToPage,
            questionPageCount = paper.questionPageCount,
            memoFromPage = result.memoFromPage,
            memoToPage = result.memoToPage,
            hasMemo = hasMemo,
            memoPageCount = paper.memoPageCount
        )
        if (result.hasPageError || recheck.needsCheck) {
            onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
            return@withContext AcceptAiResultOutcome.NeedsCheckBlocked(
                recheck.checkMessage ?: result.checkMessage ?: "Check pages before accepting this question."
            )
        }

        val vaultDir = StorageManager.getVaultDir(context)
        val quality = StorageSettings.getQuality(context)

        val qOutcome = stitchFromCutOrTrim(
            paths = paper.getQuestionPaths(),
            isPdf = paper.questionIsPdf,
            fromPage = result.qFromPage,
            toPage = result.qToPage,
            startYFraction = result.qStartYFraction,
            endYFraction = result.qEndYFraction,
            trimTop = result.trimTop,
            trimBottom = result.trimBottom,
            targetDir = vaultDir,
            prefix = "q",
            quality = quality.webpQuality,
            deduplicateExisting = true
        )
        val qSaved = qOutcome.result
            ?: run {
                onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
                return@withContext AcceptAiResultOutcome.Failed(
                    qOutcome.errorReason ?: "Could not cut question pages."
                )
            }

        if (!allowDuplicate) {
            val duplicate = vaultRepository.findDuplicateQuestionInTopic(
                topicId = result.topicId,
                candidateHash = qSaved.sha256Hash
            )
            if (duplicate != null) {
                onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
                return@withContext AcceptAiResultOutcome.DuplicateDetected(duplicate)
            }
        }

        var memoPath: String? = null
        if (hasMemo && result.memoFromPage != null && result.memoToPage != null) {
            val mOutcome = stitchFromCutOrTrim(
                paths = paper.getMemoPaths(),
                isPdf = paper.memoIsPdf,
                fromPage = result.memoFromPage,
                toPage = result.memoToPage,
                startYFraction = result.memoStartYFraction,
                endYFraction = result.memoEndYFraction,
                trimTop = result.memoTrimTop,
                trimBottom = result.memoTrimBottom,
                targetDir = vaultDir,
                prefix = "a",
                quality = quality.webpQuality,
                deduplicateExisting = true
            )
            memoPath = mOutcome.result?.filePath
        }

        val savedId = runCatching {
            vaultRepository.insertQuestion(
                topicId = result.topicId,
                questionImagePath = qSaved.filePath,
                answerImagePath = memoPath,
                label = null,
                isFavourite = false,
                subjectId = result.subjectId,
                marks = null,
                paperYear = null,
                paperType = null
            )
        }.getOrElse { err ->
            onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
            return@withContext AcceptAiResultOutcome.Failed(
                err.localizedMessage ?: "Could not save question to topic."
            )
        }

        aiImportDao.markResultAccepted(result.id, savedId)
        onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 1, total = 1, currentLabel = "Saved"))
        AcceptAiResultOutcome.Saved(savedId)
    }

    suspend fun acceptAllHighConfidence(
        subjectId: Long,
        jobId: Long? = null,
        onProgress: ((AiAcceptProgress) -> Unit)? = null
    ): BulkAcceptReport = withContext(Dispatchers.IO) {
        val allPending = if (jobId != null) {
            aiImportDao.getPendingResultsForJobSync(jobId)
        } else {
            val jobList = aiImportDao.getJobsForSubjectSync(subjectId)
            jobList.flatMap { aiImportDao.getPendingResultsForJobSync(it.id) }
        }

        val total = allPending.count {
            it.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true) && !it.needsCheck
        }
        var accepted = 0
        var skippedDuplicates = 0
        var skippedNeedsCheck = 0
        var failed = 0

        onProgress?.invoke(AiAcceptProgress(isRunning = true, processed = 0, total = total, currentLabel = "Preparing questions..."))

        for (item in allPending) {
            if (!item.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true)) {
                continue
            }
            if (item.needsCheck) {
                skippedNeedsCheck++
                continue
            }
            onProgress?.invoke(
                AiAcceptProgress(
                    isRunning = true,
                    processed = accepted + skippedDuplicates + failed,
                    total = total,
                    currentLabel = "Saving question ${accepted + 1} of $total (${item.questionLabel})"
                )
            )
            when (acceptResult(item.id, allowDuplicate = false)) {
                is AcceptAiResultOutcome.Saved -> accepted++
                is AcceptAiResultOutcome.DuplicateDetected -> skippedDuplicates++
                is AcceptAiResultOutcome.NeedsCheckBlocked -> skippedNeedsCheck++
                is AcceptAiResultOutcome.Failed -> failed++
            }
        }
        onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = total, total = total, currentLabel = "Accepted $accepted questions"))
        BulkAcceptReport(
            acceptedCount = accepted,
            skippedDuplicateCount = skippedDuplicates,
            skippedNeedsCheckCount = skippedNeedsCheck,
            failedCount = failed
        )
    }

    suspend fun dismissResult(resultId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.markResultDismissed(resultId)
    }

    suspend fun restoreDismissedResult(resultId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.restoreDismissedResult(resultId)
    }

    suspend fun deleteDismissedResultPermanently(resultId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.deleteResultById(resultId)
    }

    suspend fun clearAllDismissedForSubject(subjectId: Long, jobId: Long? = null) = withContext(Dispatchers.IO) {
        if (jobId != null) {
            aiImportDao.deleteAllDismissedForJob(jobId)
        } else {
            aiImportDao.deleteAllDismissedForSubject(subjectId)
        }
    }

    suspend fun dismissAllPendingForSubject(subjectId: Long) = withContext(Dispatchers.IO) {
        aiImportDao.dismissAllPendingForSubject(subjectId)
    }

    private fun stitchFromCutOrTrim(
        paths: List<String>,
        isPdf: Boolean,
        fromPage: Int,
        toPage: Int,
        startYFraction: Float,
        endYFraction: Float,
        trimTop: Float,
        trimBottom: Float,
        targetDir: File,
        prefix: String,
        quality: Int,
        deduplicateExisting: Boolean
    ): com.example.data.util.StitchOutcome {
        val renderer = DocumentRenderer(context)
        return try {
            val load = renderer.openFromCachedPaths(paths, isPdfHint = isPdf)
            if (load !is DocumentLoadResult.Success) {
                val msg = (load as? DocumentLoadResult.Error)?.message ?: "Could not open stored paper file."
                return com.example.data.util.StitchOutcome(errorReason = msg)
            }
            val validIndices = ((fromPage - 1)..(toPage - 1)).filter { it in 0 until renderer.pageCount }
            if (validIndices.isEmpty()) {
                return com.example.data.util.StitchOutcome(errorReason = "Selected pages are outside document bounds.")
            }
            val hasPageLevelCut = startYFraction > 0.001f || endYFraction < 0.999f
            if (hasPageLevelCut) {
                val fragments = AiPdfCutLocator.buildPageFragmentsForCut(
                    startPage = fromPage,
                    endPage = toPage,
                    startYFraction = startYFraction,
                    endYFraction = endYFraction
                )
                val tTop = trimTop.coerceIn(0f, 0.99f)
                val tBottom = trimBottom.coerceIn((tTop + 0.01f).coerceAtMost(1f), 1f)
                PageStitcher.stitchFragmentsAndSaveToWebP(
                    renderer = renderer,
                    fragments = fragments,
                    targetDir = targetDir,
                    prefix = prefix,
                    topTrimFraction = tTop,
                    bottomTrimFraction = tBottom,
                    quality = quality,
                    deduplicateExisting = deduplicateExisting,
                    autoTrimMargins = false
                )
            } else {
                val fragments = validIndices.map { CropFragment(pageIndex = it) }
                PageStitcher.stitchFragmentsAndSaveToWebP(
                    renderer = renderer,
                    fragments = fragments,
                    targetDir = targetDir,
                    prefix = prefix,
                    topTrimFraction = trimTop,
                    bottomTrimFraction = trimBottom,
                    quality = quality,
                    deduplicateExisting = deduplicateExisting,
                    autoTrimMargins = false
                )
            }
        } finally {
            renderer.close()
        }
    }
}

sealed interface JobQueueExecutionOutcome {
    data object Done : JobQueueExecutionOutcome
    data object RetryWhenNetworkAvailable : JobQueueExecutionOutcome
    data class DailyQuotaPaused(val resumeAtEpochMs: Long) : JobQueueExecutionOutcome
}

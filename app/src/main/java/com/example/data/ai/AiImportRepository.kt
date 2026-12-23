package com.example.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.VisibleForTesting
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiCachedGeminiRequestEntity
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.QuestionEntity
import org.json.JSONArray
import org.json.JSONObject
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
    val memoDoc: StagedAiDocument? = null,
    val saveAsFullPaper: Boolean = false,
    val customPaperName: String? = null,
    val paperYear: Int? = null,
    /** Set when the source was picked from Papers, so it is never saved there twice. */
    val libraryPaperId: Long? = null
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

data class AiJobClearSnapshot(
    val job: AiImportJobEntity,
    val papers: List<AiImportPaperEntity>
)

fun isJobClearableByClearFinished(
    job: AiImportJobEntity,
    papers: List<AiImportPaperEntity>,
    results: List<AiImportResultEntity>
): Boolean {
    val isActiveOrPaused = job.status == AiImportJobEntity.STATUS_QUEUED ||
        job.status == AiImportJobEntity.STATUS_RUNNING ||
        job.status == AiImportJobEntity.STATUS_PAUSED_USER ||
        job.status == AiImportJobEntity.STATUS_PAUSED_DAILY ||
        job.status == AiImportJobEntity.STATUS_PAUSED_QUOTA ||
        job.status == AiImportJobEntity.STATUS_PAUSED_NETWORK ||
        job.status == AiImportJobEntity.STATUS_PAUSED_KEY
    if (isActiveOrPaused) return false

    val hasFailedPaper = papers.any { it.status == AiImportPaperEntity.STATUS_FAILED }
    val pendingCount = results.count { it.status == AiImportResultEntity.STATUS_PENDING }
    return (job.status == AiImportJobEntity.STATUS_COMPLETED && pendingCount == 0 && !hasFailedPaper) ||
        job.status == AiImportJobEntity.STATUS_CANCELLED ||
        job.status == AiImportJobEntity.STATUS_FAILED ||
        hasFailedPaper
}

class AiImportRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val vaultRepository: StudyVaultRepository
) {
    private val aiImportDao = database.aiImportDao()
    private val queueMutex = Mutex()
    private val acceptMutex = Mutex()
    private val fullPaperSaveMutex = Mutex()

    private val defaultGeminiClient: GeminiClient by lazy { GeminiClient() }

    @Volatile
    private var geminiClientOverride: GeminiClient? = null

    @VisibleForTesting
    fun setGeminiClientForTesting(client: GeminiClient?) {
        geminiClientOverride = client
    }

    fun getGeminiClient(): GeminiClient {
        return geminiClientOverride ?: defaultGeminiClient
    }

    private val readingDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AiBackgroundReader").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    suspend fun readPaperDocs(
        paper: AiImportPaperEntity,
        onPageProgress: (suspend (done: Int, total: Int) -> Unit)? = null
    ): Pair<ExtractedPaperDocument, ExtractedPaperDocument?> = withContext(readingDispatcher) {
        val effectiveMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
        val questionFiles = paper.getQuestionPaths().map { File(it) }
        val memoFiles = paper.getMemoPaths().map { File(it) }

        var qDoc = AiPdfCutLocator.readOrLoadCachedDocument(
            context = context,
            dao = aiImportDao,
            files = questionFiles,
            isPdf = paper.questionIsPdf,
            readerMode = effectiveMode,
            onPageProgress = onPageProgress
        )
        if (!qDoc.fallbackWholePagesOnly && qDoc.isPdf &&
            AiQuestionFinder.extractPaperOutline(qDoc).isEmpty() &&
            questionFiles.isNotEmpty()
        ) {
            qDoc = AiPdfCutLocator.tryFindHeadingsWithRotatedOcr(
                context = context,
                dao = aiImportDao,
                pdfFile = questionFiles.first(),
                doc = qDoc,
                readerMode = effectiveMode
            )
        }
        if (!qDoc.fallbackWholePagesOnly &&
            effectiveMode == ScannedPageReaderMode.ML_KIT_THEN_TESSERACT &&
            AiQuestionFinder.extractPaperOutline(qDoc).isEmpty() &&
            qDoc.pages.any { it.usedOcr } &&
            questionFiles.isNotEmpty()
        ) {
            val (updatedQ, _) = AiPdfCutLocator.tryTesseractFallbackForMissingHeading(
                context = context,
                dao = aiImportDao,
                files = questionFiles,
                isPdf = paper.questionIsPdf,
                doc = qDoc,
                requestedLabel = null
            )
            qDoc = updatedQ
        }

        var mDoc = if (memoFiles.isNotEmpty() && paper.memoPageCount > 0) {
            AiPdfCutLocator.readOrLoadCachedDocument(
                context = context,
                dao = aiImportDao,
                files = memoFiles,
                isPdf = paper.memoIsPdf,
                readerMode = effectiveMode
            )
        } else {
            null
        }
        if (mDoc != null && !mDoc.fallbackWholePagesOnly && mDoc.isPdf &&
            AiQuestionFinder.extractPaperOutline(mDoc).isEmpty() &&
            memoFiles.isNotEmpty()
        ) {
            mDoc = AiPdfCutLocator.tryFindHeadingsWithRotatedOcr(
                context = context,
                dao = aiImportDao,
                pdfFile = memoFiles.first(),
                doc = mDoc,
                readerMode = effectiveMode
            )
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

    suspend fun hasRunnableNumberOnlyJobsSync(): Boolean =
        aiImportDao.getRunnableJobsSync().any {
            AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson)
        }

    fun getJobById(jobId: Long): Flow<AiImportJobEntity?> =
        aiImportDao.getJobById(jobId)

    suspend fun getJobByIdSync(jobId: Long): AiImportJobEntity? =
        aiImportDao.getJobByIdSync(jobId)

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
        enqueueWorker: Boolean = true,
        promptRequests: List<String> = emptyList(),
        fullPaperFolderId: Long? = null
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val topicName = database.topicDao().getTopicByIdSync(topicId)?.name.orEmpty().trim()
            val cleanedChips = promptRequests.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            val encodedRequestsJson = if (cleanedChips.isNotEmpty()) {
                AiImportJobEntity.encodePromptRequests(cleanedChips)
            } else {
                null
            }
            val effectivePrompt = when {
                cleanedChips.isNotEmpty() -> cleanedChips.joinToString(", ")
                promptText.trim().isNotEmpty() -> promptText.trim()
                else -> topicName
            }
            if (effectivePrompt.isBlank()) {
                throw IllegalArgumentException("Enter what you want to find.")
            }
            if (draftPapers.isEmpty()) {
                throw IllegalArgumentException("Add at least one question paper.")
            }
            if (draftPapers.size > 50) {
                throw IllegalArgumentException("You can queue up to 50 papers per batch.")
            }
            val parsedRequests = AiQuestionFinder.parseRequestedQuestions(
                promptText = effectivePrompt,
                promptRequestsJson = encodedRequestsJson
            ).ifEmpty { listOf(effectivePrompt) }
            val allNumberOnly = parsedRequests.all { AiQuestionFinder.isNumberOnlyRequest(it) }
            if (!allNumberOnly && !AiKeyStoreManager.hasApiKey(context)) {
                throw IllegalStateException("Add your Gemini key in Settings > AI import first.")
            }

            val modelId = AiKeyStoreManager.getSelectedModelId(context)
                .ifBlank { "gemini-2.5-flash" }

            // Rule 5: Deduplicate identical files by SHA-256 hash ("Same file twice: added once with a notice")
            val seenQuestionHashes = HashMap<String, Int>()
            val dedupedPapers = mutableListOf<StagedPaperDraftInput>()
            val dedupedHashes = mutableListOf<String>()
            val duplicateSkippedHashes = HashSet<String>()
            for (pair in draftPapers) {
                val hash = pair.questionDoc.sha256Hash.ifBlank {
                    AiPdfCutLocator.computeDocumentHash(
                        pair.questionDoc.filePaths.map { File(it) },
                        pair.questionDoc.isPdf
                    )
                }
                val existingIdx = if (hash.isNotBlank()) seenQuestionHashes[hash] else null
                if (existingIdx != null) {
                    duplicateSkippedHashes.add(hash)
                    // Preserve saveAsFullPaper = true if the duplicate copy had it enabled
                    if (pair.saveAsFullPaper && !dedupedPapers[existingIdx].saveAsFullPaper) {
                        dedupedPapers[existingIdx] = dedupedPapers[existingIdx].copy(
                            saveAsFullPaper = true,
                            customPaperName = dedupedPapers[existingIdx].customPaperName ?: pair.customPaperName,
                            paperYear = dedupedPapers[existingIdx].paperYear ?: pair.paperYear
                        )
                    }
                } else {
                    if (hash.isNotBlank()) {
                        seenQuestionHashes[hash] = dedupedPapers.size
                    }
                    dedupedPapers.add(pair)
                    dedupedHashes.add(hash)
                }
            }

            val hasFullPaperSaves = dedupedPapers.any { it.saveAsFullPaper }

            val initialJobMessage = if (duplicateSkippedHashes.isNotEmpty()) {
                "Waiting in line • Duplicate file added once"
            } else {
                AiImportJobEntity.MESSAGE_WAITING_IN_LINE
            }

            val createdJobId = database.withTransaction {
                val jobId = aiImportDao.insertJob(
                    AiImportJobEntity(
                        subjectId = subjectId,
                        topicId = topicId,
                        promptText = effectivePrompt,
                        modelId = modelId,
                        status = AiImportJobEntity.STATUS_QUEUED,
                        statusMessage = initialJobMessage,
                        totalPapers = dedupedPapers.size,
                        completedPapers = 0,
                        promptRequestsJson = encodedRequestsJson,
                        fullPaperFolderId = fullPaperFolderId?.takeIf { it > 0L }
                    )
                )
                val paperEntities = dedupedPapers.mapIndexed { idx, pair ->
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
                    val qHash = dedupedHashes[idx]
                    val dupNote = if (qHash in duplicateSkippedHashes) {
                        "Added once (duplicate file skipped)"
                    } else {
                        null
                    }
                    val customName = pair.customPaperName?.trim()?.ifBlank { null }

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
                        status = AiImportPaperEntity.STATUS_WAITING,
                        notes = dupNote,
                        saveAsFullPaper = pair.saveAsFullPaper,
                        saveFolderId = if (pair.saveAsFullPaper) fullPaperFolderId?.takeIf { it > 0L } else null,
                        customPaperName = customName,
                        fullPaperSaveStatus = when {
                            pair.libraryPaperId != null -> AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS
                            pair.saveAsFullPaper -> AiImportPaperEntity.SAVE_STATUS_PENDING
                            else -> null
                        },
                        savedFullPaperId = pair.libraryPaperId
                    )
                }
                aiImportDao.insertPapers(paperEntities)
                jobId
            }

            if (enqueueWorker) {
                if (hasFullPaperSaves) {
                    AiImportQueueManager.enqueueSaveFullPapersOnly(context)
                }
                AiImportQueueManager.enqueueProcessing(
                    context,
                    isNumberOnlyHint = AiQuestionFinder.isNumberOnlyJob(effectivePrompt, encodedRequestsJson)
                )
            }
            createdJobId
        }
    }

    /**
     * Saves any papers toggled "Also save as a full paper" for [jobId] into the Papers section
     * by reusing [StudyVaultRepository.saveFullPaperFromSources]. Idempotent and never blocks or
     * alters AI reading/cutting.
     */
    suspend fun saveSelectedFullPapersForJob(jobId: Long) = withContext(Dispatchers.IO) {
        fullPaperSaveMutex.withLock {
            val job = aiImportDao.getJobByIdSync(jobId) ?: return@withLock
            if (job.deletedAt != null || job.isCancelled) return@withLock
            val papers = aiImportDao.getPapersForJobSync(jobId)
            val flagged = papers.filter { it.saveAsFullPaper }
            if (flagged.isEmpty()) return@withLock

            var savedCount = 0
            var skippedCount = 0

            for (paper in flagged) {
                when (paper.fullPaperSaveStatus) {
                    AiImportPaperEntity.SAVE_STATUS_SAVED -> {
                        savedCount++
                        continue
                    }
                    AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS -> {
                        skippedCount++
                        continue
                    }
                    AiImportPaperEntity.SAVE_STATUS_FAILED -> continue
                }

                val qFiles = paper.getQuestionPaths().map { File(it) }.filter { it.exists() && it.length() > 0L }
                if (qFiles.isEmpty()) {
                    aiImportDao.updatePaperFullPaperSaveState(
                        paperId = paper.id,
                        saveStatus = AiImportPaperEntity.SAVE_STATUS_FAILED,
                        savedFullPaperId = null
                    )
                    continue
                }

                val qSource = if (paper.questionIsPdf) {
                    com.example.data.repository.PaperSlotSource.PdfUri(
                        uri = android.net.Uri.fromFile(qFiles.first()),
                        displayName = paper.displayName,
                        sizeBytes = qFiles.sumOf { it.length() }
                    )
                } else {
                    com.example.data.repository.PaperSlotSource.ImageUris(
                        uris = qFiles.map { android.net.Uri.fromFile(it) },
                        displayName = paper.displayName,
                        sizeBytes = qFiles.sumOf { it.length() }
                    )
                }

                val mFiles = paper.getMemoPaths().map { File(it) }.filter { it.exists() && it.length() > 0L }
                val mSource = if (mFiles.isNotEmpty() && paper.memoPageCount > 0) {
                    val memoName = paper.memoDisplayName?.takeIf { it.isNotBlank() } ?: "Memo"
                    if (paper.memoIsPdf) {
                        com.example.data.repository.PaperSlotSource.PdfUri(
                            uri = android.net.Uri.fromFile(mFiles.first()),
                            displayName = memoName,
                            sizeBytes = mFiles.sumOf { it.length() }
                        )
                    } else {
                        com.example.data.repository.PaperSlotSource.ImageUris(
                            uris = mFiles.map { android.net.Uri.fromFile(it) },
                            displayName = memoName,
                            sizeBytes = mFiles.sumOf { it.length() }
                        )
                    }
                } else {
                    null
                }

                val resolvedName = paper.customPaperName?.trim()?.ifBlank { null }
                    ?: MemoPairingMatcher.cleanPaperTitle(paper.displayName)
                val resolvedYear = MemoPairingMatcher.extractYear(resolvedName)?.toIntOrNull()
                    ?: MemoPairingMatcher.extractYear(paper.displayName)?.toIntOrNull()

                val outcome = runCatching {
                    vaultRepository.saveFullPaperFromSources(
                        context = context,
                        subjectId = job.subjectId,
                        folderId = paper.saveFolderId ?: job.fullPaperFolderId,
                        paperSource = qSource,
                        memoSource = mSource,
                        name = resolvedName,
                        paperYear = resolvedYear,
                        compressPdf = true,
                        skipIfDuplicate = true
                    )
                }

                outcome.fold(
                    onSuccess = { res ->
                        when (res) {
                            is com.example.data.repository.SaveFullPaperOutcome.Saved -> {
                                savedCount++
                                aiImportDao.updatePaperFullPaperSaveState(
                                    paperId = paper.id,
                                    saveStatus = AiImportPaperEntity.SAVE_STATUS_SAVED,
                                    savedFullPaperId = res.paperId
                                )
                            }
                            is com.example.data.repository.SaveFullPaperOutcome.AlreadyExists -> {
                                skippedCount++
                                aiImportDao.updatePaperFullPaperSaveState(
                                    paperId = paper.id,
                                    saveStatus = AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS,
                                    savedFullPaperId = res.existingPaper.id
                                )
                            }
                        }
                    },
                    onFailure = {
                        aiImportDao.updatePaperFullPaperSaveState(
                            paperId = paper.id,
                            saveStatus = AiImportPaperEntity.SAVE_STATUS_FAILED,
                            savedFullPaperId = null
                        )
                    }
                )
            }

            aiImportDao.updateJobFullPaperSaveSummary(
                jobId = jobId,
                savedCount = savedCount,
                skippedCount = skippedCount
            )
        }
    }

    /** Keeps papers from an existing job in Papers; returns how many were newly saved. */
    suspend fun saveJobPapersAsFullPapers(jobId: Long, paperIds: List<Long>, folderId: Long): Int =
        withContext(Dispatchers.IO) {
            paperIds.forEach { aiImportDao.requestFullPaperSave(it, folderId) }
            saveSelectedFullPapersForJob(jobId)
            aiImportDao.getPapersForJobSync(jobId).count {
                it.id in paperIds && it.fullPaperSaveStatus == AiImportPaperEntity.SAVE_STATUS_SAVED
            }
        }

    suspend fun savePendingFullPapersAcrossJobs() = withContext(Dispatchers.IO) {
        val jobIds = aiImportDao.getJobIdsWithPendingFullPaperSavesSync()
        for (jobId in jobIds) {
            saveSelectedFullPapersForJob(jobId)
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

    suspend fun clearJobToTrashWithUndo(
        jobId: Long,
        stopRunningRequest: Boolean = false
    ): AiJobClearSnapshot? = withContext(Dispatchers.IO) {
        val job = aiImportDao.getJobByIdSync(jobId) ?: return@withContext null
        val papers = aiImportDao.getPapersForJobSync(jobId)
        val snapshot = AiJobClearSnapshot(
            job = job.copy(),
            papers = papers.map { it.copy() }
        )
        val shouldStopRequest = stopRunningRequest || job.status == AiImportJobEntity.STATUS_RUNNING
        if (shouldStopRequest) {
            getGeminiClient().cancelActiveCallsForJob(jobId)
        }
        val now = System.currentTimeMillis()
        database.withTransaction {
            if (shouldStopRequest) {
                aiImportDao.cancelJob(jobId, updatedAt = now)
                aiImportDao.resetInFlightReadingPapers(jobId)
            }
            aiImportDao.softDeleteJobById(jobId, now)
        }
        snapshot
    }

    suspend fun clearFinishedJobsToTrash(subjectId: Long): List<AiJobClearSnapshot> =
        withContext(Dispatchers.IO) {
            val jobs = aiImportDao.getJobsForSubjectSync(subjectId)
            if (jobs.isEmpty()) return@withContext emptyList()
            val snapshots = mutableListOf<AiJobClearSnapshot>()
            val now = System.currentTimeMillis()
            database.withTransaction {
                for (job in jobs) {
                    val papers = aiImportDao.getPapersForJobSync(job.id)
                    val results = aiImportDao.getAllResultsForJobSync(job.id)
                    if (isJobClearableByClearFinished(job, papers, results)) {
                        snapshots.add(
                            AiJobClearSnapshot(
                                job = job.copy(),
                                papers = papers.map { it.copy() }
                            )
                        )
                        aiImportDao.softDeleteJobById(job.id, now)
                    }
                }
            }
            snapshots
        }

    suspend fun restoreClearedJobsFromUndo(
        snapshots: List<AiJobClearSnapshot>,
        enqueueWorker: Boolean = true
    ) = withContext(Dispatchers.IO) {
        if (snapshots.isEmpty()) return@withContext
        var shouldEnqueue = false
        database.withTransaction {
            snapshots.forEach { snap ->
                getGeminiClient().clearCancelledInFlightFlag(snap.job.id)
                val parentSubject = database.subjectDao().getSubjectByIdIncludingTrashSync(snap.job.subjectId)
                if (parentSubject?.deletedAt != null) {
                    database.subjectDao().restoreSubjectById(parentSubject.id)
                }
                val parentTopic = database.topicDao().getTopicByIdIncludingTrashSync(snap.job.topicId)
                if (parentTopic?.deletedAt != null) {
                    database.topicDao().restoreTopicById(parentTopic.id)
                }
                val restoredJob = snap.job.copy(deletedAt = null)
                aiImportDao.updateJob(restoredJob)
                snap.papers.forEach { paper ->
                    val currentPaper = aiImportDao.getPaperByIdSync(paper.id)
                    if (currentPaper != null) {
                        val restoredStatus = if (
                            paper.status == AiImportPaperEntity.STATUS_READING ||
                            paper.status == AiImportPaperEntity.STATUS_ASKING_GEMINI
                        ) {
                            AiImportPaperEntity.STATUS_WAITING
                        } else {
                            paper.status
                        }
                        aiImportDao.updatePaperStatusWithFound(
                            paperId = paper.id,
                            status = restoredStatus,
                            errorMessage = paper.errorMessage,
                            notes = paper.notes,
                            foundCount = paper.foundCount
                        )
                    }
                }
                if (!restoredJob.isCancelled && (
                        restoredJob.status == AiImportJobEntity.STATUS_QUEUED ||
                            restoredJob.status == AiImportJobEntity.STATUS_RUNNING ||
                            restoredJob.status == AiImportJobEntity.STATUS_PAUSED_NETWORK
                        )
                ) {
                    shouldEnqueue = true
                }
            }
        }
        if (enqueueWorker && shouldEnqueue) {
            AiImportQueueManager.enqueueProcessing(context)
        }
    }

    suspend fun resumeJob(jobId: Long, enqueueWorker: Boolean = true) = withContext(Dispatchers.IO) {
        val job = aiImportDao.getJobByIdSync(jobId) ?: return@withContext
        if (job.isCancelled || job.deletedAt != null) return@withContext
        getGeminiClient().clearCancelledInFlightFlag(jobId)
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
            getGeminiClient().clearCancelledInFlightFlag(job.id)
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
            getGeminiClient().clearCancelledInFlightFlag(job.id)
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
                    getGeminiClient().clearCancelledInFlightFlag(job.id)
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
        getGeminiClient().clearCancelledInFlightFlag(paper.jobId)
        aiImportDao.deleteNonAcceptedResultsForPaper(paperId)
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
            saveSelectedFullPapersForJob(job.id)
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
        offlineNumberJobsOnly: Boolean = false,
        onReadProgress: suspend (currentPaperIndex: Int, totalPapers: Int, statusText: String) -> Unit = { _, _, _ -> },
        onProgress: suspend (currentPaperIndex: Int, totalPapers: Int, paperName: String) -> Unit = { _, _, _ -> }
    ): JobQueueExecutionOutcome = withContext(Dispatchers.IO) {
        queueMutex.withLock {
            val client = getGeminiClient()
            val apiKey = AiKeyStoreManager.getApiKey(context)
            if (!offlineNumberJobsOnly) {
                resumeExpiredDailyLimitJobs(nowProvider())
            }

        while (true) {
            val runnableJobs = aiImportDao.getRunnableJobsSync()
            val numberOnlyJobs = runnableJobs.filter {
                AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson)
            }
            val networkJobs = runnableJobs.filterNot {
                AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson)
            }
            val nextJob = if (offlineNumberJobsOnly) {
                numberOnlyJobs.firstOrNull() ?: break
            } else {
                numberOnlyJobs.firstOrNull() ?: networkJobs.firstOrNull() ?: break
            }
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

            // Save any user-selected full papers immediately in the background, independent of
            // network connectivity, Gemini quota, or whether any questions are found.
            saveSelectedFullPapersForJob(job.id)

            val papers = aiImportDao.getPapersForJobSync(job.id)
            val total = papers.size.coerceAtLeast(job.totalPapers)
            var currentModel = job.modelId.ifBlank {
                AiKeyStoreManager.getSelectedModelId(context).ifBlank { "gemini-2.5-flash" }
            }

            val subjectName = database.subjectDao().getSubjectByIdSync(job.subjectId)?.name ?: "School subject"
            val topicName = database.topicDao().getTopicByIdSync(job.topicId)?.name.orEmpty().trim()
            val effectiveJobRequest = job.promptText.trim().ifEmpty { topicName.ifEmpty { "General" } }
            val requestedItems = AiQuestionFinder.parseRequestedQuestions(
                promptText = effectiveJobRequest,
                promptRequestsJson = job.promptRequestsJson
            ).ifEmpty { listOf(effectiveJobRequest) }
            val isMultiRequestJob = requestedItems.size > 1

            // Papers already in a terminal state at job start (e.g. non-retried papers on retryFailedPaper)
            val initiallyFinishedPaperIds = papers
                .filter { it.status != AiImportPaperEntity.STATUS_WAITING }
                .mapTo(HashSet()) { it.id }
            val unrecoverableFailedPaperIds = HashSet<Long>()
            val wholePagesHandledPaperIds = HashSet<Long>()
            val loadedDocsByPaperId = HashMap<Long, Pair<ExtractedPaperDocument, ExtractedPaperDocument?>>()
            val paperUsedTesseractAny = HashMap<Long, Boolean>()
            val paperExtraNotes = HashMap<Long, MutableList<String>>()
            val paperErrorMessages = HashMap<Long, String>()

            val readAheadJobs = HashMap<Long, Deferred<Pair<ExtractedPaperDocument, ExtractedPaperDocument?>>>()
            var stoppedJobEarly = false

            val earlyOutcome: JobQueueExecutionOutcome? = try {
                supervisorScope<JobQueueExecutionOutcome?> {
                    var activeProgressPaperId: Long? = null
                    var activeProgressPaperIdx = 0
                    fun schedulePaperRead(
                        targetPaper: AiImportPaperEntity
                    ): Deferred<Pair<ExtractedPaperDocument, ExtractedPaperDocument?>> {
                        return readAheadJobs.getOrPut(targetPaper.id) {
                            async(readingDispatcher) {
                                readPaperDocs(targetPaper) { done, totalPages ->
                                    if (activeProgressPaperId == targetPaper.id) {
                                        val pageMsg = "Reading on your phone ($done/$totalPages pages)"
                                        aiImportDao.updateJobStatus(
                                            jobId = job.id,
                                            status = AiImportJobEntity.STATUS_RUNNING,
                                            statusMessage = pageMsg
                                        )
                                        onReadProgress(activeProgressPaperIdx, total, pageMsg)
                                    }
                                }
                            }
                        }
                    }

                    suspend fun finalizePaperAfterAllRequests(paper: AiImportPaperEntity) {
                        if (paper.id in initiallyFinishedPaperIds ||
                            paper.id in unrecoverableFailedPaperIds ||
                            paper.id in wholePagesHandledPaperIds
                        ) {
                            return
                        }
                        val (qDoc, mDoc) = loadedDocsByPaperId[paper.id] ?: return
                        val allPaperResults = aiImportDao.getAllResultsForPaperSync(paper.id)
                        val foundResultsCount = allPaperResults.count { !it.hasPageError }
                        val anyNeedsCheck = allPaperResults.any { it.needsCheck }
                        val fatalReqError = paperErrorMessages[paper.id]
                        val anyNonAcceptedNotFoundError = allPaperResults.any { it.hasPageError }

                        recordPaperReadStats(
                            paperId = paper.id,
                            qDoc = qDoc,
                            mDoc = mDoc,
                            anyResultFoundByTesseract = paperUsedTesseractAny[paper.id] == true
                        )

                        val notesParts = (
                            paperExtraNotes[paper.id].orEmpty() +
                                listOfNotNull(paper.notes?.takeIf { it.isNotBlank() })
                            ).distinct()
                        val finalNote = notesParts.joinToString(" • ").takeIf { it.isNotBlank() }

                        when {
                            fatalReqError != null && foundResultsCount == 0 && !anyNonAcceptedNotFoundError -> {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_FAILED,
                                    errorMessage = fatalReqError,
                                    notes = finalNote,
                                    foundCount = 0
                                )
                            }
                            anyNeedsCheck || fatalReqError != null -> {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_NEEDS_CHECK,
                                    errorMessage = fatalReqError,
                                    notes = finalNote ?: "Check cut",
                                    foundCount = foundResultsCount
                                )
                            }
                            foundResultsCount > 0 -> {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_DONE,
                                    errorMessage = null,
                                    notes = finalNote,
                                    foundCount = foundResultsCount
                                )
                            }
                            else -> {
                                aiImportDao.updatePaperStatusWithFound(
                                    paperId = paper.id,
                                    status = AiImportPaperEntity.STATUS_NOTHING_FOUND,
                                    errorMessage = null,
                                    notes = finalNote ?: "Nothing found",
                                    foundCount = 0
                                )
                            }
                        }
                        aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                    }

                    // Execute requests ONE AFTER ANOTHER:
                    // Request 1 across all papers, then Request 2 across all papers, and so on.
                    for ((reqIdx, reqItem) in requestedItems.withIndex()) {
                        val isNumberOnlyReq = AiQuestionFinder.isNumberOnlyRequest(reqItem)
                        val isLastRequest = reqIdx == requestedItems.lastIndex

                        if (!isNumberOnlyReq) {
                            val reqNetCheck = networkChecker()
                            if (!reqNetCheck.allowed) {
                                var stoppedWhileOffline = false
                                for ((idx, offPaper) in papers.withIndex()) {
                                    val curJob = aiImportDao.getJobByIdSync(job.id)
                                    if (curJob == null || curJob.isCancelled || curJob.deletedAt != null || curJob.status == AiImportJobEntity.STATUS_CANCELLED) {
                                        stoppedWhileOffline = true
                                        break
                                    }
                                    if (offPaper.id in initiallyFinishedPaperIds ||
                                        offPaper.id in unrecoverableFailedPaperIds ||
                                        offPaper.id in wholePagesHandledPaperIds ||
                                        loadedDocsByPaperId.containsKey(offPaper.id)
                                    ) {
                                        continue
                                    }
                                    val readMsg = "Reading on your phone, paper ${idx + 1} of $total"
                                    aiImportDao.updateJobStatus(
                                        jobId = job.id,
                                        status = AiImportJobEntity.STATUS_RUNNING,
                                        statusMessage = readMsg
                                    )
                                    aiImportDao.updatePaperStatus(offPaper.id, AiImportPaperEntity.STATUS_READING, null, offPaper.notes)
                                    onReadProgress(idx + 1, total, readMsg)

                                    readPaperDocs(offPaper)
                                    aiImportDao.updatePaperStatus(offPaper.id, AiImportPaperEntity.STATUS_WAITING, null, offPaper.notes)
                                }

                                val postOfflineJob = aiImportDao.getJobByIdSync(job.id)
                                if (stoppedWhileOffline || postOfflineJob == null || postOfflineJob.isCancelled || postOfflineJob.deletedAt != null || postOfflineJob.status == AiImportJobEntity.STATUS_CANCELLED) {
                                    stoppedJobEarly = true
                                    break
                                }

                                aiImportDao.updateJobStatusFull(
                                    jobId = job.id,
                                    status = AiImportJobEntity.STATUS_PAUSED_NETWORK,
                                    statusMessage = reqNetCheck.reason ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET,
                                    pausedUntilEpochMs = null
                                )
                                return@supervisorScope JobQueueExecutionOutcome.RetryWhenNetworkAvailable
                            }

                            if (apiKey.isEmpty()) {
                                aiImportDao.getRunnableJobsSync()
                                    .filterNot { AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson) }
                                    .forEach { activeJob ->
                                        aiImportDao.updateJobStatusFull(
                                            jobId = activeJob.id,
                                            status = AiImportJobEntity.STATUS_PAUSED_KEY,
                                            statusMessage = AiImportJobEntity.MESSAGE_CHECK_KEY,
                                            pausedUntilEpochMs = null
                                        )
                                    }
                                return@supervisorScope JobQueueExecutionOutcome.Done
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
                            if (paper.id in initiallyFinishedPaperIds ||
                                paper.id in unrecoverableFailedPaperIds ||
                                paper.id in wholePagesHandledPaperIds
                            ) {
                                continue
                            }

                            // Check if this paper already has a result for this specific request (e.g. accepted before retry or finished before pause)
                            val existingForPaper = aiImportDao.getAllResultsForPaperSync(paper.id)
                            val alreadyProcessedReq = existingForPaper.any { existing ->
                                AiQuestionFinder.matchesRequestedResult(existing, reqItem)
                            }
                            if (alreadyProcessedReq) {
                                if (isLastRequest && loadedDocsByPaperId.containsKey(paper.id)) {
                                    finalizePaperAfterAllRequests(paper)
                                }
                                continue
                            }

                            if (!isNumberOnlyReq) {
                                val netCheck = networkChecker()
                                if (!netCheck.allowed) {
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                    aiImportDao.updateJobStatusFull(
                                        jobId = job.id,
                                        status = AiImportJobEntity.STATUS_PAUSED_NETWORK,
                                        statusMessage = netCheck.reason ?: AiImportJobEntity.MESSAGE_WAITING_INTERNET,
                                        pausedUntilEpochMs = null
                                    )
                                    return@supervisorScope JobQueueExecutionOutcome.RetryWhenNetworkAvailable
                                }
                            }

                            // Load or read-ahead paper documents
                            val cachedPair = loadedDocsByPaperId[paper.id]
                            val (qDoc, mDoc) = if (cachedPair != null) {
                                cachedPair
                            } else {
                                if (!isNumberOnlyReq) {
                                    val upcomingToRead = papers.drop(index + 1).filter {
                                        it.id !in initiallyFinishedPaperIds &&
                                            it.id !in unrecoverableFailedPaperIds &&
                                            !loadedDocsByPaperId.containsKey(it.id)
                                    }
                                    upcomingToRead.take(2).forEach { schedulePaperRead(it) }
                                }

                                activeProgressPaperId = paper.id
                                activeProgressPaperIdx = index + 1
                                val readMsg = "Reading on your phone, paper ${index + 1} of $total"
                                val deferred = schedulePaperRead(paper)
                                if (!deferred.isCompleted) {
                                    aiImportDao.updateJobStatus(
                                        jobId = job.id,
                                        status = AiImportJobEntity.STATUS_RUNNING,
                                        statusMessage = readMsg
                                    )
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_READING, null, paper.notes)
                                    onReadProgress(index + 1, total, readMsg)
                                }

                                val readOutcome = runCatching { deferred.await() }
                                if (readOutcome.isFailure) {
                                    val err = readOutcome.exceptionOrNull()
                                    if (err is CancellationException) throw err
                                    val errMsg = when (err) {
                                        is LockedPdfException -> "This PDF is locked"
                                        is DamagedPdfException -> "This PDF can't be opened"
                                        else -> sanitizeNoThinking(err?.localizedMessage) ?: "Could not read this paper on your phone."
                                    }
                                    unrecoverableFailedPaperIds.add(paper.id)
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_FAILED,
                                        errorMessage = errMsg,
                                        notes = paper.notes,
                                        foundCount = existingForPaper.count { !it.hasPageError }
                                    )
                                    aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                    continue
                                }

                                val postReadJob = aiImportDao.getJobByIdSync(job.id)
                                if (postReadJob == null || postReadJob.isCancelled || postReadJob.deletedAt != null || postReadJob.status == AiImportJobEntity.STATUS_CANCELLED) {
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                    stoppedJobEarly = true
                                    break
                                }

                                val pair = readOutcome.getOrThrow()
                                val loadedQ = pair.first
                                val loadedM = pair.second

                                if (loadedQ.fallbackWholePagesOnly && loadedQ.lineById.isEmpty()) {
                                    wholePagesHandledPaperIds.add(paper.id)
                                    aiImportDao.updatePaperOutlineSummary(paper.id, "Whole pages (check cut)")
                                    handleWholePagesFallback(
                                        job = job,
                                        paper = paper,
                                        singleRequest = reqItem,
                                        isMultiRequestJob = isMultiRequestJob,
                                        qDoc = loadedQ,
                                        mDoc = loadedM
                                    )
                                    recordPaperReadStats(paper.id, loadedQ, loadedM)
                                    aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                    continue
                                }

                                val qOutline = AiQuestionFinder.extractPaperOutline(loadedQ)
                                aiImportDao.updatePaperOutlineSummary(
                                    paper.id,
                                    AiQuestionFinder.formatOutlineSummary(qOutline)
                                )
                                if (!loadedQ.fallbackWholePagesOnly && qOutline.isEmpty()) {
                                    unrecoverableFailedPaperIds.add(paper.id)
                                    recordPaperReadStats(paper.id, loadedQ, loadedM)
                                    AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(
                                        context,
                                        languageHasNoTesseractFile = AiQuestionFinder.usesLanguageWithoutTesseractFile(loadedQ, paper.displayName)
                                    )
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_FAILED,
                                        errorMessage = "Couldn't find questions",
                                        notes = paper.notes,
                                        foundCount = existingForPaper.count { !it.hasPageError }
                                    )
                                    aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                    continue
                                }

                                loadedDocsByPaperId[paper.id] = pair
                                pair
                            }

                            if (isNumberOnlyReq) {
                                val labels = AiQuestionFinder.parseNumberOnlyRequest(reqItem)
                                onProgress(index + 1, total, paper.displayName)
                                val (updatedQ, updatedM, foundTess) = handleNumberOnlyPaperRequest(
                                    job = job,
                                    paper = paper,
                                    requestText = reqItem,
                                    labels = labels,
                                    qDoc = qDoc,
                                    mDoc = mDoc,
                                    isMultiRequestJob = isMultiRequestJob
                                )
                                loadedDocsByPaperId[paper.id] = updatedQ to updatedM
                                if (foundTess) paperUsedTesseractAny[paper.id] = true
                                paperExtraNotes.getOrPut(paper.id) { mutableListOf() }.add("Found on your phone")

                                if (isLastRequest) {
                                    finalizePaperAfterAllRequests(paper)
                                } else {
                                    val foundNow = aiImportDao.getAllResultsForPaperSync(paper.id).count { !it.hasPageError }
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_WAITING,
                                        errorMessage = paperErrorMessages[paper.id],
                                        notes = paper.notes,
                                        foundCount = foundNow
                                    )
                                }

                                val postPaperJob = aiImportDao.getJobByIdSync(job.id)
                                if (postPaperJob == null || postPaperJob.isCancelled || postPaperJob.deletedAt != null || postPaperJob.status == AiImportJobEntity.STATUS_CANCELLED) {
                                    stoppedJobEarly = true
                                    break
                                }
                                if (postPaperJob.pauseRequested) {
                                    aiImportDao.updateJobStatusFull(
                                        jobId = job.id,
                                        status = AiImportJobEntity.STATUS_PAUSED_USER,
                                        statusMessage = AiImportJobEntity.MESSAGE_PAUSED_BY_USER,
                                        pausedUntilEpochMs = null
                                    )
                                    stoppedJobEarly = true
                                    break
                                }
                                continue
                            }

                            // Gemini path for this single request item (reqItem)
                            val cached = aiImportDao.getCachedGeminiRequest(
                                paperHash = qDoc.contentHash,
                                requestText = reqItem
                            )
                            if (cached != null) {
                                val cachedItems = decodeCachedLabelsJson(cached.labelsJson)
                                val (updatedQ, updatedM, foundTess) = handleSuccessfulPaperResponseRequest(
                                    job = job,
                                    paper = paper,
                                    requestText = reqItem,
                                    locate = GeminiLocateResponse(items = cachedItems, notes = cached.notes.orEmpty()),
                                    qDoc = qDoc,
                                    mDoc = mDoc,
                                    isMultiRequestJob = isMultiRequestJob
                                )
                                loadedDocsByPaperId[paper.id] = updatedQ to updatedM
                                if (foundTess) paperUsedTesseractAny[paper.id] = true
                                cached.notes?.takeIf { it.isNotBlank() }?.let { note ->
                                    paperExtraNotes.getOrPut(paper.id) { mutableListOf() }.add(note)
                                }
                                if (isLastRequest) {
                                    finalizePaperAfterAllRequests(paper)
                                } else {
                                    val foundNow = aiImportDao.getAllResultsForPaperSync(paper.id).count { !it.hasPageError }
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_WAITING,
                                        errorMessage = paperErrorMessages[paper.id],
                                        notes = paper.notes,
                                        foundCount = foundNow
                                    )
                                }
                                continue
                            }

                            onProgress(index + 1, total, paper.displayName)
                            val askingMsg = if (isMultiRequestJob) {
                                "Asking Gemini ($reqItem), paper ${index + 1} of $total"
                            } else {
                                "Asking Gemini, paper ${index + 1} of $total"
                            }
                            aiImportDao.updateJobStatus(
                                jobId = job.id,
                                status = AiImportJobEntity.STATUS_RUNNING,
                                statusMessage = askingMsg
                            )
                            aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_ASKING_GEMINI, null, paper.notes)

                            val numberedPaperText = AiPdfCutLocator.formatPromptText(qDoc, mDoc)

                            var retryCount = 0
                            val maxRetries = 2
                            var invalidJsonRetryCount = 0
                            var modelFallbackAttempted = false
                            var finishedReqForPaper = false

                            suspend fun recordPerRequestFailure(reason: String) {
                                if (!isMultiRequestJob) {
                                    unrecoverableFailedPaperIds.add(paper.id)
                                    aiImportDao.updatePaperStatusWithFound(
                                        paperId = paper.id,
                                        status = AiImportPaperEntity.STATUS_FAILED,
                                        errorMessage = reason,
                                        notes = null,
                                        foundCount = 0
                                    )
                                    aiImportDao.updateJobCompletedPapers(job.id, countTerminalPapers(job.id))
                                } else {
                                    paperErrorMessages[paper.id] = reason
                                    val errResult = buildNotFoundErrorResult(
                                        job = job,
                                        paper = paper,
                                        requestText = reqItem,
                                        questionLabel = reqItem,
                                        topicGuess = if (AiQuestionFinder.isNumberOnlyRequest(reqItem)) "" else reqItem,
                                        reason = reason,
                                        checkMessage = reason,
                                        qDoc = qDoc,
                                        outlineNotice = null
                                    )
                                    aiImportDao.insertResults(listOf(errResult))
                                    if (isLastRequest) {
                                        finalizePaperAfterAllRequests(paper)
                                    } else {
                                        val foundNow = aiImportDao.getAllResultsForPaperSync(paper.id).count { !it.hasPageError }
                                        aiImportDao.updatePaperStatusWithFound(
                                            paperId = paper.id,
                                            status = AiImportPaperEntity.STATUS_WAITING,
                                            errorMessage = reason,
                                            notes = paper.notes,
                                            foundCount = foundNow
                                        )
                                    }
                                }
                            }

                            while (!finishedReqForPaper) {
                                job = aiImportDao.getJobByIdSync(job.id) ?: run {
                                    stoppedJobEarly = true
                                    break
                                }
                                if (job.isCancelled || job.deletedAt != null || job.status == AiImportJobEntity.STATUS_CANCELLED) {
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                    stoppedJobEarly = true
                                    break
                                }
                                if (job.pauseRequested) {
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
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
                                    userRequest = reqItem,
                                    numberedPaperText = numberedPaperText,
                                    subject = subjectName,
                                    topic = topicName.ifEmpty { "General" },
                                    allowThinkingConfig = allowThinking,
                                    onThinkingConfigUnsupported = { unsupportedModel ->
                                        AiKeyStoreManager.markThinkingUnsupportedForModel(context, unsupportedModel)
                                    },
                                    jobId = job.id
                                )

                                val postCallJob = aiImportDao.getJobByIdSync(job.id)
                                if (response is GeminiAnalyzeResult.Cancelled || postCallJob == null || postCallJob.deletedAt != null) {
                                    aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                    stoppedJobEarly = true
                                    break
                                }

                                when (response) {
                                    is GeminiAnalyzeResult.Cancelled -> {
                                        aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                        stoppedJobEarly = true
                                        break
                                    }
                                    is GeminiAnalyzeResult.Success -> {
                                        aiImportDao.upsertCachedGeminiRequest(
                                            AiCachedGeminiRequestEntity(
                                                paperHash = qDoc.contentHash,
                                                requestText = reqItem,
                                                labelsJson = encodeLabelsJson(response.response.items),
                                                notes = response.response.notes,
                                                updatedAt = System.currentTimeMillis()
                                            )
                                        )
                                        val (updatedQ, updatedM, foundTess) = handleSuccessfulPaperResponseRequest(
                                            job = job,
                                            paper = paper,
                                            requestText = reqItem,
                                            locate = response.response,
                                            qDoc = qDoc,
                                            mDoc = mDoc,
                                            isMultiRequestJob = isMultiRequestJob
                                        )
                                        loadedDocsByPaperId[paper.id] = updatedQ to updatedM
                                        if (foundTess) paperUsedTesseractAny[paper.id] = true
                                        response.response.notes.takeIf { it.isNotBlank() }?.let { note ->
                                            paperExtraNotes.getOrPut(paper.id) { mutableListOf() }.add(note)
                                        }
                                        if (isLastRequest) {
                                            finalizePaperAfterAllRequests(paper)
                                        } else {
                                            val foundNow = aiImportDao.getAllResultsForPaperSync(paper.id).count { !it.hasPageError }
                                            aiImportDao.updatePaperStatusWithFound(
                                                paperId = paper.id,
                                                status = AiImportPaperEntity.STATUS_WAITING,
                                                errorMessage = paperErrorMessages[paper.id],
                                                notes = paper.notes,
                                                foundCount = foundNow
                                            )
                                        }
                                        finishedReqForPaper = true
                                    }

                                    is GeminiAnalyzeResult.InvalidJson -> {
                                        if (invalidJsonRetryCount < 1) {
                                            invalidJsonRetryCount++
                                            continue
                                        } else {
                                            recordPerRequestFailure(response.reason)
                                            finishedReqForPaper = true
                                        }
                                    }

                                    is GeminiAnalyzeResult.PaperTooLong -> {
                                        recordPerRequestFailure(response.reason)
                                        finishedReqForPaper = true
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
                                        recordPerRequestFailure(response.reason)
                                        finishedReqForPaper = true
                                    }

                                    is GeminiAnalyzeResult.RateLimited -> {
                                        if (response.isDailyQuota) {
                                            aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                            val (resumeAtMs, hhMm) = computeNextPacificMidnight(
                                                nowEpochMs = nowProvider(),
                                                localTimeZone = localTimeZone
                                            )
                                            val msg = "Daily limit reached. Continues at $hhMm"
                                            aiImportDao.getRunnableJobsSync()
                                                .filterNot { AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson) }
                                                .forEach { activeJob ->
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
                                                recordPerRequestFailure(response.reason)
                                                finishedReqForPaper = true
                                            } else {
                                                aiImportDao.updatePaperRetryCount(paper.id, retryCount)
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
                                            recordPerRequestFailure(response.reason)
                                            finishedReqForPaper = true
                                        } else {
                                            aiImportDao.updatePaperRetryCount(paper.id, retryCount)
                                            val expBackoffSec = (5L shl (retryCount - 1)).coerceAtMost(300L)
                                            val waitSeconds = maxOf(response.retryAfterSeconds ?: 0L, expBackoffSec).coerceAtLeast(1L)
                                            sleepFn(waitSeconds * 1000L)
                                        }
                                    }

                                    is GeminiAnalyzeResult.NoInternet -> {
                                        aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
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
                                        aiImportDao.updatePaperStatus(paper.id, AiImportPaperEntity.STATUS_WAITING, null, paper.notes)
                                        aiImportDao.getRunnableJobsSync()
                                            .filterNot { AiQuestionFinder.isNumberOnlyJob(it.promptText, it.promptRequestsJson) }
                                            .forEach { activeJob ->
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
                                        recordPerRequestFailure(
                                            sanitizeNoThinking(response.reason) ?: "Gemini could not process this paper."
                                        )
                                        finishedReqForPaper = true
                                    }
                                }
                            }

                            if (stoppedJobEarly) break

                            // Honor Pause request cleanly after current Gemini request finishes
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

                        if (stoppedJobEarly) break
                    }

                    if (!stoppedJobEarly) {
                        for (paper in papers) {
                            if (paper.status == AiImportPaperEntity.STATUS_WAITING && loadedDocsByPaperId.containsKey(paper.id)) {
                                finalizePaperAfterAllRequests(paper)
                            }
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

    private fun sanitizeNoThinking(raw: String?): String? {
        if (raw.isNullOrBlank()) return raw
        return if (raw.contains("thinking", ignoreCase = true)) {
            "This Gemini model could not handle that request right now. Please try again."
        } else {
            raw
        }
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

    private fun buildNotFoundErrorResult(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        requestText: String,
        questionLabel: String,
        topicGuess: String,
        reason: String,
        checkMessage: String,
        qDoc: ExtractedPaperDocument,
        outlineNotice: String?
    ): AiImportResultEntity {
        val cutAutomatically = AiKeyStoreManager.isCutQuestionsAutomatically(context)
        return AiImportResultEntity(
            jobId = job.id,
            paperItemId = paper.id,
            subjectId = job.subjectId,
            topicId = job.topicId,
            paperName = paper.displayName,
            questionLabel = questionLabel,
            topicGuess = topicGuess,
            qFromPage = 1,
            qToPage = qDoc.pageCount.coerceAtLeast(1),
            memoFromPage = null,
            memoToPage = null,
            confidence = AiImportResultEntity.CONFIDENCE_MEDIUM,
            reason = reason,
            needsCheck = true,
            checkMessage = checkMessage,
            status = AiImportResultEntity.STATUS_PENDING,
            trimTop = 0f,
            trimBottom = 1f,
            memoTrimTop = 0f,
            memoTrimBottom = 1f,
            qStartLine = "",
            qStartYPercent = 0.0,
            qNextLine = null,
            qEndYPercent = 100.0,
            qStartYFraction = 0f,
            qEndYFraction = 1f,
            memoStartLine = null,
            memoStartYPercent = null,
            memoNextLine = null,
            memoEndYPercent = null,
            memoStartYFraction = 0f,
            memoEndYFraction = 1f,
            hasPageError = true,
            isCutUncertain = true,
            qCutPreviewPath = null,
            memoCutPreviewPath = null,
            qStartLineId = null,
            qNextLineId = null,
            memoStartLineId = null,
            memoNextLineId = null,
            isWholePages = !cutAutomatically,
            numberingNotice = null,
            outlineNotice = outlineNotice,
            ocrTag = null,
            requestText = requestText
        )
    }

    private suspend fun handleWholePagesFallback(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        singleRequest: String,
        isMultiRequestJob: Boolean,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?
    ) {
        val qPages = paper.questionPageCount.coerceAtLeast(qDoc.pageCount).coerceAtLeast(1)
        val safeQPages = qPages.coerceIn(1, AiImportValidator.MAX_RANGE_PAGES)
        val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
        val mPages = if (hasMemo) paper.memoPageCount.coerceAtLeast(mDoc?.pageCount ?: 0).coerceAtLeast(1) else null
        val safeMPages = mPages?.coerceIn(1, AiImportValidator.MAX_RANGE_PAGES)

        val fallbackLabel = singleRequest.takeIf { it.isNotBlank() } ?: "Question"
        val safeTopicGuess = if (isMultiRequestJob) "" else ""

        val fallbackResult = AiImportResultEntity(
            jobId = job.id,
            paperItemId = paper.id,
            subjectId = job.subjectId,
            topicId = job.topicId,
            paperName = paper.displayName,
            questionLabel = fallbackLabel,
            topicGuess = safeTopicGuess,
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
            numberingNotice = null,
            requestText = singleRequest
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

    private suspend fun recordPaperReadStats(
        paperId: Long,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?,
        anyResultFoundByTesseract: Boolean = false
    ) {
        val totalPages = (qDoc.pageCount + (mDoc?.pageCount ?: 0)).coerceAtLeast(1)
        val totalMs = (qDoc.readDurationMs + (mDoc?.readDurationMs ?: 0L)).coerceAtLeast(1L)
        val secondsPerPage = (totalMs.toDouble() / 1000.0) / totalPages.toDouble()
        val label = when {
            anyResultFoundByTesseract ||
                qDoc.pages.any { it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT } ||
                mDoc?.pages?.any { it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT } == true ->
                "Read by Tesseract"
            qDoc.usedOcr ||
                mDoc?.usedOcr == true ||
                qDoc.pages.any { it.usedOcr || it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_MLKIT } ||
                mDoc?.pages?.any { it.usedOcr || it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_MLKIT } == true ->
                if (qDoc.tesseractAttempted || mDoc?.tesseractAttempted == true) {
                    "Read by ML Kit and Tesseract"
                } else {
                    "Read by ML Kit"
                }
            else -> "Read as text"
        }
        aiImportDao.updatePaperReadStats(
            paperId = paperId,
            readEngineLabel = label,
            secondsPerPage = secondsPerPage
        )
    }

    private fun resolveTopicGuessForResult(
        geminiTopicGuess: String?,
        requestText: String,
        joinedJobPrompt: String,
        isMultiRequestJob: Boolean
    ): String {
        val rawGemini = geminiTopicGuess?.trim().orEmpty()
        val isJoinedPrompt = isMultiRequestJob && rawGemini.equals(joinedJobPrompt.trim(), ignoreCase = true)
        if (rawGemini.isNotEmpty() && !isJoinedPrompt) {
            return rawGemini
        }
        if (AiQuestionFinder.isNumberOnlyRequest(requestText)) {
            return ""
        }
        return if (isMultiRequestJob) requestText else rawGemini
    }

    private suspend fun handleNumberOnlyPaperRequest(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        requestText: String,
        labels: List<String>,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?,
        isMultiRequestJob: Boolean
    ): Triple<ExtractedPaperDocument, ExtractedPaperDocument?, Boolean> {
        val qPaths = paper.getQuestionPaths()
        val mPaths = paper.getMemoPaths()
        val qFiles = qPaths.map { File(it) }
        val mFiles = mPaths.map { File(it) }
        val hasMemo = paper.memoPageCount > 0 && mPaths.isNotEmpty() && (mDoc != null && mDoc.pageCount > 0)
        val effectiveMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)

        var activeQDoc = qDoc
        var activeMDoc = mDoc
        var anyResultFoundByTesseract = false
        val cutAutomatically = AiKeyStoreManager.isCutQuestionsAutomatically(context)
        val trimEmptySpaceAuto = AiKeyStoreManager.isTrimEmptySpaceAutomatically(context)
        val qRenderer = openRendererOrNull(qPaths, paper.questionIsPdf, paper.displayName)
        val mRenderer = if (hasMemo) openRendererOrNull(mPaths, paper.memoIsPdf, paper.memoDisplayName) else null

        val entities = try {
            val list = mutableListOf<AiImportResultEntity>()
            for (label in labels) {
                var qSpans = AiQuestionFinder.findQuestions(activeQDoc, label, cutAutomatically)
                var foundQWithTesseract = false
                if (qSpans.isEmpty() &&
                    effectiveMode == ScannedPageReaderMode.ML_KIT_THEN_TESSERACT &&
                    qFiles.isNotEmpty()
                ) {
                    val (updatedQ, improvedQ) = AiPdfCutLocator.tryTesseractFallbackForMissingHeading(
                        context = context,
                        dao = aiImportDao,
                        files = qFiles,
                        isPdf = paper.questionIsPdf,
                        doc = activeQDoc,
                        requestedLabel = label,
                        cutAutomatically = cutAutomatically
                    )
                    activeQDoc = updatedQ
                    if (improvedQ) {
                        qSpans = AiQuestionFinder.findQuestions(activeQDoc, label, cutAutomatically)
                        foundQWithTesseract = qSpans.isNotEmpty()
                        if (foundQWithTesseract) anyResultFoundByTesseract = true
                    }
                }

                var mSpans = if (hasMemo && activeMDoc != null) {
                    AiQuestionFinder.findQuestions(activeMDoc, label, cutAutomatically)
                } else {
                    emptyList()
                }
                var foundMWithTesseract = false
                if (hasMemo &&
                    activeMDoc != null &&
                    mSpans.isEmpty() &&
                    effectiveMode == ScannedPageReaderMode.ML_KIT_THEN_TESSERACT &&
                    mFiles.isNotEmpty()
                ) {
                    val currentM = activeMDoc!!
                    val (updatedM, improvedM) = AiPdfCutLocator.tryTesseractFallbackForMissingHeading(
                        context = context,
                        dao = aiImportDao,
                        files = mFiles,
                        isPdf = paper.memoIsPdf,
                        doc = currentM,
                        requestedLabel = label,
                        cutAutomatically = cutAutomatically
                    )
                    activeMDoc = updatedM
                    if (improvedM) {
                        mSpans = AiQuestionFinder.findQuestions(updatedM, label, cutAutomatically)
                        foundMWithTesseract = mSpans.isNotEmpty()
                        if (foundMWithTesseract) anyResultFoundByTesseract = true
                    }
                }

                val qOutline = AiQuestionFinder.extractPaperOutline(activeQDoc)

                if (qSpans.isEmpty()) {
                    val missingOutlineNotice = AiQuestionFinder.detectOutlineGapNotice(qOutline, label)
                    list.add(
                        buildNotFoundErrorResult(
                            job = job,
                            paper = paper,
                            requestText = label,
                            questionLabel = label,
                            topicGuess = "",
                            reason = "Found on your phone",
                            checkMessage = if (missingOutlineNotice != null) "Check cut" else "Check pages: $label not found",
                            qDoc = activeQDoc,
                            outlineNotice = missingOutlineNotice
                        )
                    )
                } else {
                    qSpans.forEachIndexed { qIdx, rawQSpan ->
                        val qSpan = AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
                            doc = activeQDoc,
                            span = rawQSpan,
                            targetLabel = label,
                            cutAutomatically = cutAutomatically
                        )
                        val rawMSpan = mSpans.getOrElse(qIdx) { mSpans.firstOrNull() }
                        val mSpan = if (rawMSpan != null && activeMDoc != null) {
                            AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
                                doc = activeMDoc!!,
                                span = rawMSpan,
                                targetLabel = label,
                                cutAutomatically = cutAutomatically
                            )
                        } else {
                            null
                        }
                        val memoNotFound = hasMemo && mSpan == null

                        val qFrom = qSpan.startPage
                        val qTo = qSpan.endPage
                        val mFrom = mSpan?.startPage
                        val mTo = mSpan?.endPage

                        val qTrimResult = if (cutAutomatically && qRenderer != null) {
                            if (trimEmptySpaceAuto) {
                                AiPdfCutLocator.computeSmartStrandTrim(
                                    renderer = qRenderer,
                                    doc = activeQDoc,
                                    startPage = qFrom,
                                    endPage = qTo,
                                    startYFraction = qSpan.startYFraction,
                                    endYFraction = qSpan.endYFraction,
                                    startLineId = qSpan.startLine.id,
                                    nextLineId = qSpan.nextLine?.id
                                )
                            } else {
                                val (t, b) = AiPdfCutLocator.computeCombinedStrandTrimFractions(
                                    renderer = qRenderer,
                                    startPage = qFrom,
                                    endPage = qTo,
                                    startYFraction = qSpan.startYFraction,
                                    endYFraction = qSpan.endYFraction
                                )
                                AiPdfCutLocator.SmartStrandTrimResult(t, b, qSpan.startYFraction, qSpan.endYFraction, false, null)
                            }
                        } else {
                            AiPdfCutLocator.SmartStrandTrimResult(0f, 1f, 0f, 1f, false, null)
                        }

                        val mTrimResult = if (cutAutomatically && mRenderer != null && mSpan != null && mFrom != null && mTo != null && activeMDoc != null) {
                            if (trimEmptySpaceAuto) {
                                AiPdfCutLocator.computeSmartStrandTrim(
                                    renderer = mRenderer,
                                    doc = activeMDoc!!,
                                    startPage = mFrom,
                                    endPage = mTo,
                                    startYFraction = mSpan.startYFraction,
                                    endYFraction = mSpan.endYFraction,
                                    startLineId = mSpan.startLine.id,
                                    nextLineId = mSpan.nextLine?.id
                                )
                            } else {
                                val (t, b) = AiPdfCutLocator.computeCombinedStrandTrimFractions(
                                    renderer = mRenderer,
                                    startPage = mFrom,
                                    endPage = mTo,
                                    startYFraction = mSpan.startYFraction,
                                    endYFraction = mSpan.endYFraction
                                )
                                AiPdfCutLocator.SmartStrandTrimResult(t, b, mSpan.startYFraction, mSpan.endYFraction, false, null)
                            }
                        } else {
                            AiPdfCutLocator.SmartStrandTrimResult(0f, 1f, 0f, 1f, false, null)
                        }

                        val qTrimTop = if (qTrimResult.isUncertain) 0f else qTrimResult.topTrimFraction
                        val qTrimBottom = if (qTrimResult.isUncertain) 1f else qTrimResult.bottomTrimFraction
                        val mTrimTop = if (mTrimResult.isUncertain) 0f else mTrimResult.topTrimFraction
                        val mTrimBottom = if (mTrimResult.isUncertain) 1f else mTrimResult.bottomTrimFraction
                        val trimUncertain = qTrimResult.isUncertain || mTrimResult.isUncertain

                        val numberingReport = if (activeMDoc != null && mSpan != null) {
                            AiNumberingChecker.checkResultNumbering(
                                qDoc = activeQDoc,
                                qStartLineId = qSpan.startLine.id,
                                qNextLineId = qSpan.nextLine?.id,
                                mDoc = activeMDoc!!,
                                mStartLineId = mSpan.startLine.id,
                                mNextLineId = mSpan.nextLine?.id
                            )
                        } else {
                            NumberingCheckReport()
                        }

                        val outlineNotice = AiQuestionFinder.detectOutlineGapNotice(qOutline, qSpan.label)
                        val refSuggestion = AiQuestionFinder.findOutsideReference(
                            qDoc = activeQDoc,
                            startLineId = qSpan.startLine.id,
                            nextLineId = qSpan.nextLine?.id,
                            cutFromPage = qFrom,
                            cutToPage = qTo,
                            extraPages = emptyList()
                        )
                        val foreignWarning = listOfNotNull(
                            qSpan.uncertainReason?.takeIf { it.startsWith("Contains Question ") },
                            mSpan?.uncertainReason?.takeIf { it.startsWith("Contains Question ") }
                        ).firstOrNull()

                        val needsCheck = foreignWarning != null ||
                            memoNotFound ||
                            qSpan.isCutUncertain ||
                            (mSpan?.isCutUncertain == true) ||
                            outlineNotice != null ||
                            trimUncertain
                        val checkMessage = when {
                            foreignWarning != null -> foreignWarning
                            memoNotFound -> "Memo not found"
                            outlineNotice != null -> "Check cut"
                            qSpan.isCutUncertain -> qSpan.uncertainReason ?: "Check cut"
                            mSpan?.isCutUncertain == true -> mSpan.uncertainReason ?: "Check cut"
                            trimUncertain -> "Check trim"
                            else -> null
                        }

                        val confidence = when {
                            foreignWarning != null -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            qSpan.label.contains(" of ") -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            numberingReport.hasIssues -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            outlineNotice != null -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            else -> AiImportResultEntity.CONFIDENCE_HIGH
                        }

                        val usedTesseractHere = foundQWithTesseract || foundMWithTesseract ||
                            activeQDoc.pages.any { it.pageNumber in qFrom..qTo && it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT } ||
                            (mFrom != null && mTo != null && activeMDoc?.pages?.any {
                                it.pageNumber in mFrom..mTo && it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT
                            } == true)

                        list.add(
                            AiImportResultEntity(
                                jobId = job.id,
                                paperItemId = paper.id,
                                subjectId = job.subjectId,
                                topicId = job.topicId,
                                paperName = paper.displayName,
                                questionLabel = qSpan.label,
                                topicGuess = "",
                                qFromPage = qFrom,
                                qToPage = qTo,
                                memoFromPage = mFrom,
                                memoToPage = mTo,
                                confidence = confidence,
                                reason = "Found on your phone",
                                needsCheck = needsCheck,
                                checkMessage = checkMessage,
                                status = AiImportResultEntity.STATUS_PENDING,
                                trimTop = qTrimTop,
                                trimBottom = qTrimBottom,
                                memoTrimTop = mTrimTop,
                                memoTrimBottom = mTrimBottom,
                                qStartLine = qSpan.startLine.id,
                                qStartYPercent = 0.0,
                                qNextLine = qSpan.nextLine?.id,
                                qEndYPercent = 100.0,
                                qStartYFraction = qSpan.startYFraction,
                                qEndYFraction = qSpan.endYFraction,
                                memoStartLine = mSpan?.startLine?.id,
                                memoStartYPercent = null,
                                memoNextLine = mSpan?.nextLine?.id,
                                memoEndYPercent = null,
                                memoStartYFraction = mSpan?.startYFraction ?: 0f,
                                memoEndYFraction = mSpan?.endYFraction ?: 1f,
                                hasPageError = false,
                                isCutUncertain = foreignWarning != null || qSpan.isCutUncertain || (mSpan?.isCutUncertain == true) || outlineNotice != null || trimUncertain,
                                qCutPreviewPath = null,
                                memoCutPreviewPath = null,
                                qStartLineId = qSpan.startLine.id,
                                qNextLineId = qSpan.nextLine?.id,
                                memoStartLineId = mSpan?.startLine?.id,
                                memoNextLineId = mSpan?.nextLine?.id,
                                isWholePages = !cutAutomatically,
                                numberingNotice = numberingReport.notice,
                                outlineNotice = outlineNotice,
                                referenceNotice = refSuggestion?.let {
                                    "This question uses ${it.refName} on page ${it.pageNumber}. Add page ${it.pageNumber}?"
                                },
                                suggestedRefPage = refSuggestion?.pageNumber,
                                ocrTag = if (usedTesseractHere) "Read by Tesseract" else null,
                                requestText = label
                            )
                        )
                    }
                }
            }
            list
        } finally {
            qRenderer?.close()
            mRenderer?.close()
        }

        if (activeQDoc !== qDoc) {
            aiImportDao.updatePaperOutlineSummary(
                paper.id,
                AiQuestionFinder.formatOutlineSummary(AiQuestionFinder.extractPaperOutline(activeQDoc))
            )
        }
        if (entities.any { it.needsCheck && (it.hasPageError || it.outlineNotice != null || it.checkMessage?.contains("not found", ignoreCase = true) == true) }) {
            AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(
                context,
                languageHasNoTesseractFile = AiQuestionFinder.usesLanguageWithoutTesseractFile(activeQDoc, paper.displayName)
            )
        }

        val existingAccepted = if (paper.retryCount > 0) {
            aiImportDao.getAcceptedResultsForPaperSync(paper.id)
        } else {
            emptyList()
        }
        val filteredEntities = if (existingAccepted.isEmpty()) {
            entities
        } else {
            entities.filter { candidate ->
                existingAccepted.none { accepted ->
                    AiQuestionFinder.matchesRequestedResult(accepted, candidate.requestText ?: candidate.questionLabel)
                }
            }
        }
        if (filteredEntities.isNotEmpty()) {
            aiImportDao.insertResults(filteredEntities)
        }
        return Triple(activeQDoc, activeMDoc, anyResultFoundByTesseract)
    }

    private suspend fun handleSuccessfulPaperResponseRequest(
        job: AiImportJobEntity,
        paper: AiImportPaperEntity,
        requestText: String,
        locate: GeminiLocateResponse,
        qDoc: ExtractedPaperDocument,
        mDoc: ExtractedPaperDocument?,
        isMultiRequestJob: Boolean
    ): Triple<ExtractedPaperDocument, ExtractedPaperDocument?, Boolean> {
        val qPaths = paper.getQuestionPaths()
        val mPaths = paper.getMemoPaths()
        val qFiles = qPaths.map { File(it) }
        val mFiles = mPaths.map { File(it) }
        val hasMemo = paper.memoPageCount > 0 && mPaths.isNotEmpty() && (mDoc != null && mDoc.pageCount > 0)
        val effectiveMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)

        if (locate.items.isEmpty()) {
            return Triple(qDoc, mDoc, false)
        }

        var activeQDoc = qDoc
        var activeMDoc = mDoc
        var anyResultFoundByTesseract = false
        val cutAutomatically = AiKeyStoreManager.isCutQuestionsAutomatically(context)
        val trimEmptySpaceAuto = AiKeyStoreManager.isTrimEmptySpaceAutomatically(context)
        val qRenderer = openRendererOrNull(qPaths, paper.questionIsPdf, paper.displayName)
        val mRenderer = if (hasMemo) openRendererOrNull(mPaths, paper.memoIsPdf, paper.memoDisplayName) else null

        val entities = try {
            val list = mutableListOf<AiImportResultEntity>()
            for (item in locate.items) {
                var qSpans = AiQuestionFinder.findQuestions(activeQDoc, item.label, cutAutomatically)
                var foundQWithTesseract = false
                if (qSpans.isEmpty() &&
                    effectiveMode == ScannedPageReaderMode.ML_KIT_THEN_TESSERACT &&
                    qFiles.isNotEmpty()
                ) {
                    val (updatedQ, improvedQ) = AiPdfCutLocator.tryTesseractFallbackForMissingHeading(
                        context = context,
                        dao = aiImportDao,
                        files = qFiles,
                        isPdf = paper.questionIsPdf,
                        doc = activeQDoc,
                        requestedLabel = item.label,
                        cutAutomatically = cutAutomatically
                    )
                    activeQDoc = updatedQ
                    if (improvedQ) {
                        qSpans = AiQuestionFinder.findQuestions(activeQDoc, item.label, cutAutomatically)
                        foundQWithTesseract = qSpans.isNotEmpty()
                        if (foundQWithTesseract) anyResultFoundByTesseract = true
                    }
                }

                var mSpans = if (hasMemo && activeMDoc != null) {
                    AiQuestionFinder.findQuestions(activeMDoc, item.label, cutAutomatically)
                } else {
                    emptyList()
                }
                var foundMWithTesseract = false
                if (hasMemo &&
                    activeMDoc != null &&
                    mSpans.isEmpty() &&
                    effectiveMode == ScannedPageReaderMode.ML_KIT_THEN_TESSERACT &&
                    mFiles.isNotEmpty()
                ) {
                    val currentM = activeMDoc!!
                    val (updatedM, improvedM) = AiPdfCutLocator.tryTesseractFallbackForMissingHeading(
                        context = context,
                        dao = aiImportDao,
                        files = mFiles,
                        isPdf = paper.memoIsPdf,
                        doc = currentM,
                        requestedLabel = item.label,
                        cutAutomatically = cutAutomatically
                    )
                    activeMDoc = updatedM
                    if (improvedM) {
                        mSpans = AiQuestionFinder.findQuestions(updatedM, item.label, cutAutomatically)
                        foundMWithTesseract = mSpans.isNotEmpty()
                        if (foundMWithTesseract) anyResultFoundByTesseract = true
                    }
                }

                val qOutline = AiQuestionFinder.extractPaperOutline(activeQDoc)
                val safeTopicGuess = resolveTopicGuessForResult(
                    geminiTopicGuess = item.topicGuess,
                    requestText = requestText,
                    joinedJobPrompt = job.promptText,
                    isMultiRequestJob = isMultiRequestJob
                )

                if (qSpans.isEmpty()) {
                    val missingOutlineNotice = AiQuestionFinder.detectOutlineGapNotice(qOutline, item.label)
                    list.add(
                        AiImportResultEntity(
                            jobId = job.id,
                            paperItemId = paper.id,
                            subjectId = job.subjectId,
                            topicId = job.topicId,
                            paperName = paper.displayName,
                            questionLabel = item.label,
                            topicGuess = safeTopicGuess,
                            qFromPage = 1,
                            qToPage = activeQDoc.pageCount.coerceAtLeast(1),
                            memoFromPage = null,
                            memoToPage = null,
                            confidence = if (missingOutlineNotice != null) {
                                AiImportResultEntity.CONFIDENCE_MEDIUM
                            } else {
                                item.confidence.ifBlank { AiImportResultEntity.CONFIDENCE_HIGH }
                            },
                            reason = item.reason.ifBlank { "Check pages: Label not found" },
                            needsCheck = true,
                            checkMessage = if (missingOutlineNotice != null) "Check cut" else "Check pages: Label '${item.label}' not found",
                            status = AiImportResultEntity.STATUS_PENDING,
                            trimTop = 0f,
                            trimBottom = 1f,
                            memoTrimTop = 0f,
                            memoTrimBottom = 1f,
                            qStartLine = "",
                            qStartYPercent = 0.0,
                            qNextLine = null,
                            qEndYPercent = 100.0,
                            qStartYFraction = 0f,
                            qEndYFraction = 1f,
                            memoStartLine = null,
                            memoStartYPercent = null,
                            memoNextLine = null,
                            memoEndYPercent = null,
                            memoStartYFraction = 0f,
                            memoEndYFraction = 1f,
                            hasPageError = true,
                            isCutUncertain = true,
                            qCutPreviewPath = null,
                            memoCutPreviewPath = null,
                            qStartLineId = null,
                            qNextLineId = null,
                            memoStartLineId = null,
                            memoNextLineId = null,
                            isWholePages = !cutAutomatically,
                            numberingNotice = null,
                            outlineNotice = missingOutlineNotice,
                            ocrTag = null,
                            requestText = requestText
                        )
                    )
                } else {
                    qSpans.forEachIndexed { qIdx, rawQSpan ->
                        val qSpan = AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
                            doc = activeQDoc,
                            span = rawQSpan,
                            targetLabel = item.label,
                            cutAutomatically = cutAutomatically
                        )
                        val rawMSpan = mSpans.getOrElse(qIdx) { mSpans.firstOrNull() }
                        val mSpan = if (rawMSpan != null && activeMDoc != null) {
                            AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
                                doc = activeMDoc!!,
                                span = rawMSpan,
                                targetLabel = item.label,
                                cutAutomatically = cutAutomatically
                            )
                        } else {
                            null
                        }
                        val memoNotFound = hasMemo && mSpan == null

                        val qFrom = qSpan.startPage
                        val qTo = qSpan.endPage
                        val mFrom = mSpan?.startPage
                        val mTo = mSpan?.endPage

                        val qTrimResult = if (cutAutomatically && qRenderer != null) {
                            if (trimEmptySpaceAuto) {
                                AiPdfCutLocator.computeSmartStrandTrim(
                                    renderer = qRenderer,
                                    doc = activeQDoc,
                                    startPage = qFrom,
                                    endPage = qTo,
                                    startYFraction = qSpan.startYFraction,
                                    endYFraction = qSpan.endYFraction,
                                    startLineId = qSpan.startLine.id,
                                    nextLineId = qSpan.nextLine?.id
                                )
                            } else {
                                val (t, b) = AiPdfCutLocator.computeCombinedStrandTrimFractions(
                                    renderer = qRenderer,
                                    startPage = qFrom,
                                    endPage = qTo,
                                    startYFraction = qSpan.startYFraction,
                                    endYFraction = qSpan.endYFraction
                                )
                                AiPdfCutLocator.SmartStrandTrimResult(t, b, qSpan.startYFraction, qSpan.endYFraction, false, null)
                            }
                        } else {
                            AiPdfCutLocator.SmartStrandTrimResult(0f, 1f, 0f, 1f, false, null)
                        }

                        val mTrimResult = if (cutAutomatically && mRenderer != null && mSpan != null && mFrom != null && mTo != null && activeMDoc != null) {
                            if (trimEmptySpaceAuto) {
                                AiPdfCutLocator.computeSmartStrandTrim(
                                    renderer = mRenderer,
                                    doc = activeMDoc!!,
                                    startPage = mFrom,
                                    endPage = mTo,
                                    startYFraction = mSpan.startYFraction,
                                    endYFraction = mSpan.endYFraction,
                                    startLineId = mSpan.startLine.id,
                                    nextLineId = mSpan.nextLine?.id
                                )
                            } else {
                                val (t, b) = AiPdfCutLocator.computeCombinedStrandTrimFractions(
                                    renderer = mRenderer,
                                    startPage = mFrom,
                                    endPage = mTo,
                                    startYFraction = mSpan.startYFraction,
                                    endYFraction = mSpan.endYFraction
                                )
                                AiPdfCutLocator.SmartStrandTrimResult(t, b, mSpan.startYFraction, mSpan.endYFraction, false, null)
                            }
                        } else {
                            AiPdfCutLocator.SmartStrandTrimResult(0f, 1f, 0f, 1f, false, null)
                        }

                        val qTrimTop = if (qTrimResult.isUncertain) 0f else qTrimResult.topTrimFraction
                        val qTrimBottom = if (qTrimResult.isUncertain) 1f else qTrimResult.bottomTrimFraction
                        val mTrimTop = if (mTrimResult.isUncertain) 0f else mTrimResult.topTrimFraction
                        val mTrimBottom = if (mTrimResult.isUncertain) 1f else mTrimResult.bottomTrimFraction
                        val trimUncertain = qTrimResult.isUncertain || mTrimResult.isUncertain

                        val numberingReport = if (activeMDoc != null && mSpan != null) {
                            AiNumberingChecker.checkResultNumbering(
                                qDoc = activeQDoc,
                                qStartLineId = qSpan.startLine.id,
                                qNextLineId = qSpan.nextLine?.id,
                                mDoc = activeMDoc!!,
                                mStartLineId = mSpan.startLine.id,
                                mNextLineId = mSpan.nextLine?.id
                            )
                        } else {
                            NumberingCheckReport()
                        }

                        val outlineNotice = AiQuestionFinder.detectOutlineGapNotice(qOutline, qSpan.label)
                        val refSuggestion = AiQuestionFinder.findOutsideReference(
                            qDoc = activeQDoc,
                            startLineId = qSpan.startLine.id,
                            nextLineId = qSpan.nextLine?.id,
                            cutFromPage = qFrom,
                            cutToPage = qTo,
                            extraPages = emptyList()
                        )
                        val foreignWarning = listOfNotNull(
                            qSpan.uncertainReason?.takeIf { it.startsWith("Contains Question ") },
                            mSpan?.uncertainReason?.takeIf { it.startsWith("Contains Question ") }
                        ).firstOrNull()

                        val needsCheck = foreignWarning != null ||
                            memoNotFound ||
                            qSpan.isCutUncertain ||
                            (mSpan?.isCutUncertain == true) ||
                            outlineNotice != null ||
                            trimUncertain
                        val checkMessage = when {
                            foreignWarning != null -> foreignWarning
                            memoNotFound -> "Memo not found"
                            outlineNotice != null -> "Check cut"
                            qSpan.isCutUncertain -> qSpan.uncertainReason ?: "Check cut"
                            mSpan?.isCutUncertain == true -> mSpan.uncertainReason ?: "Check cut"
                            trimUncertain -> "Check trim"
                            else -> null
                        }

                        val finalConfidence = when {
                            foreignWarning != null -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            qSpan.label.contains(" of ") -> AiImportResultEntity.CONFIDENCE_MEDIUM
                            (numberingReport.hasIssues || outlineNotice != null) &&
                                item.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true) ->
                                AiImportResultEntity.CONFIDENCE_MEDIUM
                            else -> item.confidence
                        }

                        val usedTesseractHere = foundQWithTesseract || foundMWithTesseract ||
                            activeQDoc.pages.any { it.pageNumber in qFrom..qTo && it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT } ||
                            (mFrom != null && mTo != null && activeMDoc?.pages?.any {
                                it.pageNumber in mFrom..mTo && it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT
                            } == true)

                        list.add(
                            AiImportResultEntity(
                                jobId = job.id,
                                paperItemId = paper.id,
                                subjectId = job.subjectId,
                                topicId = job.topicId,
                                paperName = paper.displayName,
                                questionLabel = qSpan.label,
                                topicGuess = safeTopicGuess,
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
                                qStartLine = qSpan.startLine.id,
                                qStartYPercent = 0.0,
                                qNextLine = qSpan.nextLine?.id,
                                qEndYPercent = 100.0,
                                qStartYFraction = qSpan.startYFraction,
                                qEndYFraction = qSpan.endYFraction,
                                memoStartLine = mSpan?.startLine?.id,
                                memoStartYPercent = null,
                                memoNextLine = mSpan?.nextLine?.id,
                                memoEndYPercent = null,
                                memoStartYFraction = mSpan?.startYFraction ?: 0f,
                                memoEndYFraction = mSpan?.endYFraction ?: 1f,
                                hasPageError = false,
                                isCutUncertain = foreignWarning != null || qSpan.isCutUncertain || (mSpan?.isCutUncertain == true) || outlineNotice != null || trimUncertain,
                                qCutPreviewPath = null,
                                memoCutPreviewPath = null,
                                qStartLineId = qSpan.startLine.id,
                                qNextLineId = qSpan.nextLine?.id,
                                memoStartLineId = mSpan?.startLine?.id,
                                memoNextLineId = mSpan?.nextLine?.id,
                                isWholePages = !cutAutomatically,
                                numberingNotice = numberingReport.notice,
                                outlineNotice = outlineNotice,
                                referenceNotice = refSuggestion?.let {
                                    "This question uses ${it.refName} on page ${it.pageNumber}. Add page ${it.pageNumber}?"
                                },
                                suggestedRefPage = refSuggestion?.pageNumber,
                                ocrTag = if (usedTesseractHere) "Read by Tesseract" else null,
                                requestText = requestText
                            )
                        )
                    }
                }
            }
            list
        } finally {
            qRenderer?.close()
            mRenderer?.close()
        }

        if (activeQDoc !== qDoc) {
            aiImportDao.updatePaperOutlineSummary(
                paper.id,
                AiQuestionFinder.formatOutlineSummary(AiQuestionFinder.extractPaperOutline(activeQDoc))
            )
        }
        if (entities.any { it.needsCheck && (it.hasPageError || it.outlineNotice != null || it.checkMessage?.contains("not found", ignoreCase = true) == true) }) {
            AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(
                context,
                languageHasNoTesseractFile = AiQuestionFinder.usesLanguageWithoutTesseractFile(activeQDoc, paper.displayName)
            )
        }

        val existingAccepted = if (paper.retryCount > 0) {
            aiImportDao.getAcceptedResultsForPaperSync(paper.id)
        } else {
            emptyList()
        }
        val filteredEntities = if (existingAccepted.isEmpty()) {
            entities
        } else {
            entities.filter { candidate ->
                existingAccepted.none { accepted ->
                    AiQuestionFinder.matchesRequestedResult(accepted, candidate.requestText ?: candidate.questionLabel)
                }
            }
        }
        if (filteredEntities.isNotEmpty()) {
            aiImportDao.insertResults(filteredEntities)
        }
        return Triple(activeQDoc, activeMDoc, anyResultFoundByTesseract)
    }

    private fun openRendererOrNull(paths: List<String>, isPdf: Boolean, titleOverride: String? = null): DocumentRenderer? {
        if (paths.isEmpty()) return null
        val renderer = DocumentRenderer(context)
        val load = renderer.openFromCachedPaths(paths, isPdfHint = isPdf, titleOverride = titleOverride)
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
            val extraPages = result.getExtraQuestionPages()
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
                    deduplicateExisting = false,
                    titleOverride = paper.displayName,
                    extraPages = extraPages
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
                    deduplicateExisting = false,
                    titleOverride = paper.memoDisplayName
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
        val extraPages = result.getExtraQuestionPages()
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
                deduplicateExisting = false,
                extraPages = extraPages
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

    suspend fun addReferencePageToResult(
        resultId: Long,
        pageNumber: Int
    ): Result<AiImportResultEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val result = aiImportDao.getResultByIdSync(resultId)
                ?: throw IllegalStateException("Result not found.")
            val paper = aiImportDao.getPaperByIdSync(result.paperItemId)
                ?: throw IllegalStateException("Source paper not found.")
            if (pageNumber < 1 || (paper.questionPageCount > 0 && pageNumber > paper.questionPageCount)) {
                throw IllegalArgumentException("Page $pageNumber is outside paper bounds.")
            }

            val updatedExtra = (result.getExtraQuestionPages() + pageNumber).distinct().sorted()
            val qFiles = paper.getQuestionPaths().map { File(it) }
            val qDoc = runCatching {
                AiPdfCutLocator.readOrLoadCachedDocument(
                    context = context,
                    dao = aiImportDao,
                    files = qFiles,
                    isPdf = paper.questionIsPdf
                )
            }.getOrNull()
            val nextRef = qDoc?.let {
                AiQuestionFinder.findOutsideReference(
                    qDoc = it,
                    startLineId = result.qStartLineId,
                    nextLineId = result.qNextLineId,
                    cutFromPage = result.qFromPage,
                    cutToPage = result.qToPage,
                    extraPages = updatedExtra
                )
            }
            val nextRefNotice = nextRef?.let {
                "This question uses ${it.refName} on page ${it.pageNumber}. Add page ${it.pageNumber}?"
            }
            val csv = updatedExtra.joinToString(",").takeIf { it.isNotBlank() }
            val updatedEntity = result.copy(
                extraQuestionPagesCsv = csv,
                referenceNotice = nextRefNotice,
                suggestedRefPage = nextRef?.pageNumber,
                trimTop = 0f,
                trimBottom = 1f,
                qCutPreviewPath = null
            )
            aiImportDao.updateResult(updatedEntity)
            updatedEntity
        }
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
            val extraPages = if (!forMemo) result.getExtraQuestionPages() else emptyList()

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
                deduplicateExisting = false,
                extraPages = extraPages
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
        val extraPages = if (!forMemo) result.getExtraQuestionPages() else emptyList()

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
            isWholePages = result.isWholePages,
            extraPages = extraPages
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
        isWholePages: Boolean,
        extraPages: List<Int> = emptyList()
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
            val tTop = trimTop.coerceIn(0f, 0.99f)
            val tBottom = trimBottom.coerceIn((tTop + 0.01f).coerceAtMost(1f), 1f)
            val hasCombinedTrim = tTop > 0.001f || tBottom < 0.999f
            val hasPageLevelCut = !isWholePages && !hasCombinedTrim && (startYFraction > 0.001f || endYFraction < 0.999f)
            val fragments = if (hasPageLevelCut || extraPages.isNotEmpty()) {
                AiPdfCutLocator.buildPageFragmentsForCutAndExtraPages(
                    startPage = fromPage,
                    endPage = toPage,
                    startYFraction = if (hasPageLevelCut) startYFraction else 0f,
                    endYFraction = if (hasPageLevelCut) endYFraction else 1f,
                    extraPages = extraPages,
                    maxPageCount = renderer.pageCount
                )
            } else {
                validIndices.map { CropFragment(pageIndex = it) }
            }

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
                autoTrimMargins = false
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
        acceptMutex.withLock {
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
            val hasInvalidQuestionBounds = paper.questionPageCount <= 0 ||
                result.qFromPage < 1 ||
                result.qToPage > paper.questionPageCount ||
                result.qFromPage > result.qToPage
            val hasInvalidMemoBounds = if (result.memoFromPage != null || result.memoToPage != null) {
                !hasMemo ||
                    paper.memoPageCount <= 0 ||
                    result.memoFromPage == null ||
                    result.memoToPage == null ||
                    result.memoFromPage < 1 ||
                    result.memoToPage > paper.memoPageCount ||
                    result.memoFromPage > result.memoToPage
            } else {
                false
            }
            if (result.hasPageError || hasInvalidQuestionBounds || hasInvalidMemoBounds) {
                onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = 0, total = 1))
                return@withContext AcceptAiResultOutcome.NeedsCheckBlocked(
                    result.checkMessage ?: "Check pages before accepting this question."
                )
            }

            val vaultDir = StorageManager.getVaultDir(context)
            val quality = StorageSettings.getQuality(context)
            val extraPages = result.getExtraQuestionPages()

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
                deduplicateExisting = true,
                extraPages = extraPages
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
    }

    suspend fun acceptAllHighConfidence(
        subjectId: Long,
        jobId: Long? = null,
        questionLabelFilter: String? = null,
        onProgress: ((AiAcceptProgress) -> Unit)? = null
    ): BulkAcceptReport = withContext(Dispatchers.IO) {
        val rawPending = if (jobId != null) {
            aiImportDao.getPendingResultsForJobSync(jobId)
        } else {
            val jobList = aiImportDao.getJobsForSubjectSync(subjectId)
            jobList.flatMap { aiImportDao.getPendingResultsForJobSync(it.id) }
        }
        val allPending = if (questionLabelFilter.isNullOrBlank()) {
            rawPending
        } else {
            rawPending.filter { AiQuestionFinder.matchesRequestedResult(it, questionLabelFilter) }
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

    /**
     * Saves every pending result of a job in one go, each into the topic chosen for its
     * question label. Results that still need a page check are skipped.
     */
    suspend fun saveAllPendingToTopics(
        jobId: Long,
        topicByLabel: Map<String, Long>,
        joinSameTopic: Boolean,
        onProgress: ((AiAcceptProgress) -> Unit)? = null
    ): BulkAcceptReport = withContext(Dispatchers.IO) {
        val pending = aiImportDao.getPendingResultsForJobSync(jobId)
        val total = pending.size
        var accepted = 0
        var duplicates = 0
        var needsCheck = 0
        var failed = 0

        val ready = pending.filter { !it.needsCheck && !it.hasPageError }
        needsCheck = pending.size - ready.size
        ready.forEach { item ->
            topicByLabel[item.questionLabel]?.let { aiImportDao.updateResultTopic(item.id, it) }
        }

        // Only questions from the same paper bound for the same topic can share a card.
        val groups: List<List<AiImportResultEntity>> = if (joinSameTopic) {
            ready.groupBy { it.paperItemId to (topicByLabel[it.questionLabel] ?: it.topicId) }
                .values.map { group ->
                    group.sortedWith(compareBy({ it.qFromPage }, { it.qStartYFraction }, { it.questionLabel }))
                }
        } else {
            ready.map { listOf(it) }
        }

        var done = 0
        for (group in groups) {
            onProgress?.invoke(
                AiAcceptProgress(
                    isRunning = true,
                    processed = done,
                    total = total,
                    currentLabel = "Saving ${group.joinToString { it.questionLabel }}"
                )
            )
            val outcome = if (group.size == 1) {
                acceptResult(group.first().id, allowDuplicate = false)
            } else {
                acceptJoined(group.map { it.id })
            }
            when (outcome) {
                is AcceptAiResultOutcome.Saved -> accepted += group.size
                is AcceptAiResultOutcome.DuplicateDetected -> duplicates += group.size
                is AcceptAiResultOutcome.NeedsCheckBlocked -> needsCheck += group.size
                is AcceptAiResultOutcome.Failed -> failed += group.size
            }
            done += group.size
        }
        onProgress?.invoke(AiAcceptProgress(isRunning = false, processed = total, total = total, currentLabel = "Saved $accepted questions"))
        BulkAcceptReport(
            acceptedCount = accepted,
            skippedDuplicateCount = duplicates,
            skippedNeedsCheckCount = needsCheck,
            failedCount = failed
        )
    }

    /** Saves several results of one paper as a single question card, in the order given. */
    private suspend fun acceptJoined(resultIds: List<Long>): AcceptAiResultOutcome = acceptMutex.withLock {
        val results = resultIds.mapNotNull { aiImportDao.getResultByIdSync(it) }
        val first = results.firstOrNull()
            ?: return@withLock AcceptAiResultOutcome.Failed("Result no longer exists.")
        val paper = aiImportDao.getPaperByIdSync(first.paperItemId)
            ?: return@withLock AcceptAiResultOutcome.Failed("Source paper files could not be found.")
        val hasMemo = paper.memoPageCount > 0 && paper.getMemoPaths().isNotEmpty()
        val vaultDir = StorageManager.getVaultDir(context)
        val quality = StorageSettings.getQuality(context).webpQuality
        val tempDir = File(context.cacheDir, "ai_join_${first.id}").apply { mkdirs() }

        try {
            val questionParts = mutableListOf<String>()
            val memoParts = mutableListOf<String>()
            for (result in results) {
                val question = stitchFromCutOrTrim(
                    paths = paper.getQuestionPaths(),
                    isPdf = paper.questionIsPdf,
                    fromPage = result.qFromPage,
                    toPage = result.qToPage,
                    startYFraction = result.qStartYFraction,
                    endYFraction = result.qEndYFraction,
                    trimTop = result.trimTop,
                    trimBottom = result.trimBottom,
                    targetDir = tempDir,
                    prefix = "q${result.id}",
                    quality = quality,
                    deduplicateExisting = false,
                    extraPages = result.getExtraQuestionPages()
                )
                questionParts.add(
                    question.result?.filePath
                        ?: return@withLock AcceptAiResultOutcome.Failed(
                            question.errorReason ?: "Could not cut question pages."
                        )
                )
                val memoFrom = result.memoFromPage
                val memoTo = result.memoToPage
                if (hasMemo && memoFrom != null && memoTo != null) {
                    val memo = stitchFromCutOrTrim(
                        paths = paper.getMemoPaths(),
                        isPdf = paper.memoIsPdf,
                        fromPage = memoFrom,
                        toPage = memoTo,
                        startYFraction = result.memoStartYFraction,
                        endYFraction = result.memoEndYFraction,
                        trimTop = result.memoTrimTop,
                        trimBottom = result.memoTrimBottom,
                        targetDir = tempDir,
                        prefix = "a${result.id}",
                        quality = quality,
                        deduplicateExisting = false
                    )
                    memo.result?.filePath?.let { memoParts.add(it) }
                }
            }

            val joined = PageStitcher.joinSavedStrands(questionParts, vaultDir, "q", quality)
            val saved = joined.result
                ?: return@withLock AcceptAiResultOutcome.Failed(joined.errorReason ?: "Could not join the questions.")
            vaultRepository.findDuplicateQuestionInTopic(topicId = first.topicId, candidateHash = saved.sha256Hash)
                ?.let { return@withLock AcceptAiResultOutcome.DuplicateDetected(it) }
            val memoPath = if (memoParts.isEmpty()) {
                null
            } else {
                PageStitcher.joinSavedStrands(memoParts, vaultDir, "a", quality).result?.filePath
                    ?: return@withLock AcceptAiResultOutcome.Failed("Could not join the memos.")
            }

            val savedId = runCatching {
                vaultRepository.insertQuestion(
                    topicId = first.topicId,
                    questionImagePath = saved.filePath,
                    answerImagePath = memoPath,
                    label = null,
                    isFavourite = false,
                    subjectId = first.subjectId,
                    marks = null,
                    paperYear = null,
                    paperType = null
                )
            }.getOrElse { err ->
                return@withLock AcceptAiResultOutcome.Failed(err.localizedMessage ?: "Could not save question to topic.")
            }
            results.forEach { aiImportDao.markResultAccepted(it.id, savedId) }
            AcceptAiResultOutcome.Saved(savedId)
        } finally {
            tempDir.deleteRecursively()
        }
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
        deduplicateExisting: Boolean,
        titleOverride: String? = null,
        extraPages: List<Int> = emptyList()
    ): com.example.data.util.StitchOutcome {
        val renderer = DocumentRenderer(context)
        return try {
            val load = renderer.openFromCachedPaths(paths, isPdfHint = isPdf, titleOverride = titleOverride)
            if (load !is DocumentLoadResult.Success) {
                val msg = (load as? DocumentLoadResult.Error)?.message ?: "Could not open stored paper file."
                return com.example.data.util.StitchOutcome(errorReason = msg)
            }
            val validIndices = ((fromPage - 1)..(toPage - 1)).filter { it in 0 until renderer.pageCount }
            if (validIndices.isEmpty()) {
                return com.example.data.util.StitchOutcome(errorReason = "Selected pages are outside document bounds.")
            }
            val tTop = trimTop.coerceIn(0f, 0.99f)
            val tBottom = trimBottom.coerceIn((tTop + 0.01f).coerceAtMost(1f), 1f)
            val hasCombinedTrim = tTop > 0.001f || tBottom < 0.999f
            val hasPageLevelCut = !hasCombinedTrim && (startYFraction > 0.001f || endYFraction < 0.999f)
            if (hasPageLevelCut || extraPages.isNotEmpty()) {
                val fragments = AiPdfCutLocator.buildPageFragmentsForCutAndExtraPages(
                    startPage = fromPage,
                    endPage = toPage,
                    startYFraction = if (hasPageLevelCut) startYFraction else 0f,
                    endYFraction = if (hasPageLevelCut) endYFraction else 1f,
                    extraPages = extraPages,
                    maxPageCount = renderer.pageCount
                )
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
                    topTrimFraction = tTop,
                    bottomTrimFraction = tBottom,
                    quality = quality,
                    deduplicateExisting = deduplicateExisting,
                    autoTrimMargins = false
                )
            }
        } finally {
            renderer.close()
        }
    }

    private fun encodeLabelsJson(items: List<GeminiLocateItem>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("label", item.label)
                    put("topicGuess", item.topicGuess)
                    put("confidence", item.confidence)
                    put("reason", item.reason)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeCachedLabelsJson(json: String): List<GeminiLocateItem> {
        return runCatching {
            val arr = JSONArray(json)
            val list = mutableListOf<GeminiLocateItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    GeminiLocateItem(
                        label = obj.optString("label", "Question"),
                        topicGuess = obj.optString("topicGuess", ""),
                        confidence = obj.optString("confidence", "medium"),
                        reason = obj.optString("reason", "")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}

sealed interface JobQueueExecutionOutcome {
    data object Done : JobQueueExecutionOutcome
    data object RetryWhenNetworkAvailable : JobQueueExecutionOutcome
    data class DailyQuotaPaused(val resumeAtEpochMs: Long) : JobQueueExecutionOutcome
}

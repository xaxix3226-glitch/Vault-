package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.AiCachedDocumentEntity
import com.example.data.local.entity.AiCachedGeminiRequestEntity
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiImportDao {

    // ---------------- Jobs ----------------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: AiImportJobEntity): Long

    @Update
    suspend fun updateJob(job: AiImportJobEntity)

    @Query("SELECT * FROM ai_import_jobs WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY createdAt DESC, id DESC")
    fun getJobsForSubject(subjectId: Long): Flow<List<AiImportJobEntity>>

    @Query("SELECT * FROM ai_import_jobs WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY createdAt DESC, id DESC")
    suspend fun getJobsForSubjectSync(subjectId: Long): List<AiImportJobEntity>

    @Query("SELECT * FROM ai_import_jobs WHERE deletedAt IS NULL ORDER BY createdAt ASC, id ASC")
    suspend fun getAllActiveJobsSync(): List<AiImportJobEntity>

    @Query("SELECT * FROM ai_import_jobs WHERE deletedAt IS NOT NULL")
    fun getDeletedJobs(): Flow<List<AiImportJobEntity>>

    @Query("SELECT * FROM ai_import_jobs")
    suspend fun getAllJobsIncludingTrashSync(): List<AiImportJobEntity>

    @Query("SELECT * FROM ai_import_jobs WHERE id = :jobId AND deletedAt IS NULL LIMIT 1")
    fun getJobById(jobId: Long): Flow<AiImportJobEntity?>

    @Query("SELECT * FROM ai_import_jobs WHERE id = :jobId AND deletedAt IS NULL LIMIT 1")
    suspend fun getJobByIdSync(jobId: Long): AiImportJobEntity?

    @Query("SELECT * FROM ai_import_jobs WHERE id = :jobId LIMIT 1")
    suspend fun getJobByIdIncludingTrashSync(jobId: Long): AiImportJobEntity?

    /**
     * Global FIFO runnable queue across ALL subjects in exact creation order (`createdAt ASC, id ASC`).
     */
    @Query(
        "SELECT * FROM ai_import_jobs " +
            "WHERE deletedAt IS NULL AND isCancelled = 0 " +
            "AND status IN ('QUEUED', 'RUNNING', 'PAUSED_NETWORK') " +
            "ORDER BY createdAt ASC, id ASC"
    )
    suspend fun getRunnableJobsSync(): List<AiImportJobEntity>

    @Query(
        "SELECT COUNT(*) FROM ai_import_jobs " +
            "WHERE deletedAt IS NULL AND isCancelled = 0 " +
            "AND status IN ('QUEUED', 'RUNNING', 'PAUSED_NETWORK')"
    )
    fun getRunnableJobCount(): Flow<Int>

    /**
     * Jobs currently paused for daily Gemini quota whose local text/OCR reading can still proceed offline.
     */
    @Query(
        "SELECT * FROM ai_import_jobs " +
            "WHERE deletedAt IS NULL AND isCancelled = 0 " +
            "AND status IN ('PAUSED_DAILY', 'PAUSED_QUOTA') " +
            "ORDER BY createdAt ASC, id ASC"
    )
    suspend fun getDailyPausedJobsSync(): List<AiImportJobEntity>

    @Query(
        "SELECT * FROM ai_import_jobs " +
            "WHERE deletedAt IS NULL AND isCancelled = 0 " +
            "AND status = 'PAUSED_KEY' " +
            "ORDER BY createdAt ASC, id ASC"
    )
    suspend fun getKeyPausedJobsSync(): List<AiImportJobEntity>

    @Query(
        "UPDATE ai_import_jobs " +
            "SET status = :status, statusMessage = :statusMessage, updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun updateJobStatus(
        jobId: Long,
        status: String,
        statusMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE ai_import_jobs " +
            "SET status = :status, statusMessage = :statusMessage, pauseRequested = 0, " +
            "pausedUntilEpochMs = :pausedUntilEpochMs, updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun updateJobStatusFull(
        jobId: Long,
        status: String,
        statusMessage: String?,
        pausedUntilEpochMs: Long? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE ai_import_jobs SET pauseRequested = :requested, updatedAt = :updatedAt WHERE id = :jobId")
    suspend fun setJobPauseRequested(
        jobId: Long,
        requested: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE ai_import_jobs " +
            "SET modelId = :modelId, updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun updateJobModelId(
        jobId: Long,
        modelId: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE ai_import_jobs " +
            "SET completedPapers = :completedPapers, updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun updateJobCompletedPapers(
        jobId: Long,
        completedPapers: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "UPDATE ai_import_jobs " +
            "SET savedFullPapersCount = :savedCount, skippedFullPapersCount = :skippedCount, updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun updateJobFullPaperSaveSummary(
        jobId: Long,
        savedCount: Int,
        skippedCount: Int,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        "SELECT DISTINCT jobId FROM ai_import_papers " +
            "WHERE saveAsFullPaper = 1 AND (fullPaperSaveStatus IS NULL OR fullPaperSaveStatus = 'PENDING') " +
            "AND jobId IN (SELECT id FROM ai_import_jobs WHERE deletedAt IS NULL AND isCancelled = 0)"
    )
    suspend fun getJobIdsWithPendingFullPaperSavesSync(): List<Long>

    @Query(
        "UPDATE ai_import_jobs " +
            "SET isCancelled = 1, pauseRequested = 0, pausedUntilEpochMs = NULL, " +
            "status = 'CANCELLED', statusMessage = 'Cancelled', updatedAt = :updatedAt " +
            "WHERE id = :jobId"
    )
    suspend fun cancelJob(jobId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE ai_import_jobs SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :jobId")
    suspend fun softDeleteJobById(jobId: Long, deletedAt: Long = System.currentTimeMillis())

    @Query("UPDATE ai_import_jobs SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteJobsForSubject(subjectId: Long, deletedAt: Long = System.currentTimeMillis())

    @Query("UPDATE ai_import_jobs SET deletedAt = NULL WHERE id = :jobId")
    suspend fun restoreJobById(jobId: Long)

    @Query("UPDATE ai_import_jobs SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreJobsForSubject(subjectId: Long)

    @Query("DELETE FROM ai_import_jobs WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedJobs()

    @Query("DELETE FROM ai_import_jobs WHERE id = :jobId")
    suspend fun deleteJobById(jobId: Long)

    // ---------------- Papers ----------------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPapers(papers: List<AiImportPaperEntity>): List<Long>

    @Query("SELECT * FROM ai_import_papers WHERE jobId = :jobId ORDER BY sortOrder ASC, id ASC")
    fun getPapersForJob(jobId: Long): Flow<List<AiImportPaperEntity>>

    @Query("SELECT * FROM ai_import_papers WHERE jobId = :jobId ORDER BY sortOrder ASC, id ASC")
    suspend fun getPapersForJobSync(jobId: Long): List<AiImportPaperEntity>

    @Query("SELECT * FROM ai_import_papers WHERE id = :paperId LIMIT 1")
    suspend fun getPaperByIdSync(paperId: Long): AiImportPaperEntity?

    @Query(
        "SELECT * FROM ai_import_papers " +
            "WHERE jobId IN (SELECT id FROM ai_import_jobs WHERE subjectId = :subjectId AND deletedAt IS NULL) " +
            "ORDER BY sortOrder ASC, id ASC"
    )
    fun getPapersForSubject(subjectId: Long): Flow<List<AiImportPaperEntity>>

    @Query("UPDATE ai_import_papers SET status = :status, errorMessage = :errorMessage, notes = :notes WHERE id = :paperId")
    suspend fun updatePaperStatus(
        paperId: Long,
        status: String,
        errorMessage: String? = null,
        notes: String? = null
    )

    @Query("UPDATE ai_import_papers SET status = :status, errorMessage = :errorMessage, notes = :notes, foundCount = :foundCount WHERE id = :paperId")
    suspend fun updatePaperStatusWithFound(
        paperId: Long,
        status: String,
        errorMessage: String? = null,
        notes: String? = null,
        foundCount: Int = 0
    )

    @Query("UPDATE ai_import_papers SET outlineSummary = :outlineSummary WHERE id = :paperId")
    suspend fun updatePaperOutlineSummary(paperId: Long, outlineSummary: String?)

    @Query("UPDATE ai_import_papers SET readEngineLabel = :readEngineLabel, secondsPerPage = :secondsPerPage WHERE id = :paperId")
    suspend fun updatePaperReadStats(
        paperId: Long,
        readEngineLabel: String?,
        secondsPerPage: Double?
    )

    @Query(
        "UPDATE ai_import_papers " +
            "SET fullPaperSaveStatus = :saveStatus, savedFullPaperId = :savedFullPaperId " +
            "WHERE id = :paperId"
    )
    suspend fun updatePaperFullPaperSaveState(
        paperId: Long,
        saveStatus: String?,
        savedFullPaperId: Long?
    )

    @Query(
        "UPDATE ai_import_papers SET saveAsFullPaper = 1, saveFolderId = :folderId, " +
            "fullPaperSaveStatus = 'PENDING' WHERE id = :paperId"
    )
    suspend fun requestFullPaperSave(paperId: Long, folderId: Long)

    @Query("UPDATE ai_import_papers SET retryCount = :retryCount WHERE id = :paperId")
    suspend fun updatePaperRetryCount(paperId: Long, retryCount: Int)

    @Query("UPDATE ai_import_papers SET status = 'WAITING', errorMessage = NULL, retryCount = retryCount + 1 WHERE id = :paperId")
    suspend fun resetPaperForRetry(paperId: Long)

    @Query("UPDATE ai_import_papers SET status = 'WAITING' WHERE jobId = :jobId AND status IN ('READING', 'ASKING_GEMINI')")
    suspend fun resetInFlightReadingPapers(jobId: Long)

    @Query("SELECT COUNT(*) FROM ai_import_papers WHERE jobId = :jobId AND status IN ('DONE', 'NOTHING_FOUND', 'NEEDS_CHECK')")
    suspend fun countProcessedPapersInJobSync(jobId: Long): Int

    // ---------------- Results ----------------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertResults(results: List<AiImportResultEntity>): List<Long>

    @Update
    suspend fun updateResult(result: AiImportResultEntity)

    @Query(
        "SELECT * FROM ai_import_results " +
            "WHERE subjectId = :subjectId AND status = 'PENDING' " +
            "AND jobId IN (SELECT id FROM ai_import_jobs WHERE deletedAt IS NULL) " +
            "ORDER BY jobId DESC, paperItemId ASC, id ASC"
    )
    fun getPendingResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>>

    @Query(
        "SELECT * FROM ai_import_results " +
            "WHERE jobId = :jobId AND status = 'PENDING' " +
            "ORDER BY paperItemId ASC, id ASC"
    )
    fun getPendingResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>>

    @Query(
        "SELECT * FROM ai_import_results " +
            "WHERE subjectId = :subjectId AND status = 'DISMISSED' " +
            "AND jobId IN (SELECT id FROM ai_import_jobs WHERE deletedAt IS NULL) " +
            "ORDER BY jobId DESC, paperItemId ASC, id ASC"
    )
    fun getDismissedResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>>

    @Query(
        "SELECT * FROM ai_import_results " +
            "WHERE jobId = :jobId AND status = 'DISMISSED' " +
            "ORDER BY paperItemId ASC, id ASC"
    )
    fun getDismissedResultsForJob(jobId: Long): Flow<List<AiImportResultEntity>>

    @Query(
        "SELECT * FROM ai_import_results " +
            "WHERE subjectId = :subjectId " +
            "AND jobId IN (SELECT id FROM ai_import_jobs WHERE deletedAt IS NULL) " +
            "ORDER BY jobId DESC, paperItemId ASC, id ASC"
    )
    fun getAllResultsForSubject(subjectId: Long): Flow<List<AiImportResultEntity>>

    @Query(
        "SELECT COUNT(*) FROM ai_import_results " +
            "WHERE subjectId = :subjectId AND status = 'PENDING' " +
            "AND jobId IN (SELECT id FROM ai_import_jobs WHERE deletedAt IS NULL)"
    )
    fun getPendingResultCountForSubject(subjectId: Long): Flow<Int>

    @Query("SELECT * FROM ai_import_results WHERE jobId = :jobId AND status = 'PENDING'")
    suspend fun getPendingResultsForJobSync(jobId: Long): List<AiImportResultEntity>

    @Query("SELECT * FROM ai_import_results WHERE jobId = :jobId")
    suspend fun getAllResultsForJobSync(jobId: Long): List<AiImportResultEntity>

    @Query("SELECT * FROM ai_import_results WHERE id = :resultId LIMIT 1")
    suspend fun getResultByIdSync(resultId: Long): AiImportResultEntity?

    @Query(
        "UPDATE ai_import_results " +
            "SET qFromPage = :qFrom, qToPage = :qTo, memoFromPage = :memoFrom, memoToPage = :memoTo, " +
            "needsCheck = :needsCheck, checkMessage = :checkMessage, hasPageError = :hasPageError, " +
            "isCutUncertain = :isCutUncertain, qStartYFraction = 0.0, qEndYFraction = 1.0, " +
            "memoStartYFraction = 0.0, memoEndYFraction = 1.0, " +
            "trimTop = 0.0, trimBottom = 1.0, memoTrimTop = 0.0, memoTrimBottom = 1.0, " +
            "qCutPreviewPath = :qCutPreviewPath, memoCutPreviewPath = :memoCutPreviewPath " +
            "WHERE id = :resultId"
    )
    suspend fun updateResultPages(
        resultId: Long,
        qFrom: Int,
        qTo: Int,
        memoFrom: Int?,
        memoTo: Int?,
        needsCheck: Boolean,
        checkMessage: String?,
        hasPageError: Boolean = needsCheck,
        isCutUncertain: Boolean = false,
        qCutPreviewPath: String? = null,
        memoCutPreviewPath: String? = null
    )

    @Query(
        "UPDATE ai_import_results " +
            "SET qCutPreviewPath = :qCutPreviewPath, memoCutPreviewPath = :memoCutPreviewPath " +
            "WHERE id = :resultId"
    )
    suspend fun updateResultCutPreviews(
        resultId: Long,
        qCutPreviewPath: String?,
        memoCutPreviewPath: String?
    )

    @Query("UPDATE ai_import_results SET qCutPreviewPath = :path WHERE id = :resultId")
    suspend fun updateQuestionCutPreviewPath(resultId: Long, path: String?)

    @Query("UPDATE ai_import_results SET memoCutPreviewPath = :path WHERE id = :resultId")
    suspend fun updateMemoCutPreviewPath(resultId: Long, path: String?)

    @Query(
        "UPDATE ai_import_results " +
            "SET trimTop = :qTrimTop, trimBottom = :qTrimBottom, " +
            "memoTrimTop = :memoTrimTop, memoTrimBottom = :memoTrimBottom, " +
            "qStartYFraction = 0.0, qEndYFraction = 1.0, " +
            "memoStartYFraction = 0.0, memoEndYFraction = 1.0, " +
            "qCutPreviewPath = :qCutPreviewPath, memoCutPreviewPath = :memoCutPreviewPath " +
            "WHERE id = :resultId"
    )
    suspend fun updateResultTrim(
        resultId: Long,
        qTrimTop: Float,
        qTrimBottom: Float,
        memoTrimTop: Float,
        memoTrimBottom: Float,
        qCutPreviewPath: String? = null,
        memoCutPreviewPath: String? = null
    )

    @Query(
        "UPDATE ai_import_results " +
            "SET extraQuestionPagesCsv = :extraPagesCsv, referenceNotice = :referenceNotice, " +
            "suggestedRefPage = :suggestedRefPage, qCutPreviewPath = NULL " +
            "WHERE id = :resultId"
    )
    suspend fun updateResultExtraQuestionPages(
        resultId: Long,
        extraPagesCsv: String?,
        referenceNotice: String?,
        suggestedRefPage: Int?
    )

    @Query("UPDATE ai_import_results SET topicId = :topicId WHERE id = :resultId")
    suspend fun updateResultTopic(resultId: Long, topicId: Long)

    @Query("UPDATE ai_import_results SET status = 'ACCEPTED', savedQuestionId = :savedQuestionId WHERE id = :resultId")
    suspend fun markResultAccepted(resultId: Long, savedQuestionId: Long)

    @Query("UPDATE ai_import_results SET status = 'DISMISSED' WHERE id = :resultId")
    suspend fun markResultDismissed(resultId: Long)

    @Query("UPDATE ai_import_results SET status = 'PENDING' WHERE id = :resultId")
    suspend fun restoreDismissedResult(resultId: Long)

    @Query("UPDATE ai_import_results SET status = 'DISMISSED' WHERE subjectId = :subjectId AND status = 'PENDING'")
    suspend fun dismissAllPendingForSubject(subjectId: Long)

    @Query("DELETE FROM ai_import_results WHERE subjectId = :subjectId AND status = 'DISMISSED'")
    suspend fun deleteAllDismissedForSubject(subjectId: Long)

    @Query("DELETE FROM ai_import_results WHERE jobId = :jobId AND status = 'DISMISSED'")
    suspend fun deleteAllDismissedForJob(jobId: Long)

    @Query("DELETE FROM ai_import_results WHERE id = :resultId")
    suspend fun deleteResultById(resultId: Long)

    @Query("DELETE FROM ai_import_results WHERE paperItemId = :paperId AND status != 'ACCEPTED'")
    suspend fun deleteNonAcceptedResultsForPaper(paperId: Long)

    @Query("SELECT * FROM ai_import_results WHERE paperItemId = :paperId AND status = 'ACCEPTED'")
    suspend fun getAcceptedResultsForPaperSync(paperId: Long): List<AiImportResultEntity>

    @Query("SELECT * FROM ai_import_results WHERE paperItemId = :paperId ORDER BY id ASC")
    suspend fun getAllResultsForPaperSync(paperId: Long): List<AiImportResultEntity>

    @Query("SELECT COUNT(*) FROM ai_import_results WHERE jobId = :jobId AND status = 'PENDING'")
    suspend fun countPendingResultsForJobSync(jobId: Long): Int

    // ---------------- Cached Extracted Lines ----------------
    @Query("SELECT * FROM ai_cached_documents WHERE contentHash = :contentHash LIMIT 1")
    suspend fun getCachedDocumentByHash(contentHash: String): AiCachedDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedDocument(doc: AiCachedDocumentEntity)

    // ---------------- Cached Gemini Labels ----------------
    @Query("SELECT * FROM ai_cached_gemini_requests WHERE paperHash = :paperHash AND requestText = :requestText LIMIT 1")
    suspend fun getCachedGeminiRequest(paperHash: String, requestText: String): AiCachedGeminiRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedGeminiRequest(entry: AiCachedGeminiRequestEntity)
}

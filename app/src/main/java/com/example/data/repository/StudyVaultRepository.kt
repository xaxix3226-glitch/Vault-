package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.MemoPairingMatcher
import com.example.data.local.AppDatabase
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.QuestionAttemptEntity
import com.example.data.local.entity.QuestionCompletionEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.CompressionQuality
import com.example.data.util.DoneMarkerDuration
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImportCacheManager
import com.example.data.util.ImportSessionManager
import com.example.data.util.MathTextStrandRenderer
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.NotePictureStorage
import com.example.data.util.PageStitcher
import com.example.data.util.PdfPrefsManager
import com.example.data.util.QuestionShareManager
import com.example.data.util.RecompressionReport
import com.example.data.util.ReferenceSheetStorage
import com.example.data.util.StorageManager
import com.example.data.util.StorageSettings
import com.example.data.util.StorageSummary
import com.example.data.util.TextNormalizationUtils
import com.example.data.util.TimerSettings
import com.example.ui.theme.firstUnusedColor
import com.example.ui.theme.pickFurthestUnusedColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.FileOutputStream

sealed interface PaperSlotSource {
    data class PdfUri(
        val uri: Uri,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource

    data class ImageUris(
        val uris: List<Uri>,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource

    data class TextStrand(
        val stagedWebpPath: String,
        val stagedCoverPath: String?,
        val rawText: String,
        val autoDetectMath: Boolean,
        val displayName: String,
        val sizeBytes: Long
    ) : PaperSlotSource
}

sealed interface SaveFullPaperOutcome {
    data class Saved(val paperId: Long, val folderId: Long) : SaveFullPaperOutcome
    data class AlreadyExists(val existingPaper: PaperEntity) : SaveFullPaperOutcome
}

data class StudyVaultStats(
    val totalSubjects: Int = 0,
    val totalTopics: Int = 0,
    val totalQuestions: Int = 0,
    val totalFavourites: Int = 0
)

data class SubjectStudyMeta(
    val questionCount: Int = 0,
    val topicCount: Int = 0,
    val paperCount: Int = 0,
    val notesPdfCount: Int = 0,
    val writtenNotesCount: Int = 0,
    val favouritesCount: Int = 0,
    val revisitCount: Int = 0,
    val referenceSheetCount: Int = 0
)

data class QuestionCompletionSummary(
    val validCount: Int = 0,
    val lastCompletedAt: Long? = null
)

fun computeQuestionCompletionSummaries(
    completions: List<QuestionCompletionEntity>,
    duration: DoneMarkerDuration,
    nowMs: Long = System.currentTimeMillis()
): Map<Long, QuestionCompletionSummary> {
    if (completions.isEmpty()) return emptyMap()
    val cutoff = duration.cutoffTimestampMs(nowMs)
    val result = HashMap<Long, QuestionCompletionSummary>()
    for (c in completions) {
        if (cutoff != null && c.completedAt < cutoff) continue
        val prev = result[c.questionId]
        result[c.questionId] = if (prev == null) {
            QuestionCompletionSummary(validCount = 1, lastCompletedAt = c.completedAt)
        } else {
            QuestionCompletionSummary(
                validCount = prev.validCount + 1,
                lastCompletedAt = maxOf(prev.lastCompletedAt ?: 0L, c.completedAt)
            )
        }
    }
    return result
}

data class TopicPracticeStats(
    val totalCount: Int = 0,
    val practisedCount: Int = 0
)

data class QuestionTrimUndoState(
    val questionId: Long,
    val previousPath: String,
    val previousHash: String?,
    val backupTrashRowId: Long,
    val trimmedPath: String
)

data class SubjectDeleteImpact(
    val topicCount: Int = 0,
    val questionCount: Int = 0,
    val memoCount: Int = 0,
    val noteCount: Int = 0,
    val pdfCount: Int = 0,
    val paperCount: Int = 0
) {
    fun buildMessage(subjectName: String): String {
        val parts = buildList {
            if (topicCount > 0) add("$topicCount ${if (topicCount == 1) "topic" else "topics"}")
            if (questionCount > 0) add("$questionCount ${if (questionCount == 1) "question" else "questions"}")
            if (memoCount > 0) add("$memoCount ${if (memoCount == 1) "memo" else "memos"}")
            if (paperCount > 0) add("$paperCount ${if (paperCount == 1) "paper" else "papers"}")
            if (noteCount > 0) add("$noteCount ${if (noteCount == 1) "note" else "notes"}")
            if (pdfCount > 0) add("$pdfCount ${if (pdfCount == 1) "PDF" else "PDFs"}")
        }
        return if (parts.isEmpty()) {
            "\"$subjectName\" will move to Trash. You can restore it anytime from Settings > Trash."
        } else {
            "\"$subjectName\" has ${joinNatural(parts)}. They will move to Trash."
        }
    }
}

data class TopicDeleteImpact(
    val questionCount: Int = 0,
    val memoCount: Int = 0
) {
    fun buildMessage(): String {
        return when {
            questionCount == 0 -> "This topic has no questions. It will move to Trash."
            memoCount > 0 ->
                "This topic has $questionCount ${if (questionCount == 1) "question" else "questions"} and $memoCount ${if (memoCount == 1) "memo" else "memos"}. They will move to Trash."
            else ->
                "This topic has $questionCount ${if (questionCount == 1) "question" else "questions"}. They will move to Trash."
        }
    }
}

private fun joinNatural(parts: List<String>): String = when (parts.size) {
    0 -> ""
    1 -> parts[0]
    2 -> "${parts[0]} and ${parts[1]}"
    else -> "${parts.dropLast(1).joinToString(", ")} and ${parts.last()}"
}

sealed interface TrashEntry {
    val deletedAt: Long
    val key: String

    data class SubjectEntry(
        val subject: SubjectEntity,
        val topicCount: Int,
        val questionCount: Int,
        val memoCount: Int,
        val noteCount: Int,
        val pdfCount: Int,
        val paperCount: Int = 0
    ) : TrashEntry {
        override val deletedAt: Long get() = subject.deletedAt ?: 0L
        override val key: String get() = "subject_${subject.id}"
    }

    data class TopicEntry(
        val topic: TopicEntity,
        val questionCount: Int,
        val memoCount: Int
    ) : TrashEntry {
        override val deletedAt: Long get() = topic.deletedAt ?: 0L
        override val key: String get() = "topic_${topic.id}"
    }

    data class QuestionEntry(
        val question: QuestionEntity,
        val topicName: String
    ) : TrashEntry {
        override val deletedAt: Long get() = question.deletedAt ?: 0L
        override val key: String get() = "question_${question.id}"
    }

    data class PaperEntry(
        val paper: PaperEntity
    ) : TrashEntry {
        override val deletedAt: Long get() = paper.deletedAt ?: 0L
        override val key: String get() = "paper_${paper.id}"
    }

    data class NoteEntry(
        val note: NoteEntity
    ) : TrashEntry {
        override val deletedAt: Long get() = note.deletedAt ?: 0L
        override val key: String get() = "note_${note.id}"
    }

    data class DocumentEntry(
        val document: NoteDocumentEntity
    ) : TrashEntry {
        override val deletedAt: Long get() = document.deletedAt ?: 0L
        override val key: String get() = "doc_${document.id}"
    }

    data class PaperFolderEntry(
        val folder: PaperFolderEntity,
        val paperCount: Int = 0
    ) : TrashEntry {
        override val deletedAt: Long get() = folder.deletedAt ?: 0L
        override val key: String get() = "paper_folder_${folder.id}"
    }

    data class FolderEntry(
        val folder: NoteFolderEntity
    ) : TrashEntry {
        override val deletedAt: Long get() = folder.deletedAt ?: 0L
        override val key: String get() = "folder_${folder.id}"
    }

    data class AiJobEntry(
        val job: AiImportJobEntity,
        val topicName: String,
        val paperCount: Int,
        val resultCount: Int
    ) : TrashEntry {
        override val deletedAt: Long get() = job.deletedAt ?: 0L
        override val key: String get() = "ai_job_${job.id}"
    }

    data class ReferenceSheetEntry(
        val sheet: ReferenceSheetEntity,
        val imageCount: Int,
        val topicCount: Int
    ) : TrashEntry {
        override val deletedAt: Long get() = sheet.deletedAt ?: 0L
        override val key: String get() = "ref_sheet_${sheet.id}"
    }
}

data class TrashSubjectGroup(
    val subjectId: Long,
    val subjectName: String,
    val subjectColor: Long,
    val isSubjectTrashed: Boolean,
    val entries: List<TrashEntry>
)

class StudyVaultRepository(private val database: AppDatabase) {
    private val subjectDao = database.subjectDao()
    private val topicDao = database.topicDao()
    private val noteDao = database.noteDao()
    private val noteFolderDao = database.noteFolderDao()
    private val noteDocumentDao = database.noteDocumentDao()
    private val questionDao = database.questionDao()
    private val questionAttemptDao = database.questionAttemptDao()
    private val questionCompletionDao = database.questionCompletionDao()
    private val paperDao = database.paperDao()
    private val paperFolderDao = database.paperFolderDao()
    private val referenceSheetDao = database.referenceSheetDao()
    private val statsDao = database.statsDao()
    private val aiImportDao = database.aiImportDao()

    // ---------------- Live Stats ----------------
    val liveStats: Flow<StudyVaultStats> = combine(
        statsDao.getTotalSubjects(),
        statsDao.getTotalTopics(),
        statsDao.getTotalQuestions(),
        statsDao.getTotalFavourites()
    ) { subjects, topics, questions, favourites ->
        StudyVaultStats(
            totalSubjects = subjects,
            totalTopics = topics,
            totalQuestions = questions,
            totalFavourites = favourites
        )
    }

    // ---------------- Startup & Storage Maintenance ----------------
    /**
     * Clears only temporary cache copies (`cacheDir/import_cache`).
     * Unlinked permanent files are NEVER silently deleted: they are moved to `filesDir/recovered/`.
     */
    suspend fun runStartupCleanup(context: Context) {
        ImportCacheManager.clearImportCache(context)
        ImportSessionManager.pruneExpiredSessions(context)
        StorageManager.quarantineUnlinkedFilesToRecovered(context, database)
    }

    suspend fun getStorageSummary(context: Context): StorageSummary =
        StorageManager.calculateStorageSummary(context, database)

    suspend fun compressExistingQuestions(
        context: Context,
        quality: CompressionQuality,
        onProgress: (Int, Int) -> Unit
    ): RecompressionReport =
        StorageManager.compressExistingQuestions(context, database, quality, onProgress)

    suspend fun checkCompressionFreeSpace(context: Context): com.example.data.util.LowStorageCheckResult {
        val neededWork = StorageManager.estimateCompressionWorkBytes(context, database)
        return StorageManager.checkFreeSpace(context, neededWork)
    }

    suspend fun hasAnyDataIncludingTrash(): Boolean {
        return subjectDao.getAllSubjectsIncludingTrashSync().isNotEmpty() ||
            questionDao.getAllQuestionsIncludingTrashSync().isNotEmpty() ||
            noteDao.getAllNotesIncludingTrashSync().isNotEmpty() ||
            noteDocumentDao.getAllDocumentsIncludingTrashSync().isNotEmpty() ||
            paperDao.getAllPapersIncludingTrashSync().isNotEmpty() ||
            referenceSheetDao.getAllSheetsIncludingTrashSync().isNotEmpty() ||
            aiImportDao.getAllJobsIncludingTrashSync().isNotEmpty()
    }

    // ---------------- Subjects ----------------
    val allSubjects: Flow<List<SubjectEntity>> = subjectDao.getAllSubjects()
    val subjectCardCounts = statsDao.getSubjectCardCounts()
    val archivedSubjects: Flow<List<SubjectEntity>> = subjectDao.getArchivedSubjects()
    val archivedSubjectCount: Flow<Int> = subjectDao.getArchivedSubjectCount()

    fun getSubjectById(id: Long): Flow<SubjectEntity?> = subjectDao.getSubjectById(id)

    suspend fun insertSubject(name: String, color: Long? = null): Long {
        val existingSubjects = subjectDao.getAllSubjectsSync()
        val resolvedColor = color ?: run {
            val used = existingSubjects.map { it.color }
            val previous = existingSubjects.maxByOrNull { it.id }?.color
            pickFurthestUnusedColor(used, previous)
        }
        val nextSort = subjectDao.getMaxSortOrderSync() + 1
        val subject = SubjectEntity(name = name.trim(), color = resolvedColor, sortOrder = nextSort)
        return subjectDao.insertSubject(subject)
    }

    suspend fun updateSubject(id: Long, name: String, color: Long) {
        val existing = subjectDao.getSubjectByIdSync(id)
        val subject = SubjectEntity(
            id = id,
            name = name.trim(),
            color = color,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            lastPractisedAt = existing?.lastPractisedAt,
            deletedAt = existing?.deletedAt,
            sortOrder = existing?.sortOrder ?: 0,
            isArchived = existing?.isArchived ?: false
        )
        subjectDao.updateSubject(subject)
    }

    suspend fun setSubjectArchived(id: Long, archived: Boolean) {
        subjectDao.setSubjectArchived(id, archived)
    }

    suspend fun reorderSubjects(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        database.withTransaction {
            orderedIds.forEachIndexed { index, id ->
                subjectDao.updateSubjectSortOrder(id, index)
            }
        }
    }

    suspend fun getSubjectDeleteImpact(subjectId: Long): SubjectDeleteImpact {
        return SubjectDeleteImpact(
            topicCount = topicDao.getTopicCountForSubjectSync(subjectId),
            questionCount = questionDao.getActiveQuestionCountForSubjectSync(subjectId),
            memoCount = questionDao.getActiveMemoCountForSubjectSync(subjectId),
            noteCount = noteDao.getNoteCountForSubjectSync(subjectId),
            pdfCount = noteDocumentDao.getDocumentCountForSubjectSync(subjectId),
            paperCount = paperDao.getPaperCountForSubjectSync(subjectId)
        )
    }

    /**
     * Soft-deletes a subject and cascades deletedAt to its active topics, questions, papers, notes,
     * folders, and PDF documents. Files stay untouched on disk until Delete Forever / Empty Trash.
     */
    suspend fun deleteSubject(subject: SubjectEntity) {
        deleteSubjectById(subject.id)
    }

    suspend fun deleteSubjectById(id: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            subjectDao.softDeleteSubjectById(id, now)
            topicDao.softDeleteTopicsForSubject(id, now)
            questionDao.softDeleteQuestionsForSubject(id, now)
            paperDao.softDeletePapersForSubject(id, now)
            paperFolderDao.softDeleteFoldersForSubject(id, now)
            noteDao.softDeleteNotesForSubject(id, now)
            noteFolderDao.softDeleteFoldersForSubject(id, now)
            noteDocumentDao.softDeleteDocumentsForSubject(id, now)
            referenceSheetDao.softDeleteSheetsForSubject(id, now)
            aiImportDao.softDeleteJobsForSubject(id, now)
        }
    }

    suspend fun markQuestionPractised(subjectId: Long) {
        if (subjectId <= 0L) return
        subjectDao.updateLastPractisedAt(subjectId, System.currentTimeMillis())
    }

    val allActiveCompletions: Flow<List<QuestionCompletionEntity>> =
        questionCompletionDao.getAllActiveCompletions()

    suspend fun markQuestionDoneManually(
        questionId: Long,
        completedAt: Long = System.currentTimeMillis()
    ): Long {
        if (questionId <= 0L) return 0L
        return database.withTransaction {
            val insertedId = questionCompletionDao.insertCompletion(
                QuestionCompletionEntity(
                    questionId = questionId,
                    completedAt = completedAt
                )
            )
            questionDao.updateQuestionDone(questionId, true)
            questionDao.markQuestionPractisedAt(questionId, completedAt)
            val q = questionDao.getQuestionByIdSync(questionId)
            val resolvedSubjectId = if (q != null) {
                if (q.subjectId > 0L) q.subjectId else (topicDao.getTopicByIdSync(q.topicId)?.subjectId ?: 0L)
            } else 0L
            if (resolvedSubjectId > 0L) {
                subjectDao.updateLastPractisedAt(resolvedSubjectId, completedAt)
            }
            insertedId
        }
    }

    suspend fun undoManualDoneCompletion(questionId: Long, completionId: Long) {
        if (completionId <= 0L) return
        database.withTransaction {
            questionCompletionDao.deleteCompletionById(completionId)
            if (questionId > 0L) {
                val remaining = questionCompletionDao.countCompletionsForQuestionSync(questionId)
                questionDao.updateQuestionDone(questionId, remaining > 0)
            }
        }
    }

    suspend fun setQuestionDone(questionId: Long, isDone: Boolean) {
        if (questionId <= 0L) return
        val now = System.currentTimeMillis()
        database.withTransaction {
            questionDao.updateQuestionDone(questionId, isDone)
            if (isDone) {
                questionCompletionDao.insertCompletion(
                    QuestionCompletionEntity(
                        questionId = questionId,
                        completedAt = now
                    )
                )
                questionDao.markQuestionPractisedAt(questionId, now)
                val q = questionDao.getQuestionByIdSync(questionId)
                val resolvedSubjectId = if (q != null) {
                    if (q.subjectId > 0L) q.subjectId else (topicDao.getTopicByIdSync(q.topicId)?.subjectId ?: 0L)
                } else 0L
                if (resolvedSubjectId > 0L) {
                    subjectDao.updateLastPractisedAt(resolvedSubjectId, now)
                }
            }
        }
    }

    suspend fun migrateLegacyDonePrefsIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_LEGACY_DONE_MIGRATED, false)) return
        val legacyPrefs = context.getSharedPreferences(LEGACY_PRACTICE_DONE_PREFS, Context.MODE_PRIVATE)
        val rawIds = legacyPrefs.getStringSet(KEY_LEGACY_DONE_IDS, emptySet()) ?: emptySet()
        val ids = rawIds.mapNotNull { it.toLongOrNull() }.filter { it > 0L }.distinct()
        if (ids.isNotEmpty()) {
            database.withTransaction {
                ids.chunked(500).forEach { batch ->
                    questionDao.markQuestionsDoneByIds(batch)
                }
            }
        }
        prefs.edit().putBoolean(KEY_LEGACY_DONE_MIGRATED, true).commit()
    }

    // ---------------- Topics ----------------
    val allActiveTopics: Flow<List<TopicEntity>> = topicDao.getAllActiveTopics()

    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>> =
        topicDao.getTopicsForSubject(subjectId)

    suspend fun insertTopic(subjectId: Long, name: String, color: Long? = null): Long {
        val existingTopics = topicDao.getTopicsForSubjectSync(subjectId)
        val resolvedColor = color ?: run {
            val used = existingTopics.map { it.color }
            val previous = existingTopics.maxByOrNull { it.id }?.color
            pickFurthestUnusedColor(used, previous)
        }
        val nextSort = topicDao.getMaxSortOrderForSubjectSync(subjectId) + 1
        val topic = TopicEntity(
            subjectId = subjectId,
            name = name.trim(),
            color = resolvedColor,
            sortOrder = nextSort
        )
        return topicDao.insertTopic(topic)
    }

    suspend fun updateTopic(id: Long, subjectId: Long, name: String, color: Long? = null) {
        val existing = topicDao.getTopicByIdSync(id)
        val existingColor = color ?: existing?.color ?: firstUnusedColor(emptySet())
        val topic = TopicEntity(
            id = id,
            subjectId = subjectId,
            name = name.trim(),
            color = existingColor,
            deletedAt = existing?.deletedAt,
            sortOrder = existing?.sortOrder ?: 0,
            lastQuestionId = existing?.lastQuestionId,
            lastOpenedAt = existing?.lastOpenedAt
        )
        topicDao.updateTopic(topic)
    }

    suspend fun recordTopicQuestionPosition(
        topicId: Long,
        questionId: Long,
        openedAt: Long = System.currentTimeMillis()
    ) {
        if (topicId <= 0L || questionId <= 0L) return
        topicDao.updateLastOpenedPosition(topicId = topicId, questionId = questionId, openedAt = openedAt)
    }

    suspend fun dismissTopicFromContinueStudying(topicId: Long) {
        if (topicId <= 0L) return
        topicDao.clearFromContinueStudying(topicId)
    }

    suspend fun migrateLegacyContinueStudyIfNeeded(context: Context) {
        val existingCount = topicDao.countTopicsWithContinuePositionSync()
        if (existingCount > 0) return
        val legacyQuestionId = TimerSettings.getLastOpenedQuestionId(context)
        if (legacyQuestionId <= 0L) return
        val q = questionDao.getQuestionByIdSync(legacyQuestionId) ?: return
        val topic = topicDao.getTopicByIdSync(q.topicId) ?: return
        topicDao.updateLastOpenedPosition(
            topicId = topic.id,
            questionId = q.id,
            openedAt = System.currentTimeMillis()
        )
    }

    suspend fun reorderTopics(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        database.withTransaction {
            orderedIds.forEachIndexed { index, id ->
                topicDao.updateTopicSortOrder(id, index)
            }
        }
    }

    suspend fun getTopicDeleteImpact(topicId: Long): TopicDeleteImpact {
        return TopicDeleteImpact(
            questionCount = questionDao.getActiveQuestionCountForTopicSync(topicId),
            memoCount = questionDao.getActiveMemoCountForTopicSync(topicId)
        )
    }

    /**
     * Soft-deletes a topic and moves its active questions to Trash together.
     */
    suspend fun deleteTopicById(id: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            topicDao.softDeleteTopicById(id, now)
            questionDao.softDeleteQuestionsForTopic(id, now)
        }
    }

    // ---------------- Notes ----------------
    fun getNotesForSubject(subjectId: Long): Flow<List<NoteEntity>> =
        noteDao.getNotesForSubject(subjectId)

    fun getNoteById(id: Long): Flow<NoteEntity?> = noteDao.getNoteById(id)

    suspend fun insertNote(
        subjectId: Long,
        title: String,
        body: String,
        attachmentsJson: String = "[]",
        blocksJson: String = ""
    ): Long {
        val note = NoteEntity(
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            blocksJson = blocksJson,
            attachmentsJson = attachmentsJson,
            updatedAt = System.currentTimeMillis()
        )
        return noteDao.insertNote(note)
    }

    suspend fun updateNote(
        context: Context,
        id: Long,
        subjectId: Long,
        title: String,
        body: String,
        attachmentsJson: String? = null,
        blocksJson: String? = null
    ) {
        val existing = noteDao.getNoteByIdSync(id)
        val resolvedAttachments = attachmentsJson ?: existing?.attachmentsJson ?: "[]"
        val resolvedBlocks = blocksJson ?: existing?.blocksJson ?: ""
        val note = NoteEntity(
            id = id,
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            blocksJson = resolvedBlocks,
            attachmentsJson = resolvedAttachments,
            updatedAt = System.currentTimeMillis(),
            deletedAt = existing?.deletedAt
        )
        noteDao.updateNote(note)

        // Move any removed unlinked attachment files to recovered/ instead of silently deleting
        if (existing != null && attachmentsJson != null) {
            val newPaths = NoteAttachment.listFromJsonString(attachmentsJson).map { it.filePath }.toSet()
            val removedPaths = existing.getAttachments()
                .map { it.filePath }
                .filter { it !in newPaths }
            StorageManager.moveDocumentFilesToRecoveredIfUnreferenced(context, database, removedPaths)
        }
    }

    suspend fun saveNoteWithBlocks(
        subjectId: Long,
        noteId: Long?,
        title: String,
        blocks: List<NoteBlock>,
        attachments: List<NoteAttachment>
    ): Long {
        val blocksJson = NoteBlockCodec.toJsonString(blocks)
        val extractedBody = NoteBlockCodec.extractPlainText(blocks)
        val resolvedTitle = title.trim().ifBlank {
            attachments.firstOrNull()?.displayName?.removeSuffix(".pdf")
                ?: extractedBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(48)
                ?: "Untitled Note"
        }
        val attachmentsJson = NoteAttachment.listToJsonString(attachments)
        val now = System.currentTimeMillis()

        val existing = if (noteId != null && noteId > 0L) {
            noteDao.getNoteByIdIncludingTrashSync(noteId)
        } else {
            null
        }
        return if (existing != null) {
            noteDao.updateNote(
                existing.copy(
                    subjectId = subjectId,
                    title = resolvedTitle,
                    body = extractedBody,
                    blocksJson = blocksJson,
                    attachmentsJson = attachmentsJson,
                    updatedAt = now
                )
            )
            existing.id
        } else {
            noteDao.insertNote(
                NoteEntity(
                    subjectId = subjectId,
                    title = resolvedTitle,
                    body = extractedBody,
                    blocksJson = blocksJson,
                    attachmentsJson = attachmentsJson,
                    updatedAt = now
                )
            )
        }
    }

    suspend fun movePictureBlockToTrash(subjectId: Long, pictureBlock: NoteBlock.Picture): Long {
        val now = System.currentTimeMillis()
        val trashedNote = NoteEntity(
            subjectId = subjectId,
            title = pictureBlock.caption.trim().ifBlank { "Picture from note" },
            body = pictureBlock.caption.trim(),
            blocksJson = NoteBlockCodec.toJsonString(listOf(pictureBlock)),
            attachmentsJson = "[]",
            updatedAt = now,
            deletedAt = now
        )
        return noteDao.insertNote(trashedNote)
    }

    suspend fun undoTrashedPicture(trashedNoteId: Long) {
        if (trashedNoteId <= 0L) return
        // Removes only the temporary trashed wrapper row; image file stays intact for the restored note block.
        noteDao.deleteNoteById(trashedNoteId)
    }

    /**
     * Soft-deletes a written note so it moves to Trash with files preserved on disk.
     */
    suspend fun deleteNoteById(id: Long) {
        val now = System.currentTimeMillis()
        noteDao.softDeleteNoteById(id, now)
    }

    suspend fun renamePdfAttachment(noteId: Long, attachmentId: String, newDisplayName: String) {
        val note = noteDao.getNoteByIdSync(noteId) ?: return
        val trimmed = newDisplayName.trim()
        if (trimmed.isBlank()) return
        val updatedList = note.getAttachments().map { att ->
            if (att.id == attachmentId) att.copy(displayName = trimmed) else att
        }
        val shouldAlsoUpdateTitle = note.getAttachments().size == 1 && note.body.isBlank()
        val newTitle = if (shouldAlsoUpdateTitle) trimmed.removeSuffix(".pdf") else note.title
        noteDao.updateNote(
            note.copy(
                title = newTitle,
                attachmentsJson = NoteAttachment.listToJsonString(updatedList),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePdfAttachment(context: Context, noteId: Long, attachmentId: String): Boolean {
        val note = noteDao.getNoteByIdSync(noteId) ?: return false
        val target = note.getAttachments().firstOrNull { it.id == attachmentId }
        val remaining = note.getAttachments().filterNot { it.id == attachmentId }

        if (remaining.isEmpty() && note.body.isBlank()) {
            // Move whole single-attachment note to Trash (keep files!)
            noteDao.softDeleteNoteById(noteId, System.currentTimeMillis())
            return true
        } else {
            noteDao.updateNote(
                note.copy(
                    attachmentsJson = NoteAttachment.listToJsonString(remaining),
                    updatedAt = System.currentTimeMillis()
                )
            )
            if (target != null) {
                StorageManager.moveDocumentFilesToRecoveredIfUnreferenced(
                    context,
                    database,
                    listOf(target.filePath)
                )
            }
            return false
        }
    }

    // ---------------- Notes PDF Library & Folders ----------------
    fun getFoldersForSubject(subjectId: Long): Flow<List<NoteFolderEntity>> =
        noteFolderDao.getFoldersForSubject(subjectId)

    suspend fun createNoteFolder(subjectId: Long, name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return 0L
        return noteFolderDao.insertFolder(NoteFolderEntity(subjectId = subjectId, name = trimmed))
    }

    suspend fun renameNoteFolder(folderId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            noteFolderDao.renameFolder(folderId, trimmed)
        }
    }

    /**
     * Moves folder to Trash and clears folder assignment from its active documents.
     */
    suspend fun deleteNoteFolder(folderId: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            noteDocumentDao.clearFolderFromDocuments(folderId)
            noteFolderDao.softDeleteFolderById(folderId, now)
        }
    }

    fun getDocumentsForSubject(subjectId: Long): Flow<List<NoteDocumentEntity>> =
        noteDocumentDao.getDocumentsForSubject(subjectId)

    suspend fun getDocumentByIdSync(documentId: Long): NoteDocumentEntity? =
        noteDocumentDao.getDocumentByIdSync(documentId)

    suspend fun findDuplicatePdfInSubject(subjectId: Long, sha256Hash: String): NoteDocumentEntity? {
        if (sha256Hash.isBlank()) return null
        return noteDocumentDao.findDuplicateInSubject(subjectId, sha256Hash)
    }

    suspend fun insertNoteDocument(
        subjectId: Long,
        folderId: Long?,
        displayName: String,
        filePath: String,
        coverPath: String?,
        pageCount: Int,
        sizeBytes: Long,
        sha256Hash: String
    ): Long {
        return noteDocumentDao.insertDocument(
            NoteDocumentEntity(
                subjectId = subjectId,
                folderId = folderId,
                displayName = displayName.trim().ifBlank { "Document.pdf" },
                filePath = filePath,
                pageCount = pageCount,
                sizeBytes = sizeBytes,
                coverPath = coverPath,
                sha256Hash = sha256Hash,
                addedAt = System.currentTimeMillis(),
                lastOpenedAt = 0L,
                lastPage = 0
            )
        )
    }

    suspend fun renameNoteDocument(documentId: Long, newDisplayName: String) {
        val trimmed = newDisplayName.trim()
        if (trimmed.isNotBlank()) {
            noteDocumentDao.renameDocument(documentId, trimmed)
        }
    }

    suspend fun moveNoteDocumentToFolder(documentId: Long, folderId: Long?) {
        noteDocumentDao.moveDocumentToFolder(documentId, folderId)
    }

    suspend fun moveNoteDocumentToSubject(documentId: Long, targetSubjectId: Long) {
        noteDocumentDao.moveDocumentToSubject(documentId, targetSubjectId)
    }

    suspend fun updateDocumentReadingProgress(
        documentId: Long,
        lastPage: Int,
        lastOpenedAt: Long? = null
    ) {
        if (lastOpenedAt != null) {
            noteDocumentDao.updateReadingProgress(documentId, lastPage.coerceAtLeast(0), lastOpenedAt)
        } else {
            noteDocumentDao.updateLastPage(documentId, lastPage.coerceAtLeast(0))
        }
    }

    /**
     * Soft-deletes a PDF document so it moves to Trash with PDF/cover files preserved on disk.
     */
    suspend fun deleteNoteDocument(documentId: Long) {
        val now = System.currentTimeMillis()
        noteDocumentDao.softDeleteDocumentById(documentId, now)
    }

    // ---------------- Questions ----------------
    val allActiveQuestions: Flow<List<QuestionEntity>> = questionDao.getAllActiveQuestionsFlow()

    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>> =
        questionDao.getQuestionsForTopic(topicId)

    suspend fun getQuestionsForTopicSync(topicId: Long): List<QuestionEntity> =
        questionDao.getQuestionsForTopicSync(topicId)

    fun getQuestionsForTopics(topicIds: List<Long>): Flow<List<QuestionEntity>> =
        questionDao.getQuestionsForTopics(topicIds)

    fun getQuestionsByIds(ids: List<Long>): Flow<List<QuestionEntity>> =
        if (ids.isEmpty()) flowOf(emptyList()) else questionDao.getQuestionsByIds(ids)

    fun getQuestionsForSubject(subjectId: Long): Flow<List<QuestionEntity>> =
        questionDao.getQuestionsForSubject(subjectId)

    suspend fun getQuestionsForTopicsSync(topicIds: List<Long>): List<QuestionEntity> =
        questionDao.getQuestionsForTopicsSync(topicIds)

    fun getFavouriteQuestionsForSubject(subjectId: Long): Flow<List<QuestionWithTopicInfo>> =
        questionDao.getFavouriteQuestionsForSubject(subjectId)

    fun getQuestionCountForSubject(subjectId: Long): Flow<Int> =
        questionDao.getQuestionCountForSubject(subjectId)

    suspend fun getQuestionByIdSync(id: Long): QuestionEntity? =
        questionDao.getQuestionByIdSync(id)

    suspend fun getTopicByIdSync(id: Long): TopicEntity? =
        topicDao.getTopicByIdSync(id)

    fun getTopicPracticeStatsForSubject(
        subjectId: Long,
        durationFlow: Flow<DoneMarkerDuration> = flowOf(DoneMarkerDuration.ONE_MONTH)
    ): Flow<Map<Long, TopicPracticeStats>> =
        combine(
            questionDao.getQuestionsForSubject(subjectId),
            questionCompletionDao.getAllActiveCompletions(),
            durationFlow
        ) { questions, completions, duration ->
            val validSummaries = computeQuestionCompletionSummaries(completions, duration)
            questions.groupBy { it.topicId }.mapValues { (_, list) ->
                TopicPracticeStats(
                    totalCount = list.size,
                    practisedCount = list.count { (validSummaries[it.id]?.validCount ?: 0) > 0 }
                )
            }
        }

    fun getSubjectStudyMeta(subjectId: Long): Flow<SubjectStudyMeta> {
        val countsA = combine(
            questionDao.getQuestionCountForSubject(subjectId),
            topicDao.getTopicCountForSubject(subjectId),
            paperDao.getPaperCountForSubject(subjectId),
            noteDocumentDao.getDocumentCountForSubject(subjectId)
        ) { qCount, tCount, pCount, docCount ->
            arrayOf(qCount, tCount, pCount, docCount)
        }
        val countsB = combine(
            noteDao.getNoteCountForSubject(subjectId),
            questionDao.getFavouriteCountForSubject(subjectId),
            questionDao.getRevisitCountForSubject(subjectId),
            referenceSheetDao.getSheetCountForSubject(subjectId)
        ) { nCount, favCount, revisitCount, sheetCount ->
            arrayOf(nCount, favCount, revisitCount, sheetCount)
        }
        return combine(countsA, countsB) { a, b ->
            SubjectStudyMeta(
                questionCount = a[0],
                topicCount = a[1],
                paperCount = a[2],
                notesPdfCount = a[3],
                writtenNotesCount = b[0],
                favouritesCount = b[1],
                revisitCount = b[2],
                referenceSheetCount = b[3]
            )
        }
    }

    // ---------------- Reference Sheets ----------------
    fun getReferenceSheetsForSubject(subjectId: Long): Flow<List<ReferenceSheetEntity>> =
        referenceSheetDao.getSheetsForSubject(subjectId)

    fun getReferenceSheetById(sheetId: Long): Flow<ReferenceSheetEntity?> =
        referenceSheetDao.getSheetById(sheetId)

    suspend fun getReferenceSheetByIdSync(sheetId: Long): ReferenceSheetEntity? =
        referenceSheetDao.getSheetByIdSync(sheetId)

    suspend fun createReferenceSheet(
        subjectId: Long,
        name: String,
        allTopics: Boolean,
        topicIds: List<Long>,
        imageRelativePaths: List<String>
    ): Long {
        val cleanName = name.trim().ifBlank { ReferenceSheetEntity.DEFAULT_NAME }
        val now = System.currentTimeMillis()
        val sheet = ReferenceSheetEntity(
            subjectId = subjectId,
            name = cleanName,
            allTopics = allTopics,
            topicIdsJson = ReferenceSheetEntity.encodeTopicIds(topicIds),
            imagePathsJson = ReferenceSheetEntity.encodeImagePaths(imageRelativePaths),
            lastViewedIndex = 0,
            createdAt = now,
            updatedAt = now
        )
        return referenceSheetDao.insertSheet(sheet)
    }

    suspend fun updateReferenceSheet(
        context: Context,
        sheetId: Long,
        name: String,
        allTopics: Boolean,
        topicIds: List<Long>,
        imageRelativePaths: List<String>
    ) {
        val cleanName = name.trim().ifBlank { ReferenceSheetEntity.DEFAULT_NAME }
        val cleanPaths = imageRelativePaths.map { it.trim() }.filter { it.isNotEmpty() }
        val existing = referenceSheetDao.getSheetByIdSync(sheetId) ?: return
        val oldPaths = existing.getImagePaths()
        val updated = existing.copy(
            name = cleanName,
            allTopics = allTopics,
            topicIdsJson = ReferenceSheetEntity.encodeTopicIds(topicIds),
            imagePathsJson = ReferenceSheetEntity.encodeImagePaths(cleanPaths),
            lastViewedIndex = existing.lastViewedIndex.coerceIn(0, (cleanPaths.size - 1).coerceAtLeast(0)),
            updatedAt = System.currentTimeMillis()
        )
        referenceSheetDao.updateSheet(updated)

        val removedAbs = oldPaths.filter { it !in cleanPaths }
            .mapNotNull { ReferenceSheetStorage.resolveSheetFile(context, it)?.absolutePath }
        if (removedAbs.isNotEmpty()) {
            StorageManager.moveDocumentFilesToRecoveredIfUnreferenced(context, database, removedAbs)
        }
    }

    suspend fun renameReferenceSheet(sheetId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            referenceSheetDao.renameSheet(sheetId, trimmed, System.currentTimeMillis())
        }
    }

    suspend fun updateReferenceSheetLastViewedIndex(sheetId: Long, index: Int) {
        if (sheetId > 0L) {
            referenceSheetDao.updateLastViewedIndex(sheetId, index.coerceAtLeast(0))
        }
    }

    suspend fun deleteReferenceSheet(sheetId: Long) {
        referenceSheetDao.softDeleteSheetById(sheetId, System.currentTimeMillis())
    }

    // ---------------- Full Papers & Paper Folders ----------------
    fun getPaperFoldersForSubject(subjectId: Long): Flow<List<PaperFolderEntity>> =
        paperFolderDao.getFoldersForSubject(subjectId)

    suspend fun getPaperFoldersForSubjectSync(subjectId: Long): List<PaperFolderEntity> =
        paperFolderDao.getFoldersForSubjectSync(subjectId)

    suspend fun createPaperFolder(subjectId: Long, name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return 0L
        return paperFolderDao.insertFolder(
            PaperFolderEntity(
                subjectId = subjectId,
                name = trimmed,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun renamePaperFolder(folderId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            paperFolderDao.renameFolder(folderId, trimmed)
        }
    }

    suspend fun ensureDefaultPaperFolderForSubject(subjectId: Long): Long {
        val existing = paperFolderDao.getFoldersForSubjectSync(subjectId)
        if (existing.isNotEmpty()) return existing.first().id
        return paperFolderDao.insertFolder(
            PaperFolderEntity(
                subjectId = subjectId,
                name = "My papers",
                createdAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Soft-deletes a paper folder and all active papers inside it together.
     */
    suspend fun deletePaperFolder(folderId: Long) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            paperDao.softDeletePapersForFolder(folderId, now)
            paperFolderDao.softDeleteFolderById(folderId, now)
        }
    }

    fun getPapersForSubject(subjectId: Long): Flow<List<PaperEntity>> =
        paperDao.getPapersForSubject(subjectId)

    suspend fun getPapersForSubjectSync(subjectId: Long): List<PaperEntity> =
        paperDao.getPapersForSubjectSync(subjectId)

    fun getPaperById(id: Long): Flow<PaperEntity?> =
        paperDao.getPaperById(id)

    suspend fun getPaperByIdSync(id: Long): PaperEntity? =
        paperDao.getPaperByIdSync(id)

    suspend fun findDuplicatePaperInSubject(subjectId: Long, sha256Hash: String): PaperEntity? {
        if (sha256Hash.isBlank()) return null
        return paperDao.findDuplicateInSubject(subjectId, sha256Hash)
    }

    /**
     * Checks whether an active full paper in [subjectId] already matches both the question paper
     * hash (including active papers that were compressed, via their retained Trash original row)
     * and the memo presence/hash. Never deletes or modifies any existing row or file.
     */
    suspend fun findMatchingFullPaperInSubject(
        subjectId: Long,
        questionSha256: String,
        memoSha256: String?
    ): PaperEntity? {
        if (questionSha256.isBlank()) return null
        val activePapers = paperDao.getPapersForSubjectSync(subjectId)
        if (activePapers.isEmpty()) return null

        val loadedOriginals = paperDao.getTrashedUncompressedOriginalsInSubjectSync(subjectId)

        val candidates = activePapers.filter { active ->
            if (active.sha256Hash == questionSha256) {
                true
            } else {
                loadedOriginals.any { orig ->
                    orig.sha256Hash == questionSha256 &&
                        orig.addedAt == active.addedAt &&
                        orig.name == "${active.name} (Original uncompressed)"
                }
            }
        }
        if (candidates.isEmpty()) return null

        val incomingHasMemo = !memoSha256.isNullOrBlank()
        return candidates.firstOrNull { active ->
            if (!incomingHasMemo) {
                !active.hasMemo()
            } else {
                val activeMemoPath = active.memoPdfPath
                if (activeMemoPath.isNullOrBlank()) {
                    false
                } else {
                    val activeMemoHash = ImageProcessingUtils.computeFileSha256(activeMemoPath)
                    activeMemoHash != null && activeMemoHash == memoSha256
                }
            }
        }
    }

    /**
     * Single shared implementation for saving a full paper (with optional memo, optional compression,
     * parsed year, and optional duplicate check). Reused by AddPaperScreen and Import with AI.
     */
    suspend fun saveFullPaperFromSources(
        context: Context,
        subjectId: Long,
        folderId: Long? = null,
        paperSource: PaperSlotSource,
        memoSource: PaperSlotSource? = null,
        name: String,
        paperYear: Int? = null,
        paperType: String? = null,
        totalMarks: Int = 150,
        compressPdf: Boolean,
        skipIfDuplicate: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): SaveFullPaperOutcome {
        if (skipIfDuplicate && paperSource is PaperSlotSource.PdfUri && paperSource.uri.scheme == "file") {
            val qPath = paperSource.uri.path
            val preQHash = qPath?.let { ImageProcessingUtils.computeFileSha256(it) }.orEmpty()
            val preMHash = if (memoSource is PaperSlotSource.PdfUri && memoSource.uri.scheme == "file") {
                memoSource.uri.path?.let { ImageProcessingUtils.computeFileSha256(it) }
            } else if (memoSource == null) {
                null
            } else {
                ""
            }
            if (preQHash.isNotBlank() && (memoSource == null || !preMHash.isNullOrBlank())) {
                val existing = findMatchingFullPaperInSubject(
                    subjectId = subjectId,
                    questionSha256 = preQHash,
                    memoSha256 = preMHash
                )
                if (existing != null) {
                    return SaveFullPaperOutcome.AlreadyExists(existing)
                }
            }
        }

        val targetFolderId = if (folderId != null && folderId > 0L) {
            folderId
        } else {
            ensureDefaultPaperFolderForSubject(subjectId)
        }

        val papersDir = StorageManager.getPapersDir(context)
        val coversDir = StorageManager.getPaperCoversDir(context)

        fun prepareSlot(
            src: PaperSlotSource,
            isMemo: Boolean
        ): NoteAttachmentManager.PreparedPdfImport {
            val roleLabel = if (isMemo) "memo" else "paper"
            return when (src) {
                is PaperSlotSource.PdfUri -> {
                    onProgress("Copying $roleLabel PDF...")
                    when (val p = NoteAttachmentManager.preparePdfDocumentImport(context, src.uri, papersDir, coversDir)) {
                        is NoteAttachmentManager.PdfImportPreparation.Ready -> p.item
                        is NoteAttachmentManager.PdfImportPreparation.Error -> throw IllegalStateException(p.message)
                    }
                }
                is PaperSlotSource.ImageUris -> {
                    onProgress("Building $roleLabel from images...")
                    MathTextStrandRenderer.buildPdfFromImageUris(
                        context = context,
                        uris = src.uris,
                        targetDir = papersDir,
                        coversDir = coversDir,
                        filePrefix = if (isMemo) "memo_images" else "paper_images"
                    ).getOrElse { throw it }
                }
                is PaperSlotSource.TextStrand -> {
                    onProgress("Saving typed $roleLabel...")
                    val staged = File(src.stagedWebpPath)
                    if (!staged.exists() || staged.length() <= 0L) {
                        throw IllegalStateException("Typed $roleLabel render file was not found.")
                    }
                    if (!papersDir.exists()) papersDir.mkdirs()
                    if (!coversDir.exists()) coversDir.mkdirs()
                    val destFile = File(
                        papersDir,
                        "${if (isMemo) "memo_text" else "paper_text"}_${System.currentTimeMillis()}.webp"
                    )
                    staged.inputStream().use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                            output.fd.sync()
                        }
                    }
                    val destCoverPath = src.stagedCoverPath
                        ?.let { File(it) }
                        ?.takeIf { it.exists() && it.length() > 0L }
                        ?.let { coverSrc ->
                            val coverDest = File(coversDir, "cover_${destFile.name}")
                            coverSrc.inputStream().use { input ->
                                FileOutputStream(coverDest).use { output ->
                                    input.copyTo(output)
                                    output.fd.sync()
                                }
                            }
                            coverDest.absolutePath
                        }
                    val hash = ImageProcessingUtils.computeFileSha256(destFile.absolutePath).orEmpty()
                    NoteAttachmentManager.PreparedPdfImport(
                        displayName = src.displayName,
                        filePath = destFile.absolutePath,
                        coverPath = destCoverPath,
                        pageCount = 1,
                        sizeBytes = destFile.length(),
                        sha256Hash = hash
                    )
                }
            }
        }

        val paperPrep = prepareSlot(paperSource, isMemo = false)
        val memoPrep = if (memoSource != null) {
            try {
                prepareSlot(memoSource, isMemo = true)
            } catch (t: Throwable) {
                NoteAttachmentManager.deleteAttachmentFile(paperPrep.filePath)
                NoteAttachmentManager.deleteAttachmentFile(paperPrep.coverPath)
                throw t
            }
        } else null

        if (skipIfDuplicate) {
            val existing = findMatchingFullPaperInSubject(
                subjectId = subjectId,
                questionSha256 = paperPrep.sha256Hash,
                memoSha256 = memoPrep?.sha256Hash
            )
            if (existing != null) {
                NoteAttachmentManager.deleteAttachmentFile(paperPrep.filePath)
                NoteAttachmentManager.deleteAttachmentFile(paperPrep.coverPath)
                if (memoPrep != null) {
                    NoteAttachmentManager.deleteAttachmentFile(memoPrep.filePath)
                    NoteAttachmentManager.deleteAttachmentFile(memoPrep.coverPath)
                }
                return SaveFullPaperOutcome.AlreadyExists(existing)
            }
        }

        val fallbackName = when (paperSource) {
            is PaperSlotSource.PdfUri -> paperSource.displayName
            is PaperSlotSource.ImageUris -> paperSource.displayName
            is PaperSlotSource.TextStrand -> paperSource.displayName
        }.ifBlank { paperPrep.displayName }

        val cleanName = name.trim().ifBlank {
            MemoPairingMatcher.cleanPaperTitle(fallbackName).ifBlank { "Untitled paper" }
        }
        val resolvedYear = paperYear?.takeIf { it in 1980..2100 }
            ?: MemoPairingMatcher.extractYear(cleanName)?.toIntOrNull()?.takeIf { it in 1980..2100 }
            ?: MemoPairingMatcher.extractYear(fallbackName)?.toIntOrNull()?.takeIf { it in 1980..2100 }

        val entity = PaperEntity(
            subjectId = subjectId,
            folderId = targetFolderId,
            name = cleanName,
            paperYear = resolvedYear,
            paperType = paperType?.trim()?.ifBlank { null },
            totalMarks = totalMarks.coerceIn(1, 500),
            paperPdfPath = paperPrep.filePath,
            memoPdfPath = memoPrep?.filePath,
            coverPath = paperPrep.coverPath,
            pageCount = paperPrep.pageCount,
            memoPageCount = memoPrep?.pageCount ?: 0,
            paperSizeBytes = paperPrep.sizeBytes,
            memoSizeBytes = memoPrep?.sizeBytes ?: 0L,
            sha256Hash = paperPrep.sha256Hash
        )
        val paperId = insertPaper(entity)

        if (compressPdf && QuestionShareManager.isPdfFilePath(paperPrep.filePath)) {
            onProgress("Compressing paper PDF...")
            compressPaperPdf(context, paperId) { done, total ->
                onProgress("Compressing page $done of $total...")
            }
        }
        return SaveFullPaperOutcome.Saved(paperId = paperId, folderId = targetFolderId)
    }

    suspend fun insertPaper(paper: PaperEntity): Long =
        paperDao.insertPaper(paper)

    suspend fun updatePaper(paper: PaperEntity) =
        paperDao.updatePaper(paper)

    suspend fun renamePaper(paperId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            paperDao.renamePaper(paperId, trimmed)
        }
    }

    suspend fun movePaperToFolder(paperId: Long, targetFolderId: Long) {
        paperDao.movePaperToFolder(paperId, targetFolderId)
    }

    suspend fun replacePaperMemo(
        context: Context,
        paperId: Long,
        newMemoPath: String,
        memoPageCount: Int,
        memoSizeBytes: Long
    ) {
        val file = File(newMemoPath)
        if (!file.exists() || file.length() <= 0L) {
            throw IllegalStateException("Replacement memo PDF could not be found on disk.")
        }
        val oldMemoPath = database.withTransaction {
            val existing = paperDao.getPaperByIdSync(paperId)?.memoPdfPath
            paperDao.updatePaperMemo(paperId, newMemoPath, memoPageCount, memoSizeBytes)
            existing
        }
        if (!oldMemoPath.isNullOrBlank() && oldMemoPath != newMemoPath) {
            StorageManager.moveDocumentFilesToRecoveredIfUnreferenced(context, database, listOf(oldMemoPath))
        }
    }

    suspend fun recordPaperAttempt(paperId: Long, timeTakenSeconds: Int) = database.withTransaction {
        val now = System.currentTimeMillis()
        paperDao.recordPaperAttempt(paperId, timeTakenSeconds.coerceAtLeast(0), now)
        val paper = paperDao.getPaperByIdSync(paperId)
        if (paper != null && paper.subjectId > 0L) {
            subjectDao.updateLastPractisedAt(paper.subjectId, now)
        }
    }

    suspend fun updatePaperLastPage(paperId: Long, lastPage: Int) {
        paperDao.updateLastPage(paperId, lastPage.coerceAtLeast(0))
    }

    suspend fun compressPaperPdf(
        context: Context,
        paperId: Long,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<Long> = runCatching {
        val paper = paperDao.getPaperByIdSync(paperId) ?: throw IllegalStateException("Paper not found.")
        val result = NoteAttachmentManager.compressPdfCopy(
            sourcePdfPath = paper.paperPdfPath,
            targetDir = StorageManager.getPapersDir(context),
            onProgress = onProgress
        ) ?: return@runCatching 0L

        val (compressedFile, savedBytes) = result
        val newHash = ImageProcessingUtils.computeFileSha256(compressedFile.absolutePath) ?: paper.sha256Hash
        database.withTransaction {
            // Keep pre-compressed original safely in Trash before pointing active row to compressed PDF
            paperDao.insertPaper(
                paper.copy(
                    id = 0,
                    name = "${paper.name} (Original uncompressed)",
                    deletedAt = System.currentTimeMillis()
                )
            )
            paperDao.updatePaperPdfFile(
                id = paper.id,
                path = compressedFile.absolutePath,
                sizeBytes = compressedFile.length(),
                pageCount = paper.pageCount,
                hash = newHash
            )
        }
        // Check if anything unreferenced (the old row stays referenced in Trash, so untouched!)
        savedBytes
    }

    suspend fun deletePaper(paperId: Long) {
        paperDao.softDeletePaperById(paperId, System.currentTimeMillis())
    }

    suspend fun reorderQuestionsInTopic(orderedIds: List<Long>) {
        if (orderedIds.isEmpty()) return
        database.withTransaction {
            orderedIds.forEachIndexed { index, id ->
                questionDao.updateQuestionSortIndex(id, index)
            }
        }
    }

    suspend fun insertQuestion(
        topicId: Long,
        questionImagePath: String?,
        answerImagePath: String?,
        label: String?,
        isFavourite: Boolean = false,
        subjectId: Long? = null,
        marks: Int? = null,
        paperYear: Int? = null,
        paperType: String? = null,
        sourceText: String? = null,
        answerSourceText: String? = null
    ): Long {
        // Verify non-null file paths exist and are non-empty before writing DB row
        if (!questionImagePath.isNullOrBlank()) {
            val qFile = File(questionImagePath)
            if (!qFile.exists() || qFile.length() <= 0L) {
                throw IllegalStateException("Question image file is missing or empty.")
            }
        }
        if (!answerImagePath.isNullOrBlank()) {
            val aFile = File(answerImagePath)
            if (!aFile.exists() || aFile.length() <= 0L) {
                throw IllegalStateException("Answer memo image file is missing or empty.")
            }
        }
        val computedHash = if (!questionImagePath.isNullOrBlank()) {
            ImageProcessingUtils.computeFileSha256(questionImagePath)
        } else {
            null
        }
        return database.withTransaction {
            val resolvedSubjectId = subjectId ?: (topicDao.getTopicByIdSync(topicId)?.subjectId ?: 0L)
            val nextSortIndex = questionDao.getMaxSortIndexForTopicSync(topicId) + 1
            val question = QuestionEntity(
                subjectId = resolvedSubjectId,
                topicId = topicId,
                questionImagePath = questionImagePath,
                answerImagePath = answerImagePath,
                isFavourite = isFavourite,
                label = label?.trim()?.ifBlank { null },
                marks = marks?.coerceIn(1, 150),
                questionHash = computedHash,
                paperYear = paperYear?.takeIf { it in 1980..2100 },
                paperType = paperType?.trim()?.ifBlank { null },
                sortIndex = nextSortIndex,
                sourceText = sourceText,
                answerSourceText = answerSourceText
            )
            questionDao.insertQuestion(question)
        }
    }

    suspend fun updateQuestionLabel(id: Long, label: String?) {
        questionDao.updateQuestionLabel(id, label?.trim()?.ifBlank { null })
    }

    suspend fun updateQuestionMarks(id: Long, marks: Int?) {
        questionDao.updateQuestionMarks(id, marks?.coerceIn(1, 150))
    }

    suspend fun updateQuestionLabelAndMarks(id: Long, label: String?, marks: Int?) {
        questionDao.updateQuestionLabelAndMarks(
            id = id,
            label = label?.trim()?.ifBlank { null },
            marks = marks?.coerceIn(1, 150)
        )
    }

    suspend fun updateQuestionDetails(
        id: Long,
        label: String?,
        marks: Int?,
        paperYear: Int?,
        paperType: String?
    ) {
        questionDao.updateQuestionDetails(
            id = id,
            label = label?.trim()?.ifBlank { null },
            marks = marks?.coerceIn(1, 150),
            paperYear = paperYear?.takeIf { it in 1980..2100 },
            paperType = paperType?.trim()?.ifBlank { null }
        )
    }

    suspend fun updateQuestionTags(id: Long, paperYear: Int?, paperType: String?) {
        questionDao.updateQuestionTags(
            id = id,
            paperYear = paperYear?.takeIf { it in 1980..2100 },
            paperType = paperType?.trim()?.ifBlank { null }
        )
    }

    suspend fun recordQuestionAttempt(
        questionId: Long,
        timeTakenSeconds: Int,
        targetSeconds: Int?,
        marks: Int?
    ) = database.withTransaction {
        val now = System.currentTimeMillis()
        val safeElapsed = timeTakenSeconds.coerceAtLeast(0)
        questionDao.updateQuestionAttemptSummary(questionId, safeElapsed, now)
        questionDao.markQuestionPractisedAt(questionId, now)
        val q = questionDao.getQuestionByIdSync(questionId)
        val resolvedSubjectId = if (q != null) {
            if (q.subjectId > 0L) q.subjectId else (topicDao.getTopicByIdSync(q.topicId)?.subjectId ?: 0L)
        } else 0L
        if (resolvedSubjectId > 0L) {
            subjectDao.updateLastPractisedAt(resolvedSubjectId, now)
        }
        questionAttemptDao.insertAttempt(
            QuestionAttemptEntity(
                questionId = questionId,
                timeTakenSeconds = safeElapsed,
                targetSeconds = targetSeconds,
                marks = marks,
                completedAt = now
            )
        )
    }

    fun getAttemptsForQuestion(questionId: Long): Flow<List<QuestionAttemptEntity>> =
        questionAttemptDao.getAttemptsForQuestion(questionId)

    /**
     * Replaces question crop safely: verifies new image file exists, updates DB row + hash in a transaction,
     * and moves the old unreferenced file to `filesDir/recovered/` instead of deleting it.
     */
    suspend fun replaceQuestionCrop(context: Context, questionId: Long, newImagePath: String) {
        val newFile = File(newImagePath)
        if (!newFile.exists() || newFile.length() <= 0L) {
            throw IllegalStateException("Replacement crop file could not be verified on disk.")
        }
        val newHash = ImageProcessingUtils.computeFileSha256(newImagePath)
        val oldPath = database.withTransaction {
            val existing = questionDao.getQuestionByIdSync(questionId)?.questionImagePath
            questionDao.updateQuestionImagePath(questionId, newImagePath)
            questionDao.updateQuestionHash(questionId, newHash)
            existing
        }
        if (!oldPath.isNullOrBlank() && oldPath != newImagePath) {
            StorageManager.movePathsToRecoveredIfUnreferenced(context, database, listOf(oldPath))
        }
    }

    /**
     * Trims a saved question strand vertically, saves the new cropped WebP, and moves the
     * untrimmed original into Trash (`deletedAt != null`) so nothing is ever lost.
     * Returns [QuestionTrimUndoState] so an "Undo" snackbar can restore the untrimmed original cleanly.
     */
    suspend fun trimSavedQuestion(
        context: Context,
        questionId: Long,
        topTrimFraction: Float,
        bottomTrimFraction: Float
    ): Result<QuestionTrimUndoState> = runCatching {
        val question = questionDao.getQuestionByIdSync(questionId)
            ?: throw IllegalStateException("Question not found.")
        val oldPath = question.questionImagePath
            ?: throw IllegalStateException("Question does not have a saved image.")
        val oldHash = question.questionHash ?: ImageProcessingUtils.computeFileSha256(oldPath)

        val quality = StorageSettings.getQuality(context)
        val outcome = PageStitcher.trimSavedImageFile(
            sourceFilePath = oldPath,
            topTrimFraction = topTrimFraction,
            bottomTrimFraction = bottomTrimFraction,
            targetDir = StorageManager.getVaultDir(context),
            prefix = "q_trimmed",
            quality = quality.webpQuality
        )
        val savedCrop = outcome.result
            ?: throw IllegalStateException(outcome.errorReason ?: "Could not trim question.")

        val now = System.currentTimeMillis()
        val backupLabel = "${question.label?.ifBlank { null } ?: "Question"} (Untrimmed original)"
        val backupRowId = database.withTransaction {
            val resolvedSubjectId = if (question.subjectId != 0L) {
                question.subjectId
            } else {
                topicDao.getTopicByIdSync(question.topicId)?.subjectId ?: 0L
            }
            val insertedBackupId = questionDao.insertQuestion(
                QuestionEntity(
                    subjectId = resolvedSubjectId,
                    topicId = question.topicId,
                    questionImagePath = oldPath,
                    answerImagePath = null,
                    isFavourite = false,
                    label = backupLabel,
                    marks = question.marks,
                    questionHash = oldHash,
                    paperYear = question.paperYear,
                    paperType = question.paperType,
                    deletedAt = now
                )
            )
            questionDao.updateQuestionImagePath(questionId, savedCrop.filePath)
            questionDao.updateQuestionHash(questionId, savedCrop.sha256Hash)
            insertedBackupId
        }

        QuestionTrimUndoState(
            questionId = questionId,
            previousPath = oldPath,
            previousHash = oldHash,
            backupTrashRowId = backupRowId,
            trimmedPath = savedCrop.filePath
        )
    }

    /**
     * Undoes a trim by restoring the untrimmed original image onto the active question and
     * keeping the undone trimmed image inside the Trash entry instead of deleting files.
     */
    suspend fun undoQuestionTrim(undoState: QuestionTrimUndoState): Result<Unit> = runCatching {
        database.withTransaction {
            val active = questionDao.getQuestionByIdSync(undoState.questionId)
                ?: throw IllegalStateException("Question no longer exists.")
            questionDao.updateQuestionImagePath(undoState.questionId, undoState.previousPath)
            questionDao.updateQuestionHash(undoState.questionId, undoState.previousHash)

            val backupRow = questionDao.getQuestionByIdIncludingTrashSync(undoState.backupTrashRowId)
            if (backupRow != null) {
                val baseLabel = active.label?.ifBlank { null } ?: "Question"
                questionDao.updateQuestion(
                    backupRow.copy(
                        questionImagePath = undoState.trimmedPath,
                        questionHash = ImageProcessingUtils.computeFileSha256(undoState.trimmedPath),
                        label = "$baseLabel (Undone trim)"
                    )
                )
            }
        }
    }

    suspend fun replaceAnswerCrop(context: Context, questionId: Long, newImagePath: String) {
        val newFile = File(newImagePath)
        if (!newFile.exists() || newFile.length() <= 0L) {
            throw IllegalStateException("Replacement memo file could not be verified on disk.")
        }
        val oldPath = database.withTransaction {
            val existing = questionDao.getQuestionByIdSync(questionId)?.answerImagePath
            questionDao.updateAnswerImagePath(questionId, newImagePath)
            existing
        }
        if (!oldPath.isNullOrBlank() && oldPath != newImagePath) {
            StorageManager.movePathsToRecoveredIfUnreferenced(context, database, listOf(oldPath))
        }
    }

    /**
     * Updates an edited text/math question and re-rendered WebP image(s).
     * Moves any replaced image(s) into a soft-deleted Trash backup row so nothing is ever lost.
     */
    suspend fun updateTextQuestion(
        questionId: Long,
        newQuestionImagePath: String,
        newAnswerImagePath: String?,
        newSourceText: String,
        newAnswerSourceText: String?
    ) {
        val qFile = File(newQuestionImagePath)
        if (!qFile.exists() || qFile.length() <= 0L) {
            throw IllegalStateException("Rendered question image file is missing or empty.")
        }
        if (!newAnswerImagePath.isNullOrBlank()) {
            val aFile = File(newAnswerImagePath)
            if (!aFile.exists() || aFile.length() <= 0L) {
                throw IllegalStateException("Rendered answer image file is missing or empty.")
            }
        }
        val newHash = ImageProcessingUtils.computeFileSha256(newQuestionImagePath)
        database.withTransaction {
            val existing = questionDao.getQuestionByIdSync(questionId)
                ?: throw IllegalStateException("Question not found.")
            val oldQChanged = !existing.questionImagePath.isNullOrBlank() &&
                existing.questionImagePath != newQuestionImagePath
            val oldAChanged = !existing.answerImagePath.isNullOrBlank() &&
                existing.answerImagePath != newAnswerImagePath

            if (oldQChanged || oldAChanged) {
                val now = System.currentTimeMillis()
                val resolvedSubjectId = if (existing.subjectId != 0L) {
                    existing.subjectId
                } else {
                    topicDao.getTopicByIdSync(existing.topicId)?.subjectId ?: 0L
                }
                val baseLabel = existing.label?.ifBlank { null } ?: "Question"
                questionDao.insertQuestion(
                    QuestionEntity(
                        subjectId = resolvedSubjectId,
                        topicId = existing.topicId,
                        questionImagePath = if (oldQChanged) existing.questionImagePath else null,
                        answerImagePath = if (oldAChanged) existing.answerImagePath else null,
                        isFavourite = false,
                        label = "$baseLabel (Previous version)",
                        marks = existing.marks,
                        questionHash = if (oldQChanged) existing.questionHash else null,
                        paperYear = existing.paperYear,
                        paperType = existing.paperType,
                        deletedAt = now,
                        sourceText = if (oldQChanged) existing.sourceText else null,
                        answerSourceText = if (oldAChanged) existing.answerSourceText else null,
                        rendererVersion = existing.rendererVersion
                    )
                )
            }

            questionDao.updateTextQuestionContent(
                id = questionId,
                questionImagePath = newQuestionImagePath,
                answerImagePath = newAnswerImagePath,
                questionHash = newHash,
                sourceText = newSourceText,
                answerSourceText = newAnswerSourceText,
                rendererVersion = QuestionEntity.CURRENT_TEXT_RENDERER_VERSION
            )
        }
    }

    /**
     * Checks whether any non-deleted question in [topicId] has identical normalized sourceText.
     */
    suspend fun findDuplicateTextQuestionInTopic(
        topicId: Long,
        rawSourceText: String,
        excludeQuestionId: Long? = null
    ): QuestionEntity? {
        val targetNorm = TextNormalizationUtils.normalizeForDuplicateCheck(rawSourceText)
        if (targetNorm.isEmpty()) return null
        val questions = questionDao.getQuestionsForTopicSync(topicId)
        return questions.firstOrNull { q ->
            q.id != excludeQuestionId &&
                !q.sourceText.isNullOrBlank() &&
                TextNormalizationUtils.normalizeForDuplicateCheck(q.sourceText) == targetNorm
        }
    }

    /**
     * Attaches (or replaces) a typed/pasted answer strand on an existing question.
     * Any previously attached answer image moves safely to Trash.
     */
    suspend fun attachTextAnswerToQuestion(
        questionId: Long,
        newAnswerImagePath: String,
        newAnswerSourceText: String
    ) {
        val aFile = File(newAnswerImagePath)
        if (!aFile.exists() || aFile.length() <= 0L) {
            throw IllegalStateException("Rendered answer image file is missing or empty.")
        }
        database.withTransaction {
            val existing = questionDao.getQuestionByIdSync(questionId)
                ?: throw IllegalStateException("Question not found.")
            val oldAnswerPath = existing.answerImagePath
            if (!oldAnswerPath.isNullOrBlank() && oldAnswerPath != newAnswerImagePath) {
                val now = System.currentTimeMillis()
                val resolvedSubjectId = if (existing.subjectId != 0L) {
                    existing.subjectId
                } else {
                    topicDao.getTopicByIdSync(existing.topicId)?.subjectId ?: 0L
                }
                val baseLabel = existing.label?.ifBlank { null } ?: "Question"
                questionDao.insertQuestion(
                    QuestionEntity(
                        subjectId = resolvedSubjectId,
                        topicId = existing.topicId,
                        questionImagePath = null,
                        answerImagePath = oldAnswerPath,
                        isFavourite = false,
                        label = "$baseLabel (Previous answer)",
                        marks = existing.marks,
                        paperYear = existing.paperYear,
                        paperType = existing.paperType,
                        deletedAt = now,
                        answerSourceText = existing.answerSourceText,
                        rendererVersion = existing.rendererVersion
                    )
                )
            }
            questionDao.updateAnswerImageAndSourceText(
                id = questionId,
                imagePath = newAnswerImagePath,
                answerSourceText = newAnswerSourceText,
                rendererVersion = QuestionEntity.CURRENT_TEXT_RENDERER_VERSION
            )
        }
    }

    suspend fun moveQuestionToTopic(id: Long, newTopicId: Long) {
        questionDao.moveQuestionToTopic(id, newTopicId)
    }

    suspend fun moveQuestionsToTopic(ids: List<Long>, newTopicId: Long) {
        if (ids.isNotEmpty()) {
            questionDao.moveQuestionsToTopic(ids, newTopicId)
        }
    }

    suspend fun setQuestionFavourite(id: Long, isFavourite: Boolean) {
        questionDao.updateFavourite(id, isFavourite)
    }

    suspend fun setQuestionsFavourite(ids: List<Long>, isFavourite: Boolean) {
        if (ids.isNotEmpty()) {
            questionDao.updateQuestionsFavourite(ids, isFavourite)
        }
    }

    suspend fun setQuestionRevisit(id: Long, isRevisit: Boolean) {
        questionDao.updateRevisit(id, isRevisit)
    }

    suspend fun setQuestionsRevisit(ids: List<Long>, isRevisit: Boolean) {
        if (ids.isNotEmpty()) {
            questionDao.updateQuestionsRevisit(ids, isRevisit)
        }
    }

    /**
     * Soft-deletes a question so it moves to Trash while keeping its images on disk.
     */
    suspend fun deleteQuestion(question: QuestionEntity) {
        questionDao.softDeleteQuestionById(question.id, System.currentTimeMillis())
    }

    suspend fun deleteQuestionsByIds(ids: List<Long>) {
        if (ids.isNotEmpty()) {
            questionDao.softDeleteQuestionsByIds(ids, System.currentTimeMillis())
        }
    }

    suspend fun findDuplicateQuestionInTopic(
        topicId: Long,
        candidateHash: String,
        excludeQuestionId: Long? = null
    ): QuestionEntity? {
        if (candidateHash.isBlank() || topicId <= 0L) return null
        val questions = questionDao.getQuestionsForTopicSync(topicId)
        for (q in questions) {
            if (excludeQuestionId != null && q.id == excludeQuestionId) continue
            val storedHash = q.questionHash
            if (!storedHash.isNullOrBlank()) {
                if (storedHash.equals(candidateHash, ignoreCase = true)) {
                    return q
                }
            } else {
                val qPath = q.questionImagePath
                if (!qPath.isNullOrBlank()) {
                    val computed = ImageProcessingUtils.computeFileSha256(qPath)
                    if (!computed.isNullOrBlank()) {
                        questionDao.updateQuestionHash(q.id, computed)
                        if (computed.equals(candidateHash, ignoreCase = true)) {
                            return q.copy(questionHash = computed)
                        }
                    }
                }
            }
        }
        return null
    }

    suspend fun isCropDuplicateInSubject(subjectId: Long, candidateHash: String): Boolean {
        if (candidateHash.isBlank()) return false
        val questions = questionDao.getQuestionsForSubjectSync(subjectId)
        for (q in questions) {
            val storedHash = q.questionHash
            if (!storedHash.isNullOrBlank()) {
                if (storedHash.equals(candidateHash, ignoreCase = true)) return true
            } else {
                val qPath = q.questionImagePath
                if (!qPath.isNullOrBlank()) {
                    val hash = ImageProcessingUtils.computeFileSha256(qPath)
                    if (!hash.isNullOrBlank()) {
                        questionDao.updateQuestionHash(q.id, hash)
                        if (hash.equals(candidateHash, ignoreCase = true)) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    // ---------------- Trash: Inspect, Restore & Delete Forever ----------------
    fun getTrashGroupedBySubject(): Flow<List<TrashSubjectGroup>> {
        val deletedFlow = combine(
            subjectDao.getDeletedSubjects(),
            topicDao.getDeletedTopics(),
            questionDao.getDeletedQuestions(),
            noteDao.getDeletedNotes(),
            noteDocumentDao.getDeletedDocuments()
        ) { delSubjects, delTopics, delQuestions, delNotes, delDocs ->
            arrayOf<Any>(delSubjects, delTopics, delQuestions, delNotes, delDocs)
        }
        val extraDeletedFlow = combine(
            noteFolderDao.getDeletedFolders(),
            paperDao.getDeletedPapers(),
            paperFolderDao.getDeletedFolders(),
            aiImportDao.getDeletedJobs(),
            referenceSheetDao.getDeletedSheets()
        ) { delFolders, delPapers, delPaperFolders, delAiJobs, delRefSheets ->
            arrayOf<Any>(delFolders, delPapers, delPaperFolders, delAiJobs, delRefSheets)
        }
        return combine(deletedFlow, extraDeletedFlow) { arr, extraArr ->
            @Suppress("UNCHECKED_CAST")
            val delSubjects = arr[0] as List<SubjectEntity>
            @Suppress("UNCHECKED_CAST")
            val delTopics = arr[1] as List<TopicEntity>
            @Suppress("UNCHECKED_CAST")
            val delQuestions = arr[2] as List<QuestionEntity>
            @Suppress("UNCHECKED_CAST")
            val delNotes = arr[3] as List<NoteEntity>
            @Suppress("UNCHECKED_CAST")
            val delDocs = arr[4] as List<NoteDocumentEntity>
            @Suppress("UNCHECKED_CAST")
            val delFolders = extraArr[0] as List<NoteFolderEntity>
            @Suppress("UNCHECKED_CAST")
            val delPapers = extraArr[1] as List<PaperEntity>
            @Suppress("UNCHECKED_CAST")
            val delPaperFolders = extraArr[2] as List<PaperFolderEntity>
            @Suppress("UNCHECKED_CAST")
            val delAiJobs = extraArr[3] as List<AiImportJobEntity>
            @Suppress("UNCHECKED_CAST")
            val delRefSheets = extraArr[4] as List<ReferenceSheetEntity>

            val allSubjectsMap = subjectDao.getAllSubjectsIncludingTrashSync().associateBy { it.id }
            val allTopicsMap = topicDao.getAllTopicsIncludingTrashSync().associateBy { it.id }

            val delSubjectIds = delSubjects.map { it.id }.toSet()
            val delTopicIds = delTopics.map { it.id }.toSet()
            val delPaperFolderMap = delPaperFolders.associateBy { it.id }

            val entriesBySubject = linkedMapOf<Long, MutableList<TrashEntry>>()

            // 1. Deleted subjects
            delSubjects.forEach { subj ->
                val sTopics = delTopics.filter { it.subjectId == subj.id }
                val sQuestions = delQuestions.filter { q ->
                    q.subjectId == subj.id || allTopicsMap[q.topicId]?.subjectId == subj.id
                }
                val sMemos = sQuestions.count { !it.answerImagePath.isNullOrBlank() }
                val sNotes = delNotes.filter { it.subjectId == subj.id }
                val sDocs = delDocs.filter { it.subjectId == subj.id }
                val sPapers = delPapers.filter { it.subjectId == subj.id }
                entriesBySubject.getOrPut(subj.id) { mutableListOf() }.add(
                    TrashEntry.SubjectEntry(
                        subject = subj,
                        topicCount = sTopics.size,
                        questionCount = sQuestions.size,
                        memoCount = sMemos,
                        noteCount = sNotes.size,
                        pdfCount = sDocs.size,
                        paperCount = sPapers.size
                    )
                )
            }

            // 2. Deleted topics under ACTIVE subjects
            delTopics.filter { it.subjectId !in delSubjectIds }.forEach { topic ->
                val qs = delQuestions.filter { it.topicId == topic.id }
                val memos = qs.count { !it.answerImagePath.isNullOrBlank() }
                entriesBySubject.getOrPut(topic.subjectId) { mutableListOf() }.add(
                    TrashEntry.TopicEntry(
                        topic = topic,
                        questionCount = qs.size,
                        memoCount = memos
                    )
                )
            }

            // 3. Deleted individual questions whose subject AND topic are BOTH active
            delQuestions.forEach { q ->
                val resolvedSubjectId = if (q.subjectId != 0L) q.subjectId else (allTopicsMap[q.topicId]?.subjectId ?: 0L)
                if (resolvedSubjectId !in delSubjectIds && q.topicId !in delTopicIds) {
                    val topicName = allTopicsMap[q.topicId]?.name ?: "Topic"
                    entriesBySubject.getOrPut(resolvedSubjectId) { mutableListOf() }.add(
                        TrashEntry.QuestionEntry(question = q, topicName = topicName)
                    )
                }
            }

            // 4. Deleted Paper Folders under ACTIVE subjects
            delPaperFolders.filter { it.subjectId !in delSubjectIds }.forEach { folder ->
                val bundledPapersCount = delPapers.count { p ->
                    p.folderId == folder.id && p.deletedAt == folder.deletedAt
                }
                entriesBySubject.getOrPut(folder.subjectId) { mutableListOf() }.add(
                    TrashEntry.PaperFolderEntry(
                        folder = folder,
                        paperCount = bundledPapersCount
                    )
                )
            }

            // 5. Deleted full papers under ACTIVE subjects (not bundled inside a trashed PaperFolder)
            delPapers.filter { it.subjectId !in delSubjectIds }.forEach { paper ->
                val trashedParentFolder = delPaperFolderMap[paper.folderId]
                val bundledWithFolder = trashedParentFolder != null && trashedParentFolder.deletedAt == paper.deletedAt
                if (!bundledWithFolder) {
                    entriesBySubject.getOrPut(paper.subjectId) { mutableListOf() }.add(
                        TrashEntry.PaperEntry(paper = paper)
                    )
                }
            }

            // 6. Deleted written notes under ACTIVE subjects
            delNotes.filter { it.subjectId !in delSubjectIds }.forEach { note ->
                entriesBySubject.getOrPut(note.subjectId) { mutableListOf() }.add(
                    TrashEntry.NoteEntry(note = note)
                )
            }

            // 7. Deleted PDFs under ACTIVE subjects
            delDocs.filter { it.subjectId !in delSubjectIds }.forEach { doc ->
                entriesBySubject.getOrPut(doc.subjectId) { mutableListOf() }.add(
                    TrashEntry.DocumentEntry(document = doc)
                )
            }

            // 8. Deleted Note Folders under ACTIVE subjects
            delFolders.filter { it.subjectId !in delSubjectIds }.forEach { folder ->
                entriesBySubject.getOrPut(folder.subjectId) { mutableListOf() }.add(
                    TrashEntry.FolderEntry(folder = folder)
                )
            }

            // 9. Cleared AI import jobs under ACTIVE subjects
            delAiJobs.filter { it.subjectId !in delSubjectIds }.forEach { job ->
                val topicName = allTopicsMap[job.topicId]?.name ?: "Topic"
                val papers = aiImportDao.getPapersForJobSync(job.id)
                val results = aiImportDao.getAllResultsForJobSync(job.id)
                    .count { it.status != AiImportResultEntity.STATUS_DISMISSED }
                entriesBySubject.getOrPut(job.subjectId) { mutableListOf() }.add(
                    TrashEntry.AiJobEntry(
                        job = job,
                        topicName = topicName,
                        paperCount = papers.size.coerceAtLeast(job.totalPapers),
                        resultCount = results
                    )
                )
            }

            // 10. Deleted Reference Sheets under ACTIVE subjects
            delRefSheets.filter { it.subjectId !in delSubjectIds }.forEach { sheet ->
                entriesBySubject.getOrPut(sheet.subjectId) { mutableListOf() }.add(
                    TrashEntry.ReferenceSheetEntry(
                        sheet = sheet,
                        imageCount = sheet.getImagePaths().size,
                        topicCount = if (sheet.allTopics) 0 else sheet.getTopicIds().size
                    )
                )
            }

            entriesBySubject.map { (subjectId, entries) ->
                val subj = allSubjectsMap[subjectId]
                TrashSubjectGroup(
                    subjectId = subjectId,
                    subjectName = subj?.name ?: "Unassigned Subject",
                    subjectColor = subj?.color ?: 0xFF0F766EL,
                    isSubjectTrashed = subj?.deletedAt != null,
                    entries = entries.sortedByDescending { it.deletedAt }
                )
            }.sortedByDescending { group -> group.entries.maxOfOrNull { it.deletedAt } ?: 0L }
        }
    }

    suspend fun restoreSubject(subjectId: Long) {
        database.withTransaction {
            subjectDao.restoreSubjectById(subjectId)
            topicDao.restoreTopicsForSubject(subjectId)
            questionDao.restoreQuestionsForSubject(subjectId)
            paperFolderDao.restoreFoldersForSubject(subjectId)
            paperDao.restorePapersForSubject(subjectId)
            noteDao.restoreNotesForSubject(subjectId)
            noteFolderDao.restoreFoldersForSubject(subjectId)
            noteDocumentDao.restoreDocumentsForSubject(subjectId)
            referenceSheetDao.restoreSheetsForSubject(subjectId)
            aiImportDao.restoreJobsForSubject(subjectId)
        }
    }

    suspend fun restoreReferenceSheet(sheetId: Long) {
        database.withTransaction {
            val sheet = referenceSheetDao.getSheetByIdIncludingTrashSync(sheetId) ?: return@withTransaction
            val parentSubject = subjectDao.getSubjectByIdIncludingTrashSync(sheet.subjectId)
            if (parentSubject?.deletedAt != null) {
                subjectDao.restoreSubjectById(parentSubject.id)
            }
            referenceSheetDao.restoreSheetById(sheetId)
        }
    }

    suspend fun restoreAiJob(jobId: Long) {
        database.withTransaction {
            val job = aiImportDao.getJobByIdIncludingTrashSync(jobId) ?: return@withTransaction
            val parentSubject = subjectDao.getSubjectByIdIncludingTrashSync(job.subjectId)
            if (parentSubject?.deletedAt != null) {
                subjectDao.restoreSubjectById(parentSubject.id)
            }
            val parentTopic = topicDao.getTopicByIdIncludingTrashSync(job.topicId)
            if (parentTopic?.deletedAt != null) {
                topicDao.restoreTopicById(parentTopic.id)
            }
            aiImportDao.restoreJobById(jobId)
        }
    }

    suspend fun restorePaper(paperId: Long) {
        database.withTransaction {
            val paper = paperDao.getPaperByIdIncludingTrashSync(paperId) ?: return@withTransaction
            val parentSubject = subjectDao.getSubjectByIdIncludingTrashSync(paper.subjectId)
            if (parentSubject?.deletedAt != null) {
                subjectDao.restoreSubjectById(parentSubject.id)
            }
            val parentFolder = paperFolderDao.getFolderByIdIncludingTrashSync(paper.folderId)
            if (parentFolder?.deletedAt != null) {
                paperFolderDao.restoreFolderById(parentFolder.id)
            }
            paperDao.restorePaperById(paperId)
        }
    }

    suspend fun restorePaperFolder(folderId: Long) {
        database.withTransaction {
            val folder = paperFolderDao.getFolderByIdIncludingTrashSync(folderId) ?: return@withTransaction
            val parentSubject = subjectDao.getSubjectByIdIncludingTrashSync(folder.subjectId)
            if (parentSubject?.deletedAt != null) {
                subjectDao.restoreSubjectById(parentSubject.id)
            }
            val folderDeletedAt = folder.deletedAt
            paperFolderDao.restoreFolderById(folderId)
            if (folderDeletedAt != null) {
                paperDao.restorePapersForFolderMatchingDeletedAt(folderId, folderDeletedAt)
            } else {
                paperDao.restorePapersForFolder(folderId)
            }
        }
    }

    /**
     * Restores a topic along with all its trashed questions (and parent subject if trashed).
     */
    suspend fun restoreTopic(topicId: Long) {
        database.withTransaction {
            val topic = topicDao.getTopicByIdIncludingTrashSync(topicId) ?: return@withTransaction
            val parentSubject = subjectDao.getSubjectByIdIncludingTrashSync(topic.subjectId)
            if (parentSubject?.deletedAt != null) {
                subjectDao.restoreSubjectById(parentSubject.id)
            }
            topicDao.restoreTopicById(topicId)
            questionDao.restoreQuestionsForTopic(topicId)
        }
    }

    suspend fun restoreQuestion(questionId: Long) {
        database.withTransaction {
            val q = questionDao.getQuestionByIdIncludingTrashSync(questionId) ?: return@withTransaction
            val topic = topicDao.getTopicByIdIncludingTrashSync(q.topicId)
            val resolvedSubjectId = topic?.subjectId ?: q.subjectId
            val subject = subjectDao.getSubjectByIdIncludingTrashSync(resolvedSubjectId)
            if (subject?.deletedAt != null) {
                subjectDao.restoreSubjectById(subject.id)
            }
            if (topic?.deletedAt != null) {
                topicDao.restoreTopicById(topic.id)
            }
            questionDao.restoreQuestionById(questionId)
        }
    }

    suspend fun restoreNote(noteId: Long) {
        database.withTransaction {
            val note = noteDao.getNoteByIdIncludingTrashSync(noteId) ?: return@withTransaction
            val subject = subjectDao.getSubjectByIdIncludingTrashSync(note.subjectId)
            if (subject?.deletedAt != null) {
                subjectDao.restoreSubjectById(subject.id)
            }
            noteDao.restoreNoteById(noteId)
        }
    }

    suspend fun restoreNoteDocument(documentId: Long) {
        database.withTransaction {
            val doc = noteDocumentDao.getDocumentByIdIncludingTrashSync(documentId) ?: return@withTransaction
            val subject = subjectDao.getSubjectByIdIncludingTrashSync(doc.subjectId)
            if (subject?.deletedAt != null) {
                subjectDao.restoreSubjectById(subject.id)
            }
            doc.folderId?.let { fId ->
                val folder = noteFolderDao.getFolderByIdIncludingTrashSync(fId)
                if (folder?.deletedAt != null) {
                    noteFolderDao.restoreFolderById(fId)
                }
            }
            noteDocumentDao.restoreDocumentById(documentId)
        }
    }

    suspend fun restoreNoteFolder(folderId: Long) {
        database.withTransaction {
            val folder = noteFolderDao.getFolderByIdIncludingTrashSync(folderId) ?: return@withTransaction
            val subject = subjectDao.getSubjectByIdIncludingTrashSync(folder.subjectId)
            if (subject?.deletedAt != null) {
                subjectDao.restoreSubjectById(subject.id)
            }
            noteFolderDao.restoreFolderById(folderId)
        }
    }

    suspend fun deleteQuestionForever(questionId: Long) {
        val q = questionDao.getQuestionByIdIncludingTrashSync(questionId) ?: return
        val candidatePaths = listOfNotNull(q.questionImagePath, q.answerImagePath)
        questionDao.deleteQuestionById(questionId)
        StorageManager.deletePathsIfUnreferenced(database, candidatePaths)
    }

    suspend fun deletePaperForever(paperId: Long) {
        val paper = paperDao.getPaperByIdIncludingTrashSync(paperId) ?: return
        val candidatePaths = listOfNotNull(paper.paperPdfPath, paper.memoPdfPath, paper.coverPath)
        paperDao.deletePaperById(paperId)
        StorageManager.deletePaperFilesIfUnreferenced(database, candidatePaths)
    }

    suspend fun deletePaperFolderForever(folderId: Long) {
        val candidatePaths = paperDao.getAllPapersIncludingTrashSync()
            .filter { it.folderId == folderId }
            .flatMap { listOfNotNull(it.paperPdfPath, it.memoPdfPath, it.coverPath) }
        paperFolderDao.deleteFolderById(folderId)
        StorageManager.deletePaperFilesIfUnreferenced(database, candidatePaths)
    }

    suspend fun deleteTopicForever(topicId: Long) {
        val candidatePaths = questionDao.getAllQuestionsIncludingTrashSync()
            .filter { it.topicId == topicId }
            .flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
        topicDao.deleteTopicById(topicId)
        StorageManager.deletePathsIfUnreferenced(database, candidatePaths)
    }

    suspend fun deleteSubjectForever(context: Context, subjectId: Long) {
        val candidateQuestionPaths = questionDao.getAllQuestionsIncludingTrashSync()
            .filter { it.subjectId == subjectId }
            .flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
        val topicQuestionPaths = topicDao.getDeletedTopicsForSubjectSync(subjectId)
            .flatMap { t ->
                questionDao.getDeletedQuestionsForTopicSync(t.id)
                    .flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
            }
        val notes = noteDao.getAllNotesIncludingTrashSync().filter { it.subjectId == subjectId }
        val noteAttPaths = notes.flatMap { it.getAttachments().map { att -> att.filePath } }
        val notePicPaths = notes.flatMap { note ->
            note.getPictureRelativePaths().mapNotNull { rel ->
                NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath
            }
        }
        val docs = noteDocumentDao.getAllDocumentsIncludingTrashSync().filter { it.subjectId == subjectId }
        val docPaths = docs.flatMap { listOfNotNull(it.filePath, it.coverPath) }
        val papers = paperDao.getAllPapersIncludingTrashSync().filter { it.subjectId == subjectId }
        val paperPaths = papers.flatMap { listOfNotNull(it.paperPdfPath, it.memoPdfPath, it.coverPath) }
        val refSheets = referenceSheetDao.getAllSheetsIncludingTrashSync().filter { it.subjectId == subjectId }
        val refSheetPaths = refSheets.flatMap { sheet ->
            sheet.getImagePaths().mapNotNull { rel ->
                ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath
            }
        }
        val aiJobs = aiImportDao.getAllJobsIncludingTrashSync().filter { it.subjectId == subjectId }

        subjectDao.deleteSubjectById(subjectId)

        StorageManager.deletePathsIfUnreferenced(database, candidateQuestionPaths + topicQuestionPaths)
        StorageManager.deleteDocumentFilesIfUnreferenced(database, noteAttPaths + notePicPaths + docPaths + paperPaths + refSheetPaths, context)
        aiJobs.forEach { AiImportStorageManager.deleteJobDir(context, it.id) }
        docs.forEach { PdfPrefsManager.deleteDocumentPrefs(context, "doc_${it.id}") }
        notes.forEach { n ->
            n.getAttachments().forEach { PdfPrefsManager.deleteDocumentPrefs(context, it.id) }
        }
    }

    suspend fun deleteNoteForever(context: Context, noteId: Long) {
        val note = noteDao.getNoteByIdIncludingTrashSync(noteId) ?: return
        val attPaths = note.getAttachments().map { it.filePath }
        val picPaths = note.getPictureRelativePaths().mapNotNull { rel ->
            NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath
        }
        noteDao.deleteNoteById(noteId)
        StorageManager.deleteDocumentFilesIfUnreferenced(database, attPaths + picPaths, context)
        note.getAttachments().forEach { PdfPrefsManager.deleteDocumentPrefs(context, it.id) }
    }

    suspend fun deleteNoteDocumentForever(context: Context, documentId: Long) {
        val doc = noteDocumentDao.getDocumentByIdIncludingTrashSync(documentId) ?: return
        noteDocumentDao.deleteDocumentById(documentId)
        StorageManager.deleteDocumentFilesIfUnreferenced(database, listOf(doc.filePath, doc.coverPath), context)
        PdfPrefsManager.deleteDocumentPrefs(context, "doc_$documentId")
    }

    suspend fun deleteNoteFolderForever(folderId: Long) {
        noteFolderDao.deleteFolderById(folderId)
    }

    suspend fun deleteReferenceSheetForever(context: Context, sheetId: Long) {
        val sheet = referenceSheetDao.getSheetByIdIncludingTrashSync(sheetId) ?: return
        val candidatePaths = sheet.getImagePaths().mapNotNull { rel ->
            ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath
        }
        referenceSheetDao.deleteSheetById(sheetId)
        StorageManager.deleteDocumentFilesIfUnreferenced(database, candidatePaths, context)
    }

    suspend fun deleteAiJobForever(context: Context, jobId: Long) {
        aiImportDao.deleteJobById(jobId)
        AiImportStorageManager.deleteJobDir(context, jobId)
    }

    suspend fun emptyTrash(context: Context) {
        val trashedQuestions = questionDao.getAllQuestionsIncludingTrashSync().filter { it.deletedAt != null }
        val trashedNotes = noteDao.getAllNotesIncludingTrashSync().filter { it.deletedAt != null }
        val trashedDocs = noteDocumentDao.getAllDocumentsIncludingTrashSync().filter { it.deletedAt != null }
        val trashedPapers = paperDao.getAllPapersIncludingTrashSync().filter { it.deletedAt != null }
        val trashedRefSheets = referenceSheetDao.getAllSheetsIncludingTrashSync().filter { it.deletedAt != null }
        val trashedAiJobs = aiImportDao.getAllJobsIncludingTrashSync().filter { it.deletedAt != null }

        val qPaths = trashedQuestions.flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
        val docPaths = trashedDocs.flatMap { listOfNotNull(it.filePath, it.coverPath) } +
            trashedNotes.flatMap { it.getAttachments().map { att -> att.filePath } } +
            trashedNotes.flatMap { n ->
                n.getPictureRelativePaths().mapNotNull { rel ->
                    NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath
                }
            } +
            trashedPapers.flatMap { listOfNotNull(it.paperPdfPath, it.memoPdfPath, it.coverPath) } +
            trashedRefSheets.flatMap { s ->
                s.getImagePaths().mapNotNull { rel ->
                    ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath
                }
            }

        database.withTransaction {
            aiImportDao.deleteAllTrashedJobs()
            questionDao.deleteAllTrashedQuestions()
            paperDao.deleteAllTrashedPapers()
            paperFolderDao.deleteAllTrashedFolders()
            noteDocumentDao.deleteAllTrashedDocuments()
            noteFolderDao.deleteAllTrashedFolders()
            noteDao.deleteAllTrashedNotes()
            referenceSheetDao.deleteAllTrashedSheets()
            topicDao.deleteAllTrashedTopics()
            subjectDao.deleteAllTrashedSubjects()
        }

        StorageManager.deletePathsIfUnreferenced(database, qPaths)
        StorageManager.deleteDocumentFilesIfUnreferenced(database, docPaths, context)
        trashedAiJobs.forEach { AiImportStorageManager.deleteJobDir(context, it.id) }
        trashedDocs.forEach { PdfPrefsManager.deleteDocumentPrefs(context, "doc_${it.id}") }
        trashedNotes.forEach { n ->
            n.getAttachments().forEach { PdfPrefsManager.deleteDocumentPrefs(context, it.id) }
        }
    }

    companion object {
        private const val PREFS_NAME = "studyvault_prefs"
        private const val KEY_LEGACY_DONE_MIGRATED = "done_prefs_migrated_v23"
        private const val LEGACY_PRACTICE_DONE_PREFS = "studyvault_practice_done_prefs"
        private const val KEY_LEGACY_DONE_IDS = "done_question_ids"
    }
}

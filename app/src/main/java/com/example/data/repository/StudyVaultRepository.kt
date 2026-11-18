package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.QuizResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.CompressionQuality
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.ImportCacheManager
import com.example.data.util.NoteAttachmentManager
import com.example.data.util.PdfPrefsManager
import com.example.data.util.RecompressionReport
import com.example.data.util.StorageManager
import com.example.data.util.StorageSummary
import com.example.ui.theme.firstUnusedColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

data class StudyVaultStats(
    val totalSubjects: Int = 0,
    val totalTopics: Int = 0,
    val totalQuestions: Int = 0,
    val totalFavourites: Int = 0
)

data class SubjectStudyMeta(
    val questionCount: Int = 0,
    val lastQuizResult: QuizResultEntity? = null
)

class StudyVaultRepository(private val database: AppDatabase) {
    private val subjectDao = database.subjectDao()
    private val topicDao = database.topicDao()
    private val noteDao = database.noteDao()
    private val noteFolderDao = database.noteFolderDao()
    private val noteDocumentDao = database.noteDocumentDao()
    private val questionDao = database.questionDao()
    private val quizResultDao = database.quizResultDao()
    private val statsDao = database.statsDao()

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
    suspend fun runStartupCleanup(context: Context) {
        ImportCacheManager.clearImportCache(context)
        StorageManager.cleanupOrphanedFiles(context, database)
    }

    suspend fun getStorageSummary(context: Context): StorageSummary =
        StorageManager.calculateStorageSummary(context, database)

    suspend fun compressExistingQuestions(
        context: Context,
        quality: CompressionQuality,
        onProgress: (Int, Int) -> Unit
    ): RecompressionReport =
        StorageManager.compressExistingQuestions(context, database, quality, onProgress)

    // ---------------- Subjects ----------------
    val allSubjects: Flow<List<SubjectEntity>> = subjectDao.getAllSubjects()

    fun getSubjectById(id: Long): Flow<SubjectEntity?> = subjectDao.getSubjectById(id)

    suspend fun insertSubject(name: String, color: Long): Long {
        val subject = SubjectEntity(name = name.trim(), color = color)
        return subjectDao.insertSubject(subject)
    }

    suspend fun updateSubject(id: Long, name: String, color: Long) {
        val existing = subjectDao.getSubjectByIdSync(id)
        val subject = SubjectEntity(
            id = id,
            name = name.trim(),
            color = color,
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        subjectDao.updateSubject(subject)
    }

    suspend fun deleteSubject(subject: SubjectEntity) {
        val candidatePaths = questionDao.getQuestionsForSubjectSync(subject.id)
            .flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
        val noteAttachments = mutableListOf<NoteAttachment>()
        val allNotes = noteDao.getAllNotesSync().filter { it.subjectId == subject.id }
        allNotes.forEach { noteAttachments.addAll(it.getAttachments()) }
        val docPaths = noteDocumentDao.getDocumentsForSubjectSync(subject.id)
            .flatMap { listOfNotNull(it.filePath, it.coverPath) }

        subjectDao.deleteSubject(subject)

        StorageManager.deletePathsIfUnreferenced(database, candidatePaths)
        StorageManager.deleteDocumentFilesIfUnreferenced(
            database,
            noteAttachments.map { it.filePath } + docPaths
        )
    }

    suspend fun deleteSubjectById(id: Long) {
        val existing = subjectDao.getSubjectByIdSync(id)
        if (existing != null) {
            deleteSubject(existing)
        } else {
            subjectDao.deleteSubjectById(id)
        }
    }

    // ---------------- Topics ----------------
    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>> =
        topicDao.getTopicsForSubject(subjectId)

    suspend fun insertTopic(subjectId: Long, name: String, color: Long? = null): Long {
        val resolvedColor = color ?: run {
            val used = topicDao.getTopicsForSubjectSync(subjectId).map { it.color }.toSet()
            firstUnusedColor(used)
        }
        val topic = TopicEntity(subjectId = subjectId, name = name.trim(), color = resolvedColor)
        return topicDao.insertTopic(topic)
    }

    suspend fun updateTopic(id: Long, subjectId: Long, name: String, color: Long? = null) {
        val existingColor = color ?: topicDao.getTopicByIdSync(id)?.color ?: firstUnusedColor(emptySet())
        val topic = TopicEntity(id = id, subjectId = subjectId, name = name.trim(), color = existingColor)
        topicDao.updateTopic(topic)
    }

    suspend fun deleteTopicById(id: Long) {
        val candidatePaths = questionDao.getQuestionsForTopicSync(id)
            .flatMap { listOfNotNull(it.questionImagePath, it.answerImagePath) }
        topicDao.deleteTopicById(id)
        StorageManager.deletePathsIfUnreferenced(database, candidatePaths)
    }

    // ---------------- Notes ----------------
    fun getNotesForSubject(subjectId: Long): Flow<List<NoteEntity>> =
        noteDao.getNotesForSubject(subjectId)

    fun getNoteById(id: Long): Flow<NoteEntity?> = noteDao.getNoteById(id)

    suspend fun insertNote(
        subjectId: Long,
        title: String,
        body: String,
        attachmentsJson: String = "[]"
    ): Long {
        val note = NoteEntity(
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            attachmentsJson = attachmentsJson,
            updatedAt = System.currentTimeMillis()
        )
        return noteDao.insertNote(note)
    }

    suspend fun updateNote(
        id: Long,
        subjectId: Long,
        title: String,
        body: String,
        attachmentsJson: String? = null
    ) {
        val existing = noteDao.getNoteByIdSync(id)
        val resolvedAttachments = attachmentsJson ?: existing?.attachmentsJson ?: "[]"
        val note = NoteEntity(
            id = id,
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            attachmentsJson = resolvedAttachments,
            updatedAt = System.currentTimeMillis()
        )
        noteDao.updateNote(note)

        // Clean up any attachment files removed during editing
        if (existing != null && attachmentsJson != null) {
            val newPaths = NoteAttachment.listFromJsonString(attachmentsJson).map { it.filePath }.toSet()
            val removedPaths = existing.getAttachments()
                .map { it.filePath }
                .filter { it !in newPaths }
            deleteUnreferencedNoteAttachmentFiles(removedPaths)
        }
    }

    suspend fun deleteNoteById(id: Long) {
        val existing = noteDao.getNoteByIdSync(id)
        noteDao.deleteNoteById(id)
        if (existing != null) {
            deleteUnreferencedNoteAttachmentFiles(existing.getAttachments().map { it.filePath })
        }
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

    suspend fun deletePdfAttachment(context: Context, noteId: Long, attachmentId: String) {
        val note = noteDao.getNoteByIdSync(noteId) ?: return
        val target = note.getAttachments().firstOrNull { it.id == attachmentId }
        val remaining = note.getAttachments().filterNot { it.id == attachmentId }

        if (remaining.isEmpty() && note.body.isBlank()) {
            noteDao.deleteNoteById(noteId)
        } else {
            noteDao.updateNote(
                note.copy(
                    attachmentsJson = NoteAttachment.listToJsonString(remaining),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        if (target != null) {
            deleteUnreferencedNoteAttachmentFiles(listOf(target.filePath))
            PdfPrefsManager.deleteDocumentPrefs(context, target.id)
        }
    }

    private suspend fun deleteUnreferencedNoteAttachmentFiles(candidatePaths: List<String>) {
        StorageManager.deleteDocumentFilesIfUnreferenced(database, candidatePaths)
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

    suspend fun deleteNoteFolder(folderId: Long) {
        noteFolderDao.deleteFolderById(folderId)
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

    suspend fun deleteNoteDocument(context: Context, documentId: Long) {
        val existing = noteDocumentDao.getDocumentByIdSync(documentId) ?: return
        noteDocumentDao.deleteDocumentById(documentId)
        StorageManager.deleteDocumentFilesIfUnreferenced(
            database,
            listOf(existing.filePath, existing.coverPath)
        )
        PdfPrefsManager.deleteDocumentPrefs(context, "doc_$documentId")
    }

    // ---------------- Questions ----------------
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

    fun getSubjectStudyMeta(subjectId: Long): Flow<SubjectStudyMeta> = combine(
        questionDao.getQuestionCountForSubject(subjectId),
        quizResultDao.getLatestQuizResultForSubject(subjectId)
    ) { count, lastQuiz ->
        SubjectStudyMeta(questionCount = count, lastQuizResult = lastQuiz)
    }

    suspend fun insertQuestion(
        topicId: Long,
        questionImagePath: String?,
        answerImagePath: String?,
        label: String?,
        isFavourite: Boolean = false,
        subjectId: Long? = null
    ): Long = database.withTransaction {
        val resolvedSubjectId = subjectId ?: (topicDao.getTopicByIdSync(topicId)?.subjectId ?: 0L)
        val question = QuestionEntity(
            subjectId = resolvedSubjectId,
            topicId = topicId,
            questionImagePath = questionImagePath,
            answerImagePath = answerImagePath,
            isFavourite = isFavourite,
            label = label?.trim()?.ifBlank { null }
        )
        questionDao.insertQuestion(question)
    }

    suspend fun updateQuestionLabel(id: Long, label: String?) {
        questionDao.updateQuestionLabel(id, label?.trim()?.ifBlank { null })
    }

    suspend fun replaceQuestionCrop(questionId: Long, newImagePath: String) {
        val oldPath = questionDao.getQuestionByIdSync(questionId)?.questionImagePath
        questionDao.updateQuestionImagePath(questionId, newImagePath)
        if (!oldPath.isNullOrBlank() && oldPath != newImagePath) {
            StorageManager.deletePathsIfUnreferenced(database, listOf(oldPath))
        }
    }

    suspend fun replaceAnswerCrop(questionId: Long, newImagePath: String) {
        val oldPath = questionDao.getQuestionByIdSync(questionId)?.answerImagePath
        questionDao.updateAnswerImagePath(questionId, newImagePath)
        if (!oldPath.isNullOrBlank() && oldPath != newImagePath) {
            StorageManager.deletePathsIfUnreferenced(database, listOf(oldPath))
        }
    }

    suspend fun moveQuestionToTopic(id: Long, newTopicId: Long) {
        questionDao.moveQuestionToTopic(id, newTopicId)
    }

    suspend fun setQuestionFavourite(id: Long, isFavourite: Boolean) {
        questionDao.updateFavourite(id, isFavourite)
    }

    suspend fun deleteQuestion(question: QuestionEntity) {
        val candidatePaths = listOfNotNull(question.questionImagePath, question.answerImagePath)
        questionDao.deleteQuestion(question)
        StorageManager.deletePathsIfUnreferenced(database, candidatePaths)
    }

    suspend fun isCropDuplicateInSubject(subjectId: Long, candidateHash: String): Boolean {
        if (candidateHash.isBlank()) return false
        val questions = questionDao.getQuestionsForSubjectSync(subjectId)
        for (q in questions) {
            val qPath = q.questionImagePath
            if (!qPath.isNullOrBlank()) {
                val hash = ImageProcessingUtils.computeFileSha256(qPath)
                if (hash != null && hash.equals(candidateHash, ignoreCase = true)) {
                    return true
                }
            }
        }
        return false
    }

    // ---------------- Quiz Results ----------------
    suspend fun saveQuizResult(subjectId: Long, score: Int, total: Int): Long {
        val result = QuizResultEntity(
            subjectId = subjectId,
            score = score,
            total = total,
            takenAt = System.currentTimeMillis()
        )
        return quizResultDao.insertQuizResult(result)
    }

    fun getLatestQuizResultForSubject(subjectId: Long): Flow<QuizResultEntity?> =
        quizResultDao.getLatestQuizResultForSubject(subjectId)
}

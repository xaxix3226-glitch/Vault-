package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.dao.QuestionWithTopicInfo
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.QuizResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.ImageStorageManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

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

    // ---------------- Subjects ----------------
    val allSubjects: Flow<List<SubjectEntity>> = subjectDao.getAllSubjects()

    fun getSubjectById(id: Long): Flow<SubjectEntity?> = subjectDao.getSubjectById(id)

    suspend fun insertSubject(name: String, color: Long): Long {
        val subject = SubjectEntity(name = name.trim(), color = color)
        return subjectDao.insertSubject(subject)
    }

    suspend fun updateSubject(id: Long, name: String, color: Long) {
        val subject = SubjectEntity(id = id, name = name.trim(), color = color)
        subjectDao.updateSubject(subject)
    }

    suspend fun deleteSubject(subject: SubjectEntity) {
        subjectDao.deleteSubject(subject)
    }

    suspend fun deleteSubjectById(id: Long) {
        subjectDao.deleteSubjectById(id)
    }

    // ---------------- Topics ----------------
    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>> =
        topicDao.getTopicsForSubject(subjectId)

    suspend fun insertTopic(subjectId: Long, name: String): Long {
        val topic = TopicEntity(subjectId = subjectId, name = name.trim())
        return topicDao.insertTopic(topic)
    }

    suspend fun updateTopic(id: Long, subjectId: Long, name: String) {
        val topic = TopicEntity(id = id, subjectId = subjectId, name = name.trim())
        topicDao.updateTopic(topic)
    }

    suspend fun deleteTopicById(id: Long) {
        topicDao.deleteTopicById(id)
    }

    // ---------------- Notes ----------------
    fun getNotesForSubject(subjectId: Long): Flow<List<NoteEntity>> =
        noteDao.getNotesForSubject(subjectId)

    fun getNoteById(id: Long): Flow<NoteEntity?> = noteDao.getNoteById(id)

    suspend fun insertNote(subjectId: Long, title: String, body: String): Long {
        val note = NoteEntity(
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            updatedAt = System.currentTimeMillis()
        )
        return noteDao.insertNote(note)
    }

    suspend fun updateNote(id: Long, subjectId: Long, title: String, body: String) {
        val note = NoteEntity(
            id = id,
            subjectId = subjectId,
            title = title.trim(),
            body = body.trim(),
            updatedAt = System.currentTimeMillis()
        )
        noteDao.updateNote(note)
    }

    suspend fun deleteNoteById(id: Long) {
        noteDao.deleteNoteById(id)
    }

    // ---------------- Questions ----------------
    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>> =
        questionDao.getQuestionsForTopic(topicId)

    suspend fun getQuestionsForTopicSync(topicId: Long): List<QuestionEntity> =
        questionDao.getQuestionsForTopicSync(topicId)

    fun getQuestionsForTopics(topicIds: List<Long>): Flow<List<QuestionEntity>> =
        questionDao.getQuestionsForTopics(topicIds)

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
        isFavourite: Boolean = false
    ): Long {
        val question = QuestionEntity(
            topicId = topicId,
            questionImagePath = questionImagePath,
            answerImagePath = answerImagePath,
            isFavourite = isFavourite,
            label = label?.trim()?.ifBlank { null }
        )
        return questionDao.insertQuestion(question)
    }

    suspend fun updateQuestionLabel(id: Long, label: String?) {
        questionDao.updateQuestionLabel(id, label?.trim()?.ifBlank { null })
    }

    suspend fun replaceQuestionCrop(questionId: Long, newImagePath: String) {
        val oldQuestion = questionDao.getQuestionByIdSync(questionId)
        if (oldQuestion?.questionImagePath != null && oldQuestion.questionImagePath != newImagePath) {
            ImageStorageManager.deleteInternalImage(oldQuestion.questionImagePath)
        }
        questionDao.updateQuestionImagePath(questionId, newImagePath)
    }

    suspend fun replaceAnswerCrop(questionId: Long, newImagePath: String) {
        val oldQuestion = questionDao.getQuestionByIdSync(questionId)
        if (oldQuestion?.answerImagePath != null && oldQuestion.answerImagePath != newImagePath) {
            ImageStorageManager.deleteInternalImage(oldQuestion.answerImagePath)
        }
        questionDao.updateAnswerImagePath(questionId, newImagePath)
    }

    suspend fun moveQuestionToTopic(id: Long, newTopicId: Long) {
        questionDao.moveQuestionToTopic(id, newTopicId)
    }

    suspend fun setQuestionFavourite(id: Long, isFavourite: Boolean) {
        questionDao.updateFavourite(id, isFavourite)
    }

    suspend fun deleteQuestion(question: QuestionEntity) {
        ImageStorageManager.deleteInternalImage(question.questionImagePath)
        ImageStorageManager.deleteInternalImage(question.answerImagePath)
        questionDao.deleteQuestion(question)
    }

    suspend fun isCropDuplicateInSubject(subjectId: Long, candidateHash: String): Boolean {
        if (candidateHash.isBlank()) return false
        val questions = questionDao.getQuestionsForSubjectSync(subjectId)
        for (q in questions) {
            val qPath = q.questionImagePath
            if (!qPath.isNullOrBlank()) {
                val hash = com.example.data.util.ImageProcessingUtils.computeFileSha256(qPath)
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

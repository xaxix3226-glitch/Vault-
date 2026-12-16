package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.QuestionEntity
import kotlinx.coroutines.flow.Flow

data class QuestionWithTopicInfo(
    val id: Long,
    val topicId: Long,
    val topicName: String,
    val questionImagePath: String?,
    val answerImagePath: String?,
    val isFavourite: Boolean,
    val label: String?,
    val marks: Int? = null,
    val timeTakenSeconds: Int? = null,
    val lastAttemptAt: Long? = null,
    val isRevisit: Boolean = false,
    val practisedAt: Long? = null,
    val paperYear: Int? = null,
    val paperType: String? = null,
    val isDone: Boolean = false
)

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions WHERE topicId = :topicId AND deletedAt IS NULL ORDER BY sortIndex ASC, id ASC")
    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE topicId = :topicId AND deletedAt IS NULL ORDER BY sortIndex ASC, id ASC")
    suspend fun getQuestionsForTopicSync(topicId: Long): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE topicId IN (:topicIds) AND deletedAt IS NULL ORDER BY sortIndex ASC, id ASC")
    fun getQuestionsForTopics(topicIds: List<Long>): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE topicId IN (:topicIds) AND deletedAt IS NULL ORDER BY sortIndex ASC, id ASC")
    suspend fun getQuestionsForTopicsSync(topicIds: List<Long>): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getQuestionById(id: Long): Flow<QuestionEntity?>

    @Query("SELECT * FROM questions WHERE id IN (:ids) AND deletedAt IS NULL ORDER BY sortIndex ASC, id ASC")
    fun getQuestionsByIds(ids: List<Long>): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getQuestionByIdSync(id: Long): QuestionEntity?

    @Query("SELECT * FROM questions WHERE id = :id LIMIT 1")
    suspend fun getQuestionByIdIncludingTrashSync(id: Long): QuestionEntity?

    @Query("SELECT COALESCE(MAX(sortIndex), -1) FROM questions WHERE topicId = :topicId")
    suspend fun getMaxSortIndexForTopicSync(topicId: Long): Int

    @Query("UPDATE questions SET sortIndex = :sortIndex WHERE id = :id")
    suspend fun updateQuestionSortIndex(id: Long, sortIndex: Int)

    @Query("""
        SELECT questions.id, questions.topicId, topics.name AS topicName,
               questions.questionImagePath, questions.answerImagePath,
               questions.isFavourite, questions.label, questions.marks,
               questions.timeTakenSeconds, questions.lastAttemptAt,
               questions.isRevisit, questions.practisedAt,
               questions.paperYear, questions.paperType, questions.isDone
        FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.isFavourite = 1
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
        ORDER BY topics.sortOrder ASC, topics.id ASC, questions.sortIndex ASC, questions.id ASC
    """)
    fun getFavouriteQuestionsForSubject(subjectId: Long): Flow<List<QuestionWithTopicInfo>>

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.isFavourite = 1
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
    """)
    fun getFavouriteCountForSubject(subjectId: Long): Flow<Int>

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.isRevisit = 1
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
    """)
    fun getRevisitCountForSubject(subjectId: Long): Flow<Int>

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
    """)
    fun getQuestionCountForSubject(subjectId: Long): Flow<Int>

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
    """)
    suspend fun getActiveQuestionCountForSubjectSync(subjectId: Long): Int

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.answerImagePath IS NOT NULL
          AND questions.answerImagePath != ''
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
    """)
    suspend fun getActiveMemoCountForSubjectSync(subjectId: Long): Int

    @Query("SELECT COUNT(*) FROM questions WHERE topicId = :topicId AND deletedAt IS NULL")
    suspend fun getActiveQuestionCountForTopicSync(topicId: Long): Int

    @Query("""
        SELECT COUNT(*) FROM questions
        WHERE topicId = :topicId
          AND answerImagePath IS NOT NULL
          AND answerImagePath != ''
          AND deletedAt IS NULL
    """)
    suspend fun getActiveMemoCountForTopicSync(topicId: Long): Int

    @Query("""
        SELECT questions.* FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
        ORDER BY topics.sortOrder ASC, topics.id ASC, questions.sortIndex ASC, questions.id ASC
    """)
    fun getQuestionsForSubject(subjectId: Long): Flow<List<QuestionEntity>>

    @Query("""
        SELECT questions.* FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
          AND questions.deletedAt IS NULL
          AND topics.deletedAt IS NULL
        ORDER BY topics.sortOrder ASC, topics.id ASC, questions.sortIndex ASC, questions.id ASC
    """)
    suspend fun getQuestionsForSubjectSync(subjectId: Long): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedQuestions(): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE topicId = :topicId AND deletedAt IS NOT NULL")
    suspend fun getDeletedQuestionsForTopicSync(topicId: Long): List<QuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: QuestionEntity): Long

    @Update
    suspend fun updateQuestion(question: QuestionEntity)

    @Query("UPDATE questions SET label = :label WHERE id = :id")
    suspend fun updateQuestionLabel(id: Long, label: String?)

    @Query("UPDATE questions SET marks = :marks WHERE id = :id")
    suspend fun updateQuestionMarks(id: Long, marks: Int?)

    @Query("UPDATE questions SET label = :label, marks = :marks WHERE id = :id")
    suspend fun updateQuestionLabelAndMarks(id: Long, label: String?, marks: Int?)

    @Query("UPDATE questions SET label = :label, marks = :marks, paperYear = :paperYear, paperType = :paperType WHERE id = :id")
    suspend fun updateQuestionDetails(id: Long, label: String?, marks: Int?, paperYear: Int?, paperType: String?)

    @Query("UPDATE questions SET paperYear = :paperYear, paperType = :paperType WHERE id = :id")
    suspend fun updateQuestionTags(id: Long, paperYear: Int?, paperType: String?)

    @Query("UPDATE questions SET questionHash = :hash WHERE id = :id")
    suspend fun updateQuestionHash(id: Long, hash: String?)

    @Query("UPDATE questions SET timeTakenSeconds = :timeTakenSeconds, lastAttemptAt = :lastAttemptAt WHERE id = :id")
    suspend fun updateQuestionAttemptSummary(id: Long, timeTakenSeconds: Int, lastAttemptAt: Long)

    @Query("UPDATE questions SET questionImagePath = :imagePath WHERE id = :id")
    suspend fun updateQuestionImagePath(id: Long, imagePath: String)

    @Query("UPDATE questions SET answerImagePath = :imagePath WHERE id = :id")
    suspend fun updateAnswerImagePath(id: Long, imagePath: String)

    @Query("UPDATE questions SET answerImagePath = :imagePath, answerSourceText = :answerSourceText, rendererVersion = :rendererVersion WHERE id = :id")
    suspend fun updateAnswerImageAndSourceText(
        id: Long,
        imagePath: String?,
        answerSourceText: String?,
        rendererVersion: Int = QuestionEntity.CURRENT_TEXT_RENDERER_VERSION
    )

    @Query(
        "UPDATE questions SET questionImagePath = :questionImagePath, answerImagePath = :answerImagePath, " +
            "questionHash = :questionHash, sourceText = :sourceText, answerSourceText = :answerSourceText, " +
            "rendererVersion = :rendererVersion WHERE id = :id"
    )
    suspend fun updateTextQuestionContent(
        id: Long,
        questionImagePath: String?,
        answerImagePath: String?,
        questionHash: String?,
        sourceText: String?,
        answerSourceText: String?,
        rendererVersion: Int = QuestionEntity.CURRENT_TEXT_RENDERER_VERSION
    )

    @Query("UPDATE questions SET topicId = :newTopicId WHERE id = :id")
    suspend fun moveQuestionToTopic(id: Long, newTopicId: Long)

    @Query("UPDATE questions SET topicId = :newTopicId WHERE id IN (:ids)")
    suspend fun moveQuestionsToTopic(ids: List<Long>, newTopicId: Long)

    @Query("UPDATE questions SET isFavourite = :isFavourite WHERE id = :id")
    suspend fun updateFavourite(id: Long, isFavourite: Boolean)

    @Query("UPDATE questions SET isFavourite = :isFavourite WHERE id IN (:ids)")
    suspend fun updateQuestionsFavourite(ids: List<Long>, isFavourite: Boolean)

    @Query("UPDATE questions SET isRevisit = :isRevisit WHERE id = :id")
    suspend fun updateRevisit(id: Long, isRevisit: Boolean)

    @Query("UPDATE questions SET isRevisit = :isRevisit WHERE id IN (:ids)")
    suspend fun updateQuestionsRevisit(ids: List<Long>, isRevisit: Boolean)

    @Query("UPDATE questions SET practisedAt = :practisedAt WHERE id = :id")
    suspend fun markQuestionPractisedAt(id: Long, practisedAt: Long)

    @Query("UPDATE questions SET isDone = :isDone WHERE id = :id")
    suspend fun updateQuestionDone(id: Long, isDone: Boolean)

    @Query("UPDATE questions SET isDone = 1 WHERE id IN (:ids)")
    suspend fun markQuestionsDoneByIds(ids: List<Long>)

    @Query("UPDATE questions SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteQuestionById(id: Long, deletedAt: Long)

    @Query("UPDATE questions SET deletedAt = :deletedAt WHERE id IN (:ids) AND deletedAt IS NULL")
    suspend fun softDeleteQuestionsByIds(ids: List<Long>, deletedAt: Long)

    @Query("UPDATE questions SET deletedAt = :deletedAt WHERE topicId = :topicId AND deletedAt IS NULL")
    suspend fun softDeleteQuestionsForTopic(topicId: Long, deletedAt: Long)

    @Query("""
        UPDATE questions SET deletedAt = :deletedAt
        WHERE deletedAt IS NULL
          AND (subjectId = :subjectId OR topicId IN (SELECT id FROM topics WHERE subjectId = :subjectId))
    """)
    suspend fun softDeleteQuestionsForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE questions SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreQuestionById(id: Long)

    @Query("UPDATE questions SET deletedAt = NULL WHERE topicId = :topicId AND deletedAt IS NOT NULL")
    suspend fun restoreQuestionsForTopic(topicId: Long)

    @Query("""
        UPDATE questions SET deletedAt = NULL
        WHERE deletedAt IS NOT NULL
          AND (subjectId = :subjectId OR topicId IN (SELECT id FROM topics WHERE subjectId = :subjectId))
    """)
    suspend fun restoreQuestionsForSubject(subjectId: Long)

    @Delete
    suspend fun deleteQuestion(question: QuestionEntity)

    @Query("DELETE FROM questions WHERE id = :id")
    suspend fun deleteQuestionById(id: Long)

    @Query("DELETE FROM questions WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedQuestions()

    @Query("SELECT * FROM questions WHERE deletedAt IS NULL ORDER BY id ASC")
    suspend fun getAllQuestionsSync(): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE deletedAt IS NULL ORDER BY id DESC")
    fun getAllActiveQuestionsFlow(): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions ORDER BY id ASC")
    suspend fun getAllQuestionsIncludingTrashSync(): List<QuestionEntity>

    @Query("UPDATE questions SET questionImagePath = :newPath WHERE questionImagePath = :oldPath")
    suspend fun replaceQuestionImagePathEverywhere(oldPath: String, newPath: String)

    @Query("UPDATE questions SET answerImagePath = :newPath WHERE answerImagePath = :oldPath")
    suspend fun replaceAnswerImagePathEverywhere(oldPath: String, newPath: String)
}

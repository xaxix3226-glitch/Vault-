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
    val marks: Int? = null
)

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions WHERE topicId = :topicId ORDER BY id ASC")
    fun getQuestionsForTopic(topicId: Long): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE topicId = :topicId ORDER BY id ASC")
    suspend fun getQuestionsForTopicSync(topicId: Long): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE topicId IN (:topicIds) ORDER BY id ASC")
    fun getQuestionsForTopics(topicIds: List<Long>): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE topicId IN (:topicIds) ORDER BY id ASC")
    suspend fun getQuestionsForTopicsSync(topicIds: List<Long>): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE id = :id LIMIT 1")
    fun getQuestionById(id: Long): Flow<QuestionEntity?>

    @Query("SELECT * FROM questions WHERE id IN (:ids) ORDER BY id ASC")
    fun getQuestionsByIds(ids: List<Long>): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE id = :id LIMIT 1")
    suspend fun getQuestionByIdSync(id: Long): QuestionEntity?

    @Query("""
        SELECT questions.id, questions.topicId, topics.name AS topicName,
               questions.questionImagePath, questions.answerImagePath,
               questions.isFavourite, questions.label, questions.marks
        FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId AND questions.isFavourite = 1
        ORDER BY topics.name ASC, questions.id ASC
    """)
    fun getFavouriteQuestionsForSubject(subjectId: Long): Flow<List<QuestionWithTopicInfo>>

    @Query("""
        SELECT COUNT(questions.id) FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
    """)
    fun getQuestionCountForSubject(subjectId: Long): Flow<Int>

    @Query("""
        SELECT questions.* FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
        ORDER BY questions.id ASC
    """)
    fun getQuestionsForSubject(subjectId: Long): Flow<List<QuestionEntity>>

    @Query("""
        SELECT questions.* FROM questions
        INNER JOIN topics ON questions.topicId = topics.id
        WHERE topics.subjectId = :subjectId
        ORDER BY questions.id ASC
    """)
    suspend fun getQuestionsForSubjectSync(subjectId: Long): List<QuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: QuestionEntity): Long

    @Update
    suspend fun updateQuestion(question: QuestionEntity)

    @Query("UPDATE questions SET label = :label WHERE id = :id")
    suspend fun updateQuestionLabel(id: Long, label: String?)

    @Query("UPDATE questions SET marks = :marks WHERE id = :id")
    suspend fun updateQuestionMarks(id: Long, marks: Int?)

    @Query("UPDATE questions SET questionImagePath = :imagePath WHERE id = :id")
    suspend fun updateQuestionImagePath(id: Long, imagePath: String)

    @Query("UPDATE questions SET answerImagePath = :imagePath WHERE id = :id")
    suspend fun updateAnswerImagePath(id: Long, imagePath: String)

    @Query("UPDATE questions SET topicId = :newTopicId WHERE id = :id")
    suspend fun moveQuestionToTopic(id: Long, newTopicId: Long)

    @Query("UPDATE questions SET isFavourite = :isFavourite WHERE id = :id")
    suspend fun updateFavourite(id: Long, isFavourite: Boolean)

    @Delete
    suspend fun deleteQuestion(question: QuestionEntity)

    @Query("DELETE FROM questions WHERE id = :id")
    suspend fun deleteQuestionById(id: Long)

    @Query("SELECT * FROM questions ORDER BY id ASC")
    suspend fun getAllQuestionsSync(): List<QuestionEntity>

    @Query("UPDATE questions SET questionImagePath = :newPath WHERE questionImagePath = :oldPath")
    suspend fun replaceQuestionImagePathEverywhere(oldPath: String, newPath: String)

    @Query("UPDATE questions SET answerImagePath = :newPath WHERE answerImagePath = :oldPath")
    suspend fun replaceAnswerImagePathEverywhere(oldPath: String, newPath: String)
}

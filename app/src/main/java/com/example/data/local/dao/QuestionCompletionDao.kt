package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.QuestionCompletionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestionCompletionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCompletion(completion: QuestionCompletionEntity): Long

    @Query("DELETE FROM question_completions WHERE id = :id")
    suspend fun deleteCompletionById(id: Long)

    @Query("""
        SELECT qc.* FROM question_completions qc
        INNER JOIN questions q ON qc.questionId = q.id
        WHERE q.deletedAt IS NULL
        ORDER BY qc.completedAt DESC, qc.id DESC
    """)
    fun getAllActiveCompletions(): Flow<List<QuestionCompletionEntity>>

    @Query("SELECT * FROM question_completions WHERE questionId = :questionId ORDER BY completedAt DESC, id DESC")
    fun getCompletionsForQuestion(questionId: Long): Flow<List<QuestionCompletionEntity>>

    @Query("SELECT * FROM question_completions WHERE questionId = :questionId ORDER BY completedAt DESC, id DESC")
    suspend fun getCompletionsForQuestionSync(questionId: Long): List<QuestionCompletionEntity>

    @Query("SELECT COUNT(*) FROM question_completions WHERE questionId = :questionId")
    suspend fun countCompletionsForQuestionSync(questionId: Long): Int

    @Query("SELECT * FROM question_completions ORDER BY id ASC")
    suspend fun getAllCompletionsSync(): List<QuestionCompletionEntity>
}

package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.QuestionAttemptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestionAttemptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttempt(attempt: QuestionAttemptEntity): Long

    @Query("SELECT * FROM question_attempts WHERE questionId = :questionId ORDER BY completedAt DESC")
    fun getAttemptsForQuestion(questionId: Long): Flow<List<QuestionAttemptEntity>>

    @Query("SELECT * FROM question_attempts WHERE questionId = :questionId ORDER BY completedAt DESC")
    suspend fun getAttemptsForQuestionSync(questionId: Long): List<QuestionAttemptEntity>
}

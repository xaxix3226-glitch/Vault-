package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.QuizResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuizResultDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuizResult(result: QuizResultEntity): Long

    @Query("SELECT * FROM quiz_results WHERE subjectId = :subjectId ORDER BY takenAt DESC LIMIT 1")
    fun getLatestQuizResultForSubject(subjectId: Long): Flow<QuizResultEntity?>

    @Query("SELECT * FROM quiz_results WHERE subjectId = :subjectId ORDER BY takenAt DESC")
    fun getQuizResultsForSubject(subjectId: Long): Flow<List<QuizResultEntity>>
}

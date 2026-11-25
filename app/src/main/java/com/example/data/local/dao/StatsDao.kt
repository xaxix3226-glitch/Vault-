package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StatsDao {
    @Query("SELECT COUNT(*) FROM subjects WHERE deletedAt IS NULL")
    fun getTotalSubjects(): Flow<Int>

    @Query("SELECT COUNT(*) FROM topics WHERE deletedAt IS NULL")
    fun getTotalTopics(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions WHERE deletedAt IS NULL")
    fun getTotalQuestions(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions WHERE isFavourite = 1 AND deletedAt IS NULL")
    fun getTotalFavourites(): Flow<Int>
}

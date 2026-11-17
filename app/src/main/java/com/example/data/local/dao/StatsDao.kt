package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StatsDao {
    @Query("SELECT COUNT(*) FROM subjects")
    fun getTotalSubjects(): Flow<Int>

    @Query("SELECT COUNT(*) FROM topics")
    fun getTotalTopics(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions")
    fun getTotalQuestions(): Flow<Int>

    @Query("SELECT COUNT(*) FROM questions WHERE isFavourite = 1")
    fun getTotalFavourites(): Flow<Int>
}

package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.TopicEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TopicDao {
    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    fun getTopicsForSubject(subjectId: Long): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    suspend fun getTopicsForSubjectSync(subjectId: Long): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE deletedAt IS NULL ORDER BY sortOrder ASC, id ASC")
    fun getAllActiveTopics(): Flow<List<TopicEntity>>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM topics WHERE subjectId = :subjectId")
    suspend fun getMaxSortOrderForSubjectSync(subjectId: Long): Int

    @Query("SELECT * FROM topics WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedTopics(): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    suspend fun getDeletedTopicsForSubjectSync(subjectId: Long): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getTopicById(id: Long): Flow<TopicEntity?>

    @Query("SELECT * FROM topics WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getTopicByIdSync(id: Long): TopicEntity?

    @Query("SELECT * FROM topics WHERE id = :id LIMIT 1")
    suspend fun getTopicByIdIncludingTrashSync(id: Long): TopicEntity?

    @Query("SELECT * FROM topics ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllTopicsIncludingTrashSync(): List<TopicEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTopic(topic: TopicEntity): Long

    @Update
    suspend fun updateTopic(topic: TopicEntity)

    @Query("UPDATE topics SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateTopicSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE topics SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteTopicById(id: Long, deletedAt: Long)

    @Query("UPDATE topics SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteTopicsForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE topics SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreTopicById(id: Long)

    @Query("UPDATE topics SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreTopicsForSubject(subjectId: Long)

    @Delete
    suspend fun deleteTopic(topic: TopicEntity)

    @Query("DELETE FROM topics WHERE id = :id")
    suspend fun deleteTopicById(id: Long)

    @Query("DELETE FROM topics WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedTopics()

    @Query("SELECT COUNT(*) FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL")
    fun getTopicCountForSubject(subjectId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun getTopicCountForSubjectSync(subjectId: Long): Int

    @Query("UPDATE topics SET lastQuestionId = :questionId, lastOpenedAt = :openedAt WHERE id = :topicId")
    suspend fun updateLastOpenedPosition(topicId: Long, questionId: Long, openedAt: Long)

    @Query("UPDATE topics SET lastOpenedAt = NULL WHERE id = :topicId")
    suspend fun clearFromContinueStudying(topicId: Long)

    @Query("SELECT COUNT(*) FROM topics WHERE deletedAt IS NULL AND lastOpenedAt IS NOT NULL AND lastQuestionId IS NOT NULL")
    suspend fun countTopicsWithContinuePositionSync(): Int
}

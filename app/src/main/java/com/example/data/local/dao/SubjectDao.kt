package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.SubjectEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects WHERE deletedAt IS NULL AND isArchived = 0 ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    fun getAllSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE deletedAt IS NULL AND isArchived = 0 ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    suspend fun getAllSubjectsSync(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE deletedAt IS NULL AND isArchived = 1 ORDER BY sortOrder ASC, createdAt ASC, id ASC")
    fun getArchivedSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT COUNT(*) FROM subjects WHERE deletedAt IS NULL AND isArchived = 1")
    fun getArchivedSubjectCount(): Flow<Int>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM subjects")
    suspend fun getMaxSortOrderSync(): Int

    @Query("SELECT * FROM subjects ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAllSubjectsIncludingTrashSync(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getSubjectById(id: Long): Flow<SubjectEntity?>

    @Query("SELECT * FROM subjects WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getSubjectByIdSync(id: Long): SubjectEntity?

    @Query("SELECT * FROM subjects WHERE id = :id LIMIT 1")
    suspend fun getSubjectByIdIncludingTrashSync(id: Long): SubjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Query("UPDATE subjects SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSubjectSortOrder(id: Long, sortOrder: Int)

    @Query("UPDATE subjects SET isArchived = :archived WHERE id = :id")
    suspend fun setSubjectArchived(id: Long, archived: Boolean)

    @Query("UPDATE subjects SET lastPractisedAt = :timestamp WHERE id = :subjectId")
    suspend fun updateLastPractisedAt(subjectId: Long, timestamp: Long)

    @Query("UPDATE subjects SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteSubjectById(id: Long, deletedAt: Long)

    @Query("UPDATE subjects SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreSubjectById(id: Long)

    @Delete
    suspend fun deleteSubject(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteSubjectById(id: Long)

    @Query("DELETE FROM subjects WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedSubjects()
}

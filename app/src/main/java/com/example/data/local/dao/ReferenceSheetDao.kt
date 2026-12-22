package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.ReferenceSheetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReferenceSheetDao {
    @Query("SELECT * FROM reference_sheets WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY updatedAt DESC, id DESC")
    fun getSheetsForSubject(subjectId: Long): Flow<List<ReferenceSheetEntity>>

    @Query("SELECT * FROM reference_sheets WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY updatedAt DESC, id DESC")
    suspend fun getSheetsForSubjectSync(subjectId: Long): List<ReferenceSheetEntity>

    @Query("SELECT COUNT(*) FROM reference_sheets WHERE subjectId = :subjectId AND deletedAt IS NULL")
    fun getSheetCountForSubject(subjectId: Long): Flow<Int>

    @Query("SELECT * FROM reference_sheets WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getSheetById(id: Long): Flow<ReferenceSheetEntity?>

    @Query("SELECT * FROM reference_sheets WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getSheetByIdSync(id: Long): ReferenceSheetEntity?

    @Query("SELECT * FROM reference_sheets WHERE id = :id LIMIT 1")
    suspend fun getSheetByIdIncludingTrashSync(id: Long): ReferenceSheetEntity?

    @Query("SELECT * FROM reference_sheets WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedSheets(): Flow<List<ReferenceSheetEntity>>

    @Query("SELECT * FROM reference_sheets ORDER BY id ASC")
    suspend fun getAllSheetsIncludingTrashSync(): List<ReferenceSheetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSheet(sheet: ReferenceSheetEntity): Long

    @Update
    suspend fun updateSheet(sheet: ReferenceSheetEntity)

    @Query("UPDATE reference_sheets SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameSheet(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE reference_sheets SET lastViewedIndex = :index WHERE id = :id")
    suspend fun updateLastViewedIndex(id: Long, index: Int)

    @Query("UPDATE reference_sheets SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteSheetById(id: Long, deletedAt: Long)

    @Query("UPDATE reference_sheets SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteSheetsForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE reference_sheets SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreSheetById(id: Long)

    @Query("UPDATE reference_sheets SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreSheetsForSubject(subjectId: Long)

    @Query("DELETE FROM reference_sheets WHERE id = :id")
    suspend fun deleteSheetById(id: Long)

    @Query("DELETE FROM reference_sheets WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedSheets()
}

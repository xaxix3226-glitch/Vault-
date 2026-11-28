package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.PaperFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PaperFolderDao {
    @Query("SELECT * FROM paper_folders WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY createdAt ASC, id ASC")
    fun getFoldersForSubject(subjectId: Long): Flow<List<PaperFolderEntity>>

    @Query("SELECT * FROM paper_folders WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY createdAt ASC, id ASC")
    suspend fun getFoldersForSubjectSync(subjectId: Long): List<PaperFolderEntity>

    @Query("SELECT * FROM paper_folders WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getFolderByIdSync(id: Long): PaperFolderEntity?

    @Query("SELECT * FROM paper_folders WHERE id = :id LIMIT 1")
    suspend fun getFolderByIdIncludingTrashSync(id: Long): PaperFolderEntity?

    @Query("SELECT * FROM paper_folders ORDER BY createdAt ASC, id ASC")
    suspend fun getAllFoldersIncludingTrashSync(): List<PaperFolderEntity>

    @Query("SELECT * FROM paper_folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedFolders(): Flow<List<PaperFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: PaperFolderEntity): Long

    @Query("UPDATE paper_folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("UPDATE paper_folders SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteFolderById(id: Long, deletedAt: Long)

    @Query("UPDATE paper_folders SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteFoldersForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE paper_folders SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreFolderById(id: Long)

    @Query("UPDATE paper_folders SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreFoldersForSubject(subjectId: Long)

    @Query("DELETE FROM paper_folders WHERE id = :id")
    suspend fun deleteFolderById(id: Long)

    @Query("DELETE FROM paper_folders WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedFolders()
}

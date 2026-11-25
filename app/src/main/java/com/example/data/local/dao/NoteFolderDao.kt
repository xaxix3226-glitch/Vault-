package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.NoteFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteFolderDao {
    @Query("SELECT * FROM note_folders WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY name COLLATE NOCASE ASC")
    fun getFoldersForSubject(subjectId: Long): Flow<List<NoteFolderEntity>>

    @Query("SELECT * FROM note_folders WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY name COLLATE NOCASE ASC")
    suspend fun getFoldersForSubjectSync(subjectId: Long): List<NoteFolderEntity>

    @Query("SELECT * FROM note_folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedFolders(): Flow<List<NoteFolderEntity>>

    @Query("SELECT * FROM note_folders WHERE id = :id LIMIT 1")
    suspend fun getFolderByIdIncludingTrashSync(id: Long): NoteFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: NoteFolderEntity): Long

    @Query("UPDATE note_folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("UPDATE note_folders SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteFolderById(id: Long, deletedAt: Long)

    @Query("UPDATE note_folders SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteFoldersForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE note_folders SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreFolderById(id: Long)

    @Query("UPDATE note_folders SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreFoldersForSubject(subjectId: Long)

    @Query("DELETE FROM note_folders WHERE id = :id")
    suspend fun deleteFolderById(id: Long)

    @Query("DELETE FROM note_folders WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedFolders()
}

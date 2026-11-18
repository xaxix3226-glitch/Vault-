package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.NoteFolderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteFolderDao {
    @Query("SELECT * FROM note_folders WHERE subjectId = :subjectId ORDER BY name COLLATE NOCASE ASC")
    fun getFoldersForSubject(subjectId: Long): Flow<List<NoteFolderEntity>>

    @Query("SELECT * FROM note_folders WHERE subjectId = :subjectId ORDER BY name COLLATE NOCASE ASC")
    suspend fun getFoldersForSubjectSync(subjectId: Long): List<NoteFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: NoteFolderEntity): Long

    @Query("UPDATE note_folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("DELETE FROM note_folders WHERE id = :id")
    suspend fun deleteFolderById(id: Long)
}

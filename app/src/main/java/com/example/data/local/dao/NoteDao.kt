package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.NoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY updatedAt DESC")
    fun getNotesForSubject(subjectId: Long): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY updatedAt DESC")
    suspend fun getNotesForSubjectSync(subjectId: Long): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getNoteById(id: Long): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedNotes(): Flow<List<NoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeleteNoteById(id: Long, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeleteNotesForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE notes SET deletedAt = NULL WHERE id = :id")
    suspend fun restoreNoteById(id: Long)

    @Query("UPDATE notes SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restoreNotesForSubject(subjectId: Long)

    @Delete
    suspend fun deleteNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM notes WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedNotes()

    @Query("SELECT * FROM notes WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getNoteByIdSync(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteByIdIncludingTrashSync(id: Long): NoteEntity?

    @Query("SELECT * FROM notes WHERE deletedAt IS NULL")
    suspend fun getAllNotesSync(): List<NoteEntity>

    @Query("SELECT * FROM notes")
    suspend fun getAllNotesIncludingTrashSync(): List<NoteEntity>

    @Query("SELECT COUNT(*) FROM notes WHERE subjectId = :subjectId AND deletedAt IS NULL")
    fun getNoteCountForSubject(subjectId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM notes WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun getNoteCountForSubjectSync(subjectId: Long): Int
}

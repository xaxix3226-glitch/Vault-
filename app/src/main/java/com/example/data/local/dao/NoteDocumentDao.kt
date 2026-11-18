package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.NoteDocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDocumentDao {
    @Query("SELECT * FROM note_documents WHERE subjectId = :subjectId ORDER BY addedAt DESC")
    fun getDocumentsForSubject(subjectId: Long): Flow<List<NoteDocumentEntity>>

    @Query("SELECT * FROM note_documents WHERE subjectId = :subjectId")
    suspend fun getDocumentsForSubjectSync(subjectId: Long): List<NoteDocumentEntity>

    @Query("SELECT * FROM note_documents ORDER BY sizeBytes DESC")
    fun getAllDocuments(): Flow<List<NoteDocumentEntity>>

    @Query("SELECT * FROM note_documents ORDER BY sizeBytes DESC")
    suspend fun getAllDocumentsSync(): List<NoteDocumentEntity>

    @Query("SELECT * FROM note_documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentByIdSync(id: Long): NoteDocumentEntity?

    @Query("SELECT * FROM note_documents WHERE subjectId = :subjectId AND sha256Hash = :hash LIMIT 1")
    suspend fun findDuplicateInSubject(subjectId: Long, hash: String): NoteDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: NoteDocumentEntity): Long

    @Update
    suspend fun updateDocument(document: NoteDocumentEntity)

    @Delete
    suspend fun deleteDocument(document: NoteDocumentEntity)

    @Query("DELETE FROM note_documents WHERE id = :id")
    suspend fun deleteDocumentById(id: Long)

    @Query("UPDATE note_documents SET displayName = :newName WHERE id = :id")
    suspend fun renameDocument(id: Long, newName: String)

    @Query("UPDATE note_documents SET folderId = :folderId WHERE id = :id")
    suspend fun moveDocumentToFolder(id: Long, folderId: Long?)

    @Query("UPDATE note_documents SET subjectId = :targetSubjectId, folderId = NULL WHERE id = :id")
    suspend fun moveDocumentToSubject(id: Long, targetSubjectId: Long)

    @Query("UPDATE note_documents SET lastPage = :lastPage, lastOpenedAt = :lastOpenedAt WHERE id = :id")
    suspend fun updateReadingProgress(id: Long, lastPage: Int, lastOpenedAt: Long)

    @Query("UPDATE note_documents SET lastPage = :lastPage WHERE id = :id")
    suspend fun updateLastPage(id: Long, lastPage: Int)
}

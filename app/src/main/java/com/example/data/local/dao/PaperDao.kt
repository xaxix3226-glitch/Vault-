package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.PaperEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PaperDao {
    @Query(
        """
        SELECT * FROM papers
        WHERE subjectId = :subjectId AND deletedAt IS NULL
        ORDER BY addedAt ASC, id ASC
        """
    )
    fun getPapersForSubject(subjectId: Long): Flow<List<PaperEntity>>

    @Query(
        """
        SELECT * FROM papers
        WHERE subjectId = :subjectId AND deletedAt IS NULL
        ORDER BY addedAt ASC, id ASC
        """
    )
    suspend fun getPapersForSubjectSync(subjectId: Long): List<PaperEntity>

    @Query(
        """
        SELECT * FROM papers
        WHERE folderId = :folderId AND deletedAt IS NULL
        ORDER BY addedAt ASC, id ASC
        """
    )
    fun getPapersForFolder(folderId: Long): Flow<List<PaperEntity>>

    @Query("SELECT COUNT(*) FROM papers WHERE subjectId = :subjectId AND deletedAt IS NULL")
    fun getPaperCountForSubject(subjectId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM papers WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun getPaperCountForSubjectSync(subjectId: Long): Int

    @Query("SELECT * FROM papers WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    fun getPaperById(id: Long): Flow<PaperEntity?>

    @Query("SELECT * FROM papers WHERE id = :id AND deletedAt IS NULL LIMIT 1")
    suspend fun getPaperByIdSync(id: Long): PaperEntity?

    @Query("SELECT * FROM papers WHERE id = :id LIMIT 1")
    suspend fun getPaperByIdIncludingTrashSync(id: Long): PaperEntity?

    @Query("SELECT * FROM papers WHERE deletedAt IS NULL ORDER BY addedAt ASC, id ASC")
    suspend fun getAllActivePapersSync(): List<PaperEntity>

    @Query("SELECT * FROM papers ORDER BY id ASC")
    suspend fun getAllPapersIncludingTrashSync(): List<PaperEntity>

    @Query("SELECT * FROM papers WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun getDeletedPapers(): Flow<List<PaperEntity>>

    @Query("SELECT * FROM papers WHERE subjectId = :subjectId AND sha256Hash = :hash AND deletedAt IS NULL LIMIT 1")
    suspend fun findDuplicateInSubject(subjectId: Long, hash: String): PaperEntity?

    @Query(
        "SELECT * FROM papers " +
            "WHERE subjectId = :subjectId AND deletedAt IS NOT NULL AND name LIKE '%(Original uncompressed)'"
    )
    suspend fun getTrashedUncompressedOriginalsInSubjectSync(subjectId: Long): List<PaperEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaper(paper: PaperEntity): Long

    @Update
    suspend fun updatePaper(paper: PaperEntity)

    @Query("UPDATE papers SET name = :name WHERE id = :id")
    suspend fun renamePaper(id: Long, name: String)

    @Query("UPDATE papers SET folderId = :folderId WHERE id = :id")
    suspend fun movePaperToFolder(id: Long, folderId: Long)

    @Query("UPDATE papers SET memoPdfPath = :memoPdfPath, memoPageCount = :memoPageCount, memoSizeBytes = :memoSizeBytes WHERE id = :id")
    suspend fun updatePaperMemo(id: Long, memoPdfPath: String?, memoPageCount: Int, memoSizeBytes: Long)

    @Query("UPDATE papers SET lastTimeTakenSeconds = :seconds, lastAttemptAt = :completedAt WHERE id = :id")
    suspend fun recordPaperAttempt(id: Long, seconds: Int, completedAt: Long)

    @Query("UPDATE papers SET lastPage = :lastPage WHERE id = :id")
    suspend fun updateLastPage(id: Long, lastPage: Int)

    @Query("UPDATE papers SET paperPdfPath = :path, paperSizeBytes = :sizeBytes, pageCount = :pageCount, sha256Hash = :hash WHERE id = :id")
    suspend fun updatePaperPdfFile(id: Long, path: String, sizeBytes: Long, pageCount: Int, hash: String)

    @Query("UPDATE papers SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDeletePaperById(id: Long, deletedAt: Long)

    @Query("UPDATE papers SET deletedAt = :deletedAt WHERE folderId = :folderId AND deletedAt IS NULL")
    suspend fun softDeletePapersForFolder(folderId: Long, deletedAt: Long)

    @Query("UPDATE papers SET deletedAt = :deletedAt WHERE subjectId = :subjectId AND deletedAt IS NULL")
    suspend fun softDeletePapersForSubject(subjectId: Long, deletedAt: Long)

    @Query("UPDATE papers SET deletedAt = NULL WHERE id = :id")
    suspend fun restorePaperById(id: Long)

    @Query("UPDATE papers SET deletedAt = NULL WHERE folderId = :folderId AND deletedAt = :folderDeletedAt")
    suspend fun restorePapersForFolderMatchingDeletedAt(folderId: Long, folderDeletedAt: Long)

    @Query("UPDATE papers SET deletedAt = NULL WHERE folderId = :folderId AND deletedAt IS NOT NULL")
    suspend fun restorePapersForFolder(folderId: Long)

    @Query("UPDATE papers SET deletedAt = NULL WHERE subjectId = :subjectId AND deletedAt IS NOT NULL")
    suspend fun restorePapersForSubject(subjectId: Long)

    @Delete
    suspend fun deletePaper(paper: PaperEntity)

    @Query("DELETE FROM papers WHERE id = :id")
    suspend fun deletePaperById(id: Long)

    @Query("DELETE FROM papers WHERE deletedAt IS NOT NULL")
    suspend fun deleteAllTrashedPapers()
}

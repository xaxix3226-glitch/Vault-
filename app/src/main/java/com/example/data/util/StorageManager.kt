package com.example.data.util

import android.content.Context
import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class SubjectStorageUsage(
    val subjectId: Long,
    val subjectName: String,
    val subjectColor: Long,
    val questionCount: Int,
    val bytesUsed: Long,
    val pdfCount: Int = 0,
    val notesBytesUsed: Long = 0L
)

data class StoredPdfUsage(
    val documentId: Long,
    val subjectId: Long,
    val subjectName: String,
    val subjectColor: Long,
    val displayName: String,
    val pageCount: Int,
    val sizeBytes: Long
)

data class StorageSummary(
    val totalBytes: Long = 0L,
    val vaultBytes: Long = 0L,
    val notesBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val subjectBreakdown: List<SubjectStorageUsage> = emptyList(),
    val largePdfs: List<StoredPdfUsage> = emptyList()
)

data class RecompressionReport(
    val processedCount: Int,
    val compressedCount: Int,
    val bytesSaved: Long
)

object StorageManager {

    private const val VAULT_DIR_NAME = "question_vault"
    private const val NOTES_DIR_NAME = "note_attachments"
    private const val COVERS_DIR_NAME = "note_covers"

    fun getVaultDir(context: Context): File {
        return File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Searches [dir] for an existing non-empty file whose byte length and SHA-256 hash match.
     * Size check avoids hashing non-matching files, making dedup lookup near-instant.
     */
    fun findExistingByHash(dir: File, expectedSize: Long, sha256: String): File? {
        if (!dir.exists() || !dir.isDirectory || expectedSize <= 0L || sha256.isBlank()) return null
        val files = dir.listFiles() ?: return null
        for (file in files) {
            if (file.isFile && file.length() == expectedSize) {
                val existingHash = ImageProcessingUtils.computeFileSha256(file.absolutePath)
                if (existingHash != null && existingHash.equals(sha256, ignoreCase = true)) {
                    return file
                }
            }
        }
        return null
    }

    /**
     * Deletes [candidatePaths] ONLY IF no remaining QuestionEntity row in the database still references them.
     * Safe when identical images are deduplicated across multiple questions.
     */
    suspend fun deletePathsIfUnreferenced(db: AppDatabase, candidatePaths: Collection<String>) {
        if (candidatePaths.isEmpty()) return
        val allQuestions = db.questionDao().getAllQuestionsSync()
        val activePaths = HashSet<String>(allQuestions.size * 2)
        allQuestions.forEach { q ->
            q.questionImagePath?.let { if (it.isNotBlank()) activePaths.add(it) }
            q.answerImagePath?.let { if (it.isNotBlank()) activePaths.add(it) }
        }
        candidatePaths.forEach { path ->
            if (path.isNotBlank() && path !in activePaths) {
                ImageStorageManager.deleteInternalImage(path)
            }
        }
    }

    /**
     * Deletes PDF or cover files ONLY IF no remaining NoteDocumentEntity or NoteEntity references them.
     */
    suspend fun deleteDocumentFilesIfUnreferenced(db: AppDatabase, candidatePaths: Collection<String?>) {
        val cleanCandidates = candidatePaths.filterNotNull().filter { it.isNotBlank() }
        if (cleanCandidates.isEmpty()) return

        val referenced = HashSet<String>()
        db.noteDocumentDao().getAllDocumentsSync().forEach { doc ->
            if (doc.filePath.isNotBlank()) referenced.add(doc.filePath)
            doc.coverPath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        db.noteDao().getAllNotesSync().forEach { note ->
            note.getAttachments().forEach { att ->
                if (att.filePath.isNotBlank()) referenced.add(att.filePath)
            }
        }

        cleanCandidates.forEach { path ->
            if (path !in referenced) {
                NoteAttachmentManager.deleteAttachmentFile(path)
            }
        }
    }

    /**
     * Removes any orphaned files in question_vault/, note_attachments/, and note_covers/
     * that are no longer referenced by any database row.
     */
    suspend fun cleanupOrphanedFiles(context: Context, db: AppDatabase): Int {
        var deletedCount = 0
        val allQuestions = db.questionDao().getAllQuestionsSync()
        val referencedVaultPaths = HashSet<String>(allQuestions.size * 2)
        allQuestions.forEach { q ->
            q.questionImagePath?.let { if (it.isNotBlank()) referencedVaultPaths.add(it) }
            q.answerImagePath?.let { if (it.isNotBlank()) referencedVaultPaths.add(it) }
        }

        val vaultDir = File(context.filesDir, VAULT_DIR_NAME)
        if (vaultDir.exists() && vaultDir.isDirectory) {
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedVaultPaths) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }
        }

        val referencedNotePaths = HashSet<String>()
        val referencedCoverPaths = HashSet<String>()

        db.noteDao().getAllNotesSync().forEach { note ->
            note.getAttachments().forEach { att ->
                if (att.filePath.isNotBlank()) referencedNotePaths.add(att.filePath)
            }
        }
        db.noteDocumentDao().getAllDocumentsSync().forEach { doc ->
            if (doc.filePath.isNotBlank()) referencedNotePaths.add(doc.filePath)
            doc.coverPath?.let { if (it.isNotBlank()) referencedCoverPaths.add(it) }
        }

        val notesDir = File(context.filesDir, NOTES_DIR_NAME)
        if (notesDir.exists() && notesDir.isDirectory) {
            notesDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedNotePaths) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }
        }

        val coversDir = File(context.filesDir, COVERS_DIR_NAME)
        if (coversDir.exists() && coversDir.isDirectory) {
            coversDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedCoverPaths) {
                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }
        }

        return deletedCount
    }

    /**
     * Calculates total storage footprint, per-subject question + notes library breakdown,
     * and largest stored PDFs for cleanup in Settings > Storage.
     */
    suspend fun calculateStorageSummary(context: Context, db: AppDatabase): StorageSummary =
        withContext(Dispatchers.IO) {
            val vaultDir = File(context.filesDir, VAULT_DIR_NAME)
            val notesDir = File(context.filesDir, NOTES_DIR_NAME)
            val coversDir = File(context.filesDir, COVERS_DIR_NAME)
            val dbFile = context.getDatabasePath("study_vault.db")
            val walFile = File(dbFile.parentFile, "study_vault.db-wal")
            val shmFile = File(dbFile.parentFile, "study_vault.db-shm")

            val vaultBytes = folderSize(vaultDir)
            val notesBytes = folderSize(notesDir) + folderSize(coversDir)
            val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
                (if (walFile.exists()) walFile.length() else 0L) +
                (if (shmFile.exists()) shmFile.length() else 0L)
            val cacheBytes = folderSize(context.cacheDir)

            val subjects = db.subjectDao().getAllSubjectsSync()
            val subjectMap = subjects.associateBy { it.id }

            val allQuestions = db.questionDao().getAllQuestionsSync()
            val questionsBySubject = allQuestions.groupBy { it.subjectId }

            val allDocs = db.noteDocumentDao().getAllDocumentsSync()
            val docsBySubject = allDocs.groupBy { it.subjectId }

            val breakdown = subjects.map { subject ->
                val qs = questionsBySubject[subject.id].orEmpty()
                val uniqueQPaths = HashSet<String>()
                qs.forEach { q ->
                    q.questionImagePath?.let { if (it.isNotBlank()) uniqueQPaths.add(it) }
                    q.answerImagePath?.let { if (it.isNotBlank()) uniqueQPaths.add(it) }
                }
                val qBytes = uniqueQPaths.sumOf { path ->
                    val f = File(path)
                    if (f.exists() && f.isFile) f.length() else 0L
                }

                val docs = docsBySubject[subject.id].orEmpty()
                val uniqueDocPaths = HashSet<String>()
                docs.forEach { d ->
                    if (d.filePath.isNotBlank()) uniqueDocPaths.add(d.filePath)
                    d.coverPath?.let { if (it.isNotBlank()) uniqueDocPaths.add(it) }
                }
                val docBytes = uniqueDocPaths.sumOf { path ->
                    val f = File(path)
                    if (f.exists() && f.isFile) f.length() else dSizeFallback(docs, path)
                }

                SubjectStorageUsage(
                    subjectId = subject.id,
                    subjectName = subject.name,
                    subjectColor = subject.color,
                    questionCount = qs.size,
                    bytesUsed = qBytes,
                    pdfCount = docs.size,
                    notesBytesUsed = docBytes
                )
            }.sortedByDescending { it.bytesUsed + it.notesBytesUsed }

            val largePdfs = allDocs
                .sortedByDescending { doc ->
                    val f = File(doc.filePath)
                    if (f.exists() && f.isFile) f.length() else doc.sizeBytes
                }
                .map { doc ->
                    val subj = subjectMap[doc.subjectId]
                    val f = File(doc.filePath)
                    val actualSize = if (f.exists() && f.isFile) f.length() else doc.sizeBytes
                    StoredPdfUsage(
                        documentId = doc.id,
                        subjectId = doc.subjectId,
                        subjectName = subj?.name ?: "Unknown Subject",
                        subjectColor = subj?.color ?: 0xFF0F766E,
                        displayName = doc.displayName,
                        pageCount = doc.pageCount,
                        sizeBytes = actualSize
                    )
                }

            StorageSummary(
                totalBytes = vaultBytes + notesBytes + dbBytes + cacheBytes,
                vaultBytes = vaultBytes,
                notesBytes = notesBytes,
                databaseBytes = dbBytes,
                cacheBytes = cacheBytes,
                subjectBreakdown = breakdown,
                largePdfs = largePdfs
            )
        }

    private fun dSizeFallback(
        docs: List<com.example.data.local.entity.NoteDocumentEntity>,
        path: String
    ): Long {
        return docs.firstOrNull { it.filePath == path }?.sizeBytes ?: 0L
    }

    /**
     * Re-encodes all existing question & answer images at [quality] (max width 1400px, auto-grayscale, WebP).
     * Never deletes an old file unless the replacement file was written, verified non-empty & decodable,
     * and all database references were safely updated.
     */
    suspend fun compressExistingQuestions(
        context: Context,
        db: AppDatabase,
        quality: CompressionQuality,
        onProgress: (processed: Int, total: Int) -> Unit
    ): RecompressionReport = withContext(Dispatchers.IO) {
        val vaultDir = getVaultDir(context)
        val allQuestions = db.questionDao().getAllQuestionsSync()
        val uniquePaths = linkedSetOf<String>()
        allQuestions.forEach { q ->
            q.questionImagePath?.let { if (it.isNotBlank()) uniquePaths.add(it) }
            q.answerImagePath?.let { if (it.isNotBlank()) uniquePaths.add(it) }
        }

        val total = uniquePaths.size
        var processed = 0
        var compressedCount = 0
        var totalBytesSaved = 0L

        onProgress(0, total)

        for (oldPath in uniquePaths) {
            try {
                val oldFile = File(oldPath)
                if (oldFile.exists() && oldFile.isFile && oldFile.length() > 0L) {
                    val oldSize = oldFile.length()
                    val decoded = BitmapFactory.decodeFile(oldPath)
                    if (decoded != null) {
                        val prepared = if (decoded.width > StorageSettings.TARGET_MAX_WIDTH_PX) {
                            val down = ImageProcessingUtils.downscaleWidthIfLarger(
                                decoded,
                                StorageSettings.TARGET_MAX_WIDTH_PX
                            )
                            if (down !== decoded) decoded.recycle()
                            down
                        } else {
                            decoded
                        }

                        val newBytes = try {
                            ImageProcessingUtils.compressToWebPBytes(
                                bitmap = prepared,
                                quality = quality.webpQuality,
                                optimizeGrayscale = true
                            )
                        } finally {
                            if (!prepared.isRecycled) prepared.recycle()
                        }

                        val shouldReplace = newBytes.isNotEmpty() &&
                            (newBytes.size.toLong() < oldSize || !oldFile.extension.equals("webp", ignoreCase = true))

                        if (shouldReplace) {
                            val sha256 = ImageProcessingUtils.computeSha256(newBytes)
                            val existingMatch = findExistingByHash(vaultDir, newBytes.size.toLong(), sha256)

                            val targetPath: String? = if (existingMatch != null && existingMatch.absolutePath != oldPath) {
                                existingMatch.absolutePath
                            } else {
                                val tempFile = File(
                                    vaultDir,
                                    "opt_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
                                )
                                FileOutputStream(tempFile).use { out ->
                                    out.write(newBytes)
                                    out.fd.sync()
                                }
                                // Verify new file exists, is non-empty, and decodes cleanly before touching DB or old file
                                val verifyBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeFile(tempFile.absolutePath, verifyBounds)
                                val isValid = tempFile.exists() &&
                                    tempFile.length() > 0L &&
                                    verifyBounds.outWidth > 0 &&
                                    verifyBounds.outHeight > 0

                                if (isValid) {
                                    tempFile.absolutePath
                                } else {
                                    runCatching { tempFile.delete() }
                                    null
                                }
                            }

                            if (targetPath != null && targetPath != oldPath) {
                                db.withTransaction {
                                    db.questionDao().replaceQuestionImagePathEverywhere(oldPath, targetPath)
                                    db.questionDao().replaceAnswerImagePathEverywhere(oldPath, targetPath)
                                }
                                // Only delete old file if no DB row still points to it
                                deletePathsIfUnreferenced(db, listOf(oldPath))
                                val saved = (oldSize - File(targetPath).length()).coerceAtLeast(0L)
                                totalBytesSaved += saved
                                compressedCount++
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                processed++
                onProgress(processed, total)
            }
        }

        RecompressionReport(
            processedCount = processed,
            compressedCount = compressedCount,
            bytesSaved = totalBytesSaved
        )
    }

    /**
     * Clears temporary import caches, camera photos, and image loader caches.
     */
    fun clearAllCache(context: Context): Long {
        var freed = ImportCacheManager.clearImportCache(context)
        context.cacheDir.listFiles()?.forEach { child ->
            freed += deleteRecursively(child)
        }
        return freed
    }

    private fun deleteRecursively(file: File): Long {
        var bytes = 0L
        if (file.isDirectory) {
            file.listFiles()?.forEach { bytes += deleteRecursively(it) }
        } else if (file.isFile) {
            bytes += file.length()
        }
        runCatching { file.delete() }
        return bytes
    }

    private fun folderSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) folderSize(child) else child.length()
        }
        return total
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(java.util.Locale.US, "%.2f GB", gb)
    }
}

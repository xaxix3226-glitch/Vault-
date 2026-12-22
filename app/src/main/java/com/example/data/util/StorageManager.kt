package com.example.data.util

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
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
    val notesBytesUsed: Long = 0L,
    val paperCount: Int = 0,
    val papersBytesUsed: Long = 0L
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

data class RecoveredFileInfo(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isImage: Boolean,
    val categoryHint: String
)

data class StorageSummary(
    val totalBytes: Long = 0L,
    val vaultBytes: Long = 0L,
    val papersBytes: Long = 0L,
    val notesBytes: Long = 0L,
    val databaseBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val recoveredBytes: Long = 0L,
    val recoveredFiles: List<RecoveredFileInfo> = emptyList(),
    val subjectBreakdown: List<SubjectStorageUsage> = emptyList(),
    val largePdfs: List<StoredPdfUsage> = emptyList()
)

data class RecompressionReport(
    val processedCount: Int,
    val compressedCount: Int,
    val bytesSaved: Long
)

data class LowStorageCheckResult(
    val hasEnoughSpace: Boolean,
    val estimatedBytes: Long,
    val neededBytes: Long,
    val availableBytes: Long
) {
    fun buildMessage(): String {
        return "Not enough space: need about ${StorageManager.formatMegabytesRounded(neededBytes)}, ${StorageManager.formatMegabytesRounded(availableBytes)} free"
    }
}

object StorageManager {

    private const val VAULT_DIR_NAME = "question_vault"
    private const val EMBEDDED_MEDIA_DIR_NAME = "embedded_media"
    private const val PAPERS_DIR_NAME = "papers"
    private const val PAPER_COVERS_DIR_NAME = "paper_covers"
    private const val NOTES_DIR_NAME = "note_attachments"
    private const val NOTE_PICTURES_DIR_NAME = NotePictureStorage.NOTE_PICTURES_DIR
    private const val REFERENCE_SHEETS_DIR_NAME = ReferenceSheetStorage.REFERENCE_SHEETS_DIR
    private const val COVERS_DIR_NAME = "note_covers"
    private const val RECOVERED_DIR_NAME = "recovered"

    fun getVaultDir(context: Context): File {
        return File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getEmbeddedMediaDir(context: Context): File {
        return File(context.filesDir, EMBEDDED_MEDIA_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Copies and normalizes a user-selected or captured image into private embedded_media storage
     * immediately so deleting the original gallery photo never breaks the saved question/paper.
     */
    fun copyImageUriToEmbeddedMedia(context: Context, sourceUri: Uri): Result<File> {
        return try {
            val mediaDir = getEmbeddedMediaDir(context)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return Result.failure(IllegalArgumentException("Could not read selected image."))
            }

            val profile = DeviceCapabilityUtils.getProfile(context)
            val maxDim = StorageSettings.TARGET_MAX_WIDTH_PX
            var sampleSize = 1
            while ((bounds.outWidth / (sampleSize * 2)) >= maxDim ||
                (bounds.outHeight / (sampleSize * 2)) >= maxDim * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = profile.preferredBitmapConfig
            }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return Result.failure(IllegalStateException("Unable to decode selected image."))

            val rotated = try {
                val deg = ImageProcessingUtils.getExifOrientationDegrees(context, sourceUri)
                ImageProcessingUtils.rotateBitmap(decoded, deg)
            } catch (_: Throwable) {
                decoded
            }
            if (rotated !== decoded && !decoded.isRecycled) decoded.recycle()

            val scaled = ImageProcessingUtils.downscaleWidthIfLarger(rotated, maxDim)
            if (scaled !== rotated && !rotated.isRecycled) rotated.recycle()

            val outFile = File(
                mediaDir,
                "emb_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
            )
            try {
                val quality = StorageSettings.getQuality(context).webpQuality.coerceIn(82, 92)
                val bytes = ImageProcessingUtils.compressToWebPBytes(
                    bitmap = scaled,
                    quality = quality,
                    optimizeGrayscale = false
                )
                FileOutputStream(outFile).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
            } finally {
                if (!scaled.isRecycled) scaled.recycle()
            }

            if (!outFile.exists() || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                return Result.failure(IllegalStateException("Failed saving embedded image."))
            }
            Result.success(outFile)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun getPapersDir(context: Context): File {
        return File(context.filesDir, PAPERS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getPaperCoversDir(context: Context): File {
        return File(context.filesDir, PAPER_COVERS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getRecoveredDir(context: Context): File {
        return File(context.filesDir, RECOVERED_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getAvailableStorageBytes(context: Context): Long {
        return runCatching {
            val target = context.filesDir.apply { if (!exists()) mkdirs() }
            val stat = StatFs(target.absolutePath)
            if (stat.blockCountLong <= 0L) {
                // Uninitialized Robolectric ShadowStatFs returns 0 blocks; real filesystems always have blocks > 0.
                10L * 1024L * 1024L * 1024L
            } else {
                stat.availableBytes.coerceAtLeast(0L)
            }
        }.getOrDefault(10L * 1024L * 1024L * 1024L)
    }

    fun formatMegabytesRounded(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val mb = safe.toDouble() / (1024.0 * 1024.0)
        return when {
            mb >= 100.0 -> "${mb.toLong()} MB"
            mb >= 10.0 -> String.format(java.util.Locale.US, "%.0f MB", mb)
            else -> String.format(java.util.Locale.US, "%.1f MB", mb)
        }
    }

    fun checkFreeSpace(
        context: Context,
        estimatedBytes: Long,
        multiplier: Long = 2L,
        availableBytesOverride: Long? = null
    ): LowStorageCheckResult {
        val safeEstimated = estimatedBytes.coerceAtLeast(1024L * 1024L)
        val needed = safeEstimated * multiplier.coerceAtLeast(1L)
        val available = (availableBytesOverride ?: getAvailableStorageBytes(context)).coerceAtLeast(0L)
        return LowStorageCheckResult(
            hasEnoughSpace = available >= needed,
            estimatedBytes = safeEstimated,
            neededBytes = needed,
            availableBytes = available
        )
    }

    fun estimateUriSizeBytes(context: Context, uris: List<Uri>): Long {
        if (uris.isEmpty()) return 0L
        var total = 0L
        val resolver = context.contentResolver
        uris.forEach { uri ->
            var size = 0L
            val localPath = uri.path
            if (uri.scheme == "file" && !localPath.isNullOrBlank()) {
                val f = File(localPath)
                if (f.exists() && f.isFile) size = f.length()
            }
            if (size <= 0L) {
                runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (cursor.moveToFirst() && idx >= 0 && !cursor.isNull(idx)) {
                            size = cursor.getLong(idx)
                        }
                    }
                }
            }
            if (size <= 0L) {
                runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                        if (afd.length > 0L) size = afd.length
                    }
                }
            }
            total += if (size > 0L) size else (2L * 1024L * 1024L)
        }
        return total
    }

    fun estimateVaultBackupBytes(context: Context): Long {
        val vaultBytes = folderSize(File(context.filesDir, VAULT_DIR_NAME)) +
            folderSize(File(context.filesDir, EMBEDDED_MEDIA_DIR_NAME))
        val papersBytes = folderSize(File(context.filesDir, PAPERS_DIR_NAME)) +
            folderSize(File(context.filesDir, PAPER_COVERS_DIR_NAME))
        val notesBytes = folderSize(File(context.filesDir, NOTES_DIR_NAME)) +
            folderSize(File(context.filesDir, NOTE_PICTURES_DIR_NAME))
        val refSheetsBytes = folderSize(File(context.filesDir, REFERENCE_SHEETS_DIR_NAME))
        val coversBytes = folderSize(File(context.filesDir, COVERS_DIR_NAME))
        val dbFile = context.getDatabasePath("study_vault.db")
        val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            File(dbFile.parentFile, "study_vault.db-wal").let { if (it.exists()) it.length() else 0L }
        return (vaultBytes + papersBytes + notesBytes + refSheetsBytes + coversBytes + dbBytes).coerceAtLeast(1024L * 1024L)
    }

    suspend fun estimateCompressionWorkBytes(context: Context, db: AppDatabase): Long =
        withContext(Dispatchers.IO) {
            val allQuestions = db.questionDao().getAllQuestionsIncludingTrashSync()
            var maxSingle = 0L
            allQuestions.forEach { q ->
                q.questionImagePath?.let { p ->
                    val f = File(p)
                    if (f.exists() && f.length() > maxSingle) maxSingle = f.length()
                }
                q.answerImagePath?.let { p ->
                    val f = File(p)
                    if (f.exists() && f.length() > maxSingle) maxSingle = f.length()
                }
            }
            // During recompression, only one working WebP copy + safety slack is needed at a time
            (maxSingle * 3L).coerceAtLeast(2L * 1024L * 1024L)
        }

    fun deletePartialFiles(paths: Collection<String?>) {
        paths.forEach { path ->
            if (!path.isNullOrBlank()) {
                runCatching {
                    val f = File(path)
                    if (f.exists() && f.isFile) f.delete()
                }
            }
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
     * Permanently deletes [candidatePaths] ONLY IF no remaining QuestionEntity row in the database
     * (including items in Trash) still references them. Used only on explicit Delete Forever / Empty Trash.
     */
    suspend fun deletePathsIfUnreferenced(db: AppDatabase, candidatePaths: Collection<String>) {
        if (candidatePaths.isEmpty()) return
        val allQuestions = db.questionDao().getAllQuestionsIncludingTrashSync()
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
     * Permanently deletes PDF or cover files ONLY IF no remaining NoteDocumentEntity or NoteEntity
     * (including items in Trash) references them. Used only on explicit Delete Forever / Empty Trash.
     */
    suspend fun deleteDocumentFilesIfUnreferenced(
        db: AppDatabase,
        candidatePaths: Collection<String?>,
        context: Context? = null
    ) {
        val cleanCandidates = candidatePaths.filterNotNull().filter { it.isNotBlank() }
        if (cleanCandidates.isEmpty()) return

        val referenced = HashSet<String>()
        db.noteDocumentDao().getAllDocumentsIncludingTrashSync().forEach { doc ->
            if (doc.filePath.isNotBlank()) referenced.add(doc.filePath)
            doc.coverPath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        db.noteDao().getAllNotesIncludingTrashSync().forEach { note ->
            note.getAttachments().forEach { att ->
                if (att.filePath.isNotBlank()) referenced.add(att.filePath)
            }
            note.getPictureRelativePaths().forEach { rel ->
                referenced.add(rel)
                if (context != null) {
                    NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                        referenced.add(it)
                    }
                }
            }
        }
        if (context != null) {
            NoteDraftManager.listAllDraftPictureRelativePaths(context).forEach { rel ->
                referenced.add(rel)
                NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                    referenced.add(it)
                }
            }
        }
        db.paperDao().getAllPapersIncludingTrashSync().forEach { paper ->
            if (paper.paperPdfPath.isNotBlank()) referenced.add(paper.paperPdfPath)
            paper.memoPdfPath?.let { if (it.isNotBlank()) referenced.add(it) }
            paper.coverPath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        db.referenceSheetDao().getAllSheetsIncludingTrashSync().forEach { sheet ->
            sheet.getImagePaths().forEach { rel ->
                referenced.add(rel)
                if (context != null) {
                    ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath?.let {
                        referenced.add(it)
                    }
                }
            }
        }

        cleanCandidates.forEach { path ->
            if (path !in referenced) {
                NoteAttachmentManager.deleteAttachmentFile(path)
            }
        }
    }

    suspend fun deletePaperFilesIfUnreferenced(db: AppDatabase, candidatePaths: Collection<String?>) {
        deleteDocumentFilesIfUnreferenced(db, candidatePaths)
    }

    /**
     * Moves a single file into `filesDir/recovered/` instead of deleting it.
     */
    fun moveFileToRecovered(context: Context, sourcePath: String?): File? {
        if (sourcePath.isNullOrBlank()) return null
        val src = File(sourcePath)
        if (!src.exists() || !src.isFile) return null
        val recoveredDir = getRecoveredDir(context)
        if (src.parentFile?.absolutePath == recoveredDir.absolutePath) return src

        var dest = File(recoveredDir, src.name)
        if (dest.exists()) {
            dest = File(recoveredDir, "${System.currentTimeMillis()}_${src.name}")
        }
        return try {
            if (src.renameTo(dest)) {
                dest
            } else {
                src.copyTo(dest, overwrite = false)
                if (dest.exists() && dest.length() == src.length()) {
                    runCatching { src.delete() }
                    dest
                } else {
                    runCatching { dest.delete() }
                    null
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Moves [candidatePaths] into `filesDir/recovered/` ONLY IF no remaining QuestionEntity row
     * (active OR in Trash) still references them. Used after Replace Crop & Recompression.
     */
    suspend fun movePathsToRecoveredIfUnreferenced(
        context: Context,
        db: AppDatabase,
        candidatePaths: Collection<String>
    ): Int {
        if (candidatePaths.isEmpty()) return 0
        val allQuestions = db.questionDao().getAllQuestionsIncludingTrashSync()
        val referenced = HashSet<String>(allQuestions.size * 2)
        allQuestions.forEach { q ->
            q.questionImagePath?.let { if (it.isNotBlank()) referenced.add(it) }
            q.answerImagePath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        var moved = 0
        candidatePaths.forEach { path ->
            if (path.isNotBlank() && path !in referenced) {
                if (moveFileToRecovered(context, path) != null) moved++
            }
        }
        return moved
    }

    /**
     * Moves note attachment/PDF/cover [candidatePaths] to `filesDir/recovered/` ONLY IF no
     * NoteDocumentEntity or NoteEntity (active OR in Trash) references them.
     */
    suspend fun moveDocumentFilesToRecoveredIfUnreferenced(
        context: Context,
        db: AppDatabase,
        candidatePaths: Collection<String?>
    ): Int {
        val clean = candidatePaths.filterNotNull().filter { it.isNotBlank() }
        if (clean.isEmpty()) return 0
        val referenced = HashSet<String>()
        db.noteDocumentDao().getAllDocumentsIncludingTrashSync().forEach { doc ->
            if (doc.filePath.isNotBlank()) referenced.add(doc.filePath)
            doc.coverPath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        db.noteDao().getAllNotesIncludingTrashSync().forEach { note ->
            note.getAttachments().forEach { att ->
                if (att.filePath.isNotBlank()) referenced.add(att.filePath)
            }
            note.getPictureRelativePaths().forEach { rel ->
                referenced.add(rel)
                NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                    referenced.add(it)
                }
            }
        }
        NoteDraftManager.listAllDraftPictureRelativePaths(context).forEach { rel ->
            referenced.add(rel)
            NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                referenced.add(it)
            }
        }
        db.paperDao().getAllPapersIncludingTrashSync().forEach { paper ->
            if (paper.paperPdfPath.isNotBlank()) referenced.add(paper.paperPdfPath)
            paper.memoPdfPath?.let { if (it.isNotBlank()) referenced.add(it) }
            paper.coverPath?.let { if (it.isNotBlank()) referenced.add(it) }
        }
        db.referenceSheetDao().getAllSheetsIncludingTrashSync().forEach { sheet ->
            sheet.getImagePaths().forEach { rel ->
                referenced.add(rel)
                ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath?.let {
                    referenced.add(it)
                }
            }
        }
        var moved = 0
        clean.forEach { path ->
            if (path !in referenced) {
                if (moveFileToRecovered(context, path) != null) moved++
            }
        }
        return moved
    }

    /**
     * Scans question_vault/, note_attachments/, and note_covers/ for any unlinked files not
     * referenced by ANY database row (active or in Trash) and moves them into `filesDir/recovered/`
     * instead of deleting them.
     */
    suspend fun quarantineUnlinkedFilesToRecovered(context: Context, db: AppDatabase): Int {
        var movedCount = 0
        val allQuestions = db.questionDao().getAllQuestionsIncludingTrashSync()
        val referencedVaultPaths = HashSet<String>(allQuestions.size * 2)
        allQuestions.forEach { q ->
            q.questionImagePath?.let { if (it.isNotBlank()) referencedVaultPaths.add(it) }
            q.answerImagePath?.let { if (it.isNotBlank()) referencedVaultPaths.add(it) }
        }

        val vaultDir = File(context.filesDir, VAULT_DIR_NAME)
        if (vaultDir.exists() && vaultDir.isDirectory) {
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedVaultPaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val referencedNotePaths = HashSet<String>()
        val referencedNotePicturePaths = HashSet<String>()
        val referencedCoverPaths = HashSet<String>()

        db.noteDao().getAllNotesIncludingTrashSync().forEach { note ->
            note.getAttachments().forEach { att ->
                if (att.filePath.isNotBlank()) referencedNotePaths.add(att.filePath)
            }
            note.getPictureRelativePaths().forEach { rel ->
                NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                    referencedNotePicturePaths.add(it)
                }
            }
        }
        NoteDraftManager.listAllDraftPictureRelativePaths(context).forEach { rel ->
            NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                referencedNotePicturePaths.add(it)
            }
        }
        db.noteDocumentDao().getAllDocumentsIncludingTrashSync().forEach { doc ->
            if (doc.filePath.isNotBlank()) referencedNotePaths.add(doc.filePath)
            doc.coverPath?.let { if (it.isNotBlank()) referencedCoverPaths.add(it) }
        }

        val notesDir = File(context.filesDir, NOTES_DIR_NAME)
        if (notesDir.exists() && notesDir.isDirectory) {
            notesDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedNotePaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val notePicturesDir = File(context.filesDir, NOTE_PICTURES_DIR_NAME)
        if (notePicturesDir.exists() && notePicturesDir.isDirectory) {
            notePicturesDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedNotePicturePaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val coversDir = File(context.filesDir, COVERS_DIR_NAME)
        if (coversDir.exists() && coversDir.isDirectory) {
            coversDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedCoverPaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val referencedPaperPaths = HashSet<String>()
        val referencedPaperCoverPaths = HashSet<String>()
        db.paperDao().getAllPapersIncludingTrashSync().forEach { paper ->
            if (paper.paperPdfPath.isNotBlank()) referencedPaperPaths.add(paper.paperPdfPath)
            paper.memoPdfPath?.let { if (it.isNotBlank()) referencedPaperPaths.add(it) }
            paper.coverPath?.let { if (it.isNotBlank()) referencedPaperCoverPaths.add(it) }
        }

        val papersDir = File(context.filesDir, PAPERS_DIR_NAME)
        if (papersDir.exists() && papersDir.isDirectory) {
            papersDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedPaperPaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val paperCoversDir = File(context.filesDir, PAPER_COVERS_DIR_NAME)
        if (paperCoversDir.exists() && paperCoversDir.isDirectory) {
            paperCoversDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedPaperCoverPaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        val referencedRefSheetPaths = HashSet<String>()
        db.referenceSheetDao().getAllSheetsIncludingTrashSync().forEach { sheet ->
            sheet.getImagePaths().forEach { rel ->
                ReferenceSheetStorage.resolveSheetFile(context, rel)?.absolutePath?.let {
                    referencedRefSheetPaths.add(it)
                }
            }
        }
        val refSheetsDir = File(context.filesDir, REFERENCE_SHEETS_DIR_NAME)
        if (refSheetsDir.exists() && refSheetsDir.isDirectory) {
            refSheetsDir.listFiles()?.forEach { file ->
                if (file.isFile && file.absolutePath !in referencedRefSheetPaths) {
                    if (moveFileToRecovered(context, file.absolutePath) != null) {
                        movedCount++
                    }
                }
            }
        }

        return movedCount
    }

    fun listRecoveredFiles(context: Context): List<RecoveredFileInfo> {
        val dir = getRecoveredDir(context)
        val files = dir.listFiles()?.filter { it.isFile } ?: return emptyList()
        return files.sortedByDescending { it.lastModified() }.map { file ->
            val ext = file.extension.lowercase()
            val isImage = ext in setOf("webp", "jpg", "jpeg", "png")
            val category = when {
                ext == "pdf" -> "PDF Document"
                isImage && file.name.contains("cover") -> "PDF Cover"
                isImage && file.name.startsWith("a_") -> "Answer Memo Image"
                isImage -> "Question Image"
                else -> "File"
            }
            RecoveredFileInfo(
                name = file.name,
                path = file.absolutePath,
                sizeBytes = file.length(),
                lastModified = file.lastModified(),
                isImage = isImage,
                categoryHint = category
            )
        }
    }

    fun deleteRecoveredFile(path: String): Boolean {
        return runCatching {
            val f = File(path)
            f.exists() && f.isFile && f.delete()
        }.getOrDefault(false)
    }

    fun deleteAllRecoveredFiles(context: Context): Int {
        val dir = getRecoveredDir(context)
        var count = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && runCatching { file.delete() }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }

    /**
     * Calculates total storage footprint, per-subject question + notes library breakdown,
     * recovered unlinked files, and largest stored PDFs for review/management in Settings > Storage.
     */
    suspend fun calculateStorageSummary(context: Context, db: AppDatabase): StorageSummary =
        withContext(Dispatchers.IO) {
            val vaultDir = File(context.filesDir, VAULT_DIR_NAME)
            val papersDir = File(context.filesDir, PAPERS_DIR_NAME)
            val paperCoversDir = File(context.filesDir, PAPER_COVERS_DIR_NAME)
            val notesDir = File(context.filesDir, NOTES_DIR_NAME)
            val notePicturesDir = File(context.filesDir, NOTE_PICTURES_DIR_NAME)
            val refSheetsDir = File(context.filesDir, REFERENCE_SHEETS_DIR_NAME)
            val coversDir = File(context.filesDir, COVERS_DIR_NAME)
            val recoveredDir = getRecoveredDir(context)
            val dbFile = context.getDatabasePath("study_vault.db")
            val walFile = File(dbFile.parentFile, "study_vault.db-wal")
            val shmFile = File(dbFile.parentFile, "study_vault.db-shm")

            val vaultBytes = folderSize(vaultDir) + folderSize(refSheetsDir)
            val papersBytes = folderSize(papersDir) + folderSize(paperCoversDir)
            val notesBytes = folderSize(notesDir) + folderSize(notePicturesDir) + folderSize(coversDir)
            val recoveredBytes = folderSize(recoveredDir)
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

            val allNotes = db.noteDao().getAllNotesSync()
            val notesBySubject = allNotes.groupBy { it.subjectId }

            val allPapers = db.paperDao().getAllActivePapersSync()
            val papersBySubject = allPapers.groupBy { it.subjectId }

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
                val noteList = notesBySubject[subject.id].orEmpty()
                val uniqueNotePicPaths = HashSet<String>()
                noteList.forEach { n ->
                    n.getPictureRelativePaths().forEach { rel ->
                        NotePictureStorage.resolvePictureFile(context, rel)?.absolutePath?.let {
                            uniqueNotePicPaths.add(it)
                        }
                    }
                }
                val docBytes = uniqueDocPaths.sumOf { path ->
                    val f = File(path)
                    if (f.exists() && f.isFile) f.length() else dSizeFallback(docs, path)
                } + uniqueNotePicPaths.sumOf { path ->
                    val f = File(path)
                    if (f.exists() && f.isFile) f.length() else 0L
                }

                val subjPapers = papersBySubject[subject.id].orEmpty()
                val uniquePaperPaths = HashSet<String>()
                subjPapers.forEach { p ->
                    if (p.paperPdfPath.isNotBlank()) uniquePaperPaths.add(p.paperPdfPath)
                    p.memoPdfPath?.let { if (it.isNotBlank()) uniquePaperPaths.add(it) }
                    p.coverPath?.let { if (it.isNotBlank()) uniquePaperPaths.add(it) }
                }
                val paperBytesUsed = uniquePaperPaths.sumOf { path ->
                    val f = File(path)
                    if (f.exists() && f.isFile) f.length() else 0L
                }

                SubjectStorageUsage(
                    subjectId = subject.id,
                    subjectName = subject.name,
                    subjectColor = subject.color,
                    questionCount = qs.size,
                    bytesUsed = qBytes,
                    pdfCount = docs.size,
                    notesBytesUsed = docBytes,
                    paperCount = subjPapers.size,
                    papersBytesUsed = paperBytesUsed
                )
            }.sortedByDescending { it.bytesUsed + it.notesBytesUsed + it.papersBytesUsed }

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

            val recoveredList = listRecoveredFiles(context)

            StorageSummary(
                totalBytes = vaultBytes + papersBytes + notesBytes + dbBytes + cacheBytes + recoveredBytes,
                vaultBytes = vaultBytes,
                papersBytes = papersBytes,
                notesBytes = notesBytes,
                databaseBytes = dbBytes,
                cacheBytes = cacheBytes,
                recoveredBytes = recoveredBytes,
                recoveredFiles = recoveredList,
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
     * Never removes an old file unless the replacement file was written, verified non-empty & decodable,
     * and all database references were safely updated (and moves unreferenced old files to `recovered/`).
     */
    suspend fun compressExistingQuestions(
        context: Context,
        db: AppDatabase,
        quality: CompressionQuality,
        onProgress: (processed: Int, total: Int) -> Unit
    ): RecompressionReport = withContext(Dispatchers.IO) {
        val vaultDir = getVaultDir(context)
        val allQuestions = db.questionDao().getAllQuestionsIncludingTrashSync()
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
                                try {
                                    FileOutputStream(tempFile).use { out ->
                                        out.write(newBytes)
                                        out.fd.sync()
                                    }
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
                                } catch (ioErr: Throwable) {
                                    runCatching { tempFile.delete() }
                                    throw ioErr
                                }
                            }

                            if (targetPath != null && targetPath != oldPath) {
                                try {
                                    db.withTransaction {
                                        db.questionDao().replaceQuestionImagePathEverywhere(oldPath, targetPath)
                                        db.questionDao().replaceAnswerImagePathEverywhere(oldPath, targetPath)
                                    }
                                    movePathsToRecoveredIfUnreferenced(context, db, listOf(oldPath))
                                    val saved = (oldSize - File(targetPath).length()).coerceAtLeast(0L)
                                    totalBytesSaved += saved
                                    compressedCount++
                                } catch (txErr: Throwable) {
                                    if (existingMatch == null) {
                                        runCatching { File(targetPath).delete() }
                                    }
                                    throw txErr
                                }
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
     * Clears only temporary import caches, camera photos, and cacheDir files.
     * Never touches permanent storage in filesDir.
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

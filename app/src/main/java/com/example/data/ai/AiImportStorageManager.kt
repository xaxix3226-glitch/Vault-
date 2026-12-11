package com.example.data.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.local.dao.AiImportDao
import com.example.data.util.StorageManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class StagedAiDocument(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val filePaths: List<String>,
    val isPdf: Boolean,
    val pageCount: Int,
    val totalBytes: Long
)

/**
 * Copies user-selected PDFs and images into private `filesDir/ai_import_jobs/` immediately so
 * deleting/moving source files never affects queued jobs, and cleans up job folders once
 * all results in that job have been resolved.
 */
object AiImportStorageManager {

    private const val ROOT_DIR_NAME = "ai_import_jobs"

    fun getRootDir(context: Context): File {
        return File(context.filesDir, ROOT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getDraftDir(context: Context, draftId: String): File {
        return File(getRootDir(context), "draft_$draftId").apply {
            if (!exists()) mkdirs()
        }
    }

    fun getJobDir(context: Context, jobId: Long): File {
        return File(getRootDir(context), "job_$jobId").apply {
            if (!exists()) mkdirs()
        }
    }

    fun deleteDraftDir(context: Context, draftId: String) {
        runCatching {
            getDraftDir(context, draftId).deleteRecursively()
        }
    }

    fun deleteJobDir(context: Context, jobId: Long) {
        runCatching {
            getJobDir(context, jobId).deleteRecursively()
        }
    }

    suspend fun cleanupJobFilesIfResolved(context: Context, dao: AiImportDao, jobId: Long) {
        // Cleared jobs move to Trash cleanly and their copied files are only removed when
        // permanently deleted from Trash or when Trash is emptied (never silently).
        val job = dao.getJobByIdIncludingTrashSync(jobId)
        if (job == null) {
            deleteJobDir(context, jobId)
        }
    }

    fun stagePickedPdfUris(
        context: Context,
        draftId: String,
        uris: List<Uri>
    ): Result<List<StagedAiDocument>> {
        if (uris.isEmpty()) return Result.success(emptyList())
        val estimatedBytes = StorageManager.estimateUriSizeBytes(context, uris)
        val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes, multiplier = 2L)
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(IllegalStateException(spaceCheck.buildMessage()))
        }

        val draftDir = getDraftDir(context, draftId)
        val staged = mutableListOf<StagedAiDocument>()
        return try {
            for (uri in uris) {
                val rawName = resolveDisplayName(context, uri, fallback = "paper.pdf")
                val copied = copyUriToPrivateFile(context, uri, draftDir, forcePdf = true, suggestedName = rawName)
                val pages = inspectPdfPageCount(copied)
                if (pages <= 0) {
                    runCatching { copied.delete() }
                    throw IllegalStateException("Could not open PDF \"$rawName\" (empty or password-protected).")
                }
                staged.add(
                    StagedAiDocument(
                        displayName = rawName.removeSuffix(".pdf").ifBlank { "Paper" },
                        filePaths = listOf(copied.absolutePath),
                        isPdf = true,
                        pageCount = pages,
                        totalBytes = copied.length()
                    )
                )
            }
            Result.success(staged)
        } catch (t: Throwable) {
            staged.flatMap { it.filePaths }.forEach { runCatching { File(it).delete() } }
            Result.failure(t)
        }
    }

    fun stagePickedImageUris(
        context: Context,
        draftId: String,
        uris: List<Uri>,
        groupAsSinglePaper: Boolean = false
    ): Result<List<StagedAiDocument>> {
        if (uris.isEmpty()) return Result.success(emptyList())
        val estimatedBytes = StorageManager.estimateUriSizeBytes(context, uris)
        val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes, multiplier = 2L)
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(IllegalStateException(spaceCheck.buildMessage()))
        }

        val draftDir = getDraftDir(context, draftId)
        val copiedFiles = mutableListOf<Pair<String, File>>()
        return try {
            for (uri in uris) {
                val rawName = resolveDisplayName(context, uri, fallback = "image.jpg")
                val copied = copyUriToPrivateFile(context, uri, draftDir, forcePdf = false, suggestedName = rawName)
                if (!verifyImageFile(copied)) {
                    runCatching { copied.delete() }
                    throw IllegalStateException("Could not read image \"$rawName\".")
                }
                copiedFiles.add(rawName to copied)
            }

            if (groupAsSinglePaper) {
                val firstName = copiedFiles.first().first
                val stem = firstName.substringBeforeLast('.').ifBlank { "Images (${copiedFiles.size} pages)" }
                val paths = copiedFiles.map { it.second.absolutePath }
                val totalBytes = copiedFiles.sumOf { it.second.length() }
                Result.success(
                    listOf(
                        StagedAiDocument(
                            displayName = if (copiedFiles.size == 1) stem else "$stem (${copiedFiles.size} pages)",
                            filePaths = paths,
                            isPdf = false,
                            pageCount = paths.size,
                            totalBytes = totalBytes
                        )
                    )
                )
            } else {
                val docs = copiedFiles.map { (name, file) ->
                    StagedAiDocument(
                        displayName = name.substringBeforeLast('.').ifBlank { "Image paper" },
                        filePaths = listOf(file.absolutePath),
                        isPdf = false,
                        pageCount = 1,
                        totalBytes = file.length()
                    )
                }
                Result.success(docs)
            }
        } catch (t: Throwable) {
            copiedFiles.forEach { runCatching { it.second.delete() } }
            Result.failure(t)
        }
    }

    fun moveStagedPathsIntoJobDir(
        context: Context,
        jobId: Long,
        sourcePaths: List<String>
    ): List<String> {
        if (sourcePaths.isEmpty()) return emptyList()
        val jobDir = getJobDir(context, jobId)
        return sourcePaths.map { path ->
            val src = File(path)
            if (!src.exists()) {
                path
            } else if (src.parentFile?.absolutePath == jobDir.absolutePath) {
                src.absolutePath
            } else {
                val dest = File(jobDir, "${UUID.randomUUID().toString().take(8)}_${src.name}")
                val moved = src.renameTo(dest)
                if (moved && dest.exists() && dest.length() > 0L) {
                    dest.absolutePath
                } else {
                    src.copyTo(dest, overwrite = true)
                    runCatching { src.delete() }
                    dest.absolutePath
                }
            }
        }
    }

    private fun copyUriToPrivateFile(
        context: Context,
        uri: Uri,
        targetDir: File,
        forcePdf: Boolean,
        suggestedName: String
    ): File {
        if (!targetDir.exists()) targetDir.mkdirs()
        val ext = when {
            forcePdf -> "pdf"
            suggestedName.contains('.') -> suggestedName.substringAfterLast('.').lowercase()
                .takeIf { it in setOf("jpg", "jpeg", "png", "webp") } ?: "jpg"
            else -> {
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                when {
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    else -> "jpg"
                }
            }
        }
        val destFile = File(targetDir, "ai_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext")
        val localPath = uri.path
        val inputStream = if (uri.scheme == "file" && !localPath.isNullOrBlank()) {
            FileInputStream(File(localPath))
        } else {
            context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Could not open selected file.")
        }
        inputStream.use { input ->
            FileOutputStream(destFile).use { output ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                }
                output.fd.sync()
            }
        }
        if (!destFile.exists() || destFile.length() <= 0L) {
            runCatching { destFile.delete() }
            throw IllegalStateException("Copied file is empty.")
        }
        return destFile
    }

    fun inspectPdfPageCount(pdfFile: File): Int {
        if (!pdfFile.exists() || pdfFile.length() <= 0L) return 0
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
        }.getOrDefault(0)
    }

    private fun verifyImageFile(file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        FileInputStream(file).use { BitmapFactory.decodeStream(it, null, opts) }
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        val localPath = uri.path
        if (uri.scheme == "file" && !localPath.isNullOrBlank()) {
            return File(localPath).name.ifBlank { fallback }
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { fallback } ?: fallback
    }
}

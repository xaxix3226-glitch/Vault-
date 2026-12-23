package com.example.data.ai

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.local.dao.AiImportDao
import com.example.data.local.entity.PaperEntity
import com.example.data.util.StorageManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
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
    val totalBytes: Long,
    val sha256Hash: String = ""
)

data class StagedPdfBatchResult(
    val docs: List<StagedAiDocument>,
    val notices: List<String> = emptyList()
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

    fun stagePickedPdfBatch(
        context: Context,
        draftId: String,
        uris: List<Uri>,
        existingHashes: Set<String> = emptySet()
    ): Result<StagedPdfBatchResult> {
        if (uris.isEmpty()) return Result.success(StagedPdfBatchResult(emptyList(), emptyList()))
        val estimatedBytes = StorageManager.estimateUriSizeBytes(context, uris)
        val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes, multiplier = 2L)
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(IllegalStateException(spaceCheck.buildMessage()))
        }

        runCatching { PDFBoxResourceLoader.init(context.applicationContext) }

        val draftDir = getDraftDir(context, draftId)
        val staged = mutableListOf<StagedAiDocument>()
        val notices = mutableListOf<String>()
        val seenHashes = existingHashes.toMutableSet()

        for (uri in uris) {
            val rawName = resolveDisplayName(context, uri, fallback = "paper.pdf")
            val displayStem = rawName.replace(Regex("(?i)\\.pdf$"), "").ifBlank { "Paper" }
            val copied = try {
                copyUriToPrivateFile(context, uri, draftDir, forcePdf = true, suggestedName = rawName)
            } catch (_: Throwable) {
                notices.add("$displayStem: This PDF can't be opened")
                continue
            }

            val hash = AiPdfCutLocator.computeDocumentHash(listOf(copied), isPdf = true)
            if (hash.isNotBlank() && !seenHashes.add(hash)) {
                runCatching { copied.delete() }
                notices.add("$displayStem added once (duplicate file skipped)")
                continue
            }

            val validationOutcome = validatePdfFile(copied)
            when (validationOutcome) {
                is PdfValidationOutcome.Valid -> {
                    staged.add(
                        StagedAiDocument(
                            displayName = displayStem,
                            filePaths = listOf(copied.absolutePath),
                            isPdf = true,
                            pageCount = validationOutcome.pageCount,
                            totalBytes = copied.length(),
                            sha256Hash = hash
                        )
                    )
                }
                PdfValidationOutcome.Locked -> {
                    runCatching { copied.delete() }
                    notices.add("$displayStem: This PDF is locked")
                }
                PdfValidationOutcome.Damaged -> {
                    runCatching { copied.delete() }
                    notices.add("$displayStem: This PDF can't be opened")
                }
            }
        }
        return Result.success(StagedPdfBatchResult(docs = staged, notices = notices))
    }

    private sealed interface PdfValidationOutcome {
        data class Valid(val pageCount: Int) : PdfValidationOutcome
        data object Locked : PdfValidationOutcome
        data object Damaged : PdfValidationOutcome
    }

    private fun validatePdfFile(pdfFile: File): PdfValidationOutcome {
        if (!pdfFile.exists() || pdfFile.length() <= 0L) return PdfValidationOutcome.Damaged
        return try {
            PDDocument.load(pdfFile).use { doc ->
                if (doc.isEncrypted) {
                    // Check if encrypted with non-empty user password; PDDocument.load already throws
                    // InvalidPasswordException if user password required, so encrypted with empty
                    // password still allows reading unless pages <= 0.
                }
                val pages = doc.numberOfPages
                if (pages > 0) PdfValidationOutcome.Valid(pages) else PdfValidationOutcome.Damaged
            }
        } catch (_: InvalidPasswordException) {
            PdfValidationOutcome.Locked
        } catch (_: Throwable) {
            val fallbackPages = inspectPdfPageCount(pdfFile)
            if (fallbackPages > 0) PdfValidationOutcome.Valid(fallbackPages) else PdfValidationOutcome.Damaged
        }
    }

    fun stagePickedPdfUris(
        context: Context,
        draftId: String,
        uris: List<Uri>
    ): Result<List<StagedAiDocument>> {
        val batch = stagePickedPdfBatch(context, draftId, uris).getOrElse {
            return Result.failure(it)
        }
        if (batch.docs.isEmpty() && batch.notices.isNotEmpty()) {
            return Result.failure(IllegalStateException(batch.notices.joinToString("\n")))
        }
        return Result.success(batch.docs)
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

    /**
     * Copies a paper already kept in Papers (and its memo) into the draft folder, so AI import
     * works on its own copy and the saved paper is never moved or changed.
     */
    fun stageLibraryPaper(
        context: Context,
        draftId: String,
        paper: PaperEntity
    ): Result<Pair<StagedAiDocument, StagedAiDocument?>> = runCatching {
        fun stage(path: String, name: String, pages: Int): StagedAiDocument {
            val source = File(path)
            if (!source.exists() || source.length() <= 0L) {
                throw IllegalStateException("The saved file for \"$name\" is missing.")
            }
            val isPdf = source.extension.lowercase() !in setOf("jpg", "jpeg", "png", "webp")
            val copy = copyUriToPrivateFile(
                context, Uri.fromFile(source), getDraftDir(context, draftId),
                forcePdf = isPdf, suggestedName = source.name
            )
            return StagedAiDocument(
                displayName = name,
                filePaths = listOf(copy.absolutePath),
                isPdf = isPdf,
                pageCount = pages.coerceAtLeast(1),
                totalBytes = copy.length(),
                sha256Hash = AiPdfCutLocator.computeDocumentHash(listOf(copy), isPdf)
            )
        }
        val question = stage(paper.paperPdfPath, paper.name, paper.pageCount)
        val memo = paper.memoPdfPath?.takeIf { it.isNotBlank() && File(it).exists() }
            ?.let { stage(it, "${paper.name} memo", paper.memoPageCount) }
        question to memo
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
                val rootPath = getRootDir(context).canonicalPath
                val srcCanonical = runCatching { src.canonicalPath }.getOrDefault(src.absolutePath)
                val isManagedStagedFile = srcCanonical.startsWith(rootPath + File.separator)
                val dest = File(jobDir, "${UUID.randomUUID().toString().take(8)}_${src.name}")
                if (isManagedStagedFile) {
                    val moved = src.renameTo(dest)
                    if (moved && dest.exists() && dest.length() > 0L) {
                        dest.absolutePath
                    } else {
                        src.copyTo(dest, overwrite = true)
                        runCatching { src.delete() }
                        dest.absolutePath
                    }
                } else {
                    src.copyTo(dest, overwrite = true)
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

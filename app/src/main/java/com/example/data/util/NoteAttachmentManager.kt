package com.example.data.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.entity.NoteAttachment
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

object NoteAttachmentManager {

    private const val NOTE_ATTACHMENTS_DIR = "note_attachments"

    fun getAttachmentsDir(context: Context): File {
        val dir = File(context.filesDir, NOTE_ATTACHMENTS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Copies a file from a content URI into the app's private internal storage directory.
     * Never keeps any reference to the source URI.
     */
    fun copyAttachmentToInternal(
        context: Context,
        sourceUri: Uri,
        suggestedMimeType: String? = null
    ): NoteAttachment? {
        return try {
            val contentResolver = context.contentResolver

            // Resolve filename
            var displayName = "attachment"
            var sizeBytes = 0L
            contentResolver.query(sourceUri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) {
                        displayName = cursor.getString(nameIndex) ?: displayName
                    }
                    if (sizeIndex != -1) {
                        sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            }

            // Resolve mime type
            val mimeType = contentResolver.getType(sourceUri)
                ?: suggestedMimeType
                ?: when {
                    displayName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                    displayName.endsWith(".png", ignoreCase = true) -> "image/png"
                    displayName.endsWith(".jpg", ignoreCase = true) || displayName.endsWith(".jpeg", ignoreCase = true) -> "image/jpeg"
                    displayName.endsWith(".webp", ignoreCase = true) -> "image/webp"
                    else -> "application/octet-stream"
                }

            // Generate clean extension
            val extension = when {
                displayName.contains(".") -> displayName.substringAfterLast(".").lowercase()
                mimeType.contains("pdf") -> "pdf"
                mimeType.contains("png") -> "png"
                mimeType.contains("webp") -> "webp"
                else -> "jpg"
            }

            val sanitizedBase = displayName.substringBeforeLast(".")
                .replace("[^a-zA-Z0-9_\\-]".toRegex(), "_")
                .take(30)
                .ifBlank { "attachment" }

            val uniqueFileName = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_${sanitizedBase}.$extension"
            var createdTargetFile: File? = null
            try {
                val targetFile = File(getAttachmentsDir(context), uniqueFileName)
                createdTargetFile = targetFile

                val inputStream: InputStream = contentResolver.openInputStream(sourceUri)
                    ?: return null

                inputStream.use { input ->
                    FileOutputStream(targetFile).use { out ->
                        input.copyTo(out)
                        out.fd.sync()
                    }
                }

                if (sizeBytes <= 0L) {
                    sizeBytes = targetFile.length()
                }

                NoteAttachment(
                    id = UUID.randomUUID().toString(),
                    filePath = targetFile.absolutePath,
                    displayName = displayName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes
                )
            } catch (e: Exception) {
                runCatching { createdTargetFile?.delete() }
                e.printStackTrace()
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Creates a temporary target file and FileProvider Uri for capturing photos via camera.
     */
    fun createCameraPhotoTarget(context: Context): Pair<Uri, File> {
        val photosDir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        val photoFile = File(photosDir, "note_cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            photoFile
        )
        return Pair(uri, photoFile)
    }

    /**
     * Deletes a single attachment file from disk.
     */
    fun deleteAttachmentFile(filePath: String?) {
        if (filePath.isNullOrBlank()) return
        try {
            val file = File(filePath)
            if (file.exists() && file.isFile) {
                file.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Deletes all attachment files in the given list from disk.
     */
    fun deleteAll(attachments: List<NoteAttachment>) {
        attachments.forEach { deleteAttachmentFile(it.filePath) }
    }

    /**
     * Opens the Android system Share sheet for an internal PDF attachment via FileProvider.
     */
    fun sharePdfAttachment(context: Context, filePath: String, displayName: String) {
        try {
            val file = File(filePath)
            if (!file.exists()) return
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                file
            )
            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, displayName)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(shareIntent, "Share $displayName").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Shares one or more PDF files together via FileProvider (used for paper + memo PDFs).
     */
    fun shareMultiplePdfAttachments(context: Context, filePaths: List<String>, title: String) {
        try {
            val uris = ArrayList<Uri>()
            filePaths.forEach { path ->
                val file = File(path)
                if (file.exists()) {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.provider",
                        file
                    )
                    uris.add(uri)
                }
            }
            if (uris.isEmpty()) return
            if (uris.size == 1) {
                sharePdfAttachment(context, filePaths.first { File(it).exists() }, title)
                return
            }
            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
                type = "application/pdf"
                putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, uris)
                putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(shareIntent, "Share $title").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private const val NOTE_COVERS_DIR = "note_covers"
    const val COVER_WIDTH_PX = 400

    fun getCoversDir(context: Context): File {
        val dir = File(context.filesDir, NOTE_COVERS_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    data class PreparedPdfImport(
        val displayName: String,
        val filePath: String,
        val coverPath: String?,
        val pageCount: Int,
        val sizeBytes: Long,
        val sha256Hash: String
    )

    sealed interface PdfImportPreparation {
        data class Ready(val item: PreparedPdfImport) : PdfImportPreparation
        data class Error(
            val displayName: String,
            val isPasswordProtected: Boolean,
            val message: String
        ) : PdfImportPreparation
    }

    fun resolvePdfDisplayName(context: Context, sourceUri: Uri): String {
        var displayName = "Document.pdf"
        try {
            context.contentResolver.query(sourceUri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex != -1) {
                    displayName = cursor.getString(nameIndex) ?: displayName
                }
            }
        } catch (_: Exception) {
        }
        if (displayName == "Document.pdf") {
            sourceUri.lastPathSegment?.takeIf { it.isNotBlank() }?.let { segment ->
                displayName = segment.substringAfterLast("/")
            }
        }
        return if (displayName.endsWith(".pdf", ignoreCase = true)) {
            displayName
        } else {
            "$displayName.pdf"
        }
    }

    /**
     * Copies a picked PDF into private internal storage, hashes it, validates with PdfRenderer,
     * extracts exact page count, and generates a ~400px wide WebP cover of page 1.
     */
    fun preparePdfDocumentImport(
        context: Context,
        sourceUri: Uri,
        targetDir: File = getAttachmentsDir(context),
        coversDir: File = getCoversDir(context)
    ): PdfImportPreparation {
        if (!targetDir.exists()) targetDir.mkdirs()
        if (!coversDir.exists()) coversDir.mkdirs()
        val displayName = resolvePdfDisplayName(context, sourceUri)
        val sanitizedBase = displayName.substringBeforeLast(".")
            .replace("[^a-zA-Z0-9_\\-]".toRegex(), "_")
            .take(32)
            .ifBlank { "document" }
        val uniqueFileName = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_${sanitizedBase}.pdf"
        val targetFile = File(targetDir, uniqueFileName)

        var coverPath: String? = null
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            try {
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                    ?: return PdfImportPreparation.Error(
                        displayName = displayName,
                        isPasswordProtected = false,
                        message = "Could not open \"$displayName\" for reading."
                    )

                inputStream.use { input ->
                    FileOutputStream(targetFile).use { out ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                        }
                        out.fd.sync()
                    }
                }
            } catch (_: SecurityException) {
                runCatching { targetFile.delete() }
                return PdfImportPreparation.Error(
                    displayName = displayName,
                    isPasswordProtected = false,
                    message = "File access permission was denied for \"$displayName\". Open settings or choose another PDF."
                )
            }

            val sizeBytes = targetFile.length()
            if (sizeBytes <= 0L) {
                runCatching { targetFile.delete() }
                return PdfImportPreparation.Error(
                    displayName = displayName,
                    isPasswordProtected = false,
                    message = "\"$displayName\" is an empty file."
                )
            }

            val sha256Hash = digest.digest().joinToString("") { "%02x".format(it) }

            val pfd = android.os.ParcelFileDescriptor.open(
                targetFile,
                android.os.ParcelFileDescriptor.MODE_READ_ONLY
            )
            var pageCount = 0
            try {
                val renderer = android.graphics.pdf.PdfRenderer(pfd)
                try {
                    pageCount = renderer.pageCount
                    if (pageCount <= 0) {
                        throw IllegalStateException("PDF contains 0 pages.")
                    }
                    coverPath = renderCoverThumbnail(context, renderer, sanitizedBase, coversDir)
                } finally {
                    runCatching { renderer.close() }
                }
            } finally {
                runCatching { pfd.close() }
            }

            PdfImportPreparation.Ready(
                PreparedPdfImport(
                    displayName = displayName,
                    filePath = targetFile.absolutePath,
                    coverPath = coverPath,
                    pageCount = pageCount,
                    sizeBytes = sizeBytes,
                    sha256Hash = sha256Hash
                )
            )
        } catch (_: SecurityException) {
            runCatching { targetFile.delete() }
            runCatching { coverPath?.let { File(it).delete() } }
            PdfImportPreparation.Error(
                displayName = displayName,
                isPasswordProtected = true,
                message = "\"$displayName\" is password-protected and cannot be imported."
            )
        } catch (e: Throwable) {
            runCatching { targetFile.delete() }
            runCatching { coverPath?.let { File(it).delete() } }
            PdfImportPreparation.Error(
                displayName = displayName,
                isPasswordProtected = false,
                message = "\"$displayName\" could not be opened (${e.localizedMessage ?: "corrupted or invalid PDF"})."
            )
        }
    }

    private fun renderCoverThumbnail(
        context: Context,
        renderer: android.graphics.pdf.PdfRenderer,
        sanitizedBase: String,
        coversDir: File = getCoversDir(context)
    ): String? {
        if (!coversDir.exists()) coversDir.mkdirs()
        return try {
            renderer.openPage(0).use { page ->
                val targetW = COVER_WIDTH_PX
                val ratio = targetW.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val targetH = (page.height * ratio).toInt().coerceIn(1, 1200)
                val bmp = android.graphics.Bitmap.createBitmap(
                    targetW,
                    targetH,
                    android.graphics.Bitmap.Config.ARGB_8888
                )
                try {
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(
                        bmp,
                        null,
                        null,
                        android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    )
                    val coverFile = File(
                        coversDir,
                        "cover_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_${sanitizedBase}.webp"
                    )
                    val bytes = ImageProcessingUtils.compressToWebPBytes(
                        bitmap = bmp,
                        quality = 80,
                        optimizeGrayscale = true
                    )
                    FileOutputStream(coverFile).use { out ->
                        out.write(bytes)
                        out.fd.sync()
                    }
                    coverFile.absolutePath
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Produces a smaller compressed PDF copy in [targetDir] without mutating [sourcePdfPath].
     * Returns Pair(compressedFile, savedBytes) or null if compression did not shrink the PDF.
     */
    fun compressPdfCopy(
        sourcePdfPath: String,
        targetDir: File,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Pair<File, Long>? {
        val srcFile = File(sourcePdfPath)
        if (!srcFile.exists() || srcFile.length() <= 0L) return null
        if (!targetDir.exists()) targetDir.mkdirs()

        val destFile = File(
            targetDir,
            "cmp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_${srcFile.nameWithoutExtension.take(24)}.pdf"
        )
        val outDoc = android.graphics.pdf.PdfDocument()
        try {
            val pfd = android.os.ParcelFileDescriptor.open(srcFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { fd ->
                android.graphics.pdf.PdfRenderer(fd).use { renderer ->
                    val total = renderer.pageCount
                    if (total <= 0) return null
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                    for (i in 0 until total) {
                        onProgress(i + 1, total)
                        renderer.openPage(i).use { page ->
                            val targetW = 1040
                            val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                                .toInt().coerceIn(200, 2200)
                            val bmp = android.graphics.Bitmap.createBitmap(targetW, targetH, android.graphics.Bitmap.Config.RGB_565)
                            try {
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                val ar = android.graphics.Bitmap.createBitmap(targetW, targetH, android.graphics.Bitmap.Config.ARGB_8888)
                                val finalBmp = try {
                                    ar.eraseColor(android.graphics.Color.WHITE)
                                    page.render(ar, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    ar
                                } finally {
                                    bmp.recycle()
                                }
                                try {
                                    val info = android.graphics.pdf.PdfDocument.PageInfo.Builder(targetW, targetH, i + 1).create()
                                    val pdfPage = outDoc.startPage(info)
                                    pdfPage.canvas.drawColor(android.graphics.Color.WHITE)
                                    pdfPage.canvas.drawBitmap(finalBmp, 0f, 0f, paint)
                                    outDoc.finishPage(pdfPage)
                                } finally {
                                    if (!finalBmp.isRecycled) finalBmp.recycle()
                                }
                            } catch (e: Throwable) {
                                if (!bmp.isRecycled) bmp.recycle()
                                throw e
                            }
                        }
                    }
                }
            }
            FileOutputStream(destFile).use { fos ->
                outDoc.writeTo(fos)
                fos.fd.sync()
            }
            val saved = srcFile.length() - destFile.length()
            if (saved <= 0L || destFile.length() <= 0L) {
                runCatching { destFile.delete() }
                return null
            }
            return Pair(destFile, saved)
        } catch (_: Throwable) {
            runCatching { destFile.delete() }
            return null
        } finally {
            runCatching { outDoc.close() }
        }
    }

    /**
     * Generates and stores a ~400px wide WebP cover from an already-stored internal PDF file.
     * Useful when backfilling covers for migrated or imported PDFs.
     */
    fun generateCoverForExistingPdf(context: Context, pdfPath: String, displayName: String): Pair<Int, String?> {
        val file = File(pdfPath)
        if (!file.exists() || file.length() <= 0L) return Pair(0, null)
        return try {
            val pfd = android.os.ParcelFileDescriptor.open(
                file,
                android.os.ParcelFileDescriptor.MODE_READ_ONLY
            )
            pfd.use { fd ->
                android.graphics.pdf.PdfRenderer(fd).use { renderer ->
                    val sanitizedBase = displayName.substringBeforeLast(".")
                        .replace("[^a-zA-Z0-9_\\-]".toRegex(), "_")
                        .take(24)
                        .ifBlank { "doc" }
                    val cover = if (renderer.pageCount > 0) {
                        renderCoverThumbnail(context, renderer, sanitizedBase)
                    } else null
                    Pair(renderer.pageCount, cover)
                }
            }
        } catch (_: Throwable) {
            Pair(0, null)
        }
    }

    /**
     * Exports a copy of a stored internal PDF to a user-chosen destination URI.
     */
    fun exportPdfCopyToUri(context: Context, filePath: String, destinationUri: Uri): Result<Long> {
        return runCatching {
            val sourceFile = File(filePath)
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalStateException("PDF file is missing on device.")
            }
            val outputStream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Could not open export destination.")
            try {
                outputStream.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                }
            } catch (t: Throwable) {
                runCatching {
                    val destPath = destinationUri.path
                    if (destinationUri.scheme == "file" && !destPath.isNullOrBlank()) {
                        File(destPath).delete()
                    } else {
                        android.provider.DocumentsContract.deleteDocument(context.contentResolver, destinationUri)
                    }
                }
                throw t
            }
            sourceFile.length()
        }
    }
}

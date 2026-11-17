package com.example.data.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.entity.NoteAttachment
import java.io.File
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
            val targetFile = File(getAttachmentsDir(context), uniqueFileName)

            val inputStream: InputStream = contentResolver.openInputStream(sourceUri)
                ?: return null

            FileOutputStream(targetFile).use { out ->
                inputStream.copyTo(out)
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
}

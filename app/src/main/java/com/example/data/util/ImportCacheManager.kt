package com.example.data.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Copies picked or shared URIs immediately into the app's private cache directory
 * so temporary picker/intent URI permissions are never lost across async operations
 * or configuration changes.
 */
object ImportCacheManager {

    private const val TAG = "ImportEngine"
    private const val IMPORT_CACHE_DIR = "import_cache"

    fun getCacheDir(context: Context): File {
        return File(context.cacheDir, IMPORT_CACHE_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Immediately copies the contents of [sourceUri] into the app's cache folder.
     * Throws an [IOException] with a clear message if reading or copying fails.
     */
    fun copyUriToCache(
        context: Context,
        sourceUri: Uri,
        isPdfHint: Boolean = false
    ): File {
        try {
            val cacheDir = getCacheDir(context)

            // If it's already a local file inside our cache directory, verify and return it
            if (sourceUri.scheme == "file") {
                val localPath = sourceUri.path
                if (!localPath.isNullOrBlank()) {
                    val existingFile = File(localPath)
                    if (existingFile.exists() && existingFile.length() > 0L) {
                        // If already inside import_cache, reuse; otherwise copy into import_cache
                        if (existingFile.parentFile?.absolutePath == cacheDir.absolutePath) {
                            return existingFile
                        }
                        val ext = existingFile.extension.ifBlank { if (isPdfHint) "pdf" else "jpg" }
                        val target = File(cacheDir, "cached_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext")
                        FileInputStream(existingFile).use { input ->
                            FileOutputStream(target).use { output ->
                                input.copyTo(output)
                            }
                        }
                        if (target.length() <= 0L) {
                            throw IOException("Copied file is empty.")
                        }
                        return ensurePdfExtensionIfHeaderMatches(cacheDir, target)
                    }
                }
            }

            val resolver = context.contentResolver
            var displayName = ""
            try {
                resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            displayName = cursor.getString(idx) ?: ""
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not query display name for $sourceUri", e)
            }

            val mimeType = try {
                resolver.getType(sourceUri) ?: ""
            } catch (e: Exception) {
                Log.w(TAG, "Could not query mime type for $sourceUri", e)
                ""
            }

            val extension = when {
                mimeType.contains("pdf", ignoreCase = true) || displayName.endsWith(".pdf", ignoreCase = true) || isPdfHint -> "pdf"
                mimeType.contains("png", ignoreCase = true) || displayName.endsWith(".png", ignoreCase = true) -> "png"
                mimeType.contains("webp", ignoreCase = true) || displayName.endsWith(".webp", ignoreCase = true) -> "webp"
                else -> "jpg"
            }

            val prefix = if (extension == "pdf") "doc" else "img"
            val targetFile = File(
                cacheDir,
                "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$extension"
            )

            val inputStream = resolver.openInputStream(sourceUri)
                ?: throw IOException("Unable to open selected file stream.")

            inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            }

            if (!targetFile.exists() || targetFile.length() <= 0L) {
                targetFile.delete()
                throw IOException("Selected file is empty or unreadable.")
            }

            val finalFile = ensurePdfExtensionIfHeaderMatches(cacheDir, targetFile)
            Log.d(TAG, "Copied $sourceUri to cache: ${finalFile.absolutePath} (${finalFile.length()} bytes)")
            return finalFile
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy URI to cache: $sourceUri", e)
            throw if (e is IOException) e else IOException("Failed to read selected file: ${e.localizedMessage ?: e.javaClass.simpleName}", e)
        }
    }

    private fun ensurePdfExtensionIfHeaderMatches(cacheDir: File, file: File): File {
        if (!file.extension.equals("pdf", ignoreCase = true) && startsWithPdfHeader(file)) {
            val pdfFile = File(cacheDir, "doc_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.pdf")
            if (file.renameTo(pdfFile)) {
                return pdfFile
            }
        }
        return file
    }

    private fun startsWithPdfHeader(file: File): Boolean {
        return try {
            val header = ByteArray(5)
            val read = FileInputStream(file).use { it.read(header) }
            read >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "%PDF"
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Copies multiple URIs into cache, failing clearly if any copy produces nothing.
     */
    fun copyUrisToCache(
        context: Context,
        uris: List<Uri>,
        isPdfHint: Boolean = false
    ): List<File> {
        if (uris.isEmpty()) {
            throw IOException("No files were selected.")
        }
        return uris.map { uri -> copyUriToCache(context, uri, isPdfHint) }
    }

    /**
     * Deletes all temporary files in import_cache and camera_photos, returning bytes freed.
     */
    fun clearImportCache(context: Context): Long {
        var freedBytes = 0L
        listOf(
            File(context.cacheDir, IMPORT_CACHE_DIR),
            File(context.cacheDir, "camera_photos")
        ).forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { child ->
                    freedBytes += deleteRecursivelyAndCount(child)
                }
            }
        }
        return freedBytes
    }

    private fun deleteRecursivelyAndCount(file: File): Long {
        var bytes = 0L
        if (file.isDirectory) {
            file.listFiles()?.forEach { bytes += deleteRecursivelyAndCount(it) }
        } else if (file.isFile) {
            bytes += file.length()
        }
        runCatching { file.delete() }
        return bytes
    }
}

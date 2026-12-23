package com.example.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ImportedReferenceImage(
    val relativePath: String,
    val sha256: String,
    val wasDeduplicated: Boolean
)

/**
 * Manages internal storage for subject Reference / Formula Sheet images under `filesDir/reference_sheets/`.
 * Stores relative paths (`reference_sheets/ref_...jpg`), compresses up to 2400px width at JPEG 85,
 * and deduplicates identical encoded images via SHA-256 so the same image is never stored twice.
 */
object ReferenceSheetStorage {

    const val REFERENCE_SHEETS_DIR = "reference_sheets"
    const val MAX_WIDTH_PX = 2400
    const val JPEG_QUALITY = 85

    fun getSheetsDir(context: Context): File {
        return File(context.filesDir, REFERENCE_SHEETS_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    fun resolveSheetFile(context: Context, relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        val cleaned = relativePath.trim().removePrefix("/")
        if (cleaned.isBlank()) return null
        val filesRoot = context.filesDir
        val candidate = if (cleaned.contains('/')) {
            File(filesRoot, cleaned)
        } else {
            File(getSheetsDir(context), cleaned)
        }
        return runCatching {
            val rootCanonical = filesRoot.canonicalPath
            val candidateCanonical = candidate.canonicalPath
            if (candidateCanonical.startsWith(rootCanonical + File.separator)) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    fun importImageFromUri(context: Context, sourceUri: Uri): Result<ImportedReferenceImage> {
        return runCatching {
            val sheetsDir = getSheetsDir(context)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Could not open selected image.")
            // Returns null by design when only measuring, so the result is ignored.
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Could not decode selected image.")
            }

            var sampleSize = 1
            while ((bounds.outWidth / (sampleSize * 2)) >= MAX_WIDTH_PX &&
                (bounds.outHeight / (sampleSize * 2)) >= MAX_WIDTH_PX
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Unable to read selected image.")

            val rotated = try {
                val deg = ImageProcessingUtils.getExifOrientationDegrees(context, sourceUri)
                ImageProcessingUtils.rotateBitmap(decoded, deg)
            } catch (_: Throwable) {
                decoded
            }
            if (rotated !== decoded && !decoded.isRecycled) decoded.recycle()

            val prepared = ImageProcessingUtils.downscaleWidthIfLarger(rotated, MAX_WIDTH_PX)
            if (prepared !== rotated && !rotated.isRecycled) rotated.recycle()

            val bytes = try {
                val byteStream = ByteArrayOutputStream()
                val ok = prepared.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, byteStream)
                if (!ok || byteStream.size() <= 0) {
                    throw IllegalStateException("JPEG compression failed.")
                }
                byteStream.toByteArray()
            } finally {
                if (!prepared.isRecycled) prepared.recycle()
            }

            val sha256 = ImageProcessingUtils.computeSha256(bytes)
            val existingMatch = StorageManager.findExistingByHash(
                dir = sheetsDir,
                expectedSize = bytes.size.toLong(),
                sha256 = sha256
            )
            if (existingMatch != null) {
                return@runCatching ImportedReferenceImage(
                    relativePath = "$REFERENCE_SHEETS_DIR/${existingMatch.name}",
                    sha256 = sha256,
                    wasDeduplicated = true
                )
            }

            val fileName = "ref_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
            val outFile = File(sheetsDir, fileName)
            try {
                FileOutputStream(outFile).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
            } catch (t: Throwable) {
                runCatching { outFile.delete() }
                throw t
            }

            if (!outFile.exists() || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                throw IllegalStateException("Saved reference sheet file was empty.")
            }

            ImportedReferenceImage(
                relativePath = "$REFERENCE_SHEETS_DIR/$fileName",
                sha256 = sha256,
                wasDeduplicated = false
            )
        }
    }

    fun decodeSampledBitmap(
        context: Context,
        relativePath: String,
        maxWidthPx: Int = MAX_WIDTH_PX
    ): Bitmap? {
        val file = resolveSheetFile(context, relativePath) ?: return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            val safeMax = maxWidthPx.coerceAtLeast(120)
            while ((bounds.outWidth / sampleSize) > safeMax * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }
}

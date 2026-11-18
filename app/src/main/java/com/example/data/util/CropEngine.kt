package com.example.data.util

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class SavedCropResult(
    val filePath: String,
    val sha256Hash: String
)

object CropEngine {

    /**
     * Saves a bitmap as high-quality WebP in private internal storage and computes SHA-256 hash.
     */
    fun saveCropToWebP(
        targetDir: File,
        bitmap: Bitmap,
        prefix: String
    ): SavedCropResult? {
        return try {
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }

            // Cap longest side at 4000px for single-image saves
            val longestSide = max(bitmap.width, bitmap.height)
            val preparedBitmap = if (longestSide > 4000) {
                val scale = 4000f / longestSide
                val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
            } else {
                bitmap
            }

            val fileName = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
            val file = File(targetDir, fileName)

            val byteStream = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            preparedBitmap.compress(Bitmap.CompressFormat.WEBP, 95, byteStream)
            val bytes = byteStream.toByteArray()

            FileOutputStream(file).use { out ->
                out.write(bytes)
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(bytes)
            val hashHex = hashBytes.joinToString("") { "%02x".format(it) }

            SavedCropResult(
                filePath = file.absolutePath,
                sha256Hash = hashHex
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Backward-compatible helper that delegates to WebP storage.
     */
    fun saveCropToInternalStorage(
        targetDir: File,
        bitmap: Bitmap,
        prefix: String
    ): String? {
        return saveCropToWebP(targetDir, bitmap, prefix)?.filePath
    }
}

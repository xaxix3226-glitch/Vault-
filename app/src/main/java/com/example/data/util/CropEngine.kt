package com.example.data.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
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
     * Crops a rectangular portion of a bitmap based on normalized (0f..1f) coordinates.
     */
    fun cropRectangle(
        source: Bitmap,
        normalizedRect: ComposeRect
    ): Bitmap? {
        return try {
            val left = (normalizedRect.left * source.width).toInt().coerceIn(0, source.width - 1)
            val top = (normalizedRect.top * source.height).toInt().coerceIn(0, source.height - 1)
            val right = (normalizedRect.right * source.width).toInt().coerceIn(left + 1, source.width)
            val bottom = (normalizedRect.bottom * source.height).toInt().coerceIn(top + 1, source.height)

            val width = right - left
            val height = bottom - top

            if (width <= 0 || height <= 0) return null

            Bitmap.createBitmap(source, left, top, width, height)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Crops a freehand lasso outline:
     * - Maps normalized points to bitmap dimensions.
     * - Closes the path.
     * - Fills outside the path with white.
     * - Trims bitmap to the path's bounding box.
     */
    fun cropLasso(
        source: Bitmap,
        normalizedPoints: List<Offset>
    ): Bitmap? {
        if (normalizedPoints.size < 3) return null
        return try {
            val path = Path()
            val first = normalizedPoints.first()
            path.moveTo(first.x * source.width, first.y * source.height)

            for (i in 1 until normalizedPoints.size) {
                val pt = normalizedPoints[i]
                path.lineTo(pt.x * source.width, pt.y * source.height)
            }
            path.close()

            val boundsF = RectF()
            path.computeBounds(boundsF, true)

            val left = boundsF.left.toInt().coerceIn(0, source.width - 1)
            val top = boundsF.top.toInt().coerceIn(0, source.height - 1)
            val right = boundsF.right.toInt().coerceIn(left + 1, source.width)
            val bottom = boundsF.bottom.toInt().coerceIn(top + 1, source.height)

            val width = right - left
            val height = bottom - top

            if (width <= 0 || height <= 0) return null

            // Create target bitmap with white background
            val croppedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(croppedBitmap)
            canvas.drawColor(Color.WHITE)

            // Clip to lasso path offset by bounds
            canvas.save()
            canvas.translate(-left.toFloat(), -top.toFloat())
            canvas.clipPath(path)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val srcRect = Rect(0, 0, source.width, source.height)
            val dstRect = Rect(0, 0, source.width, source.height)
            canvas.drawBitmap(source, srcRect, dstRect, paint)
            canvas.restore()

            croppedBitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Saves a cropped bitmap as high-quality lossless/compact WebP in private internal storage.
     * Caps longest side at 4000px so text stays sharp while preventing memory overload.
     * Computes SHA-256 hash for duplicate crop detection.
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

            // Cap longest side at 4000px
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

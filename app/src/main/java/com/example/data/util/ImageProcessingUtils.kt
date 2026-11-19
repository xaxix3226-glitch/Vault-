package com.example.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

enum class EnhanceFilter {
    ORIGINAL,
    ENHANCE,
    BLACK_AND_WHITE
}

data class QuadPoints(
    val topLeft: PointF = PointF(0.05f, 0.05f),
    val topRight: PointF = PointF(0.95f, 0.05f),
    val bottomRight: PointF = PointF(0.95f, 0.95f),
    val bottomLeft: PointF = PointF(0.05f, 0.95f)
)

data class ImagePage(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val initialExifRotation: Int = 0,
    val manualRotationDegrees: Int = 0,
    val filter: EnhanceFilter = EnhanceFilter.ORIGINAL,
    val brightness: Float = 0f, // -100f to +100f
    val contrast: Float = 0f,   // -100f to +100f
    val perspectiveQuad: QuadPoints? = null,
    val isScreenshot: Boolean = false,
    val isAutoTrimmed: Boolean = false
) {
    val totalRotation: Int
        get() = (initialExifRotation + manualRotationDegrees) % 360
}

object ImageProcessingUtils {

    /**
     * Reads EXIF orientation from an image URI and returns rotation degrees (0, 90, 180, 270).
     */
    fun getExifOrientationDegrees(context: Context, uri: Uri): Int {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            inputStream?.use { stream ->
                val exifInterface = ExifInterface(stream)
                when (exifInterface.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Exception) {
            0
        }
    }

    /**
     * Checks if an image is likely a device screenshot based on filename or aspect ratio.
     */
    fun isScreenshotUri(uri: Uri, width: Int, height: Int): Boolean {
        val uriStr = uri.toString().lowercase()
        val pathSegment = uri.lastPathSegment?.lowercase() ?: ""
        val matchesName = uriStr.contains("screenshot") || uriStr.contains("screen_shot") ||
            uriStr.contains("screencap") || pathSegment.contains("screenshot")

        if (matchesName) return true
        if (width > 0 && height > 0) {
            val ratio = max(width, height).toFloat() / kotlin.math.min(width, height).toFloat()
            // Typical mobile screen aspect ratios: 16:9 (1.78) to 22:9 (2.44)
            return ratio in 1.70f..2.55f
        }
        return false
    }

    /**
     * Trims standard status bar (~3.5%) and navigation bar (~5%) from a screenshot bitmap.
     */
    fun autoTrimScreenshot(source: Bitmap): Bitmap {
        val isPortrait = source.height >= source.width
        return try {
            if (isPortrait) {
                val trimTop = (source.height * 0.038f).roundToInt().coerceAtLeast(0)
                val trimBottom = (source.height * 0.052f).roundToInt().coerceAtLeast(0)
                val newHeight = source.height - trimTop - trimBottom
                if (newHeight > 100) {
                    Bitmap.createBitmap(source, 0, trimTop, source.width, newHeight)
                } else {
                    source
                }
            } else {
                val trimSides = (source.width * 0.04f).roundToInt().coerceAtLeast(0)
                val newWidth = source.width - (trimSides * 2)
                if (newWidth > 100) {
                    Bitmap.createBitmap(source, trimSides, 0, newWidth, source.height)
                } else {
                    source
                }
            }
        } catch (e: Exception) {
            source
        }
    }

    /**
     * Rotates a bitmap by specified degrees (0, 90, 180, 270).
     */
    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return source
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Warps 4 quadrilateral corner points (normalized 0f..1f) to flatten a photographed page.
     */
    fun warpQuadToRect(source: Bitmap, quad: QuadPoints): Bitmap {
        return try {
            val w = source.width.toFloat()
            val h = source.height.toFloat()

            val src = floatArrayOf(
                quad.topLeft.x * w, quad.topLeft.y * h,
                quad.topRight.x * w, quad.topRight.y * h,
                quad.bottomRight.x * w, quad.bottomRight.y * h,
                quad.bottomLeft.x * w, quad.bottomLeft.y * h
            )

            // Compute output dimensions based on average width and height of the quad
            val topWidth = hypot(src[2] - src[0], src[3] - src[1])
            val bottomWidth = hypot(src[4] - src[6], src[5] - src[7])
            val avgWidth = max(topWidth, bottomWidth).roundToInt().coerceIn(200, 4000)

            val leftHeight = hypot(src[6] - src[0], src[7] - src[1])
            val rightHeight = hypot(src[4] - src[2], src[5] - src[3])
            val avgHeight = max(leftHeight, rightHeight).roundToInt().coerceIn(200, 4000)

            val dst = floatArrayOf(
                0f, 0f,
                avgWidth.toFloat(), 0f,
                avgWidth.toFloat(), avgHeight.toFloat(),
                0f, avgHeight.toFloat()
            )

            val matrix = Matrix()
            matrix.setPolyToPoly(src, 0, dst, 0, 4)

            val warped = Bitmap.createBitmap(avgWidth, avgHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(warped)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, matrix, paint)
            warped
        } catch (e: Exception) {
            e.printStackTrace()
            source
        }
    }

    /**
     * Applies enhancement filters (Enhance, Black & White) and brightness/contrast sliders.
     */
    fun applyEnhancements(
        source: Bitmap,
        filter: EnhanceFilter,
        brightness: Float, // -100 to 100
        contrast: Float    // -100 to 100
    ): Bitmap {
        if (filter == EnhanceFilter.ORIGINAL && brightness == 0f && contrast == 0f) {
            return source
        }

        return try {
            val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            val cm = ColorMatrix()

            when (filter) {
                EnhanceFilter.ORIGINAL -> {
                    // Start identity
                }
                EnhanceFilter.ENHANCE -> {
                    // Brighten shadows, boost contrast slightly for textbook clarity
                    val contrastScale = 1.35f
                    val translate = (-0.5f * contrastScale + 0.5f) * 255f + 15f
                    cm.set(
                        floatArrayOf(
                            contrastScale, 0f, 0f, 0f, translate,
                            0f, contrastScale, 0f, 0f, translate,
                            0f, 0f, contrastScale, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                }
                EnhanceFilter.BLACK_AND_WHITE -> {
                    // High-contrast B&W text threshold
                    cm.setSaturation(0f)
                    val bwContrast = 2.4f
                    val translate = (-0.5f * bwContrast + 0.5f) * 255f + 25f
                    val highContrastMatrix = ColorMatrix(
                        floatArrayOf(
                            bwContrast, 0f, 0f, 0f, translate,
                            0f, bwContrast, 0f, 0f, translate,
                            0f, 0f, bwContrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    cm.postConcat(highContrastMatrix)
                }
            }

            // User brightness slider adjustment (-100..100 -> translate -100..100)
            if (brightness != 0f) {
                val bMatrix = ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, brightness * 1.2f,
                        0f, 1f, 0f, 0f, brightness * 1.2f,
                        0f, 0f, 1f, 0f, brightness * 1.2f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(bMatrix)
            }

            // User contrast slider adjustment (-100..100 -> scale 0.5..2.5)
            if (contrast != 0f) {
                val cScale = if (contrast > 0) 1f + (contrast / 50f) else 1f + (contrast / 150f)
                val cTranslate = (-0.5f * cScale + 0.5f) * 255f
                val cMatrix = ColorMatrix(
                    floatArrayOf(
                        cScale, 0f, 0f, 0f, cTranslate,
                        0f, cScale, 0f, 0f, cTranslate,
                        0f, 0f, cScale, 0f, cTranslate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                cm.postConcat(cMatrix)
            }

            paint.colorFilter = ColorMatrixColorFilter(cm)
            canvas.drawBitmap(source, 0f, 0f, paint)
            output
        } catch (e: Exception) {
            source
        }
    }

    /**
     * Saves a crop as high-quality lossless/compact WebP capped at 4000px longest side.
     * Computes SHA-256 hash for duplicate detection.
     * Returns Pair(absolutePath, sha256HexHash).
     */
    fun saveCropToWebPWithHash(
        targetDir: File,
        bitmap: Bitmap,
        prefix: String
    ): Pair<String, String>? {
        return try {
            if (!targetDir.exists()) targetDir.mkdirs()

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
            // Android API supports WEBP format universally
            @Suppress("DEPRECATION")
            preparedBitmap.compress(Bitmap.CompressFormat.WEBP, 95, byteStream)
            val bytes = byteStream.toByteArray()

            FileOutputStream(file).use { out ->
                out.write(bytes)
            }

            // Compute SHA-256 hash
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(bytes)
            val hashHex = hashBytes.joinToString("") { "%02x".format(it) }

            Pair(file.absolutePath, hashHex)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Computes the SHA-256 hash of an existing file.
     */
    fun computeFileSha256(filePath: String): String? {
        return try {
            val file = File(filePath)
            if (!file.exists()) return null
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Auto-suggests the next question label based on previous label or standard pattern.
     * e.g., "Q2.1" -> "Q2.2", "Q1" -> "Q2", "Q2c" -> "Q2d", "Question 3" -> "Question 4"
     */
    fun suggestNextLabel(previousLabel: String?, totalSavedInTopic: Int = 0): String {
        if (previousLabel.isNullOrBlank()) {
            return "Q${totalSavedInTopic + 1}"
        }

        val trimmed = previousLabel.trim()

        // 1. Match sub-index patterns like "Q2.1" or "Paper 1 - Q3.4"
        val subIndexRegex = Regex("^(.*\\b[A-Za-z]?\\d+\\.)(\\d+)(\\s*)$")
        val subMatch = subIndexRegex.matchEntire(trimmed)
        if (subMatch != null) {
            val prefix = subMatch.groupValues[1]
            val number = subMatch.groupValues[2].toIntOrNull() ?: 1
            val suffix = subMatch.groupValues[3]
            return "$prefix${number + 1}$suffix"
        }

        // 2. Match trailing letter after digits e.g. "Q1a" -> "Q1b", "Question 2b" -> "Question 2c"
        val letterSuffixRegex = Regex("^(.*\\d+)([a-yA-Y])(\\s*)$")
        val letterMatch = letterSuffixRegex.matchEntire(trimmed)
        if (letterMatch != null) {
            val prefix = letterMatch.groupValues[1]
            val lastChar = letterMatch.groupValues[2].first()
            val suffix = letterMatch.groupValues[3]
            return "$prefix${lastChar + 1}$suffix"
        }

        // 3. Match trailing number e.g. "Q12" or "Question 4"
        val trailingNumberRegex = Regex("^(.*?)(\\d+)(\\s*)$")
        val match = trailingNumberRegex.matchEntire(trimmed)
        if (match != null) {
            val prefix = match.groupValues[1]
            val number = match.groupValues[2].toLongOrNull() ?: 1L
            val suffix = match.groupValues[3]
            return "$prefix${number + 1}$suffix"
        }

        return "$trimmed (next)"
    }

    /**
     * Crops a bitmap using normalized coordinates (0f..1f) from interactive box selection.
     */
    fun cropNormalizedRect(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 1 || h <= 1) return source

        val safeLeft = left.coerceIn(0f, 0.98f)
        val safeTop = top.coerceIn(0f, 0.98f)
        val safeRight = right.coerceIn(safeLeft + 0.02f, 1f)
        val safeBottom = bottom.coerceIn(safeTop + 0.02f, 1f)

        if (safeLeft <= 0.002f && safeTop <= 0.002f && safeRight >= 0.998f && safeBottom >= 0.998f) {
            return source
        }

        return try {
            val pxLeft = (safeLeft * w).roundToInt().coerceIn(0, w - 2)
            val pxTop = (safeTop * h).roundToInt().coerceIn(0, h - 2)
            val pxRight = (safeRight * w).roundToInt().coerceIn(pxLeft + 1, w)
            val pxBottom = (safeBottom * h).roundToInt().coerceIn(pxTop + 1, h)
            val cropW = (pxRight - pxLeft).coerceAtLeast(1)
            val cropH = (pxBottom - pxTop).coerceAtLeast(1)
            Bitmap.createBitmap(source, pxLeft, pxTop, cropW, cropH)
        } catch (_: Exception) {
            source
        }
    }

    /**
     * Auto-trims blank white/near-white margins at top, bottom, left, and right of a bitmap.
     * Scans every pixel so thin lines/fraction bars at edges are never clipped.
     */
    fun trimWhiteMargins(
        source: Bitmap,
        whiteThreshold: Int = 242,
        paddingPx: Int = 10
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 24 || h < 24) return source

        return try {
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1

            var y = 0
            while (y < h) {
                val rowOffset = y * w
                var x = 0
                while (x < w) {
                    val px = pixels[rowOffset + x]
                    val a = (px ushr 24) and 0xFF
                    if (a > 20) {
                        val r = (px ushr 16) and 0xFF
                        val g = (px ushr 8) and 0xFF
                        val b = px and 0xFF
                        if (r < whiteThreshold || g < whiteThreshold || b < whiteThreshold) {
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                    x++
                }
                y++
            }

            if (maxX < minX || maxY < minY) {
                return source
            }

            val left = (minX - paddingPx).coerceIn(0, w - 1)
            val top = (minY - paddingPx).coerceIn(0, h - 1)
            val right = (maxX + paddingPx + 1).coerceIn(left + 1, w)
            val bottom = (maxY + paddingPx + 1).coerceIn(top + 1, h)

            val cropW = right - left
            val cropH = bottom - top
            if (cropW < 16 || cropH < 16 || (left == 0 && top == 0 && cropW == w && cropH == h)) {
                return source
            }

            Bitmap.createBitmap(source, left, top, cropW, cropH)
        } catch (_: Exception) {
            source
        }
    }

    /**
     * Checks whether a bitmap is effectively black & white / grayscale (no meaningful colour).
     */
    fun isEffectivelyGrayscale(
        bitmap: Bitmap,
        sampleStep: Int = 4,
        colorTolerance: Int = 18,
        maxColoredFraction: Float = 0.005f
    ): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false

        return try {
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            var sampled = 0
            var colored = 0

            var y = 0
            while (y < h) {
                val rowOffset = y * w
                var x = 0
                while (x < w) {
                    val px = pixels[rowOffset + x]
                    val a = (px ushr 24) and 0xFF
                    if (a > 20) {
                        sampled++
                        val r = (px ushr 16) and 0xFF
                        val g = (px ushr 8) and 0xFF
                        val b = px and 0xFF
                        val diffRG = kotlin.math.abs(r - g)
                        val diffGB = kotlin.math.abs(g - b)
                        val diffRB = kotlin.math.abs(r - b)
                        if (max(diffRG, max(diffGB, diffRB)) > colorTolerance) {
                            colored++
                        }
                    }
                    x += sampleStep
                }
                y += sampleStep
            }

            if (sampled == 0) return true
            (colored.toFloat() / sampled.toFloat()) <= maxColoredFraction
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Converts a bitmap cleanly to pure luminance grayscale (R=G=B) in ARGB_8888 so WebP drops chroma planes safely.
     */
    fun toGrayscaleBitmap(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        return try {
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val px = pixels[i]
                val a = (px ushr 24) and 0xFF
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val lum = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
                val outAlpha = if (a > 0) a else 255
                pixels[i] = (outAlpha shl 24) or (lum shl 16) or (lum shl 8) or lum
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        } catch (_: Exception) {
            source
        }
    }

    /**
     * Downscales width proportionally if wider than [maxWidthPx]. Never upscales small images.
     */
    fun downscaleWidthIfLarger(
        source: Bitmap,
        maxWidthPx: Int = StorageSettings.TARGET_MAX_WIDTH_PX
    ): Bitmap {
        if (source.width <= maxWidthPx || maxWidthPx <= 0) return source
        val ratio = maxWidthPx.toFloat() / source.width.toFloat()
        val targetH = (source.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidthPx, targetH, true)
    }

    /**
     * Compresses [bitmap] to lossy WebP bytes at [quality], automatically converting
     * monochrome/B&W pages to grayscale before encoding to save significant space.
     */
    fun compressToWebPBytes(
        bitmap: Bitmap,
        quality: Int = CompressionQuality.BALANCED.webpQuality,
        optimizeGrayscale: Boolean = true
    ): ByteArray {
        val safeArgbSource = if (bitmap.config != Bitmap.Config.ARGB_8888) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
        } else {
            bitmap
        }
        val grayscaleCopy = if (optimizeGrayscale && isEffectivelyGrayscale(safeArgbSource)) {
            toGrayscaleBitmap(safeArgbSource)
        } else {
            null
        }
        val target = grayscaleCopy ?: safeArgbSource
        val clampedQuality = quality.coerceIn(1, 100)
        return try {
            val byteStream = ByteArrayOutputStream()
            val primaryFormat = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            val ok = target.compress(primaryFormat, clampedQuality, byteStream)
            if (!ok || byteStream.size() == 0) {
                byteStream.reset()
                @Suppress("DEPRECATION")
                val fallbackOk = target.compress(Bitmap.CompressFormat.WEBP, clampedQuality, byteStream)
                if (!fallbackOk || byteStream.size() == 0) {
                    throw IllegalStateException("WebP encoder produced empty output for ${target.width}x${target.height} bitmap.")
                }
            }
            byteStream.toByteArray()
        } finally {
            if (grayscaleCopy != null && grayscaleCopy !== safeArgbSource && !grayscaleCopy.isRecycled) {
                grayscaleCopy.recycle()
            }
            if (safeArgbSource !== bitmap && !safeArgbSource.isRecycled) {
                safeArgbSource.recycle()
            }
        }
    }

    fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

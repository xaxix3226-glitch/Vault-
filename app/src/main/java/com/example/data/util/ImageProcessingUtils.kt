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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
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
     * Normalized vertical band [0f..1f] representing a protected text line or visual region.
     */
    data class PageBand(
        val top: Float,
        val bottom: Float
    )

    /**
     * Result of computing outer trim margins for a page or cropped slice via [trimWhiteMargins] / [computeTrimBounds].
     */
    data class TrimBounds(
        val leftPx: Int,
        val topPx: Int,
        val rightPx: Int,
        val bottomPx: Int,
        val topFraction: Float,
        val bottomFraction: Float,
        val isUncertain: Boolean = false,
        val uncertainReason: String? = null
    )

    /**
     * Returns true only for real dark ink (or clearly saturated diagram/annotation color),
     * ignoring white backgrounds and light-grey watermarks.
     */
    fun isDarkInkPixel(
        px: Int,
        darkThreshold: Int = 175,
        chromaThreshold: Int = 45
    ): Boolean {
        val a = (px ushr 24) and 0xFF
        if (a <= 40) return false
        val r = (px ushr 16) and 0xFF
        val g = (px ushr 8) and 0xFF
        val b = px and 0xFF
        val lum = (r * 299 + g * 587 + b * 114) / 1000
        if (lum <= darkThreshold) return true
        val cMax = max(r, max(g, b))
        val cMin = min(r, min(g, b))
        return (cMax - cMin) >= chromaThreshold && lum < 225
    }

    /**
     * Computes outer trim bounds using dark-pixel ink detection (ignoring light grey watermarks),
     * known line/visual-region positions ([protectedBands]), optional start/end limits, and
     * header/footer exclusion bands. Never trims internal gaps.
     *
     * When [enforceSafetyCheck] is true and trimming would cut into protected content, remove
     * more than a small fraction of non-junk ink inside the allowed question window, or produce
     * an implausibly small region, returns untrimmed bounds with `isUncertain = true` and
     * `uncertainReason = "Check trim"`.
     */
    fun computeTrimBounds(
        source: Bitmap,
        whiteThreshold: Int = 242,
        paddingPx: Int = 12,
        darkThreshold: Int = 175,
        minAllowedTopFraction: Float = 0f,
        maxAllowedBottomFraction: Float = 1f,
        excludedHeaderBottomFraction: Float = 0f,
        excludedFooterTopFraction: Float = 1f,
        protectedBands: List<PageBand> = emptyList(),
        enforceSafetyCheck: Boolean = false
    ): TrimBounds {
        val w = source.width
        val h = source.height
        val fullBounds = TrimBounds(0, 0, w, h, 0f, 1f)
        if (w < 24 || h < 24) return fullBounds

        val safeDarkThreshold = min(darkThreshold, whiteThreshold - 1).coerceIn(60, 235)
        val safePadding = paddingPx.coerceAtLeast(0)

        return try {
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            val rowInkCounts = IntArray(h)
            val rowMinX = IntArray(h) { w }
            val rowMaxX = IntArray(h) { -1 }

            var y = 0
            while (y < h) {
                val rowOffset = y * w
                var count = 0
                var rMinX = w
                var rMaxX = -1
                var x = 0
                while (x < w) {
                    val px = pixels[rowOffset + x]
                    if (isDarkInkPixel(px, darkThreshold = safeDarkThreshold)) {
                        count++
                        if (x < rMinX) rMinX = x
                        if (x > rMaxX) rMaxX = x
                    }
                    x++
                }
                rowInkCounts[y] = count
                rowMinX[y] = rMinX
                rowMaxX[y] = rMaxX
                y++
            }

            // Use small minimum dark-pixel count per row for full-width scans to skip single-pixel specks,
            // while still preserving thin fraction bars, diagram borders, and "[10]" marks.
            val minInkPerRow = if (w >= 300) 2 else 1

            val effectiveMinTopFrac = max(minAllowedTopFraction.coerceIn(0f, 1f), excludedHeaderBottomFraction.coerceIn(0f, 1f))
            val effectiveMaxBottomFrac = min(maxAllowedBottomFraction.coerceIn(0f, 1f), excludedFooterTopFraction.coerceIn(0f, 1f))
            val hasWindowConstraint = effectiveMinTopFrac > 0.001f || effectiveMaxBottomFrac < 0.999f

            val searchTopPx = floor(effectiveMinTopFrac * h).toInt().coerceIn(0, h - 1)
            val searchBottomPx = (ceil(effectiveMaxBottomFrac * h).toInt() - 1).coerceIn(0, h - 1)

            if (hasWindowConstraint && searchBottomPx <= searchTopPx + 12) {
                return if (enforceSafetyCheck) {
                    TrimBounds(0, 0, w, h, 0f, 1f, isUncertain = true, uncertainReason = "Check trim")
                } else {
                    fullBounds
                }
            }

            // Find outer dark-ink rows inside the allowed window (never removes internal gaps)
            val rowHasContent = BooleanArray(h)
            var minInkY = -1
            var maxInkY = -1
            var minX = w
            var maxX = -1
            var totalWindowInk = 0L

            for (row in searchTopPx..searchBottomPx) {
                val c = rowInkCounts[row]
                val hasContent = c >= minInkPerRow || (c >= 1 && (
                    (row > searchTopPx && rowInkCounts[row - 1] >= minInkPerRow) ||
                        (row < searchBottomPx && rowInkCounts[row + 1] >= minInkPerRow)
                    ))
                rowHasContent[row] = hasContent
                if (hasContent) {
                    totalWindowInk += c.toLong()
                    if (minInkY == -1) minInkY = row
                    maxInkY = row
                    if (rowMinX[row] < minX) minX = rowMinX[row]
                    if (rowMaxX[row] > maxX) maxX = rowMaxX[row]
                }
            }

            // Incorporate protected PDF/OCR line boxes and visual regions (diagrams, tables, "[10]" marks)
            val validProtected = protectedBands
                .filter { it.bottom > it.top && it.bottom > 0f && it.top < 1f }
            val protectedTopPx = if (validProtected.isNotEmpty()) {
                validProtected.minOf { floor(it.top.coerceIn(0f, 1f) * h).toInt() }.coerceIn(0, h - 1)
            } else -1
            val protectedBottomPx = if (validProtected.isNotEmpty()) {
                validProtected.maxOf { ceil(it.bottom.coerceIn(0f, 1f) * h).toInt() - 1 }.coerceIn(0, h - 1)
            } else -1

            if (minInkY == -1 || maxInkY == -1) {
                if (validProtected.isNotEmpty() || hasWindowConstraint) {
                    val safeTopPx = when {
                        protectedTopPx >= 0 -> (min(protectedTopPx, searchBottomPx) - safePadding)
                            .coerceAtLeast(floor(excludedHeaderBottomFraction.coerceIn(0f, 1f) * h).toInt())
                            .coerceIn(0, h - 1)
                        else -> searchTopPx
                    }
                    val safeBottomPx = when {
                        protectedBottomPx >= 0 -> (max(protectedBottomPx, searchTopPx) + safePadding + 1)
                            .coerceAtMost(ceil(excludedFooterTopFraction.coerceIn(0f, 1f) * h).toInt())
                            .coerceIn(safeTopPx + 1, h)
                        else -> (searchBottomPx + 1).coerceIn(safeTopPx + 1, h)
                    }
                    val fallbackTopFrac = (safeTopPx.toFloat() / h.toFloat()).coerceIn(0f, 0.985f)
                    val fallbackBottomFrac = (safeBottomPx.toFloat() / h.toFloat()).coerceIn((fallbackTopFrac + 0.01f).coerceAtMost(1f), 1f)
                    return TrimBounds(
                        leftPx = 0,
                        topPx = safeTopPx,
                        rightPx = w,
                        bottomPx = safeBottomPx,
                        topFraction = fallbackTopFrac,
                        bottomFraction = fallbackBottomFrac,
                        isUncertain = false,
                        uncertainReason = null
                    )
                }
                // Truly blank/unreadable scan with no PDF/OCR line positions
                return if (enforceSafetyCheck) {
                    TrimBounds(0, 0, w, h, 0f, 1f, isUncertain = true, uncertainReason = "Check trim")
                } else {
                    fullBounds
                }
            }

            val excludedHeaderPx = floor(excludedHeaderBottomFraction.coerceIn(0f, 1f) * h).toInt().coerceIn(0, h - 1)
            val excludedFooterPx = (ceil(excludedFooterTopFraction.coerceIn(0f, 1f) * h).toInt() - 1).coerceIn(0, h - 1)

            var contentTopPx = minInkY
            var contentBottomPx = maxInkY
            if (protectedTopPx >= 0 && protectedBottomPx >= protectedTopPx) {
                // Never clip protected question lines / diagrams / marks outside repeating header/footer junk
                val clampedProtTop = protectedTopPx.coerceAtLeast(excludedHeaderPx)
                val clampedProtBottom = protectedBottomPx.coerceAtMost(excludedFooterPx)
                if (clampedProtBottom >= clampedProtTop) {
                    contentTopPx = min(contentTopPx, clampedProtTop)
                    contentBottomPx = max(contentBottomPx, clampedProtBottom)
                }
            }

            val lowerTopFloor = if (minAllowedTopFraction > 0.001f) {
                max(0, floor(effectiveMinTopFrac * h).toInt() - safePadding)
            } else 0
            val upperBottomCap = if (maxAllowedBottomFraction < 0.999f) {
                min(h, ceil(effectiveMaxBottomFrac * h).toInt() + safePadding)
            } else h

            val top = (contentTopPx - safePadding).coerceIn(lowerTopFloor, h - 1)
            val bottom = (contentBottomPx + safePadding + 1).coerceIn(top + 1, upperBottomCap.coerceAtLeast(top + 1))
            val left = (minX - safePadding).coerceIn(0, w - 1)
            val right = (maxX + safePadding + 1).coerceIn(left + 1, w)

            if (enforceSafetyCheck) {
                // 1. Check if trimmed-out content rows INSIDE the allowed non-junk window still have meaningful dark ink
                var trimmedOutWindowInk = 0L
                val topLimit = min(top, searchBottomPx + 1)
                for (row in searchTopPx until topLimit) {
                    if (rowHasContent[row]) {
                        trimmedOutWindowInk += rowInkCounts[row].toLong()
                    }
                }
                val botStart = max(bottom, searchTopPx)
                for (row in botStart..searchBottomPx) {
                    if (rowHasContent[row]) {
                        trimmedOutWindowInk += rowInkCounts[row].toLong()
                    }
                }
                val cutInkFraction = if (totalWindowInk > 0L) {
                    trimmedOutWindowInk.toFloat() / totalWindowInk.toFloat()
                } else 0f

                // 2. Check if any protected question line/diagram/table outside repeating header/footer junk would be clipped
                val clipsProtectedTop = protectedTopPx >= 0 &&
                    protectedTopPx >= excludedHeaderPx &&
                    top > protectedTopPx + 2
                val clipsProtectedBottom = protectedBottomPx >= 0 &&
                    protectedBottomPx <= excludedFooterPx &&
                    bottom < protectedBottomPx - 2

                // 3. Check if the trimmed height collapsed into a tiny sliver (do NOT flag valid 1-2 line cuts)
                val protectedSpanPx = if (protectedTopPx >= 0 && protectedBottomPx >= protectedTopPx) {
                    protectedBottomPx - protectedTopPx + 1
                } else 0
                val collapsed = (bottom - top) < 18 && (validProtected.isNotEmpty() || totalWindowInk > w.toLong()) ||
                    (protectedSpanPx >= 36 && (bottom - top) < (protectedSpanPx * 0.6f).toInt())

                if (cutInkFraction > 0.03f || clipsProtectedTop || clipsProtectedBottom || collapsed) {
                    return TrimBounds(
                        leftPx = 0,
                        topPx = 0,
                        rightPx = w,
                        bottomPx = h,
                        topFraction = 0f,
                        bottomFraction = 1f,
                        isUncertain = true,
                        uncertainReason = "Check trim"
                    )
                }
            }

            val topFrac = (top.toFloat() / h.toFloat()).coerceIn(0f, 0.985f)
            val bottomFrac = (bottom.toFloat() / h.toFloat()).coerceIn((topFrac + 0.01f).coerceAtMost(1f), 1f)
            TrimBounds(
                leftPx = left,
                topPx = top,
                rightPx = right,
                bottomPx = bottom,
                topFraction = topFrac,
                bottomFraction = bottomFrac,
                isUncertain = false,
                uncertainReason = null
            )
        } catch (_: Exception) {
            if (enforceSafetyCheck) {
                TrimBounds(0, 0, w, h, 0f, 1f, isUncertain = true, uncertainReason = "Check trim")
            } else {
                fullBounds
            }
        }
    }

    /**
     * Auto-trims blank margins (ignoring light grey watermarks) at top, bottom, left, and right
     * of a bitmap while preserving a ~12px safety margin around dark ink and never removing
     * internal gaps.
     */
    fun trimWhiteMargins(
        source: Bitmap,
        whiteThreshold: Int = 242,
        paddingPx: Int = 12,
        darkThreshold: Int = 175,
        minAllowedTopFraction: Float = 0f,
        maxAllowedBottomFraction: Float = 1f,
        excludedHeaderBottomFraction: Float = 0f,
        excludedFooterTopFraction: Float = 1f,
        protectedBands: List<PageBand> = emptyList()
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 24 || h < 24) return source

        return try {
            val bounds = computeTrimBounds(
                source = source,
                whiteThreshold = whiteThreshold,
                paddingPx = paddingPx,
                darkThreshold = darkThreshold,
                minAllowedTopFraction = minAllowedTopFraction,
                maxAllowedBottomFraction = maxAllowedBottomFraction,
                excludedHeaderBottomFraction = excludedHeaderBottomFraction,
                excludedFooterTopFraction = excludedFooterTopFraction,
                protectedBands = protectedBands,
                enforceSafetyCheck = false
            )

            val cropW = bounds.rightPx - bounds.leftPx
            val cropH = bounds.bottomPx - bounds.topPx
            if (cropW < 16 || cropH < 16 ||
                (bounds.leftPx == 0 && bounds.topPx == 0 && cropW == w && cropH == h)
            ) {
                return source
            }

            Bitmap.createBitmap(source, bounds.leftPx, bounds.topPx, cropW, cropH)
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

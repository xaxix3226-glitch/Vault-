package com.example.data.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Stitches selected pages in exact tapped order into a single vertical strand:
 * - Renders/caps width at 1400px (never upscaling small images)
 * - Auto-trims blank white margins (top/bottom/left/right) on each page before stitching
 * - Auto-detects grayscale pages and optimizes them before lossy WebP compression
 * - Deduplicates identical WebP outputs via SHA-256 hash inside the vault directory
 */
object PageStitcher {

    private const val TAG = "PageStitcher"
    private const val DEFAULT_MAX_WIDTH_PX = StorageSettings.TARGET_MAX_WIDTH_PX // 1400px
    private const val DEFAULT_MAX_HEIGHT_PX = 8192
    private const val MAX_PIXEL_BUDGET = 14_000_000L
    private const val DEFAULT_GAP_PX = 4

    /**
     * Stitches pages from [renderer] in the exact order of [selectedPageIndices].
     * Trims blank white margins per page first, never upscales small images,
     * and applies optional user vertical trim ([topTrimFraction] .. [bottomTrimFraction]).
     */
    fun stitchFromRenderer(
        renderer: DocumentRenderer,
        selectedPageIndices: List<Int>,
        topTrimFraction: Float = 0f,
        bottomTrimFraction: Float = 1f,
        gapPx: Int = DEFAULT_GAP_PX,
        maxWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
        maxHeightPx: Int = DEFAULT_MAX_HEIGHT_PX,
        autoTrimMargins: Boolean = true
    ): Bitmap? {
        val orderedIndices = selectedPageIndices.distinct().filter { it in 0 until renderer.pageCount }
        if (orderedIndices.isEmpty()) return null

        val renderedPages = mutableListOf<Bitmap>()
        return try {
            for (idx in orderedIndices) {
                val rawBmp = renderer.renderPageForStitching(idx) ?: continue
                val trimmed = if (autoTrimMargins) {
                    val cropped = ImageProcessingUtils.trimWhiteMargins(rawBmp)
                    if (cropped !== rawBmp) rawBmp.recycle()
                    cropped
                } else {
                    rawBmp
                }
                val capped = if (trimmed.width > maxWidthPx) {
                    val down = ImageProcessingUtils.downscaleWidthIfLarger(trimmed, maxWidthPx)
                    if (down !== trimmed) trimmed.recycle()
                    down
                } else {
                    trimmed
                }
                renderedPages.add(capped)
            }

            if (renderedPages.isEmpty()) return null

            stitchBitmaps(
                bitmaps = renderedPages,
                topTrimFraction = topTrimFraction,
                bottomTrimFraction = bottomTrimFraction,
                gapPx = gapPx,
                maxWidthPx = maxWidthPx,
                maxHeightPx = maxHeightPx,
                autoTrimMargins = false // already trimmed above
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stitch pages", e)
            null
        } finally {
            renderedPages.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * Stitches an in-memory list of Bitmaps into one vertical strand.
     * Never upscales small images (uses rawMaxW capped at maxWidthPx).
     */
    fun stitchBitmaps(
        bitmaps: List<Bitmap>,
        topTrimFraction: Float = 0f,
        bottomTrimFraction: Float = 1f,
        gapPx: Int = DEFAULT_GAP_PX,
        maxWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
        maxHeightPx: Int = DEFAULT_MAX_HEIGHT_PX,
        autoTrimMargins: Boolean = false
    ): Bitmap? {
        if (bitmaps.isEmpty()) return null
        val prepared = mutableListOf<Bitmap>()
        val ownsPrepared = mutableListOf<Boolean>()
        return try {
            bitmaps.forEach { src ->
                if (autoTrimMargins) {
                    val trimmed = ImageProcessingUtils.trimWhiteMargins(src)
                    prepared.add(trimmed)
                    ownsPrepared.add(trimmed !== src)
                } else {
                    prepared.add(src)
                    ownsPrepared.add(false)
                }
            }

            val rawMaxW = prepared.maxOf { it.width }.coerceAtLeast(1)
            // Never upscale wider than rawMaxW, and cap at maxWidthPx (1400px)
            var targetWidth = min(rawMaxW, maxWidthPx).coerceAtLeast(1)

            fun calcFullHeight(w: Int): Int {
                val sumH = prepared.sumOf { bmp ->
                    val ratio = w.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                    (bmp.height * ratio).roundToInt().coerceAtLeast(1)
                }
                val gaps = if (prepared.size > 1) (prepared.size - 1) * gapPx else 0
                return sumH + gaps
            }

            var fullHeight = calcFullHeight(targetWidth)
            val safeTop = topTrimFraction.coerceIn(0f, 0.9f)
            val safeBottom = bottomTrimFraction.coerceIn(safeTop + 0.05f, 1f)
            val trimmedFrac = (safeBottom - safeTop).coerceIn(0.05f, 1f)

            var estHeight = (fullHeight * trimmedFrac).roundToInt().coerceAtLeast(1)
            if (estHeight > maxHeightPx) {
                val scaleDown = maxHeightPx.toFloat() / estHeight.toFloat()
                targetWidth = (targetWidth * scaleDown).roundToInt().coerceAtLeast(1)
                fullHeight = calcFullHeight(targetWidth)
                estHeight = (fullHeight * trimmedFrac).roundToInt().coerceAtLeast(1)
            }

            val totalPixels = targetWidth.toLong() * estHeight.toLong()
            if (totalPixels > MAX_PIXEL_BUDGET) {
                val scaleDown = kotlin.math.sqrt(MAX_PIXEL_BUDGET.toDouble() / totalPixels.toDouble()).toFloat()
                targetWidth = (targetWidth * scaleDown).roundToInt().coerceAtLeast(1)
                fullHeight = calcFullHeight(targetWidth)
            }

            val trimStartY = (fullHeight * safeTop).roundToInt().coerceIn(0, (fullHeight - 1).coerceAtLeast(0))
            val trimEndY = (fullHeight * safeBottom).roundToInt().coerceIn(trimStartY + 1, fullHeight)
            val outputHeight = (trimEndY - trimStartY).coerceIn(1, maxHeightPx)

            val output = Bitmap.createBitmap(targetWidth, outputHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            canvas.drawColor(Color.WHITE)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            var currentY = 0
            prepared.forEachIndexed { idx, bmp ->
                val ratio = targetWidth.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                val scaledH = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
                val dstTop = currentY - trimStartY
                val dstBottom = dstTop + scaledH
                if (dstBottom > 0 && dstTop < outputHeight) {
                    canvas.drawBitmap(
                        bmp,
                        Rect(0, 0, bmp.width, bmp.height),
                        Rect(0, dstTop, targetWidth, dstBottom),
                        paint
                    )
                }
                currentY += scaledH + if (idx < prepared.lastIndex) gapPx else 0
            }

            output
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stitch bitmap list", e)
            null
        } finally {
            prepared.forEachIndexed { idx, bmp ->
                if (ownsPrepared[idx] && !bmp.isRecycled) bmp.recycle()
            }
        }
    }

    /**
     * Saves a stitched strand bitmap as lossy WebP inside [targetDir] at [quality],
     * automatically converting B&W pages to grayscale and reusing any identical existing file by SHA-256.
     */
    fun saveStrandToWebP(
        targetDir: File,
        bitmap: Bitmap,
        prefix: String,
        quality: Int = CompressionQuality.BALANCED.webpQuality,
        deduplicateExisting: Boolean = true
    ): SavedCropResult? {
        return try {
            if (!targetDir.exists()) targetDir.mkdirs()

            val preparedBitmap = if (bitmap.width > DEFAULT_MAX_WIDTH_PX) {
                ImageProcessingUtils.downscaleWidthIfLarger(bitmap, DEFAULT_MAX_WIDTH_PX)
            } else {
                bitmap
            }

            val bytes = try {
                ImageProcessingUtils.compressToWebPBytes(
                    bitmap = preparedBitmap,
                    quality = quality,
                    optimizeGrayscale = true
                )
            } finally {
                if (preparedBitmap !== bitmap && !preparedBitmap.isRecycled) {
                    preparedBitmap.recycle()
                }
            }

            val hashHex = ImageProcessingUtils.computeSha256(bytes)

            if (deduplicateExisting) {
                val existing = StorageManager.findExistingByHash(
                    dir = targetDir,
                    expectedSize = bytes.size.toLong(),
                    sha256 = hashHex
                )
                if (existing != null) {
                    return SavedCropResult(
                        filePath = existing.absolutePath,
                        sha256Hash = hashHex
                    )
                }
            }

            val fileName = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
            val file = File(targetDir, fileName)
            FileOutputStream(file).use { out ->
                out.write(bytes)
            }

            SavedCropResult(
                filePath = file.absolutePath,
                sha256Hash = hashHex
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving stitched strand to WebP", e)
            null
        }
    }

    /**
     * Stitches pages from [renderer] and saves them as a storage-optimized WebP inside [targetDir].
     */
    fun stitchAndSaveToWebP(
        renderer: DocumentRenderer,
        selectedPageIndices: List<Int>,
        targetDir: File,
        prefix: String,
        topTrimFraction: Float = 0f,
        bottomTrimFraction: Float = 1f,
        quality: Int = CompressionQuality.BALANCED.webpQuality,
        deduplicateExisting: Boolean = true
    ): SavedCropResult? {
        val stitched = stitchFromRenderer(
            renderer = renderer,
            selectedPageIndices = selectedPageIndices,
            topTrimFraction = topTrimFraction,
            bottomTrimFraction = bottomTrimFraction
        ) ?: return null

        return try {
            saveStrandToWebP(
                targetDir = targetDir,
                bitmap = stitched,
                prefix = prefix,
                quality = quality,
                deduplicateExisting = deduplicateExisting
            )
        } finally {
            if (!stitched.isRecycled) {
                stitched.recycle()
            }
        }
    }
}

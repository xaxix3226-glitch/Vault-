package com.example.data.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

data class CropFragment(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val isFullPage: Boolean
        get() = left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f
}

data class StitchOutcome(
    val result: SavedCropResult? = null,
    val errorReason: String? = null
)

/**
 * Stitches selected pages or rectangular question/memo box fragments in exact order into a single vertical strand:
 * - Renders/caps width at 1400px (never upscaling small images)
 * - Slices normalized box crops accurately before auto-trimming blank white margins
 * - Auto-detects grayscale content and encodes cleanly to lossy WebP
 * - Deduplicates identical WebP outputs via SHA-256 hash inside the vault directory
 */
object PageStitcher {

    private const val TAG = "PageStitcher"
    private const val DEFAULT_MAX_WIDTH_PX = StorageSettings.TARGET_MAX_WIDTH_PX // 1400px
    private const val DEFAULT_MAX_HEIGHT_PX = 8192
    private const val MAX_PIXEL_BUDGET = 14_000_000L
    private const val DEFAULT_GAP_PX = 4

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
        val fragments = orderedIndices.map { CropFragment(pageIndex = it) }
        return stitchFragmentsFromRenderer(
            renderer = renderer,
            fragments = fragments,
            topTrimFraction = topTrimFraction,
            bottomTrimFraction = bottomTrimFraction,
            gapPx = gapPx,
            maxWidthPx = maxWidthPx,
            maxHeightPx = maxHeightPx,
            autoTrimMargins = autoTrimMargins
        )
    }

    /**
     * Renders and stitches ordered [fragments] (which may be box crops or full pages,
     * including multiple boxes from the same page or across PDFs/screenshots) into one vertical strand.
     */
    fun stitchFragmentsFromRenderer(
        renderer: DocumentRenderer,
        fragments: List<CropFragment>,
        topTrimFraction: Float = 0f,
        bottomTrimFraction: Float = 1f,
        gapPx: Int = DEFAULT_GAP_PX,
        maxWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
        maxHeightPx: Int = DEFAULT_MAX_HEIGHT_PX,
        autoTrimMargins: Boolean = true
    ): Bitmap? {
        val validFragments = fragments.filter { it.pageIndex in 0 until renderer.pageCount }
        if (validFragments.isEmpty()) return null

        val renderedPagesCache = mutableMapOf<Int, Bitmap>()
        val processedSlices = mutableListOf<Bitmap>()
        val lastFragmentIdxByPage = HashMap<Int, Int>()
        validFragments.forEachIndexed { idx, frag ->
            lastFragmentIdxByPage[frag.pageIndex] = idx
        }

        return try {
            for ((fragIdx, fragment) in validFragments.withIndex()) {
                val basePage = renderedPagesCache[fragment.pageIndex] ?: run {
                    val rendered = renderer.renderPageForStitching(fragment.pageIndex)
                    val bmp = if (renderer.isPdf && rendered != null) eraseHeaderFooter(rendered) else rendered
                    if (bmp != null) {
                        renderedPagesCache[fragment.pageIndex] = bmp
                    }
                    bmp
                } ?: continue

                val isLastUseOfPage = lastFragmentIdxByPage[fragment.pageIndex] == fragIdx

                val croppedSlice = if (fragment.isFullPage) {
                    basePage
                } else {
                    ImageProcessingUtils.cropNormalizedRect(
                        source = basePage,
                        left = fragment.left,
                        top = fragment.top,
                        right = fragment.right,
                        bottom = fragment.bottom
                    )
                }

                val trimmed = if (autoTrimMargins) {
                    val t = ImageProcessingUtils.trimWhiteMargins(croppedSlice)
                    if (croppedSlice !== basePage && t !== croppedSlice && !croppedSlice.isRecycled) {
                        croppedSlice.recycle()
                    }
                    t
                } else {
                    croppedSlice
                }

                val finalSlice = if (trimmed.width > maxWidthPx) {
                    val down = ImageProcessingUtils.downscaleWidthIfLarger(trimmed, maxWidthPx)
                    if (trimmed !== basePage && down !== trimmed && !trimmed.isRecycled) {
                        trimmed.recycle()
                    }
                    down
                } else if (trimmed === basePage) {
                    if (isLastUseOfPage) {
                        renderedPagesCache.remove(fragment.pageIndex)
                        trimmed
                    } else {
                        trimmed.copy(Bitmap.Config.ARGB_8888, false) ?: trimmed
                    }
                } else {
                    trimmed
                }

                if (isLastUseOfPage) {
                    val cached = renderedPagesCache.remove(fragment.pageIndex)
                    if (cached != null && cached !== finalSlice && !cached.isRecycled) {
                        cached.recycle()
                    }
                }

                processedSlices.add(finalSlice)
            }

            if (processedSlices.isEmpty()) return null

            stitchBitmaps(
                bitmaps = processedSlices,
                topTrimFraction = topTrimFraction,
                bottomTrimFraction = bottomTrimFraction,
                gapPx = gapPx,
                maxWidthPx = maxWidthPx,
                maxHeightPx = maxHeightPx,
                autoTrimMargins = false
            )
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stitch fragments", e)
            null
        } finally {
            val recycled = mutableSetOf<Bitmap>()
            processedSlices.forEach { bmp ->
                if (recycled.add(bmp) && !bmp.isRecycled) bmp.recycle()
            }
            renderedPagesCache.values.forEach { bmp ->
                if (recycled.add(bmp) && !bmp.isRecycled) bmp.recycle()
            }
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
            val safeTop = topTrimFraction.coerceIn(0f, 0.985f)
            val safeBottom = bottomTrimFraction.coerceIn((safeTop + 0.01f).coerceAtMost(1f), 1f)
            val trimmedFrac = (safeBottom - safeTop).coerceIn(0.01f, 1f)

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
        } catch (_: OutOfMemoryError) {
            System.gc()
            null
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
        return saveStrandToWebPOutcome(
            targetDir = targetDir,
            bitmap = bitmap,
            prefix = prefix,
            quality = quality,
            deduplicateExisting = deduplicateExisting
        ).result
    }

    fun saveStrandToWebPOutcome(
        targetDir: File,
        bitmap: Bitmap,
        prefix: String,
        quality: Int = CompressionQuality.BALANCED.webpQuality,
        deduplicateExisting: Boolean = true
    ): StitchOutcome {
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

            if (bytes.isEmpty()) {
                return StitchOutcome(errorReason = "Compressed image output was empty.")
            }

            val hashHex = ImageProcessingUtils.computeSha256(bytes)

            if (deduplicateExisting) {
                val existing = StorageManager.findExistingByHash(
                    dir = targetDir,
                    expectedSize = bytes.size.toLong(),
                    sha256 = hashHex
                )
                if (existing != null) {
                    return StitchOutcome(
                        result = SavedCropResult(
                            filePath = existing.absolutePath,
                            sha256Hash = hashHex
                        )
                    )
                }
            }

            val fileName = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
            val file = File(targetDir, fileName)
            try {
                FileOutputStream(file).use { out ->
                    out.write(bytes)
                    out.fd.sync()
                }
            } catch (ioErr: Throwable) {
                runCatching { file.delete() }
                return StitchOutcome(errorReason = ioErr.localizedMessage ?: "Failed writing image file.")
            }

            val verifyBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, verifyBounds)
            if (!file.exists() || file.length() <= 0L || verifyBounds.outWidth <= 0 || verifyBounds.outHeight <= 0) {
                runCatching { file.delete() }
                return StitchOutcome(errorReason = "Saved image file could not be verified on disk.")
            }

            StitchOutcome(
                result = SavedCropResult(
                    filePath = file.absolutePath,
                    sha256Hash = hashHex
                )
            )
        } catch (_: OutOfMemoryError) {
            System.gc()
            StitchOutcome(errorReason = "Low memory while saving this image. Close other apps or select fewer pages and retry.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving stitched strand to WebP", e)
            StitchOutcome(errorReason = e.localizedMessage ?: e.javaClass.simpleName)
        }
    }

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
        val fragments = selectedPageIndices.distinct().map { CropFragment(pageIndex = it) }
        return stitchFragmentsAndSaveToWebP(
            renderer = renderer,
            fragments = fragments,
            targetDir = targetDir,
            prefix = prefix,
            topTrimFraction = topTrimFraction,
            bottomTrimFraction = bottomTrimFraction,
            quality = quality,
            deduplicateExisting = deduplicateExisting
        ).result
    }

    fun stitchFragmentsAndSaveToWebP(
        renderer: DocumentRenderer,
        fragments: List<CropFragment>,
        targetDir: File,
        prefix: String,
        topTrimFraction: Float = 0f,
        bottomTrimFraction: Float = 1f,
        quality: Int = CompressionQuality.BALANCED.webpQuality,
        deduplicateExisting: Boolean = true,
        maxWidthPx: Int = DEFAULT_MAX_WIDTH_PX,
        autoTrimMargins: Boolean = true
    ): StitchOutcome {
        if (fragments.isEmpty()) {
            return StitchOutcome(errorReason = "No pages or cropped boxes were selected.")
        }
        if (renderer.pageCount <= 0) {
            return StitchOutcome(errorReason = "Document is not open or has 0 pages.")
        }

        val stitched = stitchFragmentsFromRenderer(
            renderer = renderer,
            fragments = fragments,
            topTrimFraction = topTrimFraction,
            bottomTrimFraction = bottomTrimFraction,
            maxWidthPx = maxWidthPx,
            autoTrimMargins = autoTrimMargins
        ) ?: return StitchOutcome(
            errorReason = "Could not render selected page(s) from ${renderer.documentTitle}."
        )

        val compact = collapseBlankRuns(stitched)
        return try {
            saveStrandToWebPOutcome(
                targetDir = targetDir,
                bitmap = compact,
                prefix = prefix,
                quality = quality,
                deduplicateExisting = deduplicateExisting
            )
        } finally {
            if (compact !== stitched && !compact.isRecycled) compact.recycle()
            if (!stitched.isRecycled) {
                stitched.recycle()
            }
        }
    }

    /**
     * Paints the running header and footer of a full PDF page white: the download banner,
     * page number and "Copyright reserved" line. The page keeps its size, so cut positions
     * still line up. Returns [page] itself on any failure.
     */
    fun eraseHeaderFooter(page: Bitmap): Bitmap {
        val w = page.width
        val h = page.height
        if (w < 200 || h < 200) return page
        return try {
            val out = if (page.isMutable) page else page.copy(Bitmap.Config.ARGB_8888, true) ?: return page
            val row = IntArray(w)

            // Blocks of inked rows as [top, bottom, leftmost x]
            val blocks = mutableListOf<IntArray>()
            val joinGap = maxOf(2, (h * 0.006f).toInt())
            for (y in 0 until h) {
                out.getPixels(row, 0, w, 0, y, w, 1)
                var count = 0
                var left = w
                for (x in 0 until w) {
                    if (ImageProcessingUtils.isDarkInkPixel(row[x], darkThreshold = 210)) {
                        count++
                        if (x < left) left = x
                    }
                }
                if (count < 2) continue
                val last = blocks.lastOrNull()
                if (last != null && y - last[1] <= joinGap) {
                    last[1] = y
                    last[2] = minOf(last[2], left)
                } else {
                    blocks.add(intArrayOf(y, y, left))
                }
            }

            var headerEnd = 0
            var footerStart = h
            for ((top, bottom, left) in blocks) {
                if (bottom <= h * 0.075f) headerEnd = bottom + 1
                // A block only at the right edge is a mark total such as [21], so it stays.
                if (top >= h * 0.92f && left < w * 0.7f) footerStart = minOf(footerStart, top)
            }

            val canvas = android.graphics.Canvas(out)
            val white = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
            if (headerEnd > 0) canvas.drawRect(0f, 0f, w.toFloat(), headerEnd.toFloat(), white)
            if (footerStart < h) canvas.drawRect(0f, footerStart.toFloat(), w.toFloat(), h.toFloat(), white)

            // Coloured banner text overlapping a table that starts at the top of the page.
            for (y in headerEnd until (h * 0.05f).toInt()) {
                out.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    val px = row[x]
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    if (maxOf(r, g, b) - minOf(r, g, b) >= 45) row[x] = android.graphics.Color.WHITE
                }
                out.setPixels(row, 0, w, 0, y, w, 1)
            }

            if (out !== page) page.recycle()
            out
        } catch (_: OutOfMemoryError) {
            page
        } catch (_: Exception) {
            page
        }
    }

    /**
     * Joins already cut strands top to bottom into one, without blank space between them.
     */
    fun joinSavedStrands(
        paths: List<String>,
        targetDir: File,
        prefix: String,
        quality: Int
    ): StitchOutcome {
        val pieces = mutableListOf<Bitmap>()
        var joined: Bitmap? = null
        var compact: Bitmap? = null
        return try {
            for (path in paths) {
                val bmp = android.graphics.BitmapFactory.decodeFile(path)
                    ?: return StitchOutcome(errorReason = "Could not read a cut question.")
                val trimmed = ImageProcessingUtils.trimWhiteMargins(bmp)
                if (trimmed !== bmp) bmp.recycle()
                pieces.add(trimmed)
            }
            val strand = stitchBitmaps(bitmaps = pieces, gapPx = 0)
                ?: return StitchOutcome(errorReason = "Could not join the questions.")
            joined = strand
            val tight = collapseBlankRuns(strand)
            compact = tight
            saveStrandToWebPOutcome(
                targetDir = targetDir,
                bitmap = tight,
                prefix = prefix,
                quality = quality,
                deduplicateExisting = true
            )
        } catch (_: OutOfMemoryError) {
            StitchOutcome(errorReason = "Not enough memory to join these questions.")
        } finally {
            (pieces + listOfNotNull(joined, compact)).forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    /**
     * Shrinks tall empty bands (inside the strand or at its ends) to a small gap.
     * Rows with any ink are always kept. Returns [source] when there is nothing to remove
     * or on any failure.
     */
    fun collapseBlankRuns(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w < 24 || h < 24) return source
        return try {
            val minRun = maxOf(80, (w * 0.07f).toInt())
            val keep = 24 // blank rows left on each side of the content
            val row = IntArray(w)
            val hasInk = BooleanArray(h) { y ->
                source.getPixels(row, 0, w, 0, y, w, 1)
                row.count { ImageProcessingUtils.isDarkInkPixel(it, darkThreshold = 210) } >= 2
            }
            if (hasInk.none { it }) return source

            // Ranges of rows to keep, as (start, endExclusive)
            val kept = mutableListOf<Pair<Int, Int>>()
            var start = 0
            var y = 0
            while (y < h) {
                if (hasInk[y]) {
                    y++
                    continue
                }
                var end = y
                while (end < h && !hasInk[end]) end++
                if (end - y >= minRun) {
                    val cutFrom = if (y == 0) 0 else y + keep
                    val cutTo = if (end == h) h else end - keep
                    if (cutFrom > start) kept.add(start to cutFrom)
                    start = cutTo
                }
                y = end
            }
            if (start < h) kept.add(start to h)

            val outH = kept.sumOf { it.second - it.first }
            if (outH <= 0 || outH == h) return source

            val out = Bitmap.createBitmap(w, outH, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            var dstY = 0
            for ((from, to) in kept) {
                val sliceH = to - from
                canvas.drawBitmap(
                    source,
                    android.graphics.Rect(0, from, w, to),
                    android.graphics.Rect(0, dstY, w, dstY + sliceH),
                    null
                )
                dstY += sliceH
            }
            out
        } catch (_: OutOfMemoryError) {
            source
        } catch (_: Exception) {
            source
        }
    }

    /**
     * Vertically trims an existing saved image strand between [topTrimFraction] and [bottomTrimFraction]
     * and writes a new verified WebP file inside [targetDir]. Original file is kept untouched.
     */
    fun trimSavedImageFile(
        sourceFilePath: String,
        topTrimFraction: Float,
        bottomTrimFraction: Float,
        targetDir: File,
        prefix: String = "q_trimmed",
        quality: Int = CompressionQuality.BALANCED.webpQuality
    ): StitchOutcome {
        val srcFile = File(sourceFilePath)
        if (!srcFile.exists() || srcFile.length() <= 0L) {
            return StitchOutcome(errorReason = "Original question image file was not found.")
        }
        val decoded = try {
            BitmapFactory.decodeFile(srcFile.absolutePath)
        } catch (_: OutOfMemoryError) {
            System.gc()
            return StitchOutcome(errorReason = "Not enough memory to trim this image right now. Tap Retry after closing other apps.")
        } ?: return StitchOutcome(errorReason = "Could not decode question image for trimming.")
        var cropped: Bitmap? = null
        return try {
            cropped = stitchBitmaps(
                bitmaps = listOf(decoded),
                topTrimFraction = topTrimFraction,
                bottomTrimFraction = bottomTrimFraction,
                gapPx = 0,
                autoTrimMargins = false
            )
            val resultBitmap = cropped
                ?: return StitchOutcome(errorReason = "Could not create trimmed question image.")
            saveStrandToWebPOutcome(
                targetDir = targetDir,
                bitmap = resultBitmap,
                prefix = prefix,
                quality = quality,
                deduplicateExisting = false
            )
        } finally {
            if (cropped != null && cropped !== decoded && !cropped.isRecycled) {
                cropped.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    /**
     * Returns an inclusive ascending list of valid page indices between [anchorPageIndex] and [targetPageIndex].
     */
    fun computePageRangeIndices(
        anchorPageIndex: Int,
        targetPageIndex: Int,
        pageCount: Int
    ): List<Int> {
        if (pageCount <= 0) return emptyList()
        val safeA = anchorPageIndex.coerceIn(0, pageCount - 1)
        val safeB = targetPageIndex.coerceIn(0, pageCount - 1)
        val start = minOf(safeA, safeB)
        val end = maxOf(safeA, safeB)
        return (start..end).toList()
    }
}

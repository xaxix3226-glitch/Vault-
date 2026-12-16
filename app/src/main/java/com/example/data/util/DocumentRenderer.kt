package com.example.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import android.graphics.Matrix
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface DocumentLoadResult {
    data class Success(val title: String, val pageCount: Int, val isPdf: Boolean) : DocumentLoadResult
    data object PasswordProtected : DocumentLoadResult
    data class Error(val message: String) : DocumentLoadResult
}

class DocumentRenderer(private val context: Context) {

    companion object {
        private const val TAG = "ImportEngine"

        private fun collectImageXObjects(resources: PDResources?, out: MutableList<PDImageXObject>, depth: Int = 0) {
            if (resources == null || depth > 4) return
            runCatching {
                for (name in resources.xObjectNames) {
                    val xObj = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
                    when (xObj) {
                        is PDImageXObject -> out.add(xObj)
                        is PDFormXObject -> collectImageXObjects(xObj.resources, out, depth + 1)
                    }
                }
            }
        }

        private fun readFully(stream: InputStream, buf: ByteArray): Boolean {
            var offset = 0
            while (offset < buf.size) {
                val read = stream.read(buf, offset, buf.size - offset)
                if (read <= 0) break
                offset += read
            }
            return offset == buf.size
        }

        private fun skipExact(stream: InputStream, totalBytes: Long, scratch: ByteArray): Boolean {
            var remaining = totalBytes
            while (remaining > 0L) {
                val toRead = remaining.coerceAtMost(scratch.size.toLong()).toInt()
                val read = stream.read(scratch, 0, toRead)
                if (read <= 0) return false
                remaining -= read
            }
            return true
        }

        /**
         * Fallback ARGB_8888 renderer for PDF pages whose 1-bit CCITT or sampled images fail in
         * PDFRenderer.renderImageWithDPI (e.g. Robolectric ShadowBitmap 4-bytes-per-pixel restriction).
         */
        internal fun renderPdfPageFallbackBitmap(pdPage: PDPage, targetWidthPx: Int): Bitmap? {
            val images = mutableListOf<PDImageXObject>()
            collectImageXObjects(pdPage.resources, images)
            val bestImg = images
                .filter { it.width > 0 && it.height > 0 }
                .maxByOrNull { it.width.toLong() * it.height.toLong() }
                ?: return null

            val srcW = bestImg.width
            val srcH = bestImg.height
            val safeTargetW = targetWidthPx.coerceAtLeast(1)
            val sample = max(1, srcW / safeTargetW)
            val outW = (srcW / sample).coerceAtLeast(1)
            val outH = (srcH / sample).coerceAtLeast(1)

            val rawBmp: Bitmap = runCatching {
                when {
                    bestImg.suffix.equals("jpg", ignoreCase = true) ||
                        bestImg.suffix.equals("jpeg", ignoreCase = true) -> {
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        }
                        bestImg.cosObject.createRawInputStream().use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }
                    bestImg.bitsPerComponent == 1 -> {
                        val rowBytes = (srcW + 7) / 8
                        val decode = bestImg.decode
                        val d0 = (decode?.getObject(0) as? COSNumber)?.floatValue() ?: 0f
                        val d1 = (decode?.getObject(1) as? COSNumber)?.floatValue() ?: 1f
                        val zeroIsBlack = if (decode != null && decode.size() >= 2) {
                            d0 <= d1
                        } else {
                            true
                        }
                        val pixels = IntArray(outW * outH)
                        val rowBuf = ByteArray(rowBytes)
                        val skipScratch = ByteArray(rowBytes)
                        bestImg.createInputStream().use { stream ->
                            var curSrcRow = 0
                            for (outY in 0 until outH) {
                                val targetSrcRow = outY * sample
                                if (targetSrcRow > curSrcRow) {
                                    val skipBytes = (targetSrcRow - curSrcRow).toLong() * rowBytes.toLong()
                                    if (!skipExact(stream, skipBytes, skipScratch)) break
                                    curSrcRow = targetSrcRow
                                }
                                if (!readFully(stream, rowBuf)) break
                                curSrcRow++
                                val rowOffset = outY * outW
                                for (outX in 0 until outW) {
                                    val srcX = outX * sample
                                    val bit = (rowBuf[srcX ushr 3].toInt() ushr (7 - (srcX and 7))) and 1
                                    val isBlack = if (zeroIsBlack) bit == 0 else bit == 1
                                    pixels[rowOffset + outX] = if (isBlack) Color.BLACK else Color.WHITE
                                }
                            }
                        }
                        Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
                    }
                    bestImg.bitsPerComponent == 8 -> {
                        val components = runCatching { bestImg.colorSpace.numberOfComponents }.getOrDefault(1)
                        if (components != 1 && components != 3) return@runCatching null
                        val rowBytes = srcW * components
                        val pixels = IntArray(outW * outH)
                        val rowBuf = ByteArray(rowBytes)
                        val skipScratch = ByteArray(rowBytes)
                        bestImg.createInputStream().use { stream ->
                            var curSrcRow = 0
                            for (outY in 0 until outH) {
                                val targetSrcRow = outY * sample
                                if (targetSrcRow > curSrcRow) {
                                    val skipBytes = (targetSrcRow - curSrcRow).toLong() * rowBytes.toLong()
                                    if (!skipExact(stream, skipBytes, skipScratch)) break
                                    curSrcRow = targetSrcRow
                                }
                                if (!readFully(stream, rowBuf)) break
                                curSrcRow++
                                val rowOffset = outY * outW
                                for (outX in 0 until outW) {
                                    val base = (outX * sample) * components
                                    pixels[rowOffset + outX] = if (components == 1) {
                                        val g = rowBuf[base].toInt() and 0xFF
                                        Color.rgb(g, g, g)
                                    } else {
                                        val r = rowBuf[base].toInt() and 0xFF
                                        val g = rowBuf[base + 1].toInt() and 0xFF
                                        val b = rowBuf[base + 2].toInt() and 0xFF
                                        Color.rgb(r, g, b)
                                    }
                                }
                            }
                        }
                        Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
                    }
                    else -> null
                }
            }.getOrNull() ?: return null

            val rot = ((pdPage.rotation % 360) + 360) % 360
            return if (rot != 0) {
                val matrix = Matrix().apply { postRotate(rot.toFloat()) }
                val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
                if (rotated !== rawBmp && !rawBmp.isRecycled) {
                    rawBmp.recycle()
                }
                rotated
            } else {
                rawBmp
            }
        }
    }

    private val pdfLock = Any()
    private var parcelFileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var pdDocument: PDDocument? = null
    private var pdfBoxRenderer: PDFRenderer? = null
    private var pdfFilePath: String? = null

    private val _imagePages = mutableListOf<ImagePage>()
    val imagePages: List<ImagePage>
        get() = _imagePages.toList()

    var isPdf: Boolean = false
        private set

    var pageCount: Int = 0
        private set

    var documentTitle: String = "Empty Document"
        private set

    val cachedFilePaths: List<String>
        get() = if (isPdf) {
            listOfNotNull(pdfFilePath)
        } else {
            _imagePages.mapNotNull { it.uri.path }
        }

    private val memoryProfile: LowMemoryProfile by lazy { DeviceCapabilityUtils.getProfile(context) }

    // Bounded thumbnail cache for smooth grid scrolling without OOM on 200+ page PDFs.
    // Let GC reclaim evicted bitmaps rather than calling recycle() while Compose may draw them.
    private val thumbnailCache = LruCache<Int, Bitmap>(if (memoryProfile.lowRamMode) 10 else 24)

    // Cache up to 1 (low-RAM) or 3 full/high-res rendered bitmaps
    private val pageCache = mutableMapOf<Int, Bitmap>()
    private val maxPageCacheEntries: Int get() = if (memoryProfile.lowRamMode) 1 else 3

    fun openDocument(uri: Uri): DocumentLoadResult {
        return try {
            val mimeType = try {
                context.contentResolver.getType(uri) ?: ""
            } catch (e: Exception) {
                ""
            }
            val uriString = uri.toString().lowercase()
            val mightBePdf = mimeType.contains("pdf", ignoreCase = true) ||
                uriString.endsWith(".pdf") ||
                uriString.contains(".pdf?") ||
                uriString.contains("/pdf")

            val cachedFile = ImportCacheManager.copyUriToCache(context, uri, isPdfHint = mightBePdf)
            val isActuallyPdf = mightBePdf || cachedFile.extension.equals("pdf", ignoreCase = true) || isPdfMagicHeader(cachedFile)

            if (isActuallyPdf) {
                openCachedPdf(cachedFile)
            } else {
                openCachedImages(listOf(cachedFile), cachedFile.name)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open document URI: $uri", e)
            close()
            DocumentLoadResult.Error(e.localizedMessage ?: "Failed to import selected file.")
        }
    }

    fun openImages(uris: List<Uri>, title: String? = null): DocumentLoadResult {
        if (uris.isEmpty()) {
            return DocumentLoadResult.Error("No images selected.")
        }
        return try {
            val cachedFiles = ImportCacheManager.copyUrisToCache(context, uris, isPdfHint = false)
            openCachedImages(cachedFiles, title)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open image URIs", e)
            close()
            DocumentLoadResult.Error(e.localizedMessage ?: "Failed to import selected images.")
        }
    }

    fun openFromCachedPaths(
        paths: List<String>,
        isPdfHint: Boolean,
        titleOverride: String? = null
    ): DocumentLoadResult {
        val files = paths.map { File(it) }.filter { it.exists() && it.length() > 0L }
        if (files.isEmpty()) {
            return DocumentLoadResult.Error("Cached document files are no longer available.")
        }
        return if (isPdfHint || (files.size == 1 && files.first().extension.equals("pdf", ignoreCase = true))) {
            openCachedPdf(files.first(), titleOverride = titleOverride)
        } else {
            openCachedImages(files, title = titleOverride)
        }
    }

    fun openCachedPdf(pdfFile: File, titleOverride: String? = null): DocumentLoadResult {
        close()
        return synchronized(pdfLock) {
            try {
                if (!pdfFile.exists() || pdfFile.length() <= 0L) {
                    return@synchronized DocumentLoadResult.Error("The selected PDF file is empty or missing.")
                }
                var count = 0
                var nativeError: Throwable? = null
                try {
                    val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    parcelFileDescriptor = pfd
                    pdfRenderer = PdfRenderer(pfd)
                    count = pdfRenderer?.pageCount ?: 0
                } catch (sec: SecurityException) {
                    throw sec
                } catch (t: Throwable) {
                    nativeError = t
                    runCatching { pdfRenderer?.close() }
                    pdfRenderer = null
                    runCatching { parcelFileDescriptor?.close() }
                    parcelFileDescriptor = null
                }

                if (pdfRenderer == null) {
                    runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
                    try {
                        val doc = PDDocument.load(pdfFile)
                        pdDocument = doc
                        pdfBoxRenderer = PDFRenderer(doc)
                        count = doc.numberOfPages
                    } catch (locked: InvalidPasswordException) {
                        close()
                        return@synchronized DocumentLoadResult.PasswordProtected
                    } catch (boxErr: Throwable) {
                        val primary = nativeError ?: boxErr
                        Log.e(TAG, "Failed to render PDF: ${pdfFile.name}", primary)
                        close()
                        return@synchronized DocumentLoadResult.Error(
                            "Could not open PDF: ${boxErr.localizedMessage ?: primary.localizedMessage ?: "Invalid or corrupted PDF file."}"
                        )
                    }
                }

                if (count <= 0) {
                    close()
                    return@synchronized DocumentLoadResult.Error("This PDF document has no pages.")
                }
                pdfFilePath = pdfFile.absolutePath
                pageCount = count
                isPdf = true
                documentTitle = titleOverride?.takeIf { it.isNotBlank() } ?: pdfFile.name
                DocumentLoadResult.Success(documentTitle, pageCount, isPdf = true)
            } catch (e: SecurityException) {
                Log.e(TAG, "PDF is password protected: ${pdfFile.name}", e)
                close()
                DocumentLoadResult.PasswordProtected
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to render PDF: ${pdfFile.name}", t)
                close()
                DocumentLoadResult.Error("Could not open PDF: ${t.localizedMessage ?: "Invalid or corrupted PDF file."}")
            }
        }
    }

    fun openCachedImages(files: List<File>, title: String? = null): DocumentLoadResult {
        close()
        if (files.isEmpty()) {
            return DocumentLoadResult.Error("No image files provided.")
        }

        return try {
            isPdf = false
            _imagePages.clear()

            files.forEach { file ->
                if (!file.exists() || file.length() <= 0L) {
                    throw IllegalStateException("Image file '${file.name}' is empty.")
                }

                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                FileInputStream(file).use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }

                if (options.outWidth <= 0 || options.outHeight <= 0) {
                    throw IllegalStateException("Could not decode image '${file.name}'.")
                }

                val exifRotation = try {
                    val exif = ExifInterface(file.absolutePath)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to read EXIF orientation for ${file.name}", e)
                    0
                }

                _imagePages.add(
                    ImagePage(
                        uri = Uri.fromFile(file),
                        initialExifRotation = exifRotation,
                        isScreenshot = false
                    )
                )
            }

            pageCount = _imagePages.size
            documentTitle = title ?: if (files.size == 1) {
                files.first().name
            } else {
                "Images (${files.size} pages)"
            }

            DocumentLoadResult.Success(documentTitle, pageCount, isPdf = false)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open cached images", e)
            close()
            DocumentLoadResult.Error("Could not load selected image(s): ${e.localizedMessage ?: "Unsupported image format."}")
        }
    }

    private fun isPdfMagicHeader(file: File): Boolean {
        return try {
            val header = ByteArray(4)
            FileInputStream(file).use { it.read(header) }
            String(header) == "%PDF"
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Renders a low-resolution thumbnail lazily for the page grid. Thread-safe with PdfRenderer lock.
     * Uses a low width target to keep memory usage low on 200+ page PDFs.
     */
    fun renderThumbnail(pageIndex: Int, targetWidthPx: Int = 260): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null

        thumbnailCache.get(pageIndex)?.let {
            if (!it.isRecycled) return it
        }

        val thumb: Bitmap? = if (isPdf) {
            synchronized(pdfLock) {
                val renderer = pdfRenderer
                if (renderer != null) {
                    try {
                        val page = renderer.openPage(pageIndex)
                        val ratio = targetWidthPx.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val scale = ratio.coerceIn(0.20f, 0.85f)
                        val targetW = (page.width * scale).roundToInt().coerceAtLeast(1)
                        val targetH = (page.height * scale).roundToInt().coerceAtLeast(1)

                        // ARGB_8888 is required by Android PdfRenderer.Page.render, at small targetW/H (~260px)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bmp
                    } catch (_: OutOfMemoryError) {
                        thumbnailCache.evictAll()
                        System.gc()
                        null
                    } catch (e: Exception) {
                        Log.e(TAG, "Error rendering PDF thumbnail $pageIndex", e)
                        null
                    }
                } else {
                    renderPdfBoxBitmap(pageIndex, targetWidthPx, targetWidthPx)
                }
            }
        } else {
            renderImagePage(pageIndex, maxDimension = targetWidthPx)
        }

        if (thumb != null) {
            thumbnailCache.put(pageIndex, thumb)
        }
        return thumb
    }

    fun getPageDimensions(pageIndex: Int): Pair<Int, Int>? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        return if (isPdf) {
            synchronized(pdfLock) {
                val renderer = pdfRenderer
                if (renderer != null) {
                    try {
                        val page = renderer.openPage(pageIndex)
                        val targetW = StorageSettings.TARGET_MAX_WIDTH_PX
                        val ratio = targetW.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val w = targetW
                        val h = (page.height * ratio).roundToInt().coerceAtLeast(1)
                        page.close()
                        Pair(w, h)
                    } catch (e: Exception) {
                        null
                    }
                } else {
                    val doc = pdDocument ?: return@synchronized null
                    try {
                        val (pw, ph) = getPdfBoxPageSizePts(doc, pageIndex)
                        val targetW = StorageSettings.TARGET_MAX_WIDTH_PX
                        val ratio = targetW.toFloat() / pw.coerceAtLeast(1f)
                        val h = (ph * ratio).roundToInt().coerceAtLeast(1)
                        Pair(targetW, h)
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        } else {
            val pageInfo = _imagePages.getOrNull(pageIndex) ?: return null
            val localFile = pageInfo.uri.path?.let { File(it) } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            FileInputStream(localFile).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            if (pageInfo.totalRotation == 90 || pageInfo.totalRotation == 270) {
                Pair(bounds.outHeight, bounds.outWidth)
            } else {
                Pair(bounds.outWidth, bounds.outHeight)
            }
        }
    }

    fun rotateImagePage(index: Int, clockwise: Boolean) {
        if (isPdf || index !in _imagePages.indices) return
        val current = _imagePages[index]
        val delta = if (clockwise) 90 else -90
        val newRotation = (current.manualRotationDegrees + delta + 360) % 360
        _imagePages[index] = current.copy(manualRotationDegrees = newRotation)
        evictPageFromCache(index)
        thumbnailCache.remove(index)
    }

    fun renderPage(pageIndex: Int, scale: Float = 2.0f): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null

        pageCache[pageIndex]?.let {
            if (!it.isRecycled) return it
        }

        if (pageCache.size >= maxPageCacheEntries) {
            val oldestKey = pageCache.keys.firstOrNull { it != pageIndex }
            if (oldestKey != null) {
                pageCache.remove(oldestKey)
            }
        }

        val bitmap = if (isPdf) {
            renderPdfPage(pageIndex, targetWidthPx = StorageSettings.TARGET_MAX_WIDTH_PX)
        } else {
            renderImagePage(pageIndex, maxDimension = memoryProfile.maxTileDimension)
        }

        if (bitmap != null) {
            pageCache[pageIndex] = bitmap
        }
        return bitmap
    }

    /**
     * Renders a page for stitching: PDFs at target width 1400px (not larger),
     * images capped at 1400px width without upscaling small images.
     */
    fun renderPageForStitching(pageIndex: Int): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        return if (isPdf) {
            renderPdfPage(pageIndex, targetWidthPx = StorageSettings.TARGET_MAX_WIDTH_PX)
        } else {
            val raw = renderImagePage(pageIndex, maxDimension = StorageSettings.TARGET_MAX_WIDTH_PX)
            if (raw != null && raw.width > StorageSettings.TARGET_MAX_WIDTH_PX) {
                val downscaled = ImageProcessingUtils.downscaleWidthIfLarger(
                    raw,
                    StorageSettings.TARGET_MAX_WIDTH_PX
                )
                if (downscaled !== raw) raw.recycle()
                downscaled
            } else {
                raw
            }
        }
    }

    /**
     * Renders a single page at ~[targetWidthPx] (default 1500px) for one-page-at-a-time OCR.
     * Never populates the viewer caches; caller must recycle the returned Bitmap after use.
     */
    fun renderPageForOcr(pageIndex: Int, targetWidthPx: Int = 1500): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        return if (isPdf) {
            renderPdfPage(
                pageIndex = pageIndex,
                targetWidthPx = targetWidthPx,
                maxAllowedWidthPx = targetWidthPx.coerceAtLeast(StorageSettings.TARGET_MAX_WIDTH_PX)
            )
        } else {
            val raw = renderImagePage(pageIndex, maxDimension = targetWidthPx) ?: return null
            if (raw.width > targetWidthPx) {
                val downscaled = ImageProcessingUtils.downscaleWidthIfLarger(raw, targetWidthPx)
                if (downscaled !== raw && !raw.isRecycled) raw.recycle()
                downscaled
            } else {
                raw
            }
        }
    }

    private fun renderPdfPage(
        pageIndex: Int,
        targetWidthPx: Int,
        maxAllowedWidthPx: Int = StorageSettings.TARGET_MAX_WIDTH_PX
    ): Bitmap? {
        return synchronized(pdfLock) {
            val renderer = pdfRenderer
            if (renderer != null) {
                try {
                    val page = renderer.openPage(pageIndex)
                    val safeW = targetWidthPx.coerceAtMost(maxAllowedWidthPx).coerceAtLeast(1)
                    val ratio = safeW.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val targetHeight = (page.height * ratio).roundToInt().coerceAtLeast(1)

                    val bitmap = Bitmap.createBitmap(safeW, targetHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bitmap
                } catch (_: OutOfMemoryError) {
                    pageCache.clear()
                    thumbnailCache.evictAll()
                    System.gc()
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Error rendering PDF page $pageIndex", e)
                    null
                }
            } else {
                renderPdfBoxBitmap(pageIndex, targetWidthPx, maxAllowedWidthPx)
            }
        }
    }

    private fun getPdfBoxPageSizePts(doc: PDDocument, pageIndex: Int): Pair<Float, Float> {
        val pdPage = doc.getPage(pageIndex)
        val box = pdPage.cropBox ?: pdPage.mediaBox
        val rot = ((pdPage.rotation % 360) + 360) % 360
        val w = (if (rot == 90 || rot == 270) box.height else box.width).coerceAtLeast(1f)
        val h = (if (rot == 90 || rot == 270) box.width else box.height).coerceAtLeast(1f)
        return w to h
    }

    private fun renderPdfBoxBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        maxAllowedWidthPx: Int
    ): Bitmap? {
        val doc = pdDocument ?: return null
        val boxRenderer = pdfBoxRenderer ?: return null
        return try {
            val (pageW, pageH) = getPdfBoxPageSizePts(doc, pageIndex)
            val safeW = targetWidthPx.coerceAtMost(maxAllowedWidthPx).coerceAtLeast(1)
            val ratio = safeW.toFloat() / pageW
            val targetH = (pageH * ratio).roundToInt().coerceAtLeast(1)
            val dpi = ((safeW.toFloat() / pageW) * 72f).coerceIn(18f, 300f)
            val rendered = runCatching {
                boxRenderer.renderImageWithDPI(pageIndex, dpi, ImageType.ARGB)
            }.getOrNull() ?: renderPdfPageFallbackBitmap(doc.getPage(pageIndex), safeW)
                ?: return null

            if (rendered.width == safeW && rendered.height == targetH) {
                rendered
            } else {
                val scaled = Bitmap.createScaledBitmap(rendered, safeW, targetH, true)
                if (scaled !== rendered && !rendered.isRecycled) {
                    rendered.recycle()
                }
                scaled
            }
        } catch (_: OutOfMemoryError) {
            pageCache.clear()
            thumbnailCache.evictAll()
            System.gc()
            null
        } catch (t: Throwable) {
            Log.e(TAG, "Error rendering PDFBox page $pageIndex", t)
            null
        }
    }

    private fun renderImagePage(pageIndex: Int, maxDimension: Int): Bitmap? {
        if (pageIndex !in _imagePages.indices) return null
        val pageInfo = _imagePages[pageIndex]

        return try {
            val localFile = pageInfo.uri.path?.let { File(it) }
            val openStream = {
                if (localFile != null && localFile.exists()) {
                    FileInputStream(localFile)
                } else {
                    context.contentResolver.openInputStream(pageInfo.uri)
                }
            }

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use { BitmapFactory.decodeStream(it, null, boundsOptions) }

            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            val decodeOptions = BitmapFactory.Options().apply {
                inPreferredConfig = memoryProfile.preferredBitmapConfig
            }

            var sampleSize = 1
            val maxDim = max(srcWidth, srcHeight)
            while (maxDim / (sampleSize * 2) >= maxDimension) {
                sampleSize *= 2
            }
            decodeOptions.inSampleSize = sampleSize

            var baseBitmap = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
                ?: return null

            if (pageInfo.totalRotation != 0) {
                val rotated = ImageProcessingUtils.rotateBitmap(baseBitmap, pageInfo.totalRotation)
                if (rotated != baseBitmap) {
                    baseBitmap.recycle()
                    baseBitmap = rotated
                }
            }

            baseBitmap
        } catch (_: OutOfMemoryError) {
            pageCache.clear()
            thumbnailCache.evictAll()
            System.gc()
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error rendering image page $pageIndex", e)
            null
        }
    }

    private fun evictPageFromCache(pageIndex: Int) {
        pageCache.remove(pageIndex)
    }

    fun invalidateCache() {
        pageCache.clear()
        thumbnailCache.evictAll()
    }

    fun close() {
        invalidateCache()
        _imagePages.clear()
        pdfFilePath = null

        synchronized(pdfLock) {
            try {
                pdfRenderer?.close()
            } catch (ignored: Exception) {}
            pdfRenderer = null

            try {
                parcelFileDescriptor?.close()
            } catch (ignored: Exception) {}
            parcelFileDescriptor = null

            try {
                pdDocument?.close()
            } catch (ignored: Exception) {}
            pdDocument = null
            pdfBoxRenderer = null
        }

        pageCount = 0
        isPdf = false
        documentTitle = "Empty Document"
    }
}

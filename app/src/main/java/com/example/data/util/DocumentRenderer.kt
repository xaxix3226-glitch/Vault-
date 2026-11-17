package com.example.data.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.InputStream
import kotlin.math.max

sealed interface DocumentLoadResult {
    data class Success(val title: String, val pageCount: Int, val isPdf: Boolean) : DocumentLoadResult
    data object PasswordProtected : DocumentLoadResult
    data class Error(val message: String) : DocumentLoadResult
}

class DocumentRenderer(private val context: Context) {

    private var parcelFileDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null

    // For multi-image documents
    private val _imagePages = mutableListOf<ImagePage>()
    val imagePages: List<ImagePage>
        get() = _imagePages.toList()

    var isPdf: Boolean = false
        private set

    var pageCount: Int = 0
        private set

    var documentTitle: String = "Empty Document"
        private set

    // Cache up to 3 rendered bitmaps at a time to prevent OOM
    private val pageCache = mutableMapOf<Int, Bitmap>()

    /**
     * Opens a single Uri (PDF or image).
     */
    fun openDocument(uri: Uri): DocumentLoadResult {
        close()
        val mimeType = context.contentResolver.getType(uri) ?: ""
        val uriString = uri.toString().lowercase()

        val mightBePdf = mimeType.contains("pdf", ignoreCase = true) ||
            uriString.contains(".pdf") ||
            (context.contentResolver.getType(uri) == null && !uriString.contains("image"))

        if (mightBePdf) {
            try {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                if (pfd != null) {
                    parcelFileDescriptor = pfd
                    pdfRenderer = PdfRenderer(pfd)
                    pageCount = pdfRenderer?.pageCount ?: 0
                    isPdf = true
                    documentTitle = uri.lastPathSegment?.substringAfterLast('/') ?: "Document.pdf"
                    return DocumentLoadResult.Success(documentTitle, pageCount, isPdf = true)
                }
            } catch (e: SecurityException) {
                close()
                return DocumentLoadResult.PasswordProtected
            } catch (e: Exception) {
                close()
            }
        }

        // Single image fallback
        return openImages(listOf(uri), uri.lastPathSegment?.substringAfterLast('/') ?: "Image")
    }

    /**
     * Opens a multi-image document from a list of image URIs.
     */
    fun openImages(uris: List<Uri>, title: String? = null): DocumentLoadResult {
        close()
        if (uris.isEmpty()) {
            return DocumentLoadResult.Error("No images provided.")
        }

        isPdf = false
        _imagePages.clear()

        uris.forEach { uri ->
            val exifRotation = ImageProcessingUtils.getExifOrientationDegrees(context, uri)
            // Read image dimensions without full decode to check if screenshot
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                val stream: InputStream? = context.contentResolver.openInputStream(uri)
                BitmapFactory.decodeStream(stream, null, options)
                stream?.close()
            } catch (ignored: Exception) {}

            val isScreenshot = ImageProcessingUtils.isScreenshotUri(uri, options.outWidth, options.outHeight)
            _imagePages.add(
                ImagePage(
                    uri = uri,
                    initialExifRotation = exifRotation,
                    isScreenshot = isScreenshot
                )
            )
        }

        pageCount = _imagePages.size
        documentTitle = title ?: if (uris.size == 1) {
            uris.first().lastPathSegment?.substringAfterLast('/') ?: "Image.jpg"
        } else {
            "Images (${uris.size} pages)"
        }

        return DocumentLoadResult.Success(documentTitle, pageCount, isPdf = false)
    }

    /**
     * Adds more image pages to the current image document.
     */
    fun addImagePages(uris: List<Uri>) {
        if (isPdf) return
        uris.forEach { uri ->
            val exifRotation = ImageProcessingUtils.getExifOrientationDegrees(context, uri)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                val stream: InputStream? = context.contentResolver.openInputStream(uri)
                BitmapFactory.decodeStream(stream, null, options)
                stream?.close()
            } catch (ignored: Exception) {}

            val isScreenshot = ImageProcessingUtils.isScreenshotUri(uri, options.outWidth, options.outHeight)
            _imagePages.add(
                ImagePage(
                    uri = uri,
                    initialExifRotation = exifRotation,
                    isScreenshot = isScreenshot
                )
            )
        }
        pageCount = _imagePages.size
        invalidateCache()
    }

    /**
     * Reorders an image page from index to new index.
     */
    fun moveImagePage(from: Int, to: Int) {
        if (isPdf || from !in _imagePages.indices || to !in _imagePages.indices) return
        val item = _imagePages.removeAt(from)
        _imagePages.add(to, item)
        invalidateCache()
    }

    /**
     * Deletes an image page at the given index.
     */
    fun removeImagePage(index: Int): Boolean {
        if (isPdf || index !in _imagePages.indices) return false
        _imagePages.removeAt(index)
        pageCount = _imagePages.size
        invalidateCache()
        return true
    }

    /**
     * Rotates an image page by 90 degrees (clockwise or counter-clockwise).
     */
    fun rotateImagePage(index: Int, clockwise: Boolean) {
        if (isPdf || index !in _imagePages.indices) return
        val current = _imagePages[index]
        val delta = if (clockwise) 90 else -90
        val newRotation = (current.manualRotationDegrees + delta + 360) % 360
        _imagePages[index] = current.copy(manualRotationDegrees = newRotation)
        evictPageFromCache(index)
    }

    /**
     * Updates an image page configuration (filters, brightness, perspective, etc.).
     */
    fun updateImagePage(index: Int, updatedPage: ImagePage) {
        if (isPdf || index !in _imagePages.indices) return
        _imagePages[index] = updatedPage
        evictPageFromCache(index)
    }

    fun getImagePage(index: Int): ImagePage? {
        if (isPdf || index !in _imagePages.indices) return null
        return _imagePages[index]
    }

    /**
     * Renders a page bitmap for interactive display and cropping.
     * Caches recently accessed pages (max 3) and frees memory when navigating.
     */
    fun renderPage(pageIndex: Int, scale: Float = 2.0f): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null

        pageCache[pageIndex]?.let {
            if (!it.isRecycled) return it
        }

        // Manage memory cache
        if (pageCache.size >= 3) {
            val oldestKey = pageCache.keys.firstOrNull { it != pageIndex }
            if (oldestKey != null) {
                val evicted = pageCache.remove(oldestKey)
                evicted?.recycle()
            }
        }

        val bitmap = if (isPdf) {
            renderPdfPage(pageIndex, scale)
        } else {
            renderImagePage(pageIndex, downsampleForDisplay = true)
        }

        if (bitmap != null) {
            pageCache[pageIndex] = bitmap
        }
        return bitmap
    }

    /**
     * Gets a full-resolution bitmap for high-precision cropping (capped at 4000px longest side).
     */
    fun getFullResolutionPageBitmap(pageIndex: Int): Bitmap? {
        if (isPdf) {
            return renderPdfPage(pageIndex, scale = 2.5f)
        }
        return renderImagePage(pageIndex, downsampleForDisplay = false)
    }

    private fun renderPdfPage(pageIndex: Int, scale: Float): Bitmap? {
        val renderer = pdfRenderer ?: return null
        return try {
            val page = renderer.openPage(pageIndex)
            val targetWidth = (page.width * scale).toInt().coerceAtLeast(1)
            val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            bitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun renderImagePage(pageIndex: Int, downsampleForDisplay: Boolean): Bitmap? {
        if (pageIndex !in _imagePages.indices) return null
        val pageInfo = _imagePages[pageIndex]

        return try {
            // First check bounds
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            var stream: InputStream? = context.contentResolver.openInputStream(pageInfo.uri)
            BitmapFactory.decodeStream(stream, null, boundsOptions)
            stream?.close()

            val srcWidth = boundsOptions.outWidth
            val srcHeight = boundsOptions.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) return null

            val decodeOptions = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            if (downsampleForDisplay) {
                // Downsample so display max dimension is around 2048px
                var sampleSize = 1
                val maxDim = max(srcWidth, srcHeight)
                while (maxDim / (sampleSize * 2) >= 2048) {
                    sampleSize *= 2
                }
                decodeOptions.inSampleSize = sampleSize
            } else {
                // For full resolution crop, cap longest side at 4000px
                var sampleSize = 1
                val maxDim = max(srcWidth, srcHeight)
                while (maxDim / (sampleSize * 2) >= 4000) {
                    sampleSize *= 2
                }
                decodeOptions.inSampleSize = sampleSize
            }

            stream = context.contentResolver.openInputStream(pageInfo.uri)
            var baseBitmap = BitmapFactory.decodeStream(stream, null, decodeOptions)
            stream?.close()

            if (baseBitmap == null) return null

            // 1. Apply total rotation (EXIF + manual)
            if (pageInfo.totalRotation != 0) {
                val rotated = ImageProcessingUtils.rotateBitmap(baseBitmap, pageInfo.totalRotation)
                if (rotated != baseBitmap) {
                    baseBitmap.recycle()
                    baseBitmap = rotated
                }
            }

            // 2. Perspective warp if applied
            if (pageInfo.perspectiveQuad != null) {
                val warped = ImageProcessingUtils.warpQuadToRect(baseBitmap, pageInfo.perspectiveQuad)
                if (warped != baseBitmap) {
                    baseBitmap.recycle()
                    baseBitmap = warped
                }
            }

            // 3. Auto-trim status and nav bars if enabled
            if (pageInfo.isAutoTrimmed) {
                val trimmed = ImageProcessingUtils.autoTrimScreenshot(baseBitmap)
                if (trimmed != baseBitmap) {
                    baseBitmap.recycle()
                    baseBitmap = trimmed
                }
            }

            // 4. Enhancement filters and brightness/contrast sliders
            if (pageInfo.filter != EnhanceFilter.ORIGINAL || pageInfo.brightness != 0f || pageInfo.contrast != 0f) {
                val enhanced = ImageProcessingUtils.applyEnhancements(
                    baseBitmap,
                    pageInfo.filter,
                    pageInfo.brightness,
                    pageInfo.contrast
                )
                if (enhanced != baseBitmap) {
                    baseBitmap.recycle()
                    baseBitmap = enhanced
                }
            }

            baseBitmap
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun evictPageFromCache(pageIndex: Int) {
        val evicted = pageCache.remove(pageIndex)
        evicted?.recycle()
    }

    fun invalidateCache() {
        pageCache.values.forEach {
            if (!it.isRecycled) it.recycle()
        }
        pageCache.clear()
    }

    /**
     * Releases system resources, parcel file descriptors, and bitmap caches.
     */
    fun close() {
        invalidateCache()
        _imagePages.clear()

        try {
            pdfRenderer?.close()
        } catch (ignored: Exception) {}
        pdfRenderer = null

        try {
            parcelFileDescriptor?.close()
        } catch (ignored: Exception) {}
        parcelFileDescriptor = null

        pageCount = 0
        isPdf = false
        documentTitle = "Empty Document"
    }
}

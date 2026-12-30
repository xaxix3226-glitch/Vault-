package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.example.data.ai.AiImportRepository
import com.example.data.local.AppDatabase
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImportCacheManager
import java.io.File
import kotlin.math.roundToInt

data class PdfPageCacheKey(
    val pageIndex: Int,
    val targetWidthPx: Int
)

sealed interface PdfOpenError {
    data object PasswordProtected : PdfOpenError
    data class Corrupted(val detail: String) : PdfOpenError
}

/**
 * Thread-safe Android PdfRenderer session designed for continuous vertical scrolling
 * and multi-resolution pinch/double-tap zoom with bounded LRU memory management.
 */
class PdfDocumentSession(
    file: File,
    private val lowRamMode: Boolean = false
) {

    private val lock = Any()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    val pageCount: Int
    val aspectRatios: FloatArray
    val errorType: PdfOpenError?

    // Bounded LRU cache so 200+ page PDFs stay responsive without OOM. A full-width tablet page is
    // about 8MB, so the budget has to hold several of them or scrolling re-renders every page.
    private val cacheBytes: Int = if (lowRamMode) {
        12 * 1024 * 1024
    } else {
        (Runtime.getRuntime().maxMemory() / 8)
            .coerceIn(32L * 1024 * 1024, 64L * 1024 * 1024)
            .toInt()
    }

    @Volatile
    private var closing = false

    private val bitmapCache = object : LruCache<PdfPageCacheKey, Bitmap>(cacheBytes) {
        override fun sizeOf(key: PdfPageCacheKey, value: Bitmap): Int {
            return value.allocationByteCount.coerceAtLeast(1)
        }
    }

    init {
        var openedCount = 0
        var openedRatios = FloatArray(0)
        var failure: PdfOpenError? = null

        try {
            if (!file.exists() || file.length() <= 0L) {
                failure = PdfOpenError.Corrupted("The PDF file is missing or empty.")
            } else {
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                pfd = fd
                val r = PdfRenderer(fd)
                renderer = r
                openedCount = r.pageCount
                if (openedCount <= 0) {
                    failure = PdfOpenError.Corrupted("This PDF document contains 0 pages.")
                } else {
                    val defaultRatio = r.openPage(0).use { p ->
                        val w = p.width.coerceAtLeast(1).toFloat()
                        val h = p.height.coerceAtLeast(1).toFloat()
                        (w / h).coerceIn(0.25f, 3.0f)
                    }
                    // Lazy per-page sizing: 200+ page PDFs open instantly; individual ratios refine on first render
                    openedRatios = FloatArray(openedCount) { defaultRatio }
                }
            }
        } catch (_: SecurityException) {
            failure = PdfOpenError.PasswordProtected
            close()
        } catch (e: Throwable) {
            failure = PdfOpenError.Corrupted(
                e.localizedMessage ?: "This PDF file appears to be corrupted or unsupported."
            )
            close()
        }

        pageCount = openedCount
        aspectRatios = openedRatios
        errorType = failure
    }

    fun getCached(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        // No lock here: this is called on the main thread and LruCache is already thread-safe.
        // Waiting on the render lock would freeze the screen for as long as a page takes to draw.
        return bitmapCache.get(PdfPageCacheKey(pageIndex, targetWidthPx))?.takeIf { !it.isRecycled }
    }

    fun renderPage(pageIndex: Int, targetWidthPx: Int, isWanted: () -> Boolean = { true }): Bitmap? {
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        val maxCap = if (lowRamMode) DataModule.DEFAULT_BASE_MAX_WIDTH_PX else DataModule.MAX_RENDER_WIDTH_PX
        val safeW = targetWidthPx.coerceIn(240, maxCap)
        val key = PdfPageCacheKey(pageIndex, safeW)

        synchronized(lock) {
            bitmapCache.get(key)?.let { if (!it.isRecycled) return it }
            // Skip pages that were scrolled past while waiting for the renderer.
            if (closing || !isWanted()) return null
            val r = renderer ?: return null
            return try {
                r.openPage(pageIndex).use { page ->
                    val pageW = page.width.coerceAtLeast(1).toFloat()
                    val pageH = page.height.coerceAtLeast(1).toFloat()
                    if (pageIndex in aspectRatios.indices) {
                        aspectRatios[pageIndex] = (pageW / pageH).coerceIn(0.25f, 3.0f)
                    }
                    val ratio = safeW.toFloat() / pageW
                    val safeH = (pageH * ratio).roundToInt().coerceIn(1, 5120)
                    val bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmapCache.put(key, bmp)
                    bmp
                }
            } catch (_: OutOfMemoryError) {
                bitmapCache.evictAll()
                System.gc()
                null
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun renderPageForZoom(
        pageIndex: Int,
        viewportWidthPx: Float,
        zoomScale: Float
    ): Bitmap? {
        val targetWidth = DataModule.computeRenderWidthForZoom(viewportWidthPx, zoomScale)
        return renderPage(pageIndex, targetWidth)
    }

    /**
     * Pre-renders adjacent pages around [centerPageIndex] to keep continuous scrolling smooth.
     */
    fun prefetchAdjacentPages(
        centerPageIndex: Int,
        targetWidthPx: Int,
        radius: Int = 1,
        isWanted: () -> Boolean = { true }
    ) {
        if (pageCount <= 0 || errorType != null) return
        val start = (centerPageIndex - radius).coerceAtLeast(0)
        val end = (centerPageIndex + radius).coerceAtMost(pageCount - 1)
        for (idx in start..end) {
            if (idx != centerPageIndex && getCached(idx, targetWidthPx) == null) {
                renderPage(idx, targetWidthPx, isWanted)
            }
        }
    }

    /**
     * Proactively frees cached bitmaps far from [centerPageIndex] so 200+ page PDFs stay light on RAM.
     */
    fun evictDistantPages(centerPageIndex: Int, keepRadius: Int = 8) {
        synchronized(lock) {
            val snapshotKeys = bitmapCache.snapshot().keys
            for (key in snapshotKeys) {
                if (kotlin.math.abs(key.pageIndex - centerPageIndex) > keepRadius) {
                    bitmapCache.remove(key)
                }
            }
        }
    }

    fun cachedEntryCount(): Int {
        return synchronized(lock) {
            bitmapCache.snapshot().size
        }
    }

    fun close() {
        closing = true
        synchronized(lock) {
            bitmapCache.evictAll()
            runCatching { renderer?.close() }
            renderer = null
            runCatching { pfd?.close() }
            pfd = null
        }
    }
}

/**
 * Central DataModule providing Android PdfRenderer sessions, zoom/continuous-scroll
 * calculations, and data-layer dependencies (AppDatabase, StudyVaultRepository, DocumentRenderer).
 */
object DataModule {

    const val MIN_ZOOM_SCALE = 1f
    const val MAX_ZOOM_SCALE = 4f
    const val DOUBLE_TAP_ZOOM_SCALE = 2.5f
    const val MIN_RENDER_WIDTH_PX = 720
    const val DEFAULT_BASE_MAX_WIDTH_PX = 1440
    const val MAX_RENDER_WIDTH_PX = 3600

    fun provideDatabase(context: Context): AppDatabase = AppDatabase.getInstance(context)

    fun provideRepository(context: Context): StudyVaultRepository =
        StudyVaultRepository(provideDatabase(context))

    fun provideAiImportRepository(context: Context): AiImportRepository =
        AiImportRepository(
            context = context.applicationContext,
            database = provideDatabase(context.applicationContext),
            vaultRepository = provideRepository(context.applicationContext)
        )

    fun provideDocumentRenderer(context: Context): DocumentRenderer = DocumentRenderer(context)

    fun openPdfReaderSession(file: File, lowRamMode: Boolean = false): PdfDocumentSession =
        PdfDocumentSession(file, lowRamMode = lowRamMode)

    fun openPdfReaderSession(context: Context, uri: Uri): PdfDocumentSession {
        val filePath = uri.path
        val localFile = if (uri.scheme == "file" && !filePath.isNullOrBlank()) {
            File(filePath)
        } else {
            ImportCacheManager.copyUriToCache(context, uri, isPdfHint = true)
        }
        val lowRam = DeviceCapabilityUtils.getProfile(context).lowRamMode
        return PdfDocumentSession(localFile, lowRamMode = lowRam)
    }

    /**
     * Maps current viewport width and zoom scale into a crisp PdfRenderer target pixel width,
     * stepping cleanly across 1.0x, 1.75x, 2.5x, and 3.25x quality tiers so zoomed pages stay sharp.
     */
    fun computeRenderWidthForZoom(
        viewportWidthPx: Float,
        zoomScale: Float
    ): Int {
        val clampedScale = zoomScale.coerceIn(MIN_ZOOM_SCALE, MAX_ZOOM_SCALE)
        val multiplier = when {
            clampedScale >= 2.9f -> 3.25f
            clampedScale >= 2.15f -> 2.5f
            clampedScale >= 1.35f -> 1.75f
            else -> 1.0f
        }
        val maxCap = if (multiplier == 1.0f) DEFAULT_BASE_MAX_WIDTH_PX else MAX_RENDER_WIDTH_PX
        return (viewportWidthPx.coerceAtLeast(360f) * multiplier)
            .roundToInt()
            .coerceIn(MIN_RENDER_WIDTH_PX, maxCap)
    }

    /**
     * Clamps pan translation offsets within scaled viewport bounds during zoom & pan.
     */
    fun clampPanOffsets(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        zoomScale: Float,
        rawX: Float,
        rawY: Float
    ): Pair<Float, Float> {
        val safeScale = zoomScale.coerceAtLeast(MIN_ZOOM_SCALE)
        val maxX = ((viewportWidthPx * (safeScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((viewportHeightPx * (safeScale - 1f)) / 2f).coerceAtLeast(0f)
        return rawX.coerceIn(-maxX, maxX) to rawY.coerceIn(-maxY, maxY)
    }

    /**
     * Maps vertical drag position on the fast-scroll track to a zero-based PDF page index.
     */
    fun computeFastScrollTargetPage(
        dragY: Float,
        thumbHeightPx: Float,
        usableTrackPx: Float,
        totalPages: Int
    ): Int {
        if (totalPages <= 1) return 0
        val safeTrack = usableTrackPx.coerceAtLeast(1f)
        val y = (dragY - thumbHeightPx / 2f).coerceIn(0f, safeTrack)
        val fraction = y / safeTrack
        return (fraction * (totalPages - 1)).roundToInt().coerceIn(0, totalPages - 1)
    }
}

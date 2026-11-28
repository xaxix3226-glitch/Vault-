package com.example.data.util

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.roundToInt

data class TextRenderResult(
    val filePath: String,
    val sha256Hash: String,
    val sizeBytes: Long,
    val widthPx: Int,
    val heightPx: Int,
    val coverPath: String? = null
)

/**
 * 100% offline renderer that turns formatted exam text + LaTeX + embedded tables/pictures into a
 * continuous 1400px-wide sharp strand (.webp for <= 3000px, streamed multi-slice .png for taller pages)
 * via an offscreen sandboxed WebView + bundled KaTeX/mhchem/STIXTwoText assets.
 */
object MathTextStrandRenderer {

    private const val TAG = "MathTextStrandRenderer"
    const val STRAND_WIDTH_PX = 1400
    const val CHUNK_HEIGHT_LIMIT_PX = 3000
    private const val MAX_TOTAL_STRAND_HEIGHT_PX = 48_000

    @Volatile
    private var cachedMaxTextureSize: Int? = null

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    /**
     * Queries GL_MAX_TEXTURE_SIZE safely using a 1x1 EGL14 pbuffer context so we never
     * allocate any bitmap larger than hardware texture limits support.
     */
    fun getSafeMaxSliceHeightPx(): Int {
        val maxTex = cachedMaxTextureSize ?: queryMaxTextureSize().also { cachedMaxTextureSize = it }
        return minOf(CHUNK_HEIGHT_LIMIT_PX, maxTex).coerceAtLeast(1024)
    }

    private fun queryMaxTextureSize(): Int {
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return 4096
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return 4096

            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            val chosenConfig = configs.firstOrNull() ?: return 4096

            val pbufAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(display, chosenConfig, pbufAttribs, 0)
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, chosenConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT || surface == EGL14.EGL_NO_SURFACE) return 4096

            EGL14.eglMakeCurrent(display, surface, surface, context)
            val maxSize = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxSize, 0)
            val reported = maxSize[0]
            if (reported in 1024..32768) reported else 4096
        } catch (_: Throwable) {
            4096
        } finally {
            runCatching {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(
                        display,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT
                    )
                    if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                    EGL14.eglTerminate(display)
                }
            }
        }
    }

    /**
     * Hardened WebSettings matching offline security requirements:
     * network blocked, content/file URIs disabled; local assets and embedded media
     * are exclusively served through [createLockedWebViewClient].
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun applyHardenedSettings(settings: WebSettings, enableZoomControls: Boolean) {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.loadsImagesAutomatically = true
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.builtInZoomControls = enableZoomControls
        settings.displayZoomControls = false
        settings.textZoom = 100
        settings.blockNetworkLoads = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
    }

    /**
     * Strict offline request router that ONLY serves:
     * 1. `file:///android_asset/<relativePath>` (bundled KaTeX, mhchem, STIX fonts)
     * 2. `file:///sv_media/<fileName>` constrained canonically inside `filesDir/embedded_media/`
     * All external HTTP/HTTPS, content://, and arbitrary file:// requests are blocked (403).
     */
    fun createLockedWebViewClient(
        context: Context,
        onPageFinished: ((WebView?) -> Unit)? = null
    ): WebViewClient {
        val appContext = context.applicationContext
        val mediaRootCanonical = StorageManager.getEmbeddedMediaDir(appContext).canonicalPath

        return object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url ?: return forbiddenResponse()
                val scheme = url.scheme?.lowercase() ?: return forbiddenResponse()
                if (scheme == "about" || scheme == "data") {
                    return null
                }
                if (scheme != "file") {
                    return forbiddenResponse()
                }
                val rawPath = url.path ?: return forbiddenResponse()
                if (rawPath.startsWith("/android_asset/")) {
                    val relAssetPath = rawPath.removePrefix("/android_asset/").trimStart('/')
                    if (relAssetPath.contains("..") || relAssetPath.isBlank()) {
                        return forbiddenResponse()
                    }
                    return try {
                        val stream = appContext.assets.open(relAssetPath)
                        WebResourceResponse(guessMimeType(relAssetPath), null, stream)
                    } catch (_: Throwable) {
                        notFoundResponse()
                    }
                }
                if (rawPath.startsWith("/sv_media/")) {
                    val fileName = rawPath.removePrefix("/sv_media/")
                    if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
                        return forbiddenResponse()
                    }
                    return try {
                        val candidate = File(mediaRootCanonical, fileName)
                        val canon = candidate.canonicalPath
                        if (!canon.startsWith(mediaRootCanonical + File.separator) || !candidate.isFile) {
                            forbiddenResponse()
                        } else {
                            WebResourceResponse(guessMimeType(fileName), null, FileInputStream(candidate))
                        }
                    } catch (_: Throwable) {
                        notFoundResponse()
                    }
                }
                return forbiddenResponse()
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                // Never navigate away from the offline document
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                onPageFinished?.invoke(view)
            }
        }
    }

    private fun forbiddenResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            403,
            "Forbidden",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )

    private fun notFoundResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            404,
            "Not Found",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )

    private fun guessMimeType(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase()) {
            "css" -> "text/css"
            "js" -> "application/javascript"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ttf" -> "font/ttf"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "jpg", "jpeg" -> "image/jpeg"
            "html" -> "text/html"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.', ""))
                ?: "application/octet-stream"
        }
    }

    /**
     * Renders [rawText] to a continuous 1400px-wide white page image inside [targetDir].
     * Uses vertical slices <= minOf(3000px, GL_MAX_TEXTURE_SIZE):
     * - Single slice -> `.webp`
     * - Multi-slice -> lossless streamed `.png` stitched row-by-row on `Dispatchers.IO`.
     * Reports optional chunk progress + ETA back via [onProgress].
     */
    suspend fun renderTextToWebP(
        context: Context,
        rawText: String,
        autoDetectMath: Boolean,
        targetDir: File,
        prefix: String,
        quality: Int = 92,
        coversDir: File? = null,
        showAsPlainText: Boolean = false,
        headerRowEnabled: Boolean = false,
        isAnswerPage: Boolean = false,
        onProgress: ((progressFraction: Float, statusText: String, etaSeconds: Int?) -> Unit)? = null
    ): Result<TextRenderResult> {
        if (rawText.isBlank()) {
            return Result.failure(IllegalArgumentException("Text cannot be empty."))
        }

        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = rawText,
            autoDetectMath = autoDetectMath,
            showAsPlainText = showAsPlainText,
            headerRowEnabled = headerRowEnabled,
            forLivePreview = false,
            pageWidthPx = STRAND_WIDTH_PX,
            isAnswerPage = isAnswerPage
        )

        val profile = DeviceCapabilityUtils.getProfile(context)
        val bitmapConfig = profile.preferredBitmapConfig
        val maxSliceH = getSafeMaxSliceHeightPx()

        return captureAndWriteStrand(
            context = context,
            html = html,
            targetWidthPx = STRAND_WIDTH_PX,
            maxSliceHeightPx = maxSliceH,
            bitmapConfig = bitmapConfig,
            targetDir = targetDir,
            prefix = prefix,
            quality = quality,
            coversDir = coversDir,
            onProgress = onProgress
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun captureAndWriteStrand(
        context: Context,
        html: String,
        targetWidthPx: Int,
        maxSliceHeightPx: Int,
        bitmapConfig: Bitmap.Config,
        targetDir: File,
        prefix: String,
        quality: Int,
        coversDir: File?,
        onProgress: ((progressFraction: Float, statusText: String, etaSeconds: Int?) -> Unit)?
    ): Result<TextRenderResult> = withContext(Dispatchers.Main) {
        runCatching {
            WebView.enableSlowWholeDocumentDraw()
        }

        val activity = context.findActivity()
        val decorRoot = activity?.window?.decorView as? ViewGroup

        var hostLayout: FrameLayout? = null
        var webView: WebView? = null
        var pngWriter: StreamingPngWriter? = null
        var tempPngFile: File? = null
        var coverPath: String? = null

        try {
            onProgress?.invoke(0.05f, "Laying out page...", null)

            val wv = WebView(activity ?: context).apply {
                setBackgroundColor(Color.WHITE)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                setInitialScale(100)
                applyHardenedSettings(settings, enableZoomControls = false)
            }
            webView = wv

            if (decorRoot != null) {
                val host = FrameLayout(activity).apply {
                    alpha = 0f
                    translationX = -32000f
                    translationY = -32000f
                    isClickable = false
                    isFocusable = false
                    addView(
                        wv,
                        FrameLayout.LayoutParams(targetWidthPx, maxSliceHeightPx)
                    )
                }
                decorRoot.addView(
                    host,
                    ViewGroup.LayoutParams(targetWidthPx, maxSliceHeightPx)
                )
                hostLayout = host
            } else {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(targetWidthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(maxSliceHeightPx, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, targetWidthPx, maxSliceHeightPx)
            }

            // 1. Load HTML and wait for KaTeX + fonts + local embedded images
            loadHtmlAndAwaitFinished(context, wv, html)

            var measuredHeightPx = 800
            for (attempt in 0 until 32) {
                val info = evalReadyAndHeight(wv, targetWidthPx)
                measuredHeightPx = info.second
                if (info.first && attempt >= 1) {
                    break
                }
                delay(100L)
            }

            val totalHeightPx = measuredHeightPx.coerceIn(120, MAX_TOTAL_STRAND_HEIGHT_PX)

            if (totalHeightPx <= maxSliceHeightPx) {
                // Single slice fast path -> crisp WebP
                onProgress?.invoke(0.55f, "Rendering page...", null)
                val lp = wv.layoutParams
                if (lp != null) {
                    lp.width = targetWidthPx
                    lp.height = totalHeightPx
                    wv.layoutParams = lp
                }
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(targetWidthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(totalHeightPx, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, targetWidthPx, totalHeightPx)
                awaitVisualCommit(wv)

                val settledHeight = evalReadyAndHeight(wv, targetWidthPx)
                    .second
                    .coerceIn(120, maxSliceHeightPx)
                if (settledHeight != totalHeightPx) {
                    wv.layoutParams?.let {
                        it.height = settledHeight
                        wv.layoutParams = it
                    }
                    wv.measure(
                        View.MeasureSpec.makeMeasureSpec(targetWidthPx, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(settledHeight, View.MeasureSpec.EXACTLY)
                    )
                    wv.layout(0, 0, targetWidthPx, settledHeight)
                    awaitVisualCommit(wv)
                }

                val sliceBmp = allocateSliceBitmap(targetWidthPx, settledHeight, bitmapConfig)
                try {
                    val canvas = Canvas(sliceBmp)
                    canvas.drawColor(Color.WHITE)
                    wv.draw(canvas)

                    onProgress?.invoke(0.85f, "Saving page...", null)
                    withContext(Dispatchers.IO) {
                        if (!targetDir.exists()) targetDir.mkdirs()
                        val outFile = File(
                            targetDir,
                            "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.webp"
                        )
                        val safeQuality = quality.coerceIn(85, 95)
                        val webpBytes = ImageProcessingUtils.compressToWebPBytes(
                            bitmap = sliceBmp,
                            quality = safeQuality,
                            optimizeGrayscale = false
                        )
                        FileOutputStream(outFile).use { fos ->
                            fos.write(webpBytes)
                            fos.fd.sync()
                        }
                        if (coversDir != null) {
                            if (!coversDir.exists()) coversDir.mkdirs()
                            coverPath = buildCoverThumbnail(sliceBmp, coversDir, prefix)
                        }
                        val hash = ImageProcessingUtils.computeFileSha256(outFile.absolutePath).orEmpty()
                        Result.success(
                            TextRenderResult(
                                filePath = outFile.absolutePath,
                                sha256Hash = hash,
                                sizeBytes = outFile.length(),
                                widthPx = sliceBmp.width,
                                heightPx = sliceBmp.height,
                                coverPath = coverPath
                            )
                        )
                    }
                } finally {
                    if (!sliceBmp.isRecycled) sliceBmp.recycle()
                }
            } else {
                // Multi-slice path (up to 3000px chunks) -> stream stitch directly into lossless PNG
                // while keeping WebView viewport <= maxSliceHeightPx
                wv.layoutParams?.let {
                    it.width = targetWidthPx
                    it.height = maxSliceHeightPx
                    wv.layoutParams = it
                }
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(targetWidthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(maxSliceHeightPx, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, targetWidthPx, maxSliceHeightPx)
                awaitVisualCommit(wv)

                val totalChunks = ceil(totalHeightPx.toDouble() / maxSliceHeightPx.toDouble()).toInt().coerceAtLeast(1)
                val outFile = withContext(Dispatchers.IO) {
                    if (!targetDir.exists()) targetDir.mkdirs()
                    File(
                        targetDir,
                        "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.png"
                    )
                }
                tempPngFile = outFile
                val writer = withContext(Dispatchers.IO) {
                    StreamingPngWriter(outFile, targetWidthPx, totalHeightPx)
                }
                pngWriter = writer

                val paintConfig = if (bitmapConfig == Bitmap.Config.RGB_565) {
                    Bitmap.Config.RGB_565
                } else {
                    Bitmap.Config.ARGB_8888
                }
                val startTimeMs = System.currentTimeMillis()
                var chunkIndex = 0
                var topY = 0

                while (topY < totalHeightPx) {
                    val sliceH = minOf(maxSliceHeightPx, totalHeightPx - topY)
                    wv.scrollTo(0, topY)
                    awaitVisualCommit(wv)
                    delay(35L)

                    val actualScrollY = wv.scrollY
                    val translateOffset = -(topY - actualScrollY).toFloat()

                    val sliceBmp = allocateSliceBitmap(targetWidthPx, sliceH, paintConfig)
                    try {
                        val canvas = Canvas(sliceBmp)
                        canvas.drawColor(Color.WHITE)
                        canvas.save()
                        canvas.translate(0f, translateOffset)
                        wv.draw(canvas)
                        canvas.restore()

                        withContext(Dispatchers.IO) {
                            if (chunkIndex == 0 && coversDir != null) {
                                if (!coversDir.exists()) coversDir.mkdirs()
                                coverPath = buildCoverThumbnail(sliceBmp, coversDir, prefix)
                            }
                            writer.writeBitmapSlice(sliceBmp)
                        }
                    } finally {
                        if (!sliceBmp.isRecycled) sliceBmp.recycle()
                    }

                    chunkIndex++
                    topY += sliceH

                    val elapsedMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L)
                    val remainingChunks = (totalChunks - chunkIndex).coerceAtLeast(0)
                    val avgChunkMs = elapsedMs.toDouble() / chunkIndex.toDouble()
                    val estRemainingMs = (remainingChunks * avgChunkMs).roundToInt()
                    val etaSec = if (estRemainingMs >= 2200) ((estRemainingMs + 500) / 1000).coerceAtLeast(1) else null
                    val fraction = (0.12f + 0.80f * (chunkIndex.toFloat() / totalChunks.toFloat())).coerceIn(0.12f, 0.94f)
                    onProgress?.invoke(
                        fraction,
                        "Rendering section $chunkIndex of $totalChunks...",
                        etaSec
                    )
                }

                onProgress?.invoke(0.96f, "Finalizing page...", null)
                withContext(Dispatchers.IO) {
                    writer.finishAndSync()
                    val hash = ImageProcessingUtils.computeFileSha256(outFile.absolutePath).orEmpty()
                    Result.success(
                        TextRenderResult(
                            filePath = outFile.absolutePath,
                            sha256Hash = hash,
                            sizeBytes = outFile.length(),
                            widthPx = targetWidthPx,
                            heightPx = totalHeightPx,
                            coverPath = coverPath
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Chunked WebView capture failed", t)
            runCatching { pngWriter?.close() }
            runCatching { tempPngFile?.delete() }
            runCatching { coverPath?.let { File(it).delete() } }
            Result.failure(t)
        } finally {
            runCatching { pngWriter?.close() }
            runCatching { hostLayout?.let { decorRoot?.removeView(it) } }
            runCatching {
                webView?.stopLoading()
                webView?.destroy()
            }
        }
    }

    private fun allocateSliceBitmap(width: Int, height: Int, preferred: Bitmap.Config): Bitmap {
        return try {
            Bitmap.createBitmap(width, height, preferred)
        } catch (_: OutOfMemoryError) {
            System.gc()
            Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
        }
    }

    private fun buildCoverThumbnail(source: Bitmap, coversDir: File, prefix: String): String? {
        return try {
            val coverW = 400
            val cropHeight = minOf(source.height, (source.width * 1.42f).roundToInt())
            val cropRatio = cropHeight.toFloat() / source.width.coerceAtLeast(1).toFloat()
            val coverH = (coverW * cropRatio).roundToInt().coerceIn(80, 700)
            val coverBmp = Bitmap.createBitmap(coverW, coverH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(coverBmp)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(
                    source,
                    Rect(0, 0, source.width, cropHeight),
                    Rect(0, 0, coverW, coverH),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
                val coverFile = File(
                    coversDir,
                    "cover_${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.webp"
                )
                val bytes = ImageProcessingUtils.compressToWebPBytes(coverBmp, quality = 80, optimizeGrayscale = true)
                FileOutputStream(coverFile).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
                coverFile.absolutePath
            } finally {
                if (!coverBmp.isRecycled) coverBmp.recycle()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadHtmlAndAwaitFinished(context: Context, webView: WebView, html: String) {
        suspendCancellableCoroutine<Unit> { cont ->
            var finished = false
            val mainHandler = Handler(Looper.getMainLooper())
            val timeoutRunnable = Runnable {
                if (!finished && cont.isActive) {
                    finished = true
                    cont.resume(Unit)
                }
            }
            mainHandler.postDelayed(timeoutRunnable, 7000L)

            webView.webViewClient = createLockedWebViewClient(context) {
                if (!finished && cont.isActive) {
                    finished = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    cont.resume(Unit)
                }
            }

            webView.loadDataWithBaseURL(
                "file:///android_asset/",
                html,
                "text/html",
                "UTF-8",
                null
            )

            cont.invokeOnCancellation {
                mainHandler.removeCallbacks(timeoutRunnable)
            }
        }
    }

    private suspend fun evalReadyAndHeight(webView: WebView, targetWidthPx: Int): Pair<Boolean, Int> {
        return suspendCancellableCoroutine { cont ->
            val script = """
                (function() {
                    var el = document.getElementById('sv-page');
                    if (!el) return '0|800';
                    var r = el.getBoundingClientRect();
                    var w = r.width > 0 ? r.width : $targetWidthPx;
                    var h = Math.ceil((r.height || el.scrollHeight || 400) * ($targetWidthPx / w));
                    return (window.__svReady ? '1' : '0') + '|' + h;
                })();
            """.trimIndent()
            webView.evaluateJavascript(script) { raw ->
                val clean = raw?.trim('"', ' ') ?: "0|800"
                val parts = clean.split('|')
                val ready = parts.getOrNull(0) == "1"
                val h = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(120) ?: 800
                if (cont.isActive) cont.resume(ready to h)
            }
        }
    }

    private suspend fun awaitVisualCommit(webView: WebView) {
        suspendCancellableCoroutine<Unit> { cont ->
            var resumed = false
            val mainHandler = Handler(Looper.getMainLooper())
            val fallback = Runnable {
                if (!resumed && cont.isActive) {
                    resumed = true
                    cont.resume(Unit)
                }
            }
            mainHandler.postDelayed(fallback, 240L)
            webView.postVisualStateCallback(System.nanoTime(), object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (!resumed && cont.isActive) {
                        resumed = true
                        mainHandler.removeCallbacks(fallback)
                        cont.resume(Unit)
                    }
                }
            })
        }
    }

    /**
     * Converts a list of image URIs (gallery photos or camera snapshots) into a clean multi-page PDF
     * inside [targetDir], plus a cover thumbnail in [coversDir]. Used by AddPaperScreen Images source.
     */
    fun buildPdfFromImageUris(
        context: Context,
        uris: List<Uri>,
        targetDir: File,
        coversDir: File,
        filePrefix: String = "images_paper"
    ): Result<NoteAttachmentManager.PreparedPdfImport> {
        if (uris.isEmpty()) {
            return Result.failure(IllegalArgumentException("No images selected."))
        }
        if (!targetDir.exists()) targetDir.mkdirs()
        if (!coversDir.exists()) coversDir.mkdirs()

        val outFile = File(
            targetDir,
            "${filePrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.pdf"
        )
        val profile = DeviceCapabilityUtils.getProfile(context)
        val maxWidth = if (profile.lowRamMode) 1280 else 1600
        val pdfDocument = PdfDocument()
        var pageCount = 0
        var coverPath: String? = null

        return try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            uris.forEachIndexed { idx, uri ->
                val bmp = decodeSampledRotatedBitmap(
                    context = context,
                    uri = uri,
                    maxDimPx = maxWidth,
                    preferredConfig = profile.preferredBitmapConfig
                ) ?: throw IllegalStateException("Could not read image ${idx + 1}.")

                try {
                    val pageW = bmp.width.coerceAtLeast(240)
                    val pageH = bmp.height.coerceAtLeast(240)
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)
                    page.canvas.drawBitmap(bmp, 0f, 0f, paint)
                    pdfDocument.finishPage(page)
                    pageCount++

                    if (idx == 0) {
                        coverPath = buildCoverThumbnail(bmp, coversDir, filePrefix)
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            if (pageCount <= 0) {
                throw IllegalStateException("No readable images found.")
            }

            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.fd.sync()
            }

            val hash = ImageProcessingUtils.computeFileSha256(outFile.absolutePath).orEmpty()
            Result.success(
                NoteAttachmentManager.PreparedPdfImport(
                    displayName = "Images ($pageCount ${if (pageCount == 1) "page" else "pages"}).pdf",
                    filePath = outFile.absolutePath,
                    coverPath = coverPath,
                    pageCount = pageCount,
                    sizeBytes = outFile.length(),
                    sha256Hash = hash
                )
            )
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            runCatching { coverPath?.let { File(it).delete() } }
            Result.failure(t)
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    /**
     * Converts a single high-res strand file (.webp or .png) into a shareable temporary PDF file in [outFile].
     * Handles strands taller than GL_MAX_TEXTURE_SIZE cleanly using BitmapRegionDecoder slices.
     */
    fun writeImageStrandToPdf(imageFile: File, outFile: File, lowRamMode: Boolean): Result<File> {
        if (!imageFile.exists() || imageFile.length() <= 0L) {
            return Result.failure(IllegalStateException("Strand image missing on disk."))
        }
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return Result.failure(IllegalStateException("Unable to read strand image bounds."))
        }

        val pageWidth = bounds.outWidth.coerceAtLeast(240)
        val totalHeight = bounds.outHeight.coerceAtLeast(240)
        val maxSliceH = getSafeMaxSliceHeightPx()
        val pdfDocument = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        return try {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, totalHeight, 1).create()
            val page = pdfDocument.startPage(pageInfo)
            page.canvas.drawColor(Color.WHITE)

            if (totalHeight <= maxSliceH) {
                val opts = android.graphics.BitmapFactory.Options().apply {
                    inPreferredConfig = if (lowRamMode) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                }
                val bmp = android.graphics.BitmapFactory.decodeFile(imageFile.absolutePath, opts)
                    ?: throw IllegalStateException("Unable to decode strand image.")
                try {
                    page.canvas.drawBitmap(bmp, 0f, 0f, paint)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            } else {
                @Suppress("DEPRECATION")
                val decoder = android.graphics.BitmapRegionDecoder.newInstance(imageFile.absolutePath, false)
                try {
                    val sliceOpts = android.graphics.BitmapFactory.Options().apply {
                        inPreferredConfig = if (lowRamMode) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                    }
                    var top = 0
                    while (top < totalHeight) {
                        val bottom = minOf(totalHeight, top + maxSliceH)
                        val region = Rect(0, top, pageWidth, bottom)
                        val slice = decoder.decodeRegion(region, sliceOpts)
                        if (slice != null) {
                            try {
                                page.canvas.drawBitmap(slice, 0f, top.toFloat(), paint)
                            } finally {
                                if (!slice.isRecycled) slice.recycle()
                            }
                        }
                        top = bottom
                    }
                } finally {
                    decoder.recycle()
                }
            }

            pdfDocument.finishPage(page)
            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.fd.sync()
            }
            Result.success(outFile)
        } catch (t: Throwable) {
            runCatching { outFile.delete() }
            Result.failure(t)
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    private fun decodeSampledRotatedBitmap(
        context: Context,
        uri: Uri,
        maxDimPx: Int,
        preferredConfig: Bitmap.Config
    ): Bitmap? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while ((bounds.outWidth / (sampleSize * 2)) >= maxDimPx ||
                (bounds.outHeight / (sampleSize * 2)) >= (maxDimPx * 2)
            ) {
                sampleSize *= 2
            }

            val opts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = preferredConfig
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null

            val exifDegrees = ImageProcessingUtils.getExifOrientationDegrees(context, uri)
            val rotated = ImageProcessingUtils.rotateBitmap(decoded, exifDegrees)
            if (rotated !== decoded && !decoded.isRecycled) decoded.recycle()

            val scaled = ImageProcessingUtils.downscaleWidthIfLarger(rotated, maxDimPx)
            if (scaled !== rotated && !rotated.isRecycled) rotated.recycle()
            scaled
        } catch (_: Throwable) {
            null
        }
    }
}

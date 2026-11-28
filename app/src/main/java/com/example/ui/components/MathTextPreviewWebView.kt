package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.MathTextStrandRenderer
import com.example.data.util.RichExamTextFormatter
import com.example.data.util.TextNormalizationUtils
import com.example.data.util.TextPreviewError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private class SvPreviewJsBridge(
    private val onReport: (List<TextPreviewError>) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onRenderReport(json: String) {
        val parsed = parseErrors(json)
        mainHandler.post { onReport(parsed) }
    }

    private fun parseErrors(json: String): List<TextPreviewError> {
        return try {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val line = obj.optInt("line", 1).coerceAtLeast(1)
                    val msg = obj.optString("message", "Formula error")
                    val snippet = obj.optString("snippet", "")
                    val kindStr = obj.optString("kind", "LATEX")
                    val kind = when (kindStr) {
                        "SYMBOL" -> TextPreviewError.Kind.SYMBOL
                        else -> TextPreviewError.Kind.LATEX
                    }
                    add(TextPreviewError(line = line, message = msg, snippet = snippet, kind = kind))
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}

/**
 * Reuses a single hardened, offline WebView across Edit <-> Preview switches and incrementally
 * patches paragraph/block DOM nodes so live previews stay responsive even on low-RAM phones.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable
fun WarmOfflinePreviewPane(
    rawText: String,
    autoDetectMath: Boolean,
    showAsPlainText: Boolean,
    headerRowEnabled: Boolean,
    isVisible: Boolean,
    onErrorsDetected: (List<TextPreviewError>) -> Unit,
    modifier: Modifier = Modifier,
    isAnswerPage: Boolean = false
) {
    val context = LocalContext.current
    val lowRamMode = remember(context) { DeviceCapabilityUtils.getProfile(context).lowRamMode }
    val previewWidthPx = remember(lowRamMode) {
        if (lowRamMode) 960 else MathTextStrandRenderer.STRAND_WIDTH_PX
    }
    val debounceMs = remember(lowRamMode) { if (lowRamMode) 420L else 280L }
    val latestOnErrors by rememberUpdatedState(onErrorsDetected)

    var latestReportErrors by remember { mutableStateOf<List<TextPreviewError>>(emptyList()) }
    var structuralErrors by remember { mutableStateOf<List<TextPreviewError>>(emptyList()) }
    var isUpdatingPreview by remember { mutableStateOf(false) }
    var isShellReady by remember { mutableStateOf(false) }
    var lastAppliedPatchSignature by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(structuralErrors, latestReportErrors) {
        val merged = (structuralErrors + latestReportErrors)
            .distinctBy { "${it.kind}|${it.line}|${it.message}" }
            .sortedBy { it.line }
        latestOnErrors(merged)
    }

    val bridge = remember {
        SvPreviewJsBridge { jsErrors ->
            latestReportErrors = jsErrors
            isUpdatingPreview = false
        }
    }

    val webView = remember(context) {
        WebView(context).apply {
            setBackgroundColor(AndroidColor.WHITE)
            MathTextStrandRenderer.applyHardenedSettings(settings, enableZoomControls = true)
            if (lowRamMode) {
                setInitialScale(25)
            }
            addJavascriptInterface(bridge, "SvBridge")
            webViewClient = MathTextStrandRenderer.createLockedWebViewClient(context) {
                isShellReady = true
                isUpdatingPreview = false
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.removeJavascriptInterface("SvBridge")
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    // Boot empty preview shell once immediately so switching to Preview is instant
    LaunchedEffect(webView) {
        if (!isShellReady) {
            val baseShell = withContext(Dispatchers.Default) {
                RichExamTextFormatter.buildOfflineHtml(
                    rawText = rawText,
                    autoDetectMath = autoDetectMath,
                    showAsPlainText = showAsPlainText,
                    headerRowEnabled = headerRowEnabled,
                    forLivePreview = true,
                    pageWidthPx = previewWidthPx,
                    isAnswerPage = isAnswerPage
                )
            }
            isUpdatingPreview = true
            webView.loadDataWithBaseURL(
                "file:///android_asset/",
                baseShell,
                "text/html",
                "UTF-8",
                null
            )
            lastAppliedPatchSignature = "$rawText|$autoDetectMath|$showAsPlainText|$headerRowEnabled|$isAnswerPage"
        }
    }

    // Incremental block patching on edits after debounce
    LaunchedEffect(
        rawText,
        autoDetectMath,
        showAsPlainText,
        headerRowEnabled,
        isAnswerPage,
        isShellReady,
        isVisible
    ) {
        structuralErrors = TextNormalizationUtils.precheckStructuralErrors(
            rawText = rawText,
            autoDetectMath = autoDetectMath,
            showAsPlainText = showAsPlainText
        )

        val sig = "$rawText|$autoDetectMath|$showAsPlainText|$headerRowEnabled|$isAnswerPage"
        if (!isShellReady || sig == lastAppliedPatchSignature) return@LaunchedEffect

        isUpdatingPreview = true
        if (isVisible) {
            delay(120L)
        } else {
            delay(debounceMs)
        }

        val patchJson = withContext(Dispatchers.Default) {
            RichExamTextFormatter.buildPatchBlocksJson(
                rawText = rawText,
                autoDetectMath = autoDetectMath,
                showAsPlainText = showAsPlainText,
                headerRowEnabled = headerRowEnabled,
                isAnswerPage = isAnswerPage
            )
        }
        lastAppliedPatchSignature = sig
        val jsCall = "__svPatchBlocks(${JSONObject.quote(patchJson)});"
        webView.evaluateJavascript(jsCall) { ok ->
            if (ok != "true") {
                val fallbackHtml = RichExamTextFormatter.buildOfflineHtml(
                    rawText = rawText,
                    autoDetectMath = autoDetectMath,
                    showAsPlainText = showAsPlainText,
                    headerRowEnabled = headerRowEnabled,
                    forLivePreview = true,
                    pageWidthPx = previewWidthPx,
                    isAnswerPage = isAnswerPage
                )
                webView.loadDataWithBaseURL(
                    "file:///android_asset/",
                    fallbackHtml,
                    "text/html",
                    "UTF-8",
                    null
                )
            } else {
                isUpdatingPreview = false
            }
        }
    }

    Box(modifier = modifier.background(Color.White)) {
        AndroidView(
            factory = { webView },
            update = { wv ->
                wv.visibility = if (isVisible) View.VISIBLE else View.GONE
            },
            modifier = Modifier.fillMaxSize()
        )

        if (isVisible && (!isShellReady || isUpdatingPreview)) {
            PreviewShimmerOverlay(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PreviewShimmerOverlay(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "preview_shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_shift"
    )
    val brush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFF0F4F3).copy(alpha = 0.85f),
            Color(0xFFE0EAE8).copy(alpha = 0.92f),
            Color(0xFFF0F4F3).copy(alpha = 0.85f)
        ),
        start = Offset(shift - 300f, 0f),
        end = Offset(shift + 300f, 300f)
    )
    Column(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.65f))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.45f)
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(brush)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(brush)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(brush)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.64f)
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(brush)
        )
    }
}

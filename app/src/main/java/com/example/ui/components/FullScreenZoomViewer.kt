package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.DataModule
import com.example.data.util.AppearanceSettings
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.LocalPaperDisplayMode
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import java.io.File
import java.util.Locale

/**
 * Full-screen zoom viewer with pure black background.
 * Supports pinch-to-zoom, double-tap toggle between fit-to-width (1x) and 2.5x,
 * clamped drag-to-pan, swipe-down to exit, OOM retry, and PaperDisplayMode filters.
 */
@Composable
fun FullScreenZoomViewer(
    imageFile: File,
    contentDescription: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val memoryProfile = remember(context) { DeviceCapabilityUtils.getProfile(context) }
    val paperMode = LocalPaperDisplayMode.current
    val colorFilter = remember(paperMode) { AppearanceSettings.paperColorFilter(paperMode) }
    val sheetBg = remember(paperMode) { AppearanceSettings.paperSheetBackground(paperMode) }
    val warmScrim = remember(paperMode) { AppearanceSettings.paperWarmScrim(paperMode) }

    var scale by remember(imageFile.absolutePath) { mutableFloatStateOf(1f) }
    var offset by remember(imageFile.absolutePath) { mutableStateOf(Offset.Zero) }
    var swipeDismissY by remember(imageFile.absolutePath) { mutableFloatStateOf(0f) }
    var retryAttempt by remember(imageFile.absolutePath) { mutableIntStateOf(0) }

    var decodeState by remember(imageFile.absolutePath, imageFile.lastModified()) {
        mutableStateOf<StrandDecodeResult?>(null)
    }

    LaunchedEffect(imageFile.absolutePath, imageFile.lastModified(), retryAttempt, memoryProfile.lowRamMode) {
        decodeState = null
        val tileDim = if (retryAttempt > 0) {
            (memoryProfile.maxTileDimension / 2).coerceAtLeast(512)
        } else {
            memoryProfile.maxTileDimension
        }
        val config = if (retryAttempt > 0) Bitmap.Config.RGB_565 else memoryProfile.preferredBitmapConfig
        decodeState = decodeStrandTilesResult(
            file = imageFile,
            maxTileDimension = tileDim,
            bitmapConfig = config
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("fullscreen_zoom_viewer")
        ) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.toPx() }
            val viewportHeightPx = with(density) { maxHeight.toPx() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(imageFile.absolutePath, viewportWidthPx, viewportHeightPx) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(
                                DataModule.MIN_ZOOM_SCALE,
                                DataModule.MAX_ZOOM_SCALE
                            )
                            scale = newScale
                            if (newScale > 1.01f) {
                                swipeDismissY = 0f
                                val (clampedX, clampedY) = DataModule.clampPanOffsets(
                                    viewportWidthPx = viewportWidthPx,
                                    viewportHeightPx = viewportHeightPx,
                                    zoomScale = newScale,
                                    rawX = offset.x + pan.x,
                                    rawY = offset.y + pan.y
                                )
                                offset = Offset(clampedX, clampedY)
                            } else {
                                offset = Offset.Zero
                                if (pan.y > 0f || swipeDismissY > 0f) {
                                    swipeDismissY = (swipeDismissY + pan.y).coerceAtLeast(0f)
                                    if (swipeDismissY > 220f) {
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(imageFile.absolutePath) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = DataModule.MIN_ZOOM_SCALE
                                    offset = Offset.Zero
                                } else {
                                    scale = DataModule.DOUBLE_TAP_ZOOM_SCALE
                                    offset = Offset.Zero
                                }
                            }
                        )
                    }
            ) {
                when (val state = decodeState) {
                    null -> {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    is StrandDecodeResult.Error -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BrokenImage,
                                contentDescription = null,
                                tint = WarmAmber,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { retryAttempt++ },
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("zoom_viewer_retry_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                    is StrandDecodeResult.Success -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState(), enabled = scale <= 1.05f)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y + swipeDismissY
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(sheetBg)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        state.tiles.forEachIndexed { idx, tile ->
                                            Image(
                                                bitmap = tile.imageBitmap,
                                                contentDescription = if (idx == 0) contentDescription else null,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(tile.aspectRatio),
                                                contentScale = ContentScale.FillWidth,
                                                colorFilter = colorFilter
                                            )
                                        }
                                    }
                                    if (warmScrim != null) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(warmScrim)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Close button (top right)
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_zoom_viewer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close full-screen viewer",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Subtle zoom hint badge at top left
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(16.dp)
                ) {
                    Text(
                        text = if (scale > 1.05f) {
                            "${String.format(Locale.US, "%.1f", scale)}x • Drag to pan"
                        } else {
                            "Pinch or double-tap to zoom"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

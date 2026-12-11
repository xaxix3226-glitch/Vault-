package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.util.AppearanceSettings
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.LocalPaperDisplayMode
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StrandTile(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
    val aspectRatio: Float
)

sealed interface StrandDecodeResult {
    data class Success(val tiles: List<StrandTile>) : StrandDecodeResult
    data class Error(val message: String, val isOutOfMemory: Boolean = false) : StrandDecodeResult
}

suspend fun decodeStrandTiles(
    file: File,
    maxTileDimension: Int = 2048,
    bitmapConfig: Bitmap.Config = Bitmap.Config.ARGB_8888
): List<StrandTile> {
    return when (val res = decodeStrandTilesResult(file, maxTileDimension, bitmapConfig)) {
        is StrandDecodeResult.Success -> res.tiles
        is StrandDecodeResult.Error -> emptyList()
    }
}

/**
 * Loads a potentially very tall strand image file safely by slicing it into crisp
 * BitmapRegionDecoder tiles <= maxTileDimension px high, with automatic BitmapFactory fallback
 * and explicit OutOfMemoryError handling so WebP/PNG/JPEG strands never crash low-RAM phones.
 */
suspend fun decodeStrandTilesResult(
    file: File,
    maxTileDimension: Int = 2048,
    bitmapConfig: Bitmap.Config = Bitmap.Config.ARGB_8888
): StrandDecodeResult = withContext(Dispatchers.IO) {
    if (!file.exists() || file.length() <= 0L) {
        return@withContext StrandDecodeResult.Error("Image file not found on device (${file.name}).")
    }
    try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) {
            return@withContext StrandDecodeResult.Error("Could not read image dimensions (${file.name}).")
        }

        var sampleSize = 1
        while (width / (sampleSize * 2) >= maxTileDimension) {
            sampleSize *= 2
        }

        if (height <= maxTileDimension && width <= maxTileDimension) {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = bitmapConfig
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return@withContext StrandDecodeResult.Error("Could not decode image (${file.name}).")
            return@withContext StrandDecodeResult.Success(
                listOf(
                    StrandTile(
                        bitmap = bmp,
                        imageBitmap = bmp.asImageBitmap(),
                        aspectRatio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                    )
                )
            )
        }

        // Try BitmapRegionDecoder first for memory-efficient tall strands
        val regionTiles = try {
            val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(file.absolutePath)
            } else {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(file.absolutePath, false)
            }
            val list = mutableListOf<StrandTile>()
            try {
                val sliceHeightSrc = maxTileDimension * sampleSize
                var top = 0
                while (top < height) {
                    val bottom = minOf(top + sliceHeightSrc, height)
                    val rect = Rect(0, top, width, bottom)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = bitmapConfig
                    }
                    val tileBmp = decoder.decodeRegion(rect, opts)
                    if (tileBmp != null) {
                        list.add(
                            StrandTile(
                                bitmap = tileBmp,
                                imageBitmap = tileBmp.asImageBitmap(),
                                aspectRatio = tileBmp.width.toFloat() / tileBmp.height.coerceAtLeast(1).toFloat()
                            )
                        )
                    }
                    top = bottom
                }
            } finally {
                decoder.recycle()
            }
            list
        } catch (oom: OutOfMemoryError) {
            System.gc()
            throw oom
        } catch (e: Exception) {
            Log.w("StrandImageDisplay", "BitmapRegionDecoder fallback for ${file.name}: ${e.message}")
            emptyList()
        }

        if (regionTiles.isNotEmpty()) {
            return@withContext StrandDecodeResult.Success(regionTiles)
        }

        // Fallback: decode full bitmap safely with inSampleSize and slice into <=maxTileDimension px vertical tiles
        var fullSample = sampleSize
        while ((height / fullSample) > maxTileDimension * 3 || (width / fullSample) > maxTileDimension) {
            fullSample *= 2
        }
        val fullOpts = BitmapFactory.Options().apply {
            inSampleSize = fullSample
            inPreferredConfig = bitmapConfig
        }
        val fullBmp = BitmapFactory.decodeFile(file.absolutePath, fullOpts)
            ?: return@withContext StrandDecodeResult.Error("Could not decode image (${file.name}).")
        if (fullBmp.height <= maxTileDimension) {
            return@withContext StrandDecodeResult.Success(
                listOf(
                    StrandTile(
                        bitmap = fullBmp,
                        imageBitmap = fullBmp.asImageBitmap(),
                        aspectRatio = fullBmp.width.toFloat() / fullBmp.height.coerceAtLeast(1).toFloat()
                    )
                )
            )
        }

        val fallbackTiles = mutableListOf<StrandTile>()
        var topY = 0
        while (topY < fullBmp.height) {
            val sliceH = minOf(maxTileDimension, fullBmp.height - topY)
            val sliceBmp = Bitmap.createBitmap(fullBmp, 0, topY, fullBmp.width, sliceH)
            fallbackTiles.add(
                StrandTile(
                    bitmap = sliceBmp,
                    imageBitmap = sliceBmp.asImageBitmap(),
                    aspectRatio = sliceBmp.width.toFloat() / sliceBmp.height.coerceAtLeast(1).toFloat()
                )
            )
            topY += sliceH
        }
        if (fallbackTiles.isNotEmpty()) {
            fullBmp.recycle()
        }
        if (fallbackTiles.isEmpty()) {
            StrandDecodeResult.Error("Could not render image (${file.name}).")
        } else {
            StrandDecodeResult.Success(fallbackTiles)
        }
    } catch (oom: OutOfMemoryError) {
        Log.e("StrandImageDisplay", "OutOfMemoryError decoding strand ${file.name}", oom)
        System.gc()
        StrandDecodeResult.Error(
            message = "Low memory while loading ${file.name}. Tap Retry to try again.",
            isOutOfMemory = true
        )
    } catch (t: Throwable) {
        Log.e("StrandImageDisplay", "Failed decoding strand tiles for ${file.name}", t)
        StrandDecodeResult.Error("Could not render image (${file.name}).")
    }
}

/**
 * Renders a question or answer strand edge-to-edge at full screen width,
 * with zero fixed-height boxes and zero padding, suitable for continuous vertical scrolling.
 * Applies the user's display-time PaperDisplayMode without modifying stored files.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StrandImageDisplay(
    imageFile: File,
    contentDescription: String,
    modifier: Modifier = Modifier,
    keepPreviousWhileLoading: Boolean = false,
    onReadyStateChanged: (Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val memoryProfile = remember(context) { DeviceCapabilityUtils.getProfile(context) }
    val paperMode = LocalPaperDisplayMode.current
    val colorFilter = remember(paperMode) { AppearanceSettings.paperColorFilter(paperMode) }
    val sheetBg = remember(paperMode) { AppearanceSettings.paperSheetBackground(paperMode) }
    val warmScrim = remember(paperMode) { AppearanceSettings.paperWarmScrim(paperMode) }

    val fileKey = "${imageFile.absolutePath}_${imageFile.lastModified()}"
    var retryAttempt by remember(fileKey) { mutableIntStateOf(0) }
    var decodeState by remember { mutableStateOf<StrandDecodeResult?>(null) }
    var loadedKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(decodeState) {
        onReadyStateChanged(decodeState is StrandDecodeResult.Success)
    }

    LaunchedEffect(fileKey, keepPreviousWhileLoading, retryAttempt, memoryProfile.lowRamMode) {
        if (!keepPreviousWhileLoading && (loadedKey != fileKey || retryAttempt > 0)) {
            decodeState = null
        }
        val effectiveTileDim = if (retryAttempt > 0) {
            (memoryProfile.maxTileDimension / 2).coerceAtLeast(512)
        } else {
            memoryProfile.maxTileDimension
        }
        val effectiveConfig = if (retryAttempt > 0) {
            Bitmap.Config.RGB_565
        } else {
            memoryProfile.preferredBitmapConfig
        }
        decodeState = decodeStrandTilesResult(
            file = imageFile,
            maxTileDimension = effectiveTileDim,
            bitmapConfig = effectiveConfig
        )
        loadedKey = fileKey
    }

    when (val state = decodeState) {
        null -> {
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(sheetBg),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = DeepTeal)
            }
        }
        is StrandDecodeResult.Success -> {
            val clickModifier = if (onClick != null || onDoubleClick != null || onLongClick != null) {
                Modifier.combinedClickable(
                    onClick = { onClick?.invoke() },
                    onDoubleClick = onDoubleClick,
                    onLongClick = onLongClick
                )
            } else {
                Modifier
            }
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .background(sheetBg)
                    .then(clickModifier)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    state.tiles.forEachIndexed { index, tile ->
                        Image(
                            bitmap = tile.imageBitmap,
                            contentDescription = if (index == 0) contentDescription else null,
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
        is StrandDecodeResult.Error -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(20.dp)
                    .testTag("strand_decode_error_box"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = null,
                    tint = WarmAmber
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedButton(
                    onClick = { retryAttempt++ },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("strand_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry")
                }
            }
        }
    }
}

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepTeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StrandTile(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
    val aspectRatio: Float
)

/**
 * Loads a potentially very tall strand image file safely by slicing it into crisp
 * BitmapRegionDecoder tiles <= 2048px high, with automatic BitmapFactory fallback so
 * WebP/PNG/JPEG strands never fail to render on any Android device.
 */
suspend fun decodeStrandTiles(file: File, maxTileDimension: Int = 2048): List<StrandTile> =
    withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext emptyList()
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@withContext emptyList()

            var sampleSize = 1
            while (width / (sampleSize * 2) >= maxTileDimension) {
                sampleSize *= 2
            }

            if (height <= maxTileDimension && width <= maxTileDimension) {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext emptyList()
                return@withContext listOf(
                    StrandTile(
                        bitmap = bmp,
                        imageBitmap = bmp.asImageBitmap(),
                        aspectRatio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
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
                            inPreferredConfig = Bitmap.Config.ARGB_8888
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
            } catch (e: Exception) {
                Log.w("StrandImageDisplay", "BitmapRegionDecoder fallback for ${file.name}: ${e.message}")
                emptyList()
            }

            if (regionTiles.isNotEmpty()) {
                return@withContext regionTiles
            }

            // Fallback: decode full bitmap safely with inSampleSize and slice into <=2048px vertical tiles
            var fullSample = sampleSize
            while ((height / fullSample) > maxTileDimension * 3 || (width / fullSample) > maxTileDimension) {
                fullSample *= 2
            }
            val fullOpts = BitmapFactory.Options().apply {
                inSampleSize = fullSample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val fullBmp = BitmapFactory.decodeFile(file.absolutePath, fullOpts) ?: return@withContext emptyList()
            if (fullBmp.height <= maxTileDimension) {
                return@withContext listOf(
                    StrandTile(
                        bitmap = fullBmp,
                        imageBitmap = fullBmp.asImageBitmap(),
                        aspectRatio = fullBmp.width.toFloat() / fullBmp.height.coerceAtLeast(1).toFloat()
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
            fallbackTiles
        } catch (e: Exception) {
            Log.e("StrandImageDisplay", "Failed decoding strand tiles for ${file.name}", e)
            emptyList()
        }
    }

/**
 * Renders a question or answer strand edge-to-edge at full screen width,
 * with zero fixed-height boxes and zero padding, suitable for continuous vertical scrolling.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StrandImageDisplay(
    imageFile: File,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    var tiles by remember(imageFile.absolutePath, imageFile.lastModified()) {
        mutableStateOf<List<StrandTile>?>(null)
    }

    LaunchedEffect(imageFile.absolutePath, imageFile.lastModified()) {
        tiles = decodeStrandTiles(imageFile)
    }

    val loadedTiles = tiles
    if (loadedTiles == null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = DeepTeal)
        }
    } else if (loadedTiles.isNotEmpty()) {
        val clickModifier = if (onClick != null || onLongClick != null) {
            Modifier.combinedClickable(
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick
            )
        } else {
            Modifier
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .background(Color.White)
                .then(clickModifier)
        ) {
            loadedTiles.forEachIndexed { index, tile ->
                Image(
                    bitmap = tile.imageBitmap,
                    contentDescription = if (index == 0) contentDescription else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(tile.aspectRatio),
                    contentScale = ContentScale.FillWidth
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(Color(0xFFF8FAFC))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Could not render image (${imageFile.name})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

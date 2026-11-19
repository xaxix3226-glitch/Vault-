package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.util.CropFragment
import com.example.data.util.DocumentRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive full-screen rectangular box cropper for a single Paper or Memo page.
 * Allows dragging corners, edges, or interior box, rotating non-PDF images,
 * adding the full page in one tap, or adding the cropped region to the extraction tray.
 */
@Composable
fun BoxCropDialog(
    renderer: DocumentRenderer,
    pageIndex: Int,
    docVersion: Int,
    slotLabel: String,
    accentColor: Color,
    onRotatePage: (clockwise: Boolean) -> Unit,
    onAddFragment: (CropFragment) -> Unit,
    onDismiss: () -> Unit
) {
    var pageBitmap by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }

    // Initial comfortable inset box so corners are immediately grabbable
    var leftFrac by remember(pageIndex) { mutableFloatStateOf(0.06f) }
    var topFrac by remember(pageIndex) { mutableFloatStateOf(0.12f) }
    var rightFrac by remember(pageIndex) { mutableFloatStateOf(0.94f) }
    var bottomFrac by remember(pageIndex) { mutableFloatStateOf(0.62f) }

    LaunchedEffect(docVersion, pageIndex) {
        pageBitmap = withContext(Dispatchers.IO) {
            renderer.renderPage(pageIndex, scale = 2.0f)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B1220))
                .testTag("box_crop_dialog")
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("crop_dialog_close")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel crop", tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "$slotLabel • Page ${pageIndex + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Drag corners around question • Margins auto-trim",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!renderer.isPdf) {
                        IconButton(
                            onClick = { onRotatePage(false) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.RotateLeft, contentDescription = "Rotate left", tint = Color.White)
                        }
                        IconButton(
                            onClick = { onRotatePage(true) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.RotateRight, contentDescription = "Rotate right", tint = Color.White)
                        }
                    }

                    TextButton(
                        onClick = {
                            leftFrac = 0.03f
                            topFrac = 0.03f
                            rightFrac = 0.97f
                            bottomFrac = 0.97f
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("crop_reset_box_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset", color = Color.White)
                    }
                }
            }

            // Main Interactive Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = pageBitmap
                if (bmp == null || bmp.isRecycled) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = accentColor)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Loading page...",
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    val density = LocalDensity.current
                    val availW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val availH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                    val scaleFit = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                    val dispWPx = (bmp.width * scaleFit).coerceAtLeast(48f)
                    val dispHPx = (bmp.height * scaleFit).coerceAtLeast(48f)
                    val dispWDp = with(density) { dispWPx.toDp() }
                    val dispHDp = with(density) { dispHPx.toDp() }

                    val minFracW = (64f / dispWPx).coerceIn(0.05f, 0.35f)
                    val minFracH = (48f / dispHPx).coerceIn(0.04f, 0.35f)
                    val handleTouchDp = 44.dp
                    val handleTouchHalfPx = with(density) { (handleTouchDp / 2).roundToPx() }

                    val latestLeft by rememberUpdatedState(leftFrac)
                    val latestTop by rememberUpdatedState(topFrac)
                    val latestRight by rememberUpdatedState(rightFrac)
                    val latestBottom by rememberUpdatedState(bottomFrac)

                    Box(
                        modifier = Modifier
                            .size(width = dispWDp, height = dispHDp)
                            .background(Color.White)
                            .testTag("crop_image_canvas")
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Page ${pageIndex + 1} crop view",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillBounds
                        )

                        // Dimming outside rect + crop outline + rule-of-thirds grid
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val l = latestLeft * size.width
                            val t = latestTop * size.height
                            val r = latestRight * size.width
                            val b = latestBottom * size.height

                            val overlayPath = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                                addRect(androidx.compose.ui.geometry.Rect(l, t, r, b))
                            }
                            drawPath(overlayPath, color = Color.Black.copy(alpha = 0.56f))

                            // Crisp border
                            drawRect(
                                color = accentColor,
                                topLeft = Offset(l, t),
                                size = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
                                style = Stroke(width = 2.5.dp.toPx())
                            )

                            // Subtle interior guide lines
                            val thirdW = (r - l) / 3f
                            val thirdH = (b - t) / 3f
                            for (i in 1..2) {
                                drawLine(
                                    color = Color.White.copy(alpha = 0.35f),
                                    start = Offset(l + thirdW * i, t),
                                    end = Offset(l + thirdW * i, b),
                                    strokeWidth = 1.dp.toPx()
                                )
                                drawLine(
                                    color = Color.White.copy(alpha = 0.35f),
                                    start = Offset(l, t + thirdH * i),
                                    end = Offset(r, t + thirdH * i),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        }

                        // Interior drag surface to move entire box cleanly
                        val rectLeftPx = (leftFrac * dispWPx).roundToInt()
                        val rectTopPx = (topFrac * dispHPx).roundToInt()
                        val rectWPx = ((rightFrac - leftFrac) * dispWPx).roundToInt().coerceAtLeast(1)
                        val rectHPx = ((bottomFrac - topFrac) * dispHPx).roundToInt().coerceAtLeast(1)

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(rectLeftPx, rectTopPx) }
                                .size(
                                    width = with(density) { rectWPx.toDp() },
                                    height = with(density) { rectHPx.toDp() }
                                )
                                .pointerInput(pageIndex, dispWPx, dispHPx) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val dx = dragAmount.x / dispWPx
                                        val dy = dragAmount.y / dispHPx
                                        val wFrac = latestRight - latestLeft
                                        val hFrac = latestBottom - latestTop
                                        val newL = (latestLeft + dx).coerceIn(0f, (1f - wFrac).coerceAtLeast(0f))
                                        val newT = (latestTop + dy).coerceIn(0f, (1f - hFrac).coerceAtLeast(0f))
                                        leftFrac = newL
                                        rightFrac = newL + wFrac
                                        topFrac = newT
                                        bottomFrac = newT + hFrac
                                    }
                                }
                        )

                        // Corner handle helper
                        @Composable
                        fun CornerHandle(
                            xFrac: Float,
                            yFrac: Float,
                            tag: String,
                            onDrag: (dxFrac: Float, dyFrac: Float) -> Unit
                        ) {
                            val cx = (xFrac * dispWPx).roundToInt()
                            val cy = (yFrac * dispHPx).roundToInt()
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(cx - handleTouchHalfPx, cy - handleTouchHalfPx) }
                                    .size(handleTouchDp)
                                    .pointerInput(pageIndex, dispWPx, dispHPx, tag) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            onDrag(dragAmount.x / dispWPx, dragAmount.y / dispHPx)
                                        }
                                    }
                                    .testTag(tag),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = accentColor,
                                    border = BorderStroke(2.dp, Color.White),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier.size(18.dp)
                                ) {}
                            }
                        }

                        // Top-Left
                        CornerHandle(leftFrac, topFrac, "crop_handle_tl") { dx, dy ->
                            leftFrac = (latestLeft + dx).coerceIn(0f, (latestRight - minFracW).coerceAtLeast(0f))
                            topFrac = (latestTop + dy).coerceIn(0f, (latestBottom - minFracH).coerceAtLeast(0f))
                        }
                        // Top-Right
                        CornerHandle(rightFrac, topFrac, "crop_handle_tr") { dx, dy ->
                            rightFrac = (latestRight + dx).coerceIn((latestLeft + minFracW).coerceAtMost(1f), 1f)
                            topFrac = (latestTop + dy).coerceIn(0f, (latestBottom - minFracH).coerceAtLeast(0f))
                        }
                        // Bottom-Left
                        CornerHandle(leftFrac, bottomFrac, "crop_handle_bl") { dx, dy ->
                            leftFrac = (latestLeft + dx).coerceIn(0f, (latestRight - minFracW).coerceAtLeast(0f))
                            bottomFrac = (latestBottom + dy).coerceIn((latestTop + minFracH).coerceAtMost(1f), 1f)
                        }
                        // Bottom-Right
                        CornerHandle(rightFrac, bottomFrac, "crop_handle_br") { dx, dy ->
                            rightFrac = (latestRight + dx).coerceIn((latestLeft + minFracW).coerceAtMost(1f), 1f)
                            bottomFrac = (latestBottom + dy).coerceIn((latestTop + minFracH).coerceAtMost(1f), 1f)
                        }
                    }
                }
            }

            // Bottom Action Bar
            Surface(
                color = Color(0xFF141E30),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            onAddFragment(CropFragment(pageIndex = pageIndex))
                        },
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("crop_add_full_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CropFree,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Full Page", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            onAddFragment(
                                CropFragment(
                                    pageIndex = pageIndex,
                                    left = leftFrac,
                                    top = topFrac,
                                    right = rightFrac,
                                    bottom = bottomFrac
                                )
                            )
                        },
                        enabled = pageBitmap != null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("crop_add_selection_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Crop to $slotLabel", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

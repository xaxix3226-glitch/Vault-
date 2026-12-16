package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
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
import androidx.compose.ui.input.pointer.positionChange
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
    initialFragment: CropFragment? = null,
    onRotatePage: (clockwise: Boolean) -> Unit,
    onAddFragment: (CropFragment) -> Unit,
    onDismiss: () -> Unit
) {
    var pageBitmap by remember(docVersion, pageIndex) { mutableStateOf<Bitmap?>(null) }

    val startLeft = when {
        initialFragment == null -> 0.06f
        initialFragment.isFullPage -> 0f
        else -> initialFragment.left.coerceIn(0f, 0.95f)
    }
    val startTop = when {
        initialFragment == null -> 0.12f
        initialFragment.isFullPage -> 0f
        else -> initialFragment.top.coerceIn(0f, 0.95f)
    }
    val startRight = when {
        initialFragment == null -> 0.94f
        initialFragment.isFullPage -> 1f
        else -> initialFragment.right.coerceIn((startLeft + 0.05f).coerceAtMost(1f), 1f)
    }
    val startBottom = when {
        initialFragment == null -> 0.62f
        initialFragment.isFullPage -> 1f
        else -> initialFragment.bottom.coerceIn((startTop + 0.05f).coerceAtMost(1f), 1f)
    }

    // Start on existing crop (whole page if selected without crop), or inset box if unselected
    var leftFrac by remember(pageIndex, initialFragment) { mutableFloatStateOf(startLeft) }
    var topFrac by remember(pageIndex, initialFragment) { mutableFloatStateOf(startTop) }
    var rightFrac by remember(pageIndex, initialFragment) { mutableFloatStateOf(startRight) }
    var bottomFrac by remember(pageIndex, initialFragment) { mutableFloatStateOf(startBottom) }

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
            val isPageBitmapReady = pageBitmap != null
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
                            if (initialFragment != null) {
                                leftFrac = startLeft
                                topFrac = startTop
                                rightFrac = startRight
                                bottomFrac = startBottom
                            } else {
                                leftFrac = 0.03f
                                topFrac = 0.03f
                                rightFrac = 0.97f
                                bottomFrac = 0.97f
                            }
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
                    .padding(24.dp),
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
                    val handleTouchDp = 44.dp
                    val handleTouchPx = with(density) { handleTouchDp.toPx() }
                    val handleTouchHalfPx = with(density) { (handleTouchDp / 2).roundToPx() }
                    val availW = (with(density) { maxWidth.toPx() } - handleTouchPx).coerceAtLeast(48f)
                    val availH = (with(density) { maxHeight.toPx() } - handleTouchPx).coerceAtLeast(48f)
                    val scaleFit = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                    val dispWPx = (bmp.width * scaleFit).coerceAtLeast(48f)
                    val dispHPx = (bmp.height * scaleFit).coerceAtLeast(48f)
                    val dispWDp = with(density) { dispWPx.toDp() }
                    val dispHDp = with(density) { dispHPx.toDp() }

                    val minFracW = (64f / dispWPx).coerceIn(0.05f, 0.35f)
                    val minFracH = (48f / dispHPx).coerceIn(0.04f, 0.35f)

                    val latestLeft by rememberUpdatedState(leftFrac)
                    val latestTop by rememberUpdatedState(topFrac)
                    val latestRight by rememberUpdatedState(rightFrac)
                    val latestBottom by rememberUpdatedState(bottomFrac)

                    val cornerHitRadiusPx = with(density) { 40.dp.toPx() }

                    Box(
                        modifier = Modifier
                            .size(width = dispWDp + handleTouchDp, height = dispHDp + handleTouchDp)
                            .pointerInput(pageIndex, dispWPx, dispHPx) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val canvasOriginX = (size.width - dispWPx) / 2f
                                    val canvasOriginY = (size.height - dispHPx) / 2f
                                    val lx = down.position.x - canvasOriginX
                                    val ly = down.position.y - canvasOriginY
                                    val lPx = leftFrac * dispWPx
                                    val tPx = topFrac * dispHPx
                                    val rPx = rightFrac * dispWPx
                                    val bPx = bottomFrac * dispHPx

                                    val candidates = listOf(
                                        1 to kotlin.math.hypot(lx - lPx, ly - tPx),
                                        2 to kotlin.math.hypot(lx - rPx, ly - tPx),
                                        3 to kotlin.math.hypot(lx - lPx, ly - bPx),
                                        4 to kotlin.math.hypot(lx - rPx, ly - bPx)
                                    )
                                    val bestCorner = candidates.minByOrNull { it.second }
                                    val target = if (bestCorner != null && bestCorner.second <= cornerHitRadiusPx) {
                                        bestCorner.first
                                    } else if (lx in lPx..rPx && ly in tPx..bPx) {
                                        5
                                    } else {
                                        0
                                    }
                                    if (target == 0) return@awaitEachGesture

                                    drag(down.id) { change ->
                                        val delta = change.positionChange()
                                        if (delta != Offset.Zero) {
                                            change.consume()
                                            val dx = delta.x / dispWPx
                                            val dy = delta.y / dispHPx
                                            when (target) {
                                                1 -> {
                                                    leftFrac = (leftFrac + dx).coerceIn(0f, (rightFrac - minFracW).coerceAtLeast(0f))
                                                    topFrac = (topFrac + dy).coerceIn(0f, (bottomFrac - minFracH).coerceAtLeast(0f))
                                                }
                                                2 -> {
                                                    rightFrac = (rightFrac + dx).coerceIn((leftFrac + minFracW).coerceAtMost(1f), 1f)
                                                    topFrac = (topFrac + dy).coerceIn(0f, (bottomFrac - minFracH).coerceAtLeast(0f))
                                                }
                                                3 -> {
                                                    leftFrac = (leftFrac + dx).coerceIn(0f, (rightFrac - minFracW).coerceAtLeast(0f))
                                                    bottomFrac = (bottomFrac + dy).coerceIn((topFrac + minFracH).coerceAtMost(1f), 1f)
                                                }
                                                4 -> {
                                                    rightFrac = (rightFrac + dx).coerceIn((leftFrac + minFracW).coerceAtMost(1f), 1f)
                                                    bottomFrac = (bottomFrac + dy).coerceIn((topFrac + minFracH).coerceAtMost(1f), 1f)
                                                }
                                                5 -> {
                                                    val wFrac = rightFrac - leftFrac
                                                    val hFrac = bottomFrac - topFrac
                                                    val newL = (leftFrac + dx).coerceIn(0f, (1f - wFrac).coerceAtLeast(0f))
                                                    val newT = (topFrac + dy).coerceIn(0f, (1f - hFrac).coerceAtLeast(0f))
                                                    leftFrac = newL
                                                    rightFrac = newL + wFrac
                                                    topFrac = newT
                                                    bottomFrac = newT + hFrac
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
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

                            // Corner handle visual markers (44dp touch-target size & testTags)
                            @Composable
                            fun CornerHandle(
                                xFrac: Float,
                                yFrac: Float,
                                tag: String
                            ) {
                                val cx = (xFrac * dispWPx).roundToInt()
                                val cy = (yFrac * dispHPx).roundToInt()
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(cx - handleTouchHalfPx, cy - handleTouchHalfPx) }
                                        .size(handleTouchDp)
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

                            CornerHandle(leftFrac, topFrac, "crop_handle_tl")
                            CornerHandle(rightFrac, topFrac, "crop_handle_tr")
                            CornerHandle(leftFrac, bottomFrac, "crop_handle_bl")
                            CornerHandle(rightFrac, bottomFrac, "crop_handle_br")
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
                        enabled = isPageBitmapReady,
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

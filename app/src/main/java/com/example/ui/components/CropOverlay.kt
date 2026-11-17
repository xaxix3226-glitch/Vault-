package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber

enum class CropToolMode {
    PAN_ZOOM,
    RECTANGLE,
    LASSO
}

@Composable
fun CropCanvasOverlay(
    mode: CropToolMode,
    scale: Float,
    offset: Offset,
    onTransform: (zoomDelta: Float, panDelta: Offset) -> Unit,
    currentRect: ComposeRect?,
    onRectChanged: (ComposeRect?) -> Unit,
    lassoPoints: List<Offset>,
    onLassoPointAdded: (Offset) -> Unit,
    onLassoFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragStartOffset by remember { mutableStateOf<Offset?>(null) }
    var dragCurrentOffset by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(mode) {
                if (mode == CropToolMode.PAN_ZOOM) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        onTransform(zoom, pan)
                    }
                }
            }
            .pointerInput(mode, scale, offset) {
                if (mode == CropToolMode.RECTANGLE) {
                    detectDragGestures(
                        onDragStart = { startPos ->
                            dragStartOffset = startPos
                            dragCurrentOffset = startPos
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            dragCurrentOffset = change.position

                            val start = dragStartOffset ?: return@detectDragGestures
                            val current = dragCurrentOffset ?: return@detectDragGestures

                            val leftPx = minOf(start.x, current.x)
                            val topPx = minOf(start.y, current.y)
                            val rightPx = maxOf(start.x, current.x)
                            val bottomPx = maxOf(start.y, current.y)

                            // Convert display Px to normalized (0f..1f) coordinates inside the canvas size
                            val normLeft = (leftPx / size.width).coerceIn(0f, 1f)
                            val normTop = (topPx / size.height).coerceIn(0f, 1f)
                            val normRight = (rightPx / size.width).coerceIn(normLeft + 0.02f, 1f)
                            val normBottom = (bottomPx / size.height).coerceIn(normTop + 0.02f, 1f)

                            onRectChanged(ComposeRect(normLeft, normTop, normRight, normBottom))
                        },
                        onDragEnd = {
                            dragStartOffset = null
                            dragCurrentOffset = null
                        },
                        onDragCancel = {
                            dragStartOffset = null
                            dragCurrentOffset = null
                        }
                    )
                } else if (mode == CropToolMode.LASSO) {
                    detectDragGestures(
                        onDragStart = { startPos ->
                            val normPoint = Offset(
                                (startPos.x / size.width).coerceIn(0f, 1f),
                                (startPos.y / size.height).coerceIn(0f, 1f)
                            )
                            onLassoPointAdded(normPoint)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val normPoint = Offset(
                                (change.position.x / size.width).coerceIn(0f, 1f),
                                (change.position.y / size.height).coerceIn(0f, 1f)
                            )
                            onLassoPointAdded(normPoint)
                        },
                        onDragEnd = {
                            onLassoFinished()
                        },
                        onDragCancel = {
                            onLassoFinished()
                        }
                    )
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasW = size.width
            val canvasH = size.height

            // 1. Draw Rectangle Crop
            if (currentRect != null && (mode == CropToolMode.RECTANGLE || mode == CropToolMode.PAN_ZOOM)) {
                val left = currentRect.left * canvasW
                val top = currentRect.top * canvasH
                val right = currentRect.right * canvasW
                val bottom = currentRect.bottom * canvasH
                val rectW = right - left
                val rectH = bottom - top

                // Semi-transparent dimming outside rectangle
                drawRect(
                    color = Color.Black.copy(alpha = 0.35f),
                    size = size
                )

                // Clear/transparent inner crop window
                drawRect(
                    color = Color.White.copy(alpha = 0.05f),
                    topLeft = Offset(left, top),
                    size = Size(rectW, rectH),
                    style = Fill
                )

                // Border
                drawRect(
                    color = DeepTeal,
                    topLeft = Offset(left, top),
                    size = Size(rectW, rectH),
                    style = Stroke(
                        width = 3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 10f), 0f)
                    )
                )

                // Corner Handles
                val handleRadius = 6.dp.toPx()
                val cornerColor = WarmAmber
                drawCircle(cornerColor, handleRadius, Offset(left, top))
                drawCircle(cornerColor, handleRadius, Offset(right, top))
                drawCircle(cornerColor, handleRadius, Offset(left, bottom))
                drawCircle(cornerColor, handleRadius, Offset(right, bottom))
            }

            // 2. Draw Lasso Path
            if (lassoPoints.size >= 2) {
                val lassoPath = Path()
                val first = lassoPoints.first()
                lassoPath.moveTo(first.x * canvasW, first.y * canvasH)

                for (i in 1 until lassoPoints.size) {
                    val pt = lassoPoints[i]
                    lassoPath.lineTo(pt.x * canvasW, pt.y * canvasH)
                }

                // If finished or drawing, draw outline
                drawPath(
                    path = lassoPath,
                    color = DeepTeal,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Fill translucent highlight
                drawPath(
                    path = lassoPath,
                    color = TealContainer.copy(alpha = 0.25f),
                    style = Fill
                )
            }
        }
    }
}

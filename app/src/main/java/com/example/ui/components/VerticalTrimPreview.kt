package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber
import java.io.File
import kotlin.math.roundToInt

/**
 * Displays a stitched strand fit to full width with an optional "Trim" mode
 * providing two draggable horizontal lines to cut empty space at the very top and bottom.
 */
@Composable
fun VerticalTrimPreview(
    previewFile: File,
    title: String,
    accentColor: Color,
    topTrimFraction: Float,
    bottomTrimFraction: Float,
    onTrimChange: (top: Float, bottom: Float) -> Unit,
    onResetTrim: () -> Unit,
    tagSuffix: String,
    modifier: Modifier = Modifier,
    initialIsTrimming: Boolean = false
) {
    var isTrimming by remember(tagSuffix, initialIsTrimming) { mutableStateOf(initialIsTrimming) }
    var boxHeightPx by remember { mutableIntStateOf(0) }
    var isImageReady by remember(tagSuffix) { mutableStateOf(false) }
    val density = LocalDensity.current
    val handleHitHeightPx = with(density) { 48.dp.roundToPx() }

    val latestTop by rememberUpdatedState(topTrimFraction)
    val latestBottom by rememberUpdatedState(bottomTrimFraction)
    val latestBoxHeight by rememberUpdatedState(boxHeightPx)
    val latestOnTrimChange by rememberUpdatedState(onTrimChange)

    val hasActiveTrim = topTrimFraction > 0.005f || bottomTrimFraction < 0.995f

    Column(modifier = modifier.fillMaxWidth()) {
        // Section header strip with Trim toggle
        Surface(
            color = accentColor.copy(alpha = 0.12f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    if (hasActiveTrim) {
                        val topPct = (topTrimFraction * 100).roundToInt()
                        val botPct = ((1f - bottomTrimFraction) * 100).roundToInt()
                        Text(
                            text = "Cut: ${topPct}% top, ${botPct}% bottom",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (isTrimming) {
                        Text(
                            text = "Drag top or bottom lines to trim empty space",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasActiveTrim) {
                        TextButton(
                            onClick = onResetTrim,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reset_trim_$tagSuffix")
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset trim",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    FilledTonalButton(
                        onClick = { isTrimming = !isTrimming },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isTrimming) accentColor else MaterialTheme.colorScheme.surface,
                            contentColor = if (isTrimming) Color.White else accentColor
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("trim_toggle_$tagSuffix")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isTrimming) "Done Trim" else "Trim",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Full-width strand image with top/bottom dim & draggable trim lines
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { boxHeightPx = it.height }
                .testTag("trim_container_$tagSuffix")
        ) {
            StrandImageDisplay(
                imageFile = previewFile,
                contentDescription = title,
                keepPreviousWhileLoading = true,
                onReadyStateChanged = { ready -> isImageReady = ready },
                modifier = Modifier.fillMaxWidth()
            )

            if ((isTrimming || hasActiveTrim) && isImageReady && boxHeightPx > 0) {
                val topY = (topTrimFraction * boxHeightPx).roundToInt().coerceIn(0, boxHeightPx)
                val bottomY = (bottomTrimFraction * boxHeightPx).roundToInt().coerceIn(topY, boxHeightPx)
                val scrimAlpha = if (isTrimming) 0.56f else 0.72f

                // Top trimmed-off scrim
                if (topY > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { topY.toDp() })
                            .background(Color.Black.copy(alpha = scrimAlpha))
                    )
                }

                // Bottom trimmed-off scrim
                val bottomCutPx = (boxHeightPx - bottomY).coerceAtLeast(0)
                if (bottomCutPx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, bottomY) }
                            .height(with(density) { bottomCutPx.toDp() })
                            .background(Color.Black.copy(alpha = scrimAlpha))
                    )
                }

                if (isTrimming) {
                    val halfHandle = handleHitHeightPx / 2

                    // Top draggable trim line + 48dp handle
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, topY - halfHandle) }
                            .height(48.dp)
                            .pointerInput(tagSuffix) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val h = latestBoxHeight.coerceAtLeast(1)
                                    val minGap = (32f / h.toFloat()).coerceIn(0.01f, 0.25f)
                                    val deltaFrac = dragAmount / h.toFloat()
                                    val newTop = (latestTop + deltaFrac)
                                        .coerceIn(0f, (latestBottom - minGap).coerceAtLeast(0f))
                                    latestOnTrimChange(newTop, latestBottom)
                                }
                            }
                            .testTag("top_trim_handle_$tagSuffix"),
                        contentAlignment = Alignment.Center
                    ) {
                        HorizontalDivider(thickness = 2.5.dp, color = DeepTeal)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DeepTeal,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Drag top trim line",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Top Trim",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Bottom draggable trim line + 48dp handle
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(0, bottomY - halfHandle) }
                            .height(48.dp)
                            .pointerInput(tagSuffix) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    val h = latestBoxHeight.coerceAtLeast(1)
                                    val minGap = (32f / h.toFloat()).coerceIn(0.01f, 0.25f)
                                    val deltaFrac = dragAmount / h.toFloat()
                                    val newBottom = (latestBottom + deltaFrac)
                                        .coerceIn((latestTop + minGap).coerceAtMost(1f), 1f)
                                    latestOnTrimChange(latestTop, newBottom)
                                }
                            }
                            .testTag("bottom_trim_handle_$tagSuffix"),
                        contentAlignment = Alignment.Center
                    ) {
                        HorizontalDivider(thickness = 2.5.dp, color = WarmAmber)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = WarmAmber,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "Drag bottom trim line",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Bottom Trim",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

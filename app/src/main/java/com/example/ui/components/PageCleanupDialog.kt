package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Filter
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.util.EnhanceFilter
import com.example.data.util.ImagePage
import com.example.data.util.ImageProcessingUtils
import com.example.data.util.QuadPoints
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.WarmAmber
import kotlin.math.roundToInt

@Composable
fun PageCleanupDialog(
    page: ImagePage,
    baseBitmap: Bitmap,
    onSave: (ImagePage) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf(page.filter) }
    var brightness by remember { mutableFloatStateOf(page.brightness) }
    var contrast by remember { mutableFloatStateOf(page.contrast) }
    var isAutoTrimmed by remember { mutableStateOf(page.isAutoTrimmed) }

    // Perspective Quad Handles (normalized 0f..1f)
    var usePerspectiveWarp by remember { mutableStateOf(page.perspectiveQuad != null) }
    var topLeft by remember {
        mutableStateOf(page.perspectiveQuad?.topLeft ?: PointF(0.06f, 0.06f))
    }
    var topRight by remember {
        mutableStateOf(page.perspectiveQuad?.topRight ?: PointF(0.94f, 0.06f))
    }
    var bottomRight by remember {
        mutableStateOf(page.perspectiveQuad?.bottomRight ?: PointF(0.94f, 0.94f))
    }
    var bottomLeft by remember {
        mutableStateOf(page.perspectiveQuad?.bottomLeft ?: PointF(0.06f, 0.94f))
    }

    var activeTab by remember { mutableStateOf(0) } // 0: Perspective Quad, 1: Filters & Sliders

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Page Cleanup & Enhancement",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal
                        )
                        Text(
                            text = "Flatten perspective, enhance text & remove shadows",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                val updated = page.copy(
                                    filter = selectedFilter,
                                    brightness = brightness,
                                    contrast = contrast,
                                    isAutoTrimmed = isAutoTrimmed,
                                    perspectiveQuad = if (usePerspectiveWarp) {
                                        QuadPoints(topLeft, topRight, bottomRight, bottomLeft)
                                    } else null
                                )
                                onSave(updated)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("apply_cleanup_button")
                        ) {
                            Text("Apply")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Navigation Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Perspective Corners") },
                        leadingIcon = { Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepTeal,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Filters & Sliders") },
                        leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepTeal,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Canvas Area for live preview & handle dragging
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFE2E8F0)),
                    contentAlignment = Alignment.Center
                ) {
                    val canvasWidth = maxWidth
                    val canvasHeight = maxHeight

                    // Display base image
                    androidx.compose.foundation.Image(
                        bitmap = baseBitmap.asImageBitmap(),
                        contentDescription = "Page Preview",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit
                    )

                    // If on Perspective tab, show draggable 4-corner quadrilateral overlay
                    if (activeTab == 0 && usePerspectiveWarp) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val normDx = dragAmount.x / size.width.toFloat()
                                        val normDy = dragAmount.y / size.height.toFloat()

                                        val touch = Offset(
                                            change.position.x / size.width.toFloat(),
                                            change.position.y / size.height.toFloat()
                                        )

                                        // Find nearest corner to touch
                                        val dTL = (touch.x - topLeft.x) * (touch.x - topLeft.x) + (touch.y - topLeft.y) * (touch.y - topLeft.y)
                                        val dTR = (touch.x - topRight.x) * (touch.x - topRight.x) + (touch.y - topRight.y) * (touch.y - topRight.y)
                                        val dBR = (touch.x - bottomRight.x) * (touch.x - bottomRight.x) + (touch.y - bottomRight.y) * (touch.y - bottomRight.y)
                                        val dBL = (touch.x - bottomLeft.x) * (touch.x - bottomLeft.x) + (touch.y - bottomLeft.y) * (touch.y - bottomLeft.y)

                                        val minD = minOf(dTL, dTR, dBR, dBL)
                                        when (minD) {
                                            dTL -> topLeft = PointF(
                                                (topLeft.x + normDx).coerceIn(0f, 0.48f),
                                                (topLeft.y + normDy).coerceIn(0f, 0.48f)
                                            )
                                            dTR -> topRight = PointF(
                                                (topRight.x + normDx).coerceIn(0.52f, 1f),
                                                (topRight.y + normDy).coerceIn(0f, 0.48f)
                                            )
                                            dBR -> bottomRight = PointF(
                                                (bottomRight.x + normDx).coerceIn(0.52f, 1f),
                                                (bottomRight.y + normDy).coerceIn(0.52f, 1f)
                                            )
                                            dBL -> bottomLeft = PointF(
                                                (bottomLeft.x + normDx).coerceIn(0f, 0.48f),
                                                (bottomLeft.y + normDy).coerceIn(0.52f, 1f)
                                            )
                                        }
                                    }
                                }
                        ) {
                            val w = size.width
                            val h = size.height

                            val pTL = Offset(topLeft.x * w, topLeft.y * h)
                            val pTR = Offset(topRight.x * w, topRight.y * h)
                            val pBR = Offset(bottomRight.x * w, bottomRight.y * h)
                            val pBL = Offset(bottomLeft.x * w, bottomLeft.y * h)

                            val path = Path().apply {
                                moveTo(pTL.x, pTL.y)
                                lineTo(pTR.x, pTR.y)
                                lineTo(pBR.x, pBR.y)
                                lineTo(pBL.x, pBL.y)
                                close()
                            }

                            // Draw quad polygon
                            drawPath(
                                path = path,
                                color = DeepTeal.copy(alpha = 0.25f)
                            )
                            drawPath(
                                path = path,
                                color = DeepTeal,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )

                            // Corner circles
                            listOf(pTL, pTR, pBR, pBL).forEach { pt ->
                                drawCircle(
                                    color = Color.White,
                                    radius = 12.dp.toPx(),
                                    center = pt
                                )
                                drawCircle(
                                    color = DeepTeal,
                                    radius = 10.dp.toPx(),
                                    center = pt
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Controls based on active tab
                if (activeTab == 0) {
                    // Perspective Controls
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable 4-Corner Flattening",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Drag the 4 corner handles to match the page edges",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = usePerspectiveWarp,
                                onCheckedChange = { usePerspectiveWarp = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = DeepTeal)
                            )
                        }
                    }
                } else {
                    // Filters & Sliders Controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Filters row
                        Text(
                            text = "Color & Contrast Filter",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EnhanceFilter.entries.forEach { f ->
                                FilterChip(
                                    selected = selectedFilter == f,
                                    onClick = { selectedFilter = f },
                                    label = {
                                        Text(
                                            when (f) {
                                                EnhanceFilter.ORIGINAL -> "Original"
                                                EnhanceFilter.ENHANCE -> "Enhance"
                                                EnhanceFilter.BLACK_AND_WHITE -> "B&W Text"
                                            }
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DeepTeal,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        // Brightness Slider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Brightness", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("${brightness.roundToInt()}", style = MaterialTheme.typography.bodySmall)
                        }
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            valueRange = -60f..60f,
                            colors = SliderDefaults.colors(thumbColor = DeepTeal, activeTrackColor = DeepTeal)
                        )

                        // Contrast Slider
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Contrast", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                            Text("${contrast.roundToInt()}", style = MaterialTheme.typography.bodySmall)
                        }
                        Slider(
                            value = contrast,
                            onValueChange = { contrast = it },
                            valueRange = -60f..60f,
                            colors = SliderDefaults.colors(thumbColor = DeepTeal, activeTrackColor = DeepTeal)
                        )

                        // Screenshot Clean Up Row (one-tap auto-trim)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Trim status & nav bars",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (page.isScreenshot) "Detected screenshot: auto-trim phone UI" else "Auto-trim phone status/nav bars",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = isAutoTrimmed,
                                    onCheckedChange = { isAutoTrimmed = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = DeepTeal)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

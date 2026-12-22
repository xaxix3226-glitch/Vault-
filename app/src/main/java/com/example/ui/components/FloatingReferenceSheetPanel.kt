package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.util.ReferenceSheetStorage
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightTeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Compact picker shown when a topic matches 2 or more reference sheets.
 */
@Composable
fun ReferenceSheetPickerDialog(
    sheets: List<ReferenceSheetEntity>,
    onSelectSheet: (ReferenceSheetEntity) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Reference sheets",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sheets.forEach { sheet ->
                    val count = remember(sheet.imagePathsJson) { sheet.getImagePaths().size }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectSheet(sheet) }
                            .testTag("ref_picker_item_${sheet.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppIcons.Functions,
                                contentDescription = null,
                                tint = DeepTeal,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sheet.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "$count ${if (count == 1) "image" else "images"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = AppIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.testTag("ref_sheet_picker_dialog")
    )
}

/**
 * Non-modal floating movable and zoomable reference sheet panel.
 * Deliberately renders without a scrim or full-screen touch interceptor so taps outside pass
 * straight through to the underlying question card / scrollable practice view.
 * Closes only when the user taps the X button.
 */
@Composable
fun FloatingReferenceSheetPanel(
    sheet: ReferenceSheetEntity,
    onClose: () -> Unit,
    onPageChanged: (sheetId: Long, newIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imagePaths = remember(sheet.imagePathsJson) { sheet.getImagePaths() }
    if (imagePaths.isEmpty()) return

    var isLarge by rememberSaveable(sheet.id) { mutableStateOf(false) }
    var currentIndex by remember(sheet.id) {
        mutableIntStateOf(sheet.lastViewedIndex.coerceIn(0, (imagePaths.size - 1).coerceAtLeast(0)))
    }
    val safeIndex = currentIndex.coerceIn(0, imagePaths.size - 1)
    if (safeIndex != currentIndex) {
        currentIndex = safeIndex
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize()
    ) {
        val parentWidthPx = with(density) { maxWidth.toPx() }
        val parentHeightPx = with(density) { maxHeight.toPx() }

        val panelWidthDp = (maxWidth - 24.dp).coerceIn(240.dp, 540.dp)
        val panelHeightDp = (maxHeight * if (isLarge) 0.90f else 0.60f).coerceIn(180.dp.coerceAtMost(maxHeight), maxHeight)
        val panelWidthPx = with(density) { panelWidthDp.toPx() }
        val panelHeightPx = with(density) { panelHeightDp.toPx() }

        val maxOffsetX = (parentWidthPx - panelWidthPx).coerceAtLeast(0f)
        val maxOffsetY = (parentHeightPx - panelHeightPx).coerceAtLeast(0f)

        var offsetX by remember(sheet.id) {
            mutableFloatStateOf((maxOffsetX / 2f).coerceIn(0f, maxOffsetX))
        }
        var offsetY by remember(sheet.id) {
            mutableFloatStateOf((maxOffsetY * 0.45f).coerceIn(0f, maxOffsetY))
        }

        LaunchedEffect(maxOffsetX, maxOffsetY) {
            offsetX = offsetX.coerceIn(0f, maxOffsetX)
            offsetY = offsetY.coerceIn(0f, maxOffsetY)
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .size(width = panelWidthDp, height = panelHeightDp)
                .testTag("floating_ref_sheet_panel")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Draggable title bar with subtle top pill handle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .pointerInput(sheet.id, maxOffsetX, maxOffsetY) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                offsetX = (offsetX + dragAmount.x).coerceIn(0f, maxOffsetX)
                                offsetY = (offsetY + dragAmount.y).coerceIn(0f, maxOffsetY)
                            }
                        }
                        .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 4.dp)
                        .testTag("ref_panel_title_bar")
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 4.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sheet.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${safeIndex + 1} / ${imagePaths.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .testTag("ref_panel_counter")
                        )
                        IconButton(
                            onClick = { isLarge = !isLarge },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ref_panel_size_toggle")
                        ) {
                            Icon(
                                imageVector = if (isLarge) Icons.Rounded.CloseFullscreen else AppIcons.OpenInFull,
                                contentDescription = if (isLarge) "Shrink panel" else "Expand panel",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ref_panel_close_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "Close reference sheet",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Zoomable & pannable image viewport with left/right arrows
                val currentPath = imagePaths[safeIndex]
                var scale by remember(sheet.id, safeIndex) { mutableFloatStateOf(1f) }
                var pan by remember(sheet.id, safeIndex) { mutableStateOf(Offset.Zero) }
                var viewportSize by remember { mutableStateOf(IntSize.Zero) }

                val loadState by produceState<Pair<Boolean, Bitmap?>>(initialValue = true to null, currentPath) {
                    val bmp = withContext(Dispatchers.IO) {
                        ReferenceSheetStorage.decodeSampledBitmap(context, currentPath, 2200)
                    }
                    value = false to bmp
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(sheet.id, safeIndex, viewportSize) {
                            detectTransformGestures { _, panDelta, zoomDelta, _ ->
                                val nextScale = (scale * zoomDelta).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale <= 1.02f) {
                                    pan = Offset.Zero
                                } else {
                                    val maxPanX = ((viewportSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                                    val maxPanY = ((viewportSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                                    pan = Offset(
                                        x = (pan.x + panDelta.x).coerceIn(-maxPanX, maxPanX),
                                        y = (pan.y + panDelta.y).coerceIn(-maxPanY, maxPanY)
                                    )
                                }
                            }
                        }
                        .pointerInput(sheet.id, safeIndex) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        pan = Offset.Zero
                                    } else {
                                        scale = 2.2f
                                        pan = Offset.Zero
                                    }
                                }
                            )
                        }
                        .testTag("ref_panel_image_viewport"),
                    contentAlignment = Alignment.Center
                ) {
                    val (isLoadingBmp, bmp) = loadState
                    when {
                        bmp != null -> {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "${sheet.name} image ${safeIndex + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = pan.x
                                        translationY = pan.y
                                    }
                                    .testTag("ref_panel_image")
                            )
                        }
                        isLoadingBmp -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = DeepTeal
                                )
                                Text(
                                    text = "Loading image...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.BrokenImage,
                                    contentDescription = "Image missing",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = "Image missing",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (imagePaths.size > 1) {
                        val canPrev = safeIndex > 0
                        val canNext = safeIndex < imagePaths.size - 1

                        Surface(
                            shape = CircleShape,
                            color = if (canPrev) DeepTeal else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            shadowElevation = if (canPrev) 5.dp else 1.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 8.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            IconButton(
                                onClick = {
                                    if (canPrev) {
                                        val next = safeIndex - 1
                                        currentIndex = next
                                        onPageChanged(sheet.id, next)
                                    }
                                },
                                enabled = canPrev,
                                modifier = Modifier.testTag("ref_panel_prev_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.ChevronLeft,
                                    contentDescription = "Previous image",
                                    tint = if (canPrev) Color.White else MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = if (canNext) DeepTeal else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            shadowElevation = if (canNext) 5.dp else 1.dp,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            IconButton(
                                onClick = {
                                    if (canNext) {
                                        val next = safeIndex + 1
                                        currentIndex = next
                                        onPageChanged(sheet.id, next)
                                    }
                                },
                                enabled = canNext,
                                modifier = Modifier.testTag("ref_panel_next_button")
                            ) {
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = "Next image",
                                    tint = if (canNext) Color.White else MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }

                        // Page indicator dots
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            imagePaths.indices.forEach { dotIdx ->
                                val isActive = dotIdx == safeIndex
                                Box(
                                    modifier = Modifier
                                        .size(width = if (isActive) 18.dp else 6.dp, height = 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isActive) DeepTeal
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

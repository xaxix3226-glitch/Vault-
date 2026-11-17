package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.util.ImagePage
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber

@Composable
fun PageManagerDialog(
    pages: List<ImagePage>,
    currentPageIndex: Int,
    onSelectPage: (Int) -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onRotatePage: (index: Int, clockwise: Boolean) -> Unit,
    onDeletePage: (index: Int) -> Unit,
    onOpenCleanup: (index: Int) -> Unit,
    onAddMorePages: () -> Unit,
    onDismiss: () -> Unit
) {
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
                            text = "Page Manager (${pages.size} pages)",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal
                        )
                        Text(
                            text = "Reorder, rotate, clean up or delete pages",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("page_manager_done_button")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Done")
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Page list
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("page_manager_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                        val isCurrent = index == currentPageIndex
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (isCurrent) 2.dp else 1.dp,
                                    color = if (isCurrent) DeepTeal else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                ),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) DeepTeal.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Page badge and label
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isCurrent) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "${index + 1}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCurrent) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    Column {
                                        Text(
                                            text = "Page ${index + 1}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val details = buildList {
                                            if (page.totalRotation != 0) add("Rotated ${page.totalRotation}°")
                                            if (page.perspectiveQuad != null) add("Perspective flattened")
                                            if (page.isAutoTrimmed) add("Trimmed UI")
                                            if (page.filter != com.example.data.util.EnhanceFilter.ORIGINAL) add("Filter: ${page.filter.name}")
                                        }
                                        if (details.isNotEmpty()) {
                                            Text(
                                                text = details.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = WarmAmber
                                            )
                                        }
                                    }
                                }

                                // Actions: Move Up / Down, Rotate L / R, Cleanup, Delete
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    // Move Up
                                    IconButton(
                                        onClick = { onMovePage(index, index - 1) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(32.dp).testTag("move_page_up_$index")
                                    ) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", modifier = Modifier.size(18.dp))
                                    }

                                    // Move Down
                                    IconButton(
                                        onClick = { onMovePage(index, index + 1) },
                                        enabled = index < pages.size - 1,
                                        modifier = Modifier.size(32.dp).testTag("move_page_down_$index")
                                    ) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", modifier = Modifier.size(18.dp))
                                    }

                                    // Rotate 90 Left
                                    IconButton(
                                        onClick = { onRotatePage(index, false) },
                                        modifier = Modifier.size(32.dp).testTag("rotate_page_left_$index")
                                    ) {
                                        Icon(Icons.Default.RotateLeft, contentDescription = "Rotate 90 Left", tint = DeepTeal, modifier = Modifier.size(18.dp))
                                    }

                                    // Rotate 90 Right
                                    IconButton(
                                        onClick = { onRotatePage(index, true) },
                                        modifier = Modifier.size(32.dp).testTag("rotate_page_right_$index")
                                    ) {
                                        Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90 Right", tint = DeepTeal, modifier = Modifier.size(18.dp))
                                    }

                                    // Cleanup & Filters
                                    IconButton(
                                        onClick = { onOpenCleanup(index) },
                                        modifier = Modifier.size(32.dp).testTag("cleanup_page_$index")
                                    ) {
                                        Icon(Icons.Default.AutoFixHigh, contentDescription = "Clean Page", tint = WarmAmber, modifier = Modifier.size(18.dp))
                                    }

                                    // Delete
                                    IconButton(
                                        onClick = { onDeletePage(index) },
                                        modifier = Modifier.size(32.dp).testTag("delete_page_$index")
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete Page", tint = DangerRed, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Add More button
                Button(
                    onClick = onAddMorePages,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_more_pages_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = DeepTeal)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add More Pages (Gallery or Camera)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

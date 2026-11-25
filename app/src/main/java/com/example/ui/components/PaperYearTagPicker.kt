package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.QuestionEntity
import com.example.data.util.LowStorageCheckResult
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.OffWhiteBackground
import com.example.ui.theme.TealContainer
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs

private const val MIN_PAPER_YEAR = 2000

private fun maxPaperYear(): Int = (Calendar.getInstance().get(Calendar.YEAR) + 1).coerceAtLeast(2026)

@Composable
fun YearWheelStepper(
    year: Int,
    onYearChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = true
) {
    val maxYear = remember { maxPaperYear() }
    val years = remember(maxYear) { (MIN_PAPER_YEAR..maxYear).toList() }
    val safeYear = year.coerceIn(MIN_PAPER_YEAR, maxYear)
    val selectedIndex = (safeYear - MIN_PAPER_YEAR).coerceIn(0, years.lastIndex)

    val wheelState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val snapFling = rememberSnapFlingBehavior(lazyListState = wheelState)
    val scope = rememberCoroutineScope()

    val itemHeightDp = if (compact) 34.dp else 40.dp
    val wheelHeightDp = if (compact) 102.dp else 120.dp

    val centeredYear by remember(years) {
        derivedStateOf {
            val layoutInfo = wheelState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                safeYear
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                val closest = visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }
                val idx = (closest?.index ?: selectedIndex).coerceIn(0, years.lastIndex)
                years[idx]
            }
        }
    }

    LaunchedEffect(wheelState.isScrollInProgress) {
        if (!wheelState.isScrollInProgress && centeredYear != safeYear) {
            onYearChange(centeredYear)
        }
    }

    LaunchedEffect(safeYear) {
        if (!wheelState.isScrollInProgress && centeredYear != safeYear) {
            wheelState.scrollToItem(selectedIndex)
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(if (compact) 42.dp else 48.dp)
        ) {
            IconButton(
                onClick = {
                    val next = (safeYear - 1).coerceAtLeast(MIN_PAPER_YEAR)
                    onYearChange(next)
                    scope.launch { wheelState.animateScrollToItem(next - MIN_PAPER_YEAR) }
                },
                enabled = safeYear > MIN_PAPER_YEAR,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("year_decrement_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Remove,
                    contentDescription = "Previous year",
                    tint = if (safeYear > MIN_PAPER_YEAR) DeepTeal else MaterialTheme.colorScheme.outline
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .width(if (compact) 118.dp else 136.dp)
                .height(wheelHeightDp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TealContainer,
                    border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .height(itemHeightDp)
                ) {}

                LazyColumn(
                    state = wheelState,
                    flingBehavior = snapFling,
                    contentPadding = PaddingValues(vertical = itemHeightDp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("year_wheel_picker")
                ) {
                    items(years.size) { idx ->
                        val itemYear = years[idx]
                        val isSelected = itemYear == centeredYear
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeightDp)
                                .clickable {
                                    onYearChange(itemYear)
                                    scope.launch { wheelState.animateScrollToItem(idx) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$itemYear",
                                style = if (isSelected) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(if (compact) 42.dp else 48.dp)
        ) {
            IconButton(
                onClick = {
                    val next = (safeYear + 1).coerceAtMost(maxYear)
                    onYearChange(next)
                    scope.launch { wheelState.animateScrollToItem(next - MIN_PAPER_YEAR) }
                },
                enabled = safeYear < maxYear,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("year_increment_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Next year",
                    tint = if (safeYear < maxYear) DeepTeal else MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

/**
 * Optional Year (wheel) & Paper (chips 1, 2, 3, Other) tags on Review & Save / Question editing.
 * Zero keyboard typing required.
 */
@Composable
fun PaperYearTagPickerCard(
    selectedYear: Int?,
    selectedPaperType: String?,
    onYearChange: (Int?) -> Unit,
    onPaperTypeChange: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showYearWheel by remember(selectedYear != null) { mutableStateOf(selectedYear != null) }
    val defaultYear = remember { Calendar.getInstance().get(Calendar.YEAR).coerceIn(MIN_PAPER_YEAR, maxPaperYear()) }
    val formattedTag = QuestionEntity.formatPaperTag(selectedYear, selectedPaperType)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("review_paper_year_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = DeepTeal,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Paper & Year Tags (Optional)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = formattedTag ?: "Not set",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (formattedTag != null) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (formattedTag != null) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.testTag("paper_tag_preview_text")
                        )
                    }
                }

                if (selectedYear != null || showYearWheel) {
                    TextButton(
                        onClick = {
                            onYearChange(null)
                            showYearWheel = false
                        },
                        modifier = Modifier.testTag("clear_review_year_button")
                    ) {
                        Text("Clear Year", color = DangerRed)
                    }
                } else {
                    Button(
                        onClick = {
                            onYearChange(defaultYear)
                            showYearWheel = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("set_review_year_button")
                    ) {
                        Text("Set Year")
                    }
                }
            }

            if (showYearWheel || selectedYear != null) {
                YearWheelStepper(
                    year = selectedYear ?: defaultYear,
                    onYearChange = { onYearChange(it) },
                    compact = true
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Paper",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuestionEntity.PAPER_TYPE_OPTIONS.forEach { option ->
                        val isSelected = selectedPaperType == option
                        val chipLabel = if (option == "Other") "Other" else "Paper $option"
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onPaperTypeChange(if (isSelected) null else option)
                            },
                            label = {
                                Text(
                                    text = chipLabel,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = TealContainer,
                                selectedLabelColor = DeepTeal
                            ),
                            modifier = Modifier.testTag("paper_chip_${option.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LowStorageWarningDialog(
    checkResult: LowStorageCheckResult,
    onDismiss: () -> Unit,
    onManageStorage: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Low storage warning",
                tint = WarmAmber
            )
        },
        title = {
            Text(
                text = "Low Storage Space",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = checkResult.buildMessage(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("low_storage_message")
                )
                Text(
                    text = "Free up device space or manage stored PDFs and compression settings before continuing. Existing study data has not been modified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onManageStorage,
                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                modifier = Modifier.testTag("low_storage_manage_button")
            ) {
                Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Manage storage", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("low_storage_dismiss_button")
            ) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

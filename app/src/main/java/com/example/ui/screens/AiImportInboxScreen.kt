package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.AcceptAiResultOutcome
import com.example.data.ai.AiAcceptProgress
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.BulkAcceptReport
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.PageStitcher
import com.example.ui.components.MiddleEllipsisText
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiImportInboxScreen(
    subjectName: String,
    jobPromptSubtitle: String? = null,
    topicNameSubtitle: String? = null,
    pendingResults: List<AiImportResultEntity>,
    dismissedResults: List<AiImportResultEntity>,
    papersById: Map<Long, AiImportPaperEntity>,
    acceptProgress: AiAcceptProgress = AiAcceptProgress(),
    onEnsureLowResPreview: (suspend (resultId: Long, forMemo: Boolean) -> String?)? = null,
    onAddReferencePage: (resultId: Long, pageNumber: Int) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onAcceptResult: (resultId: Long, allowDuplicate: Boolean, onOutcome: (AcceptAiResultOutcome) -> Unit) -> Unit,
    onAcceptAllHighConfidence: (onReport: (BulkAcceptReport) -> Unit) -> Unit,
    onReviewResult: (AiImportResultEntity) -> Unit,
    onDismissResult: (Long) -> Unit,
    onRestoreResult: (Long) -> Unit,
    onDeleteDismissedForever: (Long) -> Unit,
    onClearAllDismissed: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Waiting, 1 = Dismissed
    var isBusy by remember { mutableStateOf(false) }

    var duplicateConfirmResultId by remember { mutableStateOf<Long?>(null) }
    var confirmDeleteDismissedId by remember { mutableStateOf<Long?>(null) }
    var confirmClearDismissed by remember { mutableStateOf(false) }

    BackHandler {
        if (activeTab == 1) {
            activeTab = 0
        } else {
            onBack()
        }
    }

    val sortedPendingResults = remember(pendingResults) {
        pendingResults.sortedBy { result ->
            if (result.needsCheck && result.checkMessage?.contains("Check trim", ignoreCase = true) == true) 0 else 1
        }
    }

    val eligibleHighCount = pendingResults.count {
        it.confidence.equals(AiImportResultEntity.CONFIDENCE_HIGH, ignoreCase = true) && !it.needsCheck
    }

    val topBarTitle = if (activeTab == 1) {
        "Dismissed results"
    } else {
        jobPromptSubtitle?.takeIf { it.isNotBlank() } ?: "Review results"
    }
    val subtitleTarget = topicNameSubtitle?.takeIf { it.isNotBlank() } ?: subjectName
    val topBarSubtitle = if (activeTab == 1) {
        "${dismissedResults.size} ${if (dismissedResults.size == 1) "result" else "results"} · $subtitleTarget"
    } else {
        "${pendingResults.size} ${if (pendingResults.size == 1) "result" else "results"} · $subtitleTarget"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        MiddleEllipsisText(
                            text = topBarTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        MiddleEllipsisText(
                            text = topBarSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (activeTab == 1) activeTab = 0 else onBack()
                        },
                        modifier = Modifier.testTag("ai_inbox_back_button")
                    ) {
                        Icon(AppIcons.Back, contentDescription = "Back")
                    }
                },
                actions = {
                    if (activeTab == 0 && dismissedResults.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { activeTab = 1 }
                                .testTag("ai_inbox_tab_dismissed")
                        ) {
                            Text(
                                text = "Dismissed (${dismissedResults.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    } else if (activeTab == 1) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LightTeal,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { activeTab = 0 }
                                .testTag("ai_inbox_tab_waiting")
                        ) {
                            Text(
                                text = "Waiting (${pendingResults.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = DeepTeal,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            if (activeTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (acceptProgress.isRunning) {
                        item(key = "accept_progress_banner") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = LightTeal,
                                border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.3f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_inbox_accept_progress")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = DeepTeal,
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = acceptProgress.currentLabel.ifBlank { "Saving question strand..." },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = DeepTeal
                                        )
                                        if (acceptProgress.total > 1) {
                                            Text(
                                                text = "${acceptProgress.processed} of ${acceptProgress.total} completed",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = DeepTeal.copy(alpha = 0.8f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (pendingResults.isNotEmpty()) {
                        item(key = "accept_all_high") {
                            Button(
                                onClick = {
                                    isBusy = true
                                    onAcceptAllHighConfidence { report ->
                                        isBusy = false
                                        val msg = buildString {
                                            append("Accepted ${report.acceptedCount} high confidence")
                                            if (report.skippedDuplicateCount > 0) {
                                                append(" • ${report.skippedDuplicateCount} duplicates skipped")
                                            }
                                            if (report.skippedNeedsCheckCount > 0) {
                                                append(" • ${report.skippedNeedsCheckCount} need check")
                                            }
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                },
                                enabled = !isBusy && !acceptProgress.isRunning && eligibleHighCount > 0,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("ai_inbox_accept_all_high_button")
                            ) {
                                Text(
                                    text = "Accept all high confidence ($eligibleHighCount)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (pendingResults.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No results waiting for review.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(sortedPendingResults, key = { it.id }) { item ->
                            val paper = papersById[item.paperItemId]
                            AiInboxResultRow(
                                result = item,
                                paper = paper,
                                isBusy = isBusy || acceptProgress.isRunning,
                                onEnsureLowResPreview = onEnsureLowResPreview,
                                onAddReferencePage = onAddReferencePage,
                                onAccept = {
                                    isBusy = true
                                    onAcceptResult(item.id, false) { outcome ->
                                        isBusy = false
                                        when (outcome) {
                                            is AcceptAiResultOutcome.Saved -> {
                                                Toast.makeText(context, "Saved to topic", Toast.LENGTH_SHORT).show()
                                            }
                                            is AcceptAiResultOutcome.DuplicateDetected -> {
                                                duplicateConfirmResultId = item.id
                                            }
                                            is AcceptAiResultOutcome.NeedsCheckBlocked -> {
                                                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                            }
                                            is AcceptAiResultOutcome.Failed -> {
                                                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                onReview = { onReviewResult(item) },
                                onDismiss = { onDismissResult(item.id) }
                            )
                        }
                    }
                }
            } else {
                // DISMISSED TAB
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (dismissedResults.isNotEmpty()) {
                        item {
                            OutlinedButton(
                                onClick = { confirmClearDismissed = true },
                                border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .testTag("ai_inbox_clear_dismissed_button")
                            ) {
                                Icon(AppIcons.DeleteOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clear all dismissed", color = DangerRed, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (dismissedResults.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Dismissed results stay here until you remove them.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(dismissedResults, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MiddleEllipsisText(
                                        text = item.paperName,
                                        suffix = " · ${item.questionLabel}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = "Pages ${item.qFromPage}-${item.qToPage}" +
                                            if (item.memoFromPage != null && item.memoToPage != null) " · Memo p${item.memoFromPage}-${item.memoToPage}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { onRestoreResult(item.id) },
                                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(56.dp)
                                                .testTag("ai_dismissed_restore_${item.id}")
                                        ) {
                                            Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Restore", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { confirmDeleteDismissedId = item.id },
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(56.dp)
                                                .testTag("ai_dismissed_delete_${item.id}")
                                        ) {
                                            Icon(AppIcons.DeleteForever, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Delete", color = DangerRed, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Duplicate check dialog on Accept
    duplicateConfirmResultId?.let { resId ->
        AlertDialog(
            onDismissRequest = { duplicateConfirmResultId = null },
            icon = { Icon(AppIcons.Warning, contentDescription = null, tint = WarmAmber) },
            title = { Text("Already in this topic", fontWeight = FontWeight.Bold) },
            text = { Text("A question with the exact same content is already saved in this topic. Save another copy anyway?") },
            confirmButton = {
                Button(
                    onClick = {
                        duplicateConfirmResultId = null
                        isBusy = true
                        onAcceptResult(resId, true) { outcome ->
                            isBusy = false
                            if (outcome is AcceptAiResultOutcome.Saved) {
                                Toast.makeText(context, "Saved to topic", Toast.LENGTH_SHORT).show()
                            } else if (outcome is AcceptAiResultOutcome.Failed) {
                                Toast.makeText(context, outcome.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                ) {
                    Text("Save anyway", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicateConfirmResultId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    confirmDeleteDismissedId?.let { delId ->
        AlertDialog(
            onDismissRequest = { confirmDeleteDismissedId = null },
            title = { Text("Delete result permanently?", fontWeight = FontWeight.Bold) },
            text = { Text("This dismissed AI result will be permanently removed.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDismissedForever(delId)
                        confirmDeleteDismissedId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDismissedId = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmClearDismissed) {
        AlertDialog(
            onDismissRequest = { confirmClearDismissed = false },
            title = { Text("Clear all dismissed results?", fontWeight = FontWeight.Bold) },
            text = { Text("All dismissed results in this inbox will be deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllDismissed()
                        confirmClearDismissed = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed)
                ) {
                    Text("Clear all", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDismissed = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private sealed interface CutPreviewLoadState {
    data object Loading : CutPreviewLoadState
    data class Ready(val bitmap: Bitmap) : CutPreviewLoadState
    data class Unavailable(val message: String) : CutPreviewLoadState
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiInboxResultRow(
    result: AiImportResultEntity,
    paper: AiImportPaperEntity?,
    isBusy: Boolean,
    onEnsureLowResPreview: (suspend (resultId: Long, forMemo: Boolean) -> String?)? = null,
    onAddReferencePage: (resultId: Long, pageNumber: Int) -> Unit = { _, _ -> },
    onAccept: () -> Unit,
    onReview: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasMemoAvailable = result.memoFromPage != null ||
        !result.memoCutPreviewPath.isNullOrBlank() ||
        (paper?.memoPageCount ?: 0) > 0

    var viewingMemo by remember(result.id) { mutableStateOf(false) }

    val previewState by produceState<CutPreviewLoadState>(
        initialValue = CutPreviewLoadState.Loading,
        result.id,
        result.qFromPage,
        result.qToPage,
        result.extraQuestionPagesCsv,
        result.memoFromPage,
        result.memoToPage,
        result.qStartYFraction,
        result.qEndYFraction,
        result.memoStartYFraction,
        result.memoEndYFraction,
        result.trimTop,
        result.trimBottom,
        result.memoTrimTop,
        result.memoTrimBottom,
        result.qCutPreviewPath,
        result.memoCutPreviewPath,
        result.hasPageError,
        viewingMemo
    ) {
        value = CutPreviewLoadState.Loading
        value = withContext(Dispatchers.IO) {
            if (result.hasPageError) {
                return@withContext CutPreviewLoadState.Unavailable(
                    "Selected pages are outside the paper. Tap Review to fix."
                )
            }
            if (viewingMemo && (result.memoFromPage == null || result.memoToPage == null)) {
                return@withContext CutPreviewLoadState.Unavailable(
                    "No matching memo section found."
                )
            }

            var activePath = if (viewingMemo) result.memoCutPreviewPath else result.qCutPreviewPath
            if (activePath.isNullOrBlank() || !File(activePath).exists()) {
                activePath = onEnsureLowResPreview?.invoke(result.id, viewingMemo)
            }
            if (!activePath.isNullOrBlank()) {
                val cachedFile = File(activePath)
                if (cachedFile.exists() && cachedFile.length() > 0L) {
                    val decoded = runCatching { BitmapFactory.decodeFile(cachedFile.absolutePath) }.getOrNull()
                    if (decoded != null) {
                        return@withContext CutPreviewLoadState.Ready(decoded)
                    }
                }
            }

            if (paper == null) {
                return@withContext CutPreviewLoadState.Unavailable("Source paper files unavailable.")
            }

            val targetPaths = if (viewingMemo) paper.getMemoPaths() else paper.getQuestionPaths()
            val isPdf = if (viewingMemo) paper.memoIsPdf else paper.questionIsPdf
            val fromPage = if (viewingMemo) result.memoFromPage else result.qFromPage
            val toPage = if (viewingMemo) result.memoToPage else result.qToPage
            if (targetPaths.isEmpty() || fromPage == null || toPage == null) {
                return@withContext CutPreviewLoadState.Unavailable("No preview pages available.")
            }

            val renderer = DocumentRenderer(context)
            try {
                val load = renderer.openFromCachedPaths(targetPaths, isPdfHint = isPdf)
                if (load !is DocumentLoadResult.Success) {
                    return@withContext CutPreviewLoadState.Unavailable("Could not render preview.")
                }
                val startY = if (viewingMemo) result.memoStartYFraction else result.qStartYFraction
                val endY = if (viewingMemo) result.memoEndYFraction else result.qEndYFraction
                val topTrim = (if (viewingMemo) result.memoTrimTop else result.trimTop).coerceIn(0f, 0.99f)
                val bottomTrim = (if (viewingMemo) result.memoTrimBottom else result.trimBottom).coerceIn((topTrim + 0.01f).coerceAtMost(1f), 1f)
                val hasCombinedTrim = topTrim > 0.001f || bottomTrim < 0.999f
                val hasPageCut = !result.isWholePages && !hasCombinedTrim && (startY > 0.001f || endY < 0.999f)
                val extraPages = if (!viewingMemo) result.getExtraQuestionPages() else emptyList()

                val fragments = if (hasPageCut || extraPages.isNotEmpty()) {
                    AiPdfCutLocator.buildPageFragmentsForCutAndExtraPages(
                        startPage = fromPage,
                        endPage = toPage,
                        startYFraction = if (hasPageCut) startY else 0f,
                        endYFraction = if (hasPageCut) endY else 1f,
                        extraPages = extraPages,
                        maxPageCount = renderer.pageCount
                    )
                } else {
                    ((fromPage - 1)..(toPage - 1))
                        .filter { it in 0 until renderer.pageCount }
                        .map { com.example.data.util.CropFragment(pageIndex = it) }
                }
                if (fragments.isEmpty()) {
                    return@withContext CutPreviewLoadState.Unavailable("Pages out of range.")
                }

                val stitched = PageStitcher.stitchFragmentsFromRenderer(
                    renderer = renderer,
                    fragments = fragments,
                    topTrimFraction = topTrim,
                    bottomTrimFraction = bottomTrim,
                    maxWidthPx = 760,
                    autoTrimMargins = false
                )
                if (stitched != null) {
                    CutPreviewLoadState.Ready(stitched)
                } else {
                    CutPreviewLoadState.Unavailable("Could not build preview strand.")
                }
            } finally {
                renderer.close()
            }
        }
    }

    val (confLabel, confBg, confFg) = when (result.confidence.lowercase()) {
        AiImportResultEntity.CONFIDENCE_HIGH -> Triple("High", LightSuccess, SuccessGreen)
        AiImportResultEntity.CONFIDENCE_MEDIUM -> Triple("Medium", LightAmber, OnAmberText)
        else -> Triple("Low", LightDanger, DangerRed)
    }

    val extraPages = result.getExtraQuestionPages()
    val pageRangeText = if (viewingMemo && result.memoFromPage != null && result.memoToPage != null) {
        if (result.memoFromPage == result.memoToPage) "page ${result.memoFromPage}"
        else "pages ${result.memoFromPage} to ${result.memoToPage}"
    } else {
        val baseRange = if (result.qFromPage == result.qToPage) "page ${result.qFromPage}"
        else "pages ${result.qFromPage} to ${result.qToPage}"
        if (extraPages.isEmpty()) baseRange else "$baseRange + p.${extraPages.joinToString(",")}"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (result.needsCheck) 1.5.dp else 1.dp,
            color = if (result.needsCheck) WarmAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_inbox_row_${result.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top row: Paper name + Question label & pages on left (full width up to Dismiss button)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    MiddleEllipsisText(
                        text = result.paperName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${result.questionLabel} · $pageRangeText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (result.topicGuess.isNotBlank()) {
                        MiddleEllipsisText(
                            text = "Topic: ${result.topicGuess}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DeepTeal,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("ai_row_dismiss_${result.id}")
                ) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "Dismiss result",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(shape = RoundedCornerShape(999.dp), color = confBg) {
                    Text(
                        text = confLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = confFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (result.ocrTag == "Read by Tesseract") {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LightTeal,
                        modifier = Modifier.testTag("ai_inbox_tesseract_tag_${result.id}")
                    ) {
                        Text(
                            text = "Read by Tesseract",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (result.needsCheck) {
                    val isForeignHeading = result.checkMessage?.startsWith("Contains Question ") == true
                    val isCheckTrim = result.checkMessage?.contains("Check trim", ignoreCase = true) == true
                    if (isForeignHeading || isCheckTrim) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = LightAmber,
                            modifier = Modifier.testTag("ai_inbox_needs_attention_${result.id}")
                        ) {
                            Text(
                                text = "Needs attention",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnAmberText,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LightAmber,
                        modifier = Modifier.testTag(
                            if (isCheckTrim) "ai_inbox_check_trim_${result.id}" else "ai_inbox_check_pages_${result.id}"
                        )
                    ) {
                        Text(
                            text = result.checkMessage ?: "Check cut",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnAmberText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (result.isWholePages) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = LightTeal,
                        modifier = Modifier.testTag("ai_row_whole_pages_${result.id}")
                    ) {
                        Text(
                            text = "Whole pages",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = DeepTeal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Outline gap notice banner (if heading missing/skipped)
            result.outlineNotice?.takeIf { it.isNotBlank() }?.let { outlineMsg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LightAmber,
                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_row_outline_notice_${result.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            tint = OnAmberText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = outlineMsg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = OnAmberText
                        )
                    }
                }
            }

            // Reference page suggestion banner (e.g. "This question uses TEXT A on page 3. Add page 3?")
            val refNotice = result.referenceNotice
            val refPage = result.suggestedRefPage
            if (!refNotice.isNullOrBlank() && refPage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LightAmber,
                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_row_ref_notice_${result.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            tint = OnAmberText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = refNotice,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = OnAmberText,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { onAddReferencePage(result.id, refPage) },
                            enabled = !isBusy,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ai_row_add_ref_page_${result.id}")
                        ) {
                            Text(
                                text = "Add page",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = DeepTeal
                            )
                        }
                    }
                }
            }

            // Numbering notice banner (if detected by app-side numbering checker)
            result.numberingNotice?.takeIf { it.isNotBlank() }?.let { notice ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LightAmber,
                    border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_row_numbering_notice_${result.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Warning,
                            contentDescription = null,
                            tint = OnAmberText,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = OnAmberText
                        )
                    }
                }
            }

            // Pill Question / Memo tabs
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (!viewingMemo) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { viewingMemo = false }
                        .testTag("ai_row_tab_question_${result.id}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Question",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (!viewingMemo) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (hasMemoAvailable) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (viewingMemo) DeepTeal else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { viewingMemo = true }
                            .testTag("ai_row_tab_memo_${result.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Memo",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (viewingMemo) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Cut preview box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_row_preview_${result.id}")
            ) {
                when (val state = previewState) {
                    CutPreviewLoadState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = DeepTeal,
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    }
                    is CutPreviewLoadState.Ready -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp, max = 250.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Image(
                                bitmap = state.bitmap.asImageBitmap(),
                                contentDescription = if (viewingMemo) "Cut memo preview" else "Cut question preview",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    is CutPreviewLoadState.Unavailable -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Accept (left filled teal 56dp) + Review (right outlined 56dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAccept,
                    enabled = !isBusy && !result.hasPageError,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("ai_row_accept_${result.id}")
                ) {
                    Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Accept", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onReview,
                    enabled = !isBusy,
                    border = BorderStroke(1.dp, DeepTeal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("ai_row_review_${result.id}")
                ) {
                    Text("Review", color = DeepTeal, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

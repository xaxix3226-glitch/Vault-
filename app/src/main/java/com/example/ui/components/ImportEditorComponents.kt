package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.util.CropFragment
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.WarmAmber

enum class EditorDocTab {
    PAPER,
    MEMO
}

@Composable
fun PaperMemoTabBar(
    activeTab: EditorDocTab,
    paperPageCount: Int,
    memoPageCount: Int,
    memoUsingPaper: Boolean,
    qFragmentCount: Int,
    aFragmentCount: Int,
    onSelectTab: (EditorDocTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val paperSelected = activeTab == EditorDocTab.PAPER
            val memoSelected = activeTab == EditorDocTab.MEMO

            TabPill(
                title = "Question Paper",
                subtitle = when {
                    qFragmentCount > 0 -> "$qFragmentCount crop${if (qFragmentCount == 1) "" else "s"}"
                    paperPageCount > 0 -> "$paperPageCount pages"
                    else -> "Load file"
                },
                selected = paperSelected,
                accentColor = DeepTeal,
                icon = Icons.Default.Description,
                onClick = { onSelectTab(EditorDocTab.PAPER) },
                testTag = "tab_question_paper",
                modifier = Modifier.weight(1f)
            )

            TabPill(
                title = "Answer Memo",
                subtitle = when {
                    aFragmentCount > 0 -> "$aFragmentCount crop${if (aFragmentCount == 1) "" else "s"}"
                    memoPageCount > 0 -> "$memoPageCount pages"
                    memoUsingPaper -> "Same file"
                    else -> "Optional memo"
                },
                selected = memoSelected,
                accentColor = WarmAmber,
                icon = Icons.Default.Lightbulb,
                onClick = { onSelectTab(EditorDocTab.MEMO) },
                testTag = "tab_answer_memo",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TabPill(
    title: String,
    subtitle: String,
    selected: Boolean,
    accentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) accentColor else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else accentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color.White.copy(alpha = 0.88f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun LoadedDocStatusStrip(
    activeTab: EditorDocTab,
    docTitle: String,
    pageCount: Int,
    hasSeparateMemo: Boolean,
    hasPaperLoaded: Boolean,
    onPickFile: () -> Unit,
    onUseSamePaperForMemo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = if (activeTab == EditorDocTab.MEMO) WarmAmber else DeepTeal
    Surface(
        color = accentColor.copy(alpha = 0.1f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (activeTab == EditorDocTab.MEMO && !hasSeparateMemo && hasPaperLoaded) {
                Text(
                    text = "Using Paper ($pageCount p) • Tap any page to box-crop memo",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
            } else {
                MiddleEllipsisText(
                    text = docTitle,
                    suffix = " • $pageCount p • Tap page to crop",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                        .testTag("loaded_doc_title")
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (activeTab == EditorDocTab.MEMO && hasSeparateMemo && hasPaperLoaded) {
                    TextButton(
                        onClick = onUseSamePaperForMemo,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("reuse_paper_doc_button")
                    ) {
                        Text("Use Paper", style = MaterialTheme.typography.labelSmall, color = DeepTeal)
                    }
                }
                FilledTonalButton(
                    onClick = onPickFile,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accentColor.copy(alpha = 0.18f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag(
                        if (activeTab == EditorDocTab.MEMO) "different_memo_button" else "switch_paper_file_button"
                    )
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (activeTab == EditorDocTab.MEMO && !hasSeparateMemo) "Load Memo" else "Change File",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyTabDocumentPlaceholder(
    activeTab: EditorDocTab,
    hasPaperLoaded: Boolean,
    onPickFile: () -> Unit,
    onReusePaper: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (activeTab == EditorDocTab.MEMO) WarmAmber else DeepTeal
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.12f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (activeTab == EditorDocTab.MEMO) Icons.Default.Lightbulb else Icons.Default.UploadFile,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (activeTab == EditorDocTab.MEMO) {
                        "Import Answer Memo (PDF or Images)"
                    } else {
                        "Import Question Paper (PDF or Images)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (activeTab == EditorDocTab.MEMO) {
                        "Load a separate memo PDF or screenshots, or reuse your Question Paper if answers are at the back."
                    } else {
                        "Pick a past-paper PDF, screenshots, or camera photos, then tap any page to box-crop a question."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onPickFile,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("empty_tab_import_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (activeTab == EditorDocTab.MEMO) "Choose Memo PDF / Images" else "Choose Paper PDF / Images",
                        fontWeight = FontWeight.Bold
                    )
                }
                if (activeTab == EditorDocTab.MEMO && hasPaperLoaded) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onReusePaper,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Use Same Document as Memo")
                    }
                }
            }
        }
    }
}

@Composable
fun ExtractionTrayBar(
    questionFragments: List<CropFragment>,
    answerFragments: List<CropFragment>,
    isReplaceAnswerOnly: Boolean,
    isReplaceQuestionOnly: Boolean,
    savedSessionCount: Int,
    onRemoveQuestionFragment: (String) -> Unit,
    onRemoveAnswerFragment: (String) -> Unit,
    onReviewAndSave: () -> Unit,
    modifier: Modifier = Modifier,
    reviewButtonLabel: String = "Review",
    reviewButtonTag: String = "step1_next_button"
) {
    val canProceed = when {
        isReplaceAnswerOnly -> answerFragments.isNotEmpty()
        else -> questionFragments.isNotEmpty()
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // Queued fragments chips strip
            if (questionFragments.isNotEmpty() || answerFragments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    questionFragments.forEachIndexed { idx, frag ->
                        FragmentChip(
                            label = "Q${idx + 1} • P.${frag.pageIndex + 1}" + if (frag.isFullPage) "" else " crop",
                            accentColor = DeepTeal,
                            onRemove = { onRemoveQuestionFragment(frag.id) },
                            testTag = "q_fragment_chip_$idx"
                        )
                    }
                    answerFragments.forEachIndexed { idx, frag ->
                        FragmentChip(
                            label = "A${idx + 1} • P.${frag.pageIndex + 1}" + if (frag.isFullPage) "" else " crop",
                            accentColor = WarmAmber,
                            onRemove = { onRemoveAnswerFragment(frag.id) },
                            testTag = "a_fragment_chip_$idx"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val statusHeadline = when {
                        isReplaceAnswerOnly && answerFragments.isEmpty() -> "Tap a memo page to crop answer"
                        isReplaceAnswerOnly -> "${answerFragments.size} answer crop(s) ready"
                        questionFragments.isEmpty() -> "Tap a page to box-crop question"
                        answerFragments.isEmpty() && !isReplaceQuestionOnly ->
                            "${questionFragments.size} Q crop(s) • Switch to Memo tab or save Q-only"
                        else -> "${questionFragments.size} Q crop(s) + ${answerFragments.size} Memo crop(s)"
                    }
                    Text(
                        text = statusHeadline,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (canProceed) DeepTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (savedSessionCount > 0) {
                            "$savedSessionCount saved in this session • Tap + on a page for quick full-page add"
                        } else {
                            "Tap page to box-crop • Tap + icon for full page"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Button(
                    onClick = onReviewAndSave,
                    enabled = canProceed,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReplaceAnswerOnly) WarmAmber else DeepTeal
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(reviewButtonTag)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(reviewButtonLabel, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun FragmentChip(
    label: String,
    accentColor: Color,
    onRemove: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove $label",
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

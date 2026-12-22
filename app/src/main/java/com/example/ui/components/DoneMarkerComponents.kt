package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.QuestionCompletionSummary
import com.example.data.util.TimerSettings
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightSuccess
import com.example.ui.theme.SuccessGreen

/**
 * Green "Done" chip shown at the top of a question card when validCount >= 1.
 * Shows "x2", "x3", etc. next to "Done" when validCount >= 2. No emoji.
 */
@Composable
fun QuestionDoneChip(
    summary: QuestionCompletionSummary,
    modifier: Modifier = Modifier
) {
    if (summary.validCount <= 0) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = if (isDark) Color(0xFF143623) else LightSuccess
    val contentColor = if (isDark) Color(0xFF86EFAC) else SuccessGreen

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = "Done",
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Done",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = contentColor
            )
            if (summary.validCount >= 2) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "x${summary.validCount}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = contentColor
                )
            }
        }
    }
}

/**
 * Footer shown at the end of the memo view, below the answer.
 * - 0 valid marks: "Mark as done?" + "Mark as done" button.
 * - >=1 valid marks: "Done Nx, last <ago>" + "Mark done again" button.
 */
@Composable
fun MemoMarkDoneFooter(
    questionId: Long,
    summary: QuestionCompletionSummary,
    onMarkDoneClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonTestTag: String = "mark_done_button_$questionId"
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val greenAccent = if (isDark) Color(0xFF86EFAC) else SuccessGreen
    val greenContainer = if (isDark) Color(0xFF143623) else LightSuccess

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (summary.validCount > 0) greenContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("memo_done_footer_$questionId"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val statusText = if (summary.validCount <= 0) {
            "Mark as done?"
        } else {
            val agoText = summary.lastCompletedAt?.let { TimerSettings.formatDoneAgo(it) } ?: "Today"
            val agoPhrase = if (agoText == "Today" || agoText == "Yesterday") agoText.lowercase() else agoText
            "Done ${summary.validCount}x, last $agoPhrase"
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            if (summary.validCount > 0) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = greenAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.validCount > 0) greenAccent else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("memo_done_status_$questionId")
            )
        }

        if (summary.validCount <= 0) {
            Button(
                onClick = onMarkDoneClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DeepTeal,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(buttonTestTag)
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Mark as done", fontWeight = FontWeight.Bold)
            }
        } else {
            OutlinedButton(
                onClick = onMarkDoneClick,
                border = BorderStroke(1.dp, greenAccent.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(buttonTestTag)
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = greenAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Mark done again",
                    color = greenAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

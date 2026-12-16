package com.example.ui.components

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit

/**
 * Displays [text] wrapping up to [maxLines] (default 2) across the full available width,
 * and if it still does not fit, truncates the middle with "…" so both the start and end
 * of file names, subject names, and topic names stay legible.
 */
@Composable
fun MiddleEllipsisText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 2,
    suffix: String = ""
) {
    val effectiveStyle = style.merge(
        TextStyle(
            color = if (color != Color.Unspecified) color else style.color,
            fontWeight = fontWeight ?: style.fontWeight,
            fontSize = if (fontSize != TextUnit.Unspecified) fontSize else style.fontSize
        )
    )
    val fullText = if (suffix.isEmpty()) text else "$text$suffix"
    val textMeasurer = rememberTextMeasurer()

    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth
        if (maxWidthPx <= 0 || maxWidthPx == Constraints.Infinity) {
            Text(
                text = fullText,
                style = effectiveStyle,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val displayText = remember(fullText, effectiveStyle, maxLines, maxWidthPx) {
                computeMiddleTruncatedText(
                    fullText = fullText,
                    style = effectiveStyle,
                    maxLines = maxLines,
                    maxWidthPx = maxWidthPx,
                    textMeasurer = textMeasurer
                )
            }
            Text(
                text = displayText,
                style = effectiveStyle,
                maxLines = maxLines,
                softWrap = maxLines > 1
            )
        }
    }
}

@VisibleForTesting
internal fun computeMiddleTruncatedText(
    fullText: String,
    style: TextStyle,
    maxLines: Int,
    maxWidthPx: Int,
    textMeasurer: TextMeasurer
): String {
    if (fullText.isEmpty() || maxWidthPx <= 0 || maxLines <= 0) return fullText

    fun fits(candidate: String): Boolean {
        val result = textMeasurer.measure(
            text = candidate,
            style = style,
            softWrap = maxLines > 1,
            constraints = Constraints(maxWidth = maxWidthPx)
        )
        if (result.hasVisualOverflow) return false
        if (result.lineCount > maxLines) return false
        for (i in 0 until result.lineCount) {
            val lineWidth = result.getLineRight(i) - result.getLineLeft(i)
            if (lineWidth > maxWidthPx.toFloat()) return false
        }
        return true
    }

    if (fits(fullText)) return fullText

    val ellipsis = "…"
    var low = 2
    var high = fullText.length - 1
    var best: String? = null

    while (low <= high) {
        val mid = (low + high) ushr 1
        val leftCount = (mid + 1) / 2
        val rightCount = mid - leftCount
        val candidate = buildString {
            append(fullText.substring(0, leftCount))
            append(ellipsis)
            if (rightCount > 0) {
                append(fullText.substring(fullText.length - rightCount))
            }
        }
        if (fits(candidate)) {
            best = candidate
            low = mid + 1
        } else {
            high = mid - 1
        }
    }

    return best ?: if (fullText.length > 2) "${fullText.first()}$ellipsis" else fullText
}

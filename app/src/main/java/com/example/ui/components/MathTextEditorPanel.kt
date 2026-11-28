package com.example.ui.components

import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.util.NumberingNotice
import com.example.data.util.TextNormalizationUtils
import com.example.data.util.TextPreviewError
import com.example.ui.theme.AppIcons
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.LightAmber
import com.example.ui.theme.LightDanger
import com.example.ui.theme.LightTeal
import com.example.ui.theme.OnAmberText
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class TextEditorPaneMode {
    EDIT,
    PREVIEW
}

private data class MathBarKey(
    val id: String,
    val displayText: String,
    val contentDescription: String,
    val snippet: String,
    val cursorOffset: Int,
    val wrapPrefix: String? = null,
    val wrapSuffix: String? = null,
    val wrapCursorAtEnd: Boolean = true,
    val isFractionIcon: Boolean = false
)

private val MATH_BAR_KEYS = listOf(
    MathBarKey("power", "x\u207F", "Power", "^{}", 2, wrapPrefix = "^{", wrapSuffix = "}", wrapCursorAtEnd = true),
    MathBarKey("subscript", "x\u2099", "Subscript", "_{}", 2, wrapPrefix = "_{", wrapSuffix = "}", wrapCursorAtEnd = true),
    MathBarKey("sqrt", "\u221A", "Square root", "\\sqrt{}", 6, wrapPrefix = "\\sqrt{", wrapSuffix = "}", wrapCursorAtEnd = true),
    MathBarKey("fraction", "a/b", "Fraction", "\\frac{}{}", 6, wrapPrefix = "\\frac{", wrapSuffix = "}{}", wrapCursorAtEnd = false, isFractionIcon = true),
    MathBarKey("chem", "Chem", "Chemical formula", "\\ce{}", 4, wrapPrefix = "\\ce{", wrapSuffix = "}", wrapCursorAtEnd = true),
    MathBarKey("deg", "\u00B0", "Degree", "^{\\circ}", 8),
    MathBarKey("ohm", "\u03A9", "Ohm", "\\Omega ", 7),
    MathBarKey("micro", "\u00B5", "Micro", "\\mu ", 4),
    MathBarKey("ms2", "m/s\u00B2", "Metres per second squared", "\\text{m/s}^{2} ", 15),
    MathBarKey("nm", "N\u00B7m", "Newton metres", "\\text{N}\\cdot\\text{m} ", 20),
    MathBarKey("table", "Table", "Insert 2-column table", "\n| Column 1 | Column 2 |\n| --- | --- |\n|  |  |\n", 3),
    MathBarKey("pi", "\u03C0", "Pi", "\\pi ", 4),
    MathBarKey("theta", "\u03B8", "Theta", "\\theta ", 7),
    MathBarKey("delta", "\u0394", "Delta", "\\Delta ", 7),
    MathBarKey("alpha", "\u03B1", "Alpha", "\\alpha ", 7),
    MathBarKey("beta", "\u03B2", "Beta", "\\beta ", 6),
    MathBarKey("pm", "\u00B1", "Plus or minus", "\\pm ", 4),
    MathBarKey("times", "\u00D7", "Multiply", "\\times ", 7),
    MathBarKey("div", "\u00F7", "Divide", "\\div ", 5),
    MathBarKey("le", "\u2264", "Less or equal", "\\le ", 4),
    MathBarKey("ge", "\u2265", "Greater or equal", "\\ge ", 4),
    MathBarKey("ne", "\u2260", "Not equal", "\\ne ", 4),
    MathBarKey("infty", "\u221E", "Infinity", "\\infty ", 7),
    MathBarKey("arrow", "\u2192", "Arrow", "\\to ", 4),
    MathBarKey("sum", "\u2211", "Sum", "\\sum ", 5),
    MathBarKey("int", "\u222B", "Integral", "\\int ", 5)
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MathTextEditorPanel(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    autoDetectMath: Boolean,
    onAutoDetectMathChange: (Boolean) -> Unit,
    mode: TextEditorPaneMode,
    onModeChange: (TextEditorPaneMode) -> Unit,
    placeholderText: String,
    modifier: Modifier = Modifier,
    joinBrokenLines: Boolean = true,
    onJoinBrokenLinesChange: (Boolean) -> Unit = {},
    showAsPlainText: Boolean = false,
    onShowAsPlainTextChange: (Boolean) -> Unit = {},
    headerRowEnabled: Boolean = false,
    onHeaderRowEnabledChange: (Boolean) -> Unit = {},
    numberingNotices: List<NumberingNotice> = emptyList(),
    answerMismatchNotices: List<String> = emptyList(),
    isAnswerTab: Boolean = false,
    onErrorsChanged: (List<TextPreviewError>) -> Unit = {},
    historyResetKey: Any = "default"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val editorFocusRequester = remember { FocusRequester() }
    val editorScrollState = rememberScrollState()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }

    val undoStack = remember(historyResetKey) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(historyResetKey) { mutableStateListOf<TextFieldValue>() }
    var lastPushTimeMs by remember(historyResetKey) { mutableLongStateOf(0L) }
    var showPictureDialog by remember { mutableStateOf(false) }
    var joinedLinesUndoSnapshot by remember(historyResetKey) { mutableStateOf<TextFieldValue?>(null) }
    var charLimitHit by remember { mutableStateOf(false) }
    var previewErrors by remember { mutableStateOf<List<TextPreviewError>>(emptyList()) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pendingJumpOffset by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(mode) {
        if (mode == TextEditorPaneMode.PREVIEW) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(pendingJumpOffset, mode, textLayoutResult) {
        val targetOffset = pendingJumpOffset
        val layout = textLayoutResult
        if (mode == TextEditorPaneMode.EDIT && targetOffset != null && layout != null) {
            val safeIdx = targetOffset.coerceIn(0, layout.layoutInput.text.length)
            val rect = layout.getCursorRect(safeIdx)
            val paddedRect = Rect(
                left = 0f,
                top = (rect.top - 40f).coerceAtLeast(0f),
                right = rect.right + 16f,
                bottom = rect.bottom + 80f
            )
            bringIntoViewRequester.bringIntoView(paddedRect)
            pendingJumpOffset = null
        }
    }

    fun applyBoundedChange(nextRaw: TextFieldValue, pushSnapshotBefore: TextFieldValue?) {
        val limitedText = if (nextRaw.text.length > TextNormalizationUtils.MAX_TEXT_PAGE_CHARS) {
            charLimitHit = true
            Toast.makeText(
                context,
                "Page limit is ${TextNormalizationUtils.MAX_TEXT_PAGE_CHARS} characters.",
                Toast.LENGTH_SHORT
            ).show()
            nextRaw.text.take(TextNormalizationUtils.MAX_TEXT_PAGE_CHARS)
        } else {
            charLimitHit = false
            nextRaw.text
        }
        val clampedStart = nextRaw.selection.start.coerceIn(0, limitedText.length)
        val clampedEnd = nextRaw.selection.end.coerceIn(0, limitedText.length)
        val bounded = TextFieldValue(limitedText, TextRange(clampedStart, clampedEnd))

        if (pushSnapshotBefore != null && pushSnapshotBefore.text != bounded.text) {
            if (undoStack.lastOrNull()?.text != pushSnapshotBefore.text) {
                undoStack.add(pushSnapshotBefore)
                if (undoStack.size > 60) undoStack.removeAt(0)
            }
            redoStack.clear()
        }
        onValueChange(bounded)
    }

    fun handleTypingChange(next: TextFieldValue) {
        if (next.text != value.text) {
            joinedLinesUndoSnapshot = null
            val now = System.currentTimeMillis()
            val lenDelta = abs(next.text.length - value.text.length)
            val wordBoundary = next.text.endsWith(" ") || next.text.endsWith("\n")
            val shouldPush = undoStack.isEmpty() || lenDelta > 1 || wordBoundary || (now - lastPushTimeMs > 700L)
            lastPushTimeMs = now
            applyBoundedChange(next, pushSnapshotBefore = if (shouldPush) value else null)
        } else {
            onValueChange(next)
        }
    }

    fun performUndo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.add(value)
        joinedLinesUndoSnapshot = null
        charLimitHit = prev.text.length >= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS
        onValueChange(prev)
    }

    fun performRedo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.add(value)
        joinedLinesUndoSnapshot = null
        charLimitHit = next.text.length >= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS
        onValueChange(next)
    }

    fun pastePlainText() {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clip = cm?.primaryClip
        val raw = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString()
        } else null
        val cleaned = raw?.let { TextNormalizationUtils.cleanPastedText(it) }
        if (cleaned.isNullOrEmpty()) {
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            return
        }

        val selStart = value.selection.min.coerceIn(0, value.text.length)
        val selEnd = value.selection.max.coerceIn(selStart, value.text.length)

        val unjoinedUpdated = buildString {
            append(value.text.substring(0, selStart))
            append(cleaned)
            append(value.text.substring(selEnd))
        }
        val preJoinValue = TextFieldValue(
            text = unjoinedUpdated.take(TextNormalizationUtils.MAX_TEXT_PAGE_CHARS),
            selection = TextRange((selStart + cleaned.length).coerceAtMost(TextNormalizationUtils.MAX_TEXT_PAGE_CHARS))
        )

        val (finalPaste, joinedAny) = if (joinBrokenLines) {
            TextNormalizationUtils.joinBrokenLines(cleaned)
        } else {
            cleaned to false
        }

        val finalUpdated = buildString {
            append(value.text.substring(0, selStart))
            append(finalPaste)
            append(value.text.substring(selEnd))
        }

        joinedLinesUndoSnapshot = if (joinedAny) preJoinValue else null
        applyBoundedChange(
            TextFieldValue(
                text = finalUpdated,
                selection = TextRange(selStart + finalPaste.length)
            ),
            pushSnapshotBefore = value
        )
    }

    fun applyMathKey(key: MathBarKey) {
        val selStart = value.selection.min.coerceIn(0, value.text.length)
        val selEnd = value.selection.max.coerceIn(selStart, value.text.length)
        val selected = value.text.substring(selStart, selEnd)
        joinedLinesUndoSnapshot = null

        val inserted: String
        val nextCursor: Int
        if (selected.isNotEmpty() && key.wrapPrefix != null && key.wrapSuffix != null) {
            inserted = "${key.wrapPrefix}$selected${key.wrapSuffix}"
            nextCursor = if (key.wrapCursorAtEnd) {
                selStart + inserted.length
            } else {
                // For fraction \frac{sel}{}, put cursor inside denominator {}
                selStart + key.wrapPrefix.length + selected.length + 2
            }
        } else {
            inserted = key.snippet
            nextCursor = selStart + key.cursorOffset
        }

        val updated = buildString {
            append(value.text.substring(0, selStart))
            append(inserted)
            append(value.text.substring(selEnd))
        }
        applyBoundedChange(
            TextFieldValue(updated, TextRange(nextCursor.coerceIn(0, updated.length))),
            pushSnapshotBefore = value
        )
    }

    fun jumpToLine(targetLineOneBased: Int) {
        val targetIdx = findLineStartIndex(value.text, targetLineOneBased)
        onModeChange(TextEditorPaneMode.EDIT)
        onValueChange(TextFieldValue(value.text, TextRange(targetIdx)))
        pendingJumpOffset = targetIdx
        scope.launch {
            runCatching { editorFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Primary toolbar: [Paste] [Picture] [Undo] [Redo] [Clear] ... [Edit | Preview]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LightTeal.copy(alpha = 0.75f),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { pastePlainText() }
                            .testTag("text_editor_paste_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(AppIcons.Copy, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Paste", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = DeepTeal)
                        }
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showPictureDialog = true }
                            .testTag("text_editor_insert_picture_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(AppIcons.AddPhoto, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Picture", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                item {
                    IconButton(
                        onClick = { performUndo() },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("text_editor_undo_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Undo,
                            contentDescription = "Undo",
                            tint = if (undoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                item {
                    IconButton(
                        onClick = { performRedo() },
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("text_editor_redo_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Redo,
                            contentDescription = "Redo",
                            tint = if (redoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                item {
                    TextButton(
                        onClick = {
                            if (value.text.isNotEmpty()) {
                                joinedLinesUndoSnapshot = null
                                applyBoundedChange(TextFieldValue("", TextRange(0)), pushSnapshotBefore = value)
                            }
                        },
                        enabled = value.text.isNotEmpty(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("text_editor_clear_button")
                    ) {
                        Text(
                            text = "Clear",
                            fontWeight = FontWeight.SemiBold,
                            color = if (value.text.isNotEmpty()) DangerRed else MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Edit / Preview segmented switch
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeTogglePill(
                        label = "Edit",
                        selected = mode == TextEditorPaneMode.EDIT,
                        onClick = { onModeChange(TextEditorPaneMode.EDIT) },
                        testTag = "text_editor_mode_edit"
                    )
                    ModeTogglePill(
                        label = "Preview",
                        selected = mode == TextEditorPaneMode.PREVIEW,
                        onClick = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onModeChange(TextEditorPaneMode.PREVIEW)
                        },
                        testTag = "text_editor_mode_preview"
                    )
                }
            }
        }

        // Formatting toggles strip + character count
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                FilterChip(
                    selected = joinBrokenLines,
                    onClick = { onJoinBrokenLinesChange(!joinBrokenLines) },
                    label = { Text("Join broken lines", maxLines = 1) },
                    leadingIcon = if (joinBrokenLines) {
                        { Icon(AppIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LightTeal,
                        selectedLabelColor = DeepTeal
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("join_broken_lines_chip")
                )
            }
            item {
                FilterChip(
                    selected = autoDetectMath && !showAsPlainText,
                    enabled = !showAsPlainText,
                    onClick = { onAutoDetectMathChange(!autoDetectMath) },
                    label = { Text("Auto-detect maths", maxLines = 1) },
                    leadingIcon = if (autoDetectMath && !showAsPlainText) {
                        { Icon(AppIcons.Functions, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LightTeal,
                        selectedLabelColor = DeepTeal
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("auto_detect_math_switch")
                )
            }
            item {
                FilterChip(
                    selected = showAsPlainText,
                    onClick = { onShowAsPlainTextChange(!showAsPlainText) },
                    label = { Text("Show as plain text", maxLines = 1) },
                    leadingIcon = { Icon(AppIcons.TextFields, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LightAmber,
                        selectedLabelColor = Color(0xFF2B1A00)
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("show_plain_text_chip")
                )
            }
            item {
                FilterChip(
                    selected = headerRowEnabled,
                    onClick = { onHeaderRowEnabledChange(!headerRowEnabled) },
                    label = { Text("Header row", maxLines = 1) },
                    leadingIcon = { Icon(AppIcons.TableChart, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = LightTeal,
                        selectedLabelColor = DeepTeal
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("table_header_row_chip")
                )
            }
        }

        // Optional "Lines joined" chip with Undo right after pasting wrapped PDF/Word prose
        joinedLinesUndoSnapshot?.let { revertValue ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = LightTeal,
                    border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.25f)),
                    modifier = Modifier.testTag("lines_joined_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.CheckCircle, contentDescription = null, tint = DeepTeal, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Lines joined",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = DeepTeal
                        )
                        TextButton(
                            onClick = {
                                applyBoundedChange(revertValue, pushSnapshotBefore = value)
                                joinedLinesUndoSnapshot = null
                            },
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("lines_joined_undo_button")
                        ) {
                            Text("Undo", fontWeight = FontWeight.Bold, color = DeepTeal)
                        }
                    }
                }
            }
        }

        // Formula / symbol / length warning banner with Jump button
        val firstError = previewErrors.firstOrNull()
        if (firstError != null || charLimitHit || value.text.length >= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (firstError != null) LightDanger else LightAmber,
                border = BorderStroke(1.dp, if (firstError != null) DangerRed.copy(alpha = 0.4f) else WarmAmber.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("text_editor_error_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Warning,
                        contentDescription = null,
                        tint = if (firstError != null) DangerRed else Color(0xFF7A4B00),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val bannerText = when {
                        firstError != null && previewErrors.size > 1 ->
                            "${firstError.message} (+${previewErrors.size - 1} more)"
                        firstError != null -> firstError.message
                        else -> "Page limit reached (${TextNormalizationUtils.MAX_TEXT_PAGE_CHARS} characters max)."
                    }
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (firstError != null) DangerRed else Color(0xFF2B1A00),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (firstError != null) {
                        TextButton(
                            onClick = { jumpToLine(firstError.line) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("error_banner_jump_button")
                        ) {
                            Text("Jump", fontWeight = FontWeight.Bold, color = DangerRed)
                        }
                    }
                }
            }
        }

        // Answer accuracy reminder (PDF Page 3 #4)
        if (isAnswerTab && mode == TextEditorPaneMode.EDIT) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = LightAmber,
                border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("answer_check_reminder_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = null,
                        tint = OnAmberText,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Check your answer before saving. Answers pasted from other sources can contain mistakes.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = OnAmberText
                    )
                }
            }
        }

        // Non-blocking exam structure notices (numbering gaps, repeats, answer mismatch)
        val firstMismatch = answerMismatchNotices.firstOrNull()
        val firstNumberNotice = numberingNotices.firstOrNull()
        if (firstMismatch != null || firstNumberNotice != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = LightAmber,
                border = BorderStroke(1.dp, WarmAmber.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("text_editor_structure_notice_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = null,
                        tint = Color(0xFF7A4B00),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val noticeMessage = when {
                        firstMismatch != null && answerMismatchNotices.size > 1 ->
                            "$firstMismatch (+${answerMismatchNotices.size - 1} more)"
                        firstMismatch != null -> firstMismatch
                        firstNumberNotice != null && numberingNotices.size > 1 ->
                            "${firstNumberNotice.message} (+${numberingNotices.size - 1} more)"
                        else -> firstNumberNotice?.message.orEmpty()
                    }
                    Text(
                        text = noticeMessage,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = OnAmberText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 6.dp)
                    )
                    if (firstMismatch == null && firstNumberNotice != null) {
                        TextButton(
                            onClick = { jumpToLine(firstNumberNotice.line) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("notice_banner_jump_button")
                        ) {
                            Text("Jump", fontWeight = FontWeight.Bold, color = Color(0xFF7A4B00))
                        }
                    }
                }
            }
        }

        // Main editor / warm live preview viewport (kept alive in a single Box so WebView stays warm!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // Warm preview stays mounted across Edit <-> Preview switches (hidden cleanly while typing)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
            ) {
                WarmOfflinePreviewPane(
                    rawText = value.text,
                    autoDetectMath = autoDetectMath,
                    showAsPlainText = showAsPlainText,
                    headerRowEnabled = headerRowEnabled,
                    isVisible = mode == TextEditorPaneMode.PREVIEW && value.text.isNotBlank(),
                    isAnswerPage = isAnswerTab,
                    onErrorsDetected = { errs ->
                        previewErrors = errs
                        onErrorsChanged(errs)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("text_editor_preview_webview")
                )

                if (mode == TextEditorPaneMode.PREVIEW && value.text.isBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Nothing to preview yet. Switch to Edit and type or paste your question.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF52625F),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (mode == TextEditorPaneMode.EDIT) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(editorScrollState)
                            .padding(14.dp)
                    ) {
                        if (value.text.isEmpty()) {
                            Text(
                                text = placeholderText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                lineHeight = 22.sp
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = { handleTypingChange(it) },
                            onTextLayout = { textLayoutResult = it },
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                fontFamily = FontFamily.SansSerif
                            ),
                            cursorBrush = SolidColor(DeepTeal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 280.dp)
                                .focusRequester(editorFocusRequester)
                                .bringIntoViewRequester(bringIntoViewRequester)
                                .testTag("text_editor_input")
                        )
                    }
                }
            }
        }

        // Character counter caption when long
        if (value.text.length >= 1000) {
            Text(
                text = "${value.text.length} / ${TextNormalizationUtils.MAX_TEXT_PAGE_CHARS} characters",
                style = MaterialTheme.typography.labelSmall,
                color = if (value.text.length >= TextNormalizationUtils.MAX_TEXT_PAGE_CHARS) DangerRed
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(horizontal = 20.dp, vertical = 2.dp)
            )
        }

        // Docked horizontally scrolling maths, units & chemistry bar above keyboard
        if (mode == TextEditorPaneMode.EDIT) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("math_symbol_bar")
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(MATH_BAR_KEYS, key = { it.id }) { key ->
                        MathBarKeyButton(
                            item = key,
                            onClick = { applyMathKey(key) }
                        )
                    }
                }
            }
        }
    }

    if (showPictureDialog) {
        EmbeddedPicturePickerDialog(
            onPictureCopied = { fileName, caption ->
                showPictureDialog = false
                val token = TextNormalizationUtils.buildPictureToken(fileName, caption)
                val selStart = value.selection.min.coerceIn(0, value.text.length)
                val selEnd = value.selection.max.coerceIn(selStart, value.text.length)
                val needLeadingNewline = selStart > 0 && value.text[selStart - 1] != '\n'
                val insertion = buildString {
                    if (needLeadingNewline) append('\n')
                    append(token)
                    append('\n')
                }
                val updated = buildString {
                    append(value.text.substring(0, selStart))
                    append(insertion)
                    append(value.text.substring(selEnd))
                }
                applyBoundedChange(
                    TextFieldValue(updated, TextRange(selStart + insertion.length)),
                    pushSnapshotBefore = value
                )
            },
            onDismiss = { showPictureDialog = false }
        )
    }
}

private fun findLineStartIndex(text: String, lineOneBased: Int): Int {
    if (lineOneBased <= 1 || text.isEmpty()) return 0
    var currentLine = 1
    var idx = 0
    while (idx < text.length) {
        if (currentLine >= lineOneBased) return idx
        if (text[idx] == '\n') {
            currentLine++
        }
        idx++
    }
    return text.length
}

@Composable
private fun ModeTogglePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) DeepTeal else Color.Transparent,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun MathBarKeyButton(
    item: MathBarKey,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .widthIn(min = 48.dp)
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("math_key_${item.id}")
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (item.isFractionIcon) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "a",
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 11.sp
                    )
                    HorizontalDivider(
                        modifier = Modifier.width(14.dp),
                        thickness = 1.2.dp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "b",
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 11.sp
                    )
                }
            } else if (item.id == "chem" || item.id == "table") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (item.id == "chem") AppIcons.Science else AppIcons.TableChart,
                        contentDescription = item.contentDescription,
                        tint = DeepTeal,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = item.displayText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Text(
                    text = item.displayText,
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

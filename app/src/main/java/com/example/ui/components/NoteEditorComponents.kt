package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.DrawingToolType
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteDrawingColorPalette
import com.example.data.local.entity.NotePenSize
import com.example.data.local.entity.StrokePoint
import com.example.data.local.entity.VectorStroke
import com.example.data.local.entity.eraseStrokesNearPoint
import com.example.data.local.entity.visibleStrokesInRange
import com.example.data.util.NotePictureStorage
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.TealContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 1:1 offset-preserving VisualTransformation for `# ` headings, `**bold**` spans, and `- ` bullets
 * so BasicTextField cursor & selection ranges always match the raw markdown text cleanly.
 */
class NoteMarkdownVisualTransformation(
    private val baseFontSizeSp: Float,
    private val headingColor: Color,
    private val markerTint: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val annotated = buildAnnotatedString {
            var offset = 0
            val lines = raw.split('\n')
            lines.forEachIndexed { lineIdx, line ->
                val isHeading = line.startsWith("# ")
                val isBullet = line.startsWith("- ")
                if (isHeading) {
                    withStyle(
                        SpanStyle(
                            color = markerTint,
                            fontSize = (baseFontSizeSp + 4f).sp,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append("# ")
                    }
                    appendFormattedInline(
                        segment = line.substring(2),
                        baseStyle = SpanStyle(
                            color = headingColor,
                            fontSize = (baseFontSizeSp + 4f).sp,
                            fontWeight = FontWeight.Bold
                        ),
                        markerTint = markerTint
                    )
                } else if (isBullet) {
                    withStyle(
                        SpanStyle(
                            color = headingColor,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append("- ")
                    }
                    appendFormattedInline(
                        segment = line.substring(2),
                        baseStyle = SpanStyle(),
                        markerTint = markerTint
                    )
                } else {
                    appendFormattedInline(
                        segment = line,
                        baseStyle = SpanStyle(),
                        markerTint = markerTint
                    )
                }
                if (lineIdx < lines.lastIndex) {
                    append("\n")
                }
                offset += line.length + 1
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }

    private fun AnnotatedString.Builder.appendFormattedInline(
        segment: String,
        baseStyle: SpanStyle,
        markerTint: Color
    ) {
        var i = 0
        while (i < segment.length) {
            val boldOpen = segment.indexOf("**", i)
            val italicOpen = findSingleAsterisk(segment, i)
            val nextBold = if (boldOpen >= 0) boldOpen else Int.MAX_VALUE
            val nextItalic = if (italicOpen >= 0) italicOpen else Int.MAX_VALUE

            if (nextBold == Int.MAX_VALUE && nextItalic == Int.MAX_VALUE) {
                withStyle(baseStyle) { append(segment.substring(i)) }
                break
            }

            if (nextBold <= nextItalic) {
                val close = segment.indexOf("**", boldOpen + 2)
                if (close < 0) {
                    withStyle(baseStyle) { append(segment.substring(i)) }
                    break
                }
                if (boldOpen > i) {
                    withStyle(baseStyle) { append(segment.substring(i, boldOpen)) }
                }
                withStyle(baseStyle.merge(SpanStyle(color = markerTint))) { append("**") }
                appendFormattedInline(
                    segment = segment.substring(boldOpen + 2, close),
                    baseStyle = baseStyle.merge(SpanStyle(fontWeight = FontWeight.Bold)),
                    markerTint = markerTint
                )
                withStyle(baseStyle.merge(SpanStyle(color = markerTint))) { append("**") }
                i = close + 2
            } else {
                val close = findSingleAsterisk(segment, italicOpen + 1)
                if (close < 0 || close == italicOpen + 1) {
                    withStyle(baseStyle) { append(segment.substring(i, italicOpen + 1)) }
                    i = italicOpen + 1
                    continue
                }
                if (italicOpen > i) {
                    withStyle(baseStyle) { append(segment.substring(i, italicOpen)) }
                }
                withStyle(baseStyle.merge(SpanStyle(color = markerTint))) { append("*") }
                withStyle(baseStyle.merge(SpanStyle(fontStyle = FontStyle.Italic))) {
                    append(segment.substring(italicOpen + 1, close))
                }
                withStyle(baseStyle.merge(SpanStyle(color = markerTint))) { append("*") }
                i = close + 1
            }
        }
    }
}

private fun findSingleAsterisk(text: String, fromIndex: Int): Int {
    var i = fromIndex.coerceAtLeast(0)
    while (i < text.length) {
        if (text[i] == '*') {
            val prevIsStar = i > 0 && text[i - 1] == '*'
            val nextIsStar = i + 1 < text.length && text[i + 1] == '*'
            if (!prevIsStar && !nextIsStar) return i
        }
        i++
    }
    return -1
}

@Composable
fun NoteReadingTextBlockView(
    text: String,
    fontSizeSp: Float,
    modifier: Modifier = Modifier
) {
    if (text.isBlank()) return
    val textColor = MaterialTheme.colorScheme.onBackground
    val headingColor = DeepTeal
    val lineHeightSp = (fontSizeSp * 1.55f).sp

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val lines = remember(text) { text.lines() }
        lines.forEach { rawLine ->
            when {
                rawLine.isBlank() -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                rawLine.startsWith("# ") -> {
                    val headingText = remember(rawLine) { buildCleanBoldAnnotated(rawLine.removePrefix("# ")) }
                    Text(
                        text = headingText,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = (fontSizeSp + 5f).sp,
                            lineHeight = ((fontSizeSp + 5f) * 1.35f).sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = headingColor,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }
                rawLine.startsWith("- ") || rawLine.startsWith("• ") -> {
                    val itemContent = if (rawLine.startsWith("- ")) rawLine.removePrefix("- ") else rawLine.removePrefix("• ")
                    val styled = remember(itemContent) { buildCleanBoldAnnotated(itemContent) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = TextStyle(
                                fontSize = fontSizeSp.sp,
                                lineHeight = lineHeightSp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = DeepTeal,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Text(
                            text = styled,
                            style = TextStyle(
                                fontSize = fontSizeSp.sp,
                                lineHeight = lineHeightSp
                            ),
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    val styled = remember(rawLine) { buildCleanBoldAnnotated(rawLine) }
                    Text(
                        text = styled,
                        style = TextStyle(
                            fontSize = fontSizeSp.sp,
                            lineHeight = lineHeightSp
                        ),
                        color = textColor
                    )
                }
            }
        }
    }
}

private fun buildCleanBoldAnnotated(raw: String): AnnotatedString {
    return buildAnnotatedString {
        appendCleanFormatted(raw, SpanStyle())
    }
}

private fun AnnotatedString.Builder.appendCleanFormatted(raw: String, baseStyle: SpanStyle) {
    var i = 0
    while (i < raw.length) {
        val boldOpen = raw.indexOf("**", i)
        val italicOpen = findSingleAsterisk(raw, i)
        val nextBold = if (boldOpen >= 0) boldOpen else Int.MAX_VALUE
        val nextItalic = if (italicOpen >= 0) italicOpen else Int.MAX_VALUE

        if (nextBold == Int.MAX_VALUE && nextItalic == Int.MAX_VALUE) {
            withStyle(baseStyle) { append(raw.substring(i)) }
            break
        }

        if (nextBold <= nextItalic) {
            val close = raw.indexOf("**", boldOpen + 2)
            if (close < 0) {
                withStyle(baseStyle) { append(raw.substring(i)) }
                break
            }
            if (boldOpen > i) {
                withStyle(baseStyle) { append(raw.substring(i, boldOpen)) }
            }
            appendCleanFormatted(
                raw = raw.substring(boldOpen + 2, close),
                baseStyle = baseStyle.merge(SpanStyle(fontWeight = FontWeight.Bold))
            )
            i = close + 2
        } else {
            val close = findSingleAsterisk(raw, italicOpen + 1)
            if (close < 0 || close == italicOpen + 1) {
                withStyle(baseStyle) { append(raw.substring(i, italicOpen + 1)) }
                i = italicOpen + 1
                continue
            }
            if (italicOpen > i) {
                withStyle(baseStyle) { append(raw.substring(i, italicOpen)) }
            }
            withStyle(baseStyle.merge(SpanStyle(fontStyle = FontStyle.Italic))) {
                append(raw.substring(italicOpen + 1, close))
            }
            i = close + 1
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteEditableTextBlockCard(
    blockId: String,
    value: TextFieldValue,
    fontSizeSp: Float,
    isFocused: Boolean,
    showRemoveButton: Boolean,
    onFocusChanged: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val textColor = MaterialTheme.colorScheme.onBackground
    val markerTint = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val visualTransformation = remember(fontSizeSp, markerTint) {
        NoteMarkdownVisualTransformation(
            baseFontSizeSp = fontSizeSp,
            headingColor = DeepTeal,
            markerTint = markerTint
        )
    }

    LaunchedEffect(value.selection, isFocused) {
        if (isFocused) {
            val layout = textLayoutResult ?: return@LaunchedEffect
            val cursorOffset = value.selection.end.coerceIn(0, layout.layoutInput.text.length)
            runCatching {
                val rect = layout.getCursorRect(cursorOffset)
                val paddedRect = rect.copy(
                    top = (rect.top - 24f).coerceAtLeast(0f),
                    bottom = rect.bottom + 84f
                )
                bringIntoViewRequester.bringIntoView(paddedRect)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
    ) {
        if (isFocused && (onMoveUp != null || onMoveDown != null || showRemoveButton)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onMoveUp != null) {
                    IconButton(
                        onClick = onMoveUp,
                        modifier = Modifier.testTag("block_move_up_$blockId")
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move block up", modifier = Modifier.size(18.dp))
                    }
                }
                if (onMoveDown != null) {
                    IconButton(
                        onClick = onMoveDown,
                        modifier = Modifier.testTag("block_move_down_$blockId")
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move block down", modifier = Modifier.size(18.dp))
                    }
                }
                if (showRemoveButton) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.testTag("block_remove_$blockId")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove text block", tint = DangerRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            if (value.text.isEmpty()) {
                Text(
                    text = "Start writing... (use the toolbar below for bold, headings, lists, drawings, or pictures)",
                    style = TextStyle(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.55f).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    onValueChange(next)
                    val layout = textLayoutResult
                    if (layout != null && next.selection.end <= layout.layoutInput.text.length) {
                        scope.launch {
                            runCatching {
                                val rect = layout.getCursorRect(next.selection.end)
                                bringIntoViewRequester.bringIntoView(rect.copy(bottom = rect.bottom + 84f))
                            }
                        }
                    }
                },
                textStyle = TextStyle(
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.55f).sp,
                    color = textColor
                ),
                cursorBrush = SolidColor(DeepTeal),
                visualTransformation = visualTransformation,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                onTextLayout = { textLayoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (state.isFocused) onFocusChanged()
                    }
                    .testTag("note_text_block_$blockId")
            )
        }
    }
}

@Composable
fun NoteDrawingBlockCard(
    block: NoteBlock.Drawing,
    isEditing: Boolean,
    activeTool: DrawingToolType,
    activeColorArgb: Long,
    activePenSize: NotePenSize,
    stylusDetected: Boolean,
    touchScrollMode: Boolean,
    viewportTopWindowY: Float,
    viewportBottomWindowY: Float,
    onToolSelected: (DrawingToolType) -> Unit,
    onColorSelected: (Long) -> Unit,
    onPenSizeSelected: (NotePenSize) -> Unit,
    onStylusDetected: () -> Unit,
    onToggleTouchScrollMode: () -> Unit,
    onStrokesChanged: (List<VectorStroke>) -> Unit,
    onExpandHeight: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val canvasBackground = if (isDark) Color(0xFF151E29) else Color(0xFFFCFDFD)
    val guideColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    var canvasBoundsTopY by remember { mutableFloatStateOf(0f) }
    var canvasBoundsHeightPx by remember { mutableFloatStateOf(0f) }
    var canvasBoundsWidthPx by remember { mutableFloatStateOf(0f) }

    // Live stroke preview while dragging before commit
    var activeStroke by remember(block.id) { mutableStateOf<VectorStroke?>(null) }

    val updatedBlock by rememberUpdatedState(block)
    val updatedTool by rememberUpdatedState(activeTool)
    val updatedColor by rememberUpdatedState(activeColorArgb)
    val updatedPenSize by rememberUpdatedState(activePenSize)
    val updatedStylusDetected by rememberUpdatedState(stylusDetected)
    val updatedTouchScroll by rememberUpdatedState(touchScrollMode)

    // Visible range inside this canvas in DP for fast viewport culling
    val visibleMinYDp: Float
    val visibleMaxYDp: Float
    if (canvasBoundsHeightPx > 1f && viewportBottomWindowY > viewportTopWindowY) {
        val visTopPx = (viewportTopWindowY - canvasBoundsTopY).coerceIn(0f, canvasBoundsHeightPx)
        val visBotPx = (viewportBottomWindowY - canvasBoundsTopY).coerceIn(0f, canvasBoundsHeightPx)
        visibleMinYDp = with(density) { visTopPx.toDp().value }
        visibleMaxYDp = with(density) { visBotPx.toDp().value }
    } else {
        visibleMinYDp = 0f
        visibleMaxYDp = block.heightDp
    }

    val visibleStrokes = remember(block.strokes, visibleMinYDp, visibleMaxYDp) {
        visibleStrokesInRange(block.strokes, visibleMinYDp, visibleMaxYDp, marginDp = 36f)
    }

    if (!isEditing) {
        if (block.strokes.isEmpty()) return
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("note_drawing_read_${block.id}"),
            shape = RoundedCornerShape(16.dp),
            color = canvasBackground,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            DrawingCanvasSurface(
                heightDp = block.heightDp,
                visibleStrokes = visibleStrokes,
                activeStroke = null,
                isDarkSurface = isDark,
                guideColor = guideColor,
                onBoundsUpdated = { top, w, h ->
                    canvasBoundsTopY = top
                    canvasBoundsWidthPx = w
                    canvasBoundsHeightPx = h
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("note_drawing_edit_${block.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DeepTeal.copy(alpha = 0.35f)),
        shadowElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact drawing block header + tool controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = activeTool == DrawingToolType.PEN,
                            onClick = { onToolSelected(DrawingToolType.PEN) },
                            label = { Text("Pen") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TealContainer, selectedLabelColor = DeepTeal),
                            modifier = Modifier.testTag("draw_tool_pen_${block.id}")
                        )
                        FilterChip(
                            selected = activeTool == DrawingToolType.HIGHLIGHTER,
                            onClick = { onToolSelected(DrawingToolType.HIGHLIGHTER) },
                            label = { Text("Highlighter") },
                            leadingIcon = { Icon(Icons.Default.BorderColor, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TealContainer, selectedLabelColor = DeepTeal),
                            modifier = Modifier.testTag("draw_tool_highlighter_${block.id}")
                        )
                        FilterChip(
                            selected = activeTool == DrawingToolType.ERASER,
                            onClick = { onToolSelected(DrawingToolType.ERASER) },
                            label = { Text("Eraser") },
                            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = TealContainer, selectedLabelColor = DeepTeal),
                            modifier = Modifier.testTag("draw_tool_eraser_${block.id}")
                        )

                        if (stylusDetected) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = TealContainer
                            ) {
                                Text(
                                    text = "Stylus draws • Finger scrolls",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepTeal,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            FilterChip(
                                selected = touchScrollMode,
                                onClick = onToggleTouchScrollMode,
                                label = { Text("Scroll") },
                                leadingIcon = { Icon(Icons.Default.OpenWith, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealContainer,
                                    selectedLabelColor = DeepTeal
                                ),
                                modifier = Modifier.testTag("draw_scroll_toggle_${block.id}")
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onMoveUp != null) {
                            IconButton(onClick = onMoveUp) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move drawing up", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (onMoveDown != null) {
                            IconButton(onClick = onMoveDown) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move drawing down", modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.testTag("remove_drawing_${block.id}")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove drawing block", tint = DangerRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // 3 pen sizes + 6 colors row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeTool != DrawingToolType.ERASER) {
                        NotePenSize.entries.forEach { sizeOption ->
                            FilterChip(
                                selected = activePenSize == sizeOption,
                                onClick = { onPenSizeSelected(sizeOption) },
                                label = { Text(sizeOption.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = TealContainer,
                                    selectedLabelColor = DeepTeal
                                ),
                                modifier = Modifier.testTag("draw_size_${sizeOption.name}_${block.id}")
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        NoteDrawingColorPalette.forEachIndexed { idx, colorLong ->
                            val selected = activeColorArgb == colorLong
                            val displayColor = if (idx == 0 && isDark) Color(0xFFF1F5F9) else Color(colorLong)
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { onColorSelected(colorLong) }
                                    .testTag("draw_color_${idx}_${block.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(if (selected) 28.dp else 22.dp)
                                        .clip(CircleShape)
                                        .background(displayColor)
                                        .border(
                                            width = if (selected) 3.dp else 1.5.dp,
                                            color = if (selected) DeepTeal else MaterialTheme.colorScheme.outlineVariant,
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Drag over any stroke to erase",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)
                        )
                    }
                }
            }

            // Drawing Canvas area (only intercept non-scroll gestures)
            val canvasModifier = Modifier
                .fillMaxWidth()
                .background(canvasBackground)
                .pointerInput(block.id, isEditing) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val firstChange = event.changes.firstOrNull() ?: continue
                            val pointerType = firstChange.type
                            val isStylusOrEraser =
                                pointerType == PointerType.Stylus || pointerType == PointerType.Eraser
                            if (isStylusOrEraser && !updatedStylusDetected) {
                                onStylusDetected()
                            }
                            // Decide whether canvas owns this gesture:
                            // - If stylus detected: ONLY Stylus / Stylus-Eraser draws; Touch scrolls page naturally
                            // - If no stylus detected: Finger draws UNLESS Scroll toggle is enabled
                            val shouldHandle = if (updatedStylusDetected || isStylusOrEraser) {
                                isStylusOrEraser
                            } else {
                                !updatedTouchScroll
                            }
                            if (!shouldHandle) continue

                            val effectiveTool = if (pointerType == PointerType.Eraser) {
                                DrawingToolType.ERASER
                            } else {
                                updatedTool
                            }
                            val widthPx = canvasBoundsWidthPx.coerceAtLeast(size.width.toFloat()).coerceAtLeast(1f)
                            val widthDp = widthPx / density.density
                            val maxHeightDp = updatedBlock.heightDp

                            fun toStrokePoint(pos: Offset): StrokePoint {
                                val xFrac = (pos.x / widthPx).coerceIn(0f, 1f)
                                val yDp = (pos.y / density.density).coerceIn(0f, maxHeightDp)
                                return StrokePoint(xFraction = xFrac, yDp = yDp)
                            }

                            var draggingId = firstChange.id
                            if (firstChange.pressed) {
                                firstChange.consume()
                                val initialPt = toStrokePoint(firstChange.position)
                                if (effectiveTool == DrawingToolType.ERASER) {
                                    val erased = eraseStrokesNearPoint(
                                        strokes = updatedBlock.strokes,
                                        eraserXFraction = initialPt.xFraction,
                                        eraserYDp = initialPt.yDp,
                                        canvasWidthDp = widthDp
                                    )
                                    if (erased !== updatedBlock.strokes) {
                                        onStrokesChanged(erased)
                                    }
                                } else {
                                    val strokeWidthDp = if (effectiveTool == DrawingToolType.HIGHLIGHTER) {
                                        updatedPenSize.widthDp * 3.4f
                                    } else {
                                        updatedPenSize.widthDp
                                    }
                                    val points = mutableListOf(initialPt)
                                    activeStroke = VectorStroke.create(
                                        toolType = effectiveTool,
                                        colorArgb = updatedColor,
                                        strokeWidthDp = strokeWidthDp,
                                        points = points.toList()
                                    )

                                    while (true) {
                                        val nextEvent = awaitPointerEvent()
                                        val change = nextEvent.changes.firstOrNull { it.id == draggingId }
                                            ?: nextEvent.changes.firstOrNull()
                                            ?: break
                                        draggingId = change.id
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()
                                        val nextPt = toStrokePoint(change.position)
                                        val prevPt = points.last()
                                        val dxPx = (nextPt.xFraction - prevPt.xFraction) * widthPx
                                        val dyPx = (nextPt.yDp - prevPt.yDp) * density.density
                                        if ((dxPx * dxPx + dyPx * dyPx) >= 4f) {
                                            points.add(nextPt)
                                            activeStroke = activeStroke?.let { cur ->
                                                VectorStroke.create(
                                                    id = cur.id,
                                                    toolType = cur.toolType,
                                                    colorArgb = cur.colorArgb,
                                                    strokeWidthDp = cur.strokeWidthDp,
                                                    points = points.toList()
                                                )
                                            }
                                        }
                                    }
                                    val completed = activeStroke
                                    activeStroke = null
                                    if (completed != null) {
                                        onStrokesChanged(updatedBlock.strokes + completed)
                                    }
                                }

                                if (effectiveTool == DrawingToolType.ERASER) {
                                    while (true) {
                                        val nextEvent = awaitPointerEvent()
                                        val change = nextEvent.changes.firstOrNull { it.id == draggingId }
                                            ?: nextEvent.changes.firstOrNull()
                                            ?: break
                                        draggingId = change.id
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()
                                        val nextPt = toStrokePoint(change.position)
                                        val erased = eraseStrokesNearPoint(
                                            strokes = updatedBlock.strokes,
                                            eraserXFraction = nextPt.xFraction,
                                            eraserYDp = nextPt.yDp,
                                            canvasWidthDp = widthDp
                                        )
                                        if (erased !== updatedBlock.strokes) {
                                            onStrokesChanged(erased)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            DrawingCanvasSurface(
                heightDp = block.heightDp,
                visibleStrokes = visibleStrokes,
                activeStroke = activeStroke,
                isDarkSurface = isDark,
                guideColor = guideColor,
                onBoundsUpdated = { top, w, h ->
                    canvasBoundsTopY = top
                    canvasBoundsWidthPx = w
                    canvasBoundsHeightPx = h
                },
                modifier = canvasModifier
            )

            // Bottom bar with stroke count & "Add more space"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (block.strokes.isEmpty()) "Draw here" else "${block.strokes.size} strokes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (block.heightDp < NoteBlock.MAX_DRAWING_HEIGHT_DP) {
                    OutlinedButton(
                        onClick = onExpandHeight,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("add_more_space_${block.id}")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add more space")
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawingCanvasSurface(
    heightDp: Float,
    visibleStrokes: List<VectorStroke>,
    activeStroke: VectorStroke?,
    isDarkSurface: Boolean,
    guideColor: Color,
    onBoundsUpdated: (topY: Float, widthPx: Float, heightPx: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultPaletteInk = NoteDrawingColorPalette.first()
    Canvas(
        modifier = modifier
            .height(heightDp.dp)
            .clipToBounds()
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInRoot()
                onBoundsUpdated(bounds.top, bounds.width, bounds.height)
            }
    ) {
        // Subtle ruled background guidelines
        val lineStepPx = 32.dp.toPx()
        var y = lineStepPx
        while (y < size.height) {
            drawLine(
                color = guideColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx()
            )
            y += lineStepPx
        }

        val allToRender = if (activeStroke != null) visibleStrokes + activeStroke else visibleStrokes
        allToRender.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val resolvedColor = if (isDarkSurface && stroke.colorArgb == defaultPaletteInk) {
                Color(0xFFF1F5F9)
            } else {
                Color(stroke.colorArgb)
            }
            val finalColor = if (stroke.toolType == DrawingToolType.HIGHLIGHTER) {
                resolvedColor.copy(alpha = 0.34f)
            } else {
                resolvedColor
            }
            val strokePx = stroke.strokeWidthDp.dp.toPx()

            if (stroke.points.size == 1) {
                val pt = stroke.points[0]
                drawCircle(
                    color = finalColor,
                    radius = strokePx * 0.5f,
                    center = Offset(pt.xFraction * size.width, pt.yDp.dp.toPx())
                )
            } else {
                val path = Path()
                stroke.points.forEachIndexed { idx, pt ->
                    val px = pt.xFraction * size.width
                    val py = pt.yDp.dp.toPx()
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(
                    path = path,
                    color = finalColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

@Composable
fun NotePictureBlockCard(
    block: NoteBlock.Picture,
    isEditing: Boolean,
    isSelected: Boolean = false,
    onSelect: () -> Unit = {},
    onResizeCommitted: (Float) -> Unit = {},
    onTapZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bitmap by remember(block.relativePath) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(block.relativePath) { mutableStateOf(false) }

    // Two-step progressive decode: fast low-memory preview first, then display-sized bitmap (<= 1600px)
    LaunchedEffect(block.relativePath) {
        loadFailed = false
        val preview = withContext(Dispatchers.IO) {
            NotePictureStorage.decodeSampledBitmap(context, block.relativePath, maxWidthPx = 480)
        }
        if (preview != null) {
            bitmap = preview
            val full = withContext(Dispatchers.IO) {
                NotePictureStorage.decodeSampledBitmap(context, block.relativePath, maxWidthPx = 1600)
            }
            if (full != null) {
                bitmap = full
            }
        } else {
            val direct = withContext(Dispatchers.IO) {
                NotePictureStorage.decodeSampledBitmap(context, block.relativePath, maxWidthPx = 1600)
            }
            bitmap = direct
            loadFailed = direct == null
        }
    }

    val aspectRatio = remember(block.widthPx, block.heightPx, bitmap) {
        val w = bitmap?.width ?: block.widthPx
        val h = bitmap?.height ?: block.heightPx
        if (w > 0 && h > 0) (w.toFloat() / h.toFloat()).coerceIn(0.35f, 3.2f) else 1.4f
    }

    val committedFraction = block.widthFraction.coerceIn(
        NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
        NoteBlock.MAX_PICTURE_WIDTH_FRACTION
    )
    var liveFraction by remember(block.id, committedFraction) { mutableFloatStateOf(committedFraction) }
    var isDraggingHandle by remember(block.id) { mutableStateOf(false) }
    val displayFraction = if (isDraggingHandle) liveFraction else committedFraction
    val sizePercentLabel = "${(displayFraction * 100f).roundToInt()}%"

    val updatedOnResizeCommitted by rememberUpdatedState(onResizeCommitted)
    val density = LocalDensity.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("note_picture_block_${block.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val pictureWidthDp = (maxWidth * displayFraction).coerceAtLeast(96.dp)
            val handleTouchPx = with(density) { 48.dp.toPx() }
            val handleOffsetPx = (handleTouchPx / 2f).roundToInt()

            Box(
                modifier = Modifier
                    .width(pictureWidthDp)
                    .padding(vertical = if (isEditing && isSelected) 8.dp else 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (isEditing && isSelected) 12.dp else 14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = androidx.compose.material3.ripple(),
                            onClick = {
                                if (isEditing) {
                                    onSelect()
                                } else {
                                    onTapZoom()
                                }
                            }
                        )
                        .testTag("note_picture_surface_${block.id}"),
                    shape = RoundedCornerShape(if (isEditing && isSelected) 12.dp else 14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = if (isEditing && isSelected) {
                        BorderStroke(2.dp, DeepTeal)
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    shadowElevation = if (isEditing && isSelected) 3.dp else 1.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspectRatio)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = bitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = block.caption.ifBlank { "Note picture" },
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (loadFailed) "Picture file unavailable" else "Loading picture...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        // Live size badge while selected (e.g. "70%")
                        if (isEditing && isSelected) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = sizePercentLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .testTag("picture_size_badge_${block.id}")
                                )
                            }
                        } else if (!isEditing) {
                            // Subtle zoom affordance badge in reading view
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = "Tap to zoom",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .padding(5.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Four round corner resize handles when selected in edit mode
                if (isEditing && isSelected) {
                    val corners = listOf(
                        Triple(Alignment.TopStart, -1f, "top_start"),
                        Triple(Alignment.TopEnd, 1f, "top_end"),
                        Triple(Alignment.BottomStart, -1f, "bottom_start"),
                        Triple(Alignment.BottomEnd, 1f, "bottom_end")
                    )
                    corners.forEach { (alignment, xSign, key) ->
                        val offsetX = if (xSign < 0f) -handleOffsetPx else handleOffsetPx
                        val offsetY = if (alignment == Alignment.TopStart || alignment == Alignment.TopEnd) {
                            -handleOffsetPx
                        } else {
                            handleOffsetPx
                        }
                        Box(
                            modifier = Modifier
                                .align(alignment)
                                .offset { IntOffset(offsetX, offsetY) }
                                .size(48.dp)
                                .pointerInput(block.id, containerWidthPx, key) {
                                    detectDragGestures(
                                        onDragStart = {
                                            isDraggingHandle = true
                                            liveFraction = committedFraction
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            // Because the picture is centered, dragging one corner by dx changes total width by 2 * dx
                                            val widthDeltaFraction = (dragAmount.x * xSign * 2f) / containerWidthPx
                                            liveFraction = (liveFraction + widthDeltaFraction).coerceIn(
                                                NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
                                                NoteBlock.MAX_PICTURE_WIDTH_FRACTION
                                            )
                                        },
                                        onDragEnd = {
                                            val finalFrac = liveFraction.coerceIn(
                                                NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
                                                NoteBlock.MAX_PICTURE_WIDTH_FRACTION
                                            )
                                            isDraggingHandle = false
                                            updatedOnResizeCommitted(finalFrac)
                                        },
                                        onDragCancel = {
                                            isDraggingHandle = false
                                            liveFraction = committedFraction
                                        }
                                    )
                                }
                                .testTag("picture_handle_${key}_${block.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .border(2.5.dp, DeepTeal, CircleShape)
                            )
                        }
                    }
                }
            }
        }

        if (block.caption.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = block.caption,
                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 12.dp)
                    .testTag("picture_caption_${block.id}")
            )
        }
    }
}

@Composable
fun NotePictureFullscreenViewerDialog(
    relativePath: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var bitmap by remember(relativePath) { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(relativePath) {
        bitmap = withContext(Dispatchers.IO) {
            NotePictureStorage.decodeSampledBitmap(context, relativePath, maxWidthPx = 2000)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(relativePath) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        if (nextScale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
                .pointerInput("drag_fallback") {
                    detectDragGestures { _, _ -> }
                }
                .testTag("note_picture_zoom_viewer"),
            contentAlignment = Alignment.Center
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Zoomed note picture",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offsetX
                            translationY = offsetY
                        }
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(56.dp)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .testTag("close_zoom_viewer_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close zoom viewer",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

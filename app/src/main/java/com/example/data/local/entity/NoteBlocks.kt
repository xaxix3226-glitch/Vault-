package com.example.data.local.entity

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class DrawingToolType {
    PEN,
    HIGHLIGHTER,
    ERASER
}

enum class NotePenSize(val label: String, val widthDp: Float) {
    FINE("Fine", 2.2f),
    MEDIUM("Medium", 4.8f),
    THICK("Thick", 8.5f)
}

/**
 * Six curated ink colors for written-note drawings.
 * Index 0 is adaptive ink charcoal (auto-renders light on dark canvas).
 */
val NoteDrawingColorPalette: List<Long> = listOf(
    0xFF1E293B, // Charcoal Ink
    0xFF0F766E, // Deep Teal
    0xFF2563EB, // Royal Blue
    0xFFB91C1C, // Crimson Red
    0xFFD97706, // Warm Amber
    0xFF15803D  // Forest Green
)

data class StrokePoint(
    val xFraction: Float,
    val yDp: Float
)

data class VectorStroke(
    val id: String = UUID.randomUUID().toString(),
    val toolType: DrawingToolType = DrawingToolType.PEN,
    val colorArgb: Long = NoteDrawingColorPalette.first(),
    val strokeWidthDp: Float = NotePenSize.MEDIUM.widthDp,
    val points: List<StrokePoint> = emptyList(),
    val minYDp: Float = points.minOfOrNull { it.yDp } ?: 0f,
    val maxYDp: Float = points.maxOfOrNull { it.yDp } ?: 0f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("tool", toolType.name)
        put("color", colorArgb)
        put("width", strokeWidthDp.toDouble())
        put("minY", minYDp.toDouble())
        put("maxY", maxYDp.toDouble())
        val pts = JSONArray()
        points.forEach { pt ->
            pts.put(
                JSONArray().apply {
                    put((pt.xFraction * 10000f).toInt() / 10000.0)
                    put((pt.yDp * 100f).toInt() / 100.0)
                }
            )
        }
        put("pts", pts)
    }

    companion object {
        fun create(
            id: String = UUID.randomUUID().toString(),
            toolType: DrawingToolType,
            colorArgb: Long,
            strokeWidthDp: Float,
            points: List<StrokePoint>
        ): VectorStroke {
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in points) {
                if (pt.yDp < minY) minY = pt.yDp
                if (pt.yDp > maxY) maxY = pt.yDp
            }
            if (!minY.isFinite()) {
                minY = 0f
                maxY = 0f
            }
            return VectorStroke(
                id = id,
                toolType = toolType,
                colorArgb = colorArgb,
                strokeWidthDp = strokeWidthDp,
                points = points,
                minYDp = minY,
                maxYDp = maxY
            )
        }

        fun fromJson(obj: JSONObject): VectorStroke? {
            val ptsArray = obj.optJSONArray("pts") ?: return null
            val points = ArrayList<StrokePoint>(ptsArray.length())
            for (i in 0 until ptsArray.length()) {
                val pair = ptsArray.optJSONArray(i) ?: continue
                if (pair.length() < 2) continue
                val x = pair.optDouble(0, 0.0).toFloat().coerceIn(0f, 1f)
                val y = pair.optDouble(1, 0.0).toFloat().coerceAtLeast(0f)
                points.add(StrokePoint(xFraction = x, yDp = y))
            }
            if (points.isEmpty()) return null
            val tool = runCatching {
                DrawingToolType.valueOf(obj.optString("tool", DrawingToolType.PEN.name))
            }.getOrDefault(DrawingToolType.PEN)
            val color = obj.optLong("color", NoteDrawingColorPalette.first())
            val width = obj.optDouble("width", NotePenSize.MEDIUM.widthDp.toDouble()).toFloat()
                .coerceIn(1f, 40f)
            return create(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                toolType = tool,
                colorArgb = color,
                strokeWidthDp = width,
                points = points
            )
        }
    }
}

sealed interface NoteBlock {
    val id: String

    data class Text(
        override val id: String = UUID.randomUUID().toString(),
        val text: String = ""
    ) : NoteBlock

    data class Drawing(
        override val id: String = UUID.randomUUID().toString(),
        val heightDp: Float = DEFAULT_DRAWING_HEIGHT_DP,
        val strokes: List<VectorStroke> = emptyList()
    ) : NoteBlock

    data class Picture(
        override val id: String = UUID.randomUUID().toString(),
        val relativePath: String,
        val widthPx: Int = 0,
        val heightPx: Int = 0,
        val caption: String = "",
        val widthFraction: Float = DEFAULT_PICTURE_WIDTH_FRACTION
    ) : NoteBlock

    companion object {
        const val DEFAULT_DRAWING_HEIGHT_DP = 400f
        const val EXPAND_STEP_DP = 240f
        const val MAX_DRAWING_HEIGHT_DP = 2400f

        const val MIN_PICTURE_WIDTH_FRACTION = 0.25f
        const val MAX_PICTURE_WIDTH_FRACTION = 1.0f
        const val DEFAULT_PICTURE_WIDTH_FRACTION = 1.0f
        const val PICTURE_SIZE_S = 0.4f
        const val PICTURE_SIZE_M = 0.6f
        const val PICTURE_SIZE_L = 0.8f
        const val PICTURE_SIZE_FULL = 1.0f
    }
}

object NoteBlockCodec {

    fun toJsonString(blocks: List<NoteBlock>): String {
        val arr = JSONArray()
        blocks.forEach { block ->
            val obj = JSONObject()
            obj.put("id", block.id)
            when (block) {
                is NoteBlock.Text -> {
                    obj.put("type", "text")
                    obj.put("text", block.text)
                }
                is NoteBlock.Drawing -> {
                    obj.put("type", "drawing")
                    obj.put("heightDp", block.heightDp.toDouble())
                    val strokesArr = JSONArray()
                    block.strokes.forEach { strokesArr.put(it.toJson()) }
                    obj.put("strokes", strokesArr)
                }
                is NoteBlock.Picture -> {
                    obj.put("type", "picture")
                    obj.put("relativePath", block.relativePath)
                    obj.put("widthPx", block.widthPx)
                    obj.put("heightPx", block.heightPx)
                    obj.put(
                        "widthFraction",
                        block.widthFraction.coerceIn(
                            NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
                            NoteBlock.MAX_PICTURE_WIDTH_FRACTION
                        ).toDouble()
                    )
                    if (block.caption.isNotBlank()) obj.put("caption", block.caption)
                }
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun fromJsonString(jsonStr: String?, fallbackBody: String = ""): List<NoteBlock> {
        if (!jsonStr.isNullOrBlank() && jsonStr.trim() != "[]") {
            val parsed = runCatching {
                val arr = JSONArray(jsonStr)
                val result = ArrayList<NoteBlock>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    when (obj.optString("type")) {
                        "text" -> result.add(
                            NoteBlock.Text(
                                id = id,
                                text = obj.optString("text", "")
                            )
                        )
                        "drawing" -> {
                            val height = obj.optDouble(
                                "heightDp",
                                NoteBlock.DEFAULT_DRAWING_HEIGHT_DP.toDouble()
                            ).toFloat().coerceIn(200f, NoteBlock.MAX_DRAWING_HEIGHT_DP)
                            val strokesArr = obj.optJSONArray("strokes")
                            val strokes = ArrayList<VectorStroke>(strokesArr?.length() ?: 0)
                            if (strokesArr != null) {
                                for (s in 0 until strokesArr.length()) {
                                    val sObj = strokesArr.optJSONObject(s) ?: continue
                                    VectorStroke.fromJson(sObj)?.let { strokes.add(it) }
                                }
                            }
                            result.add(
                                NoteBlock.Drawing(
                                    id = id,
                                    heightDp = height,
                                    strokes = strokes
                                )
                            )
                        }
                        "picture" -> {
                            val relPath = obj.optString("relativePath", "").trim()
                            if (relPath.isNotBlank()) {
                                val widthFrac = obj.optDouble(
                                    "widthFraction",
                                    NoteBlock.DEFAULT_PICTURE_WIDTH_FRACTION.toDouble()
                                ).toFloat().coerceIn(
                                    NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
                                    NoteBlock.MAX_PICTURE_WIDTH_FRACTION
                                )
                                result.add(
                                    NoteBlock.Picture(
                                        id = id,
                                        relativePath = relPath,
                                        widthPx = obj.optInt("widthPx", 0),
                                        heightPx = obj.optInt("heightPx", 0),
                                        caption = obj.optString("caption", ""),
                                        widthFraction = widthFrac
                                    )
                                )
                            }
                        }
                    }
                }
                result
            }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }

        return if (fallbackBody.isNotBlank()) {
            listOf(NoteBlock.Text(text = fallbackBody))
        } else {
            listOf(NoteBlock.Text(text = ""))
        }
    }

    /**
     * Extracts plain searchable text from all text blocks (with markdown markers stripped
     * so normal search matches words cleanly without `**`, `*`, or `# ` interference).
     */
    fun extractPlainText(blocks: List<NoteBlock>): String {
        return blocks.mapNotNull { block ->
            when (block) {
                is NoteBlock.Text -> {
                    val cleaned = stripInlineFormatting(block.text).trim()
                    cleaned.takeIf { it.isNotEmpty() }
                }
                is NoteBlock.Picture -> block.caption.trim().takeIf { it.isNotEmpty() }
                is NoteBlock.Drawing -> null
            }
        }.joinToString("\n\n").trim()
    }

    private val INLINE_ITALIC_REGEX = Regex("""(?<!\*)\*(?!\s)(.+?)(?<!\s)\*(?!\*)""")

    fun stripInlineFormatting(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.lines().joinToString("\n") { line ->
            val withoutHeading = if (line.startsWith("# ")) line.removePrefix("# ") else line
            val withoutBold = withoutHeading.replace("**", "")
            withoutBold.replace(INLINE_ITALIC_REGEX) { it.groupValues[1] }
        }
    }

    fun extractPictureRelativePaths(blocksJson: String?): List<String> {
        if (blocksJson.isNullOrBlank() || blocksJson.trim() == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(blocksJson)
            val paths = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("type") == "picture") {
                    val rel = obj.optString("relativePath", "").trim()
                    if (rel.isNotBlank()) paths.add(rel)
                }
            }
            paths
        }.getOrDefault(emptyList())
    }

    fun remapPicturePathsInJson(
        blocksJson: String?,
        relativePathRemap: Map<String, String>
    ): String {
        if (blocksJson.isNullOrBlank() || relativePathRemap.isEmpty()) return blocksJson.orEmpty()
        return runCatching {
            val arr = JSONArray(blocksJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("type") == "picture") {
                    val oldRel = obj.optString("relativePath", "").trim()
                    val fileName = oldRel.substringAfterLast('/')
                    val mapped = relativePathRemap[oldRel] ?: relativePathRemap[fileName]
                    if (!mapped.isNullOrBlank()) {
                        obj.put("relativePath", mapped)
                    }
                }
            }
            arr.toString()
        }.getOrDefault(blocksJson)
    }

    fun hasContent(title: String, blocks: List<NoteBlock>, attachments: List<NoteAttachment>): Boolean {
        if (title.isNotBlank() || attachments.isNotEmpty()) return true
        return blocks.any { block ->
            when (block) {
                is NoteBlock.Text -> block.text.isNotBlank()
                is NoteBlock.Drawing -> block.strokes.isNotEmpty()
                is NoteBlock.Picture -> block.relativePath.isNotBlank()
            }
        }
    }
}

/**
 * Returns only strokes whose vertical Y bounds intersect the visible viewport range
 * `[visibleMinYDp, visibleMaxYDp]` (plus stroke width + [marginDp]), keeping rendering fast
 * even when a drawing has hundreds of strokes.
 */
fun visibleStrokesInRange(
    strokes: List<VectorStroke>,
    visibleMinYDp: Float,
    visibleMaxYDp: Float,
    marginDp: Float = 24f
): List<VectorStroke> {
    if (strokes.isEmpty()) return emptyList()
    val queryTop = visibleMinYDp - marginDp
    val queryBottom = visibleMaxYDp + marginDp
    return strokes.filter { stroke ->
        val halfW = stroke.strokeWidthDp * 0.6f
        (stroke.maxYDp + halfW) >= queryTop && (stroke.minYDp - halfW) <= queryBottom
    }
}

/**
 * Splits/erases any stroke segments within [eraserRadiusDp] of `(eraserXFraction, eraserYDp)`
 * so the drawing remains compact vector strokes and works cleanly in both light & dark themes.
 */
fun eraseStrokesNearPoint(
    strokes: List<VectorStroke>,
    eraserXFraction: Float,
    eraserYDp: Float,
    canvasWidthDp: Float,
    eraserRadiusDp: Float = 16f
): List<VectorStroke> {
    if (strokes.isEmpty() || canvasWidthDp <= 1f) return strokes
    val result = ArrayList<VectorStroke>(strokes.size)
    val ex = eraserXFraction * canvasWidthDp
    val ey = eraserYDp

    for (stroke in strokes) {
        val hitRadius = eraserRadiusDp + (stroke.strokeWidthDp * 0.45f)
        if (ey + hitRadius < stroke.minYDp || ey - hitRadius > stroke.maxYDp) {
            result.add(stroke)
            continue
        }
        val pts = stroke.points
        if (pts.isEmpty()) continue
        if (pts.size == 1) {
            val px = pts[0].xFraction * canvasWidthDp
            val py = pts[0].yDp
            if (distancePointToPoint(ex, ey, px, py) > hitRadius) {
                result.add(stroke)
            }
            continue
        }

        // Keep contiguous point runs whose segments don't touch the eraser circle
        val segments = mutableListOf<MutableList<StrokePoint>>()
        var current = mutableListOf<StrokePoint>()
        var modified = false

        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val d = distancePointToSegment(
                px = ex,
                py = ey,
                ax = a.xFraction * canvasWidthDp,
                ay = a.yDp,
                bx = b.xFraction * canvasWidthDp,
                by = b.yDp
            )
            if (d <= hitRadius) {
                modified = true
                if (current.size >= 2) {
                    segments.add(current)
                }
                current = mutableListOf()
            } else {
                if (current.isEmpty()) {
                    current.add(a)
                }
                current.add(b)
            }
        }
        if (current.size >= 2) {
            segments.add(current)
        }

        if (!modified) {
            result.add(stroke)
        } else {
            segments.forEachIndexed { idx, segPts ->
                result.add(
                    VectorStroke.create(
                        id = if (idx == 0) stroke.id else "${stroke.id}_$idx",
                        toolType = stroke.toolType,
                        colorArgb = stroke.colorArgb,
                        strokeWidthDp = stroke.strokeWidthDp,
                        points = segPts
                    )
                )
            }
        }
    }
    return result
}

private fun distancePointToPoint(ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = ax - bx
    val dy = ay - by
    return sqrt(dx * dx + dy * dy)
}

private fun distancePointToSegment(
    px: Float,
    py: Float,
    ax: Float,
    ay: Float,
    bx: Float,
    by: Float
): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 1e-6f) return distancePointToPoint(px, py, ax, ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    val projX = ax + t * dx
    val projY = ay + t * dy
    return distancePointToPoint(px, py, projX, projY)
}

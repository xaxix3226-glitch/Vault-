package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.VisibleForTesting
import com.example.data.local.dao.AiImportDao
import com.example.data.local.entity.AiCachedDocumentEntity
import com.example.data.util.CropFragment
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImageProcessingUtils
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.StringWriter
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PaperTextLine(
    val id: String,
    val page: Int,
    val lineNumber: Int,
    val text: String,
    val top: Float,
    val bottom: Float
)

data class PaperPageText(
    val pageNumber: Int,
    val usedOcr: Boolean,
    val lines: List<PaperTextLine>
)

data class ExtractedPaperDocument(
    val contentHash: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val usedOcr: Boolean,
    val pages: List<PaperPageText>,
    val lineById: Map<String, PaperTextLine>,
    val fallbackWholePagesOnly: Boolean = false
)

data class OcrRawLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

fun interface OcrPageRecognizer {
    fun recognizeLines(bitmap: Bitmap): List<OcrRawLine>
}

data class LineCutResolution(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val startPage: Int = 1,
    val endPage: Int = 1,
    val startYFraction: Float = 0f,
    val endYFraction: Float = 1f,
    val usedOcr: Boolean = false,
    val isCutUncertain: Boolean = false,
    val uncertainReason: String? = null,
    val isWholePages: Boolean = false
)

/**
 * Reads papers and memos on-device (before any Gemini request):
 * - Digital PDF pages via pdfbox-android (`TextPosition`), grouping into top-to-bottom, column-aware lines.
 * - Scanned PDF pages (< 20 chars or > 30% non-standard characters) & image files via bundled offline ML Kit OCR.
 * - Assigns 1-based line IDs `p{page}-l{line}` per page with normalized `top`/`bottom` fractions (`0f..1f`).
 * - Caches extracted lines in Room per SHA-256 content hash so unchanged files are never re-read.
 * - Resolves exact cuts (1% above start line to 1% above next line) or Whole pages (skipping last page if next line is in top 10%).
 */
object AiPdfCutLocator {

    const val MIN_DIGITAL_PDF_CHARS = 20
    const val MAX_GARBAGE_CHAR_RATIO = 0.30
    const val MAX_SPAN_PAGES = 8
    const val ONE_PERCENT_MARGIN = 0.01f
    const val OFF_MODE_TOP_CUTOFF = 0.10f
    private const val LINE_BASELINE_TOLERANCE_PT = 4.5f
    private const val MIN_SAME_PAGE_GAP = 0.012f
    const val OCR_RENDER_WIDTH_PX = 1500

    private val initialized = AtomicBoolean(false)

    private val defaultOcrRecognizer = OcrPageRecognizer { bitmap ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = Tasks.await(recognizer.process(image))
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()
            buildList {
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        val txt = line.text.trim()
                        val box = line.boundingBox ?: continue
                        if (txt.isEmpty()) continue
                        val left = (box.left / w).coerceIn(0f, 1f)
                        val top = (box.top / h).coerceIn(0f, 1f)
                        val right = (box.right / w).coerceIn(left, 1f)
                        val bottom = (box.bottom / h).coerceIn(top, 1f)
                        add(
                            OcrRawLine(
                                text = txt,
                                left = left,
                                top = top,
                                right = right,
                                bottom = bottom
                            )
                        )
                    }
                }
            }
        } finally {
            runCatching { recognizer.close() }
        }
    }

    @Volatile
    private var ocrRecognizerOverride: OcrPageRecognizer? = null

    @Volatile
    private var pdfExtractionFailureForTesting: Boolean = false

    private val _diskReadCount = AtomicInteger(0)
    private val _cacheHitCount = AtomicInteger(0)

    @VisibleForTesting
    fun setOcrRecognizerForTesting(recognizer: OcrPageRecognizer?) {
        ocrRecognizerOverride = recognizer
    }

    @VisibleForTesting
    fun setPdfBoxFailureForTesting(shouldFail: Boolean) {
        pdfExtractionFailureForTesting = shouldFail
    }

    @VisibleForTesting
    fun resetReadCounters() {
        _diskReadCount.set(0)
        _cacheHitCount.set(0)
    }

    @VisibleForTesting
    fun getDiskReadCount(): Int = _diskReadCount.get()

    @VisibleForTesting
    fun getCacheHitCount(): Int = _cacheHitCount.get()

    fun ensureInitialized(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                PDFBoxResourceLoader.init(context.applicationContext)
            }
        }
    }

    /**
     * Checks whether extracted digital PDF text on a page counts as scanned:
     * fewer than 20 characters of text OR > 30% characters are not letters, digits,
     * spaces, or common punctuation.
     */
    fun isScannedPageText(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.length < MIN_DIGITAL_PDF_CHARS) return true
        val badChars = trimmed.count { !isReadableCharacter(it) }
        val ratio = badChars.toDouble() / trimmed.length.toDouble()
        return ratio > MAX_GARBAGE_CHAR_RATIO
    }

    private fun isReadableCharacter(ch: Char): Boolean {
        if (ch.isLetterOrDigit() || ch.isWhitespace()) return true
        return ch in ".,;:?!'\"()-–—/\\[]{}%+=*×÷°^<>@#&~`|_$€£¥" ||
            ch == '\u2018' || ch == '\u2019' || ch == '\u201C' || ch == '\u201D' ||
            ch == '\u2013' || ch == '\u2014' || ch == '\u2212' || ch == '\u00D7' ||
            ch == '\u00F7' || ch == '\u00B0' || ch == '\u2022' || ch == '\u2264' ||
            ch == '\u2265' || ch == '\u2248' || ch == '\u03C0'
    }

    /**
     * Computes a deterministic SHA-256 hash over [isPdf] and the exact byte content
     * of [files] in order.
     */
    fun computeDocumentHash(files: List<File>, isPdf: Boolean): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update((if (isPdf) "PDF:" else "IMG:").toByteArray(Charsets.UTF_8))
        digest.update(files.size.toString().toByteArray(Charsets.UTF_8))
        val buffer = ByteArray(16 * 1024)
        files.forEach { file ->
            digest.update("|${file.length()}|".toByteArray(Charsets.UTF_8))
            if (file.exists() && file.isFile) {
                runCatching {
                    FileInputStream(file).use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            digest.update(buffer, 0, read)
                        }
                    }
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Loads extracted lines from Room if the SHA-256 file hash matches, otherwise reads
     * on-device (PDFBox + offline ML Kit OCR where needed) and caches the result in Room.
     */
    suspend fun readOrLoadCachedDocument(
        context: Context,
        dao: AiImportDao,
        files: List<File>,
        isPdf: Boolean
    ): ExtractedPaperDocument {
        val existingFiles = files.filter { it.exists() && it.length() > 0L }
        if (existingFiles.isEmpty()) {
            return ExtractedPaperDocument(
                contentHash = "",
                isPdf = isPdf,
                pageCount = 0,
                usedOcr = false,
                pages = emptyList(),
                lineById = emptyMap()
            )
        }

        val hash = computeDocumentHash(existingFiles, isPdf)
        val cached = dao.getCachedDocumentByHash(hash)
        if (cached != null) {
            val decoded = decodeCachedPagesJson(cached)
            if (decoded != null) {
                _cacheHitCount.incrementAndGet()
                return decoded
            }
        }

        _diskReadCount.incrementAndGet()
        val extracted = extractDocumentFromDisk(
            context = context,
            files = existingFiles,
            isPdf = isPdf,
            contentHash = hash
        )
        if (extracted.pageCount > 0 && !extracted.fallbackWholePagesOnly) {
            dao.upsertCachedDocument(
                AiCachedDocumentEntity(
                    contentHash = hash,
                    isPdf = isPdf,
                    pageCount = extracted.pageCount,
                    usedOcr = extracted.usedOcr,
                    pagesJson = encodePagesJson(extracted.pages),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return extracted
    }

    private data class DocumentExtractionResult(
        val pages: List<PaperPageText>,
        val fallbackWholePagesOnly: Boolean
    )

    /**
     * Reads a paper (PDF or ordered image files) directly on the phone without touching network.
     */
    fun extractDocumentFromDisk(
        context: Context,
        files: List<File>,
        isPdf: Boolean,
        contentHash: String = computeDocumentHash(files, isPdf)
    ): ExtractedPaperDocument {
        if (files.isEmpty()) {
            return ExtractedPaperDocument(contentHash, isPdf, 0, false, emptyList(), emptyMap())
        }
        ensureInitialized(context)

        val ocr = ocrRecognizerOverride ?: defaultOcrRecognizer
        val extraction = if (isPdf) {
            extractPdfDocumentPages(context, files.first(), ocr)
        } else {
            extractImageDocumentPages(files, ocr)
        }

        val lineMap = LinkedHashMap<String, PaperTextLine>()
        extraction.pages.forEach { page ->
            page.lines.forEach { line ->
                lineMap[line.id] = line
            }
        }

        return ExtractedPaperDocument(
            contentHash = contentHash,
            isPdf = isPdf,
            pageCount = extraction.pages.size,
            usedOcr = extraction.pages.any { it.usedOcr } || extraction.fallbackWholePagesOnly,
            pages = extraction.pages,
            lineById = lineMap,
            fallbackWholePagesOnly = extraction.fallbackWholePagesOnly
        )
    }

    private fun extractPdfDocumentPages(
        context: Context,
        pdfFile: File,
        ocr: OcrPageRecognizer
    ): DocumentExtractionResult {
        if (!pdfFile.exists() || pdfFile.length() <= 0L) {
            return DocumentExtractionResult(emptyList(), fallbackWholePagesOnly = false)
        }

        return try {
            if (pdfExtractionFailureForTesting) {
                throw IllegalStateException("PDFBox initialization failed in test.")
            }
            PDDocument.load(pdfFile).use { document ->
                val pageCount = document.numberOfPages
                if (pageCount <= 0) return@use DocumentExtractionResult(emptyList(), false)

                val digitalPages = ArrayList<Triple<Int, String, List<VisualSegment>>>(pageCount)
                for (pageNum in 1..pageCount) {
                    val pageObj = document.getPage(pageNum - 1)
                    val fallbackW = pageObj.mediaBox?.width?.takeIf { it > 0f } ?: 595f
                    val fallbackH = pageObj.mediaBox?.height?.takeIf { it > 0f } ?: 842f
                    val positions = mutableListOf<TextPosition>()
                    val writer = StringWriter()
                    val stripper = object : PDFTextStripper() {
                        init {
                            sortByPosition = true
                            startPage = pageNum
                            endPage = pageNum
                        }

                        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                            if (textPositions != null) {
                                positions.addAll(textPositions)
                            }
                            super.writeString(text, textPositions)
                        }
                    }
                    stripper.writeText(document, writer)

                    val pageW = positions.firstOrNull { it.pageWidth > 0f }?.pageWidth ?: fallbackW
                    val pageH = positions.firstOrNull { it.pageHeight > 0f }?.pageHeight ?: fallbackH
                    val segments = buildVisualLinesFromPositions(positions, pageW, pageH)
                    val joinedText = if (segments.isNotEmpty()) {
                        segments.joinToString("\n") { it.text }
                    } else {
                        writer.toString()
                    }
                    digitalPages.add(Triple(pageNum, joinedText, segments))
                }

                if (digitalPages.isEmpty()) return@use DocumentExtractionResult(emptyList(), false)

                val needsAnyOcr = digitalPages.any { (_, rawText, segments) ->
                    isScannedPageText(rawText) || segments.isEmpty()
                }

                val renderer = if (needsAnyOcr) {
                    DocumentRenderer(context).let { r ->
                        if (r.openCachedPdf(pdfFile) is DocumentLoadResult.Success) {
                            r
                        } else {
                            r.close()
                            null
                        }
                    }
                } else {
                    null
                }
                val pdfBoxRenderer by lazy { PDFRenderer(document) }
                var anyOcrFailed = false

                try {
                    val pageTexts = digitalPages.map { (pageNum, rawText, segments) ->
                        val pageScanned = isScannedPageText(rawText) || segments.isEmpty()
                        if (!pageScanned) {
                            val numbered = segments.mapIndexed { idx, seg ->
                                PaperTextLine(
                                    id = "p$pageNum-l${idx + 1}",
                                    page = pageNum,
                                    lineNumber = idx + 1,
                                    text = seg.text,
                                    top = seg.top,
                                    bottom = seg.bottom
                                )
                            }
                            PaperPageText(
                                pageNumber = pageNum,
                                usedOcr = false,
                                lines = numbered
                            )
                        } else {
                            val ocrLines = try {
                                val mediaW = document.getPage(pageNum - 1).mediaBox?.width?.takeIf { it > 0f } ?: 595f
                                val dpiFor1500Px = (OCR_RENDER_WIDTH_PX.toFloat() / mediaW * 72f).coerceIn(72f, 240f)
                                val bmp = renderer?.takeIf { pageNum - 1 < it.pageCount }
                                    ?.renderPageForOcr(pageNum - 1, OCR_RENDER_WIDTH_PX)
                                    ?: runCatching { pdfBoxRenderer.renderImageWithDPI(pageNum - 1, dpiFor1500Px) }.getOrNull()
                                if (bmp != null) {
                                    try {
                                        orderOcrLines(ocr.recognizeLines(bmp))
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                } else {
                                    anyOcrFailed = true
                                    emptyList()
                                }
                            } catch (_: Throwable) {
                                anyOcrFailed = true
                                emptyList()
                            }

                            val numbered = ocrLines.mapIndexed { idx, seg ->
                                PaperTextLine(
                                    id = "p$pageNum-l${idx + 1}",
                                    page = pageNum,
                                    lineNumber = idx + 1,
                                    text = seg.text,
                                    top = seg.top,
                                    bottom = seg.bottom
                                )
                            }
                            PaperPageText(
                                pageNumber = pageNum,
                                usedOcr = true,
                                lines = numbered
                            )
                        }
                    }
                    DocumentExtractionResult(
                        pages = pageTexts,
                        fallbackWholePagesOnly = anyOcrFailed
                    )
                } finally {
                    renderer?.close()
                }
            }
        } catch (_: Throwable) {
            // PDFBox failed to start or parse -> count pages via DocumentRenderer and fall back to whole pages + Check cut
            val fallbackRenderer = DocumentRenderer(context)
            val fallbackPageCount = try {
                if (fallbackRenderer.openCachedPdf(pdfFile) is DocumentLoadResult.Success) {
                    fallbackRenderer.pageCount
                } else 0
            } finally {
                fallbackRenderer.close()
            }
            val safeCount = fallbackPageCount.coerceAtLeast(1)
            val blankOcrPages = (1..safeCount).map { pageNum ->
                PaperPageText(pageNumber = pageNum, usedOcr = true, lines = emptyList())
            }
            DocumentExtractionResult(
                pages = blankOcrPages,
                fallbackWholePagesOnly = true
            )
        }
    }

    private fun extractImageDocumentPages(
        imageFiles: List<File>,
        ocr: OcrPageRecognizer
    ): DocumentExtractionResult {
        var anyOcrFailed = false
        val pages = imageFiles.mapIndexed { idx, file ->
            val pageNum = idx + 1
            val ocrLines = try {
                val bmp = decodeSampledBitmapForOcr(file, targetWidthPx = OCR_RENDER_WIDTH_PX)
                if (bmp != null) {
                    try {
                        orderOcrLines(ocr.recognizeLines(bmp))
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                } else {
                    anyOcrFailed = true
                    emptyList()
                }
            } catch (_: Throwable) {
                anyOcrFailed = true
                emptyList()
            }

            val numbered = ocrLines.mapIndexed { lineIdx, seg ->
                PaperTextLine(
                    id = "p$pageNum-l${lineIdx + 1}",
                    page = pageNum,
                    lineNumber = lineIdx + 1,
                    text = seg.text,
                    top = seg.top,
                    bottom = seg.bottom
                )
            }
            PaperPageText(
                pageNumber = pageNum,
                usedOcr = true,
                lines = numbered
            )
        }
        return DocumentExtractionResult(
            pages = pages,
            fallbackWholePagesOnly = anyOcrFailed
        )
    }

    private fun decodeSampledBitmapForOcr(file: File, targetWidthPx: Int): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
        var sample = 1
        while ((boundsOpts.outWidth / (sample * 2)) >= targetWidthPx) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        return if (decoded.width > targetWidthPx) {
            val scaled = ImageProcessingUtils.downscaleWidthIfLarger(decoded, targetWidthPx)
            if (scaled !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            scaled
        } else {
            decoded
        }
    }

    private data class VisualSegment(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val baselineY: Float
    )

    private fun buildVisualLinesFromPositions(
        positions: List<TextPosition>,
        pageWidth: Float,
        pageHeight: Float
    ): List<VisualSegment> {
        if (positions.isEmpty() || pageWidth <= 0f || pageHeight <= 0f) return emptyList()

        val sorted = positions
            .filter { !it.unicode.isNullOrEmpty() }
            .sortedWith(compareBy<TextPosition> { it.yDirAdj }.thenBy { it.xDirAdj })
        if (sorted.isEmpty()) return emptyList()

        // Step 1: cluster into horizontal baseline rows
        val rowClusters = mutableListOf<MutableList<TextPosition>>()
        for (pos in sorted) {
            val lastRow = rowClusters.lastOrNull()
            if (lastRow == null) {
                rowClusters.add(mutableListOf(pos))
            } else {
                val anchorY = lastRow.first().yDirAdj
                if (abs(pos.yDirAdj - anchorY) <= LINE_BASELINE_TOLERANCE_PT) {
                    lastRow.add(pos)
                } else {
                    rowClusters.add(mutableListOf(pos))
                }
            }
        }

        // Step 2: within each baseline row, split sub-segments when there is a large horizontal gutter gap
        val splitGapThreshold = max(pageWidth * 0.08f, 36f)
        val rawSegments = mutableListOf<VisualSegment>()
        for (row in rowClusters) {
            val ordered = row.sortedBy { it.xDirAdj }
            val subClusters = mutableListOf<MutableList<TextPosition>>()
            var lastEndX = 0f
            for (pos in ordered) {
                val curX = pos.xDirAdj
                val curEnd = curX + pos.widthDirAdj.coerceAtLeast(0f)
                if (subClusters.isEmpty()) {
                    subClusters.add(mutableListOf(pos))
                    lastEndX = curEnd
                } else {
                    val gap = curX - lastEndX
                    if (gap > splitGapThreshold) {
                        subClusters.add(mutableListOf(pos))
                    } else {
                        subClusters.last().add(pos)
                    }
                    lastEndX = max(lastEndX, curEnd)
                }
            }

            for (segPositions in subClusters) {
                buildSegmentFromPositions(segPositions, pageWidth, pageHeight)?.let {
                    rawSegments.add(it)
                }
            }
        }

        return arrangeSegmentsColumnAware(rawSegments)
    }

    private fun buildSegmentFromPositions(
        ordered: List<TextPosition>,
        pageWidth: Float,
        pageHeight: Float
    ): VisualSegment? {
        if (ordered.isEmpty()) return null
        val sb = StringBuilder()
        var prevEndX: Float? = null
        var minLeft = Float.MAX_VALUE
        var maxRight = 0f
        var minTop = Float.MAX_VALUE
        var maxBottom = 0f
        var maxBaseline = 0f

        for (pos in ordered) {
            val glyph = pos.unicode ?: continue
            val x = pos.xDirAdj
            val w = pos.widthDirAdj.coerceAtLeast(0f)
            val glyphH = pos.heightDir.coerceAtLeast(6f)
            val topY = (pos.yDirAdj - glyphH).coerceAtLeast(0f)

            if (x < minLeft) minLeft = x
            if (x + w > maxRight) maxRight = x + w
            if (topY < minTop) minTop = topY
            if (pos.yDirAdj > maxBottom) maxBottom = pos.yDirAdj
            if (pos.yDirAdj > maxBaseline) maxBaseline = pos.yDirAdj

            if (prevEndX != null) {
                val gap = x - prevEndX
                val spaceWidth = pos.widthOfSpace.takeIf { it > 0.5f } ?: (glyphH * 0.28f)
                if (gap > spaceWidth * 0.45f && sb.isNotEmpty() && !sb.last().isWhitespace() && !glyph.first().isWhitespace()) {
                    sb.append(' ')
                }
            }
            sb.append(glyph)
            prevEndX = max(prevEndX ?: 0f, x + w)
        }

        val text = sb.toString().trim()
        if (text.isEmpty()) return null
        val topFrac = (minTop / pageHeight).coerceIn(0f, 1f)
        val bottomFrac = (maxBottom / pageHeight).coerceIn(topFrac, 1f)
        return VisualSegment(
            text = text,
            left = (minLeft / pageWidth).coerceIn(0f, 1f),
            top = topFrac,
            right = (maxRight / pageWidth).coerceIn(0f, 1f),
            bottom = bottomFrac,
            baselineY = (maxBaseline / pageHeight).coerceIn(0f, 1f)
        )
    }

    private fun orderOcrLines(rawLines: List<OcrRawLine>): List<VisualSegment> {
        if (rawLines.isEmpty()) return emptyList()
        val segments = rawLines
            .filter { it.text.isNotBlank() }
            .map { line ->
                VisualSegment(
                    text = line.text.trim(),
                    left = line.left.coerceIn(0f, 1f),
                    top = line.top.coerceIn(0f, 1f),
                    right = line.right.coerceIn(0f, 1f),
                    bottom = line.bottom.coerceIn(line.top, 1f),
                    baselineY = line.bottom.coerceIn(0f, 1f)
                )
            }
        return arrangeSegmentsColumnAware(segments)
    }

    private fun arrangeSegmentsColumnAware(segments: List<VisualSegment>): List<VisualSegment> {
        if (segments.isEmpty()) return emptyList()

        // Detect two-column layout: look for a gutter around center (0.42..0.58) with substantive text on both sides.
        val candidateGutters = listOf(0.50f, 0.48f, 0.52f, 0.45f, 0.55f)
        var chosenGutter: Float? = null
        for (gutter in candidateGutters) {
            val leftCol = segments.filter { it.right <= gutter + 0.01f && (it.right - it.left) >= 0.12f }
            val rightCol = segments.filter { it.left >= gutter - 0.01f && (it.right - it.left) >= 0.12f && !isShortMarkToken(it.text) }
            val bridging = segments.filter { it.left < gutter - 0.04f && it.right > gutter + 0.04f }
            if (leftCol.size >= 3 && rightCol.size >= 3 && bridging.size <= 2) {
                chosenGutter = gutter
                break
            }
        }

        if (chosenGutter == null) {
            return mergeSameBaselineRowSegments(segments)
        }

        val gutter = chosenGutter
        val leftSegs = segments.filter { it.right <= gutter + 0.01f }
        val rightSegs = segments.filter { it.left >= gutter - 0.01f }
        val bridgingSegs = segments.filter { it !in leftSegs && it !in rightSegs }

        val minColTop = min(
            leftSegs.minOfOrNull { it.top } ?: 1f,
            rightSegs.minOfOrNull { it.top } ?: 1f
        )
        val topBridging = bridgingSegs.filter { it.bottom <= minColTop + 0.02f }
        val bottomBridging = bridgingSegs.filter { it !in topBridging }

        val ordered = mutableListOf<VisualSegment>()
        ordered.addAll(mergeSameBaselineRowSegments(topBridging))
        ordered.addAll(mergeSameBaselineRowSegments(leftSegs))
        ordered.addAll(mergeSameBaselineRowSegments(rightSegs))
        ordered.addAll(mergeSameBaselineRowSegments(bottomBridging))
        return ordered
    }

    private fun isShortMarkToken(text: String): Boolean {
        val t = text.trim()
        return t.matches(Regex("""^[\[(]?\d{1,3}[\])]?$"""))
    }

    private fun mergeSameBaselineRowSegments(segments: List<VisualSegment>): List<VisualSegment> {
        if (segments.isEmpty()) return emptyList()
        val sorted = segments.sortedWith(compareBy<VisualSegment> { it.top }.thenBy { it.left })
        val merged = mutableListOf<VisualSegment>()
        var rowBuffer = mutableListOf<VisualSegment>()

        fun flushRow() {
            if (rowBuffer.isEmpty()) return
            val ordered = rowBuffer.sortedBy { it.left }
            val joinedText = ordered.joinToString(" ") { it.text }.trim()
            if (joinedText.isNotEmpty()) {
                val minTop = ordered.minOf { it.top }
                val maxBottom = ordered.maxOf { it.bottom }
                merged.add(
                    VisualSegment(
                        text = joinedText,
                        left = ordered.minOf { it.left },
                        top = minTop,
                        right = ordered.maxOf { it.right },
                        bottom = maxBottom.coerceAtLeast(minTop),
                        baselineY = ordered.maxOf { it.baselineY }
                    )
                )
            }
            rowBuffer = mutableListOf()
        }

        for (seg in sorted) {
            if (rowBuffer.isEmpty()) {
                rowBuffer.add(seg)
            } else {
                val anchorTop = rowBuffer.first().top
                val anchorHeight = (rowBuffer.first().bottom - rowBuffer.first().top).coerceAtLeast(0.008f)
                val tolerance = max(0.006f, anchorHeight * 0.45f)
                if (abs(seg.top - anchorTop) <= tolerance) {
                    rowBuffer.add(seg)
                } else {
                    flushRow()
                    rowBuffer.add(seg)
                }
            }
        }
        flushRow()
        return merged
    }

    /**
     * Formats the single user text payload sent to Gemini:
     * === QUESTION PAPER ===
     * [p1-l1] ...
     * and only if there is a memo:
     * === MEMORANDUM ===
     * [p1-l1] ...
     */
    fun formatPromptText(
        questionDoc: ExtractedPaperDocument,
        memoDoc: ExtractedPaperDocument?
    ): String {
        val sb = StringBuilder()
        sb.append("=== QUESTION PAPER ===")
        for (page in questionDoc.pages) {
            for (line in page.lines) {
                sb.append('\n').append('[').append(line.id).append("] ").append(line.text)
            }
        }
        if (memoDoc != null && memoDoc.pages.isNotEmpty()) {
            sb.append("\n=== MEMORANDUM ===")
            for (page in memoDoc.pages) {
                for (line in page.lines) {
                    sb.append('\n').append('[').append(line.id).append("] ").append(line.text)
                }
            }
        }
        return sb.toString()
    }

    /**
     * Validates line IDs and resolves exact physical cut bounds (when [cutAutomatically] is true)
     * or whole page bounds (when [cutAutomatically] is false).
     */
    fun resolveLineSpanCut(
        span: GeminiLocateSpan,
        doc: ExtractedPaperDocument,
        hasDocument: Boolean,
        cutAutomatically: Boolean,
        roleLabel: String
    ): LineCutResolution {
        if (!hasDocument || doc.pageCount <= 0) {
            return LineCutResolution(
                isValid = false,
                errorMessage = if (!hasDocument) {
                    "$roleLabel range was returned, but no $roleLabel file is attached."
                } else {
                    "$roleLabel file has 0 readable pages."
                }
            )
        }

        val cleanStartId = span.startLineId.trim()
        val cleanNextId = span.nextLineId?.trim()?.takeIf { it.isNotEmpty() }

        val startLine = doc.lineById[cleanStartId]
            ?: return LineCutResolution(
                isValid = false,
                errorMessage = "$roleLabel start line \"$cleanStartId\" does not exist."
            )

        val nextLine = if (cleanNextId != null) {
            doc.lineById[cleanNextId]
                ?: return LineCutResolution(
                    isValid = false,
                    errorMessage = "$roleLabel next line \"$cleanNextId\" does not exist."
                )
        } else {
            null
        }

        if (nextLine != null) {
            val endsBeforeOrAtStart = nextLine.page < startLine.page ||
                (nextLine.page == startLine.page && nextLine.lineNumber <= startLine.lineNumber)
            if (endsBeforeOrAtStart) {
                return LineCutResolution(
                    isValid = false,
                    errorMessage = "$roleLabel end (${nextLine.id}) comes before start (${startLine.id})."
                )
            }
        }

        val lastDocPage = doc.pageCount.coerceAtLeast(1)
        val startPage = startLine.page.coerceIn(1, lastDocPage)

        var endPage: Int
        var startY: Float
        var endY: Float
        var uncertain = false
        var uncertainReason: String? = null
        val isWholePages = !cutAutomatically

        if (cutAutomatically) {
            startY = (startLine.top - ONE_PERCENT_MARGIN).coerceIn(0f, 0.985f)
            if (nextLine == null) {
                endPage = lastDocPage
                endY = 1f
            } else if (nextLine.page > startPage && nextLine.top <= ONE_PERCENT_MARGIN) {
                // next_line starts within top 1% of the next page; stop at bottom of previous page
                endPage = (nextLine.page - 1).coerceAtLeast(startPage)
                endY = 1f
            } else {
                endPage = nextLine.page.coerceIn(startPage, lastDocPage)
                endY = (nextLine.top - ONE_PERCENT_MARGIN).coerceIn(0.015f, 1f)
            }

            if (startPage == endPage && endY <= startY + 0.005f) {
                // Multi-column wrap on same page where next line sits visually above start line
                startY = 0f
                endY = 1f
                uncertain = true
                uncertainReason = "Check cut: $roleLabel wraps across columns on page $startPage."
            }
        } else {
            startY = 0f
            endY = 1f
            endPage = when {
                nextLine == null -> lastDocPage
                nextLine.page > startPage && nextLine.top < OFF_MODE_TOP_CUTOFF -> (nextLine.page - 1).coerceAtLeast(startPage)
                else -> nextLine.page.coerceIn(startPage, lastDocPage)
            }
        }

        if ((endPage - startPage + 1) > MAX_SPAN_PAGES) {
            return LineCutResolution(
                isValid = false,
                errorMessage = "$roleLabel range ($startPage-$endPage) is longer than $MAX_SPAN_PAGES pages."
            )
        }

        val usedOcrInSpan = doc.pages.any { it.pageNumber in startPage..endPage && it.usedOcr }
        if (usedOcrInSpan) {
            uncertain = true
            uncertainReason = listOfNotNull(
                uncertainReason,
                "Check cut: $roleLabel uses on-device OCR."
            ).joinToString(" ")
        }

        return LineCutResolution(
            isValid = true,
            startPage = startPage,
            endPage = endPage,
            startYFraction = startY,
            endYFraction = endY,
            usedOcr = usedOcrInSpan,
            isCutUncertain = uncertain,
            uncertainReason = uncertainReason,
            isWholePages = isWholePages
        )
    }

    /**
     * Builds the ordered list of [CropFragment]s representing a continuous cut from
     * [startYFraction] on 1-based [startPage] to [endYFraction] on 1-based [endPage].
     */
    fun buildPageFragmentsForCut(
        startPage: Int,
        endPage: Int,
        startYFraction: Float,
        endYFraction: Float
    ): List<CropFragment> {
        if (startPage < 1 || endPage < startPage) return emptyList()
        val safeStartY = startYFraction.coerceIn(0f, 0.985f)
        val safeEndY = endYFraction.coerceIn(0.015f, 1f)

        return if (startPage == endPage) {
            val bottom = safeEndY.coerceAtLeast((safeStartY + MIN_SAME_PAGE_GAP).coerceAtMost(1f))
            listOf(
                CropFragment(
                    pageIndex = startPage - 1,
                    left = 0f,
                    top = safeStartY,
                    right = 1f,
                    bottom = bottom
                )
            )
        } else {
            buildList {
                add(
                    CropFragment(
                        pageIndex = startPage - 1,
                        left = 0f,
                        top = safeStartY,
                        right = 1f,
                        bottom = 1f
                    )
                )
                for (p in (startPage + 1) until endPage) {
                    add(
                        CropFragment(
                            pageIndex = p - 1,
                            left = 0f,
                            top = 0f,
                            right = 1f,
                            bottom = 1f
                        )
                    )
                }
                add(
                    CropFragment(
                        pageIndex = endPage - 1,
                        left = 0f,
                        top = 0f,
                        right = 1f,
                        bottom = safeEndY
                    )
                )
            }
        }
    }

    /**
     * Converts page-level cuts ([startYFraction] on [startPage] to [endYFraction] on [endPage])
     * into combined-strand normalized `(topTrimFraction, bottomTrimFraction)` for a full-page
     * stitched preview (`gapPx = 4`, un-trimmed page aspect ratios) in `DocumentViewerScreen`'s
     * Trim step (`VerticalTrimPreview`).
     */
    fun computeCombinedStrandTrimFractions(
        renderer: DocumentRenderer,
        startPage: Int,
        endPage: Int,
        startYFraction: Float,
        endYFraction: Float,
        gapPx: Int = 4,
        maxWidthPx: Int = 1400
    ): Pair<Float, Float> {
        val safeStart = startPage.coerceIn(1, renderer.pageCount.coerceAtLeast(1))
        val safeEnd = endPage.coerceIn(safeStart, renderer.pageCount.coerceAtLeast(1))
        val pageIndices = ((safeStart - 1)..(safeEnd - 1)).toList()
        if (pageIndices.isEmpty()) return 0f to 1f

        val sFrac = startYFraction.coerceIn(0f, 0.985f)
        val eFrac = endYFraction.coerceIn(0.015f, 1f)
        if (pageIndices.size == 1) {
            return sFrac to eFrac.coerceAtLeast((sFrac + MIN_SAME_PAGE_GAP).coerceAtMost(1f))
        }

        val scaledHeights = pageIndices.map { idx ->
            val dims = renderer.getPageDimensions(idx)
            if (dims != null && dims.first > 0 && dims.second > 0) {
                val targetW = min(dims.first, maxWidthPx)
                val ratio = targetW.toFloat() / dims.first.toFloat()
                (dims.second * ratio).roundToInt().coerceAtLeast(1)
            } else {
                1980
            }
        }

        val totalGaps = (scaledHeights.size - 1) * gapPx
        val totalHeight = (scaledHeights.sum() + totalGaps).coerceAtLeast(1)

        val firstHeight = scaledHeights.first().toFloat()
        val lastHeight = scaledHeights.last().toFloat()
        val lastOffset = scaledHeights.dropLast(1).sum() + totalGaps

        val strandTop = (sFrac * firstHeight / totalHeight.toFloat()).coerceIn(0f, 0.985f)
        val strandBottom = ((lastOffset + eFrac * lastHeight) / totalHeight.toFloat())
            .coerceIn((strandTop + 0.01f).coerceAtMost(1f), 1f)

        return strandTop to strandBottom
    }

    private fun encodePagesJson(pages: List<PaperPageText>): String {
        val arr = JSONArray()
        for (page in pages) {
            val linesArr = JSONArray()
            for (line in page.lines) {
                linesArr.put(
                    JSONObject().apply {
                        put("id", line.id)
                        put("page", line.page)
                        put("lineNumber", line.lineNumber)
                        put("text", line.text)
                        put("top", line.top.toDouble())
                        put("bottom", line.bottom.toDouble())
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("pageNumber", page.pageNumber)
                    put("usedOcr", page.usedOcr)
                    put("lines", linesArr)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeCachedPagesJson(entity: AiCachedDocumentEntity): ExtractedPaperDocument? {
        return runCatching {
            val arr = JSONArray(entity.pagesJson)
            val pages = ArrayList<PaperPageText>(arr.length())
            val lineMap = LinkedHashMap<String, PaperTextLine>()
            for (i in 0 until arr.length()) {
                val pageObj = arr.getJSONObject(i)
                val pageNum = pageObj.getInt("pageNumber")
                val usedOcr = pageObj.optBoolean("usedOcr", false)
                val linesArr = pageObj.optJSONArray("lines") ?: JSONArray()
                val lines = ArrayList<PaperTextLine>(linesArr.length())
                for (j in 0 until linesArr.length()) {
                    val lObj = linesArr.getJSONObject(j)
                    val line = PaperTextLine(
                        id = lObj.getString("id"),
                        page = lObj.getInt("page"),
                        lineNumber = lObj.getInt("lineNumber"),
                        text = lObj.getString("text"),
                        top = lObj.getDouble("top").toFloat(),
                        bottom = lObj.getDouble("bottom").toFloat()
                    )
                    lines.add(line)
                    lineMap[line.id] = line
                }
                pages.add(PaperPageText(pageNumber = pageNum, usedOcr = usedOcr, lines = lines))
            }
            ExtractedPaperDocument(
                contentHash = entity.contentHash,
                isPdf = entity.isPdf,
                pageCount = entity.pageCount,
                usedOcr = entity.usedOcr,
                pages = pages,
                lineById = lineMap
            )
        }.getOrNull()
    }
}

package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.PointF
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
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.rendering.ImageType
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

data class VisualRegionY(
    val top: Float,
    val bottom: Float,
    val isFullPageBackground: Boolean = false
)

data class PaperPageText(
    val pageNumber: Int,
    val usedOcr: Boolean,
    val lines: List<PaperTextLine>,
    val visualRegionsY: List<VisualRegionY> = emptyList(),
    val ocrEngine: String = if (usedOcr) AiPdfCutLocator.OCR_ENGINE_MLKIT else AiPdfCutLocator.OCR_ENGINE_TEXT
)

data class ExtractedPaperDocument(
    val contentHash: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val usedOcr: Boolean,
    val pages: List<PaperPageText>,
    val lineById: Map<String, PaperTextLine>,
    val fallbackWholePagesOnly: Boolean = false,
    val readDurationMs: Long = 0L,
    val tesseractAttempted: Boolean = false
) {
    val primaryReadEngineLabel: String
        get() = when {
            pages.any { it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_TESSERACT } -> "Read by Tesseract"
            (usedOcr || pages.any { it.usedOcr || it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_MLKIT }) && tesseractAttempted ->
                "Read by ML Kit and Tesseract"
            usedOcr || pages.any { it.usedOcr || it.ocrEngine == AiPdfCutLocator.OCR_ENGINE_MLKIT } -> "Read by ML Kit"
            else -> "Read as text"
        }
}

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

class LockedPdfException(message: String = "This PDF is locked") : Exception(message)

class DamagedPdfException(message: String = "This PDF can't be opened") : Exception(message)

/**
 * Reads papers and memos on-device (before any Gemini request):
 * - Digital PDF pages via pdfbox-android (`TextPosition`), filtering out non-axis-aligned watermarks and junk lines, grouping into top-to-bottom, column-aware lines.
 * - Scanned PDF pages (< 150 non-junk characters) & image files via bundled offline ML Kit OCR.
 * - Assigns 1-based line IDs `p{page}-l{line}` per page with normalized `top`/`bottom` fractions (`0f..1f`).
 * - Caches extracted lines in Room per SHA-256 content hash so unchanged files are never re-read.
 * - Resolves exact cuts (1% above start line to 1% above next line) or Whole pages (skipping last page if next line is in top 10%).
 */
object AiPdfCutLocator {

    const val MIN_DIGITAL_PDF_CHARS = 20
    const val MIN_NON_JUNK_PDF_CHARS = 150
    const val EXTRACTION_CACHE_VERSION = 3
    const val MAX_GARBAGE_CHAR_RATIO = 0.30
    const val MAX_SPAN_PAGES = 8
    const val ONE_PERCENT_MARGIN = 0.01f
    const val OFF_MODE_TOP_CUTOFF = 0.10f
    private const val LINE_BASELINE_TOLERANCE_PT = 4.5f
    private const val MIN_SAME_PAGE_GAP = 0.012f
    const val OCR_RENDER_WIDTH_PX = 1500
    const val TALL_IMAGE_THRESHOLD_PX = 2500
    const val TALL_STRIP_TARGET_HEIGHT_PX = 1500
    const val TALL_STRIP_OVERLAP_PX = 180
    const val OCR_ENGINE_TEXT = "text"
    const val OCR_ENGINE_MLKIT = "mlkit"
    const val OCR_ENGINE_TESSERACT = "tesseract"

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
    private var tesseractRecognizerOverride: OcrPageRecognizer? = null

    @Volatile
    private var pdfExtractionFailureForTesting: Boolean = false

    private val _diskReadCount = AtomicInteger(0)
    private val _cacheHitCount = AtomicInteger(0)

    @VisibleForTesting
    fun setOcrRecognizerForTesting(recognizer: OcrPageRecognizer?) {
        ocrRecognizerOverride = recognizer
    }

    @VisibleForTesting
    fun setTesseractRecognizerForTesting(recognizer: OcrPageRecognizer?) {
        tesseractRecognizerOverride = recognizer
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

    private fun getMlKitRecognizer(): OcrPageRecognizer = ocrRecognizerOverride ?: defaultOcrRecognizer

    private fun getTesseractRecognizer(context: Context, languageCode: String? = null): OcrPageRecognizer =
        tesseractRecognizerOverride ?: OcrPageRecognizer { bitmap ->
            TesseractOcrManager.recognizeBitmap(context, bitmap, languageCode)
        }

    internal fun recognizeBitmapHandlingTallStrips(
        bitmap: Bitmap,
        recognizer: OcrPageRecognizer
    ): List<OcrRawLine> {
        val totalW = bitmap.width
        val totalH = bitmap.height
        if (totalW <= 0 || totalH <= 0) return emptyList()
        val tallThreshold = max(TALL_IMAGE_THRESHOLD_PX, (totalW * 1.80f).roundToInt())
        if (totalH <= tallThreshold) {
            return recognizer.recognizeLines(bitmap)
        }

        val step = (TALL_STRIP_TARGET_HEIGHT_PX - TALL_STRIP_OVERLAP_PX).coerceAtLeast(300)
        val collected = mutableListOf<OcrRawLine>()
        val overlapTolY = (20f / totalH.toFloat()).coerceAtLeast(0.008f)
        var yStart = 0
        var stripIndex = 0
        while (yStart < totalH) {
            val yEnd = min(totalH, yStart + TALL_STRIP_TARGET_HEIGHT_PX)
            val stripH = (yEnd - yStart).coerceAtLeast(1)
            val stripBitmap = Bitmap.createBitmap(bitmap, 0, yStart, totalW, stripH)
            val stripLines = try {
                recognizer.recognizeLines(stripBitmap)
            } finally {
                if (stripBitmap !== bitmap && !stripBitmap.isRecycled) {
                    stripBitmap.recycle()
                }
            }
            val overlapTopBound = if (stripIndex > 0) yStart.toFloat() / totalH.toFloat() else -1f
            val overlapBottomBound = if (stripIndex > 0) {
                (yStart + TALL_STRIP_OVERLAP_PX).toFloat() / totalH.toFloat()
            } else {
                -1f
            }

            for (raw in stripLines) {
                val txt = raw.text.trim()
                if (txt.isEmpty()) continue
                val fullTop = ((yStart + raw.top * stripH) / totalH.toFloat()).coerceIn(0f, 1f)
                val fullBottom = ((yStart + raw.bottom * stripH) / totalH.toFloat()).coerceIn(fullTop, 1f)
                val fullMid = (fullTop + fullBottom) * 0.5f

                if (stripIndex > 0 && fullTop <= overlapBottomBound + overlapTolY && fullBottom >= overlapTopBound - overlapTolY) {
                    val normNew = txt.lowercase().replace(Regex("""\s+"""), " ")
                    val duplicateIdx = collected.indexOfFirst { existing ->
                        val exMid = (existing.top + existing.bottom) * 0.5f
                        if (abs(exMid - fullMid) > overlapTolY) return@indexOfFirst false
                        val normOld = existing.text.lowercase().replace(Regex("""\s+"""), " ")
                        normOld == normNew ||
                            (normOld.length >= 4 && normNew.contains(normOld)) ||
                            (normNew.length >= 4 && normOld.contains(normNew))
                    }
                    if (duplicateIdx >= 0) {
                        if (txt.length > collected[duplicateIdx].text.length) {
                            collected[duplicateIdx] = OcrRawLine(
                                text = txt,
                                left = raw.left,
                                top = fullTop,
                                right = raw.right,
                                bottom = fullBottom
                            )
                        }
                        continue
                    }
                }

                collected.add(
                    OcrRawLine(
                        text = txt,
                        left = raw.left,
                        top = fullTop,
                        right = raw.right,
                        bottom = fullBottom
                    )
                )
            }

            if (yEnd >= totalH) break
            yStart += step
            stripIndex++
        }

        return collected.sortedWith(compareBy({ it.top }, { it.left }))
    }

    fun ensureInitialized(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                PDFBoxResourceLoader.init(context.applicationContext)
            }
        }
    }

    private val DOWNLOAD_BANNER_BOILERPLATE_REGEX = Regex(
        """(?i)(downloaded\s+from\s+matric\s+(?:exam\s+papers|study\s+guides)|search\s+for\s+["“']?matric\s+past\s+papers["”']?|ultradeep\.co\.za|tvetpapers\.co\.za|mynated\.co\.za)"""
    )

    /**
     * Checks whether extracted digital PDF text on a page counts as scanned:
     * fewer than 20 characters of text (excluding download-site header/footer banners)
     * OR > 30% characters are not letters, digits, spaces, or common punctuation.
     */
    fun isScannedPageText(rawText: String): Boolean {
        val trimmed = DOWNLOAD_BANNER_BOILERPLATE_REGEX
            .replace(rawText, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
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
     * Checks if a glyph is axis-aligned (within 3 degrees of 0, 90, 180, or 270 degrees).
     * Used to filter out diagonal watermarks (such as "UltraDeep.co.za" at 45 degrees).
     */
    fun isAxisAlignedGlyph(matrix: com.tom_roush.pdfbox.util.Matrix?): Boolean {
        if (matrix == null) return true
        val x = matrix.scaleX.toDouble()
        val y = matrix.shearY.toDouble()
        if (x == 0.0 && y == 0.0) return true
        val angleRad = kotlin.math.atan2(y, x)
        val angleDeg = Math.toDegrees(angleRad)
        val normalizedDeg = ((angleDeg % 360.0) + 360.0) % 360.0
        val rem = normalizedDeg % 90.0
        val dist = minOf(rem, 90.0 - rem)
        return dist <= 3.0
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
     * on-device (PDFBox + offline ML Kit or Tesseract OCR where configured) and caches the result in Room.
     */
    suspend fun readOrLoadCachedDocument(
        context: Context,
        dao: AiImportDao,
        files: List<File>,
        isPdf: Boolean,
        readerMode: ScannedPageReaderMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context),
        onPageProgress: (suspend (done: Int, total: Int) -> Unit)? = null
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

        val effectiveMode = if (
            TesseractOcrManager.hasAnyLanguage(context) || tesseractRecognizerOverride != null
        ) {
            readerMode
        } else {
            ScannedPageReaderMode.ML_KIT_ONLY
        }

        val hash = computeDocumentHash(existingFiles, isPdf)
        val cached = dao.getCachedDocumentByHash(hash)
        if (cached != null) {
            val decoded = decodeCachedPagesJson(cached)
            val cacheEngineMismatch = decoded != null && when (effectiveMode) {
                ScannedPageReaderMode.TESSERACT_ONLY ->
                    decoded.pages.any { it.usedOcr && it.ocrEngine != OCR_ENGINE_TESSERACT }
                ScannedPageReaderMode.ML_KIT_ONLY ->
                    decoded.pages.any { it.ocrEngine == OCR_ENGINE_TESSERACT }
                ScannedPageReaderMode.ML_KIT_THEN_TESSERACT -> false
            }
            // Text cached before scrambled fonts were detected must be read again.
            val cachedTextGarbled = decoded != null && decoded.pages.any { page ->
                !page.usedOcr && looksGarbled(page.lines.map { it.text })
            }
            if (decoded != null && !cacheEngineMismatch && !cachedTextGarbled) {
                _cacheHitCount.incrementAndGet()
                return decoded
            }
        }

        _diskReadCount.incrementAndGet()
        val extracted = extractDocumentFromDisk(
            context = context,
            files = existingFiles,
            isPdf = isPdf,
            contentHash = hash,
            readerMode = effectiveMode,
            onPageProgress = onPageProgress
        )
        if (extracted.pageCount > 0 && !extracted.fallbackWholePagesOnly) {
            dao.upsertCachedDocument(
                AiCachedDocumentEntity(
                    contentHash = hash,
                    isPdf = isPdf,
                    pageCount = extracted.pageCount,
                    usedOcr = extracted.usedOcr,
                    pagesJson = encodePagesJson(extracted.pages, extracted.readDurationMs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return extracted
    }

    /**
     * True when a PDF's stored text is unreadable (fonts without a text mapping), so the page
     * must be read from its picture instead.
     */
    fun looksGarbled(lines: List<String>): Boolean {
        val text = lines.joinToString(" ")
        val visible = text.count { !it.isWhitespace() }
        if (visible < MIN_NON_JUNK_PDF_CHARS) return false
        val broken = text.count {
            (it.isISOControl() && !it.isWhitespace()) || it == '\uFFFD' || it in '\uE000'..'\uF8FF'
        }
        if (broken > visible * 0.05) return true
        val inWords = Regex("""\p{L}{3,}""").findAll(text)
            .filter { match -> match.value.any { it.lowercaseChar() in "aeiouy\u00ea\u00eb\u00e9\u00f4\u0161" } }
            .sumOf { it.value.length }
        return inWords < visible * 0.12
    }

    private data class DocumentExtractionResult(
        val pages: List<PaperPageText>,
        val fallbackWholePagesOnly: Boolean,
        val readDurationMs: Long = 0L
    )

    /**
     * Reads a paper (PDF or ordered image files) directly on the phone without touching network.
     */
    fun extractDocumentFromDisk(
        context: Context,
        files: List<File>,
        isPdf: Boolean,
        contentHash: String = computeDocumentHash(files, isPdf),
        readerMode: ScannedPageReaderMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
    ): ExtractedPaperDocument {
        if (files.isEmpty()) {
            return ExtractedPaperDocument(contentHash, isPdf, 0, false, emptyList(), emptyMap())
        }
        ensureInitialized(context)

        val effectiveMode = if (
            TesseractOcrManager.hasAnyLanguage(context) || tesseractRecognizerOverride != null
        ) {
            readerMode
        } else {
            ScannedPageReaderMode.ML_KIT_ONLY
        }
        val useTesseractDirectly = effectiveMode == ScannedPageReaderMode.TESSERACT_ONLY
        val ocr = if (useTesseractDirectly) getTesseractRecognizer(context) else getMlKitRecognizer()
        val engineId = if (useTesseractDirectly) OCR_ENGINE_TESSERACT else OCR_ENGINE_MLKIT
        val startNs = System.nanoTime()

        val extraction = if (isPdf) {
            extractPdfDocumentPagesSync(context, files.first(), ocr, engineId, onPageProgress = null)
        } else {
            extractImageDocumentPages(files, ocr, engineId)
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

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
            fallbackWholePagesOnly = extraction.fallbackWholePagesOnly,
            readDurationMs = elapsedMs
        )
    }

    private suspend fun extractDocumentFromDisk(
        context: Context,
        files: List<File>,
        isPdf: Boolean,
        contentHash: String,
        readerMode: ScannedPageReaderMode,
        onPageProgress: (suspend (done: Int, total: Int) -> Unit)?
    ): ExtractedPaperDocument {
        if (files.isEmpty()) {
            return ExtractedPaperDocument(contentHash, isPdf, 0, false, emptyList(), emptyMap())
        }
        ensureInitialized(context)

        val useTesseractDirectly = readerMode == ScannedPageReaderMode.TESSERACT_ONLY
        val ocr = if (useTesseractDirectly) getTesseractRecognizer(context) else getMlKitRecognizer()
        val engineId = if (useTesseractDirectly) OCR_ENGINE_TESSERACT else OCR_ENGINE_MLKIT
        val startNs = System.nanoTime()

        val extraction = if (isPdf) {
            extractPdfDocumentPagesSuspend(context, files.first(), ocr, engineId, onPageProgress)
        } else {
            extractImageDocumentPages(files, ocr, engineId)
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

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
            fallbackWholePagesOnly = extraction.fallbackWholePagesOnly,
            readDurationMs = elapsedMs
        )
    }

    private fun extractPdfDocumentPagesSync(
        context: Context,
        pdfFile: File,
        ocr: OcrPageRecognizer,
        ocrEngineId: String,
        onPageProgress: ((done: Int, total: Int) -> Unit)?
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

                val pageTexts = ArrayList<PaperPageText>(pageCount)
                var renderer: DocumentRenderer? = null
                val pdfBoxRenderer by lazy { PDFRenderer(document) }
                var anyOcrFailed = false

                try {
                    val chunkSize = if (pageCount > 80) 10 else pageCount
                    var startPage = 1
                    while (startPage <= pageCount) {
                        val endPage = min(startPage + chunkSize - 1, pageCount)
                        for (pageNum in startPage..endPage) {
                            val pageObj = document.getPage(pageNum - 1)
                            val fallbackW = pageObj.mediaBox?.width?.takeIf { it > 0f } ?: 595f
                            val fallbackH = pageObj.mediaBox?.height?.takeIf { it > 0f } ?: 842f
                            val filteredPositions = mutableListOf<TextPosition>()
                            val writer = StringWriter()
                            val stripper = object : PDFTextStripper() {
                                init {
                                    sortByPosition = true
                                    this.startPage = pageNum
                                    this.endPage = pageNum
                                }

                                override fun processTextPosition(text: TextPosition?) {
                                    if (text != null && isAxisAlignedGlyph(text.textMatrix)) {
                                        filteredPositions.add(text)
                                        super.processTextPosition(text)
                                    }
                                }
                            }
                            stripper.writeText(document, writer)

                            val pageW = filteredPositions.firstOrNull { it.pageWidth > 0f }?.pageWidth ?: fallbackW
                            val pageH = filteredPositions.firstOrNull { it.pageHeight > 0f }?.pageHeight ?: fallbackH
                            val segments = buildVisualLinesFromPositions(filteredPositions, pageW, pageH)

                            // Delete junk lines from the page after watermark filtering
                            val nonJunkSegments = segments.filter { !AiQuestionFinder.isJunkLine(it.text) }
                            val nonJunkCharCount = nonJunkSegments.sumOf { it.text.trim().length }
                            val pageScanned = nonJunkCharCount < MIN_NON_JUNK_PDF_CHARS ||
                                looksGarbled(nonJunkSegments.map { it.text })
                            val visualRegions = detectPageVisualRegions(pageObj)

                            if (!pageScanned) {
                                val numbered = nonJunkSegments.mapIndexed { idx, seg ->
                                    PaperTextLine(
                                        id = "p$pageNum-l${idx + 1}",
                                        page = pageNum,
                                        lineNumber = idx + 1,
                                        text = seg.text,
                                        top = seg.top,
                                        bottom = seg.bottom
                                    )
                                }
                                pageTexts.add(
                                    PaperPageText(
                                        pageNumber = pageNum,
                                        usedOcr = false,
                                        lines = numbered,
                                        visualRegionsY = visualRegions,
                                        ocrEngine = OCR_ENGINE_TEXT
                                    )
                                )
                            } else {
                                if (renderer == null) {
                                    renderer = DocumentRenderer(context).let { r ->
                                        if (r.openCachedPdf(pdfFile) is DocumentLoadResult.Success) {
                                            r
                                        } else {
                                            r.close()
                                            null
                                        }
                                    }
                                }
                                val ocrLines = try {
                                    val dpiFor1500Px = (OCR_RENDER_WIDTH_PX.toFloat() / fallbackW * 72f).coerceIn(72f, 240f)
                                    val rBmp = runCatching {
                                        renderer?.takeIf { pageNum - 1 < it.pageCount }?.renderPageForOcr(pageNum - 1, OCR_RENDER_WIDTH_PX)
                                    }.getOrNull()
                                    val bmp = rBmp
                                        ?: runCatching {
                                            pdfBoxRenderer.renderImageWithDPI(pageNum - 1, dpiFor1500Px, ImageType.ARGB)
                                        }.getOrNull()
                                        ?: DocumentRenderer.renderPdfPageFallbackBitmap(pageObj, OCR_RENDER_WIDTH_PX)
                                    if (bmp != null) {
                                        try {
                                            orderOcrLines(recognizeBitmapHandlingTallStrips(bmp, ocr))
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

                                val cleanOcrLines = ocrLines.filter { !AiQuestionFinder.isJunkLine(it.text) }
                                val numbered = cleanOcrLines.mapIndexed { idx, seg ->
                                    PaperTextLine(
                                        id = "p$pageNum-l${idx + 1}",
                                        page = pageNum,
                                        lineNumber = idx + 1,
                                        text = seg.text,
                                        top = seg.top,
                                        bottom = seg.bottom
                                    )
                                }
                                pageTexts.add(
                                    PaperPageText(
                                        pageNumber = pageNum,
                                        usedOcr = true,
                                        lines = numbered,
                                        visualRegionsY = visualRegions,
                                        ocrEngine = ocrEngineId
                                    )
                                )
                            }
                        }
                        if (pageCount > 80) {
                            onPageProgress?.invoke(endPage, pageCount)
                        }
                        startPage = endPage + 1
                    }
                    DocumentExtractionResult(
                        pages = pageTexts,
                        fallbackWholePagesOnly = anyOcrFailed
                    )
                } finally {
                    renderer?.close()
                }
            }
        } catch (locked: InvalidPasswordException) {
            throw LockedPdfException("This PDF is locked")
        } catch (t: Throwable) {
            if (t is LockedPdfException || t is DamagedPdfException) throw t
            // Verify whether DocumentRenderer can still open the PDF -> whole-page fallback (Rule 6e),
            // otherwise treat as unreadable damaged PDF (Rule 5).
            val fallbackRenderer = DocumentRenderer(context)
            val fallbackPageCount = try {
                if (fallbackRenderer.openCachedPdf(pdfFile) is DocumentLoadResult.Success) {
                    fallbackRenderer.pageCount
                } else 0
            } finally {
                fallbackRenderer.close()
            }
            if (fallbackPageCount <= 0 && !pdfExtractionFailureForTesting) {
                throw DamagedPdfException("This PDF can't be opened")
            }
            val safeCount = fallbackPageCount.coerceAtLeast(1)
            val blankOcrPages = (1..safeCount).map { pageNum ->
                PaperPageText(
                    pageNumber = pageNum,
                    usedOcr = true,
                    lines = emptyList(),
                    ocrEngine = ocrEngineId
                )
            }
            DocumentExtractionResult(
                pages = blankOcrPages,
                fallbackWholePagesOnly = true
            )
        }
    }

    private suspend fun extractPdfDocumentPagesSuspend(
        context: Context,
        pdfFile: File,
        ocr: OcrPageRecognizer,
        ocrEngineId: String,
        onPageProgress: (suspend (done: Int, total: Int) -> Unit)?
    ): DocumentExtractionResult {
        val bufferedProgress = mutableListOf<Pair<Int, Int>>()
        val result = extractPdfDocumentPagesSync(context, pdfFile, ocr, ocrEngineId) { done, total ->
            bufferedProgress.add(done to total)
        }
        if (onPageProgress != null) {
            for ((done, total) in bufferedProgress) {
                onPageProgress.invoke(done, total)
            }
        }
        return result
    }

    /**
     * Bundle B Rule 4: When a PDF has zero detected question headings, retries OCR on the first
     * 3 pages rotated 90, 180, and 270 degrees (rendering one page at a time & recycling bitmaps).
     */
    suspend fun tryFindHeadingsWithRotatedOcr(
        context: Context,
        dao: AiImportDao,
        pdfFile: File,
        doc: ExtractedPaperDocument,
        readerMode: ScannedPageReaderMode = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
    ): ExtractedPaperDocument {
        if (!doc.isPdf || doc.fallbackWholePagesOnly || doc.pageCount <= 0) return doc
        if (!pdfFile.exists() || pdfFile.length() <= 0L) return doc
        if (AiQuestionFinder.extractPaperOutline(doc).isNotEmpty()) return doc

        ensureInitialized(context)
        val useTesseract = readerMode == ScannedPageReaderMode.TESSERACT_ONLY &&
            (TesseractOcrManager.hasAnyLanguage(context) || tesseractRecognizerOverride != null)
        val ocr = if (useTesseract) getTesseractRecognizer(context) else getMlKitRecognizer()
        val engineId = if (useTesseract) OCR_ENGINE_TESSERACT else OCR_ENGINE_MLKIT
        val pagesToScan = min(3, doc.pageCount)
        val updatedPages = doc.pages.toMutableList()
        var improved = false

        val renderer = DocumentRenderer(context).takeIf {
            it.openCachedPdf(pdfFile) is DocumentLoadResult.Success
        }
        val pdDoc = runCatching { PDDocument.load(pdfFile) }.getOrNull()
        val pdfBoxRenderer = pdDoc?.let { runCatching { PDFRenderer(it) }.getOrNull() }

        try {
            for (pageNum in 1..pagesToScan) {
                val baseBmp = runCatching {
                    renderer?.takeIf { pageNum - 1 < it.pageCount }?.renderPageForOcr(pageNum - 1, OCR_RENDER_WIDTH_PX)
                }.getOrNull()
                    ?: runCatching {
                        val mediaW = pdDoc?.getPage(pageNum - 1)?.mediaBox?.width?.takeIf { it > 0f } ?: 595f
                        val dpi = (OCR_RENDER_WIDTH_PX.toFloat() / mediaW * 72f).coerceIn(72f, 240f)
                        pdfBoxRenderer?.renderImageWithDPI(pageNum - 1, dpi, ImageType.ARGB)
                    }.getOrNull()
                    ?: pdDoc?.let { d -> DocumentRenderer.renderPdfPageFallbackBitmap(d.getPage(pageNum - 1), OCR_RENDER_WIDTH_PX) }
                    ?: continue

                try {
                    for (angle in listOf(90f, 180f, 270f)) {
                        val matrix = Matrix().apply { postRotate(angle) }
                        val rotated = Bitmap.createBitmap(
                            baseBmp, 0, 0, baseBmp.width, baseBmp.height, matrix, true
                        )
                        val rotatedLines = try {
                            orderOcrLines(recognizeBitmapHandlingTallStrips(rotated, ocr))
                                .filter { !AiQuestionFinder.isJunkLine(it.text) }
                                .mapIndexed { idx, seg ->
                                    PaperTextLine(
                                        id = "p$pageNum-l${idx + 1}",
                                        page = pageNum,
                                        lineNumber = idx + 1,
                                        text = seg.text,
                                        top = seg.top,
                                        bottom = seg.bottom
                                    )
                                }
                        } catch (_: Throwable) {
                            emptyList()
                        } finally {
                            if (rotated !== baseBmp && !rotated.isRecycled) {
                                rotated.recycle()
                            }
                        }
                        if (rotatedLines.isNotEmpty() &&
                            (1..20).any { n -> AiQuestionFinder.findHeadingsForMainQuestion(rotatedLines, n).isNotEmpty() }
                        ) {
                            val targetIdx = updatedPages.indexOfFirst { it.pageNumber == pageNum }
                            val existingVisuals = updatedPages.getOrNull(targetIdx)?.visualRegionsY ?: emptyList()
                            val newPage = PaperPageText(
                                pageNumber = pageNum,
                                usedOcr = true,
                                lines = rotatedLines,
                                visualRegionsY = existingVisuals,
                                ocrEngine = engineId
                            )
                            if (targetIdx >= 0) {
                                updatedPages[targetIdx] = newPage
                            } else {
                                updatedPages.add(newPage)
                            }
                            improved = true
                            break
                        }
                    }
                } finally {
                    if (!baseBmp.isRecycled) baseBmp.recycle()
                }
            }
        } finally {
            renderer?.close()
            runCatching { pdDoc?.close() }
        }

        if (!improved) return doc

        val sortedPages = updatedPages.sortedBy { it.pageNumber }
        val lineMap = LinkedHashMap<String, PaperTextLine>()
        sortedPages.forEach { p -> p.lines.forEach { l -> lineMap[l.id] = l } }
        val updatedDoc = doc.copy(
            usedOcr = true,
            pages = sortedPages,
            lineById = lineMap
        )
        if (updatedDoc.contentHash.isNotBlank()) {
            dao.upsertCachedDocument(
                AiCachedDocumentEntity(
                    contentHash = updatedDoc.contentHash,
                    isPdf = updatedDoc.isPdf,
                    pageCount = updatedDoc.pageCount,
                    usedOcr = updatedDoc.usedOcr,
                    pagesJson = encodePagesJson(sortedPages, updatedDoc.readDurationMs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return updatedDoc
    }

    /**
     * Computes which scanned pages (`page.usedOcr == true`) should contain [requestedLabel]
     * based on neighboring detected headings in [doc].
     * When the paper has no detected headings at all, returns all scanned pages.
     */
    fun computeCandidateScannedPagesForLabel(
        doc: ExtractedPaperDocument,
        requestedLabel: String?
    ): List<Int> {
        val scannedPageNums = doc.pages
            .filter { it.usedOcr && it.ocrEngine != OCR_ENGINE_TESSERACT }
            .map { it.pageNumber }
            .sorted()
        if (scannedPageNums.isEmpty()) return emptyList()

        val targetMainN = requestedLabel?.let { AiQuestionFinder.parseLabelTarget(it)?.first }
            ?: return scannedPageNums

        val detectedHeadingPages = mutableListOf<Pair<Int, Int>>()
        for (n in 1..20) {
            val headings = AiQuestionFinder.findHeadingsForMainQuestion(doc.pages.flatMap { it.lines }, n)
            headings.forEach { h -> detectedHeadingPages.add(n to h.page) }
        }
        if (detectedHeadingPages.isEmpty()) return scannedPageNums

        val prevPage = detectedHeadingPages
            .filter { it.first < targetMainN }
            .maxByOrNull { it.first }
            ?.second ?: 1
        val nextPage = detectedHeadingPages
            .filter { it.first > targetMainN }
            .minByOrNull { it.first }
            ?.second ?: doc.pageCount

        val bounded = scannedPageNums.filter { it in prevPage..nextPage }
        return bounded.ifEmpty { scannedPageNums }
    }

    /**
     * Runs Tesseract OCR one candidate scanned page at a time (at ~1500px wide with tall-image
     * strip slicing) ONLY when ML Kit failed to find a heading for [requestedLabel] (or when the
     * whole document outline is empty if [requestedLabel] is null).
     * Caches updated Tesseract lines in Room alongside the paper's other pages.
     */
    suspend fun tryTesseractFallbackForMissingHeading(
        context: Context,
        dao: AiImportDao,
        files: List<File>,
        isPdf: Boolean,
        doc: ExtractedPaperDocument,
        requestedLabel: String?,
        cutAutomatically: Boolean = true
    ): Pair<ExtractedPaperDocument, Boolean> {
        if (doc.pageCount <= 0 || files.isEmpty()) return doc to false
        if (!TesseractOcrManager.hasAnyLanguage(context) && tesseractRecognizerOverride == null) {
            return doc to false
        }

        val candidatePages = computeCandidateScannedPagesForLabel(doc, requestedLabel)
        if (candidatePages.isEmpty()) return doc to false

        ensureInitialized(context)
        val detectedLang = AiQuestionFinder.detectPaperLanguageCode(doc, files.firstOrNull()?.name)
        val tesseractOcr = getTesseractRecognizer(context, detectedLang)
        val startNs = System.nanoTime()

        val updatedPages = doc.pages.toMutableList()
        var foundHeadingWithTesseract = false
        var cacheChanged = false
        var attemptedAnyPage = false

        val existingPdf = files.firstOrNull()?.takeIf { it.exists() && it.length() > 0L }
        val renderer = if (isPdf && existingPdf != null) {
            DocumentRenderer(context).takeIf { it.openCachedPdf(existingPdf) is DocumentLoadResult.Success }
        } else {
            null
        }
        val pdDoc = if (isPdf && existingPdf != null) {
            runCatching { PDDocument.load(existingPdf) }.getOrNull()
        } else {
            null
        }
        val pdfBoxRenderer = pdDoc?.let { runCatching { PDFRenderer(it) }.getOrNull() }

        try {
            for (pageNum in candidatePages) {
                val pageIdx = pageNum - 1
                val bmp: Bitmap? = if (isPdf) {
                    val pageObj = pdDoc?.takeIf { pageIdx in 0 until it.numberOfPages }?.getPage(pageIdx)
                    val fallbackW = pageObj?.mediaBox?.width?.takeIf { it > 0f } ?: 595f
                    val dpiFor1500Px = (OCR_RENDER_WIDTH_PX.toFloat() / fallbackW * 72f).coerceIn(72f, 240f)
                    runCatching {
                        renderer?.takeIf { pageIdx in 0 until it.pageCount }
                            ?.renderPageForOcr(pageIdx, OCR_RENDER_WIDTH_PX)
                    }.getOrNull()
                        ?: runCatching {
                            pdfBoxRenderer?.renderImageWithDPI(pageIdx, dpiFor1500Px, ImageType.ARGB)
                        }.getOrNull()
                        ?: pageObj?.let { DocumentRenderer.renderPdfPageFallbackBitmap(it, OCR_RENDER_WIDTH_PX) }
                } else {
                    files.getOrNull(pageIdx)?.let { imgFile ->
                        decodeSampledBitmapForOcr(imgFile, targetWidthPx = OCR_RENDER_WIDTH_PX)
                    }
                }

                if (bmp == null) continue
                attemptedAnyPage = true
                val cleanOcrLines = try {
                    orderOcrLines(recognizeBitmapHandlingTallStrips(bmp, tesseractOcr))
                        .filter { !AiQuestionFinder.isJunkLine(it.text) }
                } catch (_: Throwable) {
                    emptyList()
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }

                val numbered = cleanOcrLines.mapIndexed { idx, seg ->
                    PaperTextLine(
                        id = "p$pageNum-l${idx + 1}",
                        page = pageNum,
                        lineNumber = idx + 1,
                        text = seg.text,
                        top = seg.top,
                        bottom = seg.bottom
                    )
                }

                val listIdx = updatedPages.indexOfFirst { it.pageNumber == pageNum }
                val existingPage = updatedPages.getOrNull(listIdx)
                val newPage = PaperPageText(
                    pageNumber = pageNum,
                    usedOcr = true,
                    lines = numbered,
                    visualRegionsY = existingPage?.visualRegionsY ?: emptyList(),
                    ocrEngine = OCR_ENGINE_TESSERACT
                )

                val pageHasTarget = if (requestedLabel != null) {
                    val tempDoc = rebuildDocFromPages(doc, updatedPages.applyAt(listIdx, newPage), doc.readDurationMs)
                    AiQuestionFinder.findQuestions(tempDoc, requestedLabel, cutAutomatically).isNotEmpty()
                } else {
                    (1..20).any { n -> AiQuestionFinder.findHeadingsForMainQuestion(numbered, n).isNotEmpty() }
                }

                if (pageHasTarget || existingPage?.lines.isNullOrEmpty()) {
                    if (listIdx >= 0) {
                        updatedPages[listIdx] = newPage
                    } else {
                        updatedPages.add(newPage)
                    }
                    cacheChanged = true
                }

                if (pageHasTarget) {
                    foundHeadingWithTesseract = true
                    if (requestedLabel != null) {
                        // Found the exact requested heading on this page; stop scanning extra pages.
                        break
                    }
                }
            }
        } finally {
            renderer?.close()
            runCatching { pdDoc?.close() }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val combinedTesseractAttempted = doc.tesseractAttempted || attemptedAnyPage
        if (!cacheChanged) {
            return doc.copy(
                readDurationMs = doc.readDurationMs + elapsedMs,
                tesseractAttempted = combinedTesseractAttempted
            ) to false
        }

        val finalDoc = rebuildDocFromPages(
            base = doc,
            pages = updatedPages.sortedBy { it.pageNumber },
            readDurationMs = doc.readDurationMs + elapsedMs,
            tesseractAttempted = combinedTesseractAttempted
        )
        if (finalDoc.contentHash.isNotBlank()) {
            dao.upsertCachedDocument(
                AiCachedDocumentEntity(
                    contentHash = finalDoc.contentHash,
                    isPdf = finalDoc.isPdf,
                    pageCount = finalDoc.pageCount,
                    usedOcr = true,
                    pagesJson = encodePagesJson(finalDoc.pages, finalDoc.readDurationMs),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return finalDoc to foundHeadingWithTesseract
    }

    private fun MutableList<PaperPageText>.applyAt(index: Int, item: PaperPageText): List<PaperPageText> {
        val copy = this.toMutableList()
        if (index >= 0) {
            copy[index] = item
        } else {
            copy.add(item)
        }
        return copy.sortedBy { it.pageNumber }
    }

    private fun rebuildDocFromPages(
        base: ExtractedPaperDocument,
        pages: List<PaperPageText>,
        readDurationMs: Long,
        tesseractAttempted: Boolean = base.tesseractAttempted
    ): ExtractedPaperDocument {
        val lineMap = LinkedHashMap<String, PaperTextLine>()
        pages.forEach { p -> p.lines.forEach { l -> lineMap[l.id] = l } }
        return base.copy(
            usedOcr = base.usedOcr || pages.any { it.usedOcr },
            pages = pages,
            lineById = lineMap,
            readDurationMs = readDurationMs,
            tesseractAttempted = tesseractAttempted
        )
    }

    private fun extractImageDocumentPages(
        imageFiles: List<File>,
        ocr: OcrPageRecognizer,
        ocrEngineId: String
    ): DocumentExtractionResult {
        var anyOcrFailed = false
        val pages = imageFiles.mapIndexed { idx, file ->
            val pageNum = idx + 1
            val ocrLines = try {
                val bmp = decodeSampledBitmapForOcr(file, targetWidthPx = OCR_RENDER_WIDTH_PX)
                if (bmp != null) {
                    try {
                        orderOcrLines(recognizeBitmapHandlingTallStrips(bmp, ocr))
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

            val cleanLines = ocrLines.filter { !AiQuestionFinder.isJunkLine(it.text) }
            val numbered = cleanLines.mapIndexed { lineIdx, seg ->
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
                lines = numbered,
                visualRegionsY = listOf(VisualRegionY(0f, 1f, isFullPageBackground = true)),
                ocrEngine = ocrEngineId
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

        return mergeSameBaselineRowSegments(rawSegments)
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
        return mergeSameBaselineRowSegments(segments)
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
     * Builds ordered [CropFragment]s combining the question cut range ([startPage]..[endPage])
     * with any extra reference pages added in Review, strictly in ascending page order.
     */
    fun buildPageFragmentsForCutAndExtraPages(
        startPage: Int,
        endPage: Int,
        startYFraction: Float,
        endYFraction: Float,
        extraPages: List<Int>,
        maxPageCount: Int = Int.MAX_VALUE
    ): List<CropFragment> {
        val base = buildPageFragmentsForCut(startPage, endPage, startYFraction, endYFraction)
            .filter { it.pageIndex in 0 until maxPageCount }
        if (extraPages.isEmpty()) return base
        val extraFrags = extraPages
            .distinct()
            .filter { p -> p in 1..maxPageCount && p !in startPage..endPage }
            .map { p -> CropFragment(pageIndex = p - 1) }
        return (base + extraFrags).sortedBy { it.pageIndex }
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

    data class SmartStrandTrimResult(
        val topTrimFraction: Float,
        val bottomTrimFraction: Float,
        val firstPageStartYFraction: Float,
        val lastPageEndYFraction: Float,
        val isUncertain: Boolean = false,
        val uncertainReason: String? = null
    )

    private val HEADER_FOOTER_EXTRA_JUNK_REGEX = Regex(
        """(?i)(downloaded\s+from|please\s+turn\s+over|\bpto\b|copyright\s+reserved|kopiereg\s+voorbehou|blaai\s+om\s+asseblief|\bpage\s*\d+\s*(of|/)\s*\d+\b|\bbladsy\s*\d+\s*(van|/)\s*\d+\b|^\s*[-–—]?\s*\d{1,3}\s*[-–—]?\s*$|stanmorephysics|testpapers|saexampapers|education\.gov\.za)"""
    )
    private val MARK_ALLOCATION_REGEX = Regex("""\[\s*\d{1,3}\s*\]|\(\s*\d{1,3}\s*\)""")

    private fun normalizeRepeatingJunkKey(text: String): String {
        return text.trim()
            .lowercase()
            .replace(Regex("""\d+"""), "#")
            .replace(Regex("""\s+"""), " ")
    }

    private fun isProtectedHeadingOrMark(line: PaperTextLine): Boolean {
        val text = line.text.trim()
        if (text.isEmpty()) return false
        if (MARK_ALLOCATION_REGEX.containsMatchIn(text)) return true
        val headingPattern = Regex("""(?i)^(?:${AiQuestionFinder.getQuestionKeywordRegexAlternation()})\s*\d+\b""")
        if (headingPattern.containsMatchIn(text)) return true
        return Regex("""^\d+\.\d+\b""").containsMatchIn(text)
    }

    /**
     * Detects header and footer junk bands on each page by combining:
     * - Lines repeating at the same vertical position across multiple pages
     * - Known exam header/footer phrases ("Downloaded from...", page numbers, copyright, "Please turn over")
     *
     * Returns a map of `pageNumber -> (headerBottomFraction, footerTopFraction)`.
     */
    fun computeRepeatingHeaderFooterBands(doc: ExtractedPaperDocument): Map<Int, Pair<Float, Float>> {
        if (doc.pages.isEmpty()) return emptyMap()
        val pageCount = doc.pages.size
        val repeatThreshold = when {
            pageCount <= 1 -> Int.MAX_VALUE
            pageCount <= 4 -> 2
            else -> max(3, (pageCount * 0.4f).toInt())
        }

        // Count how many distinct pages each (normalizedText, 5%-vertical-bucket) appears on
        val pagesPerSignature = HashMap<Pair<String, Int>, MutableSet<Int>>()
        for (page in doc.pages) {
            for (line in page.lines) {
                if (line.bottom > 0.14f && line.top < 0.86f) continue
                if (isProtectedHeadingOrMark(line)) continue
                val key = normalizeRepeatingJunkKey(line.text)
                if (key.isEmpty()) continue
                val bucket = (line.top * 20f).toInt().coerceIn(0, 19)
                pagesPerSignature.getOrPut(key to bucket) { mutableSetOf() }.add(page.pageNumber)
            }
        }

        fun isHeaderFooterJunk(line: PaperTextLine): Boolean {
            if (isProtectedHeadingOrMark(line)) return false
            val text = line.text.trim()
            if (text.isEmpty()) return false
            if (AiQuestionFinder.isJunkLine(text) || HEADER_FOOTER_EXTRA_JUNK_REGEX.containsMatchIn(text)) {
                return true
            }
            val key = normalizeRepeatingJunkKey(text)
            val bucket = (line.top * 20f).toInt().coerceIn(0, 19)
            val seenPages = pagesPerSignature[key to bucket]?.size ?: 0
            return seenPages >= repeatThreshold
        }

        val out = HashMap<Int, Pair<Float, Float>>(doc.pages.size)
        for (page in doc.pages) {
            val sortedLines = page.lines.sortedBy { it.top }
            var headerBottom = 0f
            for (line in sortedLines) {
                if (line.bottom <= 0.16f && isHeaderFooterJunk(line)) {
                    headerBottom = max(headerBottom, line.bottom)
                } else if (line.top > 0.16f) {
                    break
                } else if (!isHeaderFooterJunk(line)) {
                    break
                }
            }
            var footerTop = 1f
            for (line in sortedLines.asReversed()) {
                if (line.top >= 0.84f && isHeaderFooterJunk(line)) {
                    footerTop = min(footerTop, line.top)
                } else if (line.bottom < 0.84f) {
                    break
                } else if (!isHeaderFooterJunk(line)) {
                    break
                }
            }
            out[page.pageNumber] = headerBottom.coerceIn(0f, 0.18f) to footerTop.coerceIn(0.82f, 1f)
        }
        return out
    }

    /**
     * Computes smart on-device outer trim fractions for an AI cut (question or memo) using:
     * 1. Known text/OCR line positions and visual regions (diagrams/tables)
     * 2. Repeating header & footer junk band detection across the document
     * 3. [com.example.data.util.ImageProcessingUtils.computeTrimBounds] (dark pixels only,
     *    12px safety margin, ignoring light grey watermarks, preserving "[10]" marks and internal gaps)
     *
     * Returns combined-strand `(topTrimFraction, bottomTrimFraction)` matching `VerticalTrimPreview`.
     * When trimming would remove real content or looks uncertain, returns untrimmed `(0f, 1f)`
     * with `isUncertain = true` and `uncertainReason = "Check trim"`.
     */
    fun computeSmartStrandTrim(
        renderer: DocumentRenderer,
        doc: ExtractedPaperDocument,
        startPage: Int,
        endPage: Int,
        startYFraction: Float,
        endYFraction: Float,
        startLineId: String?,
        nextLineId: String?,
        paddingPx: Int = 12,
        gapPx: Int = 4,
        maxWidthPx: Int = 1400
    ): SmartStrandTrimResult {
        val safeStart = startPage.coerceIn(1, renderer.pageCount.coerceAtLeast(1))
        val safeEnd = endPage.coerceIn(safeStart, renderer.pageCount.coerceAtLeast(1))
        val headerFooterBands = computeRepeatingHeaderFooterBands(doc)
        val pagesByNum = doc.pages.associateBy { it.pageNumber }

        val startLine = startLineId?.let { doc.lineById[it] }
        val nextLine = nextLineId?.let { doc.lineById[it] }

        // Gather protected bands (non-junk question text lines + visual regions) for a given page
        fun protectedBandsForPage(pageNum: Int, minY: Float, maxY: Float): List<com.example.data.util.ImageProcessingUtils.PageBand> {
            val pageText = pagesByNum[pageNum] ?: return emptyList()
            val (hdrBottom, ftrTop) = headerFooterBands[pageNum] ?: (0f to 1f)
            val bands = mutableListOf<com.example.data.util.ImageProcessingUtils.PageBand>()

            for (line in pageText.lines) {
                // Skip header/footer junk unless it looks like a heading or mark
                if (!isProtectedHeadingOrMark(line) && (line.bottom <= hdrBottom + 0.002f || line.top >= ftrTop - 0.002f)) {
                    continue
                }
                if (startLine != null && line.page == startLine.page && line.lineNumber < startLine.lineNumber) {
                    continue
                }
                if (nextLine != null && line.page == nextLine.page && line.lineNumber >= nextLine.lineNumber) {
                    continue
                }
                if (line.bottom <= minY || line.top >= maxY - 0.002f) {
                    continue
                }
                bands.add(com.example.data.util.ImageProcessingUtils.PageBand(line.top, line.bottom))
            }
            for (region in pageText.visualRegionsY) {
                if (region.isFullPageBackground) continue
                if (region.bottom <= minY || region.top >= maxY - 0.002f) continue
                if (region.bottom <= hdrBottom + 0.002f || region.top >= ftrTop - 0.002f) continue
                bands.add(
                    com.example.data.util.ImageProcessingUtils.PageBand(
                        top = max(region.top, minY),
                        bottom = min(region.bottom, maxY)
                    )
                )
            }
            return bands
        }

        val firstPageMinY = if (startLine != null && startLine.page == safeStart) {
            min(startYFraction.coerceIn(0f, 0.985f), startLine.top.coerceIn(0f, 0.985f))
        } else {
            startYFraction.coerceIn(0f, 0.985f)
        }
        val lastPageMaxY = if (nextLine != null && nextLine.page == safeEnd) {
            val stopTop = nextLine.top.coerceIn(0.015f, 1f)
            if (endYFraction > 0.015f && endYFraction < 0.999f) min(endYFraction, stopTop) else stopTop
        } else {
            endYFraction.coerceIn(0.015f, 1f)
        }

        val (firstHdrBottom, firstFtrTop) = headerFooterBands[safeStart] ?: (0f to 1f)
        val (lastHdrBottom, lastFtrTop) = headerFooterBands[safeEnd] ?: (0f to 1f)

        val firstPageBmp = renderer.renderPageForStitching(safeStart - 1)
        if (firstPageBmp == null) {
            val fallbackStartY = max(firstPageMinY, firstHdrBottom).coerceIn(0f, 0.985f)
            val fallbackEndY = min(lastPageMaxY, lastFtrTop).coerceIn(0.015f, 1f)
            val safeEndY = if (safeStart == safeEnd && fallbackEndY <= fallbackStartY + 0.01f) {
                lastPageMaxY.coerceIn((fallbackStartY + 0.01f).coerceAtMost(1f), 1f)
            } else {
                fallbackEndY
            }
            val (strandTop, strandBottom) = computeCombinedStrandTrimFractions(
                renderer = renderer,
                startPage = safeStart,
                endPage = safeEnd,
                startYFraction = fallbackStartY,
                endYFraction = safeEndY,
                gapPx = gapPx,
                maxWidthPx = maxWidthPx
            )
            return SmartStrandTrimResult(
                topTrimFraction = strandTop,
                bottomTrimFraction = strandBottom,
                firstPageStartYFraction = fallbackStartY,
                lastPageEndYFraction = safeEndY,
                isUncertain = false,
                uncertainReason = null
            )
        }

        var lastPageBmp: Bitmap? = null
        return try {
            val isSinglePage = safeStart == safeEnd
            val firstBounds = com.example.data.util.ImageProcessingUtils.computeTrimBounds(
                source = firstPageBmp,
                paddingPx = paddingPx,
                minAllowedTopFraction = firstPageMinY,
                maxAllowedBottomFraction = if (isSinglePage) lastPageMaxY else 1f,
                excludedHeaderBottomFraction = firstHdrBottom,
                excludedFooterTopFraction = if (isSinglePage) lastFtrTop else firstFtrTop,
                protectedBands = protectedBandsForPage(
                    safeStart,
                    minY = max(firstPageMinY, firstHdrBottom),
                    maxY = if (isSinglePage) min(lastPageMaxY, lastFtrTop) else firstFtrTop
                ),
                enforceSafetyCheck = true
            )

            if (firstBounds.isUncertain) {
                return SmartStrandTrimResult(
                    topTrimFraction = 0f,
                    bottomTrimFraction = 1f,
                    firstPageStartYFraction = 0f,
                    lastPageEndYFraction = 1f,
                    isUncertain = true,
                    uncertainReason = firstBounds.uncertainReason ?: "Check trim"
                )
            }

            val refinedStartY = firstBounds.topFraction
            val refinedEndY = if (isSinglePage) {
                firstBounds.bottomFraction
            } else {
                lastPageBmp = renderer.renderPageForStitching(safeEnd - 1)
                val endBmp = lastPageBmp
                if (endBmp == null) {
                    min(lastPageMaxY, lastFtrTop).coerceIn(0.015f, 1f)
                } else {
                val lastBounds = com.example.data.util.ImageProcessingUtils.computeTrimBounds(
                    source = endBmp,
                    paddingPx = paddingPx,
                    minAllowedTopFraction = lastHdrBottom,
                    maxAllowedBottomFraction = lastPageMaxY,
                    excludedHeaderBottomFraction = lastHdrBottom,
                    excludedFooterTopFraction = lastFtrTop,
                    protectedBands = protectedBandsForPage(
                        safeEnd,
                        minY = lastHdrBottom,
                        maxY = min(lastPageMaxY, lastFtrTop)
                    ),
                    enforceSafetyCheck = true
                )
                if (lastBounds.isUncertain) {
                    return SmartStrandTrimResult(
                        topTrimFraction = 0f,
                        bottomTrimFraction = 1f,
                        firstPageStartYFraction = 0f,
                        lastPageEndYFraction = 1f,
                        isUncertain = true,
                        uncertainReason = lastBounds.uncertainReason ?: "Check trim"
                    )
                }
                    lastBounds.bottomFraction
                }
            }

            val (strandTop, strandBottom) = computeCombinedStrandTrimFractions(
                renderer = renderer,
                startPage = safeStart,
                endPage = safeEnd,
                startYFraction = refinedStartY,
                endYFraction = refinedEndY,
                gapPx = gapPx,
                maxWidthPx = maxWidthPx
            )
            SmartStrandTrimResult(
                topTrimFraction = strandTop,
                bottomTrimFraction = strandBottom,
                firstPageStartYFraction = refinedStartY,
                lastPageEndYFraction = refinedEndY,
                isUncertain = false,
                uncertainReason = null
            )
        } finally {
            if (!firstPageBmp.isRecycled) firstPageBmp.recycle()
            if (lastPageBmp != null && !lastPageBmp!!.isRecycled) lastPageBmp!!.recycle()
        }
    }

    private fun detectPageVisualRegions(pdPage: PDPage): List<VisualRegionY> {
        val box = pdPage.cropBox ?: pdPage.mediaBox ?: return emptyList()
        val pageW = box.width.takeIf { it > 0f } ?: return emptyList()
        val pageH = box.height.takeIf { it > 0f } ?: return emptyList()
        val originX = box.lowerLeftX
        val originY = box.lowerLeftY
        val rot = ((pdPage.rotation % 360) + 360) % 360
        val collected = mutableListOf<VisualRegionY>()
        val hBars = mutableListOf<VisualRegionY>()

        val engine = object : PDFGraphicsStreamEngine(pdPage) {
            private var pathMinX = Float.POSITIVE_INFINITY
            private var pathMaxX = Float.NEGATIVE_INFINITY
            private var pathMinY = Float.POSITIVE_INFINITY
            private var pathMaxY = Float.NEGATIVE_INFINITY
            private var curX = 0f
            private var curY = 0f
            private var hasPathPoint = false

            private fun resetPathBounds() {
                pathMinX = Float.POSITIVE_INFINITY
                pathMaxX = Float.NEGATIVE_INFINITY
                pathMinY = Float.POSITIVE_INFINITY
                pathMaxY = Float.NEGATIVE_INFINITY
                hasPathPoint = false
            }

            private fun recordPoint(x: Float, y: Float) {
                val p = transformedPoint(x, y)
                if (p.x < pathMinX) pathMinX = p.x
                if (p.x > pathMaxX) pathMaxX = p.x
                if (p.y < pathMinY) pathMinY = p.y
                if (p.y > pathMaxY) pathMaxY = p.y
                hasPathPoint = true
            }

            private fun addNormalizedBox(minX: Float, maxX: Float, minY: Float, maxY: Float, isImage: Boolean) {
                val wPt = (maxX - minX).coerceAtLeast(0f)
                val hPt = (maxY - minY).coerceAtLeast(0f)
                val topFracRaw: Float
                val bottomFracRaw: Float
                val effW: Float
                val effH: Float
                when (rot) {
                    90 -> {
                        topFracRaw = ((minX - originX) / pageW).coerceIn(0f, 1f)
                        bottomFracRaw = ((maxX - originX) / pageW).coerceIn(0f, 1f)
                        effW = hPt
                        effH = wPt
                    }
                    180 -> {
                        topFracRaw = ((minY - originY) / pageH).coerceIn(0f, 1f)
                        bottomFracRaw = ((maxY - originY) / pageH).coerceIn(0f, 1f)
                        effW = wPt
                        effH = hPt
                    }
                    270 -> {
                        topFracRaw = (1f - (maxX - originX) / pageW).coerceIn(0f, 1f)
                        bottomFracRaw = (1f - (minX - originX) / pageW).coerceIn(0f, 1f)
                        effW = hPt
                        effH = wPt
                    }
                    else -> {
                        topFracRaw = (1f - (maxY - originY) / pageH).coerceIn(0f, 1f)
                        bottomFracRaw = (1f - (minY - originY) / pageH).coerceIn(0f, 1f)
                        effW = wPt
                        effH = hPt
                    }
                }
                val topFrac = min(topFracRaw, bottomFracRaw)
                val bottomFrac = max(topFracRaw, bottomFracRaw)

                val effPageW = if (rot == 90 || rot == 270) pageH else pageW
                val effPageH = if (rot == 90 || rot == 270) pageW else pageH

                if (isImage) {
                    if (bottomFrac <= topFrac || effW < 28f || effH < 28f) return
                    val isFullBg = effW >= effPageW * 0.88f && effH >= effPageH * 0.88f
                    if (!isFullBg && (bottomFrac <= 0.06f || topFrac >= 0.94f)) return
                    collected.add(VisualRegionY(topFrac, bottomFrac, isFullPageBackground = isFullBg))
                } else {
                    if (effW >= effPageW * 0.94f && effH >= effPageH * 0.94f) return
                    if (bottomFrac <= 0.06f || topFrac >= 0.94f) return
                    when {
                        // 2D shape, box, curve, diagonal figure, or table cell
                        effW >= 18f && effH >= 8f -> {
                            collected.add(VisualRegionY(topFrac, bottomFrac, isFullPageBackground = false))
                        }
                        // Vertical bar / graph axis / table column border (>= 24pt tall)
                        effH >= 24f -> {
                            collected.add(VisualRegionY(topFrac, bottomFrac, isFullPageBackground = false))
                        }
                        // Horizontal table rule (>= 40pt wide inside main content body)
                        effW >= 40f && topFrac >= 0.09f && bottomFrac <= 0.91f -> {
                            hBars.add(VisualRegionY(topFrac, max(bottomFrac, topFrac + 0.002f)))
                        }
                    }
                }
            }

            override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
                for (p in listOf(p0, p1, p2, p3)) {
                    if (p.x < pathMinX) pathMinX = p.x
                    if (p.x > pathMaxX) pathMaxX = p.x
                    if (p.y < pathMinY) pathMinY = p.y
                    if (p.y > pathMaxY) pathMaxY = p.y
                    hasPathPoint = true
                }
                curX = p0.x
                curY = p0.y
            }

            override fun drawImage(pdImage: PDImage) {
                val ctm = graphicsState.currentTransformationMatrix
                val pts = listOf(
                    ctm.transformPoint(0f, 0f),
                    ctm.transformPoint(1f, 0f),
                    ctm.transformPoint(0f, 1f),
                    ctm.transformPoint(1f, 1f)
                )
                val minX = pts.minOf { it.x }
                val maxX = pts.maxOf { it.x }
                val minY = pts.minOf { it.y }
                val maxY = pts.maxOf { it.y }
                addNormalizedBox(minX, maxX, minY, maxY, isImage = true)
            }

            override fun clip(windingRule: Path.FillType) {}

            override fun moveTo(x: Float, y: Float) {
                val p = transformedPoint(x, y)
                curX = p.x
                curY = p.y
                recordPoint(x, y)
            }

            override fun lineTo(x: Float, y: Float) {
                val p = transformedPoint(x, y)
                curX = p.x
                curY = p.y
                recordPoint(x, y)
            }

            override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
                recordPoint(x1, y1)
                recordPoint(x2, y2)
                recordPoint(x3, y3)
                val p = transformedPoint(x3, y3)
                curX = p.x
                curY = p.y
            }

            override fun getCurrentPoint(): PointF = PointF(curX, curY)

            override fun closePath() {}

            override fun endPath() {
                resetPathBounds()
            }

            override fun strokePath() {
                if (hasPathPoint) {
                    addNormalizedBox(pathMinX, pathMaxX, pathMinY, pathMaxY, isImage = false)
                }
                resetPathBounds()
            }

            override fun fillPath(windingRule: Path.FillType) {
                if (hasPathPoint) {
                    addNormalizedBox(pathMinX, pathMaxX, pathMinY, pathMaxY, isImage = false)
                }
                resetPathBounds()
            }

            override fun fillAndStrokePath(windingRule: Path.FillType) {
                if (hasPathPoint) {
                    addNormalizedBox(pathMinX, pathMaxX, pathMinY, pathMaxY, isImage = false)
                }
                resetPathBounds()
            }

            override fun shadingFill(shadingName: COSName) {}
        }

        runCatching { engine.processPage(pdPage) }
        if (hBars.size >= 2) {
            val minT = hBars.minOf { it.top }
            val maxB = hBars.maxOf { it.bottom }
            if (maxB - minT >= 0.015f) {
                collected.add(VisualRegionY(minT, maxB, isFullPageBackground = false))
            }
        }
        if (collected.isEmpty()) return emptyList()

        // Merge overlapping regions per isFullPageBackground flag to keep cache compact
        val merged = mutableListOf<VisualRegionY>()
        val fullPages = collected.filter { it.isFullPageBackground }
        if (fullPages.isNotEmpty()) {
            merged.add(VisualRegionY(0f, 1f, isFullPageBackground = true))
        }
        val contentRegions = collected
            .filter { !it.isFullPageBackground }
            .sortedBy { it.top }
        for (reg in contentRegions) {
            val last = merged.lastOrNull { !it.isFullPageBackground }
            if (last == null || reg.top > last.bottom + 0.01f) {
                merged.add(reg)
            } else {
                val idx = merged.indexOfLast { !it.isFullPageBackground }
                merged[idx] = last.copy(bottom = max(last.bottom, reg.bottom))
            }
        }
        return merged
    }

    private fun encodePagesJson(pages: List<PaperPageText>, readDurationMs: Long = 0L): String {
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
            val visualsArr = JSONArray()
            for (vis in page.visualRegionsY) {
                visualsArr.put(
                    JSONObject().apply {
                        put("top", vis.top.toDouble())
                        put("bottom", vis.bottom.toDouble())
                        put("fullBg", vis.isFullPageBackground)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("pageNumber", page.pageNumber)
                    put("usedOcr", page.usedOcr)
                    put("ocrEngine", page.ocrEngine)
                    put("lines", linesArr)
                    if (visualsArr.length() > 0) {
                        put("visuals", visualsArr)
                    }
                }
            )
        }
        return JSONObject().apply {
            put("v", EXTRACTION_CACHE_VERSION)
            put("readDurationMs", readDurationMs)
            put("pages", arr)
        }.toString()
    }

    private fun decodeCachedPagesJson(entity: AiCachedDocumentEntity): ExtractedPaperDocument? {
        return runCatching {
            val raw = entity.pagesJson.trimStart()
            if (!raw.startsWith("{")) {
                // Legacy v1 array cache before watermark/reading-order fix -> force re-read.
                return null
            }
            val wrapper = JSONObject(raw)
            if (wrapper.optInt("v", 1) < EXTRACTION_CACHE_VERSION) {
                return null
            }
            val readDurationMs = wrapper.optLong("readDurationMs", 0L)
            val arr = wrapper.optJSONArray("pages") ?: return null
            val pages = ArrayList<PaperPageText>(arr.length())
            val lineMap = LinkedHashMap<String, PaperTextLine>()
            for (i in 0 until arr.length()) {
                val pageObj = arr.getJSONObject(i)
                val pageNum = pageObj.getInt("pageNumber")
                val usedOcr = pageObj.optBoolean("usedOcr", false)
                val defaultEngine = if (usedOcr) OCR_ENGINE_MLKIT else OCR_ENGINE_TEXT
                val ocrEngine = pageObj.optString("ocrEngine", defaultEngine).ifBlank { defaultEngine }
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
                val visualsArr = pageObj.optJSONArray("visuals")
                val visuals = if (visualsArr != null) {
                    ArrayList<VisualRegionY>(visualsArr.length()).apply {
                        for (k in 0 until visualsArr.length()) {
                            val vObj = visualsArr.getJSONObject(k)
                            add(
                                VisualRegionY(
                                    top = vObj.getDouble("top").toFloat(),
                                    bottom = vObj.getDouble("bottom").toFloat(),
                                    isFullPageBackground = vObj.optBoolean("fullBg", false)
                                )
                            )
                        }
                    }
                } else {
                    emptyList()
                }
                pages.add(
                    PaperPageText(
                        pageNumber = pageNum,
                        usedOcr = usedOcr,
                        lines = lines,
                        visualRegionsY = visuals,
                        ocrEngine = ocrEngine
                    )
                )
            }
            ExtractedPaperDocument(
                contentHash = entity.contentHash,
                isPdf = entity.isPdf,
                pageCount = entity.pageCount,
                usedOcr = entity.usedOcr,
                pages = pages,
                lineById = lineMap,
                readDurationMs = readDurationMs
            )
        }.getOrNull()
    }
}

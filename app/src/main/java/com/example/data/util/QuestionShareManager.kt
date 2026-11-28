package com.example.data.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.TopicEntity
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

enum class QuestionShareOption(val label: String, val subtitle: String) {
    QUESTION_IMAGE("Question image", "Share original image without recompression"),
    ANSWER_IMAGE("Answer image", "Share original answer image without recompression"),
    BOTH_AS_PDF("Both as a PDF", "Combine question and answer into one shareable PDF")
}

enum class PdfExportContent(val label: String) {
    QUESTIONS("Questions"),
    MEMOS("Memos"),
    BOTH("Both")
}

enum class PdfExportOrder(val label: String, val previewText: String) {
    EACH_THEN_MEMO(
        label = "Each question, then its memo",
        previewText = "Q1  >  Memo 1  >  Q2  >  Memo 2 ..."
    ),
    ALL_QUESTIONS_THEN_ALL_MEMOS(
        label = "All questions, then all memos",
        previewText = "Q1, Q2, Q3 ...  >  Memo 1, Memo 2, Memo 3 ..."
    )
}

enum class PdfExportPageSize(val label: String, val widthPx: Int, val minHeightPx: Int) {
    A4("A4", 1240, 1754),
    LETTER("Letter", 1275, 1650)
}

enum class PdfExportQuality(val label: String, val maxDim: Int) {
    SHARP("Sharp", 2048),
    SMALL("Small", 1280)
}

data class PdfExportOptions(
    val content: PdfExportContent = PdfExportContent.BOTH,
    val order: PdfExportOrder = PdfExportOrder.EACH_THEN_MEMO,
    val includeLabelsAndMarks: Boolean = true,
    val pageSize: PdfExportPageSize = PdfExportPageSize.A4,
    val quality: PdfExportQuality = PdfExportQuality.SHARP
)

data class TopicExportBundle(
    val topic: TopicEntity,
    val questionsInOrder: List<QuestionEntity>
)

sealed interface PdfExportStep {
    data class TopicDivider(val topicName: String, val questionCount: Int) : PdfExportStep
    data class QuestionPage(val question: QuestionEntity, val displayLabel: String, val topicName: String) : PdfExportStep
    data class MemoPage(val question: QuestionEntity, val displayLabel: String, val topicName: String) : PdfExportStep
}

data class PdfExportPlanSummary(
    val questionCount: Int,
    val memoCount: Int,
    val skippedNoMemoCount: Int,
    val estimatedPages: Int,
    val estimatedBytes: Long,
    val steps: List<PdfExportStep>
)

object QuestionShareManager {

    private const val TAG = "QuestionShareManager"
    private const val SHARE_PDF_DIR = "shared_pdfs"
    private const val DEFAULT_PDF_WIDTH = 1240

    fun getMimeTypeForImageFile(file: File): String {
        return when (file.extension.lowercase()) {
            "webp" -> "image/webp"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            else -> "image/*"
        }
    }

    /**
     * Resolves a FileProvider URI pointing directly to the stored image file in filesDir.
     * Zero recompression or copying occurs.
     */
    fun buildRawImageShareIntent(
        context: Context,
        imagePath: String,
        chooserTitle: String,
        shareText: String? = null
    ): Result<Intent> {
        val file = File(imagePath)
        if (!file.exists() || file.length() <= 0L) {
            return Result.failure(IllegalStateException("Image file could not be found on device."))
        }
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val mimeType = getMimeTypeForImageFile(file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!shareText.isNullOrBlank()) {
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                clipData = ClipData.newRawUri(chooserTitle, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Result.success(Intent.createChooser(sendIntent, chooserTitle))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildPdfShareIntent(
        context: Context,
        pdfFile: File,
        chooserTitle: String
    ): Result<Intent> {
        if (!pdfFile.exists() || pdfFile.length() <= 0L) {
            return Result.failure(IllegalStateException("PDF file is empty or missing."))
        }
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", pdfFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(chooserTitle, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Result.success(Intent.createChooser(sendIntent, chooserTitle))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isPdfFilePath(path: String?): Boolean =
        !path.isNullOrBlank() && path.trim().lowercase().endsWith(".pdf")

    private fun resolveShareablePdfPath(context: Context, path: String, baseName: String): Result<String> {
        val srcFile = File(path)
        if (!srcFile.exists() || srcFile.length() <= 0L) {
            return Result.failure(IllegalStateException("File is missing on device."))
        }
        if (isPdfFilePath(path)) {
            return Result.success(path)
        }
        val shareDir = File(context.cacheDir, SHARE_PDF_DIR).apply { mkdirs() }
        val safeBase = baseName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            .trim('_')
            .ifBlank { "StudyVault_Paper" }
            .take(40)
        val outFile = File(shareDir, "${safeBase}_${System.currentTimeMillis()}.pdf")
        val lowRam = DeviceCapabilityUtils.getProfile(context).lowRamMode
        return MathTextStrandRenderer.writeImageStrandToPdf(srcFile, outFile, lowRam)
            .map { it.absolutePath }
    }

    /**
     * Shares a paper or memo whether stored as PDF or a rendered WebP strand.
     */
    fun sharePaperDocumentOrStrand(
        context: Context,
        filePath: String,
        displayName: String
    ) {
        val pdfPath = resolveShareablePdfPath(context, filePath, displayName).getOrNull() ?: filePath
        NoteAttachmentManager.sharePdfAttachment(
            context = context,
            filePath = pdfPath,
            displayName = if (displayName.lowercase().endsWith(".pdf")) displayName else "$displayName.pdf"
        )
    }

    /**
     * Shares multiple paper/memo documents whether stored as PDF or rendered WebP strands.
     */
    fun sharePaperDocuments(
        context: Context,
        filePaths: List<String>,
        title: String
    ) {
        val resolvedPaths = filePaths.mapIndexedNotNull { idx, p ->
            resolveShareablePdfPath(context, p, "${title}_${idx + 1}").getOrNull()
        }
        if (resolvedPaths.isNotEmpty()) {
            NoteAttachmentManager.shareMultiplePdfAttachments(
                context = context,
                filePaths = resolvedPaths,
                title = title
            )
        }
    }

    /**
     * Builds the exact ordered sequence of steps for topic-based PDF export.
     * Follows the exact in-app topic order and in-app question order inside each topic.
     */
    fun buildTopicExportPlanSummary(
        bundles: List<TopicExportBundle>,
        options: PdfExportOptions
    ): PdfExportPlanSummary {
        val steps = mutableListOf<PdfExportStep>()
        var questionCount = 0
        var memoCount = 0
        var skippedNoMemoCount = 0
        var estimatedBytes = 0L

        val nonEmptyBundles = bundles.filter { it.questionsInOrder.isNotEmpty() }
        val showTopicDivider = nonEmptyBundles.size > 1

        fun qDisplayLabel(q: QuestionEntity, indexInTopic: Int): String =
            q.label?.takeIf { it.isNotBlank() } ?: "Question ${indexInTopic + 1}"

        fun hasQuestionImage(q: QuestionEntity): Boolean =
            !q.questionImagePath.isNullOrBlank()

        fun hasMemoImage(q: QuestionEntity): Boolean =
            !q.answerImagePath.isNullOrBlank()

        val scaleFactor = if (options.quality == PdfExportQuality.SMALL) 0.55f else 1.0f

        when (options.content) {
            PdfExportContent.QUESTIONS -> {
                nonEmptyBundles.forEach { bundle ->
                    val qs = bundle.questionsInOrder.filter(::hasQuestionImage)
                    if (qs.isEmpty()) return@forEach
                    if (showTopicDivider) {
                        steps.add(PdfExportStep.TopicDivider(bundle.topic.name, qs.size))
                    }
                    qs.forEachIndexed { idx, q ->
                        steps.add(PdfExportStep.QuestionPage(q, qDisplayLabel(q, idx), bundle.topic.name))
                        questionCount++
                        estimatedBytes += ((q.questionImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                    }
                }
            }
            PdfExportContent.MEMOS -> {
                nonEmptyBundles.forEach { bundle ->
                    val memosInTopic = bundle.questionsInOrder.filter(::hasMemoImage)
                    val missingInTopic = bundle.questionsInOrder.size - memosInTopic.size
                    skippedNoMemoCount += missingInTopic
                    if (memosInTopic.isEmpty()) return@forEach
                    if (showTopicDivider) {
                        steps.add(PdfExportStep.TopicDivider(bundle.topic.name, memosInTopic.size))
                    }
                    bundle.questionsInOrder.forEachIndexed { idx, q ->
                        if (hasMemoImage(q)) {
                            steps.add(PdfExportStep.MemoPage(q, qDisplayLabel(q, idx), bundle.topic.name))
                            memoCount++
                            estimatedBytes += ((q.answerImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                        }
                    }
                }
            }
            PdfExportContent.BOTH -> {
                when (options.order) {
                    PdfExportOrder.EACH_THEN_MEMO -> {
                        nonEmptyBundles.forEach { bundle ->
                            if (showTopicDivider) {
                                steps.add(PdfExportStep.TopicDivider(bundle.topic.name, bundle.questionsInOrder.size))
                            }
                            bundle.questionsInOrder.forEachIndexed { idx, q ->
                                val lbl = qDisplayLabel(q, idx)
                                if (hasQuestionImage(q)) {
                                    steps.add(PdfExportStep.QuestionPage(q, lbl, bundle.topic.name))
                                    questionCount++
                                    estimatedBytes += ((q.questionImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                                }
                                if (hasMemoImage(q)) {
                                    steps.add(PdfExportStep.MemoPage(q, lbl, bundle.topic.name))
                                    memoCount++
                                    estimatedBytes += ((q.answerImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                                } else {
                                    skippedNoMemoCount++
                                }
                            }
                        }
                    }
                    PdfExportOrder.ALL_QUESTIONS_THEN_ALL_MEMOS -> {
                        // Part 1: All questions in exact topic/question order
                        nonEmptyBundles.forEach { bundle ->
                            val qs = bundle.questionsInOrder.filter(::hasQuestionImage)
                            if (qs.isEmpty()) return@forEach
                            if (showTopicDivider) {
                                steps.add(PdfExportStep.TopicDivider("${bundle.topic.name} · Questions", qs.size))
                            }
                            bundle.questionsInOrder.forEachIndexed { idx, q ->
                                if (hasQuestionImage(q)) {
                                    steps.add(PdfExportStep.QuestionPage(q, qDisplayLabel(q, idx), bundle.topic.name))
                                    questionCount++
                                    estimatedBytes += ((q.questionImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                                }
                            }
                        }
                        // Part 2: All memos in identical topic/question order (skipping missing memos)
                        nonEmptyBundles.forEach { bundle ->
                            val memos = bundle.questionsInOrder.filter(::hasMemoImage)
                            skippedNoMemoCount += (bundle.questionsInOrder.size - memos.size)
                            if (memos.isEmpty()) return@forEach
                            if (showTopicDivider) {
                                steps.add(PdfExportStep.TopicDivider("${bundle.topic.name} · Memos", memos.size))
                            }
                            bundle.questionsInOrder.forEachIndexed { idx, q ->
                                if (hasMemoImage(q)) {
                                    steps.add(PdfExportStep.MemoPage(q, qDisplayLabel(q, idx), bundle.topic.name))
                                    memoCount++
                                    estimatedBytes += ((q.answerImagePath?.let { File(it).length() } ?: 0L) * scaleFactor).toLong()
                                }
                            }
                        }
                    }
                }
            }
        }

        val finalEstimatedBytes = estimatedBytes.coerceAtLeast(if (steps.isEmpty()) 0L else 512L * 1024L)
        return PdfExportPlanSummary(
            questionCount = questionCount,
            memoCount = memoCount,
            skippedNoMemoCount = skippedNoMemoCount,
            estimatedPages = steps.size,
            estimatedBytes = finalEstimatedBytes,
            steps = steps
        )
    }

    fun buildFullPapersPlanSummary(
        papers: List<PaperEntity>,
        options: PdfExportOptions
    ): Pair<Int, Long> {
        var totalPages = 0
        var totalBytes = 0L
        papers.forEach { p ->
            when (options.content) {
                PdfExportContent.QUESTIONS -> {
                    totalPages += p.pageCount
                    totalBytes += p.paperSizeBytes
                }
                PdfExportContent.MEMOS -> {
                    if (p.hasMemo()) {
                        totalPages += p.memoPageCount.coerceAtLeast(1)
                        totalBytes += p.memoSizeBytes
                    }
                }
                PdfExportContent.BOTH -> {
                    totalPages += p.pageCount
                    totalBytes += p.paperSizeBytes
                    if (p.hasMemo()) {
                        totalPages += p.memoPageCount.coerceAtLeast(1)
                        totalBytes += p.memoSizeBytes
                    }
                }
            }
        }
        return Pair(totalPages, totalBytes)
    }

    fun writeTopicsExportPdfToUri(
        context: Context,
        subjectName: String,
        bundles: List<TopicExportBundle>,
        options: PdfExportOptions,
        destinationUri: Uri
    ): Result<PdfExportPlanSummary> {
        val plan = buildTopicExportPlanSummary(bundles, options)
        if (plan.steps.isEmpty()) {
            return Result.failure(IllegalStateException("No matching question or memo pages to export."))
        }
        val spaceCheck = StorageManager.checkFreeSpace(context, plan.estimatedBytes)
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(InsufficientStorageException(spaceCheck))
        }

        val shareDir = File(context.cacheDir, SHARE_PDF_DIR).apply { mkdirs() }
        val outFile = File(shareDir, "Export_${System.currentTimeMillis()}.pdf")

        return try {
            val buildResult = writePlanToPdfFile(context, subjectName, plan, options, outFile)
            buildResult.getOrElse { return Result.failure(it) }
            val out = context.contentResolver.openOutputStream(destinationUri)
                ?: return Result.failure(IllegalStateException("Could not open export destination."))
            out.use { outputStream ->
                outFile.inputStream().use { it.copyTo(outputStream) }
                outputStream.flush()
            }
            Result.success(plan)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { outFile.delete() }
        }
    }

    fun writeFullPapersPdfToUri(
        context: Context,
        papersInOrder: List<PaperEntity>,
        options: PdfExportOptions,
        destinationUri: Uri
    ): Result<Int> {
        if (papersInOrder.isEmpty()) {
            return Result.failure(IllegalStateException("No full papers selected to export."))
        }
        val (_, estimatedBytes) = buildFullPapersPlanSummary(papersInOrder, options)
        val spaceCheck = StorageManager.checkFreeSpace(context, estimatedBytes.coerceAtLeast(512L * 1024L))
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(InsufficientStorageException(spaceCheck))
        }

        val shareDir = File(context.cacheDir, SHARE_PDF_DIR).apply { mkdirs() }
        val outFile = File(shareDir, "Papers_Export_${System.currentTimeMillis()}.pdf")
        val pdfDocument = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var pageNum = 1

        fun appendPdfFile(path: String) {
            val file = File(path)
            if (!file.exists() || file.length() <= 0L) return
            if (!isPdfFilePath(path)) {
                val profile = DeviceCapabilityUtils.getProfile(context)
                val maxDim = if (options.quality == PdfExportQuality.SMALL) 1280 else options.quality.maxDim
                val bmp = decodeBitmapForPdf(file, profile, maxDim) ?: return
                try {
                    val targetW = if (options.quality == PdfExportQuality.SMALL) 1040 else options.pageSize.widthPx
                    val targetH = ((bmp.height.toFloat() / bmp.width.coerceAtLeast(1)) * targetW)
                        .roundToInt().coerceAtLeast(240)
                    val pageInfo = PdfDocument.PageInfo.Builder(targetW, targetH, pageNum++).create()
                    val outPage = pdfDocument.startPage(pageInfo)
                    outPage.canvas.drawColor(Color.WHITE)
                    outPage.canvas.drawBitmap(
                        bmp,
                        Rect(0, 0, bmp.width, bmp.height),
                        Rect(0, 0, targetW, targetH),
                        paint
                    )
                    pdfDocument.finishPage(outPage)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                return
            }
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val maxW = if (options.quality == PdfExportQuality.SMALL) 1040 else options.pageSize.widthPx
                    for (idx in 0 until renderer.pageCount) {
                        renderer.openPage(idx).use { page ->
                            val targetW = maxW
                            val targetH = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetW)
                                .roundToInt().coerceAtLeast(240)
                            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            try {
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val pageInfo = PdfDocument.PageInfo.Builder(targetW, targetH, pageNum++).create()
                                val outPage = pdfDocument.startPage(pageInfo)
                                outPage.canvas.drawColor(Color.WHITE)
                                outPage.canvas.drawBitmap(bmp, 0f, 0f, paint)
                                pdfDocument.finishPage(outPage)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
            }
        }

        return try {
            // Order: Paper 1, its memo, Paper 2, its memo (or filtered content)
            papersInOrder.forEach { paper ->
                if (options.content != PdfExportContent.MEMOS) {
                    appendPdfFile(paper.paperPdfPath)
                }
                if (options.content != PdfExportContent.QUESTIONS && !paper.memoPdfPath.isNullOrBlank()) {
                    appendPdfFile(paper.memoPdfPath)
                }
            }
            if (pageNum == 1) {
                return Result.failure(IllegalStateException("No readable PDF pages were found."))
            }
            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.fd.sync()
            }
            val out = context.contentResolver.openOutputStream(destinationUri)
                ?: return Result.failure(IllegalStateException("Could not open export destination."))
            out.use { outputStream ->
                outFile.inputStream().use { it.copyTo(outputStream) }
                outputStream.flush()
            }
            Result.success(pageNum - 1)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { pdfDocument.close() }
            runCatching { outFile.delete() }
        }
    }

    /**
     * Creates a shareable PDF in cache/shared_pdfs containing the selected [questions] (each question
     * followed by its answer if present). Stored WebP/image files on disk are never modified or recompressed.
     */
    fun generateQuestionsPdf(
        context: Context,
        questions: List<QuestionEntity>,
        titleHint: String = "StudyVault_Questions"
    ): Result<File> {
        if (questions.isEmpty()) {
            return Result.failure(IllegalArgumentException("No questions selected to export."))
        }

        val shareDir = File(context.cacheDir, SHARE_PDF_DIR)
        if (!shareDir.exists()) shareDir.mkdirs()
        shareDir.listFiles()
            ?.filter { System.currentTimeMillis() - it.lastModified() > 24L * 60L * 60L * 1000L }
            ?.forEach { runCatching { it.delete() } }

        val safeBase = titleHint
            .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            .trim('_')
            .ifBlank { "StudyVault_Questions" }
            .take(40)
        val outFile = File(shareDir, "${safeBase}_${System.currentTimeMillis()}.pdf")

        return writeQuestionsPdfInternal(context, questions, outFile)
            .also { res ->
                if (res.isFailure) runCatching { outFile.delete() }
            }
    }

    fun writeQuestionsPdfToUri(
        context: Context,
        questions: List<QuestionEntity>,
        destinationUri: Uri
    ): Result<Unit> {
        val tempPdf = generateQuestionsPdf(context, questions, titleHint = "StudyVault_Export")
            .getOrElse { return Result.failure(it) }
        return try {
            val out = context.contentResolver.openOutputStream(destinationUri)
                ?: return Result.failure(IllegalStateException("Could not open export destination."))
            out.use { outputStream ->
                tempPdf.inputStream().use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
                outputStream.flush()
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            runCatching { tempPdf.delete() }
        }
    }

    fun estimatePdfFreeSpace(
        context: Context,
        questions: List<QuestionEntity>
    ): LowStorageCheckResult {
        val estimatedSourceBytes = questions.sumOf { q ->
            val qLen = q.questionImagePath?.let { File(it).length() } ?: 0L
            val aLen = q.answerImagePath?.let { File(it).length() } ?: 0L
            qLen + aLen
        }.coerceAtLeast(512L * 1024L)
        return StorageManager.checkFreeSpace(context, estimatedSourceBytes)
    }

    private fun writePlanToPdfFile(
        context: Context,
        subjectName: String,
        plan: PdfExportPlanSummary,
        options: PdfExportOptions,
        outFile: File
    ): Result<File> {
        val profile = DeviceCapabilityUtils.getProfile(context)
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var addedAnyPage = false

        val dividerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 48, 44)
            textSize = 48f
            isFakeBoldText = true
        }
        val dividerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            textSize = 26f
            isFakeBoldText = true
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            textSize = 28f
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(82, 98, 95)
            textSize = 20f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val pageWidth = options.pageSize.widthPx
        val margin = 42
        val availWidth = pageWidth - margin * 2
        val maxDimOverride = if (profile.lowRamMode) minOf(profile.lowRamMode.let { 1280 }, options.quality.maxDim) else options.quality.maxDim

        try {
            plan.steps.forEach { step ->
                when (step) {
                    is PdfExportStep.TopicDivider -> {
                        val pageHeight = options.pageSize.minHeightPx
                        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber++).create()
                        val page = pdfDocument.startPage(pageInfo)
                        val canvas = page.canvas
                        canvas.drawColor(Color.WHITE)
                        canvas.drawText(subjectName.uppercase(), margin.toFloat(), pageHeight * 0.42f - 46f, dividerSubPaint)
                        canvas.drawText(step.topicName, margin.toFloat(), pageHeight * 0.42f + 12f, dividerTitlePaint)
                        canvas.drawText(
                            "${step.questionCount} ${if (step.questionCount == 1) "item" else "items"}",
                            margin.toFloat(),
                            pageHeight * 0.42f + 60f,
                            subPaint
                        )
                        pdfDocument.finishPage(page)
                        addedAnyPage = true
                    }
                    is PdfExportStep.QuestionPage -> {
                        val filePath = step.question.questionImagePath ?: return@forEach
                        val imageFile = File(filePath)
                        if (!imageFile.exists() || imageFile.length() <= 0L) return@forEach
                        val bmp = decodeBitmapForPdf(imageFile, profile, maxDimOverride) ?: return@forEach
                        try {
                            val headerHeight = if (options.includeLabelsAndMarks) 92 else 0
                            val scaledHeight = (bmp.height.toFloat() * availWidth / bmp.width.coerceAtLeast(1).toFloat())
                                .roundToInt().coerceAtLeast(1)
                            val pageHeight = maxOf(options.pageSize.minHeightPx / 2, headerHeight + scaledHeight + margin * 2)
                            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber++).create()
                            val page = pdfDocument.startPage(pageInfo)
                            val canvas = page.canvas
                            canvas.drawColor(Color.WHITE)

                            if (options.includeLabelsAndMarks) {
                                val title = "${step.displayLabel} · Question"
                                val metaParts = buildList {
                                    add(step.topicName)
                                    step.question.formattedPaperTag()?.let { add(it) }
                                    step.question.marks?.let { add("$it ${if (it == 1) "mark" else "marks"}") }
                                }.joinToString(" · ")
                                canvas.drawText(title, margin.toFloat(), margin + 28f, headerPaint)
                                canvas.drawText(metaParts, margin.toFloat(), margin + 58f, subPaint)
                            }
                            val top = margin + (if (options.includeLabelsAndMarks) headerHeight - 12 else 0)
                            canvas.drawBitmap(
                                bmp,
                                Rect(0, 0, bmp.width, bmp.height),
                                Rect(margin, top, margin + availWidth, top + scaledHeight),
                                bitmapPaint
                            )
                            pdfDocument.finishPage(page)
                            addedAnyPage = true
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                    is PdfExportStep.MemoPage -> {
                        val filePath = step.question.answerImagePath ?: return@forEach
                        val imageFile = File(filePath)
                        if (!imageFile.exists() || imageFile.length() <= 0L) return@forEach
                        val bmp = decodeBitmapForPdf(imageFile, profile, maxDimOverride) ?: return@forEach
                        try {
                            val headerHeight = if (options.includeLabelsAndMarks) 92 else 0
                            val scaledHeight = (bmp.height.toFloat() * availWidth / bmp.width.coerceAtLeast(1).toFloat())
                                .roundToInt().coerceAtLeast(1)
                            val pageHeight = maxOf(options.pageSize.minHeightPx / 2, headerHeight + scaledHeight + margin * 2)
                            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber++).create()
                            val page = pdfDocument.startPage(pageInfo)
                            val canvas = page.canvas
                            canvas.drawColor(Color.WHITE)

                            if (options.includeLabelsAndMarks) {
                                val title = "Memo · ${step.displayLabel}"
                                val metaParts = buildList {
                                    add(step.topicName)
                                    step.question.formattedPaperTag()?.let { add(it) }
                                    step.question.marks?.let { add("$it ${if (it == 1) "mark" else "marks"}") }
                                }.joinToString(" · ")
                                canvas.drawText(title, margin.toFloat(), margin + 28f, headerPaint)
                                canvas.drawText(metaParts, margin.toFloat(), margin + 58f, subPaint)
                            }
                            val top = margin + (if (options.includeLabelsAndMarks) headerHeight - 12 else 0)
                            canvas.drawBitmap(
                                bmp,
                                Rect(0, 0, bmp.width, bmp.height),
                                Rect(margin, top, margin + availWidth, top + scaledHeight),
                                bitmapPaint
                            )
                            pdfDocument.finishPage(page)
                            addedAnyPage = true
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }

            if (!addedAnyPage) {
                return Result.failure(IllegalStateException("No question or answer images were available to build a PDF."))
            }

            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.fd.sync()
            }
            return Result.success(outFile)
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OutOfMemoryError building PDF", oom)
            return Result.failure(IllegalStateException("Not enough memory to create this PDF on your device. Try exporting fewer topics at once."))
        } catch (t: Throwable) {
            Log.e(TAG, "Failed generating PDF", t)
            return Result.failure(t)
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    private fun writeQuestionsPdfInternal(
        context: Context,
        questions: List<QuestionEntity>,
        outFile: File
    ): Result<File> {
        val spaceCheck = estimatePdfFreeSpace(context, questions)
        if (!spaceCheck.hasEnoughSpace) {
            return Result.failure(InsufficientStorageException(spaceCheck))
        }

        val profile = DeviceCapabilityUtils.getProfile(context)
        val pdfDocument = PdfDocument()
        var pageNumber = 1
        var addedAnyPage = false

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            textSize = 28f
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 20f
        }
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        try {
            questions.forEachIndexed { index, q ->
                val label = q.label?.takeIf { it.isNotBlank() } ?: "Question ${index + 1}"
                val metaParts = buildList {
                    q.formattedPaperTag()?.let { add(it) }
                    q.marks?.let { add("$it ${if (it == 1) "mark" else "marks"}") }
                }.joinToString(" · ")

                val entries = buildList {
                    q.questionImagePath?.takeIf { it.isNotBlank() }?.let {
                        add(Triple("Question: $label", metaParts, File(it)))
                    }
                    q.answerImagePath?.takeIf { it.isNotBlank() }?.let {
                        add(Triple("Answer: $label", metaParts, File(it)))
                    }
                }

                entries.forEach { (title, subtitle, imageFile) ->
                    if (!imageFile.exists() || imageFile.length() <= 0L) return@forEach
                    val bmp = decodeBitmapForPdf(imageFile, profile) ?: return@forEach
                    try {
                        val headerHeight = if (subtitle.isNotBlank()) 92 else 64
                        val margin = 36
                        val pageWidth = DEFAULT_PDF_WIDTH
                        val availWidth = pageWidth - margin * 2
                        val scaledHeight = (bmp.height.toFloat() * availWidth / bmp.width.coerceAtLeast(1).toFloat())
                            .roundToInt()
                            .coerceAtLeast(1)
                        val pageHeight = (headerHeight + scaledHeight + margin * 2).coerceAtLeast(320)

                        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber++).create()
                        val page = pdfDocument.startPage(pageInfo)
                        val canvas: Canvas = page.canvas
                        canvas.drawColor(Color.WHITE)

                        canvas.drawText(title, margin.toFloat(), margin + 28f, headerPaint)
                        if (subtitle.isNotBlank()) {
                            canvas.drawText(subtitle, margin.toFloat(), margin + 58f, subPaint)
                        }

                        val top = margin + headerHeight - 16
                        canvas.drawBitmap(
                            bmp,
                            Rect(0, 0, bmp.width, bmp.height),
                            Rect(margin, top, margin + availWidth, top + scaledHeight),
                            bitmapPaint
                        )
                        pdfDocument.finishPage(page)
                        addedAnyPage = true
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
            }

            if (!addedAnyPage) {
                return Result.failure(IllegalStateException("No question or answer images were available to build a PDF."))
            }

            FileOutputStream(outFile).use { fos ->
                pdfDocument.writeTo(fos)
                fos.fd.sync()
            }
            return Result.success(outFile)
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OutOfMemoryError building PDF", oom)
            return Result.failure(IllegalStateException("Not enough memory to create this PDF on your device. Try sharing fewer questions at once."))
        } catch (t: Throwable) {
            Log.e(TAG, "Failed generating PDF", t)
            return Result.failure(t)
        } finally {
            runCatching { pdfDocument.close() }
        }
    }

    private fun decodeBitmapForPdf(
        file: File,
        profile: LowMemoryProfile,
        maxDimOverride: Int? = null
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDim = maxDimOverride ?: if (profile.lowRamMode) 1280 else 2048
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2
        }

        for (attempt in 0..2) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize * (1 shl attempt)
                    inPreferredConfig = profile.preferredBitmapConfig
                }
                return BitmapFactory.decodeFile(file.absolutePath, opts)
            } catch (_: OutOfMemoryError) {
                System.gc()
            }
        }
        return null
    }
}

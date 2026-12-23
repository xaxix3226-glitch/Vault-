package com.example.data.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import androidx.core.content.FileProvider
import com.example.data.local.entity.DrawingToolType
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteBlock
import com.example.data.local.entity.NoteBlockCodec
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.roundToInt

data class ImportedNotePicture(
    val relativePath: String,
    val widthPx: Int,
    val heightPx: Int
)

object NotePictureStorage {

    const val NOTE_PICTURES_DIR = "note_pictures"
    const val MAX_WIDTH_PX = 1600
    const val JPEG_QUALITY = 80

    fun getPicturesDir(context: Context): File {
        return File(context.filesDir, NOTE_PICTURES_DIR).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Resolves a stored relative path (e.g. "note_pictures/pic_123.jpg") inside [Context.getFilesDir].
     * Prevents directory traversal outside filesDir.
     */
    fun resolvePictureFile(context: Context, relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        val cleaned = relativePath.trim().removePrefix("/")
        if (cleaned.isBlank()) return null
        val filesRoot = context.filesDir
        val candidate = if (cleaned.contains('/')) {
            File(filesRoot, cleaned)
        } else {
            File(getPicturesDir(context), cleaned)
        }
        return runCatching {
            val rootCanonical = filesRoot.canonicalPath
            val candidateCanonical = candidate.canonicalPath
            if (candidateCanonical.startsWith(rootCanonical + File.separator)) {
                candidate
            } else {
                null
            }
        }.getOrNull()
    }

    /**
     * Copies a picture from gallery or camera cache URI into `filesDir/note_pictures/`,
     * auto-rotates via EXIF, downscales only if wider than 1600px, and compresses to ~80% JPEG.
     * Never modifies or deletes the original source image.
     */
    fun importPictureFromUri(context: Context, sourceUri: Uri): Result<ImportedNotePicture> {
        return runCatching {
            val picturesDir = getPicturesDir(context)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Could not open selected picture.")
            // Returns null by design when only measuring, so the result is ignored.
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Could not decode selected picture.")
            }

            var sampleSize = 1
            while ((bounds.outWidth / (sampleSize * 2)) >= MAX_WIDTH_PX &&
                (bounds.outHeight / (sampleSize * 2)) >= MAX_WIDTH_PX
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Unable to read picture bitmap.")

            val rotated = try {
                val deg = ImageProcessingUtils.getExifOrientationDegrees(context, sourceUri)
                ImageProcessingUtils.rotateBitmap(decoded, deg)
            } catch (_: Throwable) {
                decoded
            }
            if (rotated !== decoded && !decoded.isRecycled) decoded.recycle()

            val prepared = ImageProcessingUtils.downscaleWidthIfLarger(rotated, MAX_WIDTH_PX)
            if (prepared !== rotated && !rotated.isRecycled) rotated.recycle()

            val fileName = "pic_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
            val outFile = File(picturesDir, fileName)
            val finalWidth = prepared.width
            val finalHeight = prepared.height

            try {
                FileOutputStream(outFile).use { fos ->
                    val ok = prepared.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                    if (!ok) throw IllegalStateException("JPEG compression failed.")
                    fos.fd.sync()
                }
            } catch (t: Throwable) {
                runCatching { outFile.delete() }
                throw t
            } finally {
                if (!prepared.isRecycled) prepared.recycle()
            }

            if (!outFile.exists() || outFile.length() <= 0L) {
                runCatching { outFile.delete() }
                throw IllegalStateException("Saved picture file was empty.")
            }

            ImportedNotePicture(
                relativePath = "$NOTE_PICTURES_DIR/$fileName",
                widthPx = finalWidth,
                heightPx = finalHeight
            )
        }
    }

    /**
     * Decodes a downsampled bitmap for display or PDF export so large note pictures never OOM.
     */
    fun decodeSampledBitmap(
        context: Context,
        relativePath: String,
        maxWidthPx: Int = MAX_WIDTH_PX
    ): Bitmap? {
        val file = resolvePictureFile(context, relativePath) ?: return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            val safeMax = maxWidthPx.coerceAtLeast(120)
            while ((bounds.outWidth / sampleSize) > safeMax * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }
}

data class SavedNoteDraft(
    val subjectId: Long,
    val noteId: Long? = null,
    val title: String = "",
    val blocksJson: String = "[]",
    val attachmentsJson: String = "[]",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun getBlocks(): List<NoteBlock> = NoteBlockCodec.fromJsonString(blocksJson)
    fun getAttachments(): List<NoteAttachment> = NoteAttachment.listFromJsonString(attachmentsJson)
}

/**
 * Persistent SharedPreferences draft store so written-note edits (text, vector strokes, and
 * inserted picture blocks) survive rotation, backgrounding, and process death.
 */
object NoteDraftManager {
    private const val PREFS_NAME = "studyvault_note_drafts"

    fun keyForNewNote(subjectId: Long): String = "note_new_$subjectId"
    fun keyForExistingNote(noteId: Long): String = "note_edit_$noteId"

    fun keyFor(subjectId: Long, noteId: Long?): String =
        if (noteId != null && noteId > 0L) keyForExistingNote(noteId) else keyForNewNote(subjectId)

    fun saveDraft(
        context: Context,
        key: String,
        draft: SavedNoteDraft,
        synchronous: Boolean = false
    ) {
        val obj = JSONObject().apply {
            put("subjectId", draft.subjectId)
            if (draft.noteId != null && draft.noteId > 0L) put("noteId", draft.noteId)
            put("title", draft.title)
            put("blocksJson", draft.blocksJson)
            put("attachmentsJson", draft.attachmentsJson)
            put("updatedAt", draft.updatedAt)
        }
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, obj.toString())
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun loadDraft(context: Context, key: String): SavedNoteDraft? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            SavedNoteDraft(
                subjectId = obj.optLong("subjectId", 0L),
                noteId = if (obj.has("noteId") && !obj.isNull("noteId")) obj.optLong("noteId") else null,
                title = obj.optString("title", ""),
                blocksJson = obj.optString("blocksJson", "[]"),
                attachmentsJson = obj.optString("attachmentsJson", "[]"),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }.getOrNull()
    }

    fun clearDraft(context: Context, key: String, synchronous: Boolean = false) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(key)
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun listAllDraftPictureRelativePaths(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val result = HashSet<String>()
        prefs.all.values.forEach { value ->
            val raw = value as? String ?: return@forEach
            val blocksJson = runCatching { JSONObject(raw).optString("blocksJson", "") }.getOrNull()
            if (!blocksJson.isNullOrBlank()) {
                result.addAll(NoteBlockCodec.extractPictureRelativePaths(blocksJson))
            }
        }
        return result
    }
}

object NoteReadingPrefs {
    private const val PREFS_NAME = "studyvault_prefs"
    private const val KEY_FONT_SIZE_SP = "note_reading_font_size_sp"

    const val MIN_FONT_SIZE_SP = 13f
    const val MAX_FONT_SIZE_SP = 26f
    const val DEFAULT_FONT_SIZE_SP = 17f
    const val STEP_SP = 2f

    fun getFontSizeSp(context: Context): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_FONT_SIZE_SP, DEFAULT_FONT_SIZE_SP)
            .coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
    }

    fun setFontSizeSp(context: Context, fontSizeSp: Float): Float {
        val clamped = fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_FONT_SIZE_SP, clamped)
            .apply()
        return clamped
    }
}

object NotePdfExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_H = 44f
    private const val MARGIN_TOP = 46f
    private const val MARGIN_BOTTOM = 46f

    /**
     * Generates a multi-page PDF containing the written note title, text blocks (headings/bold/bullets),
     * vector drawings, and stored note pictures, writing to [destinationUri].
     */
    fun exportNoteToPdf(
        context: Context,
        title: String,
        blocks: List<NoteBlock>,
        destinationUri: Uri
    ): Result<Long> {
        return runCatching {
            val pdfDocument = renderToPdfDocument(context, title, blocks)
            try {
                val out = context.contentResolver.openOutputStream(destinationUri)
                    ?: throw IllegalStateException("Could not open PDF destination.")
                out.use { stream ->
                    pdfDocument.writeTo(stream)
                    stream.flush()
                }
            } finally {
                pdfDocument.close()
            }
            1L
        }
    }

    fun shareNoteAsPdf(
        context: Context,
        title: String,
        blocks: List<NoteBlock>
    ): Result<File> {
        return runCatching {
            val shareDir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            val safeName = title.trim()
                .replace("[^a-zA-Z0-9_\\- ]".toRegex(), "_")
                .trim()
                .take(40)
                .ifBlank { "StudyVault_Note" }
            val outFile = File(shareDir, "${safeName}_${System.currentTimeMillis()}.pdf")

            val pdfDocument = renderToPdfDocument(context, title, blocks)
            try {
                FileOutputStream(outFile).use { fos ->
                    pdfDocument.writeTo(fos)
                    fos.fd.sync()
                }
            } catch (t: Throwable) {
                runCatching { outFile.delete() }
                throw t
            } finally {
                pdfDocument.close()
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                outFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title.ifBlank { "StudyVault Note" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share Note as PDF").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            outFile
        }
    }

    fun renderToPdfDocument(
        context: Context,
        title: String,
        blocks: List<NoteBlock>
    ): PdfDocument {
        val doc = PdfDocument()
        try {
            val contentWidth = (PAGE_WIDTH - MARGIN_H * 2).toInt()
        val maxContentBottom = PAGE_HEIGHT - MARGIN_BOTTOM

        var pageNumber = 1
        var currentPage = doc.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = currentPage.canvas
        canvas.drawColor(Color.WHITE)
        var cursorY = MARGIN_TOP

        fun startNextPage() {
            doc.finishPage(currentPage)
            pageNumber++
            currentPage = doc.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            canvas = currentPage.canvas
            canvas.drawColor(Color.WHITE)
            cursorY = MARGIN_TOP
        }

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleLayout = StaticLayout.Builder
            .obtain(title.ifBlank { "Untitled Note" }, 0, title.ifBlank { "Untitled Note" }.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(4f, 1.1f)
            .build()
        canvas.save()
        canvas.translate(MARGIN_H, cursorY)
        titleLayout.draw(canvas)
        canvas.restore()
        cursorY += titleLayout.height + 10f

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1.2f
        }
        canvas.drawLine(MARGIN_H, cursorY, PAGE_WIDTH - MARGIN_H, cursorY, dividerPaint)
        cursorY += 16f

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 12.5f
        }
        val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F766E")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        blocks.forEach { block ->
            when (block) {
                is NoteBlock.Text -> {
                    val lines = block.text.lines()
                    lines.forEach { rawLine ->
                        if (rawLine.isBlank()) {
                            cursorY += 9f
                            if (cursorY > maxContentBottom - 16f) startNextPage()
                            return@forEach
                        }
                        val isHeading = rawLine.startsWith("# ")
                        val isBullet = rawLine.startsWith("- ") || rawLine.startsWith("• ")
                        val cleanSource = when {
                            isHeading -> rawLine.removePrefix("# ")
                            rawLine.startsWith("- ") -> "•  ${rawLine.removePrefix("- ")}"
                            else -> rawLine
                        }
                        val spanned = buildPdfFormattedSpannable(cleanSource)
                        val paint = if (isHeading) headingPaint else bodyPaint
                        val layout = StaticLayout.Builder
                            .obtain(spanned, 0, spanned.length, paint, contentWidth)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(3f, 1.25f)
                            .build()

                        if (cursorY + layout.height > maxContentBottom) {
                            startNextPage()
                        }
                        if (isHeading) cursorY += 4f
                        canvas.save()
                        canvas.translate(MARGIN_H, cursorY)
                        layout.draw(canvas)
                        canvas.restore()
                        cursorY += layout.height + if (isHeading) 6f else 4f
                    }
                    cursorY += 6f
                }

                is NoteBlock.Drawing -> {
                    if (block.strokes.isNotEmpty()) {
                        val scaleFactor = contentWidth.toFloat() / 340f
                        val drawHeight = (block.heightDp * scaleFactor)
                            .coerceIn(140f, maxContentBottom - MARGIN_TOP - 24f)
                        if (cursorY + drawHeight > maxContentBottom) {
                            startNextPage()
                        }
                        val boxRect = RectF(MARGIN_H, cursorY, MARGIN_H + contentWidth, cursorY + drawHeight)
                        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#FAFCFC")
                            style = Paint.Style.FILL
                        }
                        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.parseColor("#E2E8F0")
                            style = Paint.Style.STROKE
                            strokeWidth = 1f
                        }
                        canvas.drawRoundRect(boxRect, 10f, 10f, bgPaint)
                        canvas.drawRoundRect(boxRect, 10f, 10f, borderPaint)

                        canvas.save()
                        canvas.clipRect(boxRect)
                        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        val yScale = drawHeight / block.heightDp.coerceAtLeast(1f)
                        block.strokes.forEach { stroke ->
                            if (stroke.points.isEmpty()) return@forEach
                            val baseColor = stroke.colorArgb.toInt()
                            strokePaint.color = if (stroke.toolType == DrawingToolType.HIGHLIGHTER) {
                                Color.argb(95, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                            } else {
                                baseColor
                            }
                            strokePaint.strokeWidth = (stroke.strokeWidthDp * yScale).coerceAtLeast(1.2f)
                            if (stroke.points.size == 1) {
                                val pt = stroke.points[0]
                                val cx = boxRect.left + pt.xFraction * boxRect.width()
                                val cy = boxRect.top + pt.yDp * yScale
                                val dotPaint = Paint(strokePaint).apply { style = Paint.Style.FILL }
                                canvas.drawCircle(cx, cy, strokePaint.strokeWidth * 0.5f, dotPaint)
                            } else {
                                val path = Path()
                                stroke.points.forEachIndexed { idx, pt ->
                                    val px = boxRect.left + pt.xFraction * boxRect.width()
                                    val py = boxRect.top + pt.yDp * yScale
                                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                }
                                canvas.drawPath(path, strokePaint)
                            }
                        }
                        canvas.restore()
                        cursorY += drawHeight + 14f
                    }
                }

                is NoteBlock.Picture -> {
                    val bmp = NotePictureStorage.decodeSampledBitmap(context, block.relativePath, 1200)
                    if (bmp != null) {
                        try {
                            val captionText = block.caption.trim()
                            val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#64748B")
                                textSize = 10.5f
                                typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                            }
                            val captionLayout = if (captionText.isNotEmpty()) {
                                StaticLayout.Builder
                                    .obtain(captionText, 0, captionText.length, captionPaint, contentWidth)
                                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                                    .setLineSpacing(2f, 1.15f)
                                    .build()
                            } else null
                            val captionHeight = captionLayout?.let { it.height + 6f } ?: 0f

                            val targetFraction = block.widthFraction.coerceIn(
                                NoteBlock.MIN_PICTURE_WIDTH_FRACTION,
                                NoteBlock.MAX_PICTURE_WIDTH_FRACTION
                            )
                            val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                            val maxImgHeight = (maxContentBottom - MARGIN_TOP - 28f - captionHeight).coerceAtLeast(120f)
                            var drawW = contentWidth.toFloat() * targetFraction
                            var drawH = drawW * aspect
                            if (drawH > maxImgHeight) {
                                drawH = maxImgHeight
                                drawW = (drawH / aspect.coerceAtLeast(0.05f)).coerceAtMost(contentWidth.toFloat())
                            }
                            if (cursorY + drawH + captionHeight > maxContentBottom) {
                                startNextPage()
                            }
                            val left = MARGIN_H + ((contentWidth - drawW) / 2f)
                            val dstRect = RectF(left, cursorY, left + drawW, cursorY + drawH)
                            val srcRect = Rect(0, 0, bmp.width, bmp.height)
                            val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            canvas.drawBitmap(bmp, srcRect, dstRect, imgPaint)
                            cursorY += drawH + 4f

                            if (captionLayout != null) {
                                cursorY += 2f
                                canvas.save()
                                canvas.translate(MARGIN_H, cursorY)
                                captionLayout.draw(canvas)
                                canvas.restore()
                                cursorY += captionLayout.height + 10f
                            } else {
                                cursorY += 10f
                            }
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }
        }

            doc.finishPage(currentPage)
            return doc
        } catch (t: Throwable) {
            runCatching { doc.close() }
            throw t
        }
    }

    private fun buildPdfFormattedSpannable(raw: String): SpannableStringBuilder {
        val builder = SpannableStringBuilder()
        var idx = 0
        while (idx < raw.length) {
            val boldOpen = raw.indexOf("**", idx)
            val italicOpen = findSingleAsteriskIndex(raw, idx)
            val nextBold = if (boldOpen >= 0) boldOpen else Int.MAX_VALUE
            val nextItalic = if (italicOpen >= 0) italicOpen else Int.MAX_VALUE

            if (nextBold == Int.MAX_VALUE && nextItalic == Int.MAX_VALUE) {
                builder.append(raw.substring(idx))
                break
            }

            if (nextBold <= nextItalic) {
                val close = raw.indexOf("**", boldOpen + 2)
                if (close < 0) {
                    builder.append(raw.substring(idx))
                    break
                }
                if (boldOpen > idx) {
                    builder.append(raw.substring(idx, boldOpen))
                }
                val start = builder.length
                val inner = buildPdfFormattedSpannable(raw.substring(boldOpen + 2, close))
                builder.append(inner)
                val end = builder.length
                if (end > start) {
                    builder.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                idx = close + 2
            } else {
                val close = findSingleAsteriskIndex(raw, italicOpen + 1)
                if (close < 0 || close == italicOpen + 1) {
                    builder.append(raw.substring(idx, italicOpen + 1))
                    idx = italicOpen + 1
                    continue
                }
                if (italicOpen > idx) {
                    builder.append(raw.substring(idx, italicOpen))
                }
                val start = builder.length
                builder.append(raw.substring(italicOpen + 1, close))
                val end = builder.length
                if (end > start) {
                    builder.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                idx = close + 1
            }
        }
        return builder
    }

    private fun findSingleAsteriskIndex(text: String, fromIndex: Int): Int {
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
}

package com.example.data.util

import java.security.MessageDigest

/**
 * 100% offline parser, sanitizer, and HTML builder for StudyVault typed/pasted exam questions & memos.
 * Uses locally bundled KaTeX (MIT), mhchem extension, and STIX Two Text (OFL-1.1) assets under file:///android_asset/.
 */
object RichExamTextFormatter {

    data class RenderedBlockPayload(
        val keyHash: String,
        val html: String
    )

    private sealed interface Token {
        data class Plain(val text: String) : Token
        data class Math(val latex: String, val displayMode: Boolean, val sourceLine: Int) : Token
    }

    private sealed interface Block {
        val startLine: Int

        data class BlankLine(override val startLine: Int) : Block
        data class DisplayMathBlock(val latex: String, override val startLine: Int) : Block
        data class Heading(val tokens: List<Token>, override val startLine: Int) : Block
        data class NumberedRow(val number: String, val tokens: List<Token>, override val startLine: Int) : Block
        data class BulletRow(val tokens: List<Token>, override val startLine: Int) : Block
        data class ParagraphLine(
            val tokens: List<Token>,
            override val startLine: Int,
            val plainLiteral: Boolean = false
        ) : Block
        data class PictureBlock(val fileName: String, val caption: String?, override val startLine: Int) : Block
        data class TableBlock(
            val rows: List<List<List<Token>>>,
            val hasHeaderRow: Boolean,
            override val startLine: Int
        ) : Block
    }

    private val BULLET_REGEX = Regex("""^\s*(?:•\s*|-(?=\s)\s*|\.(?=\s)\s*)(.+)$""")
    private val MATH_TRIGGER_REGEX = Regex("""\\[A-Za-z]+|[_^]""")
    private val PIPE_SEPARATOR_REGEX = Regex("""^\s*\|?(?:\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?\s*$""")
    private val BOLD_CELL_REGEX = Regex("""^\s*\*\*(?=\S)(.+?)(?<=\S)\*\*\s*$""")
    private val BARE_SCRIPT_ARG_REGEX = Regex("""([_^])(-[A-Za-z0-9]+|[A-Za-z0-9]{2,})""")
    private val CURRENCY_PROSE_REGEX = Regex(
        """^\d+(?:[.,]\d+)?(?:\s+(?:and|to|or|for|per|vs|minus|plus|each|more|less)\b|[/)\s]|$)""",
        RegexOption.IGNORE_CASE
    )

    private val MATH_WORDS = setOf(
        "sin", "cos", "tan", "csc", "sec", "cot",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh",
        "log", "ln", "lg", "lim", "max", "min", "sup", "inf",
        "det", "gcd", "lcm", "mod", "deg", "exp", "arg", "ce",
        "dx", "dy", "dz", "dt", "dr", "du", "dv", "dp", "dq"
    )

    fun buildOfflineHtml(
        rawText: String,
        autoDetectMath: Boolean = true,
        showAsPlainText: Boolean = false,
        headerRowEnabled: Boolean = false,
        forLivePreview: Boolean = false,
        pageWidthPx: Int = 1400,
        isAnswerPage: Boolean = false
    ): String {
        val normalized = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        val blockPayloads = buildBlockPayloads(
            normalizedText = normalized,
            autoDetectMath = autoDetectMath,
            showAsPlainText = showAsPlainText,
            headerRowEnabled = headerRowEnabled,
            isAnswerPage = isAnswerPage
        )

        val bodyHtml = if (blockPayloads.isEmpty()) {
            "<div class=\"exam-line\" style=\"color:#7A8684;\">Nothing typed yet. Start typing or tap Paste.</div>\n"
        } else {
            blockPayloads.joinToString("\n") { it.html }
        }

        val viewportMeta = if (forLivePreview) {
            "<meta name=\"viewport\" content=\"width=$pageWidthPx, initial-scale=0.25, minimum-scale=0.15, maximum-scale=3.0, user-scalable=yes\" />"
        } else {
            "<meta name=\"viewport\" content=\"width=$pageWidthPx, initial-scale=1.0, maximum-scale=1.0, user-scalable=no\" />"
        }

        val previewFlag = if (forLivePreview) "1" else "0"

        return buildString {
            append("<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n")
            append("<meta charset=\"utf-8\" />\n")
            append(viewportMeta).append("\n")
            append("<link rel=\"stylesheet\" href=\"file:///android_asset/katex/katex.min.css\" />\n")
            append("<script src=\"file:///android_asset/katex/katex.min.js\"></script>\n")
            append("<script src=\"file:///android_asset/katex/mhchem.min.js\"></script>\n")
            append("<style>\n")
            append(buildStylesheet(pageWidthPx))
            append("\n</style>\n</head>\n<body>\n")
            append("<div class=\"page\" id=\"sv-page\" data-preview=\"$previewFlag\">\n")
            append(bodyHtml)
            append("\n</div>\n")
            append(RENDER_SCRIPT)
            append("\n</body>\n</html>\n")
        }
    }

    /**
     * Generates JSON payload array `[{ "h": "...", "html": "..." }, ...]` for incremental
     * paragraph/block DOM patching inside a warm live preview WebView.
     */
    fun buildPatchBlocksJson(
        rawText: String,
        autoDetectMath: Boolean,
        showAsPlainText: Boolean,
        headerRowEnabled: Boolean,
        isAnswerPage: Boolean = false
    ): String {
        val normalized = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val payloads = buildBlockPayloads(
            normalizedText = normalized,
            autoDetectMath = autoDetectMath,
            showAsPlainText = showAsPlainText,
            headerRowEnabled = headerRowEnabled,
            isAnswerPage = isAnswerPage
        )
        val entries = if (payloads.isEmpty()) {
            listOf(
                RenderedBlockPayload(
                    keyHash = "empty",
                    html = "<div class=\"exam-line\" style=\"color:#7A8684;\">Nothing typed yet. Start typing or tap Paste.</div>"
                )
            )
        } else {
            payloads
        }
        return buildString {
            append('[')
            entries.forEachIndexed { index, payload ->
                if (index > 0) append(',')
                append("{\"h\":\"")
                append(escapeJsonString(payload.keyHash))
                append("\",\"html\":\"")
                append(escapeJsonString(payload.html))
                append("\"}")
            }
            append(']')
        }
    }

    private fun escapeJsonString(s: String): String {
        val sb = StringBuilder(s.length + 16)
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    private fun buildBlockPayloads(
        normalizedText: String,
        autoDetectMath: Boolean,
        showAsPlainText: Boolean,
        headerRowEnabled: Boolean,
        isAnswerPage: Boolean = false
    ): List<RenderedBlockPayload> {
        if (normalizedText.isBlank()) return emptyList()

        val payloads = mutableListOf<RenderedBlockPayload>()
        if (isAnswerPage) {
            val bannerInner = "<div class=\"sv-answer-banner\">ANSWER</div>"
            val hash = sha1Short("ans_banner|$bannerInner")
            payloads.add(
                RenderedBlockPayload(
                    keyHash = hash,
                    html = "<div class=\"sv-blk\" data-line=\"0\" data-hash=\"$hash\">$bannerInner</div>"
                )
            )
        }

        if (showAsPlainText) {
            val indexed = normalizedText.split('\n').mapIndexed { idx, line -> (idx + 1) to line }
            val plainBlocks = parseIndexedLines(
                indexedLines = indexed,
                autoDetectMath = false,
                showAsPlainText = true,
                headerRowEnabled = headerRowEnabled
            )
            plainBlocks.forEach { block ->
                val innerHtml = renderBlockHtml(block)
                val hash = sha1Short("plain|${block.startLine}|$innerHtml")
                payloads.add(
                    RenderedBlockPayload(
                        keyHash = hash,
                        html = "<div class=\"sv-blk\" data-line=\"${block.startLine}\" data-hash=\"$hash\">$innerHtml</div>"
                    )
                )
            }
            return payloads
        }

        val parsedDoc = ExamQuestionParser.parseExamDocument(normalizedText)
        parsedDoc.sections.forEachIndexed { sectionIndex, section ->
            if (sectionIndex > 0) {
                val gapHtml = "<div class=\"exam-section-gap\"></div>"
                val gapLine = section.startLine
                val gapHash = sha1Short("sec_gap|$gapLine")
                payloads.add(
                    RenderedBlockPayload(
                        keyHash = gapHash,
                        html = "<div class=\"sv-blk\" data-line=\"$gapLine\" data-hash=\"$gapHash\">$gapHtml</div>"
                    )
                )
            }

            // 1. Main question heading line(s), rendered bold at the top
            section.headingLines.forEach { (lineNum, rawHeading) ->
                val trimmedHeading = rawHeading.trim()
                val tokens = tokenizeInline(trimmedHeading, autoDetectMath, lineNum)
                val inner = buildString {
                    append("<div class=\"exam-heading\">")
                    appendTokensHtml(tokens, this)
                    append("</div>")
                }
                val hash = sha1Short("hdr|$lineNum|$inner")
                payloads.add(
                    RenderedBlockPayload(
                        keyHash = hash,
                        html = "<div class=\"sv-blk\" data-line=\"$lineNum\" data-hash=\"$hash\">$inner</div>"
                    )
                )
            }

            // 2. Optional STEM shown ONCE before the first sub-question
            val stemBlocks = parseIndexedLines(
                indexedLines = section.stemLines,
                autoDetectMath = autoDetectMath,
                showAsPlainText = false,
                headerRowEnabled = headerRowEnabled
            ).dropWhile { it is Block.BlankLine }.dropLastWhile { it is Block.BlankLine }

            stemBlocks.forEachIndexed { stemIdx, block ->
                val inner = renderBlockHtml(block)
                val isLastStemWithParts = stemIdx == stemBlocks.lastIndex && section.parts.isNotEmpty()
                val stemCls = if (isLastStemWithParts) "exam-stem-item exam-stem-last" else "exam-stem-item"
                val wrapped = "<div class=\"$stemCls\">$inner</div>"
                val hash = sha1Short("stem|${block.startLine}|$wrapped")
                payloads.add(
                    RenderedBlockPayload(
                        keyHash = hash,
                        html = "<div class=\"sv-blk\" data-line=\"${block.startLine}\" data-hash=\"$hash\">$wrapped</div>"
                    )
                )
            }

            // 3. Nested parts (3 > 3.1 > 3.1.1 > (a) > (i)), each keeping all its continuation lines,
            // bullets, math, tables, and pictures cleanly inside its own body column
            section.parts.forEach { part ->
                val indentPx = (part.indentStep.coerceIn(0, 4)) * 42
                val numWidthPx = when (part.indentStep) {
                    0 -> 124
                    1 -> 124
                    2 -> 132
                    else -> 104
                }
                val rawPartBlocks = parseIndexedLines(
                    indexedLines = part.contentLines,
                    autoDetectMath = autoDetectMath,
                    showAsPlainText = false,
                    headerRowEnabled = headerRowEnabled
                )
                val partBlocks = rawPartBlocks
                    .dropWhile { it is Block.BlankLine }
                    .dropLastWhile { it is Block.BlankLine }

                val bodyHtml = if (partBlocks.isEmpty()) {
                    "<div class=\"exam-line\">&nbsp;</div>"
                } else {
                    partBlocks.joinToString("\n") { renderBlockHtml(it) }
                }

                val partHtml = buildString {
                    append("<div class=\"exam-part\" data-part=\"")
                    append(escapeHtmlAttr(part.canonicalId))
                    append("\" data-indent=\"")
                    append(part.indentStep)
                    append("\" style=\"padding-left:")
                    append(indentPx)
                    append("px;\">")
                    append("<div class=\"exam-part-num\" style=\"flex:0 0 ")
                    append(numWidthPx)
                    append("px;width:")
                    append(numWidthPx)
                    append("px;\">")
                    append(wrapSymbolsPlain(escapeHtml(part.numberLabel)))
                    append("</div>")
                    append("<div class=\"exam-part-body\">")
                    append(bodyHtml)
                    append("</div></div>")
                }
                val hash = sha1Short("part|${part.startLine}|${part.indentStep}|$partHtml")
                payloads.add(
                    RenderedBlockPayload(
                        keyHash = hash,
                        html = "<div class=\"sv-blk\" data-line=\"${part.startLine}\" data-hash=\"$hash\">$partHtml</div>"
                    )
                )
            }
        }

        return payloads
    }

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun renderBlockHtml(block: Block): String = buildString {
        when (block) {
            is Block.BlankLine -> {
                append("<div class=\"blank-line\"></div>")
            }
            is Block.DisplayMathBlock -> {
                val safeLatex = sanitizeLatex(block.latex)
                append("<div class=\"display-math-block\"><span class=\"math-span\" data-line=\"")
                append(block.startLine)
                append("\" data-display=\"1\" data-tex=\"")
                append(escapeHtmlAttr(safeLatex))
                append("\"></span></div>")
            }
            is Block.Heading -> {
                append("<div class=\"exam-heading\">")
                appendTokensHtml(block.tokens, this)
                append("</div>")
            }
            is Block.NumberedRow -> {
                append("<div class=\"exam-row\">")
                append("<div class=\"exam-num\">").append(wrapSymbolsPlain(escapeHtml(block.number))).append("</div>")
                append("<div class=\"exam-body\">")
                appendTokensHtml(block.tokens, this)
                append("</div></div>")
            }
            is Block.BulletRow -> {
                append("<div class=\"bullet-row\">")
                append("<div class=\"bullet-dot\">&#8226;</div>")
                append("<div class=\"bullet-body\">")
                appendTokensHtml(block.tokens, this)
                append("</div></div>")
            }
            is Block.ParagraphLine -> {
                append("<div class=\"exam-line\">")
                if (block.plainLiteral) {
                    block.tokens.forEach { tok ->
                        when (tok) {
                            is Token.Plain -> append(wrapSymbolsPlain(escapeHtml(tok.text)))
                            is Token.Math -> append(wrapSymbolsPlain(escapeHtml(tok.latex)))
                        }
                    }
                } else {
                    appendTokensHtml(block.tokens, this)
                }
                append("</div>")
            }
            is Block.PictureBlock -> {
                val safeName = block.fileName.replace("..", "").replace("/", "").replace("\\", "")
                append("<div class=\"sv-pic-wrap\">")
                append("<img class=\"sv-pic-img\" src=\"file:///sv_media/")
                append(escapeHtmlAttr(safeName))
                append("\" alt=\"")
                append(escapeHtmlAttr(block.caption ?: "Embedded diagram"))
                append("\" />")
                if (!block.caption.isNullOrBlank()) {
                    append("<div class=\"sv-pic-cap\">")
                    append(wrapSymbolsPlain(escapeHtml(block.caption)))
                    append("</div>")
                }
                append("</div>")
            }
            is Block.TableBlock -> {
                append("<div class=\"sv-table-wrap\"><table class=\"sv-table\">")
                block.rows.forEachIndexed { rowIdx, cells ->
                    val isHeader = block.hasHeaderRow && rowIdx == 0
                    if (isHeader) {
                        append("<thead><tr>")
                    } else {
                        if (rowIdx == 0 || (block.hasHeaderRow && rowIdx == 1)) {
                            append("<tbody>")
                        }
                        append("<tr>")
                    }
                    val cellTag = if (isHeader) "th" else "td"
                    cells.forEach { cellTokens ->
                        append("<").append(cellTag).append(">")
                        if (cellTokens.isEmpty()) {
                            append("&nbsp;")
                        } else {
                            appendTokensHtml(cellTokens, this)
                        }
                        append("</").append(cellTag).append(">")
                    }
                    append("</tr>")
                    if (isHeader) {
                        append("</thead>")
                    } else if (rowIdx == block.rows.lastIndex) {
                        append("</tbody>")
                    }
                }
                append("</table></div>")
            }
        }
    }

    private fun parseIndexedLines(
        indexedLines: List<Pair<Int, String>>,
        autoDetectMath: Boolean,
        showAsPlainText: Boolean,
        headerRowEnabled: Boolean
    ): List<Block> {
        if (indexedLines.isEmpty()) return emptyList()

        val result = mutableListOf<Block>()
        var i = 0

        while (i < indexedLines.size) {
            val (lineNum, line) = indexedLines[i]
            val trimmed = line.trim()

            // Picture token check (even in plain-text mode so pasted/inserted figures stay visible on page)
            val pictureMatches = TextNormalizationUtils.PICTURE_TOKEN_REGEX.findAll(line).toList()
            if (pictureMatches.isNotEmpty()) {
                var cursor = 0
                for (pm in pictureMatches) {
                    val before = line.substring(cursor, pm.range.first).trim()
                    if (before.isNotEmpty()) {
                        result.add(
                            Block.ParagraphLine(
                                tokens = if (showAsPlainText) listOf(Token.Plain(before))
                                else tokenizeInline(before, autoDetectMath, lineNum),
                                startLine = lineNum,
                                plainLiteral = showAsPlainText
                            )
                        )
                    }
                    val fileName = pm.groupValues[1]
                    val caption = pm.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }
                    result.add(Block.PictureBlock(fileName, caption, lineNum))
                    cursor = pm.range.last + 1
                }
                val after = line.substring(cursor).trim()
                if (after.isNotEmpty()) {
                    result.add(
                        Block.ParagraphLine(
                            tokens = if (showAsPlainText) listOf(Token.Plain(after))
                            else tokenizeInline(after, autoDetectMath, lineNum),
                            startLine = lineNum,
                            plainLiteral = showAsPlainText
                        )
                    )
                }
                i++
                continue
            }

            if (trimmed.isEmpty()) {
                result.add(Block.BlankLine(lineNum))
                i++
                continue
            }

            if (showAsPlainText) {
                result.add(Block.ParagraphLine(listOf(Token.Plain(line)), lineNum, plainLiteral = true))
                i++
                continue
            }

            // Tables: TSV (tabs) or Pipe tables (consecutive '|' lines)
            val tsvCols = if (line.contains('\t')) line.split('\t').size else 0
            if (tsvCols >= 2) {
                val rawTableRows = mutableListOf<Pair<Int, List<String>>>()
                var j = i
                while (j < indexedLines.size && indexedLines[j].second.contains('\t') && indexedLines[j].second.isNotBlank()) {
                    val (rLine, rText) = indexedLines[j]
                    rawTableRows.add(rLine to rText.split('\t'))
                    j++
                }
                result.add(buildTableBlock(rawTableRows, headerRowEnabled = headerRowEnabled, startLine = lineNum))
                i = j
                continue
            }

            if (isPipeTableLine(trimmed)) {
                val rawTableRows = mutableListOf<Pair<Int, List<String>>>()
                val rawPipeLines = mutableListOf<String>()
                var j = i
                while (j < indexedLines.size && isPipeTableLine(indexedLines[j].second.trim())) {
                    val (rLine, rRaw) = indexedLines[j]
                    val rowStr = rRaw.trim()
                    rawPipeLines.add(rowStr)
                    rawTableRows.add(rLine to splitPipeRow(rowStr))
                    j++
                }
                if (rawTableRows.size >= 2 || rawTableRows.firstOrNull()?.second?.size ?: 0 >= 2) {
                    val hasMarkdownSep = rawPipeLines.size >= 2 && PIPE_SEPARATOR_REGEX.matches(rawPipeLines[1])
                    val filteredRows = if (hasMarkdownSep) {
                        rawTableRows.filterIndexed { idx, _ -> idx != 1 }
                    } else rawTableRows
                    if (filteredRows.isNotEmpty()) {
                        result.add(
                            buildTableBlock(
                                rawRows = filteredRows,
                                headerRowEnabled = headerRowEnabled || hasMarkdownSep,
                                startLine = lineNum
                            )
                        )
                    }
                    i = j
                    continue
                }
            }

            // Multi-line or single-line $$ ... $$ display math block
            if (trimmed.startsWith("$$")) {
                val afterOpen = trimmed.removePrefix("$$")
                val sameLineClose = findClosingDoubleDollar(afterOpen)
                if (sameLineClose >= 0 && afterOpen.substring(sameLineClose + 2).isBlank()) {
                    result.add(Block.DisplayMathBlock(afterOpen.substring(0, sameLineClose).trim(), lineNum))
                    i++
                    continue
                } else if (!trimmed.endsWith("$$") || trimmed == "$$") {
                    val mathBuf = StringBuilder()
                    if (afterOpen.isNotBlank()) mathBuf.append(afterOpen).append('\n')
                    var j = i + 1
                    var closed = false
                    while (j < indexedLines.size) {
                        val nextLine = indexedLines[j].second
                        val closeIdx = nextLine.indexOf("$$")
                        if (closeIdx >= 0) {
                            mathBuf.append(nextLine.substring(0, closeIdx))
                            closed = true
                            break
                        } else {
                            mathBuf.append(nextLine).append('\n')
                        }
                        j++
                    }
                    if (closed) {
                        result.add(Block.DisplayMathBlock(mathBuf.toString().trim(), lineNum))
                        i = j + 1
                        continue
                    }
                }
            }

            val bulletMatch = BULLET_REGEX.matchEntire(line)
            if (bulletMatch != null) {
                val rest = bulletMatch.groupValues[1].trimStart()
                result.add(Block.BulletRow(tokenizeInline(rest, autoDetectMath, lineNum), lineNum))
                i++
                continue
            }

            result.add(Block.ParagraphLine(tokenizeInline(line, autoDetectMath, lineNum), lineNum))
            i++
        }

        return result
    }

    private fun isPipeTableLine(trimmed: String): Boolean {
        if (!trimmed.contains('|')) return false
        val pipeCount = trimmed.count { it == '|' }
        return (trimmed.startsWith("|") && pipeCount >= 2) || pipeCount >= 2
    }

    private fun splitPipeRow(trimmedRow: String): List<String> {
        var core = trimmedRow.trim()
        if (core.startsWith("|")) core = core.substring(1)
        if (core.endsWith("|")) core = core.substring(0, core.length - 1)
        return core.split('|').map { it.trim() }
    }

    private fun buildTableBlock(
        rawRows: List<Pair<Int, List<String>>>,
        headerRowEnabled: Boolean,
        startLine: Int
    ): Block.TableBlock {
        val maxCols = rawRows.maxOfOrNull { it.second.size }?.coerceAtLeast(1) ?: 1
        val firstRowHasBold = rawRows.firstOrNull()?.second?.any { BOLD_CELL_REGEX.matches(it.trim()) } == true
        val useHeader = headerRowEnabled || firstRowHasBold
        val paddedTokenRows = rawRows.mapIndexed { rowIdx, (rowLine, cols) ->
            (0 until maxCols).map { colIdx ->
                val rawCell = cols.getOrElse(colIdx) { "" }.trim()
                val cleanedCell = if (useHeader && rowIdx == 0) {
                    BOLD_CELL_REGEX.matchEntire(rawCell)?.groupValues?.get(1)?.trim() ?: rawCell
                } else {
                    rawCell
                }
                tokenizeInline(cleanedCell, autoDetectMath = true, lineNum = rowLine)
            }
        }
        return Block.TableBlock(
            rows = paddedTokenRows,
            hasHeaderRow = useHeader && paddedTokenRows.isNotEmpty(),
            startLine = startLine
        )
    }

    private fun tokenizeInline(line: String, autoDetectMath: Boolean, lineNum: Int): List<Token> {
        val explicitTokens = splitExplicitMath(line, lineNum)
        if (!autoDetectMath) return explicitTokens

        val finalTokens = mutableListOf<Token>()
        explicitTokens.forEach { tok ->
            when (tok) {
                is Token.Math -> finalTokens.add(tok)
                is Token.Plain -> finalTokens.addAll(detectMathSegmentsInPlain(tok.text, lineNum))
            }
        }
        return finalTokens
    }

    /**
     * Strict $ pairing rules (Requirement 4):
     * - '\$' is always a literal dollar sign.
     * - Opening '$' must NOT be immediately followed by whitespace.
     * - Closing '$' must NOT be immediately preceded by whitespace, nor immediately followed by a digit.
     * - Currency spans like "$5 and $10" or "($5) and ($10)" stay plain text.
     */
    private fun splitExplicitMath(line: String, lineNum: Int): List<Token> {
        val out = mutableListOf<Token>()
        val plainBuf = StringBuilder()
        var idx = 0
        val n = line.length

        fun flushPlain() {
            if (plainBuf.isNotEmpty()) {
                out.add(Token.Plain(plainBuf.toString()))
                plainBuf.setLength(0)
            }
        }

        while (idx < n) {
            val ch = line[idx]
            if (ch == '\\' && idx + 1 < n && line[idx + 1] == '$') {
                plainBuf.append('$')
                idx += 2
                continue
            }
            if (ch == '$') {
                if (idx + 1 < n && line[idx + 1] == '$') {
                    val closeIdx = findUnescapedDoubleDollar(line, idx + 2)
                    if (closeIdx > idx + 2) {
                        val inner = line.substring(idx + 2, closeIdx)
                        if (inner.isNotBlank()) {
                            flushPlain()
                            out.add(Token.Math(inner, displayMode = true, sourceLine = lineNum))
                            idx = closeIdx + 2
                            continue
                        }
                    }
                } else if (idx + 1 < n && !line[idx + 1].isWhitespace()) {
                    val closeIdx = findValidSingleDollarClose(line, idx + 1)
                    if (closeIdx > idx + 1) {
                        val inner = line.substring(idx + 1, closeIdx)
                        if (!looksLikeCurrencyJoin(inner, line, closeIdx)) {
                            flushPlain()
                            out.add(Token.Math(inner, displayMode = false, sourceLine = lineNum))
                            idx = closeIdx + 1
                            continue
                        }
                    }
                }
            }
            plainBuf.append(ch)
            idx++
        }
        flushPlain()
        return out
    }

    private fun looksLikeCurrencyJoin(inner: String, line: String, closeIdx: Int): Boolean {
        if (closeIdx + 1 < line.length && line[closeIdx + 1].isDigit()) return true
        if (CURRENCY_PROSE_REGEX.containsMatchIn(inner.trim()) &&
            !inner.contains('\\') &&
            !inner.contains('^') &&
            !inner.contains('_') &&
            !inner.contains('=')
        ) {
            return true
        }
        return false
    }

    private fun findClosingDoubleDollar(s: String): Int = findUnescapedDoubleDollar(s, 0)

    private fun findUnescapedDoubleDollar(s: String, start: Int): Int {
        var i = start
        while (i < s.length - 1) {
            if (s[i] == '\\') {
                i += 2
                continue
            }
            if (s[i] == '$' && s[i + 1] == '$') return i
            i++
        }
        return -1
    }

    private fun findValidSingleDollarClose(s: String, start: Int): Int {
        var i = start
        while (i < s.length) {
            if (s[i] == '\\') {
                i += 2
                continue
            }
            if (s[i] == '$') {
                val prevNotSpace = i > start && !s[i - 1].isWhitespace()
                val nextNotDigit = i + 1 >= s.length || !s[i + 1].isDigit()
                if (prevNotSpace && nextNotDigit) {
                    return i
                }
                return -1
            }
            i++
        }
        return -1
    }

    private fun detectMathSegmentsInPlain(text: String, lineNum: Int): List<Token> {
        val triggers = MATH_TRIGGER_REGEX.findAll(text).toList()
        if (triggers.isEmpty()) return listOf(Token.Plain(text))

        val ranges = mutableListOf<IntRange>()
        for (match in triggers) {
            val triggerPos = match.range.first
            if (ranges.any { triggerPos in it }) continue
            val expanded = expandMathSpan(text, triggerPos, match.range.last)
            if (expanded != null && !expanded.isEmpty()) {
                if (ranges.isNotEmpty() && expanded.first <= ranges.last().last + 1) {
                    val prev = ranges.removeAt(ranges.lastIndex)
                    ranges.add(prev.first..maxOf(prev.last, expanded.last))
                } else {
                    ranges.add(expanded)
                }
            }
        }

        if (ranges.isEmpty()) return listOf(Token.Plain(text))

        val merged = mutableListOf<IntRange>()
        for (r in ranges) {
            if (merged.isEmpty()) {
                merged.add(r)
            } else {
                val prev = merged.last()
                val gap = text.substring(prev.last + 1, r.first)
                if (isBridgeableMathGap(gap)) {
                    merged[merged.lastIndex] = prev.first..r.last
                } else {
                    merged.add(r)
                }
            }
        }

        val out = mutableListOf<Token>()
        var cursor = 0
        for (r in merged) {
            if (r.first > cursor) {
                out.add(Token.Plain(text.substring(cursor, r.first)))
            }
            val rawMath = text.substring(r.first, r.last + 1).trim()
            if (rawMath.isNotEmpty()) {
                out.add(Token.Math(rawMath, displayMode = false, sourceLine = lineNum))
            }
            cursor = r.last + 1
        }
        if (cursor < text.length) {
            out.add(Token.Plain(text.substring(cursor)))
        }
        return out
    }

    private fun isBridgeableMathGap(gap: String): Boolean {
        if (gap.isBlank()) return true
        return gap.all { ch ->
            ch.isWhitespace() || ch in "+-=<>*/()[]{},|±×÷≤≥≠·•" || ch.isDigit()
        }
    }

    private fun expandMathSpan(text: String, triggerStart: Int, triggerEnd: Int): IntRange? {
        var right = triggerEnd + 1
        if (text[triggerStart] == '\\' || text[triggerStart] == '^' || text[triggerStart] == '_') {
            right = consumeFollowingGroup(text, right)
        }
        var left = triggerStart
        if ((text[triggerStart] == '^' || text[triggerStart] == '_') && left > 0) {
            left = consumePrecedingAtom(text, left - 1)
        }

        left = scanLeftThroughMath(text, left)
        right = scanRightThroughMath(text, right)

        while (left < right && text[left].isWhitespace()) left++
        while (right > left && text[right - 1].isWhitespace()) right--
        while (right > left && text[right - 1] in listOf('.', ',', ';', ':')) {
            right--
        }
        while (right > left && text[right - 1].isWhitespace()) right--

        while (left < right && text[left] == '(' && !hasMatchingCloseParen(text, left, right)) {
            left++
            while (left < right && text[left].isWhitespace()) left++
        }
        while (right > left && text[right - 1] == ')' && !hasMatchingOpenParen(text, left, right)) {
            right--
            while (right > left && text[right - 1].isWhitespace()) right--
        }

        return if (right > left) left until right else null
    }

    private fun hasMatchingCloseParen(text: String, start: Int, end: Int): Boolean {
        var depth = 0
        for (i in start until end) {
            if (text[i] == '(') depth++
            else if (text[i] == ')') depth--
        }
        return depth == 0
    }

    private fun hasMatchingOpenParen(text: String, start: Int, end: Int): Boolean {
        var depth = 0
        for (i in (end - 1) downTo start) {
            if (text[i] == ')') depth++
            else if (text[i] == '(') depth--
        }
        return depth == 0
    }

    private fun consumeFollowingGroup(text: String, startPos: Int): Int {
        var pos = startPos
        val n = text.length
        while (pos < n) {
            if (text[pos] == '{') {
                pos = skipBraces(text, pos)
                if (pos < n && (text[pos] == '^' || text[pos] == '_')) {
                    pos++
                    continue
                }
            } else if (pos > 0 && (text[pos - 1] == '^' || text[pos - 1] == '_') && text[pos] == '-') {
                pos++
                while (pos < n && text[pos].isLetterOrDigit()) pos++
            } else {
                break
            }
        }
        return pos
    }

    private fun consumePrecedingAtom(text: String, endInclusive: Int): Int {
        var i = endInclusive
        if (i < 0) return 0
        if (text[i] == '}' || text[i] == ')') {
            val openChar = if (text[i] == '}') '{' else '('
            val closeChar = text[i]
            var depth = 1
            i--
            while (i >= 0 && depth > 0) {
                if (text[i] == closeChar) depth++
                else if (text[i] == openChar) depth--
                i--
            }
            return (i + 1).coerceAtLeast(0)
        }
        while (i >= 0 && (text[i].isLetterOrDigit() || text[i] == '\\' || text[i] == '°')) {
            if (text[i] == '\\') {
                break
            }
            i--
        }
        return (i + 1).coerceAtLeast(0)
    }

    private fun skipBraces(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (c == '{') depth++
            else if (c == '}') {
                depth--
                if (depth == 0) return i + 1
            }
            i++
        }
        return text.length
    }

    private fun scanLeftThroughMath(text: String, initialLeft: Int): Int {
        var left = initialLeft
        var inBraceDepth = 0
        while (left > 0) {
            val prevIdx = left - 1
            val ch = text[prevIdx]
            if (ch == '}') inBraceDepth++
            else if (ch == '{') {
                if (inBraceDepth > 0) inBraceDepth--
                else break
            }

            if (ch in listOf(':', ';', '?', '!', '\n')) break

            if (ch.isWhitespace()) {
                var j = prevIdx
                while (j >= 0 && text[j].isWhitespace()) j--
                if (j < 0) break
                val tokenChar = text[j]
                if (tokenChar in listOf(':', ';', '?', '!', '.', '\n')) break
                if (tokenChar == ',') break

                if (tokenChar.isLetter()) {
                    var wordStart = j
                    while (wordStart > 0 && text[wordStart - 1].isLetter()) wordStart--
                    val word = text.substring(wordStart, j + 1)
                    val isCommand = wordStart > 0 && text[wordStart - 1] == '\\'
                    val hasMathAttachLeft = wordStart > 0 && text[wordStart - 1].let {
                        it.isDigit() || it == '^' || it == '_' || it == '}'
                    }
                    if (!isCommand && !hasMathAttachLeft && word.length >= 2 && word.lowercase() !in MATH_WORDS) {
                        break
                    }
                    if (!isCommand && !hasMathAttachLeft && word.length == 1 && word in setOf("a", "A", "I")) {
                        val rightNonSpace = text.substring(left).trimStart().firstOrNull()
                        if (rightNonSpace !in listOf('=', '+', '-', '*', '/', '<', '>', '^', '_', '±', '×', '÷', '≤', '≥', '≠')) {
                            break
                        }
                    }
                }
                left = prevIdx
                continue
            }

            if (ch == '(') {
                left = prevIdx
                continue
            }

            if (ch.isLetterOrDigit() || ch in "+-=<>*/()[],.|^_{}\\°±×÷≤≥≠∞→∑∫·") {
                left = prevIdx
            } else {
                break
            }
        }
        return left
    }

    private fun scanRightThroughMath(text: String, initialRight: Int): Int {
        var right = initialRight
        val n = text.length
        while (right < n) {
            val ch = text[right]
            if (ch in listOf(':', ';', '?', '!', '\n')) break

            if (ch == '{') {
                right = skipBraces(text, right)
                continue
            }

            if (ch == '\\') {
                var j = right + 1
                while (j < n && text[j].isLetter()) j++
                right = consumeFollowingGroup(text, j)
                continue
            }

            if (ch == '.' && (right + 1 >= n || text[right + 1].isWhitespace())) {
                break
            }

            if (ch == ',' && right + 1 < n) {
                val afterComma = text.substring(right + 1).trimStart()
                val nextWord = afterComma.takeWhile { it.isLetter() }
                if (nextWord.length >= 2 && nextWord.lowercase() !in MATH_WORDS) {
                    break
                }
            }

            if (ch.isWhitespace()) {
                var j = right
                while (j < n && text[j].isWhitespace()) j++
                if (j >= n) break
                val nextCh = text[j]
                if (nextCh in listOf(':', ';', '?', '!')) break

                if (nextCh.isLetter()) {
                    var wordEnd = j
                    while (wordEnd < n && text[wordEnd].isLetter()) wordEnd++
                    val word = text.substring(j, wordEnd)
                    val followedByScript = wordEnd < n && (text[wordEnd] == '^' || text[wordEnd] == '_' || text[wordEnd].isDigit())
                    if (!followedByScript && word.length >= 2 && word.lowercase() !in MATH_WORDS) {
                        break
                    }
                    if (!followedByScript && word.length == 1 && word in setOf("a", "A", "I")) {
                        val afterSingle = text.substring(wordEnd).trimStart().firstOrNull()
                        if (afterSingle !in listOf('=', '+', '-', '*', '/', '<', '>', '^', '_', '±', '×', '÷', '≤', '≥', '≠')) {
                            break
                        }
                    }
                }
                right = j
                continue
            }

            if (ch == '(') {
                val inner = text.substring(right + 1)
                val firstToken = inner.trimStart().takeWhile { it.isLetter() }
                val afterFirstToken = inner.trimStart().drop(firstToken.length).firstOrNull()
                if (firstToken.length >= 2 &&
                    firstToken.lowercase() !in MATH_WORDS &&
                    afterFirstToken?.isWhitespace() == true &&
                    !inner.contains('\\') &&
                    !inner.contains('^') &&
                    !inner.contains('_')
                ) {
                    break
                }
                right++
                continue
            }

            if (ch.isLetterOrDigit() || ch in "+-=<>*/()[].,|^_{}\\°±×÷≤≥≠∞→∑∫·") {
                right++
            } else {
                break
            }
        }
        return right
    }

    private fun appendTokensHtml(tokens: List<Token>, out: StringBuilder) {
        tokens.forEach { tok ->
            when (tok) {
                is Token.Plain -> {
                    out.append(renderInlineMarkdown(tok.text))
                }
                is Token.Math -> {
                    val safeTex = sanitizeLatex(tok.latex)
                    out.append("<span class=\"math-wrap\"><span class=\"math-span\" data-line=\"")
                    out.append(tok.sourceLine)
                    out.append("\" data-display=\"")
                    out.append(if (tok.displayMode) "1" else "0")
                    out.append("\" data-tex=\"")
                    out.append(escapeHtmlAttr(safeTex))
                    out.append("\"></span></span>")
                }
            }
        }
    }

    private fun renderInlineMarkdown(plain: String): String {
        val escaped = escapeHtml(plain)
        val withBold = BOLD_REGEX.replace(escaped) { mr ->
            "<strong>${mr.groupValues[1]}</strong>"
        }
        val withItalic = ITALIC_REGEX.replace(withBold) { mr ->
            "<em>${mr.groupValues[1]}</em>"
        }
        return wrapSymbolsOutsideTags(withItalic)
    }

    private fun wrapSymbolsOutsideTags(html: String): String {
        val sb = StringBuilder(html.length)
        var i = 0
        while (i < html.length) {
            val ch = html[i]
            if (ch == '<') {
                val endTag = html.indexOf('>', i)
                if (endTag > i) {
                    sb.append(html, i, endTag + 1)
                    i = endTag + 1
                    continue
                }
            }
            if (ch == '&') {
                val semi = html.indexOf(';', i)
                if (semi > i && semi - i <= 8) {
                    sb.append(html, i, semi + 1)
                    i = semi + 1
                    continue
                }
            }
            if (ch.code > 127) {
                sb.append("<span class=\"sym-font\">").append(ch).append("</span>")
            } else {
                sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    private fun wrapSymbolsPlain(escapedText: String): String = wrapSymbolsOutsideTags(escapedText)

    private val BOLD_REGEX = Regex("""\*\*(?=\S)(.+?)(?<=\S)\*\*""")
    private val ITALIC_REGEX = Regex("""(?<!\*)\*(?=\S)([^\*]+?)(?<=\S)\*(?!\*)""")

    private fun sanitizeLatex(raw: String): String {
        val cleanedCmds = TextNormalizationUtils.stripUnsafeLatexCommands(raw)
        val normalizedSymbols = cleanedCmds
            .replace("²", "^{2}")
            .replace("³", "^{3}")
            .replace("°", "^{\\circ}")
            .replace("×", "\\times ")
            .replace("÷", "\\div ")
            .replace("≤", "\\le ")
            .replace("≥", "\\ge ")
            .replace("≠", "\\ne ")
            .replace("±", "\\pm ")
            .replace("∞", "\\infty ")
            .replace("→", "\\to ")
            .replace("·", "\\cdot ")
            .replace("µ", "\\mu ")
            .replace("Ω", "\\Omega ")

        // Ensure multi-character or signed scripts like 10^-3 or x_12 group properly in KaTeX
        return BARE_SCRIPT_ARG_REGEX.replace(normalizedSymbols) { mr ->
            val start = mr.range.first
            val prevIsEscape = start > 0 && normalizedSymbols[start - 1] == '\\'
            if (prevIsEscape) mr.value else "${mr.groupValues[1]}{${mr.groupValues[2]}}"
        }
    }

    private fun escapeHtml(s: String): String {
        val sb = StringBuilder(s.length + 16)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun escapeHtmlAttr(s: String): String = escapeHtml(s)

    private fun buildStylesheet(pageWidthPx: Int): String = """
        @font-face {
            font-family: 'STIXTwoText';
            src: url('file:///android_asset/fonts/stix-two-text-latin-400-normal.woff2') format('woff2');
            font-weight: 400;
            font-style: normal;
        }
        @font-face {
            font-family: 'STIXTwoText';
            src: url('file:///android_asset/fonts/stix-two-text-latin-700-normal.woff2') format('woff2');
            font-weight: 700;
            font-style: normal;
        }
        @font-face {
            font-family: 'STIXTwoText';
            src: url('file:///android_asset/fonts/stix-two-text-latin-400-italic.woff2') format('woff2');
            font-weight: 400;
            font-style: italic;
        }
        @font-face {
            font-family: 'STIXTwoText';
            src: url('file:///android_asset/fonts/stix-two-text-latin-700-italic.woff2') format('woff2');
            font-weight: 700;
            font-style: italic;
        }
        * { box-sizing: border-box; }
        html, body {
            margin: 0;
            padding: 0;
            width: ${pageWidthPx}px;
            background: #FFFFFF;
            color: #000000;
            -webkit-text-size-adjust: none;
            font-family: 'STIXTwoText', 'KaTeX_Main', 'KaTeX_AMS', Georgia, serif;
        }
        .page {
            width: ${pageWidthPx}px;
            padding: 64px 72px;
            background: #FFFFFF;
            color: #000000;
            font-size: 42px;
            line-height: 1.65;
            overflow-wrap: break-word;
            word-wrap: break-word;
        }
        .sym-font {
            font-family: 'STIXTwoText', 'KaTeX_Main', 'KaTeX_AMS', 'KaTeX_Math', serif;
        }
        .sv-answer-banner {
            font-size: 28px;
            font-weight: 700;
            letter-spacing: 0.14em;
            color: #52625F;
            text-transform: uppercase;
            margin-bottom: 18px;
            padding-bottom: 10px;
            border-bottom: 2px solid #E1E5E1;
        }
        .exam-section-gap {
            height: 24px;
            margin-top: 12px;
            border-top: 1px solid #E1E5E1;
        }
        .exam-heading {
            font-weight: 700;
            font-size: 46px;
            line-height: 1.45;
            letter-spacing: 0.02em;
            margin-bottom: 10px;
        }
        .exam-stem-item { margin-bottom: 6px; }
        .exam-stem-last { margin-bottom: 18px; }
        .exam-line { min-height: 1em; margin-bottom: 6px; }
        .blank-line { height: 24px; }
        .exam-row { display: flex; align-items: baseline; width: 100%; margin-bottom: 8px; }
        .exam-num {
            flex: 0 0 138px;
            width: 138px;
            padding-right: 18px;
            font-weight: 700;
            color: #000000;
        }
        .exam-part {
            display: flex;
            align-items: baseline;
            width: 100%;
            margin: 8px 0 18px 0;
        }
        .exam-part-num {
            flex: 0 0 124px;
            width: 124px;
            padding-right: 16px;
            font-weight: 700;
            color: #000000;
        }
        .exam-part-body {
            flex: 1 1 auto;
            min-width: 0;
        }
        .exam-part-body > *:last-child { margin-bottom: 0; }
        .exam-body, .bullet-body { flex: 1 1 auto; min-width: 0; }
        .bullet-row { display: flex; align-items: baseline; width: 100%; padding-left: 16px; margin-bottom: 8px; }
        .bullet-dot { flex: 0 0 38px; width: 38px; font-weight: 700; }
        .display-math-block { width: 100%; margin: 18px 0; text-align: center; }
        .math-wrap { display: inline-block; max-width: 100%; vertical-align: middle; }
        .display-math-block .math-wrap { display: block; width: 100%; }
        .katex { font-size: 1.06em; color: #000000; }
        .katex-display { margin: 0.35em 0; }
        .math-err-preview {
            color: #B42318;
            background: rgba(180, 35, 24, 0.08);
            padding: 2px 8px;
            border-radius: 6px;
            font-family: 'STIXTwoText', serif;
        }
        .math-err-saved {
            color: #000000;
            font-family: 'STIXTwoText', serif;
        }
        .sv-sym-err {
            color: #B42318;
            background: rgba(180, 35, 24, 0.12);
            border-radius: 4px;
            padding: 0 4px;
        }
        .sv-table-wrap { width: 100%; margin: 16px 0; }
        .sv-table {
            width: 100%;
            border-collapse: collapse;
            table-layout: fixed;
            font-size: 0.92em;
        }
        .sv-table th, .sv-table td {
            border: 2px solid #2A3230;
            padding: 12px 14px;
            vertical-align: top;
            text-align: left;
            overflow-wrap: anywhere;
            word-break: break-word;
        }
        .sv-table th {
            background: #EDF3F2;
            font-weight: 700;
        }
        .sv-pic-wrap {
            width: 100%;
            margin: 18px 0;
            text-align: center;
        }
        .sv-pic-img {
            display: block;
            max-width: 100%;
            max-height: 1800px;
            width: auto;
            height: auto;
            margin: 0 auto;
            border-radius: 8px;
            object-fit: contain;
        }
        .sv-pic-cap {
            margin-top: 8px;
            font-size: 0.8em;
            color: #425250;
            font-style: italic;
        }
    """.trimIndent()

    private const val RENDER_SCRIPT = """
<script>
window.__svReady = false;
window.__svReport = [];
window.__svGlyphCache = {};
window.__svNotdefRef = null;

function __svFriendlyKatexMessage(errMsg, tex, line) {
    var s = String(errMsg || '');
    if (s.indexOf('Undefined control sequence') >= 0) {
        var idx = s.indexOf(':');
        var cmd = idx >= 0 ? s.substring(idx + 1).trim().split(/\s+/)[0] : '';
        return (cmd ? ('Unknown command ' + cmd) : 'Unknown command') + ' in line ' + line;
    }
    if (s.indexOf("Expected '}'") >= 0 || s.indexOf("Expected '{'") >= 0 ||
        s.indexOf('brace') >= 0 || s.indexOf('EOF') >= 0 || s.indexOf("Extra '}'") >= 0) {
        return 'Check the brackets in line ' + line;
    }
    return 'Check the maths syntax in line ' + line;
}

function __svGetNotdefRef() {
    if (window.__svNotdefRef !== null) return window.__svNotdefRef;
    try {
        var c = document.createElement('canvas');
        c.width = 32;
        c.height = 32;
        var ctx = c.getContext('2d');
        ctx.font = "24px 'STIXTwoText', 'KaTeX_Main', serif";
        ctx.fillStyle = '#000';
        ctx.clearRect(0, 0, 32, 32);
        ctx.fillText('\uFFFF', 2, 24);
        window.__svNotdefRef = ctx.getImageData(0, 0, 32, 32).data;
    } catch (e) {
        window.__svNotdefRef = [];
    }
    return window.__svNotdefRef;
}

function __svIsCharUnsupported(ch) {
    if (!ch || ch.charCodeAt(0) <= 127) return false;
    if (ch === '\uFFFD') return true;
    if (ch in window.__svGlyphCache) return window.__svGlyphCache[ch];
    var unsupported = false;
    try {
        var ref = __svGetNotdefRef();
        if (ref && ref.length > 0) {
            var c = document.createElement('canvas');
            c.width = 32;
            c.height = 32;
            var ctx = c.getContext('2d');
            ctx.font = "24px 'STIXTwoText', 'KaTeX_Main', serif";
            ctx.fillStyle = '#000';
            ctx.clearRect(0, 0, 32, 32);
            ctx.fillText(ch, 2, 24);
            var data = ctx.getImageData(0, 0, 32, 32).data;
            var same = true;
            for (var k = 0; k < data.length; k++) {
                if (data[k] !== ref[k]) { same = false; break; }
            }
            unsupported = same;
        }
    } catch (e) {
        unsupported = false;
    }
    window.__svGlyphCache[ch] = unsupported;
    return unsupported;
}

function __svRenderRoot(rootEl) {
    var pageEl = document.getElementById('sv-page');
    var isPreview = pageEl && pageEl.getAttribute('data-preview') === '1';
    var spans = rootEl.querySelectorAll('.math-span');
    for (var i = 0; i < spans.length; i++) {
        var el = spans[i];
        var tex = el.getAttribute('data-tex') || '';
        var disp = el.getAttribute('data-display') === '1';
        var line = parseInt(el.getAttribute('data-line') || '1', 10) || 1;
        try {
            katex.render(tex, el, {
                displayMode: disp,
                throwOnError: true,
                strict: false,
                trust: false,
                maxExpand: 20,
                maxSize: 10,
                macros: {
                    "\\href": "\\text{[blocked]}",
                    "\\url": "\\text{[blocked]}",
                    "\\includegraphics": "\\text{[blocked]}",
                    "\\htmlClass": "\\text{[blocked]}",
                    "\\htmlId": "\\text{[blocked]}",
                    "\\htmlStyle": "\\text{[blocked]}",
                    "\\htmlData": "\\text{[blocked]}"
                }
            });
            el.removeAttribute('data-err');
        } catch (e) {
            el.className = isPreview ? 'math-err-preview' : 'math-err-saved';
            el.textContent = tex;
            var msg = __svFriendlyKatexMessage(e && e.message ? e.message : '', tex, line);
            el.setAttribute('data-err', msg);
            el.setAttribute('data-err-line', String(line));
            el.setAttribute('data-err-kind', 'LATEX');
        }
    }

    if (isPreview) {
        var symSpans = rootEl.querySelectorAll('.sym-font');
        for (var s = 0; s < symSpans.length; s++) {
            var se = symSpans[s];
            var ch = se.textContent || '';
            if (__svIsCharUnsupported(ch)) {
                var blk = se.closest('.sv-blk');
                var bLine = blk ? (parseInt(blk.getAttribute('data-line') || '1', 10) || 1) : 1;
                se.className = 'sv-sym-err';
                se.setAttribute('data-err', 'Symbol not supported in line ' + bLine);
                se.setAttribute('data-err-line', String(bLine));
                se.setAttribute('data-err-kind', 'SYMBOL');
            }
        }
    }

    var wraps = rootEl.querySelectorAll('.math-wrap, .display-math-block');
    for (var j = 0; j < wraps.length; j++) {
        var wrap = wraps[j];
        var inner = wrap.querySelector('.katex') || wrap.firstElementChild;
        if (!inner) continue;
        var parentBox = wrap.closest('.sv-table td, .sv-table th, .exam-part-body, .exam-body, .bullet-body, .display-math-block, .page');
        var availW = parentBox ? parentBox.clientWidth : (pageEl.clientWidth - 144);
        if (availW <= 40) continue;
        inner.style.transform = '';
        wrap.style.width = '';
        wrap.style.height = '';
        var sw = inner.scrollWidth;
        if (sw > availW - 4) {
            var ratio = Math.max(0.38, (availW - 8) / sw);
            inner.style.display = 'inline-block';
            inner.style.transformOrigin = 'left top';
            inner.style.transform = 'scale(' + ratio + ')';
            var rect = inner.getBoundingClientRect();
            wrap.style.display = 'inline-block';
            wrap.style.width = Math.ceil(availW) + 'px';
            wrap.style.height = Math.ceil(rect.height + 4) + 'px';
            wrap.style.overflow = 'visible';
        }
    }
}

function __svCollectErrors() {
    var errs = [];
    var els = document.querySelectorAll('[data-err]');
    for (var i = 0; i < els.length; i++) {
        var el = els[i];
        errs.push({
            line: parseInt(el.getAttribute('data-err-line') || '1', 10) || 1,
            message: el.getAttribute('data-err') || 'Formula error',
            snippet: (el.textContent || '').substring(0, 48),
            kind: el.getAttribute('data-err-kind') || 'LATEX'
        });
    }
    window.__svReport = errs;
    if (window.SvBridge && typeof window.SvBridge.onRenderReport === 'function') {
        try {
            window.SvBridge.onRenderReport(JSON.stringify(errs));
        } catch (e) {}
    }
}

function __svPatchBlocks(blocksJson) {
    try {
        var nextBlocks = typeof blocksJson === 'string' ? JSON.parse(blocksJson) : blocksJson;
        var page = document.getElementById('sv-page');
        if (!page) return false;
        var existingByHash = {};
        var children = Array.prototype.slice.call(page.children);
        for (var i = 0; i < children.length; i++) {
            var h = children[i].getAttribute('data-hash');
            if (h) {
                if (!existingByHash[h]) existingByHash[h] = [];
                existingByHash[h].push(children[i]);
            }
        }
        var newNodes = [];
        var newlyInserted = [];
        var tmp = document.createElement('div');
        for (var j = 0; j < nextBlocks.length; j++) {
            var item = nextBlocks[j];
            var bucket = existingByHash[item.h];
            if (bucket && bucket.length > 0) {
                newNodes.push(bucket.shift());
            } else {
                tmp.innerHTML = item.html;
                var node = tmp.firstElementChild;
                if (node) {
                    newNodes.push(node);
                    newlyInserted.push(node);
                }
            }
        }
        while (page.firstChild) page.removeChild(page.firstChild);
        for (var k = 0; k < newNodes.length; k++) {
            page.appendChild(newNodes[k]);
        }
        for (var m = 0; m < newlyInserted.length; m++) {
            __svRenderRoot(newlyInserted[m]);
        }
        __svCollectErrors();
        window.__svReady = true;
        return true;
    } catch (e) {
        return false;
    }
}

function __svAwaitImagesAndFonts() {
    var imgs = document.querySelectorAll('img');
    var imgPromises = [];
    for (var i = 0; i < imgs.length; i++) {
        (function(img) {
            if (!img.complete) {
                imgPromises.push(new Promise(function(resolve) {
                    img.addEventListener('load', resolve, { once: true });
                    img.addEventListener('error', resolve, { once: true });
                }));
            }
        })(imgs[i]);
    }
    var fontPromise = (document.fonts && document.fonts.ready) ? document.fonts.ready : Promise.resolve();
    Promise.all([fontPromise].concat(imgPromises)).then(function() {
        window.__svReady = true;
    });
}

(function() {
    var page = document.getElementById('sv-page');
    if (page) {
        __svRenderRoot(page);
    }
    __svCollectErrors();
    __svAwaitImagesAndFonts();
})();
</script>
"""
}

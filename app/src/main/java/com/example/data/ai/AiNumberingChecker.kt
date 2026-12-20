package com.example.data.ai

data class ParsedQuestionNumber(
    val displayText: String,
    val segments: List<Int>,
    val fromQuestionKeyword: Boolean
)

data class NumberingCheckReport(
    val notice: String? = null,
    val missingFromMemo: List<String> = emptyList(),
    val extraInMemo: List<String> = emptyList(),
    val questionSkips: List<String> = emptyList()
) {
    val hasIssues: Boolean get() = !notice.isNullOrBlank()
}

/**
 * Pure on-device question/memo numbering check using only already-extracted [PaperTextLine]s
 * between each cut's `start_line_id` (inclusive) and `next_line_id` (exclusive).
 * Makes zero network or Gemini calls and never blocks saving.
 */
object AiNumberingChecker {

    @Volatile
    private var cachedKeywordAlt: String = ""

    @Volatile
    private var cachedQuestionKeywordRegex: Regex = buildQuestionKeywordRegex(AiQuestionFinder.getQuestionKeywordRegexAlternation())

    @Volatile
    private var cachedInlineQuestionKeywordRegex: Regex = buildInlineQuestionKeywordRegex(AiQuestionFinder.getQuestionKeywordRegexAlternation())

    private fun buildQuestionKeywordRegex(alt: String): Regex =
        Regex("""^(?iu)(?:$alt)(?:\s*/\s*(?:$alt))?\s+(\d+(?:\.\d+)*)""")

    private fun buildInlineQuestionKeywordRegex(alt: String): Regex =
        Regex("""(?<![\p{L}\p{N}])(?iu)(?:$alt)(?:\s*/\s*(?:$alt))?\s+(\d+(?:\.\d+)*)""")

    private fun ensureRegexesCurrent() {
        val alt = AiQuestionFinder.getQuestionKeywordRegexAlternation()
        if (alt != cachedKeywordAlt) {
            cachedKeywordAlt = alt
            cachedQuestionKeywordRegex = buildQuestionKeywordRegex(alt)
            cachedInlineQuestionKeywordRegex = buildInlineQuestionKeywordRegex(alt)
        }
    }

    private val HIERARCHICAL_NUMBER_REGEX =
        Regex("""^(\d+(?:\.\d+)+)""")

    private val MULTI_CHAR_UNITS = setOf(
        "cm", "mm", "km", "dm", "um", "nm", "pm",
        "kg", "mg", "ug",
        "ms", "ns", "us", "min", "mins", "hr", "hrs", "sec", "secs",
        "ml", "kl", "dl",
        "mol", "mmol", "kmol",
        "hz", "khz", "mhz", "ghz",
        "pa", "kpa", "mpa", "gpa",
        "kj", "mj", "gj",
        "kn", "mn",
        "kw", "mw", "gw",
        "mv", "kv", "ma", "ka",
        "ohm", "ohms", "cal", "kcal", "rad", "deg",
        "bar", "atm", "torr", "ev", "kev", "mev",
        "cm2", "cm3", "m2", "m3", "dm3",
        "m/s", "km/h", "m/s2", "kg/m3", "g/cm3", "mol/dm3", "j/kg",
        "metre", "metres", "meter", "meters",
        "gram", "grams", "kilogram", "kilograms",
        "litre", "litres", "liter", "liters",
        "second", "seconds", "minute", "minutes", "hour", "hours",
        "°c", "°f"
    )

    private val LOWERCASE_SINGLE_UNITS = setOf("m", "g", "s", "l")
    private val CASE_SENSITIVE_SINGLE_UNITS = setOf("N", "J", "W", "V", "K", "Ω")

    private val INLINE_HIERARCHICAL_NUMBER_REGEX =
        Regex("""(?<![0-9.,])(\d+(?:\.\d+)+)""")

    private val TABLE_CELL_SPLIT_REGEX =
        Regex("""\s*\|\s*|\t+| {2,}""")

    fun checkResultNumbering(
        qDoc: ExtractedPaperDocument,
        qStartLineId: String,
        qNextLineId: String?,
        mDoc: ExtractedPaperDocument?,
        mStartLineId: String?,
        mNextLineId: String?
    ): NumberingCheckReport {
        if (mDoc == null || mStartLineId.isNullOrBlank()) {
            return NumberingCheckReport()
        }

        val qLines = extractLinesInSpan(qDoc, qStartLineId, qNextLineId)
        val mLines = extractLinesInSpan(mDoc, mStartLineId, mNextLineId)

        val qNumbers = extractDistinctNumbers(qLines)
        val mLeadingNumbers = extractDistinctNumbers(mLines)
        val mCoverageNumbers = extractMemoCoverageNumbers(mLines, mLeadingNumbers)

        // If the question or the memo has no numbers at all, show no notice.
        if (qNumbers.isEmpty() || mCoverageNumbers.isEmpty()) {
            return NumberingCheckReport()
        }

        // 1. Memo covers the question: every number in the question must appear in the memo
        //    (at line start, anywhere in a line, or in a table cell)
        //    exactly or as a child of it (e.g. 1.1 is covered by 1.1.1).
        val missingFromMemo = qNumbers.filter { qNum ->
            mCoverageNumbers.none { mNum -> isSameOrChild(candidate = mNum, parent = qNum) }
        }.map { it.displayText }

        // 2. Memo too wide: a leading number in the memo that is not in the question and is not a
        //    child of one (for example 1.6 or Question 3). If the question lists sub-questions
        //    (e.g. 1.1, 1.2), the parent "Question 1" heading does not cover unrelated sibling 1.6.
        val qRootsWithSubQuestions = qNumbers
            .filter { it.segments.size >= 2 }
            .map { it.segments[0] }
            .toSet()
        val extraInMemo = mLeadingNumbers.filter { mNum ->
            qNumbers.none { qNum ->
                if (qNum.segments.size == 1 && mNum.segments.size >= 2 && qNum.segments[0] in qRootsWithSubQuestions) {
                    false
                } else {
                    isSameOrChild(candidate = mNum, parent = qNum)
                }
            }
        }.map { it.displayText }

        // 3. Question gaps: sub-numbers at one level must run without gaps (1.1, 1.2, 1.4 -> 1.3).
        val questionSkips = findQuestionSequenceGaps(qNumbers)

        val notices = buildList {
            if (missingFromMemo.isNotEmpty()) {
                add("Memo may be missing: ${missingFromMemo.joinToString(", ")}")
            }
            if (extraInMemo.isNotEmpty()) {
                add("Memo also includes: ${extraInMemo.joinToString(", ")}")
            }
            if (questionSkips.isNotEmpty()) {
                add("Question skips ${questionSkips.joinToString(", ")}")
            }
        }

        return NumberingCheckReport(
            notice = notices.takeIf { it.isNotEmpty() }?.joinToString("\n"),
            missingFromMemo = missingFromMemo,
            extraInMemo = extraInMemo,
            questionSkips = questionSkips
        )
    }

    fun extractLinesInSpan(
        doc: ExtractedPaperDocument,
        startLineId: String,
        nextLineId: String?
    ): List<PaperTextLine> {
        val cleanStart = startLineId.trim()
        val cleanNext = nextLineId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanStart.isEmpty()) return emptyList()

        val collected = mutableListOf<PaperTextLine>()
        var started = false
        for (page in doc.pages) {
            for (line in page.lines) {
                if (!started) {
                    if (line.id == cleanStart) {
                        started = true
                        collected.add(line)
                    }
                } else {
                    if (cleanNext != null && line.id == cleanNext) {
                        return collected
                    }
                    collected.add(line)
                }
            }
        }
        return collected
    }

    fun extractDistinctNumbers(lines: List<PaperTextLine>): List<ParsedQuestionNumber> {
        val seenSegments = LinkedHashSet<List<Int>>()
        val result = mutableListOf<ParsedQuestionNumber>()
        for (line in lines) {
            val parsed = parseLeadingNumber(line.text) ?: continue
            if (seenSegments.add(parsed.segments)) {
                result.add(parsed)
            }
        }
        return result
    }

    private fun extractMemoCoverageNumbers(
        mLines: List<PaperTextLine>,
        leadingNumbers: List<ParsedQuestionNumber>
    ): List<ParsedQuestionNumber> {
        val seenSegments = LinkedHashSet<List<Int>>()
        val result = ArrayList<ParsedQuestionNumber>(leadingNumbers.size + 8)
        for (item in leadingNumbers) {
            if (seenSegments.add(item.segments)) {
                result.add(item)
            }
        }
        for (line in mLines) {
            val cells = line.text.split(TABLE_CELL_SPLIT_REGEX)
            val candidatesToScan = if (cells.size > 1) cells + line.text else listOf(line.text)
            for (chunk in candidatesToScan) {
                val trimmedChunk = chunk.trim()
                if (trimmedChunk.isEmpty()) continue
                parseLeadingNumber(trimmedChunk)?.let { parsedCell ->
                    if (seenSegments.add(parsedCell.segments)) {
                        result.add(parsedCell)
                    }
                }
                ensureRegexesCurrent()
                for (match in cachedInlineQuestionKeywordRegex.findAll(trimmedChunk)) {
                    val numStr = match.groupValues[1]
                    val remainder = trimmedChunk.substring(match.range.last + 1)
                    if (!hasValidBoundary(remainder)) continue
                    val parts = parsePositiveSegments(numStr) ?: continue
                    if (seenSegments.add(parts)) {
                        val display = if (parts.size == 1) "Question ${parts[0]}" else parts.joinToString(".")
                        result.add(
                            ParsedQuestionNumber(
                                displayText = display,
                                segments = parts,
                                fromQuestionKeyword = true
                            )
                        )
                    }
                }
                for (match in INLINE_HIERARCHICAL_NUMBER_REGEX.findAll(trimmedChunk)) {
                    val numStr = match.groupValues[1]
                    val startIdx = match.range.first
                    if (startIdx > 0) {
                        val charBefore = trimmedChunk[startIdx - 1]
                        val validBefore = charBefore.isWhitespace() ||
                            charBefore == '(' ||
                            charBefore == '[' ||
                            charBefore == '|' ||
                            charBefore == ':' ||
                            charBefore == ';' ||
                            charBefore == '-' ||
                            charBefore == '–' ||
                            charBefore == '/' ||
                            charBefore == '•' ||
                            charBefore == ','
                        if (!validBefore) continue
                        val prefixBeforeMatch = trimmedChunk.substring(0, startIdx).trimEnd()
                        val lastNonSpace = prefixBeforeMatch.lastOrNull()
                        val partsPeek = parsePositiveSegments(numStr) ?: continue
                        if (partsPeek.size == 2 &&
                            lastNonSpace in setOf('=', '≈', '<', '>', '+', '×', '÷', '*', '^')
                        ) {
                            continue
                        }
                    }
                    val remainder = trimmedChunk.substring(match.range.last + 1)
                    if (!hasValidBoundary(remainder)) continue
                    val parts = parsePositiveSegments(numStr) ?: continue
                    if (looksLikeMeasurementOrValue(remainder)) continue
                    if (seenSegments.add(parts)) {
                        result.add(
                            ParsedQuestionNumber(
                                displayText = parts.joinToString("."),
                                segments = parts,
                                fromQuestionKeyword = false
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    fun parseLeadingNumber(rawText: String): ParsedQuestionNumber? {
        val trimmed = rawText.trimStart()
        if (trimmed.isEmpty()) return null

        // Pattern A: "Question 2" / "Vraag 2" / "UMBUZO 2.1" / "POTŠIŠO 2" / extra words
        ensureRegexesCurrent()
        cachedQuestionKeywordRegex.find(trimmed)?.let { match ->
            val numStr = match.groupValues[1]
            val remainder = trimmed.substring(match.range.last + 1)
            if (!hasValidBoundary(remainder)) return null
            val parts = parsePositiveSegments(numStr) ?: return null
            val display = if (parts.size == 1) "Question ${parts[0]}" else parts.joinToString(".")
            return ParsedQuestionNumber(
                displayText = display,
                segments = parts,
                fromQuestionKeyword = true
            )
        }

        // Pattern B: "1.1", "1.2.3", etc.
        HIERARCHICAL_NUMBER_REGEX.find(trimmed)?.let { match ->
            val numStr = match.groupValues[1]
            val remainder = trimmed.substring(match.range.last + 1)
            if (!hasValidBoundary(remainder)) return null
            val parts = parsePositiveSegments(numStr) ?: return null
            if (looksLikeMeasurementOrValue(remainder)) return null
            return ParsedQuestionNumber(
                displayText = parts.joinToString("."),
                segments = parts,
                fromQuestionKeyword = false
            )
        }

        return null
    }

    private fun hasValidBoundary(remainder: String): Boolean {
        if (remainder.isEmpty()) return true
        val first = remainder[0]
        // Must NOT be followed directly by more digits or another decimal segment digit.
        if (first.isDigit()) return false
        if (first == '.' && remainder.getOrNull(1)?.isDigit() == true) return false
        return first.isWhitespace() ||
            first == ')' ||
            first == ']' ||
            first == '.' ||
            first == ':' ||
            first == '-' ||
            first == '–' ||
            first == ',' ||
            first == ';' ||
            first.isLetter()
    }

    private fun parsePositiveSegments(raw: String): List<Int>? {
        val tokens = raw.split('.')
        if (tokens.isEmpty()) return null
        val segments = ArrayList<Int>(tokens.size)
        for (tok in tokens) {
            if (tok.isEmpty() || tok.startsWith('0')) return null
            val n = tok.toIntOrNull() ?: return null
            if (n <= 0) return null
            segments.add(n)
        }
        return segments
    }

    fun looksLikeMeasurementOrValue(remainder: String): Boolean {
        if (remainder.isEmpty()) return false
        val first = remainder[0]
        // e.g. "1.15)" or "1.1: ..." or "1.1. Text" are numbering delimiters
        if (first == ')' || first == ']' || first == ':' || first == '.') return false
        // Must have space or immediate symbol/unit to inspect; if text starts directly with uppercase letter (OCR), treat as question
        if (!first.isWhitespace()) {
            return first == '%' || first == '°' || first == '=' || first == '<' || first == '>' ||
                first == '+' || first == '×' || first == '÷' || first == '/' || first == '*'
        }
        val afterSpace = remainder.trimStart()
        if (afterSpace.isEmpty()) return false
        if (afterSpace.startsWith("%") || afterSpace.startsWith("°") ||
            afterSpace[0] in setOf('=', '<', '>', '+', '×', '÷', '/', '*')
        ) {
            return true
        }
        val rawFirstWord = afterSpace.takeWhile { !it.isWhitespace() }
        val cleanWord = rawFirstWord.trimEnd('.', ',', ';', ':', ')')
        if (cleanWord.isEmpty()) return false
        val lower = cleanWord.lowercase()
        if (lower in MULTI_CHAR_UNITS) return true
        if (cleanWord in LOWERCASE_SINGLE_UNITS) {
            val afterWord = afterSpace.substring(rawFirstWord.length).trimStart()
            // e.g. "1.15 m" or "1.15 m above" or "1.15 m/s" or "1.15 m^2"
            if (rawFirstWord == cleanWord || rawFirstWord.endsWith(".") || rawFirstWord.endsWith(",")) {
                if (afterWord.isEmpty() || afterWord[0].isLowerCase() || !afterWord[0].isLetter()) {
                    return true
                }
            }
        }
        if (cleanWord in CASE_SENSITIVE_SINGLE_UNITS) {
            val afterWord = afterSpace.substring(rawFirstWord.length).trimStart()
            if (afterWord.isEmpty() || afterWord.startsWith("·") || afterWord.startsWith("/") || afterWord.startsWith("^")) {
                return true
            }
        }
        if (lower.startsWith("m·s") || lower.startsWith("m.s") || lower.startsWith("m/s") ||
            lower.startsWith("km/h") || lower.startsWith("mol·dm") || lower.startsWith("g/cm")
        ) {
            return true
        }
        return false
    }

    private fun isSameOrChild(candidate: ParsedQuestionNumber, parent: ParsedQuestionNumber): Boolean {
        if (candidate.segments.size < parent.segments.size) return false
        for (i in parent.segments.indices) {
            if (candidate.segments[i] != parent.segments[i]) return false
        }
        return true
    }

    private fun findQuestionSequenceGaps(qNumbers: List<ParsedQuestionNumber>): List<String> {
        // Sub-numbers have at least 2 segments (e.g. [1, 1], [1, 2], [1, 4]).
        val byParent = LinkedHashMap<List<Int>, MutableSet<Int>>()
        for (num in qNumbers) {
            if (num.segments.size >= 2) {
                val parent = num.segments.dropLast(1)
                val last = num.segments.last()
                byParent.getOrPut(parent) { LinkedHashSet() }.add(last)
            }
        }
        val missing = mutableListOf<String>()
        for ((parent, present) in byParent) {
            if (present.size < 2) continue
            val minNum = present.minOrNull() ?: continue
            val maxNum = present.maxOrNull() ?: continue
            if (maxNum - minNum <= 1 || (maxNum - minNum) > 25) continue
            val prefixStr = parent.joinToString(".")
            for (candidate in minNum..maxNum) {
                if (candidate !in present) {
                    missing.add("$prefixStr.$candidate")
                }
            }
        }
        return missing
    }
}

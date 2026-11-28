package com.example.data.util

data class NumberingNotice(
    val message: String,
    val line: Int
)

data class ExamPartBlock(
    val numberLabel: String,
    val canonicalId: String,
    val structuralLevel: Int,
    val indentStep: Int,
    val startLine: Int,
    val contentLines: List<Pair<Int, String>>
)

data class MainQuestionSection(
    val startLine: Int,
    val headingLines: List<Pair<Int, String>>,
    val stemLines: List<Pair<Int, String>>,
    val parts: List<ExamPartBlock>,
    val rawSourceSlice: String
)

data class ParsedExamDocument(
    val sections: List<MainQuestionSection>,
    val numberingNotices: List<NumberingNotice>
)

/**
 * 100% offline parser for structured exam questions and worked answers:
 * - Recognizes main question headings (QUESTION 3, Question 3, Q3, 3., SECTION B)
 * - Keeps the stem before the first sub-number once at the top
 * - Attaches continuation lines, bullets, tables, and [[picture:...]] tokens to their owning stem or part
 * - Computes nesting indentation steps (3 > 3.1 > 3.1.1 > (a) > (i))
 * - Detects numbering gaps ("Numbering skips from 3.2 to 3.4") and repeats ("3.2 appears twice")
 * - Splits multi-question pastes into separate whole main questions without cutting parts from stems
 * - Detects answer numbering mismatches ("Answer has 3.3 but the question has no 3.3")
 */
object ExamQuestionParser {

    private enum class NumberStyle {
        DOTTED_OR_TOP_INT,
        LETTER,
        ROMAN
    }

    private data class PartMatch(
        val numberLabel: String,
        val canonicalId: String,
        val style: NumberStyle,
        val structuralLevel: Int,
        val parentScope: String,
        val ordinal: Int,
        val bodyText: String
    )

    private val KEYWORD_HEADING_REGEX = Regex(
        """^\s*(?:QUESTION|SECTION|PART)\s+[A-Z0-9]+(?:\s*(?:[:.\-–\[(].*|$))?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val Q_NUMBER_HEADING_REGEX = Regex(
        """^\s*Q\.?\s*[1-9]\d{0,2}(?:\s*(?:[:.\-–\[(]\s*.*|$)|\s+(?![+\-*/=^×÷<>])[A-Za-z].*)?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val STANDALONE_INT_HEADING_REGEX = Regex(
        """^\s*([1-9]\d{0,2})\.\s*$"""
    )

    // 3.1, 3.2.1, 1.1.5 (optionally trailing dot)
    private val DOTTED_PART_REGEX = Regex(
        """^\s*([1-9]\d{0,2}(?:\.[1-9]\d?|\.\d{1,2})+\.?)(?:\s+(?![+\-*/=^×÷<>])(.*)|\s*)$"""
    )
    // Top-level bare integer part e.g. "3. Solve for x" or "3) Name..." or "3 Calculate..."
    private val BARE_DOT_OR_PAREN_INT_PART_REGEX = Regex(
        """^\s*([1-9]\d{0,2}[.)])\s+(?![+\-*/=^×÷<>])(.+)$"""
    )
    private val BARE_SPACE_INT_PART_REGEX = Regex(
        """^\s*([1-9]\d{0,2})\s+([A-Z][A-Za-z]{2,}\b.*)$"""
    )
    // Roman sub-parts e.g. (i), (ii), (iv) or i), ii)
    private val ROMAN_PART_REGEX = Regex(
        """^\s*(\((?:i|ii|iii|iv|v|vi|vii|viii|ix|x|xi|xii|xiii|xiv|xv)\)|(?:i|ii|iii|iv|v|vi|vii|viii|ix|x|xi|xii)\))(?:\s+(?![+\-*/=^×÷<>])(.*)|\s*)$""",
        RegexOption.IGNORE_CASE
    )
    // Letter sub-parts e.g. (a), (b) or a), b)
    private val LETTER_PART_REGEX = Regex(
        """^\s*(\([a-zA-Z]\)|[a-zA-Z]\))(?:\s+(?![+\-*/=^×÷<>])(.*)|\s*)$"""
    )

    private val ROMAN_VALUES = mapOf(
        "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
        "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10,
        "xi" to 11, "xii" to 12, "xiii" to 13, "xiv" to 14, "xv" to 15
    )

    private val CONTINUATION_OR_SPECIAL_PREFIX_REGEX = Regex(
        """^\s*(?:\[\[picture:|\$\$|\||\-\s|•\s|\*\*)"""
    )

    private val DECIMAL_MEASUREMENT_FOLLOW_REGEX = Regex(
        """^(?:kg|mg|g|cm|mm|km|ms|min|mol|kJ|kW|kPa|mPa|mL|mV|mA|Hz|Pa|rad|percent|years?|days?|hours?|seconds?|minutes?|metres?|meters?|grams?|litres?|liters?|m(?=/|\s|$|\.|,|;|\))|s(?=\s|$|\.|,|;|\))|%|°)(?:(?=\s|$|\.|,|;|\)|/)|\b)"""
    )

    fun isMainQuestionHeadingLine(rawLine: String): Boolean {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return false
        if (KEYWORD_HEADING_REGEX.matches(trimmed)) return true
        if (Q_NUMBER_HEADING_REGEX.matches(trimmed)) {
            if (trimmed.contains('=') && !trimmed.contains(':')) return false
            return true
        }
        if (STANDALONE_INT_HEADING_REGEX.matches(trimmed)) return true
        return false
    }

    fun isPartStartLine(rawLine: String): Boolean {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return false
        if (CONTINUATION_OR_SPECIAL_PREFIX_REGEX.containsMatchIn(trimmed)) return false
        return matchPartLine(trimmed, lastLetterOrdinal = null, currentNumberPrefix = null) != null
    }

    /**
     * Splits a paste containing multiple main questions (e.g. QUESTION 3 and QUESTION 4,
     * Q3 and Q4, or standalone 3. and 4.) into whole [MainQuestionSection]s.
     * Never splits a single question into its sub-parts.
     */
    fun splitMainQuestions(rawText: String): List<MainQuestionSection> {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) return emptyList()

        val lines = normalized.split('\n')
        val explicitHeadingLines = mutableListOf<Int>()
        val standaloneIntHeadings = mutableListOf<Int>()

        lines.forEachIndexed { idx, line ->
            val trimmed = line.trim()
            when {
                KEYWORD_HEADING_REGEX.matches(trimmed) ||
                    (Q_NUMBER_HEADING_REGEX.matches(trimmed) && !(trimmed.contains('=') && !trimmed.contains(':'))) ->
                    explicitHeadingLines.add(idx)
                STANDALONE_INT_HEADING_REGEX.matches(trimmed) ->
                    standaloneIntHeadings.add(idx)
            }
        }

        // Decide split boundaries cleanly without splitting ordinary numbered lists
        val candidateSplits = when {
            explicitHeadingLines.size >= 2 -> explicitHeadingLines
            explicitHeadingLines.isEmpty() && standaloneIntHeadings.size >= 2 -> standaloneIntHeadings
            else -> return listOf(parseSingleSection(lines, startLineOffset = 1, rawSlice = normalized))
        }

        // Always start first section at 0 so any preamble stays attached to Question 1,
        // and only start a new section when there is real non-heading body content between headings.
        val splitIndices = mutableListOf(0)
        for (idx in candidateSplits.drop(1)) {
            val prevStart = splitIndices.last()
            val hasBodyBetween = lines.subList(prevStart, idx).any { between ->
                val t = between.trim()
                t.isNotEmpty() && !isMainQuestionHeadingLine(t)
            }
            if (hasBodyBetween) {
                splitIndices.add(idx)
            }
        }

        val cleanStarts = splitIndices.distinct().sorted()
        if (cleanStarts.size <= 1) {
            return listOf(parseSingleSection(lines, startLineOffset = 1, rawSlice = normalized.trim()))
        }

        val sections = mutableListOf<MainQuestionSection>()
        for (i in cleanStarts.indices) {
            val start = cleanStarts[i]
            val endExclusive = if (i + 1 < cleanStarts.size) cleanStarts[i + 1] else lines.size
            var chunkStart = start
            var chunkEnd = endExclusive
            while (chunkStart < chunkEnd && lines[chunkStart].isBlank()) {
                chunkStart++
            }
            while (chunkEnd > chunkStart && lines[chunkEnd - 1].isBlank()) {
                chunkEnd--
            }
            if (chunkStart < chunkEnd) {
                val chunk = lines.subList(chunkStart, chunkEnd)
                val sliceText = chunk.joinToString("\n")
                sections.add(
                    parseSingleSection(
                        lines = chunk,
                        startLineOffset = chunkStart + 1,
                        rawSlice = sliceText
                    )
                )
            }
        }
        return sections
    }

    fun parseExamDocument(rawText: String): ParsedExamDocument {
        val sections = splitMainQuestions(rawText)
        val notices = sections.flatMap { detectNumberingNotices(it) }
        return ParsedExamDocument(sections = sections, numberingNotices = notices)
    }

    private fun parseSingleSection(
        lines: List<String>,
        startLineOffset: Int,
        rawSlice: String
    ): MainQuestionSection {
        val headingLines = mutableListOf<Pair<Int, String>>()
        val stemLines = mutableListOf<Pair<Int, String>>()

        data class MutablePart(
            val match: PartMatch,
            val startLine: Int,
            val contentLines: MutableList<Pair<Int, String>>
        )

        val parts = mutableListOf<MutablePart>()
        var currentLetterOrdinal: Int? = null
        var currentNumberPrefix: String? = null
        var seenStemOrPart = false
        var insideTableBlock = false

        for (i in lines.indices) {
            val lineNum = startLineOffset + i
            val line = lines[i]
            val trimmed = line.trim()

            // Preserve multi-line pipe or TSV tables as continuation of active container (stem or part)
            val isTsvTableRow = line.count { it == '\t' } >= 2 ||
                (line.contains('\t') && (insideTableBlock || (i + 1 < lines.size && lines[i + 1].contains('\t') && lines[i + 1].isNotBlank())))
            val looksLikeTableRow = isTsvTableRow || isPipeTableCandidate(trimmed)
            if (trimmed.isEmpty()) {
                insideTableBlock = false
            }

            if (!seenStemOrPart && parts.isEmpty() && isMainQuestionHeadingLine(trimmed)) {
                headingLines.add(lineNum to line)
                continue
            }

            val partMatch = if (looksLikeTableRow) {
                null
            } else {
                matchPartLine(line, currentLetterOrdinal, currentNumberPrefix)
            }

            if (partMatch != null) {
                seenStemOrPart = true
                insideTableBlock = false
                when (partMatch.style) {
                    NumberStyle.DOTTED_OR_TOP_INT -> {
                        currentNumberPrefix = partMatch.canonicalId
                        currentLetterOrdinal = null
                    }
                    NumberStyle.LETTER -> {
                        currentLetterOrdinal = partMatch.ordinal
                    }
                    NumberStyle.ROMAN -> {
                        // Keep letter ordinal context intact until next letter/numeric parent
                    }
                }
                val initialLines = mutableListOf<Pair<Int, String>>()
                if (partMatch.bodyText.isNotEmpty()) {
                    initialLines.add(lineNum to partMatch.bodyText)
                }
                parts.add(MutablePart(partMatch, lineNum, initialLines))
            } else {
                if (looksLikeTableRow) insideTableBlock = true
                if (parts.isEmpty()) {
                    if (trimmed.isNotEmpty() || stemLines.isNotEmpty()) {
                        seenStemOrPart = seenStemOrPart || trimmed.isNotEmpty()
                        stemLines.add(lineNum to line)
                    }
                } else {
                    parts.last().contentLines.add(lineNum to line)
                }
            }
        }

        // Map structural levels present in this section to dense 0..N indent steps: 3 > 3.1 > 3.1.1 > (a) > (i)
        val distinctLevels = parts.map { it.match.structuralLevel }.distinct().sorted()
        val levelToStep = distinctLevels.withIndex().associate { (step, lvl) -> lvl to step }

        val finalizedParts = parts.map { mp ->
            val trimmedLines = mp.contentLines.toMutableList()
            while (trimmedLines.isNotEmpty() && trimmedLines.last().second.isBlank()) {
                trimmedLines.removeAt(trimmedLines.lastIndex)
            }
            ExamPartBlock(
                numberLabel = mp.match.numberLabel,
                canonicalId = mp.match.canonicalId,
                structuralLevel = mp.match.structuralLevel,
                indentStep = levelToStep[mp.match.structuralLevel] ?: 0,
                startLine = mp.startLine,
                contentLines = trimmedLines
            )
        }

        while (stemLines.isNotEmpty() && stemLines.last().second.isBlank()) {
            stemLines.removeAt(stemLines.lastIndex)
        }

        return MainQuestionSection(
            startLine = startLineOffset,
            headingLines = headingLines,
            stemLines = stemLines,
            parts = finalizedParts,
            rawSourceSlice = rawSlice
        )
    }

    private fun isPipeTableCandidate(trimmed: String): Boolean {
        if (!trimmed.contains('|')) return false
        return trimmed.count { it == '|' } >= 2
    }

    private fun matchPartLine(
        rawLine: String,
        lastLetterOrdinal: Int?,
        currentNumberPrefix: String?
    ): PartMatch? {
        if (rawLine.isBlank()) return null

        // 1. Hierarchical dotted numbers: 3.1, 3.2.1, 3.2.1.1
        DOTTED_PART_REGEX.matchEntire(rawLine)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val body = m.groupValues[2].trimStart()
            val canonical = rawNum.trimEnd('.')
            val segments = canonical.split('.').mapNotNull { it.toIntOrNull() }
            if (segments.size >= 2) {
                if (segments.size == 2 && DECIMAL_MEASUREMENT_FOLLOW_REGEX.containsMatchIn(body)) {
                    return@let
                }
                val parent = segments.dropLast(1).joinToString(".")
                val lastOrd = segments.last()
                val level = when (segments.size) {
                    2 -> 1
                    3 -> 2
                    else -> 3
                }
                return PartMatch(
                    numberLabel = rawNum,
                    canonicalId = canonical,
                    style = NumberStyle.DOTTED_OR_TOP_INT,
                    structuralLevel = level,
                    parentScope = "num:$parent",
                    ordinal = lastOrd,
                    bodyText = body
                )
            }
        }

        // 2. Roman numerals (i), (ii), (iii), ... vs Letter (h)->(i) continuity
        ROMAN_PART_REGEX.matchEntire(rawLine)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val body = m.groupValues[2].trimStart()
            val cleanLower = rawNum.trim('(', ')', ' ').lowercase()
            val treatAsLetter = when (cleanLower) {
                "i" -> lastLetterOrdinal == 8  // after (h)
                "v" -> lastLetterOrdinal == 21 // after (u)
                "x" -> lastLetterOrdinal == 23 // after (w)
                else -> false
            }
            if (!treatAsLetter) {
                val romanOrd = ROMAN_VALUES[cleanLower]
                if (romanOrd != null) {
                    val canonical = if (rawNum.startsWith("(")) "($cleanLower)" else "$cleanLower)"
                    return PartMatch(
                        numberLabel = rawNum,
                        canonicalId = canonical,
                        style = NumberStyle.ROMAN,
                        structuralLevel = 20,
                        parentScope = "roman:${currentNumberPrefix ?: "root"}",
                        ordinal = romanOrd,
                        bodyText = body
                    )
                }
            }
        }

        // 3. Letter sub-parts: (a), (b), a), b)
        LETTER_PART_REGEX.matchEntire(rawLine)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val body = m.groupValues[2].trimStart()
            val ch = rawNum.trim('(', ')', ' ').lowercase().firstOrNull() ?: return@let
            if (ch in 'a'..'z') {
                val canonical = if (rawNum.startsWith("(")) "($ch)" else "$ch)"
                return PartMatch(
                    numberLabel = rawNum,
                    canonicalId = canonical,
                    style = NumberStyle.LETTER,
                    structuralLevel = 10,
                    parentScope = "letter:${currentNumberPrefix ?: "root"}",
                    ordinal = (ch - 'a') + 1,
                    bodyText = body
                )
            }
        }

        // 4. Bare top-level integer part: "3. Name..." or "3) Name..." or "3 Calculate..."
        BARE_DOT_OR_PAREN_INT_PART_REGEX.matchEntire(rawLine)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val body = m.groupValues[2].trimStart()
            val canonical = rawNum.trimEnd('.', ')')
            val ord = canonical.toIntOrNull()
            return PartMatch(
                numberLabel = rawNum,
                canonicalId = canonical,
                style = NumberStyle.DOTTED_OR_TOP_INT,
                structuralLevel = 0,
                parentScope = "num:root",
                ordinal = ord ?: 0,
                bodyText = body
            )
        }

        BARE_SPACE_INT_PART_REGEX.matchEntire(rawLine)?.let { m ->
            val rawNum = m.groupValues[1].trim()
            val body = m.groupValues[2].trimStart()
            val ord = rawNum.toIntOrNull()
            return PartMatch(
                numberLabel = rawNum,
                canonicalId = rawNum,
                style = NumberStyle.DOTTED_OR_TOP_INT,
                structuralLevel = 0,
                parentScope = "num:root",
                ordinal = ord ?: 0,
                bodyText = body
            )
        }

        return null
    }

    private fun detectNumberingNotices(section: MainQuestionSection): List<NumberingNotice> {
        if (section.parts.isEmpty()) return emptyList()
        val notices = mutableListOf<NumberingNotice>()
        val seenInScope = mutableMapOf<String, MutableSet<String>>()
        val lastSiblingInScope = mutableMapOf<String, Pair<String, Int>>()

        // Recompute parent scopes cleanly in order
        var activeNumPrefix: String? = null
        var activeLetterParent: String? = null

        for (part in section.parts) {
            val scopeKey: String
            val ord: Int?
            when (part.structuralLevel) {
                0 -> {
                    activeNumPrefix = part.canonicalId
                    activeLetterParent = null
                    scopeKey = "top"
                    ord = part.canonicalId.toIntOrNull()
                }
                1, 2, 3 -> {
                    activeNumPrefix = part.canonicalId
                    activeLetterParent = null
                    val parent = part.canonicalId.substringBeforeLast('.', "")
                    scopeKey = "dotted:$parent"
                    ord = part.canonicalId.substringAfterLast('.').toIntOrNull()
                }
                10 -> {
                    activeLetterParent = part.canonicalId
                    scopeKey = "letter:${activeNumPrefix ?: "root"}"
                    val ch = part.canonicalId.trim('(', ')').lowercase().firstOrNull()
                    ord = ch?.let { (it - 'a') + 1 }
                }
                20 -> {
                    scopeKey = "roman:${activeNumPrefix ?: "root"}:${activeLetterParent ?: "none"}"
                    val clean = part.canonicalId.trim('(', ')').lowercase()
                    ord = ROMAN_VALUES[clean]
                }
                else -> {
                    scopeKey = "other"
                    ord = null
                }
            }

            val normId = part.canonicalId.lowercase()
            val seenSet = seenInScope.getOrPut(scopeKey) { mutableSetOf() }
            if (!seenSet.add(normId)) {
                notices.add(
                    NumberingNotice(
                        message = "${part.canonicalId} appears twice",
                        line = part.startLine
                    )
                )
            } else if (ord != null) {
                val prev = lastSiblingInScope[scopeKey]
                if (prev != null && ord > prev.second + 1) {
                    notices.add(
                        NumberingNotice(
                            message = "Numbering skips from ${prev.first} to ${part.canonicalId}",
                            line = part.startLine
                        )
                    )
                }
                lastSiblingInScope[scopeKey] = part.canonicalId to ord
            }
        }

        return notices.distinctBy { it.message }
    }

    /**
     * Checks whether a typed/pasted answer uses any sub-question numbers that do not exist
     * in the typed question. Never alters text and never blocks saving.
     */
    fun checkAnswerNumberMismatch(questionText: String, answerText: String): List<String> {
        if (questionText.isBlank() || answerText.isBlank()) return emptyList()
        val qParts = parseExamDocument(questionText).sections.flatMap { it.parts }
        val aParts = parseExamDocument(answerText).sections.flatMap { it.parts }
        if (qParts.isEmpty() || aParts.isEmpty()) return emptyList()

        val qSet = qParts.map { it.canonicalId.lowercase() }.toSet()
        val notices = mutableListOf<String>()
        val reported = mutableSetOf<String>()

        for (ansPart in aParts) {
            val key = ansPart.canonicalId.lowercase()
            if (key !in qSet && reported.add(key)) {
                notices.add("Answer has ${ansPart.canonicalId} but the question has no ${ansPart.canonicalId}")
            }
        }
        return notices
    }

    /**
     * Partitions a combined typed answer text across multiple split [questionSections]
     * ONLY by matching heading lines (e.g. QUESTION 3 / QUESTION 4) or matching part-number ownership.
     * Never copies an answer from one question or part to another.
     */
    fun partitionAnswerForSplitQuestions(
        questionSections: List<MainQuestionSection>,
        rawAnswerText: String
    ): List<String?> {
        if (rawAnswerText.isBlank() || questionSections.isEmpty()) {
            return List(questionSections.size) { null }
        }
        val answerSections = splitMainQuestions(rawAnswerText)
        if (answerSections.size == questionSections.size && answerSections.size >= 2) {
            return answerSections.map { it.rawSourceSlice.takeIf { s -> s.isNotBlank() } }
        }

        // Try matching explicit heading identifiers like QUESTION 3 / QUESTION 4
        if (answerSections.size >= 2) {
            val qHeadingKeys = questionSections.map { sec ->
                extractHeadingKey(sec.headingLines.firstOrNull()?.second)
            }
            val aByHeading = mutableMapOf<String, String>()
            answerSections.forEach { aSec ->
                val key = extractHeadingKey(aSec.headingLines.firstOrNull()?.second)
                if (key != null && !aByHeading.containsKey(key)) {
                    aByHeading[key] = aSec.rawSourceSlice
                }
            }
            if (qHeadingKeys.any { it != null && aByHeading.containsKey(it) }) {
                return qHeadingKeys.map { k -> if (k != null) aByHeading[k] else null }
            }
        }

        // Single unheaded answer containing part numbers belonging cleanly to distinct questions (e.g. 3.1/3.2 and 4.1/4.2)
        val parsedAnswer = parseExamDocument(rawAnswerText).sections.flatMap { it.parts }
        if (parsedAnswer.isNotEmpty()) {
            val answerPartToOwnerIdx = mutableMapOf<String, Int>()
            questionSections.forEachIndexed { idx, qSec ->
                qSec.parts.forEach { qPart ->
                    val k = qPart.canonicalId.lowercase()
                    if (!answerPartToOwnerIdx.containsKey(k)) {
                        answerPartToOwnerIdx[k] = idx
                    }
                }
            }
            val linesByOwner = Array(questionSections.size) { mutableListOf<String>() }
            var currentOwner: Int? = null
            for (line in rawAnswerText.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
                val matched = matchPartLine(line, lastLetterOrdinal = null, currentNumberPrefix = null)
                if (matched != null) {
                    currentOwner = answerPartToOwnerIdx[matched.canonicalId.lowercase()]
                }
                if (currentOwner != null) {
                    linesByOwner[currentOwner].add(line)
                }
            }
            if (linesByOwner.count { it.isNotEmpty() } >= 2) {
                return linesByOwner.map { buf ->
                    buf.joinToString("\n").trim().takeIf { it.isNotBlank() }
                }
            }
        }

        // Cannot safely attribute unsplit answer across separate questions without guessing
        return List(questionSections.size) { null }
    }

    private fun extractHeadingKey(line: String?): String? {
        if (line.isNullOrBlank()) return null
        val match = Regex("""(?:QUESTION|SECTION|PART|Q)\.?\s*([A-Z0-9]+)""", RegexOption.IGNORE_CASE)
            .find(line)
            ?: Regex("""^\s*([1-9]\d{0,2})\.\s*$""").find(line)
            ?: return null
        return match.groupValues[1].uppercase()
    }
}

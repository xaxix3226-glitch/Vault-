package com.example.data.ai

import java.text.Normalizer
import kotlin.math.min

data class LocatedQuestionSpan(
    val label: String,
    val startLine: PaperTextLine,
    val endLine: PaperTextLine,
    val nextLine: PaperTextLine?,
    val startPage: Int,
    val endPage: Int,
    val startYFraction: Float,
    val endYFraction: Float,
    val isWholePages: Boolean = false,
    val isCutUncertain: Boolean = false,
    val uncertainReason: String? = null
)

data class ReferenceSuggestion(
    val refName: String,
    val pageNumber: Int
)

object AiQuestionFinder {

    val BUILT_IN_QUESTION_KEYWORDS: List<String> = listOf(
        "QUESTION",
        "VRAAG",
        "UMBUZO",
        "IMIBUZO",
        "MBUDZISO",
        "POTSO",
        "POTŠIŠO",
        "XIVUTISO"
    )

    private val COMBINING_MARKS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")

    private val BUILT_IN_FOLDED_KEYWORDS: Set<String> =
        BUILT_IN_QUESTION_KEYWORDS.mapTo(LinkedHashSet()) { foldDiacritics(it).uppercase() }

    private val SLASH_DUAL_KEYWORD_REGEX =
        Regex("""^([\p{L}01|]+)\s*/\s*([\p{L}01|]+)(.*)$""")

    @Volatile
    private var extraQuestionWords: List<String> = emptyList()

    @Volatile
    private var cachedExtraFoldedSet: Set<String> = emptySet()

    @Volatile
    private var cachedRegexBundle: KeywordRegexBundle = buildKeywordRegexBundle(emptyList())

    private class KeywordRegexBundle(
        val alternationPattern: String,
        val rangeRegex: Regex,
        val singleNumberRegex: Regex,
        val subLabelRegex: Regex,
        val mainLabelRegex: Regex,
        val wordLabelRegex: Regex
    )

    private val NUMBER_WORDS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
        "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20,
        "een" to 1, "twee" to 2, "drie" to 3, "vier" to 4, "vyf" to 5,
        "ses" to 6, "sewe" to 7, "agt" to 8, "nege" to 9, "tien" to 10,
        "elf" to 11, "twaalf" to 12, "dertien" to 13, "veertien" to 14, "vyftien" to 15,
        "sestien" to 16, "sewentien" to 17, "agtien" to 18, "negentien" to 19, "twintig" to 20
    )

    private fun buildKeywordRegexBundle(extras: List<String>): KeywordRegexBundle {
        val allForms = LinkedHashSet<String>()
        for (kw in BUILT_IN_QUESTION_KEYWORDS) {
            allForms.add(kw)
            allForms.add(foldDiacritics(kw))
        }
        for (w in extras) {
            allForms.add(w)
            allForms.add(foldDiacritics(w))
        }
        val sortedByLengthDesc = allForms.filter { it.isNotBlank() }.sortedByDescending { it.length }
        val altForNumbering = sortedByLengthDesc.joinToString("|") { Regex.escape(it) }
        val altWithQ = (sortedByLengthDesc + "Q").joinToString("|") { Regex.escape(it) }
        return KeywordRegexBundle(
            alternationPattern = altForNumbering,
            rangeRegex = Regex("""^(?iu)(?:$altWithQ)?\s*(\d+)\s*(?:to|-|–|—)\s*(?:(?:$altWithQ)?\s*)?(\d+)$"""),
            singleNumberRegex = Regex("""^(?iu)(?:$altWithQ)?\s*(\d+(?:\.\d+)*)$"""),
            subLabelRegex = Regex("""^(?:(?iu)$altWithQ)?\s*(\d+)(\.\d+(?:\.\d+)*)$"""),
            mainLabelRegex = Regex("""^(?:(?iu)$altWithQ)?\s*(\d+)$"""),
            wordLabelRegex = Regex("""^(?:(?iu)$altWithQ)?\s*([a-zA-Z]+)$""")
        )
    }

    /**
     * Folds combining diacritical marks (e.g. "POTŠIŠO" -> "POTSISO") so heading detection
     * still matches when OCR drops accents or users type without diacritics.
     */
    fun foldDiacritics(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        return COMBINING_MARKS_REGEX.replace(normalized, "")
    }

    /**
     * Validates and normalizes a user-supplied extra question heading word.
     * Returns null when the input is blank, contains spaces, or has fewer than 3 letters.
     */
    fun normalizeExtraQuestionWord(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() }) return null
        val letterCount = trimmed.count { it.isLetter() }
        if (letterCount < 3) return null
        return trimmed.uppercase()
    }

    fun getExtraQuestionWords(): List<String> = extraQuestionWords

    fun setExtraQuestionWords(words: List<String>) {
        val seenFolded = LinkedHashSet<String>()
        val cleaned = mutableListOf<String>()
        for (raw in words) {
            val normalized = normalizeExtraQuestionWord(raw) ?: continue
            val foldedKey = foldDiacritics(normalized).uppercase()
            if (seenFolded.add(foldedKey)) {
                cleaned.add(normalized)
            }
        }
        extraQuestionWords = cleaned
        cachedExtraFoldedSet = seenFolded
        cachedRegexBundle = buildKeywordRegexBundle(cleaned)
    }

    fun getQuestionKeywordRegexAlternation(): String = cachedRegexBundle.alternationPattern

    private val OTHER_SA_FOLDED_KEYWORDS: Set<String> = setOf(
        "UMBUZO", "IMIBUZO", "MBUDZISO", "POTSO", "POTSISO", "XIVUTISO"
    )

    private val OTHER_SA_FILENAME_MARKERS: Regex = Regex(
        """(?i)(?:^|[\s_\-\.])(zulu|isizulu|xhosa|isixhosa|sotho|sesotho|sepedi|pedi|tswana|setswana|venda|tshivenda|tsonga|xitsonga|swati|siswati|ndebele|isindebele|zul|xho|sot|nso|tsn|ven|tso|ssw|nbl|hl|fal)(?:$|[\s_\-\.])"""
    )

    /**
     * Returns a lightweight language code hint for Tesseract backup OCR:
     * "other" for languages that have no dedicated Tesseract file in this app (so English is used
     * without showing a "download needed" prompt), "afr" for Afrikaans, or null for default/auto.
     */
    fun detectPaperLanguageCode(doc: ExtractedPaperDocument, displayName: String? = null): String? {
        val nameHint = displayName?.trim().orEmpty()
        if (nameHint.isNotEmpty() && OTHER_SA_FILENAME_MARKERS.containsMatchIn(nameHint)) {
            val lower = nameHint.lowercase()
            if (lower.contains("zulu") || lower.contains("xhosa") || lower.contains("sotho") ||
                lower.contains("pedi") || lower.contains("tswana") || lower.contains("venda") ||
                lower.contains("tsonga") || lower.contains("swati") || lower.contains("ndebele") ||
                Regex("""(?i)(?:^|[\s_\-\.])(zul|xho|sot|nso|tsn|ven|tso|ssw|nbl)(?:$|[\s_\-\.])""").containsMatchIn(nameHint)
            ) {
                return "other"
            }
        }
        val sampleLines = doc.pages.take(3).flatMap { it.lines }.take(120)
        var sawOtherSa = false
        var sawAfr = false
        var sawEng = false
        for (line in sampleLines) {
            val folded = foldDiacritics(line.text).uppercase()
            val firstWord = folded.trimStart { !it.isLetter() }.takeWhile { it.isLetter() }
            if (firstWord in OTHER_SA_FOLDED_KEYWORDS || firstWord in cachedExtraFoldedSet) {
                sawOtherSa = true
            }
            if (firstWord == "VRAAG" || folded.contains("VRAAG ")) sawAfr = true
            if (firstWord == "QUESTION" || folded.contains("QUESTION ")) sawEng = true
        }
        return when {
            sawOtherSa -> "other"
            sawAfr && !sawEng -> "afr"
            sawEng && !sawAfr -> "eng"
            else -> null
        }
    }

    fun usesLanguageWithoutTesseractFile(doc: ExtractedPaperDocument, displayName: String? = null): Boolean {
        return detectPaperLanguageCode(doc, displayName) == "other"
    }

    private val LEADING_NUMBER_OR_OCR_REGEX = Regex("""^([0-9OlI|]+)""")

    private val LEADING_SUBNUMBER_REGEX = Regex("""^(\d+(?:\.\d+)+)""")

    /**
     * Checks if a user request is number-only (Rule 3):
     * Lists of numbers (e.g. 2, 1.1, 3.2.1) or whole-number ranges ("1 to 3", "1-3"),
     * each optionally prefixed q/question/vraag (or another built-in/extra question word),
     * separated by commas, "and", or "&".
     */
    fun isNumberOnlyRequest(request: String): Boolean {
        val trimmed = request.trim()
        if (trimmed.isEmpty()) return false
        return parseNumberOnlyRequest(trimmed).isNotEmpty()
    }

    /**
     * Returns true when every request item inside a job is number-only (runs completely offline
     * on-device with zero Gemini or network dependency).
     */
    fun isNumberOnlyJob(promptText: String, promptRequestsJson: String? = null): Boolean {
        val items = parseRequestedQuestions(promptText, promptRequestsJson)
            .ifEmpty { listOf(promptText.trim()) }
            .filter { it.isNotBlank() }
        return items.isNotEmpty() && items.all { isNumberOnlyRequest(it) }
    }

    /**
     * Parses a number-only request into an ordered list of labels preserving request order,
     * e.g. "2, 1.1, 3.2.1" -> ["Question 2", "1.1", "3.2.1"], "1 to 3" -> ["Question 1", "Question 2", "Question 3"].
     * Returns emptyList() if the request is not number-only.
     */
    fun parseNumberOnlyRequest(request: String): List<String> {
        val trimmed = request.trim()
        if (trimmed.isEmpty()) return emptyList()

        // Replace separators (",", " and ", "&") with a sentinel delimiter
        var normalized = trimmed.replace(Regex("""(?i)\s+and\s+"""), "|")
        normalized = normalized.replace(Regex("""\s*&\s*"""), "|")
        normalized = normalized.replace(Regex("""\s*,\s*"""), "|")

        val tokens = normalized.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        val foundNumbers = mutableListOf<String>()

        val bundle = cachedRegexBundle
        for (token in tokens) {
            val rangeMatch = bundle.rangeRegex.find(token)
            if (rangeMatch != null) {
                val start = rangeMatch.groupValues[1].toIntOrNull() ?: return emptyList()
                val end = rangeMatch.groupValues[2].toIntOrNull() ?: return emptyList()
                if (start <= end && (end - start) < 50) {
                    for (i in start..end) {
                        foundNumbers.add(i.toString())
                    }
                } else if (start > end && (start - end) < 50) {
                    for (i in start downTo end) {
                        foundNumbers.add(i.toString())
                    }
                } else {
                    return emptyList()
                }
                continue
            }

            val singleMatch = bundle.singleNumberRegex.find(token)
            if (singleMatch != null) {
                foundNumbers.add(singleMatch.groupValues[1])
                continue
            }

            return emptyList()
        }

        if (foundNumbers.isEmpty()) return emptyList()

        return foundNumbers.distinct().map { num ->
            if (num.contains('.')) num else "Question $num"
        }
    }

    /**
     * Parses main question number and optional sub-question string from a label:
     * "Question 3" -> 3 to null
     * "VRAAG 2" -> 2 to null
     * "Q1" -> 1 to null
     * "1.2" -> 1 to "1.2"
     * "3.2.1" -> 3 to "3.2.1"
     */
    fun parseLabelTarget(label: String): Pair<Int, String?>? {
        val clean = label.trim()
        val bundle = cachedRegexBundle
        bundle.subLabelRegex.find(clean)?.let { match ->
            val mainN = match.groupValues[1].toIntOrNull() ?: return null
            val subPart = "$mainN${match.groupValues[2]}"
            return mainN to subPart
        }

        bundle.mainLabelRegex.find(clean)?.let { match ->
            val mainN = match.groupValues[1].toIntOrNull() ?: return null
            return mainN to null
        }

        bundle.wordLabelRegex.find(clean)?.let { match ->
            val w = match.groupValues[1].lowercase()
            NUMBER_WORDS[w]?.let { return it to null }
        }

        return null
    }

    /**
     * Splits a job prompt (and optional explicit chip list [promptRequestsJson]) into ordered
     * individual requests so multiple questions/topics never get merged into one request or cut.
     */
    fun parseRequestedQuestions(
        promptText: String,
        promptRequestsJson: String? = null
    ): List<String> {
        val explicitChips = com.example.data.local.entity.AiImportJobEntity
            .decodePromptRequests(promptRequestsJson)
        if (explicitChips.isNotEmpty()) {
            val expanded = mutableListOf<String>()
            for (chip in explicitChips) {
                val numberItems = parseNumberOnlyRequest(chip)
                if (numberItems.size >= 2) {
                    expanded.addAll(numberItems)
                } else if (numberItems.size == 1 && isNumberOnlyRequest(chip)) {
                    expanded.add(numberItems.single())
                } else {
                    expanded.add(chip)
                }
            }
            return expanded.distinct()
        }

        val trimmed = promptText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val pureNumberItems = parseNumberOnlyRequest(trimmed)
        if (pureNumberItems.isNotEmpty()) {
            return pureNumberItems
        }

        // Split on newlines, semicolons, or commas into individual items,
        // and expand any number-only token inside mixed lists (e.g. "1 to 3, Kinematics").
        val rawSegments = trimmed.split(Regex("""[\n;,]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val out = mutableListOf<String>()
        for (segment in rawSegments) {
            val segNumbers = parseNumberOnlyRequest(segment)
            if (segNumbers.isNotEmpty()) {
                out.addAll(segNumbers)
            } else {
                // Handle mixed conjunctions like "Question 1 and Question 2" or "Q1 and Projectile motion"
                val conjParts = segment.split(Regex("""(?i)\s+(?:and|&)\s+"""))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                if (conjParts.size >= 2 && conjParts.any { parseNumberOnlyRequest(it).isNotEmpty() }) {
                    for (part in conjParts) {
                        val subNums = parseNumberOnlyRequest(part)
                        if (subNums.isNotEmpty()) out.addAll(subNums) else out.add(part)
                    }
                } else {
                    out.add(segment)
                }
            }
        }
        return out.distinct()
    }

    /**
     * Checks if [result] belongs to the requested chip [requestedLabel],
     * matching explicit `requestText` when recorded or question label otherwise.
     */
    fun matchesRequestedResult(
        result: com.example.data.local.entity.AiImportResultEntity,
        requestedLabel: String
    ): Boolean {
        val reqText = result.requestText?.trim().orEmpty()
        if (reqText.isNotEmpty()) {
            if (reqText.equals(requestedLabel.trim(), ignoreCase = true)) return true
            if (matchesRequestedQuestionLabel(reqText, requestedLabel)) return true
        }
        return matchesRequestedQuestionLabel(result.questionLabel, requestedLabel)
    }

    /**
     * Returns true when [resultLabel] (e.g. "Question 1", "Question 1 (1 of 2)", or "1.2")
     * corresponds to the requested question chip label [requestedLabel] (e.g. "Question 1", "1.2").
     */
    fun matchesRequestedQuestionLabel(resultLabel: String, requestedLabel: String): Boolean {
        val cleanRes = resultLabel.trim()
        val cleanReq = requestedLabel.trim()
        if (cleanRes.isEmpty() || cleanReq.isEmpty()) return false
        if (cleanRes.equals(cleanReq, ignoreCase = true)) return true
        if (cleanRes.startsWith("$cleanReq (", ignoreCase = true)) return true
        val resWithoutMultiSuffix = cleanRes.replace(Regex("""\s*\(\d+\s+of\s+\d+\)$""", RegexOption.IGNORE_CASE), "").trim()
        if (resWithoutMultiSuffix.equals(cleanReq, ignoreCase = true)) return true
        val resTarget = parseLabelTarget(resWithoutMultiSuffix)
        val reqTarget = parseLabelTarget(cleanReq)
        return resTarget != null && reqTarget != null && resTarget == reqTarget
    }

    /**
     * Checks if [line] is a main question heading for question [n] (Rule 5a).
     */
    fun isMainQuestionHeading(line: PaperTextLine, n: Int): Boolean {
        val trimmedLine = line.text.trim()
        if (trimmedLine.isEmpty()) return false
        val words = trimmedLine.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > 15) return false

        val clean = trimmedLine.trimStart { !it.isLetterOrDigit() }.trim()
        if (clean.isEmpty()) return false

        // 1. Check slash-joined dual keyword prefix: "QUESTION/VRAAG 3", "VRAAG / QUESTION 1", "POTŠIŠO/QUESTION 3"
        val slashPrefixMatch = SLASH_DUAL_KEYWORD_REGEX.find(clean)
        if (slashPrefixMatch != null) {
            val kw1 = slashPrefixMatch.groupValues[1]
            val kw2 = slashPrefixMatch.groupValues[2]
            val rest = slashPrefixMatch.groupValues[3]
            if (isQuestionKeywordToken(kw1) && isQuestionKeywordToken(kw2)) {
                val trimRest = rest.trimStart()
                if (trimRest.length < rest.length && remainderStartsWithTargetN(trimRest, n, strictWordBoundary = false)) {
                    return true
                }
            }
        }

        // 2. Check leading keyword token: QUESTION, VRAAG, Q (with OCR normalization and <=1 wrong letter)
        val firstLettersOrOcr = clean.takeWhile { it.isLetter() || it == '0' || it == '1' || it == '|' }
        if (firstLettersOrOcr.isNotEmpty()) {
            // 2a. Compact "Q" followed by n: e.g. "Q1", "Q 1", "Q. 1", "Q1/V1", "Q1:"
            if (firstLettersOrOcr.equals("Q", ignoreCase = true)) {
                var afterQ = clean.substring(1)
                if (afterQ.startsWith('.')) {
                    afterQ = afterQ.substring(1)
                }
                val afterQTrim = afterQ.trimStart()
                // Reject "Q1.1" (would fail in remainderStartsWithTargetN), allow "Q1", "Q 1", "Q/VRAAG 1"
                if (remainderStartsWithTargetN(afterQTrim, n, strictWordBoundary = false)) {
                    return true
                }
                if (afterQTrim.startsWith("/")) {
                    val afterSlash = afterQTrim.substring(1).trimStart()
                    val secondKw = afterSlash.takeWhile { it.isLetter() || it == '0' || it == '1' || it == '|' }
                    if (isQuestionKeywordToken(secondKw)) {
                        val afterSecondKw = afterSlash.substring(secondKw.length).trimStart()
                        if (remainderStartsWithTargetN(afterSecondKw, n, strictWordBoundary = false)) {
                            return true
                        }
                    }
                }
            }

            // 2b. Full keyword token (QUESTION / VRAAG or OCR equivalent), must be separated by whitespace or '/' from next token
            //     Unless token starts with Q immediately followed by digits (already handled in 2a when splitting on non-digits? No, firstLettersOrOcr includes '0','1','|'!)
            // Wait: if clean is "Q1" or "Q10", firstLettersOrOcr is "Q1" / "Q10"! Handle leading Q + OCR digits cleanly:
            if ((firstLettersOrOcr[0] == 'Q' || firstLettersOrOcr[0] == 'q') &&
                firstLettersOrOcr.length > 1 &&
                parseOcrInt(firstLettersOrOcr.substring(1)) == n
            ) {
                val afterToken = clean.substring(firstLettersOrOcr.length)
                if (hasMainHeadingNumberBoundary(afterToken)) {
                    return true
                }
            }

            val wordOnly = clean.takeWhile { it.isLetter() || it == '0' || it == '1' || it == '|' }
            // Check exact letters first or OCR-mapped keyword separated by space from n
            if (isQuestionKeywordToken(wordOnly)) {
                val afterKw = clean.substring(wordOnly.length)
                if (afterKw.isNotEmpty() && afterKw[0].isWhitespace()) {
                    val afterWs = afterKw.trimStart()
                    if (remainderStartsWithTargetN(afterWs, n, strictWordBoundary = false)) {
                        return true
                    }
                }
            } else {
                // Edge case: e.g. "QUEST10N" vs "QUEST1" -> try splitting purely alphabetic prefix vs OCR number suffix if glued without space?
                // Exam headings have space after QUESTION/VRAAG, except possibly missing space in OCR "QUESTION1":
                val lettersPrefix = clean.takeWhile { it.isLetter() }
                if (lettersPrefix.length >= 4 && isQuestionKeywordToken(lettersPrefix)) {
                    val afterPrefix = clean.substring(lettersPrefix.length)
                    if (remainderStartsWithTargetN(afterPrefix, n, strictWordBoundary = false)) {
                        return true
                    }
                }
            }
        }

        // 3. Standalone number-word ONE..TWENTY / EEN..TWINTIG (require EOL or ':' '.' '-' '(' '[' to avoid prose)
        val firstWord = clean.takeWhile { it.isLetter() }
        if (firstWord.isNotEmpty() && NUMBER_WORDS[firstWord.lowercase()] == n) {
            val rest = clean.substring(firstWord.length)
            if (rest.isEmpty()) return true
            val restTrim = rest.trimStart()
            if (restTrim.isEmpty()) return true
            val c = restTrim[0]
            if (c == ':' || c == '.' || c == '-' || c == '–' || c == '—' || c == '(' || c == '[') {
                return true
            }
        }

        return false
    }

    private fun isQuestionKeywordToken(rawToken: String): Boolean {
        if (rawToken.isEmpty()) return false
        val norm = normalizeKeywordOcr(rawToken)
        if (norm == "Q") return true
        // Never treat plural "QUESTIONS" as a single main question heading via 1-char edit distance
        if (norm == "QUESTIONS") return false
        if (norm in BUILT_IN_FOLDED_KEYWORDS || norm in cachedExtraFoldedSet) return true
        if (norm.length >= 4) {
            if (BUILT_IN_FOLDED_KEYWORDS.any { kw -> kw.length >= 5 && levenshteinDistance(norm, kw) <= 1 }) {
                return true
            }
            if (cachedExtraFoldedSet.any { kw -> kw.length >= 5 && levenshteinDistance(norm, kw) <= 1 }) {
                return true
            }
        }
        return false
    }

    private fun normalizeKeywordOcr(token: String): String {
        val folded = foldDiacritics(token)
        val sb = StringBuilder(folded.length)
        for (ch in folded) {
            sb.append(
                when (ch) {
                    '0' -> 'O'
                    '1', 'l', '|' -> 'I'
                    else -> ch.uppercaseChar()
                }
            )
        }
        return sb.toString()
    }

    private fun parseOcrInt(token: String): Int? {
        if (token.isEmpty()) return null
        val sb = StringBuilder(token.length)
        for (ch in token) {
            val mapped = when (ch) {
                in '0'..'9' -> ch
                'O', 'o' -> '0'
                'I', 'l', '|' -> '1'
                else -> return null
            }
            sb.append(mapped)
        }
        return sb.toString().toIntOrNull()
    }

    private fun hasMainHeadingNumberBoundary(afterNumber: String): Boolean {
        if (afterNumber.isEmpty()) return true
        val first = afterNumber[0]
        if (first.isLetterOrDigit()) return false
        // Reject "1.1" / "1.2" (dot immediately followed by a digit)
        if (first == '.' && afterNumber.getOrNull(1)?.let { it.isDigit() || parseOcrInt(it.toString()) != null } == true) {
            return false
        }
        // Reject hyphenated page/question range like "1-6"
        if ((first == '-' || first == '–') && afterNumber.getOrNull(1)?.isDigit() == true) {
            return false
        }
        return true
    }

    private fun remainderStartsWithTargetN(rest: String, n: Int, strictWordBoundary: Boolean): Boolean {
        if (rest.isEmpty()) return false
        val numMatch = LEADING_NUMBER_OR_OCR_REGEX.find(rest)
        if (numMatch != null) {
            val token = numMatch.groupValues[1]
            if (parseOcrInt(token) == n) {
                val after = rest.substring(token.length)
                if (hasMainHeadingNumberBoundary(after)) {
                    return true
                }
            }
        }
        val wordMatch = Regex("""^([A-Za-z]+)""").find(rest)
        if (wordMatch != null) {
            val w = wordMatch.groupValues[1]
            if (NUMBER_WORDS[w.lowercase()] == n) {
                val after = rest.substring(w.length)
                if (after.isEmpty()) return true
                val afterTrim = after.trimStart()
                if (strictWordBoundary) {
                    val c = afterTrim.firstOrNull() ?: return true
                    return c == ':' || c == '.' || c == '-' || c == '–' || c == '—' || c == '(' || c == '['
                }
                return !after[0].isLetterOrDigit()
            }
        }
        return false
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
        for (i in 0..s1.length) dp[i][0] = i
        for (j in 0..s2.length) dp[0][j] = j
        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost
                )
            }
        }
        return dp[s1.length][s2.length]
    }

    /**
     * Checks if a line is a stop line (Rule 5b):
     * CAPITAL letters only (case-sensitive), max 8 words, starts with required stop phrase.
     * "Total volume" or "Total marks: 10" never stop.
     */
    fun isStopLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val words = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.size > 8) return false

        val letters = trimmed.filter { it.isLetter() }
        if (letters.isEmpty() || !letters.all { it.isUpperCase() }) return false

        val clean = trimmed.trimStart { !it.isLetterOrDigit() }

        if (Regex("""^(?:SECTION|AFDELING)\s+[A-Z](?=$|[\s:.\-\)\]/])""").containsMatchIn(clean)) return true
        if (Regex("""^ANSWER\s+SHEET\b""").containsMatchIn(clean)) return true
        if (Regex("""^ANTWOORDBLAD\b""").containsMatchIn(clean)) return true
        if (Regex("""^DIAGRAM\s+SHEET\b""").containsMatchIn(clean)) return true
        if (Regex("""^DIAGRAMBLAD\b""").containsMatchIn(clean)) return true
        if (Regex("""^ADDENDUM\b""").containsMatchIn(clean)) return true
        if (Regex("""^ANNEXURE\b""").containsMatchIn(clean)) return true
        if (Regex("""^BYLAE\b""").containsMatchIn(clean)) return true
        if (Regex("""^INFORMATION\s+SHEET\b""").containsMatchIn(clean)) return true
        if (Regex("""^INLIGTINGSBLAD\b""").containsMatchIn(clean)) return true
        if (Regex("""^FORMULA\s+SHEET\b""").containsMatchIn(clean)) return true
        if (Regex("""^FORMULEBLAD\b""").containsMatchIn(clean)) return true
        if (Regex("""^TOTAL\s*:""").containsMatchIn(clean)) return true
        if (Regex("""^TOTAAL\s*:""").containsMatchIn(clean)) return true
        if (Regex("""^TOTAL\s+SECTION\b""").containsMatchIn(clean)) return true
        if (Regex("""^TOTAAL\s+AFDELING\b""").containsMatchIn(clean)) return true
        if (Regex("""^(?:TOTAL\s*/\s*TOTAAL|TOTAAL\s*/\s*TOTAL)\b""").containsMatchIn(clean)) return true

        return false
    }

    private fun lineStartsWithN1(line: PaperTextLine, n: Int): Boolean {
        val clean = line.text.trimStart { !it.isLetterOrDigit() }.trim()
        val prefix = "$n.1"
        if (!clean.startsWith(prefix)) return false
        val remainder = clean.substring(prefix.length)
        if (remainder.isEmpty()) return true
        val nextChar = remainder[0]
        if (nextChar.isDigit()) return false
        if (nextChar == '.' && remainder.getOrNull(1)?.isDigit() == true) {
            // Allow "1.1.1" sub-sub-question heading as evidence of n.1
            return !AiNumberingChecker.looksLikeMeasurementOrValue(clean.substringAfter('.').substringAfter('.'))
        }
        val validDelim = nextChar.isWhitespace() || nextChar == ')' || nextChar == ']' ||
            nextChar == '.' || nextChar == ':' || nextChar == '-'
        if (!validDelim) return false
        return !AiNumberingChecker.looksLikeMeasurementOrValue(remainder)
    }

    /**
     * Finds candidate main question heading indices for question [n], coalescing bilingual
     * second headings within 3 lines (Rule 5a) and disambiguating instructions vs question body.
     */
    fun findHeadingsForMainQuestion(allLines: List<PaperTextLine>, n: Int): List<PaperTextLine> {
        return findHeadingIndicesForMainQuestion(allLines, n).map { allLines[it] }
    }

    private fun detectHeadingLanguageFamily(text: String): String {
        val clean = text.trimStart { !it.isLetterOrDigit() }.trim()
        val upperFolded = foldDiacritics(clean).uppercase()
        val firstWordRaw = clean.takeWhile { it.isLetter() }
        val firstWordLower = firstWordRaw.lowercase()
        val firstWordFolded = foldDiacritics(firstWordRaw).uppercase()

        val hasEn = upperFolded.startsWith("QUESTION") ||
            Regex("""^Q(?:\.|\s|\d|/)""").containsMatchIn(upperFolded) ||
            firstWordLower in setOf(
                "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
                "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
                "eighteen", "nineteen", "twenty"
            )
        val hasAf = upperFolded.contains("VRAAG") ||
            firstWordLower in setOf(
                "een", "twee", "drie", "vier", "vyf", "ses", "sewe", "agt", "nege", "tien",
                "elf", "twaalf", "dertien", "veertien", "vyftien", "sestien", "sewentien",
                "agtien", "negentien", "twintig"
            )
        val matchedOtherKeyword = firstWordFolded.takeIf { kw ->
            kw != "QUESTION" && kw != "VRAAG" &&
                (kw in BUILT_IN_FOLDED_KEYWORDS || kw in cachedExtraFoldedSet)
        }

        val count = (if (hasEn) 1 else 0) + (if (hasAf) 1 else 0) + (if (matchedOtherKeyword != null) 1 else 0)
        return when {
            count > 1 -> "BOTH"
            matchedOtherKeyword != null -> matchedOtherKeyword
            hasAf -> "AF"
            else -> "EN"
        }
    }

    private fun isDifferentLanguagePair(firstText: String, secondText: String): Boolean {
        val l1 = detectHeadingLanguageFamily(firstText)
        val l2 = detectHeadingLanguageFamily(secondText)
        return l1 != "BOTH" && l2 != "BOTH" && l1 != l2
    }

    private fun findHeadingIndicesForMainQuestion(allLines: List<PaperTextLine>, n: Int): List<Int> {
        val rawIndices = allLines.indices.filter { isMainQuestionHeading(allLines[it], n) }
        if (rawIndices.isEmpty()) return emptyList()

        // Rule 5a: A second heading with the SAME n within 3 lines (other language) belongs
        // to the same question and is never removed. Keep the cluster start & end index.
        val clusters = mutableListOf<IntRange>()
        for (idx in rawIndices) {
            val prev = clusters.lastOrNull()
            if (prev != null &&
                allLines[idx].page == allLines[prev.last].page &&
                (idx - prev.last) <= 3 &&
                isDifferentLanguagePair(allLines[prev.last].text, allLines[idx].text)
            ) {
                clusters[clusters.lastIndex] = prev.first..idx
            } else {
                clusters.add(idx..idx)
            }
        }

        if (clusters.size == 1) return listOf(clusters.single().first)

        val candidateStartSet = clusters.map { it.first }.toSet()
        val clustersWithN1 = clusters.filterIndexed { cIdx, range ->
            val nextClusterStart = clusters.getOrNull(cIdx + 1)?.first ?: allLines.size
            val windowStart = range.last + 1
            val windowEnd = min(min(range.last + 13, nextClusterStart), allLines.size)
            var found = false
            for (i in windowStart until windowEnd) {
                val line = allLines[i]
                if (i !in candidateStartSet && (isMainQuestionHeading(line, n + 1) || isStopLine(line.text))) {
                    break
                }
                if (lineStartsWithN1(line, n)) {
                    found = true
                    break
                }
            }
            found
        }

        return when {
            clustersWithN1.size == 1 -> listOf(clustersWithN1.single().first)
            clustersWithN1.size > 1 -> clustersWithN1.map { it.first }
            else -> listOf(clusters.last().first)
        }
    }

    /**
     * Finds all question/memo spans in [doc] matching [targetLabel] (e.g. "Question 3" or "1.2").
     */
    fun findQuestions(
        doc: ExtractedPaperDocument,
        targetLabel: String,
        cutAutomatically: Boolean
    ): List<LocatedQuestionSpan> {
        val target = parseLabelTarget(targetLabel) ?: return emptyList()
        val (mainN, subTarget) = target

        val allLines = doc.pages.flatMap { it.lines }
        if (allLines.isEmpty()) return emptyList()

        val headingIndices = findHeadingIndicesForMainQuestion(allLines, mainN)
        if (headingIndices.isEmpty()) return emptyList()

        val foreignHeadingByLineIdx = collectForeignHeadingMap(allLines, excludeN = mainN)

        val isDuplicate = headingIndices.size > 1
        val baseDisplayLabel = subTarget ?: "Question $mainN"

        val spans = headingIndices.mapNotNull { headingIdx ->
            locateQuestionSpanForHeading(
                allLines = allLines,
                pages = doc.pages,
                docPageCount = doc.pageCount,
                mainN = mainN,
                subTarget = subTarget,
                headingIndex = headingIdx,
                cutAutomatically = cutAutomatically,
                foreignHeadingByLineIdx = foreignHeadingByLineIdx
            )
        }

        return if (isDuplicate && spans.size > 1) {
            spans.mapIndexed { index, span ->
                span.copy(label = "$baseDisplayLabel (${index + 1} of ${spans.size})")
            }
        } else {
            spans
        }
    }

    private fun collectForeignHeadingMap(
        allLines: List<PaperTextLine>,
        excludeN: Int
    ): Map<Int, Int> {
        val map = LinkedHashMap<Int, Int>()
        for (qNum in 1..25) {
            if (qNum == excludeN) continue
            val indices = findHeadingIndicesForMainQuestion(allLines, qNum)
            for (idx in indices) {
                map.putIfAbsent(idx, qNum)
            }
        }
        return map
    }

    private fun detectAnyOtherMainHeadingAt(
        allLines: List<PaperTextLine>,
        lineIndex: Int,
        mainN: Int,
        foreignHeadingByLineIdx: Map<Int, Int>
    ): Int? {
        foreignHeadingByLineIdx[lineIndex]?.let { return it }
        val line = allLines[lineIndex]
        if (isMainQuestionHeading(line, mainN + 1)) return mainN + 1
        // Also catch any strict standalone QUESTION/VRAAG/Q heading for another question number
        // that might not have appeared in 1..25 clusters (e.g. Q6 after Q4 when Q5 wasn't present).
        val clean = line.text.trimStart { !it.isLetterOrDigit() }.trim()
        val words = clean.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val isShortOrAllCaps = words.size <= 5 || clean.filter { it.isLetter() }.let { letters ->
            letters.isNotEmpty() && letters.all { it.isUpperCase() }
        }
        if (isShortOrAllCaps) {
            for (otherN in 1..25) {
                if (otherN == mainN) continue
                if (isMainQuestionHeading(line, otherN)) {
                    return otherN
                }
            }
        }
        return null
    }

    /**
     * True when line [index] is the first sub-question of question [mainN] + 1, for papers where
     * the next "QUESTION" heading was not read. Requires that [mainN]'s own numbering was seen
     * before it and does not appear again after it.
     */
    private fun startsNextQuestionNumbering(
        allLines: List<PaperTextLine>,
        index: Int,
        headingIndex: Int,
        mainN: Int
    ): Boolean {
        if (!lineStartsWithN1(allLines[index], mainN + 1)) return false
        val ownNumber = Regex("""^$mainN\.\d""")
        fun isOwn(line: PaperTextLine) =
            ownNumber.containsMatchIn(line.text.trimStart { !it.isLetterOrDigit() })
        return (headingIndex until index).any { isOwn(allLines[it]) } &&
            (index + 1 until allLines.size).none { isOwn(allLines[it]) }
    }

    private fun locateQuestionSpanForHeading(
        allLines: List<PaperTextLine>,
        pages: List<PaperPageText>,
        docPageCount: Int,
        mainN: Int,
        subTarget: String?,
        headingIndex: Int,
        cutAutomatically: Boolean,
        foreignHeadingByLineIdx: Map<Int, Int>
    ): LocatedQuestionSpan? {
        if (headingIndex !in allLines.indices) return null
        val heading = allLines[headingIndex]

        // Find end of main question: first later heading of ANY other question number or a stop line (Rules 5a/5b + cross-question safety).
        var endIdxOfMain = allLines.lastIndex
        var nextLineOfMain: PaperTextLine? = null

        for (i in (headingIndex + 1) until allLines.size) {
            val line = allLines[i]
            val foreignN = detectAnyOtherMainHeadingAt(allLines, i, mainN, foreignHeadingByLineIdx)
            if (foreignN != null || isStopLine(line.text) || startsNextQuestionNumbering(allLines, i, headingIndex, mainN)) {
                nextLineOfMain = line
                endIdxOfMain = (i - 1).coerceAtLeast(headingIndex)
                break
            }
        }

        if (subTarget == null) {
            val rawSpan = buildLocatedSpan(
                label = "Question $mainN",
                allLines = allLines,
                pages = pages,
                startLine = heading,
                endLine = allLines[endIdxOfMain],
                nextLine = nextLineOfMain,
                docPageCount = docPageCount,
                cutAutomatically = cutAutomatically
            )
            return verifyAndTrimForeignQuestionHeading(
                doc = ExtractedPaperDocument(
                    isPdf = true,
                    contentHash = "",
                    pageCount = docPageCount,
                    usedOcr = pages.any { it.usedOcr },
                    pages = pages,
                    lineById = allLines.associateBy { it.id }
                ),
                span = rawSpan,
                targetLabel = "Question $mainN",
                cutAutomatically = cutAutomatically,
                precomputedForeignMap = foreignHeadingByLineIdx
            )
        }

        // Sub-question x.y (Rule 5d)
        val mainQLines = allLines.subList(headingIndex, endIdxOfMain + 1)
        val isFirstSub = subTarget == "$mainN.1"

        val matchingIndices = mainQLines.indices.filter { idx ->
            idx > 0 && lineStartsSubNumber(mainQLines[idx], subTarget)
        }

        val chosenIdxInMain: Int = if (isFirstSub) {
            0 // Rule 5d: The FIRST sub-question (x.1) starts at the main heading.
        } else {
            when (matchingIndices.size) {
                0 -> return null
                1 -> matchingIndices.first()
                else -> {
                    val prevCandidates = buildPreviousSubNumberCandidates(subTarget)
                    val prevIdx = prevCandidates.firstNotNullOfOrNull { prevSub ->
                        mainQLines.indexOfFirst { lineStartsSubNumber(it, prevSub) }.takeIf { it >= 0 }
                    }
                    if (prevIdx != null) {
                        matchingIndices.firstOrNull { it > prevIdx } ?: matchingIndices.first()
                    } else {
                        matchingIndices.first()
                    }
                }
            }
        }

        val startLine = mainQLines[chosenIdxInMain]
        val scanStartIdx = if (isFirstSub && matchingIndices.isNotEmpty()) {
            matchingIndices.first() + 1
        } else {
            chosenIdxInMain + 1
        }

        var endLine: PaperTextLine = mainQLines.last()
        var nextLine: PaperTextLine? = nextLineOfMain
        val subDepth = subTarget.split('.').size

        if (scanStartIdx < mainQLines.size) {
            for (i in scanStartIdx until mainQLines.size) {
                val candidateLine = mainQLines[i]
                val candidateNum = extractLeadingSubNumber(candidateLine.text, mainN)
                if (candidateNum != null && candidateNum != subTarget) {
                    val candDepth = candidateNum.split('.').size
                    if (candDepth <= subDepth) {
                        endLine = mainQLines[(i - 1).coerceAtLeast(chosenIdxInMain)]
                        nextLine = candidateLine
                        break
                    }
                }
            }
        }

        val rawSubSpan = buildLocatedSpan(
            label = subTarget,
            allLines = allLines,
            pages = pages,
            startLine = startLine,
            endLine = endLine,
            nextLine = nextLine,
            docPageCount = docPageCount,
            cutAutomatically = cutAutomatically
        )
        return verifyAndTrimForeignQuestionHeading(
            doc = ExtractedPaperDocument(
                isPdf = true,
                contentHash = "",
                pageCount = docPageCount,
                usedOcr = pages.any { it.usedOcr },
                pages = pages,
                lineById = allLines.associateBy { it.id }
            ),
            span = rawSubSpan,
            targetLabel = subTarget,
            cutAutomatically = cutAutomatically,
            precomputedForeignMap = foreignHeadingByLineIdx
        )
    }

    private fun buildPreviousSubNumberCandidates(subTarget: String): List<String> {
        val parts = subTarget.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size < 2) return emptyList()
        return buildList {
            if (parts.last() > 1) {
                add((parts.dropLast(1) + (parts.last() - 1)).joinToString("."))
            }
            if (parts.size > 2) {
                add(parts.dropLast(1).joinToString("."))
            }
        }
    }

    private fun lineStartsSubNumber(line: PaperTextLine, subNumber: String): Boolean {
        val clean = line.text.trimStart { !it.isLetterOrDigit() }.trim()
        if (!clean.startsWith(subNumber)) return false
        val remainder = clean.substring(subNumber.length)
        if (remainder.isEmpty()) return true
        val nextChar = remainder[0]
        if (nextChar.isDigit()) return false
        if (nextChar == '.' && remainder.getOrNull(1)?.isDigit() == true) return false
        val validBoundary = nextChar == ' ' || nextChar == '\t' || nextChar == ')' ||
            nextChar == ']' || nextChar == ':' || nextChar == '.'
        if (!validBoundary) return false
        return !AiNumberingChecker.looksLikeMeasurementOrValue(remainder)
    }

    private fun extractLeadingSubNumber(text: String, mainN: Int): String? {
        val clean = text.trimStart { !it.isLetterOrDigit() }.trim()
        val match = LEADING_SUBNUMBER_REGEX.find(clean) ?: return null
        val num = match.groupValues[1]
        val parts = num.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size < 2 || parts[0] != mainN) return null

        val remainder = clean.substring(num.length)
        if (remainder.isNotEmpty()) {
            val first = remainder[0]
            if (first.isDigit()) return null
            if (first == '.' && remainder.getOrNull(1)?.isDigit() == true) return null
            if (first != ' ' && first != '\t' && first != ')' && first != ']' && first != ':' && first != '.') {
                return null
            }
            if (AiNumberingChecker.looksLikeMeasurementOrValue(remainder)) return null
        }
        return num
    }

    /**
     * Checks if a line is a junk line to be deleted or ignored when trimming cuts:
     * lines containing (ignore case) "downloaded from", ".co.za", "copyright reserved", "please turn over",
     * "blaai om asseblief", "vertroulik", "confidential", "NSC", "NSS", "DBE/", or a line that is only a page number.
     */
    fun isJunkLine(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.all { it.isDigit() }) return true
        val lower = trimmed.lowercase()
        return lower.contains("downloaded from") ||
            lower.contains(".co.za") ||
            lower.contains("copyright reserved") ||
            lower.contains("please turn over") ||
            lower.contains("blaai om asseblief") ||
            lower.contains("vertroulik") ||
            lower.contains("confidential") ||
            Regex("""(?i)\b(?:nsc|nss)\b""").containsMatchIn(trimmed) ||
            lower.contains("dbe/")
    }

    private fun pageHasVisualInsideCut(
        pageInfo: PaperPageText?,
        allLinesOnPage: List<PaperTextLine>,
        sliceTop: Float,
        sliceBottom: Float
    ): Boolean {
        if (pageInfo == null) return false
        val regions = pageInfo.visualRegionsY
        if (regions.isEmpty()) return false
        val hasFigureOrTableInSlice = regions.any { reg ->
            !reg.isFullPageBackground &&
                reg.bottom > sliceTop + 0.005f &&
                reg.top < sliceBottom - 0.005f
        }
        if (hasFigureOrTableInSlice) return true
        return allLinesOnPage.isEmpty() && regions.any { it.isFullPageBackground }
    }

    private fun buildLocatedSpan(
        label: String,
        allLines: List<PaperTextLine>,
        pages: List<PaperPageText>,
        startLine: PaperTextLine,
        endLine: PaperTextLine,
        nextLine: PaperTextLine?,
        docPageCount: Int,
        cutAutomatically: Boolean
    ): LocatedQuestionSpan {
        val lastDocPage = docPageCount.coerceAtLeast(1)
        var curStartPage = startLine.page.coerceIn(1, lastDocPage)
        var curEndPage: Int
        var startY: Float
        var endY: Float
        var uncertain = false
        var uncertainReason: String? = null

        if (cutAutomatically) {
            startY = (startLine.top - 0.01f).coerceIn(0f, 0.985f)
            if (nextLine == null) {
                curEndPage = lastDocPage
                endY = 1f
            } else {
                curEndPage = nextLine.page.coerceIn(curStartPage, lastDocPage)
                endY = (nextLine.top - 0.01f).coerceIn(0.015f, 1f)
            }

            if (curStartPage == curEndPage && endY <= startY + 0.005f) {
                startY = 0f
                endY = 1f
                uncertain = true
                uncertainReason = "Check cut: wraps across columns on page $curStartPage."
            }
        } else {
            startY = 0f
            endY = 1f
            curEndPage = if (nextLine == null) lastDocPage else nextLine.page.coerceIn(curStartPage, lastDocPage)
        }

        // Header-only page trimming (Rule 2):
        // When a question's cut would start or end on a page where everything inside the cut
        // (after removing junk lines) is empty, drop that page from the cut.
        // Never drop a page that has real text, a figure, or a table inside the cut.
        val pageByNumber = pages.associateBy { it.pageNumber }
        val linesByPage = allLines.groupBy { it.page }

        while (curEndPage > curStartPage) {
            val allOnEnd = linesByPage[curEndPage].orEmpty()
            val linesInCutOnEnd = allOnEnd.filter { line ->
                nextLine == null || nextLine.page > curEndPage || line.lineNumber < nextLine.lineNumber
            }
            val nonJunkLines = linesInCutOnEnd.filter { !isJunkLine(it.text) }
            val sliceBottom = if (nextLine != null && nextLine.page == curEndPage) nextLine.top else 1f
            val hasVisual = pageHasVisualInsideCut(pageByNumber[curEndPage], allOnEnd, 0f, sliceBottom)
            if (nonJunkLines.isEmpty() && !hasVisual) {
                curEndPage--
                endY = 1f
            } else {
                break
            }
        }

        while (curStartPage < curEndPage) {
            val allOnStart = linesByPage[curStartPage].orEmpty()
            val linesInCutOnStart = allOnStart.filter { line ->
                line.lineNumber >= startLine.lineNumber &&
                    (nextLine == null || nextLine.page > curStartPage || line.lineNumber < nextLine.lineNumber)
            }
            val nonJunkLines = linesInCutOnStart.filter { !isJunkLine(it.text) }
            val sliceTop = startLine.top
            val sliceBottom = if (nextLine != null && nextLine.page == curStartPage) nextLine.top else 1f
            val hasVisual = pageHasVisualInsideCut(pageByNumber[curStartPage], allOnStart, sliceTop, sliceBottom)
            if (nonJunkLines.isEmpty() && !hasVisual) {
                curStartPage++
                startY = 0f
            } else {
                break
            }
        }

        val effectiveEndLine = if (curEndPage < endLine.page) {
            allLines.lastOrNull { it.page == curEndPage && !isJunkLine(it.text) }
                ?: allLines.lastOrNull { it.page == curEndPage }
                ?: endLine
        } else {
            endLine
        }

        val effectiveStartLine = if (curStartPage > startLine.page) {
            allLines.firstOrNull { it.page == curStartPage && !isJunkLine(it.text) }
                ?: allLines.firstOrNull { it.page == curStartPage }
                ?: startLine
        } else {
            startLine
        }

        val spanUsedOcr = pages.any { it.pageNumber in curStartPage..curEndPage && it.usedOcr }
        if (spanUsedOcr) {
            uncertain = true
            if (uncertainReason == null) {
                uncertainReason = "Check cut"
            }
        }

        return LocatedQuestionSpan(
            label = label,
            startLine = effectiveStartLine,
            endLine = effectiveEndLine,
            nextLine = nextLine,
            startPage = curStartPage,
            endPage = curEndPage,
            startYFraction = startY,
            endYFraction = endY,
            isWholePages = !cutAutomatically,
            isCutUncertain = uncertain,
            uncertainReason = uncertainReason
        )
    }

    /**
     * Safety check on EVERY cut (question and memo):
     * If the cut contains the heading of a different question number N:
     * 1) Cut cleanly before that heading when possible;
     * 2) Otherwise mark the span uncertain with reason "Contains Question N".
     */
    fun verifyAndTrimForeignQuestionHeading(
        doc: ExtractedPaperDocument,
        span: LocatedQuestionSpan,
        targetLabel: String = span.label,
        cutAutomatically: Boolean = !span.isWholePages,
        precomputedForeignMap: Map<Int, Int>? = null
    ): LocatedQuestionSpan {
        val allLines = doc.pages.flatMap { it.lines }
        if (allLines.isEmpty()) return span

        val targetClean = targetLabel.replace(Regex("""\s*\(\d+\s+of\s+\d+\)$""", RegexOption.IGNORE_CASE), "").trim()
        val labelClean = span.label.replace(Regex("""\s*\(\d+\s+of\s+\d+\)$""", RegexOption.IGNORE_CASE), "").trim()
        val mainN = parseLabelTarget(labelClean)?.first ?: parseLabelTarget(targetClean)?.first
            ?: return span

        val startIdx = allLines.indexOfFirst { it.id == span.startLine.id }.takeIf { it >= 0 } ?: return span
        val nextIdxExclusive = span.nextLine?.id?.let { nId ->
            allLines.indexOfFirst { it.id == nId }.takeIf { it > startIdx }
        } ?: allLines.size

        val foreignMap = precomputedForeignMap ?: collectForeignHeadingMap(allLines, excludeN = mainN)

        fun isInsideActiveVisualSlice(line: PaperTextLine): Boolean {
            if (line.page !in span.startPage..span.endPage) return false
            if (span.isWholePages) return false
            val sliceTop = if (line.page == span.startPage) span.startYFraction else 0f
            val sliceBottom = if (line.page == span.endPage) span.endYFraction else 1f
            val midY = (line.top + line.bottom) * 0.5f
            return midY >= sliceTop + 0.005f && midY <= sliceBottom - 0.005f
        }

        // Skip bilingual second heading belonging to startLine's own question cluster
        val firstForeignEntry = allLines.indices
            .asSequence()
            .filter { idx ->
                val line = allLines[idx]
                val inLineSpan = idx > startIdx && idx < nextIdxExclusive
                val inVisualSlice = idx != startIdx && isInsideActiveVisualSlice(line)
                inLineSpan || inVisualSlice
            }
            .mapNotNull { idx ->
                detectAnyOtherMainHeadingAt(allLines, idx, mainN, foreignMap)?.let { otherN ->
                    idx to otherN
                }
            }
            .firstOrNull()
            ?: return span

        val (foreignIdx, foreignN) = firstForeignEntry
        val foreignLine = allLines[foreignIdx]

        // Can we cleanly cut BEFORE foreignLine?
        val canCutBefore = cutAutomatically &&
            foreignIdx > startIdx &&
            (foreignLine.page > span.startLine.page ||
                (foreignLine.page == span.startLine.page && foreignLine.top > (span.startLine.top + 0.015f)))

        if (canCutBefore) {
            val trimmedSpan = buildLocatedSpan(
                label = span.label,
                allLines = allLines,
                pages = doc.pages,
                startLine = span.startLine,
                endLine = allLines[(foreignIdx - 1).coerceAtLeast(startIdx)],
                nextLine = foreignLine,
                docPageCount = doc.pageCount,
                cutAutomatically = true
            )
            // Verify the trimmed slice itself doesn't still visually include a foreign heading
            val stillContainsForeign = allLines.indices.any { idx ->
                val line = allLines[idx]
                val detected = detectAnyOtherMainHeadingAt(allLines, idx, mainN, foreignMap)
                if (detected == null) {
                    false
                } else {
                    val trimmedNextIdx = trimmedSpan.nextLine?.id?.let { nid ->
                        allLines.indexOfFirst { it.id == nid }
                    } ?: allLines.size
                    val inSpanAfter = idx > startIdx && idx < trimmedNextIdx
                    val inVisualAfter = idx != startIdx &&
                        line.page in trimmedSpan.startPage..trimmedSpan.endPage &&
                        run {
                            val st = if (line.page == trimmedSpan.startPage) trimmedSpan.startYFraction else 0f
                            val sb = if (line.page == trimmedSpan.endPage) trimmedSpan.endYFraction else 1f
                            val mid = (line.top + line.bottom) * 0.5f
                            mid >= st + 0.005f && mid <= sb - 0.005f
                        }
                    inSpanAfter || inVisualAfter
                }
            }
            if (!stillContainsForeign) {
                return trimmedSpan.copy(
                    isCutUncertain = trimmedSpan.isCutUncertain || span.isCutUncertain,
                    uncertainReason = trimmedSpan.uncertainReason ?: span.uncertainReason
                )
            }
        }

        return span.copy(
            isCutUncertain = true,
            uncertainReason = "Contains Question $foreignN"
        )
    }

    /**
     * Bundle B Rule 1: Extracts sorted distinct main question numbers (1..20) detected by heading rules.
     */
    fun extractPaperOutline(doc: ExtractedPaperDocument): List<Int> {
        val allLines = doc.pages.flatMap { it.lines }
        if (allLines.isEmpty()) return emptyList()
        return (1..20).filter { n ->
            findHeadingIndicesForMainQuestion(allLines, n).isNotEmpty()
        }
    }

    /**
     * Formats outline numbers as e.g. "Questions found: 1 to 9" or "Questions found: 1, 2, 4".
     */
    fun formatOutlineSummary(foundNumbers: List<Int>): String {
        val sorted = foundNumbers.distinct().sorted()
        if (sorted.isEmpty()) return "No headings found"
        val parts = mutableListOf<String>()
        var runStart = sorted.first()
        var runEnd = sorted.first()
        for (i in 1 until sorted.size) {
            val cur = sorted[i]
            if (cur == runEnd + 1) {
                runEnd = cur
            } else {
                parts.addAll(formatOutlineRun(runStart, runEnd))
                runStart = cur
                runEnd = cur
            }
        }
        parts.addAll(formatOutlineRun(runStart, runEnd))
        return "Questions found: ${parts.joinToString(", ")}"
    }

    private fun formatOutlineRun(start: Int, end: Int): List<String> {
        val len = end - start + 1
        return if (len >= 3) {
            listOf("$start to $end")
        } else {
            (start..end).map { it.toString() }
        }
    }

    /**
     * Bundle B Rule 1:
     * Flags missing heading if a requested main question heading is missing, if requested+1 is missing
     * before a later heading, or if the paper's heading sequence has a gap (e.g. 1, 2, 4 -> missing 3).
     */
    fun detectOutlineGapNotice(foundNumbers: List<Int>, targetLabel: String): String? {
        val sorted = foundNumbers.distinct().sorted()
        if (sorted.isEmpty()) return null
        val parsed = parseLabelTarget(targetLabel)
        val mainN = parsed?.first
        if (mainN != null) {
            if (mainN !in sorted) {
                return "Question $mainN heading not found"
            }
            if ((mainN + 1) !in sorted && sorted.any { it > mainN + 1 }) {
                return "Question ${mainN + 1} heading not found"
            }
        }
        if (sorted.size >= 2) {
            val minN = sorted.first()
            val maxN = sorted.last()
            val gap = (minN..maxN).firstOrNull { it !in sorted }
            if (gap != null) {
                return "Question $gap heading not found"
            }
        }
        return null
    }

    private val REF_WORD_WITH_ID_REGEX = Regex(
        """\b(TEXT|SOURCE|FIGURE|DIAGRAM|TABLE|GRAPH|ANNEXURE|ADDENDUM|TEKS|BRON|FIGUUR|GRAFIEK|TABEL|BYLAE)\s+([A-Z](?![A-Za-z])|\d+(?:\.\d+)*)\b""",
        RegexOption.IGNORE_CASE
    )
    private val REF_SHEET_REGEX = Regex(
        """\b(DIAGRAM\s+SHEET|DIAGRAMBLAD|ANSWER\s+SHEET|ANTWOORDBLAD)(?:\s+([A-Z](?![A-Za-z])|\d+(?:\.\d+)*))?\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Bundle B Rule 2 (questions only):
     * Scans lines inside the cut for references like TEXT A, FIGURE 3.2, ANNEXURE B, DIAGRAM SHEET, ANSWER SHEET.
     * If a line starting with that exact word+id exists outside the cut (and not already in [extraPages]),
     * returns the first [ReferenceSuggestion] (`"This question uses X on page Y. Add page Y?"`).
     */
    fun findOutsideReference(
        qDoc: ExtractedPaperDocument,
        startLineId: String?,
        nextLineId: String?,
        cutFromPage: Int,
        cutToPage: Int,
        extraPages: List<Int> = emptyList()
    ): ReferenceSuggestion? {
        if (startLineId.isNullOrBlank()) return null
        val allLines = qDoc.pages.flatMap { it.lines }
        if (allLines.isEmpty()) return null
        val startIdx = allLines.indexOfFirst { it.id == startLineId }
        if (startIdx < 0) return null
        val endIdxExclusive = if (!nextLineId.isNullOrBlank()) {
            allLines.indexOfFirst { it.id == nextLineId }.takeIf { it > startIdx } ?: allLines.size
        } else {
            allLines.size
        }

        val cutLines = allLines.subList(startIdx, endIdxExclusive)
        val extraSet = extraPages.toSet()

        // Collect ordered distinct normalized references mentioned in the cut
        val referencedItems = linkedMapOf<String, Pair<String, String?>>() // displayName -> (word, id?)
        for (line in cutLines) {
            for (m in REF_SHEET_REGEX.findAll(line.text)) {
                val sheetWord = m.groupValues[1].replace(Regex("""\s+"""), " ").uppercase()
                val optId = m.groupValues[2].trim().takeIf { it.isNotEmpty() }?.uppercase()
                val key = if (optId != null) "$sheetWord $optId" else sheetWord
                referencedItems.putIfAbsent(key, sheetWord to optId)
            }
            for (m in REF_WORD_WITH_ID_REGEX.findAll(line.text)) {
                val refWord = m.groupValues[1].uppercase()
                val refId = m.groupValues[2].uppercase()
                val key = "$refWord $refId"
                referencedItems.putIfAbsent(key, refWord to refId)
            }
        }
        if (referencedItems.isEmpty()) return null

        // Look for any line OUTSIDE the cut whose start defines that word + id
        for ((displayName, pair) in referencedItems) {
            val (refWord, refId) = pair
            val wordPattern = refWord.split(' ').joinToString("""\s+""") { Regex.escape(it) }
            val startRegex = if (refId != null) {
                Regex("""^(?i)$wordPattern\s+${Regex.escape(refId)}(?:$|[^A-Za-z0-9.])""")
            } else {
                Regex("""^(?i)$wordPattern(?:$|[^A-Za-z0-9.])""")
            }

            val outsideMatch = allLines.withIndex().firstOrNull { (idx, candidate) ->
                val p = candidate.page
                if (p in extraSet) return@firstOrNull false
                val outsideLineSpan = idx < startIdx || idx >= endIdxExclusive
                val outsidePageRange = p !in cutFromPage..cutToPage
                if (!outsideLineSpan || !outsidePageRange) return@firstOrNull false
                val cleaned = candidate.text
                    .trimStart { !it.isLetterOrDigit() }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                startRegex.containsMatchIn(cleaned)
            }

            if (outsideMatch != null) {
                return ReferenceSuggestion(
                    refName = displayName,
                    pageNumber = outsideMatch.value.page
                )
            }
        }
        return null
    }
}

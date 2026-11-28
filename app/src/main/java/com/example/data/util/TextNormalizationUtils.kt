package com.example.data.util

data class TextPreviewError(
    val line: Int,
    val message: String,
    val snippet: String = "",
    val kind: Kind = Kind.LATEX
) {
    enum class Kind {
        LATEX,
        SYMBOL,
        LIMIT
    }
}

/**
 * Offline text cleaning, PDF/Word broken-line joining, picture-marker parsing,
 * structural LaTeX pre-checks, and duplicate normalization utilities.
 */
object TextNormalizationUtils {

    const val MAX_TEXT_PAGE_CHARS = 20_000

    val PICTURE_TOKEN_REGEX = Regex("""\[\[picture:([A-Za-z0-9_.-]+)(?:\|([^\]]*))?]]""")

    private val QUESTION_OR_SECTION_REGEX = Regex(
        """^\s*(?:QUESTION|SECTION|PART)\b.*""",
        RegexOption.IGNORE_CASE
    )
    private val CAPITAL_HEADING_REGEX = Regex(
        """^\s*[A-Z0-9][A-Z0-9\s\-:.,/()]{3,}\s*$"""
    )
    private val LIST_NUMBER_START_REGEX = Regex(
        """^\s*\d+(?:\.\d+)+\.?(?:\s+.*|$)"""
    )
    private val BULLET_START_REGEX = Regex(
        """^\s*(?:•|\*|\u2023|\u25E6|\-(?=\s)|\.(?=\s))\s*.*$"""
    )
    private val UNSAFE_LATEX_COMMAND_REGEX = Regex(
        """\\(?:href|url|includegraphics|htmlClass|htmlId|htmlStyle|htmlData)\b"""
    )

    fun buildPictureToken(fileName: String, caption: String? = null): String {
        val cleanName = fileName.trim()
        val cleanCaption = caption
            ?.replace("]", "")
            ?.replace("[", "")
            ?.replace("|", "-")
            ?.replace("\n", " ")
            ?.trim()
            ?.ifBlank { null }
        return if (cleanCaption != null) {
            "[[picture:$cleanName|$cleanCaption]]"
        } else {
            "[[picture:$cleanName]]"
        }
    }

    fun extractEmbeddedMediaFileNames(rawText: String?): Set<String> {
        if (rawText.isNullOrBlank()) return emptySet()
        return PICTURE_TOKEN_REGEX.findAll(rawText)
            .mapNotNull { it.groupValues[1].takeIf { n -> n.isNotBlank() } }
            .toSet()
    }

    /**
     * Cleans pasted text while never silently deleting visible characters:
     * - normalizes CRLF/CR to \n
     * - normalizes non-breaking / exotic spaces to ASCII space
     * - removes invisible zero-width format characters
     * - replaces smart quotes, typographic dashes, ligatures (fi, fl, ff, ffi, ffl), and Unicode minus
     * - preserves Unicode maths symbols (², √, ≤, ≥, ×, ÷, π, °, Ω, µ, etc.)
     */
    fun cleanPastedText(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            when (c) {
                '\r' -> {
                    if (i + 1 < raw.length && raw[i + 1] == '\n') {
                        i++
                    }
                    sb.append('\n')
                }
                '\u00A0', '\u2007', '\u202F', '\u205F', '\u3000',
                in '\u2002'..'\u200A' -> sb.append(' ')
                '\u200B', '\u200C', '\u200D', '\uFEFF', '\u2060', '\u00AD' -> {
                    // Invisible zero-width characters removed cleanly
                }
                '\u201C', '\u201D', '\u201E', '\u201F', '\u00AB', '\u00BB' -> sb.append('"')
                '\u2018', '\u2019', '\u201A', '\u201B', '\u02BC', '\u2032' -> sb.append('\'')
                '\u2012', '\u2013', '\u2014', '\u2015' -> sb.append('-')
                '\u2212' -> sb.append('-')
                '\uFB00' -> sb.append("ff")
                '\uFB01' -> sb.append("fi")
                '\uFB02' -> sb.append("fl")
                '\uFB03' -> sb.append("ffi")
                '\uFB04' -> sb.append("ffl")
                '\uFB05' -> sb.append("ft")
                '\uFB06' -> sb.append("st")
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    /**
     * Joins hard mid-sentence PDF/Word line breaks cleanly:
     * Joins line N to line N+1 when:
     * - neither line is blank or a table / picture / display-math boundary,
     * - line N does NOT end in '.', '?', ':', ';', or ')',
     * - line N+1 does NOT start with a number (e.g. 1.1), bullet, capital heading, or QUESTION.
     */
    fun joinBrokenLines(text: String): Pair<String, Boolean> {
        if (text.isEmpty() || !text.contains('\n')) return text to false

        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        if (lines.size <= 1) return text to false

        val out = mutableListOf<String>()
        var joinedAny = false

        var idx = 0
        while (idx < lines.size) {
            var current = lines[idx]
            while (idx + 1 < lines.size && shouldJoinLines(current, lines[idx + 1])) {
                val leftTrimmed = current.trimEnd()
                val rightTrimmed = lines[idx + 1].trimStart()
                current = if (leftTrimmed.endsWith("-") &&
                    leftTrimmed.length >= 2 &&
                    leftTrimmed[leftTrimmed.length - 2].isLetter() &&
                    rightTrimmed.firstOrNull()?.isLetter() == true
                ) {
                    // Word-wrap hyphenated break across PDF line (keep hyphen only if unsure? strip wrap hyphen cleanly)
                    leftTrimmed.dropLast(1) + rightTrimmed
                } else {
                    "$leftTrimmed $rightTrimmed"
                }
                joinedAny = true
                idx++
            }
            out.add(current)
            idx++
        }

        return out.joinToString("\n") to joinedAny
    }

    private fun shouldJoinLines(first: String, next: String): Boolean {
        val fTrim = first.trim()
        val nTrim = next.trim()
        if (fTrim.isEmpty() || nTrim.isEmpty()) return false

        // Preserve display math fences, embedded pictures, and table rows
        if (fTrim.contains('\t') || nTrim.contains('\t')) return false
        if (fTrim.startsWith("|") || nTrim.startsWith("|")) return false
        if (fTrim.startsWith("$$") || fTrim.endsWith("$$") || nTrim.startsWith("$$")) return false
        if (PICTURE_TOKEN_REGEX.containsMatchIn(fTrim) || PICTURE_TOKEN_REGEX.containsMatchIn(nTrim)) return false

        // Do not join if first line is itself a heading
        if (isHeadingLine(fTrim)) return false

        // Rule: First line does NOT end in . ? : ; or )
        val lastChar = fTrim.last()
        if (lastChar == '.' || lastChar == '?' || lastChar == ':' || lastChar == ';' || lastChar == ')') {
            return false
        }

        // Rule: Next line does NOT start with a part number, heading, bullet, or capital heading
        if (ExamQuestionParser.isPartStartLine(nTrim)) return false
        if (LIST_NUMBER_START_REGEX.matches(nTrim) && !nTrim.matches(Regex("""^\d+\.\d+\s+(?:kg|mg|g|cm|mm|km|ms|min|mol|kJ|kW|kPa|m|s|N|J|W|V|A|L|K|M|%)\b.*"""))) {
            return false
        }
        if (BULLET_START_REGEX.matches(nTrim)) return false
        if (QUESTION_OR_SECTION_REGEX.matches(nTrim)) return false
        if (isHeadingLine(nTrim)) return false

        return true
    }

    fun isHeadingLine(trimmedLine: String): Boolean {
        if (ExamQuestionParser.isMainQuestionHeadingLine(trimmedLine)) return true
        if (QUESTION_OR_SECTION_REGEX.matches(trimmedLine)) return true
        val hasLetters = trimmedLine.any { it.isLetter() }
        val hasLowercase = trimmedLine.any { it.isLowerCase() }
        if (hasLetters && !hasLowercase && CAPITAL_HEADING_REGEX.matches(trimmedLine)) {
            return true
        }
        return false
    }

    fun normalizeForDuplicateCheck(text: String): String {
        return cleanPastedText(text)
            .replace(Regex("""\s+"""), " ")
            .trim()
            .lowercase()
    }

    fun hasUnsafeLatexCommand(latex: String): Boolean {
        return UNSAFE_LATEX_COMMAND_REGEX.containsMatchIn(latex)
    }

    fun stripUnsafeLatexCommands(latex: String): String {
        return UNSAFE_LATEX_COMMAND_REGEX.replace(latex) { "\\text{[blocked]}" }
    }

    /**
     * Performs a fast structural Kotlin pre-check across lines for unbalanced braces in math
     * and blocked LaTeX commands so users receive instant line-numbered feedback even before
     * or alongside WebView KaTeX validation.
     */
    fun precheckStructuralErrors(
        rawText: String,
        autoDetectMath: Boolean,
        showAsPlainText: Boolean
    ): List<TextPreviewError> {
        if (rawText.isBlank()) return emptyList()
        val errors = mutableListOf<TextPreviewError>()
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')

        lines.forEachIndexed { zeroIdx, line ->
            val lineNum = zeroIdx + 1
            if (showAsPlainText) {
                if (line.contains('\uFFFD')) {
                    errors.add(
                        TextPreviewError(
                            line = lineNum,
                            message = "Symbol not supported in line $lineNum",
                            snippet = "\uFFFD",
                            kind = TextPreviewError.Kind.SYMBOL
                        )
                    )
                }
                return@forEachIndexed
            }

            if (UNSAFE_LATEX_COMMAND_REGEX.containsMatchIn(line)) {
                errors.add(
                    TextPreviewError(
                        line = lineNum,
                        message = "Command not allowed in line $lineNum",
                        snippet = UNSAFE_LATEX_COMMAND_REGEX.find(line)?.value.orEmpty(),
                        kind = TextPreviewError.Kind.LATEX
                    )
                )
            }

            // Check brace balance within explicit $...$ segments or unquoted math triggers
            val trimmed = line.trim()
            val hasExplicitOrAutoMath = line.contains('$') ||
                (autoDetectMath && (trimmed.contains('\\') || trimmed.contains('^') || trimmed.contains('_')))
            if (hasExplicitOrAutoMath) {
                val braceIssue = findUnbalancedBraceInLine(line)
                if (braceIssue != null) {
                    errors.add(
                        TextPreviewError(
                            line = lineNum,
                            message = "Check the brackets in line $lineNum",
                            snippet = braceIssue,
                            kind = TextPreviewError.Kind.LATEX
                        )
                    )
                }
            }
        }
        return errors
    }

    private fun findUnbalancedBraceInLine(line: String): String? {
        var depth = 0
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length && (line[i + 1] == '{' || line[i + 1] == '}')) {
                i += 2
                continue
            }
            if (ch == '{') depth++
            else if (ch == '}') {
                depth--
                if (depth < 0) return line.trim().take(48)
            }
            i++
        }
        return if (depth != 0) line.trim().take(48) else null
    }
}

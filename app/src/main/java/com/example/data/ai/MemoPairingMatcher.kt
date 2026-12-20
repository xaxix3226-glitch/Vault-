package com.example.data.ai

/**
 * Auto-suggests question-paper and memorandum pairings based on filenames
 * ("memo", "mg", "marking guideline", "answers", and shared name tokens).
 * Suggestions always require user confirmation or manual override.
 */
object MemoPairingMatcher {

    private val memoPhraseRegex = Regex("""\b(marking\s*guidelines?|memorandum|memo|answers?|ans|mg)\b""", RegexOption.IGNORE_CASE)
    private val qpPhraseRegex = Regex("""\b(question\s*paper|qp)\b""", RegexOption.IGNORE_CASE)
    private val separatorRegex = Regex("""[_\-\s.\(\)\[\]]+""")

    fun isLikelyMemoFileName(fileName: String): Boolean {
        val base = stripExtension(fileName).replace('_', ' ').replace('-', ' ')
        return memoPhraseRegex.containsMatchIn(base)
    }

    fun <T> suggestBestMemo(
        paperFileName: String,
        candidates: List<T>,
        candidateName: (T) -> String,
        alreadyAssignedIndices: Set<Int> = emptySet()
    ): Int? {
        if (candidates.isEmpty()) return null
        val paperTokens = extractCoreTokens(paperFileName)
        if (paperTokens.isEmpty()) return null

        var bestIdx: Int? = null
        var bestScore = 0

        candidates.forEachIndexed { idx, candidate ->
            if (idx in alreadyAssignedIndices) return@forEachIndexed
            val name = candidateName(candidate)
            val score = scoreMatch(paperFileName, paperTokens, name)
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }

        return if (bestScore >= 2) bestIdx else null
    }

    private fun scoreMatch(
        paperFileName: String,
        paperTokens: Set<String>,
        candidateName: String
    ): Int {
        val candTokens = extractCoreTokens(candidateName)
        if (candTokens.isEmpty()) return 0

        val shared = paperTokens.intersect(candTokens)
        if (shared.isEmpty()) return 0

        var score = shared.size * 2

        // Exact normalized stem match (after removing QP vs Memo tags) is a strong signal
        val paperStem = normalizeStem(paperFileName)
        val candStem = normalizeStem(candidateName)
        if (paperStem.isNotEmpty() && paperStem == candStem) {
            score += 6
        }

        if (isLikelyMemoFileName(candidateName)) {
            score += 2
        }

        // Penalize mismatch on explicit paper numbers like p1 vs p2 or paper1 vs paper2
        val paperNum = extractPaperNumber(paperFileName)
        val candNum = extractPaperNumber(candidateName)
        if (paperNum != null && candNum != null && paperNum != candNum) {
            score -= 8
        }

        // Penalize mismatch on 4-digit years
        val paperYear = extractYear(paperFileName)
        val candYear = extractYear(candidateName)
        if (paperYear != null && candYear != null && paperYear != candYear) {
            score -= 8
        }

        return score
    }

    private fun extractCoreTokens(fileName: String): Set<String> {
        val stem = normalizeStem(fileName)
        return stem.split(separatorRegex)
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 || it.all { c -> c.isDigit() } }
            .toSet()
    }

    private fun normalizeStem(fileName: String): String {
        val noExt = stripExtension(fileName).replace('_', ' ').replace('-', ' ')
        val noMemo = memoPhraseRegex.replace(noExt, " ")
        val noQp = qpPhraseRegex.replace(noMemo, " ")
        return noQp.trim().replace(Regex("""\s+"""), " ").lowercase()
    }

    private fun stripExtension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    private fun extractPaperNumber(fileName: String): String? {
        val match = Regex("""\b(?:paper|p)\s*([1-4])\b""", RegexOption.IGNORE_CASE).find(fileName.replace('_', ' '))
        return match?.groupValues?.getOrNull(1)
    }

    fun extractYear(fileName: String): String? {
        val match = Regex("""\b(19\d{2}|20\d{2})\b""").find(fileName)
        return match?.groupValues?.getOrNull(1)
    }

    fun cleanPaperTitle(displayName: String): String {
        return displayName
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}

package com.example.data.ai

data class AiPageValidationResult(
    val needsCheck: Boolean,
    val checkMessage: String?
)

/**
 * Validates Gemini-returned page ranges strictly against the stored physical file page counts.
 * Rejects/flags any out-of-bounds page, inverted range (from > to), or range exceeding 8 pages.
 */
object AiImportValidator {

    const val MAX_RANGE_PAGES = 8

    fun validateRanges(
        qFromPage: Int,
        qToPage: Int,
        questionPageCount: Int,
        memoFromPage: Int?,
        memoToPage: Int?,
        hasMemo: Boolean,
        memoPageCount: Int
    ): AiPageValidationResult {
        val issues = mutableListOf<String>()

        if (questionPageCount <= 0) {
            issues.add("Question file has 0 readable pages.")
        } else {
            if (qFromPage < 1 || qToPage < 1 || qFromPage > questionPageCount || qToPage > questionPageCount) {
                issues.add("Question pages $qFromPage-$qToPage are outside pages 1-$questionPageCount.")
            } else if (qFromPage > qToPage) {
                issues.add("Question start page ($qFromPage) is greater than end page ($qToPage).")
            } else if ((qToPage - qFromPage + 1) > MAX_RANGE_PAGES) {
                issues.add("Question range ($qFromPage-$qToPage) is longer than $MAX_RANGE_PAGES pages.")
            }
        }

        if (memoFromPage != null || memoToPage != null) {
            if (!hasMemo || memoPageCount <= 0) {
                issues.add("Memo pages were returned, but no memo file is attached.")
            } else if (memoFromPage == null || memoToPage == null) {
                issues.add("Incomplete memo page range.")
            } else if (memoFromPage < 1 || memoToPage < 1 || memoFromPage > memoPageCount || memoToPage > memoPageCount) {
                issues.add("Memo pages $memoFromPage-$memoToPage are outside pages 1-$memoPageCount.")
            } else if (memoFromPage > memoToPage) {
                issues.add("Memo start page ($memoFromPage) is greater than end page ($memoToPage).")
            } else if ((memoToPage - memoFromPage + 1) > MAX_RANGE_PAGES) {
                issues.add("Memo range ($memoFromPage-$memoToPage) is longer than $MAX_RANGE_PAGES pages.")
            }
        }

        return if (issues.isEmpty()) {
            AiPageValidationResult(needsCheck = false, checkMessage = null)
        } else {
            AiPageValidationResult(
                needsCheck = true,
                checkMessage = "Check pages: ${issues.joinToString(" ")}"
            )
        }
    }
}

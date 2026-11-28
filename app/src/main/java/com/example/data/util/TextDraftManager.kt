package com.example.data.util

import android.content.Context
import org.json.JSONObject

data class SavedTextDraft(
    val questionText: String = "",
    val answerText: String = "",
    val autoDetectMath: Boolean = true,
    val joinBrokenLines: Boolean = true,
    val showAsPlainText: Boolean = false,
    val headerRowEnabled: Boolean = false,
    val label: String = "",
    val marks: Int? = null,
    val paperYear: Int? = null,
    val paperType: String? = null
)

/**
 * Offline persistent draft store so typed/pasted question and paper drafts survive
 * screen rotation, process death, and app restarts until explicitly saved or cleared.
 */
object TextDraftManager {
    private const val PREFS_NAME = "studyvault_text_drafts"

    fun keyForNewQuestion(topicId: Long): String = "q_new_$topicId"
    fun keyForEditQuestion(questionId: Long): String = "q_edit_$questionId"
    fun keyForAddAnswer(questionId: Long): String = "q_add_ans_$questionId"
    fun keyForPaperSlot(subjectId: Long, isMemo: Boolean): String =
        if (isMemo) "paper_memo_$subjectId" else "paper_q_$subjectId"

    fun loadDraft(context: Context, key: String): SavedTextDraft? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            SavedTextDraft(
                questionText = obj.optString("questionText", ""),
                answerText = obj.optString("answerText", ""),
                autoDetectMath = obj.optBoolean("autoDetectMath", true),
                joinBrokenLines = obj.optBoolean("joinBrokenLines", true),
                showAsPlainText = obj.optBoolean("showAsPlainText", false),
                headerRowEnabled = obj.optBoolean("headerRowEnabled", false),
                label = obj.optString("label", ""),
                marks = if (obj.has("marks")) obj.getInt("marks") else null,
                paperYear = if (obj.has("paperYear")) obj.getInt("paperYear") else null,
                paperType = if (obj.has("paperType")) obj.optString("paperType").ifBlank { null } else null
            )
        }.getOrNull()
    }

    fun saveDraft(context: Context, key: String, draft: SavedTextDraft) {
        if (draft.questionText.isBlank() && draft.answerText.isBlank()) {
            clearDraft(context, key)
            return
        }
        val obj = JSONObject().apply {
            put("questionText", draft.questionText)
            put("answerText", draft.answerText)
            put("autoDetectMath", draft.autoDetectMath)
            put("joinBrokenLines", draft.joinBrokenLines)
            put("showAsPlainText", draft.showAsPlainText)
            put("headerRowEnabled", draft.headerRowEnabled)
            put("label", draft.label)
            if (draft.marks != null) put("marks", draft.marks)
            if (draft.paperYear != null) put("paperYear", draft.paperYear)
            if (!draft.paperType.isNullOrBlank()) put("paperType", draft.paperType)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, obj.toString())
            .apply()
    }

    fun clearDraft(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(key)
            .apply()
    }
}

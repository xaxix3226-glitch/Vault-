package com.example.data.util

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Persisted state for an in-progress Question Paper / Memo import session.
 * Source files are copied into `filesDir/import_sessions/{sessionId}/` so Android cache pruning,
 * calls, or app kills never wipe selected documents before the user finishes or discards.
 * Unfinished sessions expire automatically after 14 days.
 */
data class SavedImportSession(
    val sessionId: String = UUID.randomUUID().toString(),
    val subjectId: Long = 0L,
    val topicId: Long = 0L,
    val hasConfirmedDestination: Boolean = false,
    val paperPaths: List<String> = emptyList(),
    val paperIsPdf: Boolean = false,
    val memoPaths: List<String> = emptyList(),
    val memoIsPdf: Boolean = false,
    val questionFragments: List<CropFragment> = emptyList(),
    val answerFragments: List<CropFragment> = emptyList(),
    val labelInput: String = "",
    val selectedMarks: Int? = null,
    val selectedPaperYear: Int? = null,
    val selectedPaperType: String? = null,
    val qTrimTop: Float = 0f,
    val qTrimBottom: Float = 1f,
    val aTrimTop: Float = 0f,
    val aTrimBottom: Float = 1f,
    val activeTab: Int = 0, // 0 = Paper, 1 = Memo
    val inReviewStep: Boolean = false,
    val replaceQuestionId: Long? = null,
    val isReplacingAnswer: Boolean = false,
    val savedCountInSession: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun hasAnyLoadedDocument(): Boolean = paperPaths.isNotEmpty() || memoPaths.isNotEmpty()
}

object ImportSessionManager {
    private const val PREFS_NAME = "studyvault_prefs"
    private const val KEY_ACTIVE_SESSION_JSON = "active_import_session_json"
    private const val SESSIONS_DIR_NAME = "import_sessions"
    const val SESSION_EXPIRY_DAYS = 14L
    const val SESSION_EXPIRY_MS = SESSION_EXPIRY_DAYS * 24L * 60L * 60L * 1000L

    fun getSessionsRootDir(context: Context): File {
        return File(context.filesDir, SESSIONS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getSessionDir(context: Context, sessionId: String): File {
        val safeId = sessionId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
        return File(getSessionsRootDir(context), safeId).apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Ensures all [sourcePaths] are durably copied into `filesDir/import_sessions/{sessionId}/`
     * so cache clears cannot remove them while the session is paused.
     */
    fun copyFilesIntoSession(
        context: Context,
        sessionId: String,
        sourcePaths: List<String>,
        rolePrefix: String
    ): List<String> {
        if (sourcePaths.isEmpty()) return emptyList()
        val sessionDir = getSessionDir(context, sessionId)
        val durablePaths = mutableListOf<String>()
        sourcePaths.forEachIndexed { idx, path ->
            val src = File(path)
            if (src.exists() && src.isFile && src.length() > 0L) {
                if (src.parentFile?.absolutePath == sessionDir.absolutePath) {
                    durablePaths.add(src.absolutePath)
                } else {
                    val ext = src.extension.ifBlank { "bin" }
                    val dest = File(sessionDir, "${rolePrefix}_${idx}_${src.name.takeLast(40).ifBlank { "doc.$ext" }}")
                    runCatching {
                        FileInputStream(src).use { input ->
                            FileOutputStream(dest).use { out ->
                                input.copyTo(out)
                                out.fd.sync()
                            }
                        }
                        if (dest.exists() && dest.length() > 0L) {
                            durablePaths.add(dest.absolutePath)
                        }
                    }
                }
            }
        }
        return durablePaths
    }

    fun saveSession(context: Context, session: SavedImportSession) {
        if (!session.hasAnyLoadedDocument()) return
        val sessionId = session.sessionId
        val durablePaperPaths = copyFilesIntoSession(context, sessionId, session.paperPaths, "paper")
        val durableMemoPaths = copyFilesIntoSession(context, sessionId, session.memoPaths, "memo")
        if (durablePaperPaths.isEmpty() && durableMemoPaths.isEmpty()) return

        val persisted = session.copy(
            paperPaths = durablePaperPaths,
            memoPaths = durableMemoPaths,
            updatedAt = session.updatedAt
        )
        val json = toJson(persisted).toString()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE_SESSION_JSON, json)
            .apply()
    }

    fun getActiveSession(context: Context, nowMs: Long = System.currentTimeMillis()): SavedImportSession? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_SESSION_JSON, null)
            ?: return null

        val parsed = runCatching { fromJson(JSONObject(raw)) }.getOrNull() ?: run {
            clearActiveSessionPref(context)
            return null
        }

        if (nowMs - parsed.updatedAt >= SESSION_EXPIRY_MS) {
            discardSession(context, parsed.sessionId)
            return null
        }

        val validPaper = parsed.paperPaths.filter { File(it).let { f -> f.exists() && f.length() > 0L } }
        val validMemo = parsed.memoPaths.filter { File(it).let { f -> f.exists() && f.length() > 0L } }
        if (validPaper.isEmpty() && validMemo.isEmpty()) {
            discardSession(context, parsed.sessionId)
            return null
        }

        return parsed.copy(
            paperPaths = validPaper,
            memoPaths = validMemo
        )
    }

    fun discardSession(context: Context, sessionId: String? = null) {
        val currentId = sessionId ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_SESSION_JSON, null)
            ?.let { raw -> runCatching { JSONObject(raw).optString("sessionId") }.getOrNull() }

        clearActiveSessionPref(context)

        val root = getSessionsRootDir(context)
        if (!currentId.isNullOrBlank()) {
            deleteRecursively(getSessionDir(context, currentId))
        }
        // Also prune any orphaned session directories no longer referenced
        root.listFiles()?.forEach { dir ->
            if (dir.isDirectory && dir.name != currentId) {
                deleteRecursively(dir)
            }
        }
    }

    fun pruneExpiredSessions(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        var pruned = 0
        val active = getActiveSession(context, nowMs)
        val activeId = active?.sessionId
        val root = getSessionsRootDir(context)
        root.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val ageMs = nowMs - child.lastModified()
                val shouldDelete = child.name != activeId && ageMs >= SESSION_EXPIRY_MS
                if (shouldDelete) {
                    deleteRecursively(child)
                    pruned++
                }
            }
        }
        return pruned
    }

    private fun clearActiveSessionPref(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ACTIVE_SESSION_JSON)
            .apply()
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        runCatching { file.delete() }
    }

    private fun toJson(session: SavedImportSession): JSONObject {
        return JSONObject().apply {
            put("sessionId", session.sessionId)
            put("subjectId", session.subjectId)
            put("topicId", session.topicId)
            put("hasConfirmedDestination", session.hasConfirmedDestination)
            put("paperPaths", JSONArray(session.paperPaths))
            put("paperIsPdf", session.paperIsPdf)
            put("memoPaths", JSONArray(session.memoPaths))
            put("memoIsPdf", session.memoIsPdf)
            put("questionFragments", fragmentsToJsonArray(session.questionFragments))
            put("answerFragments", fragmentsToJsonArray(session.answerFragments))
            put("labelInput", session.labelInput)
            if (session.selectedMarks != null) {
                put("selectedMarks", session.selectedMarks)
            } else {
                put("selectedMarks", JSONObject.NULL)
            }
            if (session.selectedPaperYear != null) {
                put("selectedPaperYear", session.selectedPaperYear)
            } else {
                put("selectedPaperYear", JSONObject.NULL)
            }
            if (!session.selectedPaperType.isNullOrBlank()) {
                put("selectedPaperType", session.selectedPaperType)
            } else {
                put("selectedPaperType", JSONObject.NULL)
            }
            put("qTrimTop", session.qTrimTop.toDouble())
            put("qTrimBottom", session.qTrimBottom.toDouble())
            put("aTrimTop", session.aTrimTop.toDouble())
            put("aTrimBottom", session.aTrimBottom.toDouble())
            put("activeTab", session.activeTab)
            put("inReviewStep", session.inReviewStep)
            if (session.replaceQuestionId != null) {
                put("replaceQuestionId", session.replaceQuestionId)
            } else {
                put("replaceQuestionId", JSONObject.NULL)
            }
            put("isReplacingAnswer", session.isReplacingAnswer)
            put("savedCountInSession", session.savedCountInSession)
            put("updatedAt", session.updatedAt)
        }
    }

    private fun fromJson(obj: JSONObject): SavedImportSession {
        return SavedImportSession(
            sessionId = obj.optString("sessionId").ifBlank { UUID.randomUUID().toString() },
            subjectId = obj.optLong("subjectId", 0L),
            topicId = obj.optLong("topicId", 0L),
            hasConfirmedDestination = obj.optBoolean("hasConfirmedDestination", false),
            paperPaths = jsonArrayToStringList(obj.optJSONArray("paperPaths")),
            paperIsPdf = obj.optBoolean("paperIsPdf", false),
            memoPaths = jsonArrayToStringList(obj.optJSONArray("memoPaths")),
            memoIsPdf = obj.optBoolean("memoIsPdf", false),
            questionFragments = jsonArrayToFragments(obj.optJSONArray("questionFragments")),
            answerFragments = jsonArrayToFragments(obj.optJSONArray("answerFragments")),
            labelInput = obj.optString("labelInput", ""),
            selectedMarks = if (obj.has("selectedMarks") && !obj.isNull("selectedMarks")) {
                obj.optInt("selectedMarks")
            } else null,
            selectedPaperYear = if (obj.has("selectedPaperYear") && !obj.isNull("selectedPaperYear")) {
                obj.optInt("selectedPaperYear")
            } else null,
            selectedPaperType = if (obj.has("selectedPaperType") && !obj.isNull("selectedPaperType")) {
                obj.optString("selectedPaperType").ifBlank { null }
            } else null,
            qTrimTop = obj.optDouble("qTrimTop", 0.0).toFloat(),
            qTrimBottom = obj.optDouble("qTrimBottom", 1.0).toFloat(),
            aTrimTop = obj.optDouble("aTrimTop", 0.0).toFloat(),
            aTrimBottom = obj.optDouble("aTrimBottom", 1.0).toFloat(),
            activeTab = obj.optInt("activeTab", 0),
            inReviewStep = obj.optBoolean("inReviewStep", false),
            replaceQuestionId = if (obj.has("replaceQuestionId") && !obj.isNull("replaceQuestionId")) {
                obj.optLong("replaceQuestionId")
            } else null,
            isReplacingAnswer = obj.optBoolean("isReplacingAnswer", false),
            savedCountInSession = obj.optInt("savedCountInSession", 0),
            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
        )
    }

    private fun fragmentsToJsonArray(fragments: List<CropFragment>): JSONArray {
        val arr = JSONArray()
        fragments.forEach { frag ->
            arr.put(
                JSONObject().apply {
                    put("id", frag.id)
                    put("pageIndex", frag.pageIndex)
                    put("left", frag.left.toDouble())
                    put("top", frag.top.toDouble())
                    put("right", frag.right.toDouble())
                    put("bottom", frag.bottom.toDouble())
                }
            )
        }
        return arr
    }

    private fun jsonArrayToFragments(arr: JSONArray?): List<CropFragment> {
        if (arr == null) return emptyList()
        val list = ArrayList<CropFragment>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            list.add(
                CropFragment(
                    id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                    pageIndex = item.optInt("pageIndex", 0),
                    left = item.optDouble("left", 0.0).toFloat(),
                    top = item.optDouble("top", 0.0).toFloat(),
                    right = item.optDouble("right", 1.0).toFloat(),
                    bottom = item.optDouble("bottom", 1.0).toFloat()
                )
            )
        }
        return list
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) list.add(s)
        }
        return list
    }
}

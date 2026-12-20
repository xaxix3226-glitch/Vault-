package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONArray

@Entity(
    tableName = "ai_import_papers",
    foreignKeys = [
        ForeignKey(
            entity = AiImportJobEntity::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("jobId")
    ]
)
data class AiImportPaperEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val jobId: Long,
    val sortOrder: Int = 0,
    val displayName: String,
    val questionPathsJson: String,
    val questionIsPdf: Boolean,
    val questionPageCount: Int,
    val memoPathsJson: String? = null,
    val memoDisplayName: String? = null,
    val memoIsPdf: Boolean = false,
    val memoPageCount: Int = 0,
    val status: String = STATUS_WAITING,
    val errorMessage: String? = null,
    val notes: String? = null,
    val retryCount: Int = 0,
    val foundCount: Int = 0,
    val outlineSummary: String? = null,
    val readEngineLabel: String? = null,
    val secondsPerPage: Double? = null,
    val saveAsFullPaper: Boolean = false,
    val saveFolderId: Long? = null,
    val customPaperName: String? = null,
    val fullPaperSaveStatus: String? = null,
    val savedFullPaperId: Long? = null
) {
    fun getQuestionPaths(): List<String> = decodePaths(questionPathsJson)

    fun getMemoPaths(): List<String> = decodePaths(memoPathsJson)

    companion object {
        const val STATUS_WAITING = "WAITING"
        const val STATUS_READING = "READING"
        const val STATUS_ASKING_GEMINI = "ASKING_GEMINI"
        const val STATUS_DONE = "DONE"
        const val STATUS_NOTHING_FOUND = "NOTHING_FOUND"
        const val STATUS_NEEDS_CHECK = "NEEDS_CHECK"
        const val STATUS_FAILED = "FAILED"

        const val SAVE_STATUS_PENDING = "PENDING"
        const val SAVE_STATUS_SAVED = "SAVED"
        const val SAVE_STATUS_ALREADY_IN_PAPERS = "ALREADY_IN_PAPERS"
        const val SAVE_STATUS_FAILED = "FAILED"

        fun encodePaths(paths: List<String>): String {
            val arr = JSONArray()
            paths.forEach { arr.put(it) }
            return arr.toString()
        }

        fun decodePaths(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { idx -> arr.getString(idx) }
            }.getOrDefault(emptyList())
        }
    }
}

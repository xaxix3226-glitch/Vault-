package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ai_import_jobs",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("subjectId"),
        Index("topicId")
    ]
)
data class AiImportJobEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long,
    val topicId: Long,
    val promptText: String,
    val modelId: String,
    val status: String = STATUS_QUEUED,
    val statusMessage: String? = null,
    val totalPapers: Int = 0,
    val completedPapers: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isCancelled: Boolean = false,
    val pauseRequested: Boolean = false,
    val pausedUntilEpochMs: Long? = null,
    val deletedAt: Long? = null,
    val promptRequestsJson: String? = null,
    val fullPaperFolderId: Long? = null,
    val savedFullPapersCount: Int = 0,
    val skippedFullPapersCount: Int = 0
) {
    companion object {
        const val STATUS_QUEUED = "QUEUED"
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_PAUSED_USER = "PAUSED_USER"
        const val STATUS_PAUSED_DAILY = "PAUSED_DAILY"
        const val STATUS_PAUSED_QUOTA = STATUS_PAUSED_DAILY
        const val STATUS_PAUSED_NETWORK = "PAUSED_NETWORK"
        const val STATUS_PAUSED_KEY = "PAUSED_KEY"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val STATUS_FAILED = "FAILED"

        const val MESSAGE_WAITING_IN_LINE = "Waiting in line"
        const val MESSAGE_PAUSED_BY_USER = "Paused by you"
        const val MESSAGE_PAUSED_QUOTA = "Paused, will continue when you resume"
        const val MESSAGE_WAITING_WIFI = "Waiting for Wi-Fi"
        const val MESSAGE_WAITING_INTERNET = "Waiting for internet"
        const val MESSAGE_CHECK_KEY = "Check your Gemini key"

        fun encodePromptRequests(requests: List<String>): String? {
            val cleaned = requests.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleaned.isEmpty()) return null
            val arr = org.json.JSONArray()
            cleaned.forEach { arr.put(it) }
            return arr.toString()
        }

        fun decodePromptRequests(json: String?): List<String> {
            val raw = json?.trim().orEmpty()
            if (raw.isEmpty()) return emptyList()
            return runCatching {
                val arr = org.json.JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i, "").trim()
                        if (item.isNotEmpty()) add(item)
                    }
                }.distinct()
            }.getOrDefault(emptyList())
        }
    }
}

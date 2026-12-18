package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ai_import_results",
    foreignKeys = [
        ForeignKey(
            entity = AiImportJobEntity::class,
            parentColumns = ["id"],
            childColumns = ["jobId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AiImportPaperEntity::class,
            parentColumns = ["id"],
            childColumns = ["paperItemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("jobId"),
        Index("paperItemId"),
        Index("subjectId")
    ]
)
data class AiImportResultEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val jobId: Long,
    val paperItemId: Long,
    val subjectId: Long,
    val topicId: Long,
    val paperName: String,
    val questionLabel: String,
    val topicGuess: String,
    val qFromPage: Int,
    val qToPage: Int,
    val memoFromPage: Int? = null,
    val memoToPage: Int? = null,
    val confidence: String,
    val reason: String,
    val needsCheck: Boolean = false,
    val checkMessage: String? = null,
    val status: String = STATUS_PENDING,
    val trimTop: Float = 0f,
    val trimBottom: Float = 1f,
    val memoTrimTop: Float = 0f,
    val memoTrimBottom: Float = 1f,
    val savedQuestionId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val qStartLine: String = "",
    val qStartYPercent: Double = 0.0,
    val qNextLine: String? = null,
    val qEndYPercent: Double = 100.0,
    val qStartYFraction: Float = 0f,
    val qEndYFraction: Float = 1f,
    val memoStartLine: String? = null,
    val memoStartYPercent: Double? = null,
    val memoNextLine: String? = null,
    val memoEndYPercent: Double? = null,
    val memoStartYFraction: Float = 0f,
    val memoEndYFraction: Float = 1f,
    val hasPageError: Boolean = false,
    val isCutUncertain: Boolean = false,
    val qCutPreviewPath: String? = null,
    val memoCutPreviewPath: String? = null,
    val qStartLineId: String? = null,
    val qNextLineId: String? = null,
    val memoStartLineId: String? = null,
    val memoNextLineId: String? = null,
    val isWholePages: Boolean = false,
    val numberingNotice: String? = null,
    val outlineNotice: String? = null,
    val referenceNotice: String? = null,
    val suggestedRefPage: Int? = null,
    val extraQuestionPagesCsv: String? = null,
    val ocrTag: String? = null,
    val requestText: String? = null
) {
    fun getExtraQuestionPages(): List<Int> {
        val raw = extraQuestionPagesCsv ?: return emptyList()
        return raw.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()
    }

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_ACCEPTED = "ACCEPTED"
        const val STATUS_DISMISSED = "DISMISSED"

        const val CONFIDENCE_HIGH = "high"
        const val CONFIDENCE_MEDIUM = "medium"
        const val CONFIDENCE_LOW = "low"
    }
}

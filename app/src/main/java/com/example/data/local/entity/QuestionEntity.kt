package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Question belongs to a Topic.
 * Contains local internal storage paths for the question and answer images,
 * favourite bookmark status, and an optional user label (e.g. "Q2.1 June 2023").
 */
@Entity(
    tableName = "questions",
    foreignKeys = [
        ForeignKey(
            entity = TopicEntity::class,
            parentColumns = ["id"],
            childColumns = ["topicId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["topicId"])]
)
data class QuestionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long = 0,
    val topicId: Long,
    val questionImagePath: String? = null,
    val answerImagePath: String? = null,
    val isFavourite: Boolean = false,
    val label: String? = null,
    val marks: Int? = null,
    val timeTakenSeconds: Int? = null,
    val lastAttemptAt: Long? = null,
    val questionHash: String? = null,
    val deletedAt: Long? = null,
    val isRevisit: Boolean = false,
    val practisedAt: Long? = null,
    val paperYear: Int? = null,
    val paperType: String? = null,
    val sortIndex: Int = 0,
    val sourceText: String? = null,
    val answerSourceText: String? = null,
    val rendererVersion: Int = CURRENT_TEXT_RENDERER_VERSION,
    val isDone: Boolean = false
) {
    fun formattedPaperTag(): String? = formatPaperTag(paperYear, paperType)

    fun isTextQuestion(): Boolean = !sourceText.isNullOrBlank() || !answerSourceText.isNullOrBlank()

    companion object {
        const val CURRENT_TEXT_RENDERER_VERSION = 1
        val PAPER_TYPE_OPTIONS = listOf("1", "2", "3", "Other")

        fun formatPaperTypeShort(paperType: String?): String? {
            val clean = paperType?.trim()?.ifBlank { null } ?: return null
            return when (clean) {
                "1", "2", "3" -> "P$clean"
                "Other" -> "Other"
                else -> clean
            }
        }

        fun formatPaperTag(paperYear: Int?, paperType: String?): String? {
            val yearPart = paperYear?.takeIf { it in 1980..2100 }?.toString()
            val paperPart = formatPaperTypeShort(paperType)
            return when {
                yearPart != null && paperPart != null -> "$yearPart - $paperPart"
                yearPart != null -> yearPart
                paperPart != null -> paperPart
                else -> null
            }
        }
    }
}

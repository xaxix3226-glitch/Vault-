package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "papers",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PaperFolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["folderId"])
    ]
)
data class PaperEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long,
    val folderId: Long = 0,
    val name: String,
    val paperYear: Int? = null,
    val paperType: String? = null,
    val totalMarks: Int = 150,
    val paperPdfPath: String,
    val memoPdfPath: String? = null,
    val coverPath: String? = null,
    val pageCount: Int,
    val memoPageCount: Int = 0,
    val paperSizeBytes: Long,
    val memoSizeBytes: Long = 0L,
    val sha256Hash: String = "",
    val lastTimeTakenSeconds: Int? = null,
    val lastAttemptAt: Long? = null,
    val lastPage: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    fun hasMemo(): Boolean = !memoPdfPath.isNullOrBlank()

    fun formattedTag(): String? = QuestionEntity.formatPaperTag(paperYear, paperType)

    fun formattedPaperSubtitle(): String {
        val parts = buildList {
            if (paperYear != null) add(paperYear.toString())
            paperType?.takeIf { it.isNotBlank() }?.let { pt ->
                add(if (pt in listOf("1", "2", "3")) "Paper $pt" else pt)
            }
            add("$pageCount ${if (pageCount == 1) "page" else "pages"}")
            if (totalMarks > 0) add("$totalMarks marks")
        }
        return parts.joinToString(" · ")
    }
}

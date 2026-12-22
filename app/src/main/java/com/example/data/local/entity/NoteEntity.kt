package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Note contains markdown or plain-text study notes for a specific Subject.
 */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["subjectId"])]
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long,
    val title: String,
    val body: String,
    val attachmentsJson: String = "[]",
    val blocksJson: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    fun getAttachments(): List<NoteAttachment> = NoteAttachment.listFromJsonString(attachmentsJson)

    fun getBlocks(): List<NoteBlock> = NoteBlockCodec.fromJsonString(blocksJson, body)

    fun getPictureRelativePaths(): List<String> = NoteBlockCodec.extractPictureRelativePaths(blocksJson)
}

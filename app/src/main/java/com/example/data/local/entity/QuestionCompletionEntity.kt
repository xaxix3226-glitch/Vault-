package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Records each time a user manually marks a topic question as Done.
 * Older marks naturally stop counting once outside the user's chosen "Done marker lasts" window,
 * without ever deleting historical completion rows.
 */
@Entity(
    tableName = "question_completions",
    foreignKeys = [
        ForeignKey(
            entity = QuestionEntity::class,
            parentColumns = ["id"],
            childColumns = ["questionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["questionId"])]
)
data class QuestionCompletionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val questionId: Long,
    val completedAt: Long = System.currentTimeMillis()
)

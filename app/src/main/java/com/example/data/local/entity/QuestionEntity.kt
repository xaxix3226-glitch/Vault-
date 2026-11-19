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
    val marks: Int? = null
)

package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Topic belongs to a Subject (e.g., Calculus, Thermodynamics) and carries its own colour badge.
 */
@Entity(
    tableName = "topics",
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
data class TopicEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val subjectId: Long,
    val name: String,
    val color: Long = 0xFF0F766E,
    val deletedAt: Long? = null,
    val sortOrder: Int = 0,
    val lastQuestionId: Long? = null,
    val lastOpenedAt: Long? = null
)

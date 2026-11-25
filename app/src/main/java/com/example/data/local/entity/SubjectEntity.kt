package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Subject represents a top-level area of study (e.g., Mathematics, Physics, Chemistry).
 */
@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val color: Long,
    val createdAt: Long = System.currentTimeMillis(),
    val lastPractisedAt: Long? = null,
    val deletedAt: Long? = null,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false
)

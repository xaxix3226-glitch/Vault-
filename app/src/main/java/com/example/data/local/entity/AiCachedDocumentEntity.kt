package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ai_cached_documents")
data class AiCachedDocumentEntity(
    @PrimaryKey
    val contentHash: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val usedOcr: Boolean,
    val pagesJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

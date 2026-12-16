package com.example.data.local.entity

import androidx.room.Entity

@Entity(
    tableName = "ai_cached_gemini_requests",
    primaryKeys = ["paperHash", "requestText"]
)
data class AiCachedGeminiRequestEntity(
    val paperHash: String,
    val requestText: String,
    val labelsJson: String,
    val notes: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

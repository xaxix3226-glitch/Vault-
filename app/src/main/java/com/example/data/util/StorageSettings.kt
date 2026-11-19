package com.example.data.util

import android.content.Context

enum class CompressionQuality(
    val label: String,
    val webpQuality: Int,
    val description: String
) {
    HIGH("High", 90, "Sharpest detail (90% lossy WebP)"),
    BALANCED("Balanced", 85, "Crisp text with small storage footprint (85% lossy WebP)"),
    SMALL("Small", 65, "Smallest footprint for large vaults (65% lossy WebP)")
}

object StorageSettings {
    private const val PREFS_NAME = "studyvault_prefs"
    private const val KEY_QUALITY = "image_compression_quality"
    const val TARGET_MAX_WIDTH_PX = 1400

    fun getQuality(context: Context): CompressionQuality {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_QUALITY, CompressionQuality.BALANCED.name)
        return runCatching { CompressionQuality.valueOf(raw ?: CompressionQuality.BALANCED.name) }
            .getOrDefault(CompressionQuality.BALANCED)
    }

    fun setQuality(context: Context, quality: CompressionQuality) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUALITY, quality.name)
            .apply()
    }
}

package com.example.data.util

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap

data class LowMemoryProfile(
    val isLowRamDevice: Boolean,
    val memoryClassMb: Int,
    val lowRamMode: Boolean,
    val maxTileDimension: Int,
    val preferredBitmapConfig: Bitmap.Config,
    val pdfCacheSizeBytes: Int,
    val enablePreloading: Boolean,
    val coilMemoryCachePercent: Double
)

object DeviceCapabilityUtils {

    private const val LOW_RAM_MEMORY_CLASS_THRESHOLD_MB = 128

    fun computeProfile(
        isLowRamFlag: Boolean,
        memoryClassMb: Int
    ): LowMemoryProfile {
        val safeMemMb = memoryClassMb.coerceAtLeast(16)
        val lowRam = isLowRamFlag || safeMemMb <= LOW_RAM_MEMORY_CLASS_THRESHOLD_MB
        return if (lowRam) {
            LowMemoryProfile(
                isLowRamDevice = isLowRamFlag,
                memoryClassMb = safeMemMb,
                lowRamMode = true,
                maxTileDimension = 1024,
                preferredBitmapConfig = Bitmap.Config.RGB_565,
                pdfCacheSizeBytes = 6 * 1024 * 1024,
                enablePreloading = false,
                coilMemoryCachePercent = 0.12
            )
        } else {
            LowMemoryProfile(
                isLowRamDevice = false,
                memoryClassMb = safeMemMb,
                lowRamMode = false,
                maxTileDimension = 2048,
                preferredBitmapConfig = Bitmap.Config.ARGB_8888,
                pdfCacheSizeBytes = 24 * 1024 * 1024,
                enablePreloading = true,
                coilMemoryCachePercent = 0.25
            )
        }
    }

    fun getProfile(context: Context): LowMemoryProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRamFlag = am?.isLowRamDevice ?: false
        val memoryClass = am?.memoryClass ?: 256
        return computeProfile(isLowRamFlag = isLowRamFlag, memoryClassMb = memoryClass)
    }
}

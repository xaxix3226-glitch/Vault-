package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.example.data.util.CrashRecoveryManager
import com.example.data.util.DeviceCapabilityUtils

class StudyVaultApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CrashRecoveryManager.installGlobalHandler(this)
    }

    override fun newImageLoader(): ImageLoader {
        val profile = DeviceCapabilityUtils.getProfile(this)
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(profile.coilMemoryCachePercent)
                    .build()
            }
            .allowRgb565(true)
            .crossfade(!profile.lowRamMode)
            .build()
    }
}

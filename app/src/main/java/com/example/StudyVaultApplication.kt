package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.example.data.ai.AiImportQueueManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.util.CrashRecoveryManager
import com.example.data.util.DeviceCapabilityUtils
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class StudyVaultApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        CrashRecoveryManager.installGlobalHandler(this)
        AiKeyStoreManager.refreshState(this)
        com.example.data.ai.TesseractOcrManager.refreshState(this)
        AiImportQueueManager.ensureEnqueuedIfPending(this)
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

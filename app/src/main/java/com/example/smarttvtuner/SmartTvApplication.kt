package com.example.smarttvtuner

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.annotation.ExperimentalCoilApi
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File

/**
 * Оптимизированный Application под Android TV / Google TV приставки с 1.5–2 ГБ ОЗУ и 5–8 ГБ /data:
 * - Жёсткие лимиты Coil MemoryCache (12% heap) и DiskCache (28 МБ)
 * - RGB_565 для непрозрачных обоев и постеров (экономия 50% RAM/VRAM)
 * - Автоочистка кэша при сигналах нехватки памяти (onTrimMemory)
 */
class SmartTvApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        DiagnosticsReporter.install(this)
        WifiStartupDiagnosticsProbe.install(this)
    }

    override fun newImageLoader(): ImageLoader {
        val tuning = TvPlatformDetector.detect(this).tuning
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(tuning.coilMemoryPercent)
                    .strongReferencesEnabled(true)
                    .weakReferencesEnabled(false)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(tuning.coilDiskCacheMb * 1024L * 1024L)
                    .build()
            }
            .allowHardware(true)
            .allowRgb565(true)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching {
                Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }
}

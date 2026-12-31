package com.example.smarttvtuner

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import java.util.Locale

enum class TvOsKind {
    GOOGLE_TV,
    ANDROID_TV,
    FIRE_TV,
    AOSP_TV
}

enum class DeviceFormFactor {
    SMART_TV_PANEL,
    TV_STICK,
    TV_BOX
}

enum class HardwareTier {
    LOW_RAM,
    MID_RANGE,
    HIGH_END
}

data class DeviceTuningProfile(
    val tier: HardwareTier,
    val tierLabelRu: String,
    val coilMemoryPercent: Double,
    val coilDiskCacheMb: Long,
    val wallpaperWidth: Int,
    val wallpaperHeight: Int,
    val wallpaperCrossfadeMs: Int,
    val posterWidth: Int,
    val posterHeight: Int,
    val posterCrossfadeMs: Int,
    val appBannerWidth: Int,
    val appBannerHeight: Int,
    val appIconSizePx: Int,
    val shelfAnimDurationMs: Int,
    val lampaPrefetchCount: Int,
    val iptvMinBufferMs: Int,
    val iptvMaxBufferMs: Int,
    val iptvPlaybackBufferMs: Int,
    val iptvRebufferMs: Int,
    val defaultSleepTimeoutMin: Int,
    val defaultAfrAllowNonSeamless: Boolean,
    val autoAccelerateSystemAnimations: Boolean
)

data class TvPlatformProfile(
    val osKind: TvOsKind,
    val osDisplayName: String,
    val formFactor: DeviceFormFactor,
    val formFactorLabelRu: String,
    val deviceLabel: String,
    val apiLevel: Int,
    val totalRamMb: Int,
    val freeStorageMb: Int,
    val is64Bit: Boolean,
    val isUsbDebuggingEnabled: Boolean,
    val useZeroAdbMode: Boolean,
    val needsRestrictedSettingsHint: Boolean,
    val supportsStandardHomePicker: Boolean,
    val isLowStorage: Boolean,
    val tuning: DeviceTuningProfile
) {
    val autoProfileSubtitle: String
        get() {
            val ramText = if (totalRamMb >= 1024) {
                String.format(Locale.US, "%.1f ГБ ОЗУ", totalRamMb / 1024.0)
            } else {
                "$totalRamMb МБ ОЗУ"
            }
            return "$deviceLabel · $osDisplayName · ${tuning.tierLabelRu} ($ramText)"
        }
}

object TvPlatformDetector {

    @Volatile
    private var cachedStaticMeta: StaticHardwareMeta? = null

    private data class StaticHardwareMeta(
        val osKind: TvOsKind,
        val osDisplayName: String,
        val formFactor: DeviceFormFactor,
        val formFactorLabelRu: String,
        val deviceLabel: String,
        val totalRamMb: Int,
        val isLowRamFlag: Boolean,
        val cpuCores: Int,
        val is64Bit: Boolean
    )

    fun isPackageInstalled(context: Context, pkg: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
        }.isSuccess
    }

    fun isGoogleTv(context: Context): Boolean {
        return isPackageInstalled(context, "com.google.android.apps.tv.launcherx")
    }

    fun isFireTv(context: Context): Boolean {
        return Build.MANUFACTURER.equals("Amazon", ignoreCase = true) ||
            isPackageInstalled(context, "com.amazon.tv.launcher")
    }

    fun isUsbDebuggingEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)
    }

    private fun readFreeStorageMb(context: Context): Int {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            (stat.availableBytes / (1024L * 1024L)).toInt().coerceAtLeast(0)
        }.getOrDefault(1024)
    }

    private fun computeStaticMeta(context: Context): StaticHardwareMeta {
        cachedStaticMeta?.let { return it }

        val googleTv = isGoogleTv(context)
        val fireTv = !googleTv && isFireTv(context)
        val androidTv = !googleTv && !fireTv && (
            isPackageInstalled(context, "com.google.android.tvlauncher") ||
                isPackageInstalled(context, "com.mitv.tvhome.atv") ||
                isPackageInstalled(context, "com.google.android.tvrecommendations")
            )

        val osKind = when {
            googleTv -> TvOsKind.GOOGLE_TV
            fireTv -> TvOsKind.FIRE_TV
            androidTv -> TvOsKind.ANDROID_TV
            else -> TvOsKind.AOSP_TV
        }

        val osName = when (osKind) {
            TvOsKind.GOOGLE_TV -> "Google TV"
            TvOsKind.ANDROID_TV -> "Android TV"
            TvOsKind.FIRE_TV -> "Fire TV"
            TvOsKind.AOSP_TV -> "Android"
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val totalRamMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        } else {
            2048
        }
        val isLowRamFlag = am?.isLowRamDevice ?: false
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()

        val modelUpper = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".uppercase(Locale.US)
        val pm = context.packageManager
        val hasLiveTvFeature = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_LIVE_TV) }.getOrDefault(false)
        val hasEthernet = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_ETHERNET) }.getOrDefault(false)

        val isKnownStick = modelUpper.contains("STICK") ||
            modelUpper.contains("AYFR") ||
            modelUpper.contains("AESP") ||
            modelUpper.contains("SABRINA") ||
            modelUpper.contains("CHROMECAST") ||
            modelUpper.contains("AFTSS") ||
            modelUpper.contains("AFTMM") ||
            modelUpper.contains("AFTKA") ||
            (!hasLiveTvFeature && !hasEthernet && totalRamMb <= 2150 && !modelUpper.contains("BOX"))

        val isKnownBox = modelUpper.contains("AFKR") ||
            modelUpper.contains("AXSO") ||
            modelUpper.contains("MIBOX") ||
            modelUpper.contains("BOX") ||
            modelUpper.contains("SHIELD")

        val isKnownPanel = !isKnownStick && !isKnownBox && (
            modelUpper.contains("BRAVIA") ||
                modelUpper.contains("OLED") ||
                modelUpper.contains("L32M") ||
                modelUpper.contains("L43M") ||
                modelUpper.contains("L50M") ||
                modelUpper.contains("L55M") ||
                modelUpper.contains("L65M") ||
                modelUpper.contains("L75M") ||
                modelUpper.contains("MITV-MZ") ||
                modelUpper.contains("MITV-MSS") ||
                modelUpper.contains("MITV-MOO") ||
                (modelUpper.contains("TCL") && hasLiveTvFeature) ||
                (modelUpper.contains("HISENSE") && hasLiveTvFeature) ||
                (modelUpper.contains("PHILIPS") && hasLiveTvFeature) ||
                isPackageInstalled(context, "com.xiaomi.tv.tvplayer")
            )

        val formFactor = when {
            isKnownStick -> DeviceFormFactor.TV_STICK
            isKnownBox -> DeviceFormFactor.TV_BOX
            isKnownPanel -> DeviceFormFactor.SMART_TV_PANEL
            else -> DeviceFormFactor.TV_BOX
        }

        val formFactorLabel = when (formFactor) {
            DeviceFormFactor.SMART_TV_PANEL -> "Телевизор"
            DeviceFormFactor.TV_STICK -> "ТВ-стик"
            DeviceFormFactor.TV_BOX -> "ТВ-приставка"
        }

        val deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
            .joinToString(" ")
            .ifBlank { "Android TV" }

        return StaticHardwareMeta(
            osKind = osKind,
            osDisplayName = osName,
            formFactor = formFactor,
            formFactorLabelRu = formFactorLabel,
            deviceLabel = deviceLabel,
            totalRamMb = totalRamMb,
            isLowRamFlag = isLowRamFlag,
            cpuCores = cpuCores,
            is64Bit = is64Bit
        ).also { cachedStaticMeta = it }
    }

    private fun buildTuningProfile(
        meta: StaticHardwareMeta,
        freeStorageMb: Int
    ): DeviceTuningProfile {
        val tier = when {
            meta.isLowRamFlag ||
                meta.totalRamMb <= 1650 ||
                (meta.totalRamMb <= 2100 && freeStorageMb < 420 && !meta.is64Bit) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && meta.osKind == TvOsKind.GOOGLE_TV && meta.totalRamMb <= 2200) -> HardwareTier.LOW_RAM
            meta.totalRamMb >= 2850 && meta.is64Bit -> HardwareTier.HIGH_END
            else -> HardwareTier.MID_RANGE
        }

        // Для встроенных ТВ-панелей — более бережный автосон (защита матрицы OLED/LED) и бесшовный AFR без моргания HDMI.
        // Для HDMI-боксов и стиков — полный AFR 24p/50p/60p и чуть более длинный таймер сна.
        val defaultSleepMin = if (meta.formFactor == DeviceFormFactor.SMART_TV_PANEL) 15 else 20
        val defaultAfrNonSeamless = meta.formFactor != DeviceFormFactor.SMART_TV_PANEL

        return when (tier) {
            HardwareTier.LOW_RAM -> DeviceTuningProfile(
                tier = HardwareTier.LOW_RAM,
                tierLabelRu = "Экономный",
                coilMemoryPercent = 0.08,
                coilDiskCacheMb = 16L,
                wallpaperWidth = 960,
                wallpaperHeight = 540,
                wallpaperCrossfadeMs = 0,
                posterWidth = 160,
                posterHeight = 240,
                posterCrossfadeMs = 0,
                appBannerWidth = 256,
                appBannerHeight = 144,
                appIconSizePx = 112,
                shelfAnimDurationMs = 120,
                lampaPrefetchCount = 1,
                iptvMinBufferMs = 3_000,
                iptvMaxBufferMs = 10_000,
                iptvPlaybackBufferMs = 1_200,
                iptvRebufferMs = 2_000,
                defaultSleepTimeoutMin = defaultSleepMin,
                defaultAfrAllowNonSeamless = defaultAfrNonSeamless,
                autoAccelerateSystemAnimations = true
            )

            HardwareTier.MID_RANGE -> DeviceTuningProfile(
                tier = HardwareTier.MID_RANGE,
                tierLabelRu = "Сбалансированный",
                coilMemoryPercent = 0.12,
                coilDiskCacheMb = 28L,
                wallpaperWidth = 1280,
                wallpaperHeight = 720,
                wallpaperCrossfadeMs = 260,
                posterWidth = 200,
                posterHeight = 300,
                posterCrossfadeMs = 150,
                appBannerWidth = 320,
                appBannerHeight = 180,
                appIconSizePx = 144,
                shelfAnimDurationMs = 185,
                lampaPrefetchCount = 2,
                iptvMinBufferMs = 4_000,
                iptvMaxBufferMs = 15_000,
                iptvPlaybackBufferMs = 1_500,
                iptvRebufferMs = 2_500,
                defaultSleepTimeoutMin = defaultSleepMin,
                defaultAfrAllowNonSeamless = defaultAfrNonSeamless,
                autoAccelerateSystemAnimations = true
            )

            HardwareTier.HIGH_END -> DeviceTuningProfile(
                tier = HardwareTier.HIGH_END,
                tierLabelRu = "Максимум HD",
                coilMemoryPercent = 0.18,
                coilDiskCacheMb = 64L,
                wallpaperWidth = 1920,
                wallpaperHeight = 1080,
                wallpaperCrossfadeMs = 380,
                posterWidth = 260,
                posterHeight = 390,
                posterCrossfadeMs = 220,
                appBannerWidth = 368,
                appBannerHeight = 208,
                appIconSizePx = 176,
                shelfAnimDurationMs = 210,
                lampaPrefetchCount = 2,
                iptvMinBufferMs = 5_000,
                iptvMaxBufferMs = 25_000,
                iptvPlaybackBufferMs = 1_500,
                iptvRebufferMs = 3_000,
                defaultSleepTimeoutMin = defaultSleepMin,
                defaultAfrAllowNonSeamless = defaultAfrNonSeamless,
                autoAccelerateSystemAnimations = false
            )
        }
    }

    fun detect(context: Context): TvPlatformProfile {
        val meta = computeStaticMeta(context)
        val freeStorageMb = readFreeStorageMb(context)
        val adbOn = isUsbDebuggingEnabled(context)

        // На Google TV и Fire TV всегда работаем в чистом режиме без костылей ADB;
        // на Android TV / AOSP — также не требуем отладку по USB, если она выключена.
        val zeroAdb = (meta.osKind == TvOsKind.GOOGLE_TV) || (meta.osKind == TvOsKind.FIRE_TV) || !adbOn
        val tuning = buildTuningProfile(meta, freeStorageMb)

        return TvPlatformProfile(
            osKind = meta.osKind,
            osDisplayName = meta.osDisplayName,
            formFactor = meta.formFactor,
            formFactorLabelRu = meta.formFactorLabelRu,
            deviceLabel = meta.deviceLabel,
            apiLevel = Build.VERSION.SDK_INT,
            totalRamMb = meta.totalRamMb,
            freeStorageMb = freeStorageMb,
            is64Bit = meta.is64Bit,
            isUsbDebuggingEnabled = adbOn,
            useZeroAdbMode = zeroAdb,
            needsRestrictedSettingsHint = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
            supportsStandardHomePicker = meta.osKind == TvOsKind.ANDROID_TV || meta.osKind == TvOsKind.AOSP_TV,
            isLowStorage = freeStorageMb < 500,
            tuning = tuning
        )
    }
}

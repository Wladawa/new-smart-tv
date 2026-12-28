package com.example.smarttvtuner

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

@Immutable
data class CoreStackStatus(
    val iptvReady: Boolean = true,
    val lampaInstalled: Boolean = false,
    val torrServeInstalled: Boolean = false,
    val smartTubeInstalled: Boolean = false,
    val torrServeTuned: Boolean = false,
    val recommendedTorrServeCacheMb: Int = 32
) {
    val readyCount: Int
        get() = (if (iptvReady) 1 else 0) +
            (if (lampaInstalled) 1 else 0) +
            (if (torrServeInstalled) 1 else 0) +
            (if (smartTubeInstalled) 1 else 0)

    val missingCount: Int
        get() = 4 - readyCount

    val isComplete: Boolean
        get() = missingCount == 0

    val summaryBadge: String
        get() = if (isComplete) "База готова (4/4)" else "Готово $readyCount из 4"
}

/**
 * Этап S1: автонастройка базового ядра «Большая четвёрка» (IPTV · Lampa · TorrServe · SmartTube).
 * - Определяет статус всех 4 ключевых компонентов и адаптивный объём RAM-кэша TorrServe под класс ТВ.
 * - Гарантирует связку Lampa -> http://127.0.0.1:8090 в пресете storage.backup.
 * - Тюнингует TorrServe MatriX через локальный HTTP API (127.0.0.1:8090/settings) без ручных настроек.
 * - Автоматически восстанавливает Accessibility-сервис New Smart через локальный ADB на Android TV.
 */
object CoreStackBootstrapManager {

    const val DEFAULT_TORRSERVE_URL = "http://127.0.0.1:8090"
    private const val PREFS_NAME = "core_stack_prefs"
    private const val KEY_TORRSERVE_TUNED_MB = "torrserve_tuned_mb"

    val LAMPA_PACKAGES = listOf(
        "top.rootu.lampa",
        "ru.twicker.lampa",
        "tv.lampa.app",
        "io.github.lampa",
        "com.lampa.app"
    )

    val TORRSERVE_PACKAGES = listOf(
        "ru.yourok.torrserve",
        "ru.yourok.torrserve.df",
        "ru.yourok.torrserve.silo",
        "ru.yourok.torrserve.matriX"
    )

    val SMARTTUBE_PACKAGES = listOf(
        "org.smarttube.stable",
        "org.smarttube.beta",
        "com.teamsmart.videomanager.tv",
        "com.liskovsoft.smarttubetv.beta"
    )

    fun recommendedTorrServeCacheMb(tier: HardwareTier): Int = when (tier) {
        HardwareTier.LOW_RAM -> 24
        HardwareTier.MID_RANGE -> 32
        HardwareTier.HIGH_END -> 64
    }

    fun buildTorrServeSettingsPayload(tier: HardwareTier): String {
        val cacheMb = recommendedTorrServeCacheMb(tier)
        val cacheBytes = cacheMb.toLong() * 1024L * 1024L
        val preloadPct = if (tier == HardwareTier.LOW_RAM) 20 else 25
        return """{"action":"set","sets":{"CacheSize":$cacheBytes,"PreloadCache":$preloadPct,"ReaderReadAHead":75,"UseDisk":false,"RetrackersMode":1,"EnableIPv6":false}}"""
    }

    /**
     * Гарантирует, что в XML-пресете Lampa (`storage.backup`) указан локальный TorrServe (`http://127.0.0.1:8090`),
     * если поле `torrserver_url` пустое или отсутствует, и включена первая ссылка (`torrserver_use_link = one`).
     * Существующий пользовательский внешний URL не перезаписывается.
     */
    fun ensureLampaStorageTorrServeUrl(
        rawStorageXml: String,
        url: String = DEFAULT_TORRSERVE_URL
    ): String {
        if (!rawStorageXml.contains("<map>") || !rawStorageXml.contains("</map>")) {
            return rawStorageXml
        }
        var updated = rawStorageXml

        val selfClosingUrlRegex = Regex("""<string\s+name="torrserver_url"\s*/>""")
        val emptyUrlRegex = Regex("""<string\s+name="torrserver_url">\s*</string>""")
        val populatedUrlRegex = Regex("""<string\s+name="torrserver_url">([^<]+)</string>""")

        updated = when {
            selfClosingUrlRegex.containsMatchIn(updated) -> {
                selfClosingUrlRegex.replace(updated, """<string name="torrserver_url">$url</string>""")
            }
            emptyUrlRegex.containsMatchIn(updated) -> {
                emptyUrlRegex.replace(updated, """<string name="torrserver_url">$url</string>""")
            }
            populatedUrlRegex.containsMatchIn(updated) -> updated
            else -> updated.replace("</map>", "    <string name=\"torrserver_url\">$url</string>\n</map>")
        }

        val useLinkSelfClosing = Regex("""<string\s+name="torrserver_use_link"\s*/>""")
        val useLinkEmpty = Regex("""<string\s+name="torrserver_use_link">\s*</string>""")
        val useLinkAny = Regex("""<string\s+name="torrserver_use_link">([^<]+)</string>""")

        updated = when {
            useLinkSelfClosing.containsMatchIn(updated) -> {
                useLinkSelfClosing.replace(updated, """<string name="torrserver_use_link">one</string>""")
            }
            useLinkEmpty.containsMatchIn(updated) -> {
                useLinkEmpty.replace(updated, """<string name="torrserver_use_link">one</string>""")
            }
            useLinkAny.containsMatchIn(updated) -> updated
            else -> updated.replace("</map>", "    <string name=\"torrserver_use_link\">one</string>\n</map>")
        }

        return updated
    }

    /**
     * Безопасно добавляет Accessibility-сервис New Smart в строку `enabled_accessibility_services`,
     * не удаляя и не ломая уже включённые сторонние сервисы.
     */
    fun mergeVoiceAccessibilityService(
        currentEnabled: String?,
        myShortComponent: String,
        myFullComponent: String
    ): String {
        val cleanedExisting = if (currentEnabled.isNullOrBlank() || currentEnabled.trim().equals("null", ignoreCase = true)) {
            emptyList()
        } else {
            currentEnabled.split(":")
                .map { it.trim() }
                .filter {
                    it.isNotEmpty() &&
                        !it.equals(myShortComponent, ignoreCase = true) &&
                        !it.equals(myFullComponent, ignoreCase = true)
                }
        }
        return (listOf(myShortComponent) + cleanedExisting).joinToString(":")
    }

    fun computeCoreStackStatus(
        installedPackages: Set<String>,
        tier: HardwareTier,
        torrServeTuned: Boolean = false
    ): CoreStackStatus {
        val normalized = installedPackages.map { it.lowercase() }.toSet()
        val hasLampa = LAMPA_PACKAGES.any { it.lowercase() in normalized } ||
            normalized.any { it.contains("lampa") }
        val hasTorrServe = TORRSERVE_PACKAGES.any { it.lowercase() in normalized } ||
            normalized.any { it.contains("torrserve") }
        val hasSmartTube = SMARTTUBE_PACKAGES.any { it.lowercase() in normalized } ||
            normalized.any { it.contains("smarttube") || it.contains("vanced.tuber") }
        return CoreStackStatus(
            iptvReady = true,
            lampaInstalled = hasLampa,
            torrServeInstalled = hasTorrServe,
            smartTubeInstalled = hasSmartTube,
            torrServeTuned = hasTorrServe && torrServeTuned,
            recommendedTorrServeCacheMb = recommendedTorrServeCacheMb(tier)
        )
    }

    fun inspectStatus(context: Context): CoreStackStatus {
        val pm = context.packageManager
        val candidates = LAMPA_PACKAGES + TORRSERVE_PACKAGES + SMARTTUBE_PACKAGES
        val installed = candidates.filter { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }.toSet()
        val tier = TvPlatformDetector.detect(context).tuning.tier
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tunedMb = prefs.getInt(KEY_TORRSERVE_TUNED_MB, 0)
        return computeCoreStackStatus(
            installedPackages = installed,
            tier = tier,
            torrServeTuned = tunedMb > 0
        )
    }

    private fun isTorrServeResponding(): Boolean = runCatching {
        val conn = (URL("$DEFAULT_TORRSERVE_URL/echo").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 500
            readTimeout = 500
        }
        try {
            conn.responseCode in 200..399
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    /**
     * Пробуждает TorrServe и применяет безопасный RAM-кэш (24/32/64 МБ) через локальный API 127.0.0.1:8090/settings.
     */
    suspend fun tuneTorrServeForDevice(
        context: Context,
        adbManager: AdbManager,
        force: Boolean = false
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val status = inspectStatus(context)
        if (!status.torrServeInstalled) {
            return@withContext false to "TorrServe ещё не установлен"
        }
        val tier = TvPlatformDetector.detect(context).tuning.tier
        val cacheMb = recommendedTorrServeCacheMb(tier)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!force && prefs.getInt(KEY_TORRSERVE_TUNED_MB, 0) == cacheMb) {
            return@withContext true to "TorrServe уже настроен ($cacheMb МБ RAM)"
        }

        if (!isTorrServeResponding()) {
            adbManager.ensureTorrServeRunning()
            repeat(5) {
                delay(700L)
                if (isTorrServeResponding()) return@repeat
            }
        }
        if (!isTorrServeResponding()) {
            return@withContext false to "TorrServe установлен — запустите его один раз для активации сервера"
        }

        val payload = buildTorrServeSettingsPayload(tier)
        val applied = runCatching {
            val conn = (URL("$DEFAULT_TORRSERVE_URL/settings").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 3_000
                readTimeout = 3_000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload)
                    writer.flush()
                }
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)

        if (applied) {
            prefs.edit().putInt(KEY_TORRSERVE_TUNED_MB, cacheMb).apply()
            true to "✓ TorrServe настроен под ваш ТВ (RAM-кэш $cacheMb МБ)"
        } else {
            false to "Не удалось обновить настройки TorrServe"
        }
    }

    /**
     * Мягкое самовосстановление AccessibilityService New Smart через локальный ADB на Android TV,
     * если система сбросила привязку после обновления APK.
     */
    suspend fun ensureVoiceAccessibilityViaLocalAdb(
        context: Context,
        adbManager: AdbManager
    ): Boolean = withContext(Dispatchers.IO) {
        val profile = TvPlatformDetector.detect(context)
        if (profile.useZeroAdbMode || !adbManager.isLocalAdbUsable()) {
            return@withContext VoiceButtonService.isServiceEnabledInSystem(context)
        }

        val needsAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        val needsAcc = !VoiceButtonService.isServiceEnabledInSystem(context)
        if (!needsAudioPerm && !needsAcc) return@withContext true

        val probe = adbManager.executeShell("echo adb_ok", timeoutMs = 3_000L)
        if (probe.isFailure || !probe.getOrDefault("").contains("adb_ok")) return@withContext !needsAcc

        if (needsAudioPerm) {
            adbManager.executeShell("pm grant ${context.packageName} android.permission.RECORD_AUDIO", timeoutMs = 4_000L)
        }
        if (needsAcc) {
            if (Build.VERSION.SDK_INT >= 33) {
                adbManager.executeShell("appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow", timeoutMs = 4_000L)
            }
            val shortComp = "${context.packageName}/.VoiceButtonService"
            val fullComp = "${context.packageName}/${VoiceButtonService::class.java.name}"
            val currentAcc = adbManager.executeShell("settings get secure enabled_accessibility_services", timeoutMs = 4_000L)
                .getOrDefault("")
            val merged = mergeVoiceAccessibilityService(currentAcc, shortComp, fullComp)
            adbManager.executeShell("settings put secure enabled_accessibility_services $merged", timeoutMs = 4_000L)
            adbManager.executeShell("settings put secure accessibility_enabled 1", timeoutMs = 4_000L)
        }
        true
    }
}

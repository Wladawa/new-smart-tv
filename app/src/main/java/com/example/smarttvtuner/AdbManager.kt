package com.example.smarttvtuner

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import androidx.core.content.FileProvider
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

enum class ApkInstallOutcome {
    ALREADY_INSTALLED,
    INSTALLED_SILENTLY,
    OPENED_SYSTEM_INSTALLER,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    SIGNATURE_MISMATCH,
    FAILED
}

data class SelfUpdateCheckResult(
    val reachable: Boolean,
    val hasUpdate: Boolean,
    val currentVersion: String,
    val latestTag: String,
    val downloadUrl: String?,
    val releaseNotes: String = "",
    val isDeviceHotfix: Boolean = false,
    val hotfixId: String = "",
    val verifyProbe: String = ""
)

enum class LampaPresetOutcome {
    ALREADY_UP_TO_DATE,
    APPLIED_AUTOMATICALLY,
    SAVED_FOR_MANUAL_RESTORE,
    LAMPA_NOT_INSTALLED,
    FAILED
}

class AdbManager(private val context: Context) {

    companion object {
        const val SELF_UPDATE_GITHUB_REPO = "Wladawa/new-smart-tv"
        const val SELF_UPDATE_FALLBACK_URL =
            "https://github.com/Wladawa/new-smart-tv/releases/latest/download/New_Smart.apk"
        const val LAMPA_PRESET_BASE_URL =
            "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/lampa_backup"
        private const val PREFS_LAMPA_PRESET = "new_smart_lampa_preset"
        private const val KEY_APPLIED_LAMPA_PRESET_VER = "applied_lampa_preset_version"
    }

    @Volatile
    private var lastAdbFailMs: Long = 0L

    private val apkInstallMutex = Mutex()

    private val adbExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "newsmart-dadb").apply { isDaemon = true }
    }

    private val keyPair: AdbKeyPair by lazy {
        val privKey = File(context.filesDir, "adb_priv.key")
        val pubKey = File(context.filesDir, "adb_pub.key")
        if (!privKey.exists() || !pubKey.exists()) {
            AdbKeyPair.generate(privKey, pubKey)
        }
        AdbKeyPair.read(privKey, pubKey)
    }

    private val installedLogFile: File
        get() = File(context.filesDir, "tuner_installed_registry.txt")

    private val baselinePackagesFile: File
        get() = File(context.filesDir, "baseline_packages_snapshot.txt")

    // Критически важные системные службы ядра и ввода, которые НИКОГДА нельзя отключать
    private val coreSystemServices = setOf(
        "com.android.systemui",
        "com.google.android.partnersetup",
        "com.xiaomi.joyose",
        "com.google.android.katniss",
        "com.google.android.tts",
        "com.google.android.tv.remote.service"
    )

    // Штатные оболочки домашнего экрана Google TV / Android TV / Xiaomi TV (включая L50MB-APEU)
    // Отключаются для пользователя 0 при закреплении New Smart и мгновенно возвращаются при откате
    private val stockHomeLaunchers = listOf(
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.mitv.tvhome.atv",
        "com.mitv.tvhome.mitvplus",
        "com.mitv.tvhome",
        "com.xiaomi.tv.launcher",
        "com.xiaomi.mitv.tvhome",
        "com.xiaomi.tv.home"
    )

    private val disabledLaunchersFile: File
        get() = File(context.filesDir, "disabled_stock_launchers.txt")

    private val tunerAppFamilies: Map<String, List<String>> = mapOf(
        "smarttube" to listOf(
            "org.smarttube.stable",
            "org.smarttube.beta",
            "com.teamsmart.videomanager.tv",
            "com.liskovsoft.smarttubetv.beta",
            "com.liskovsoft.smarttubetv"
        ),
        "lampa" to listOf(
            "top.rootu.lampa",
            "tv.lampa.app",
            "io.github.lampa",
            "ru.twicker.lampa"
        ),
        "num" to listOf(
            "ru.yourok.num"
        ),
        "cloudstream" to listOf(
            "com.lagradost.cloudstream3",
            "com.lagradost.cloudstream3.prerelease"
        ),
        "torrserve" to listOf(
            "ru.yourok.torrserve",
            "ru.yourok.torrserve.silo",
            "ru.yourok.torrserve.matriX",
            "ru.yourok.torrserve.server"
        ),
        "nova" to listOf(
            "org.courville.nova",
            "com.archos.mediacenter.videofree"
        ),
        "justplayer" to listOf(
            "com.brouken.player"
        ),
        "iptv" to listOf(
            "com.m3u.androidApp",
            "com.m3u.androidApp.beta",
            "ru.iptvremote.android.iptv",
            "ru.iptvremote.android.iptv.pro"
        )
    )

    private fun recordInstalledPackage(packageName: String) {
        val existing = if (installedLogFile.exists()) {
            installedLogFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
        } else {
            mutableSetOf()
        }
        existing.add(packageName)
        installedLogFile.writeText(existing.joinToString("\n"))
    }

    private fun loadBaselinePackages(): Set<String> {
        if (!baselinePackagesFile.exists()) return emptySet()
        return baselinePackagesFile.readLines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun isLocalAdbUsable(): Boolean {
        val profile = TvPlatformDetector.detect(context)
        if (!profile.isUsbDebuggingEnabled) return false
        val now = System.currentTimeMillis()
        if (lastAdbFailMs > 0L && (now - lastAdbFailMs) < 60_000L) return false
        return true
    }

    private suspend fun <T> runDadbWithTimeout(
        timeoutMs: Long,
        bypassCooldown: Boolean = false,
        block: (Dadb) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        if (!TvPlatformDetector.isUsbDebuggingEnabled(context)) {
            return@withContext Result.failure(IllegalStateException("USB debugging disabled"))
        }
        val now = System.currentTimeMillis()
        if (!bypassCooldown && lastAdbFailMs > 0L && (now - lastAdbFailMs) < 60_000L) {
            return@withContext Result.failure(IllegalStateException("Local ADB unavailable"))
        }

        val dadbRef = AtomicReference<Dadb?>(null)
        val future = adbExecutor.submit<T> {
            val dadb = Dadb.create("127.0.0.1", 5555, keyPair)
            dadbRef.set(dadb)
            try {
                block(dadb)
            } finally {
                dadbRef.getAndSet(null)?.let { runCatching { it.close() } }
            }
        }

        try {
            val result = future.get(timeoutMs, TimeUnit.MILLISECONDS)
            lastAdbFailMs = 0L
            Result.success(result)
        } catch (e: TimeoutException) {
            dadbRef.getAndSet(null)?.let { d -> adbExecutor.execute { runCatching { d.close() } } }
            future.cancel(true)
            lastAdbFailMs = System.currentTimeMillis()
            Result.failure(TimeoutException("Локальный ADB не ответил за ${timeoutMs / 1000} с"))
        } catch (e: CancellationException) {
            dadbRef.getAndSet(null)?.let { d -> adbExecutor.execute { runCatching { d.close() } } }
            future.cancel(true)
            throw e
        } catch (e: ExecutionException) {
            dadbRef.getAndSet(null)?.let { d -> adbExecutor.execute { runCatching { d.close() } } }
            lastAdbFailMs = System.currentTimeMillis()
            Result.failure(e.cause ?: e)
        } catch (e: Exception) {
            dadbRef.getAndSet(null)?.let { d -> adbExecutor.execute { runCatching { d.close() } } }
            future.cancel(true)
            lastAdbFailMs = System.currentTimeMillis()
            Result.failure(e)
        }
    }

    suspend fun executeShell(
        command: String,
        bypassCooldown: Boolean = false,
        timeoutMs: Long = 8_000L
    ): Result<String> = runDadbWithTimeout(timeoutMs = timeoutMs, bypassCooldown = bypassCooldown) { dadb ->
        dadb.shell(command).allOutput.trim()
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
        }.isSuccess
    }

    private fun isAnyEditionInstalled(editions: List<String>): String? {
        for (pkg in editions) {
            if (isPackageInstalled(pkg)) return pkg
        }
        return null
    }

    private data class PendingSystemInstall(
        val apkFile: File,
        val appTitle: String,
        val packageName: String
    )

    @Volatile
    private var pendingSystemInstall: PendingSystemInstall? = null

    private val unknownSourcesPromptedApps: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    @Volatile
    private var grantedMediaInstallOpsThisSession: Boolean = false

    private val selfUpdatingMediaPackages = listOf(
        "ru.yourok.torrserve",
        "ru.yourok.torrserve.silo",
        "ru.yourok.torrserve.matriX",
        "top.rootu.lampa",
        "ru.yourok.num",
        "com.liskovsoft.smarttubetv.beta",
        "com.teamsmart.videomanager.tv"
    )

    /**
     * Выдаёт разрешение REQUEST_INSTALL_PACKAGES через локальный ADB для New Smart и установленных
     * самообновляемых медиа-приложений (TorrServe, LAMPA, NUM, SmartTube), чтобы на Google TV /
     * Android TV 8–11 не зацикливался системный экран «Неизвестные источники».
     * ВАЖНО: предварительно проверяем текущее состояние — безусловный `appops set REQUEST_INSTALL_PACKAGES allow`
     * на Android 11 вызывает немедленное убийство процесса системой (`REQUEST_INSTALL_PACKAGES changed`).
     */
    suspend fun ensureKnownMediaAppsCanInstallViaAdb(force: Boolean = false) {
        if (!force && grantedMediaInstallOpsThisSession) return
        val profile = TvPlatformDetector.detect(context)
        if (profile.useZeroAdbMode || !isLocalAdbUsable()) return
        val probe = executeShell("echo adb_ok", timeoutMs = 4_000L)
        if (probe.isFailure || !probe.getOrDefault("").contains("adb_ok")) return

        val selfNeedsInstallOp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        if (selfNeedsInstallOp) {
            executeShell("appops set ${context.packageName} REQUEST_INSTALL_PACKAGES allow", timeoutMs = 4_000L)
        }
        for (pkg in selfUpdatingMediaPackages) {
            if (isPackageInstalled(pkg)) {
                val cur = executeShell("appops get $pkg REQUEST_INSTALL_PACKAGES", timeoutMs = 3_000L).getOrDefault("")
                if (!cur.contains("allow", ignoreCase = true)) {
                    executeShell("appops set $pkg REQUEST_INSTALL_PACKAGES allow", timeoutMs = 4_000L)
                }
            }
        }
        grantedMediaInstallOpsThisSession = true
    }

    fun tryResumePendingSystemInstall(): Pair<Boolean, String>? {
        val pending = pendingSystemInstall ?: return null
        if (!pending.apkFile.exists() || pending.apkFile.length() < 64 * 1024L) {
            pendingSystemInstall = null
            return null
        }
        val canInstall = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
        if (!canInstall) return null

        pendingSystemInstall = null
        return try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pending.apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            recordInstalledPackage(pending.packageName)
            true to "📦 Разрешение получено — открываю установщик ${pending.appTitle}!"
        } catch (e: Exception) {
            false to "⚠️ Не удалось открыть установщик ${pending.appTitle}: ${e.message ?: "ошибка"}"
        }
    }

    private fun pickBestApkUrl(apkUrls: List<String>, abi: String, preferredKeyword: String): String? {
        if (apkUrls.isEmpty()) return null
        val kw = preferredKeyword.trim()
        val matchingKw = if (kw.isNotEmpty()) apkUrls.filter { it.contains(kw, ignoreCase = true) } else apkUrls
        val pool = matchingKw.ifEmpty { apkUrls }
        return pool.firstOrNull { it.contains(abi, ignoreCase = true) }
            ?: pool.firstOrNull { it.contains("universal", ignoreCase = true) }
            ?: pool.firstOrNull {
                !it.contains("arm64", true) &&
                    !it.contains("armeabi", true) &&
                    !it.contains("x86", true)
            }
            ?: pool.first()
    }

    private fun extractApkUrlsFromRelease(releaseObj: JSONObject): List<String> {
        val assets = releaseObj.optJSONArray("assets") ?: return emptyList()
        val urls = ArrayList<String>()
        for (i in 0 until assets.length()) {
            val item = assets.optJSONObject(i) ?: continue
            val name = item.optString("name", "")
            val url = item.optString("browser_download_url", "")
            if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                urls.add(url)
            }
        }
        return urls
    }

    suspend fun resolveGithubApkUrl(repo: String, preferredKeyword: String = ""): String? =
        withContext(Dispatchers.IO) {
            val abi = Build.SUPPORTED_ABIS.firstOrNull()?.takeIf { it.isNotBlank() } ?: "armeabi-v7a"
            val kw = preferredKeyword.trim()

            // 1. Сначала пробуем /releases/latest
            val latestApks = runCatching {
                val conn = (URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SmartTVTuner-Android")
                    connectTimeout = 12_000
                    readTimeout = 12_000
                }
                try {
                    if (conn.responseCode == 200) {
                        val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                        extractApkUrlsFromRelease(JSONObject(jsonText))
                    } else emptyList()
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(emptyList())

            if (latestApks.isNotEmpty() && (kw.isEmpty() || latestApks.any { it.contains(kw, ignoreCase = true) })) {
                return@withContext pickBestApkUrl(latestApks, abi, kw)
            }

            // 2. Если /releases/latest вернул 404 или не содержит нужную ветку (например TorrServe MatriX),
            // просматриваем последние 10 релизов репозитория.
            val allReleaseApks = runCatching {
                val conn = (URL("https://api.github.com/repos/$repo/releases?per_page=10").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SmartTVTuner-Android")
                    connectTimeout = 12_000
                    readTimeout = 12_000
                }
                try {
                    if (conn.responseCode == 200) {
                        val arr = org.json.JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
                        val collected = ArrayList<String>()
                        for (i in 0 until arr.length()) {
                            val rel = arr.optJSONObject(i) ?: continue
                            val apks = extractApkUrlsFromRelease(rel)
                            if (kw.isNotEmpty() && apks.any { it.contains(kw, ignoreCase = true) }) {
                                return@runCatching apks
                            }
                            if (collected.isEmpty() && apks.isNotEmpty()) {
                                collected.addAll(apks)
                            }
                        }
                        collected
                    } else emptyList()
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(emptyList())

            pickBestApkUrl(allReleaseApks.ifEmpty { latestApks }, abi, kw)
        }

    private fun cleanupStaleApkFiles(apkDir: File) {
        val cutoff = System.currentTimeMillis() - 20L * 60_000L
        apkDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".part") || file.lastModified() < cutoff)) {
                runCatching { file.delete() }
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    private fun ensureEnoughSpaceForDownload(apkDir: File) {
        val minBytes = 80L * 1024L * 1024L
        if (context.cacheDir.usableSpace >= minBytes) return
        runCatching {
            val loader = coil.Coil.imageLoader(context)
            loader.diskCache?.clear()
        }
        apkDir.listFiles()?.forEach { file ->
            if (file.isFile) runCatching { file.delete() }
        }
    }

    /**
     * Тихая установка через бинарный ADB sync (dadb.push -> pm install) с жёстким таймаутом.
     * В отличие от dadb.install() (который на Android 9 шлёт поток в PTY `cmd package install -S` и зависает навечно),
     * связка push + pm install работает стабильно и безопасно на всех версиях Android TV (API 23–35).
     */
    private suspend fun installApkSilentlyViaAdb(
        tempFile: File,
        defaultPackageName: String,
        appTitle: String,
        log: StringBuilder
    ): Boolean {
        val probe = executeShell("echo adb_ok", timeoutMs = 4_000L)
        if (probe.isFailure || !probe.getOrDefault("").contains("adb_ok")) {
            return false
        }

        val beforeInstall = executeShell("pm list packages -3", timeoutMs = 6_000L)
            .getOrDefault("")
            .lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val safeName = defaultPackageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val remotePath = "/data/local/tmp/nst_${safeName}_${System.currentTimeMillis()}.apk"

        val installResult = runDadbWithTimeout(timeoutMs = 55_000L) { dadb ->
            try {
                dadb.push(tempFile, remotePath)
                var out = dadb.shell("pm install -r -g \"$remotePath\"").allOutput.trim()
                if (!out.contains("Success", ignoreCase = true) &&
                    (out.contains("Unknown option", ignoreCase = true) || out.contains("Error: unknown", ignoreCase = true))
                ) {
                    out = dadb.shell("pm install -r \"$remotePath\"").allOutput.trim()
                }
                if (!out.contains("Success", ignoreCase = true) &&
                    out.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true)
                ) {
                    runCatching { dadb.shell("pm trim-caches 256M") }
                    out = dadb.shell("pm install -r -g \"$remotePath\"").allOutput.trim()
                }
                out
            } finally {
                runCatching { dadb.shell("rm -f \"$remotePath\"") }
            }
        }

        val output = installResult.getOrNull() ?: return false
        if (output.contains("Success", ignoreCase = true)) {
            val afterInstall = executeShell("pm list packages -3", timeoutMs = 6_000L)
                .getOrDefault("")
                .lines()
                .map { it.removePrefix("package:").trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            val newlyDetected = afterInstall - beforeInstall
            if (newlyDetected.isNotEmpty()) {
                newlyDetected.forEach { recordInstalledPackage(it) }
            } else {
                recordInstalledPackage(defaultPackageName)
            }
            return true
        }

        if (output.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE", ignoreCase = true)) {
            log.append("⚠️ Мало памяти на ТВ для $appTitle — освободите ~150 МБ.\n")
        }
        return false
    }

    suspend fun downloadAndInstallApk(
        appTitle: String,
        familyKey: String,
        defaultPackageName: String,
        downloadUrl: String,
        log: StringBuilder
    ): Boolean {
        val outcome = downloadAndInstallApkDetailed(
            appTitle = appTitle,
            familyKey = familyKey,
            defaultPackageName = defaultPackageName,
            downloadUrl = downloadUrl,
            log = log
        )
        return outcome == ApkInstallOutcome.ALREADY_INSTALLED ||
            outcome == ApkInstallOutcome.INSTALLED_SILENTLY ||
            outcome == ApkInstallOutcome.OPENED_SYSTEM_INSTALLER
    }

    suspend fun downloadAndInstallApkDetailed(
        appTitle: String,
        familyKey: String,
        defaultPackageName: String,
        downloadUrl: String,
        log: StringBuilder,
        allowSystemInstallerFallback: Boolean = true,
        onStage: ((String) -> Unit)? = null
    ): ApkInstallOutcome = apkInstallMutex.withLock {
        withContext(Dispatchers.IO) {
            val editions = tunerAppFamilies[familyKey] ?: listOf(defaultPackageName)
            val alreadyInstalledPkg = isAnyEditionInstalled(editions)
            if (alreadyInstalledPkg != null) {
                log.append("⏭️ $appTitle уже установлен ($alreadyInstalledPkg) — ваши настройки сохранены.\n")
                return@withContext ApkInstallOutcome.ALREADY_INSTALLED
            }

            val apkDir = File(context.cacheDir, "apks").apply { mkdirs() }
            cleanupStaleApkFiles(apkDir)
            ensureEnoughSpaceForDownload(apkDir)

            val tempFile = File(apkDir, "$defaultPackageName.apk")
            val partFile = File(apkDir, "$defaultPackageName.apk.part")
            if (partFile.exists()) runCatching { partFile.delete() }

            var keepForSystemInstaller = false
            try {
                val canReuseCachedApk = tempFile.exists() &&
                    tempFile.length() >= 64 * 1024L &&
                    (System.currentTimeMillis() - tempFile.lastModified()) < 15L * 60_000L

                if (!canReuseCachedApk) {
                    onStage?.invoke("⬇️ Скачиваю $appTitle...")
                    log.append("⬇️ Скачиваю $appTitle...\n")

                    var currentUrl = downloadUrl
                    var redirects = 0
                    var conn: HttpURLConnection

                    while (true) {
                        conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            setRequestProperty("User-Agent", "SmartTVTuner-Android")
                            connectTimeout = 15_000
                            readTimeout = 25_000
                        }
                        val code = conn.responseCode
                        if (code in 301..308 && redirects < 6) {
                            val nextUrl = conn.getHeaderField("Location")
                            conn.disconnect()
                            if (nextUrl.isNullOrBlank()) break
                            currentUrl = nextUrl
                            redirects++
                        } else {
                            break
                        }
                    }

                    if (conn.responseCode != 200) {
                        val code = conn.responseCode
                        conn.disconnect()
                        log.append("❌ Ошибка скачивания $appTitle (HTTP $code).\n")
                        return@withContext ApkInstallOutcome.FAILED
                    }

                    val deadlineMs = System.currentTimeMillis() + 90_000L
                    try {
                        conn.inputStream.use { input ->
                            FileOutputStream(partFile).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                while (true) {
                                    if (System.currentTimeMillis() > deadlineMs) {
                                        throw TimeoutException("Превышено время скачивания APK (90 с)")
                                    }
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                }
                                output.flush()
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }

                    if (!partFile.exists() || partFile.length() < 64 * 1024L) {
                        log.append("❌ Скачанный файл $appTitle повреждён.\n")
                        return@withContext ApkInstallOutcome.FAILED
                    }
                    if (tempFile.exists()) runCatching { tempFile.delete() }
                    if (!partFile.renameTo(tempFile)) {
                        partFile.copyTo(tempFile, overwrite = true)
                        runCatching { partFile.delete() }
                    }
                }

                val sizeMb = ((tempFile.length() / (1024.0 * 1024.0)) * 10).toInt() / 10.0
                onStage?.invoke("📦 Устанавливаю $appTitle ($sizeMb МБ)...")
                log.append("📦 Устанавливаю $appTitle ($sizeMb МБ)...\n")

                // 1. На Android TV с активным локальным ADB — быстрая тихая установка через sync push + pm install
                val profile = TvPlatformDetector.detect(context)
                if (!profile.useZeroAdbMode && isLocalAdbUsable()) {
                    val installedSilently = installApkSilentlyViaAdb(tempFile, defaultPackageName, appTitle, log)
                    if (installedSilently) {
                        log.append("✅ $appTitle установлен!\n")
                        return@withContext ApkInstallOutcome.INSTALLED_SILENTLY
                    }
                }

                if (!allowSystemInstallerFallback) {
                    log.append("⏭️ Тихая установка $appTitle пропущена (ADB недоступен).\n")
                    return@withContext ApkInstallOutcome.FAILED
                }

                // 2. Чистая нативная установка без ADB (FileProvider + системный установщик)
                keepForSystemInstaller = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    // Пробуем мгновенно выдать право через локальный ADB без открытия системного списка
                    if (isLocalAdbUsable()) {
                        executeShell("appops set ${context.packageName} REQUEST_INSTALL_PACKAGES allow", timeoutMs = 4_000L)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !context.packageManager.canRequestPackageInstalls() &&
                    unknownSourcesPromptedApps.add(defaultPackageName)
                ) {
                    pendingSystemInstall = PendingSystemInstall(
                        apkFile = tempFile,
                        appTitle = appTitle,
                        packageName = defaultPackageName
                    )
                    VoiceButtonService.allowStockHomeTemporarily(context, 45_000L)
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val canOpenPerm = runCatching {
                        permIntent.resolveActivity(context.packageManager) != null
                    }.getOrDefault(false)
                    if (canOpenPerm) {
                        withContext(Dispatchers.Main) {
                            context.startActivity(permIntent)
                        }
                        log.append("🔓 Включите «New Smart» в списке и нажмите НАЗАД — установка начнётся автоматически!\n")
                        return@withContext ApkInstallOutcome.NEEDS_UNKNOWN_SOURCES_PERMISSION
                    }
                }

                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    tempFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(installIntent)
                }
                recordInstalledPackage(defaultPackageName)
                log.append("📦 Открыт системный установщик для $appTitle — подтвердите установку.\n")
                ApkInstallOutcome.OPENED_SYSTEM_INSTALLER
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.append("❌ Ошибка установки $appTitle: ${e.message ?: "таймаут"}\n")
                ApkInstallOutcome.FAILED
            } finally {
                if (partFile.exists()) runCatching { partFile.delete() }
                if (!keepForSystemInstaller && tempFile.exists()) runCatching { tempFile.delete() }
            }
        }
    }

    private suspend fun ensureCoreServicesEnabled() {
        for (pkg in coreSystemServices) {
            if (isPackageInstalled(pkg)) {
                executeShell("pm enable $pkg")
            }
        }
    }

    private suspend fun restoreStockHomeLaunchers() {
        val toEnable = linkedSetOf<String>()
        toEnable.addAll(stockHomeLaunchers)
        if (disabledLaunchersFile.exists()) {
            disabledLaunchersFile.readLines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { toEnable.add(it) }
        }
        for (pkg in toEnable) {
            if (isPackageInstalled(pkg)) {
                executeShell("pm enable $pkg")
            }
        }
        if (disabledLaunchersFile.exists()) {
            disabledLaunchersFile.delete()
        }
    }

    private suspend fun discoverAllStockHomePackagesViaAdb(): List<String> {
        val discovered = linkedSetOf<String>()
        discovered.addAll(stockHomeLaunchers)
        val raw = executeShell(
            "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
        ).getOrDefault("")
        val protectedPkgs = setOf(
            context.packageName,
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.systemui",
            "com.google.android.tungsten.setupwraith"
        )
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.contains("/")) {
                val pkg = trimmed.substringBefore("/").trim()
                if (pkg.isNotEmpty() && pkg.contains(".") && pkg !in protectedPkgs) {
                    discovered.add(pkg)
                }
            }
        }
        return discovered.toList()
    }

    suspend fun setAsDefaultLauncher(): Pair<Boolean, String> {
        // 0. Проверяем реальную доступность локального ADB (127.0.0.1:5555)
        val probe = executeShell("echo adb_ok")
        if (probe.isFailure || !probe.getOrDefault("").contains("adb_ok")) {
            return Pair(
                false,
                "Локальный ADB (127.0.0.1:5555) недоступен. Используйте Способ 1 («Спец. возможности») — он работает на Xiaomi Google TV без ADB и ПК!"
            )
        }

        ensureCoreServicesEnabled()
        VoiceButtonService.setHomeOverrideEnabled(context, true)
        VoiceButtonService.clearStockHomeBypass(context)

        val myComponent = "${context.packageName}/.MainActivity"
        val serviceComponent = "${context.packageName}/.VoiceButtonService"
        val katnissRecognizer = "com.google.android.katniss/com.google.android.apps.tvsearch.voice.recognition.KatnissRecognitionService"

        // 1. Находим и отключаем для пользователя 0 все штатные оболочки Google TV / Xiaomi TV
        val disabledNow = mutableListOf<String>()
        val candidates = discoverAllStockHomePackagesViaAdb()
        for (stockPkg in candidates) {
            if (isPackageInstalled(stockPkg)) {
                val res = executeShell("pm disable-user --user 0 $stockPkg").getOrDefault("")
                if (res.contains("disabled", ignoreCase = true) || res.contains("new state", ignoreCase = true)) {
                    disabledNow.add(stockPkg)
                }
            }
        }
        if (disabledNow.isNotEmpty()) {
            runCatching { disabledLaunchersFile.writeText(disabledNow.joinToString("\n")) }
        }

        // 2. Назначаем New Smart активностью HOME и ASSISTANT (совместимо с Android TV 11 / 12 / 14 Google TV)
        executeShell("cmd package set-home-activity --user 0 $myComponent")
        executeShell("cmd package set-home-activity $myComponent")
        executeShell("cmd role set-bypassing-role-qualification true")
        executeShell("cmd role add-role-holder --user 0 android.app.role.HOME ${context.packageName}")
        executeShell("cmd role add-role-holder android.app.role.HOME ${context.packageName}")
        executeShell("cmd role add-role-holder --user 0 android.app.role.ASSISTANT ${context.packageName}")
        executeShell("settings put secure assistant $myComponent")
        if (DeviceQuirks.isQuirkActive(context, DeviceQuirks.QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY) ||
            DeviceQuirks.isQuirkActive(context, DeviceQuirks.QUIRK_XIAOMI_TV_A2_P1_BLE_MIC)
        ) {
            executeShell("settings put secure voice_interaction_service ''")
        }

        // 3. Восстанавливаем системный движок распознавания голоса и права на микрофон + установку APK
        executeShell("settings put secure voice_recognition_service $katnissRecognizer")
        executeShell("pm grant ${context.packageName} android.permission.RECORD_AUDIO")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            executeShell("appops set ${context.packageName} REQUEST_INSTALL_PACKAGES allow")
        }
        ensureKnownMediaAppsCanInstallViaAdb(force = true)

        // 3.5. На Android 13/14 (Google TV / Xiaomi L50MB-APEU) снимаем блокировку ограниченных настроек,
        // чтобы AccessibilityService не сбрасывался системой после сторонней установки APK
        if (Build.VERSION.SDK_INT >= 33) {
            executeShell("appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow")
        }

        // 4. Активируем наш Accessibility-перехватчик (гарантирует работу кнопки Home на Google TV)
        val currentAcc = executeShell("settings get secure enabled_accessibility_services").getOrDefault("")
        val existingList = if (currentAcc == "null" || currentAcc.isBlank()) {
            emptyList()
        } else {
            currentAcc.split(":").filter {
                it.isNotBlank() &&
                    !it.equals(serviceComponent, ignoreCase = true) &&
                    !it.equals("${context.packageName}/${VoiceButtonService::class.java.name}", ignoreCase = true)
            }
        }
        val combinedAcc = (listOf(serviceComponent) + existingList).joinToString(":")
        executeShell("settings put secure enabled_accessibility_services $combinedAcc")
        executeShell("settings put secure accessibility_enabled 1")

        // 5. Проверяем, какой лаунчер система реально считает главным
        var resolved = executeShell(
            "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
        ).getOrDefault("")
        // На Google TV 11 (например Xiaomi TV Box S 2nd Gen MiTV-AFKR0) после отключения launcherx
        // кнопку «Домой» перехватывает setupwraith/.RecoveryActivity с priority=1, оставляя mCurrentFocus=null.
        if (resolved.contains("com.google.android.tungsten.setupwraith", ignoreCase = true)) {
            val res = executeShell("pm disable-user --user 0 com.google.android.tungsten.setupwraith").getOrDefault("")
            if (res.contains("disabled", ignoreCase = true) || res.contains("new state", ignoreCase = true)) {
                disabledNow.add("com.google.android.tungsten.setupwraith")
                runCatching { disabledLaunchersFile.writeText(disabledNow.distinct().joinToString("\n")) }
            }
            executeShell("cmd package set-home-activity --user 0 $myComponent")
            executeShell("cmd package set-home-activity $myComponent")
            resolved = executeShell(
                "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"
            ).getOrDefault("")
        }
        val isVerifiedHome = resolved.contains(context.packageName, ignoreCase = true)

        return if (isVerifiedHome) {
            Pair(true, "✓ New Smart закреплён главным экраном и кнопкой «Домой»!")
        } else {
            Pair(
                true,
                "Перехватчик «Домой» активирован (отключено оболочек: ${disabledNow.size}). Нажмите кнопку «Домой» на пульте."
            )
        }
    }

    suspend fun restoreStockLauncherOnly(): Boolean {
        VoiceButtonService.allowStockHomeTemporarily(context, 120_000L)
        VoiceButtonService.setHomeOverrideEnabled(context, false)

        val probe = executeShell("echo adb_ok")
        if (probe.isFailure || !probe.getOrDefault("").contains("adb_ok")) {
            return false
        }

        restoreStockHomeLaunchers()
        executeShell("cmd role remove-role-holder --user 0 android.app.role.HOME ${context.packageName}")
        executeShell("cmd role remove-role-holder android.app.role.HOME ${context.packageName}")
        if (DeviceQuirks.isQuirkActive(context, DeviceQuirks.QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY) ||
            DeviceQuirks.isQuirkActive(context, DeviceQuirks.QUIRK_XIAOMI_TV_A2_P1_BLE_MIC)
        ) {
            val katnissVis = "com.google.android.katniss/.search.serviceapi.KatnissVoiceInteractionService"
            executeShell("settings put secure assistant $katnissVis")
            executeShell("settings put secure voice_interaction_service $katnissVis")
        }

        when {
            isPackageInstalled("com.google.android.apps.tv.launcherx") -> {
                executeShell("cmd package set-home-activity --user 0 com.google.android.apps.tv.launcherx/.home.HomeActivity")
                executeShell("cmd role add-role-holder --user 0 android.app.role.HOME com.google.android.apps.tv.launcherx")
            }
            isPackageInstalled("com.mitv.tvhome.atv") -> {
                executeShell("cmd package set-home-activity --user 0 com.mitv.tvhome.atv/.MainActivity")
                executeShell("cmd role add-role-holder --user 0 android.app.role.HOME com.mitv.tvhome.atv")
            }
            isPackageInstalled("com.google.android.tvlauncher") -> {
                executeShell("cmd package set-home-activity --user 0 com.google.android.tvlauncher/.MainActivity")
                executeShell("cmd role add-role-holder --user 0 android.app.role.HOME com.google.android.tvlauncher")
            }
        }
        return true
    }

    suspend fun runOneClickSetup(): String {
        val log = StringBuilder()

        val allPackagesSnapshot = executeShell("pm list packages").getOrNull()
            ?: return "❌ Нет доступа к Self-ADB.\nВключите «Отладку по USB» в настройках для разработчиков на ТВ и разрешите подключение на экране!"

        if (!baselinePackagesFile.exists()) {
            baselinePackagesFile.writeText(allPackagesSnapshot)
        }

        val activePackages = executeShell("pm list packages -e").getOrDefault(allPackagesSnapshot)

        ensureCoreServicesEnabled()

        val backupFile = File(context.filesDir, "backup_packages.txt")
        if (!backupFile.exists()) {
            backupFile.writeText(activePackages)
        }

        val safeBloatPackages = listOf(
            "com.google.android.gms.ads.identifier",
            "com.google.android.feedback",
            "com.android.providers.partnerbookmarks",
            "com.miui.systemAdSolution"
        )
        for (pkg in safeBloatPackages) {
            if (!coreSystemServices.contains(pkg) && activePackages.contains(pkg)) {
                executeShell("pm disable-user --user 0 $pkg")
            }
        }

        executeShell("settings put global window_animation_scale 0.5")
        executeShell("settings put global transition_animation_scale 0.5")
        executeShell("settings put global animator_duration_scale 0.5")
        log.append("⚡ Анимации ускорены (2x), безопасная очистка выполнена.\n")

        resolveGithubApkUrl("yuliskov/SmartTube", "stable")?.let {
            downloadAndInstallApk("SmartTube", "smarttube", "org.smarttube.stable", it, log)
        }
        resolveGithubApkUrl("lampa-app/LAMPA")?.let {
            downloadAndInstallApk("Lampa", "lampa", "top.rootu.lampa", it, log)
        }
        resolveGithubApkUrl("YouROK/TorrServe", "MatriX")?.let {
            downloadAndInstallApk("TorrServe MatriX", "torrserve", "ru.yourok.torrserve", it, log)
        }
        resolveGithubApkUrl("nova-video-player/aos-AVP")?.let {
            downloadAndInstallApk("Nova Video Player", "nova", "org.courville.nova", it, log)
        }
        resolveGithubApkUrl("oxyroid/M3U-Android")?.let {
            downloadAndInstallApk("IPTV Player (M3U)", "iptv", "com.m3u.androidApp", it, log)
        }

        try {
            val conn = (URL("https://iptv-org.github.io/iptv/countries/ua.m3u").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
            }
            if (conn.responseCode == 200) {
                val bytes = conn.inputStream.use { it.readBytes() }
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                executeShell("echo \"$b64\" | base64 -d > /sdcard/Download/iptv_channels.m3u")
                log.append("📺 IPTV-плейлист сохранён в Download/iptv_channels.m3u.\n")
            }
        } catch (_: Exception) {
        }

        val (_, launcherRes) = setAsDefaultLauncher()
        log.append("$launcherRes\n")

        return log.toString()
    }

    suspend fun restoreAll(): String {
        val log = StringBuilder()

        ensureCoreServicesEnabled()
        restoreStockHomeLaunchers()

        val serviceComponent = "${context.packageName}/.VoiceButtonService"
        val currentAcc = executeShell("settings get secure enabled_accessibility_services").getOrDefault("")
        if (currentAcc.contains(serviceComponent)) {
            val cleaned = currentAcc.split(":")
                .filter { it.isNotBlank() && it != serviceComponent }
                .joinToString(":")
            if (cleaned.isEmpty()) {
                executeShell("settings delete secure enabled_accessibility_services")
            } else {
                executeShell("settings put secure enabled_accessibility_services $cleaned")
            }
        }

        executeShell("settings delete secure assistant")
        executeShell("cmd role remove-role-holder android.app.role.ASSISTANT ${context.packageName}")

        val backupFile = File(context.filesDir, "backup_packages.txt")
        var restored = 0
        if (backupFile.exists()) {
            for (line in backupFile.readLines()) {
                val pkg = line.removePrefix("package:").trim()
                if (pkg.isNotEmpty()) {
                    executeShell("pm enable $pkg")
                    restored++
                }
            }
            backupFile.delete()
        }

        executeShell("cmd role remove-role-holder android.app.role.HOME ${context.packageName}")
        if (isPackageInstalled("com.google.android.apps.tv.launcherx")) {
            executeShell("cmd package set-home-activity com.google.android.apps.tv.launcherx/.home.HomeActivity")
            executeShell("cmd role add-role-holder android.app.role.HOME com.google.android.apps.tv.launcherx")
        } else if (isPackageInstalled("com.mitv.tvhome.atv")) {
            executeShell("cmd package set-home-activity com.mitv.tvhome.atv/.MainActivity")
            executeShell("cmd role add-role-holder android.app.role.HOME com.mitv.tvhome.atv")
        } else if (isPackageInstalled("com.google.android.tvlauncher")) {
            executeShell("cmd package set-home-activity com.google.android.tvlauncher/.MainActivity")
            executeShell("cmd role add-role-holder android.app.role.HOME com.google.android.tvlauncher")
        }

        val baselinePackages = loadBaselinePackages()
        val registeredPackages = if (installedLogFile.exists()) {
            installedLogFile.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        } else {
            emptySet()
        }

        val candidatesToUninstall = mutableSetOf<String>()
        candidatesToUninstall.addAll(registeredPackages)

        for ((_, editions) in tunerAppFamilies) {
            if (editions.any { registeredPackages.contains(it) }) {
                candidatesToUninstall.addAll(editions)
            }
        }

        if (baselinePackages.isNotEmpty()) {
            for ((_, editions) in tunerAppFamilies) {
                for (pkg in editions) {
                    if (!baselinePackages.contains(pkg)) {
                        candidatesToUninstall.add(pkg)
                    }
                }
            }
        }

        var removedApps = 0
        for (pkg in candidatesToUninstall) {
            if (pkg == context.packageName) continue
            if (coreSystemServices.contains(pkg)) continue
            if (stockHomeLaunchers.contains(pkg)) continue
            if (baselinePackages.contains(pkg)) continue

            if (isPackageInstalled(pkg)) {
                val res = executeShell("pm uninstall $pkg").getOrDefault("")
                if (res.contains("Success", ignoreCase = true)) {
                    removedApps++
                }
            }
        }

        if (installedLogFile.exists()) installedLogFile.delete()
        if (baselinePackagesFile.exists()) baselinePackagesFile.delete()

        executeShell("rm -f /sdcard/Download/iptv_channels.m3u")
        executeShell("settings put global window_animation_scale 1.0")
        executeShell("settings put global transition_animation_scale 1.0")
        executeShell("settings put global animator_duration_scale 1.0")

        log.append("✅ Полный откат выполнен:\n")
        log.append("• Восстановлено системных пакетов: $restored\n")
        log.append("• Удалено программ тюнера (во всех редакциях): $removedApps\n")
        log.append("• Ваши программы, стоявшие до запуска утилиты, сохранены.\n")
        log.append("• Возвращён первоначальный рабочий стол Android TV.\n\n")
        log.append("Нажмите кнопку «Домой» на пульте, чтобы выйти в стандартное меню ТВ.")

        return log.toString()
    }

    // ==================== OTA-АВТООБНОВЛЕНИЕ NEW SMART С GITHUB ====================

    fun getInstalledVersionName(): String {
        return runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName?.trim()
        }.getOrNull().orEmpty().ifBlank { "1.0" }
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return Regex("\\d+").findAll(cleaned).mapNotNull { it.value.toIntOrNull() }.toList()
    }

    private fun isVersionNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseVersionParts(remoteVersion)
        val currentParts = parseVersionParts(currentVersion)
        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    suspend fun checkSelfUpdateFromGithub(): SelfUpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getInstalledVersionName()

        // 1. Сначала пробуем умный ota_manifest.json (каналы stable + точечные device_hotfixes для конкретной модели)
        val manifest = runCatching { OtaManifestManager.fetchManifestSync(context) }.getOrNull()
        if (manifest != null) {
            val identity = DeviceIdentity.fromCurrentDevice(context)
            val best = OtaManifestManager.resolveBestUpdate(
                identity = identity,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = currentVersion,
                manifest = manifest
            )
            if (best != null) {
                return@withContext SelfUpdateCheckResult(
                    reachable = true,
                    hasUpdate = true,
                    currentVersion = currentVersion,
                    latestTag = best.tag,
                    downloadUrl = best.apkUrl,
                    releaseNotes = best.notes,
                    isDeviceHotfix = best.isDeviceHotfix,
                    hotfixId = best.hotfixId,
                    verifyProbe = best.verifyProbe
                )
            }
            val latestStableTag = manifest.stable?.tag?.ifBlank { "v$currentVersion" } ?: "v$currentVersion"
            return@withContext SelfUpdateCheckResult(
                reachable = true,
                hasUpdate = false,
                currentVersion = currentVersion,
                latestTag = latestStableTag,
                downloadUrl = manifest.stable?.apkUrl
            )
        }

        // 2. Фоллбэк на классический GitHub Releases /latest, если ota_manifest.json ещё не опубликован
        try {
            val apiUrl = URL("https://api.github.com/repos/$SELF_UPDATE_GITHUB_REPO/releases/latest")
            val conn = (apiUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SmartTVTuner-Android/$currentVersion")
                connectTimeout = 10_000
                readTimeout = 12_000
            }
            val code = conn.responseCode
            if (code != 200) {
                conn.disconnect()
                return@withContext SelfUpdateCheckResult(
                    reachable = false,
                    hasUpdate = false,
                    currentVersion = currentVersion,
                    latestTag = "",
                    downloadUrl = null
                )
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val notes = json.optString("body", "").trim()
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                        if (name.contains("New_Smart", ignoreCase = true)) break
                    }
                }
            }
            val resolvedUrl = apkUrl ?: SELF_UPDATE_FALLBACK_URL
            val hasNewer = tagName.isNotBlank() && isVersionNewer(tagName, currentVersion)
            SelfUpdateCheckResult(
                reachable = true,
                hasUpdate = hasNewer,
                currentVersion = currentVersion,
                latestTag = tagName.ifBlank { "v$currentVersion" },
                downloadUrl = resolvedUrl,
                releaseNotes = notes
            )
        } catch (_: Exception) {
            SelfUpdateCheckResult(
                reachable = false,
                hasUpdate = false,
                currentVersion = currentVersion,
                latestTag = "",
                downloadUrl = null
            )
        }
    }

    suspend fun downloadAndInstallSelfUpdate(
        downloadUrl: String,
        targetTag: String,
        onStage: ((String) -> Unit)? = null
    ): Pair<ApkInstallOutcome, String> = apkInstallMutex.withLock {
        withContext(Dispatchers.IO) {
            val apkDir = File(context.cacheDir, "apks").apply { mkdirs() }
            cleanupStaleApkFiles(apkDir)
            ensureEnoughSpaceForDownload(apkDir)

            val tempFile = File(apkDir, "New_Smart_update.apk")
            val partFile = File(apkDir, "New_Smart_update.apk.part")
            if (partFile.exists()) runCatching { partFile.delete() }

            var keepForSystemInstaller = false
            try {
                onStage?.invoke("⬇️ Скачиваю New Smart $targetTag...")

                var currentUrl = downloadUrl
                var redirects = 0
                var conn: HttpURLConnection
                while (true) {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "SmartTVTuner-Android")
                        connectTimeout = 15_000
                        readTimeout = 25_000
                    }
                    val code = conn.responseCode
                    if (code in 301..308 && redirects < 6) {
                        val nextUrl = conn.getHeaderField("Location")
                        conn.disconnect()
                        if (nextUrl.isNullOrBlank()) break
                        currentUrl = nextUrl
                        redirects++
                    } else {
                        break
                    }
                }

                if (conn.responseCode != 200) {
                    val code = conn.responseCode
                    conn.disconnect()
                    return@withContext ApkInstallOutcome.FAILED to "Не удалось скачать обновление (HTTP $code)"
                }

                val deadlineMs = System.currentTimeMillis() + 90_000L
                try {
                    conn.inputStream.use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                if (System.currentTimeMillis() > deadlineMs) {
                                    throw TimeoutException("Таймаут скачивания обновления")
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                            }
                            output.flush()
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                if (!partFile.exists() || partFile.length() < 512 * 1024L) {
                    return@withContext ApkInstallOutcome.FAILED to "Скачанный APK обновления повреждён"
                }
                if (tempFile.exists()) runCatching { tempFile.delete() }
                if (!partFile.renameTo(tempFile)) {
                    partFile.copyTo(tempFile, overwrite = true)
                    runCatching { partFile.delete() }
                }

                val sizeMb = ((tempFile.length() / (1024.0 * 1024.0)) * 10).toInt() / 10.0
                onStage?.invoke("📦 Устанавливаю New Smart $targetTag ($sizeMb МБ)...")

                // 1. На Android TV с локальным ADB пробуем тихое обновление (dadb.push -> pm install -r -g)
                val profile = TvPlatformDetector.detect(context)
                if (!profile.useZeroAdbMode && isLocalAdbUsable()) {
                    val probe = executeShell("echo adb_ok", timeoutMs = 4_000L)
                    if (probe.isSuccess && probe.getOrDefault("").contains("adb_ok")) {
                        val remotePath = "/data/local/tmp/new_smart_ota_${System.currentTimeMillis()}.apk"
                        val out = runDadbWithTimeout(timeoutMs = 55_000L) { dadb ->
                            try {
                                dadb.push(tempFile, remotePath)
                                var res = dadb.shell("pm install -r -g \"$remotePath\"").allOutput.trim()
                                if (!res.contains("Success", ignoreCase = true) &&
                                    (res.contains("Unknown option", ignoreCase = true) || res.contains("Error: unknown", ignoreCase = true))
                                ) {
                                    res = dadb.shell("pm install -r \"$remotePath\"").allOutput.trim()
                                }
                                res
                            } finally {
                                runCatching { dadb.shell("rm -f \"$remotePath\"") }
                            }
                        }.getOrDefault("")

                        if (out.contains("Success", ignoreCase = true)) {
                            return@withContext ApkInstallOutcome.INSTALLED_SILENTLY to "✓ New Smart обновлён до $targetTag"
                        }
                        if (out.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE", ignoreCase = true)) {
                            return@withContext ApkInstallOutcome.SIGNATURE_MISMATCH to
                                "Другая подпись APK — удалите старую версию и установите $targetTag заново"
                        }
                    }
                }

                // 2. На Google TV (Zero-ADB) и при недоступном ADB — системный установщик через FileProvider
                keepForSystemInstaller = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    if (isLocalAdbUsable()) {
                        executeShell("appops set ${context.packageName} REQUEST_INSTALL_PACKAGES allow", timeoutMs = 4_000L)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    !context.packageManager.canRequestPackageInstalls() &&
                    unknownSourcesPromptedApps.add(context.packageName)
                ) {
                    pendingSystemInstall = PendingSystemInstall(
                        apkFile = tempFile,
                        appTitle = "New Smart $targetTag",
                        packageName = context.packageName
                    )
                    VoiceButtonService.allowStockHomeTemporarily(context, 45_000L)
                    val permIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val canOpenPerm = runCatching {
                        permIntent.resolveActivity(context.packageManager) != null
                    }.getOrDefault(false)
                    if (canOpenPerm) {
                        withContext(Dispatchers.Main) {
                            context.startActivity(permIntent)
                        }
                        return@withContext ApkInstallOutcome.NEEDS_UNKNOWN_SOURCES_PERMISSION to
                            "Включите «New Smart» в списке и нажмите НАЗАД — обновление продолжится автоматически!"
                    }
                }

                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    tempFile
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                withContext(Dispatchers.Main) {
                    context.startActivity(installIntent)
                }
                ApkInstallOutcome.OPENED_SYSTEM_INSTALLER to "Подтвердите обновление New Smart $targetTag"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ApkInstallOutcome.FAILED to "Не удалось установить обновление: ${e.message ?: "ошибка сети"}"
            } finally {
                if (partFile.exists()) runCatching { partFile.delete() }
                if (!keepForSystemInstaller && tempFile.exists()) runCatching { tempFile.delete() }
            }
        }
    }

    // ==================== АВТОСИНХРОНИЗАЦИЯ НАСТРОЕК И ПЛАГИНОВ LAMPA С GITHUB ====================

    private fun fetchSmallTextUrl(urlStr: String, timeoutMs: Int = 10_000): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "SmartTVTuner-Android")
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun writeLampaBackupViaMediaStoreOrDirect(fileName: String, content: String): Boolean {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val writtenMediaStore = runCatching {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri("external")
                val relPath = "${Environment.DIRECTORY_DOCUMENTS}/LAMPA/"
                // Удаляем старый файл с тем же именем, чтобы не плодить копии (1)
                resolver.delete(
                    collection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                    arrayOf(relPath, fileName)
                )
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
                val uri = resolver.insert(collection, values) ?: return@runCatching false
                resolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: return@runCatching false
                true
            }.getOrDefault(false)
            if (writtenMediaStore) return true
        }

        // Прямая запись для Android 6–10 (и если разрешён доступ к Documents/LAMPA)
        return runCatching {
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            val lampaDir = File(docsDir, "LAMPA").apply { mkdirs() }
            File(lampaDir, fileName).writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    /**
     * Скачивает эталонные настройки и плагины Lampa (`settings.backup` + `storage.backup`) с GitHub
     * (`Wladawa/new-smart-tv/lampa_backup/`), адаптирует под установленный плеер на устройстве,
     * сохраняет в `/sdcard/Documents/LAMPA/` и (если доступен локальный ADB и `autoRestoreInLampa = true`)
     * автоматически применяет их прямо внутри Lampa.
     */
    suspend fun syncLampaPresetFromGithub(
        autoRestoreInLampa: Boolean,
        force: Boolean = false,
        onStage: ((String) -> Unit)? = null
    ): Pair<LampaPresetOutcome, String> = withContext(Dispatchers.IO) {
        val lampaPkg = isAnyEditionInstalled(tunerAppFamilies["lampa"] ?: listOf("top.rootu.lampa"))
            ?: return@withContext LampaPresetOutcome.LAMPA_NOT_INSTALLED to "LAMPA ещё не установлена"

        val presetPrefs = context.getSharedPreferences(PREFS_LAMPA_PRESET, Context.MODE_PRIVATE)
        val remoteVersion = fetchSmallTextUrl("$LAMPA_PRESET_BASE_URL/version.txt")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it.length < 40 }
            ?: return@withContext LampaPresetOutcome.FAILED to "Не удалось проверить пресет Lampa на GitHub"

        val appliedVersion = presetPrefs.getString(KEY_APPLIED_LAMPA_PRESET_VER, "").orEmpty()
        if (!force && appliedVersion == remoteVersion) {
            return@withContext LampaPresetOutcome.ALREADY_UP_TO_DATE to "✓ Пресет Lampa ($remoteVersion) уже актуален"
        }

        onStage?.invoke("⬇️ Скачиваю настройки и плагины Lampa...")
        val rawSettings = fetchSmallTextUrl("$LAMPA_PRESET_BASE_URL/settings.backup")
        val rawStorage = fetchSmallTextUrl("$LAMPA_PRESET_BASE_URL/storage.backup")
        if (rawSettings.isNullOrBlank() || !rawSettings.contains("<map>") ||
            rawStorage.isNullOrBlank() || !rawStorage.contains("<map>")
        ) {
            return@withContext LampaPresetOutcome.FAILED to "Не удалось скачать файлы пресета Lampa"
        }

        // Умная адаптация: если Vimu Player не установлен на этом ТВ, убираем его из settings.backup,
        // чтобы Lampa автоматически использовала встроенный/системный плеер.
        val adaptedSettings = if (!isPackageInstalled("net.gtvbox.videoplayer")) {
            rawSettings.replace(Regex("""\s*<string name="player">net\.gtvbox\.videoplayer</string>"""), "")
        } else {
            rawSettings
        }
        // Гарантируем связку Lampa -> локальный TorrServe (http://127.0.0.1:8090), если поле пустое
        val adaptedStorage = CoreStackBootstrapManager.ensureLampaStorageTorrServeUrl(rawStorage)

        val tmpDir = File(context.cacheDir, "lampa_preset").apply { mkdirs() }
        val localSettings = File(tmpDir, "settings.backup").apply { writeText(adaptedSettings, Charsets.UTF_8) }
        val localStorage = File(tmpDir, "storage.backup").apply { writeText(adaptedStorage, Charsets.UTF_8) }

        var savedOnDevice = false
        var adbReady = false

        val profile = TvPlatformDetector.detect(context)
        if (!profile.useZeroAdbMode && isLocalAdbUsable()) {
            val probe = executeShell("echo adb_ok", timeoutMs = 4_000L)
            if (probe.isSuccess && probe.getOrDefault("").contains("adb_ok")) {
                adbReady = true
                val pushed = runDadbWithTimeout(timeoutMs = 25_000L) { dadb ->
                    dadb.shell("mkdir -p /sdcard/Documents/LAMPA /sdcard/LAMPA")
                    dadb.push(localSettings, "/sdcard/Documents/LAMPA/settings.backup")
                    dadb.push(localStorage, "/sdcard/Documents/LAMPA/storage.backup")
                    dadb.push(localSettings, "/sdcard/LAMPA/settings.backup")
                    dadb.push(localStorage, "/sdcard/LAMPA/storage.backup")
                    dadb.shell("pm grant $lampaPkg android.permission.READ_EXTERNAL_STORAGE")
                    dadb.shell("pm grant $lampaPkg android.permission.WRITE_EXTERNAL_STORAGE")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        dadb.shell("appops set $lampaPkg MANAGE_EXTERNAL_STORAGE allow")
                    }
                    true
                }.getOrDefault(false)
                if (pushed) savedOnDevice = true
            }
        }

        if (!savedOnDevice) {
            val ok1 = writeLampaBackupViaMediaStoreOrDirect("settings.backup", adaptedSettings)
            val ok2 = writeLampaBackupViaMediaStoreOrDirect("storage.backup", adaptedStorage)
            savedOnDevice = ok1 && ok2
        }

        if (!savedOnDevice) {
            return@withContext LampaPresetOutcome.FAILED to "Не удалось сохранить пресет в Documents/LAMPA"
        }

        // Если нужно только положить файлы (тихая фоновая синхронизация без прерывания просмотра) или нет ADB
        if (!autoRestoreInLampa || !adbReady) {
            presetPrefs.edit().putString(KEY_APPLIED_LAMPA_PRESET_VER, remoteVersion).apply()
            return@withContext LampaPresetOutcome.SAVED_FOR_MANUAL_RESTORE to
                "✓ Пресет Lampa сохранён в Documents/LAMPA (в Lampa: удерживайте BACK → Резервирование → Восстановить настройки Lampa)"
        }

        // Автоматическое применение внутри Rootu Lampa через локальный ADB
        onStage?.invoke("⚙️ Применяю плагины и настройки в Lampa...")
        val appliedViaAdb = runCatching {
            executeShell("am start -n $lampaPkg/.MainActivity", timeoutMs = 8_000L)
            delay(5_500L)
            // 1. Открываем родное меню Lampa (долгое BACK) -> Резервирование и восстановление (пункт 3) -> Восстановить настройки Lampa (пункт 2)
            executeShell(
                "input keyevent --longpress 4 && sleep 1.4 && " +
                    "input keyevent 20 && sleep 0.2 && input keyevent 20 && sleep 0.2 && input keyevent 20 && sleep 0.2 && " +
                    "input keyevent 23 && sleep 1.2 && " +
                    "input keyevent 20 && sleep 0.2 && input keyevent 20 && sleep 0.2 && " +
                    "input keyevent 23",
                timeoutMs = 20_000L
            )
            delay(3_500L)
            // 2. Применяем настройки Android-оболочки (settings.backup: URL, язык, источник TMDB)
            executeShell(
                "input keyevent --longpress 4 && sleep 1.4 && " +
                    "input keyevent 20 && sleep 0.2 && input keyevent 20 && sleep 0.2 && input keyevent 20 && sleep 0.2 && " +
                    "input keyevent 23 && sleep 1.2 && " +
                    "input keyevent 20 && sleep 0.2 && " +
                    "input keyevent 23",
                timeoutMs = 20_000L
            )
            delay(2_000L)
            true
        }.getOrDefault(false)

        presetPrefs.edit().putString(KEY_APPLIED_LAMPA_PRESET_VER, remoteVersion).apply()
        if (appliedViaAdb) {
            LampaPresetOutcome.APPLIED_AUTOMATICALLY to "✓ Настройки и плагины Lampa ($remoteVersion) применены!"
        } else {
            LampaPresetOutcome.SAVED_FOR_MANUAL_RESTORE to
                "✓ Пресет сохранён в Documents/LAMPA — откройте в Lampa «Резервирование → Восстановить»"
        }
    }

    // ==================== АВТОПРОГРЕВ TORRSERVE (127.0.0.1:8090) ====================

    @Volatile
    private var lastTorrServeWarmAttemptMs: Long = 0L

    /**
     * Быстро проверяет доступность TorrServe на 127.0.0.1:8090 и, если сервер спит,
     * мягко пробуждает его фоновый сервис без перехвата фокуса экрана.
     */
    suspend fun ensureTorrServeRunning(): Boolean = withContext(Dispatchers.IO) {
        val torrPkg = isAnyEditionInstalled(
            tunerAppFamilies["torrserve"] ?: listOf("ru.yourok.torrserve")
        ) ?: return@withContext false

        // Заодно 1 раз за сессию выдаём TorrServe и медиа-приложениям право установки обновлений (через локальный ADB)
        ensureKnownMediaAppsCanInstallViaAdb()

        // 1. Быстрый локальный пинг (350 мс)
        val alreadyAlive = runCatching {
            val conn = (URL("http://127.0.0.1:8090/echo").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 350
                readTimeout = 350
            }
            try {
                conn.responseCode in 200..399
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
        if (alreadyAlive) return@withContext true

        val now = System.currentTimeMillis()
        if (now - lastTorrServeWarmAttemptMs < 15_000L) return@withContext false
        lastTorrServeWarmAttemptMs = now

        // 2. Пробуждаем фоновый сервис TorrServe (сначала через локальный ADB, если доступен)
        val serviceCandidates = listOf(
            "$torrPkg/.server.local.services.GlobalTorrServeService",
            "$torrPkg/ru.yourok.torrserve.server.local.services.GlobalTorrServeService"
        )
        if (isLocalAdbUsable()) {
            for (comp in serviceCandidates) {
                val cmd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    "am start-foreground-service -n $comp"
                } else {
                    "am startservice -n $comp"
                }
                val out = executeShell(cmd, timeoutMs = 4_000L).getOrDefault("")
                if (out.contains("Starting service", ignoreCase = true) && !out.contains("Error", ignoreCase = true)) {
                    return@withContext true
                }
            }
        }

        // 3. Безопасный нативный фоллбэк без ADB (если сервис экспортирован)
        for (comp in serviceCandidates) {
            val started = runCatching {
                val parts = comp.split("/")
                val svcIntent = Intent().setClassName(
                    parts[0],
                    if (parts[1].startsWith(".")) parts[0] + parts[1] else parts[1]
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(svcIntent)
                } else {
                    context.startService(svcIntent)
                }
                true
            }.getOrDefault(false)
            if (started) return@withContext true
        }
        false
    }
}

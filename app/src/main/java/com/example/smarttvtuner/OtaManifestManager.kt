package com.example.smarttvtuner

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale

/**
 * Умный манифест OTA-обновлений (`ota_manifest.json`) с поддержкой каналов:
 * - `stable`: стабильный релиз для всех устройств.
 * - `device_hotfixes`: точечные патчи (`prerelease`) ТОЛЬКО для конкретных моделей/API,
 *   от которых поступил отчёт о неисправности — без риска затронуть остальные исправные ТВ.
 *
 * Безопасность:
 * - Разрешены только HTTPS-ссылки строго с доменов GitHub для репозитория `Wladawa/new-smart-tv`.
 * - Пустые `DeviceMatcher` без ограничений отклоняются (защита от случайной глобальной раздачи хотфикса).
 * - Поддерживается проверка HMAC-SHA256 подписи манифеста.
 */
object OtaManifestManager {

    private const val TAG = "OTA_MANIFEST"
    const val DEFAULT_MANIFEST_URL =
        "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/ota_manifest.json"

    private const val PREFS_NAME = "ota_manifest_prefs"
    private const val KEY_PENDING_HOTFIX_ID = "pending_verify_hotfix_id"
    private const val KEY_PENDING_HOTFIX_TAG = "pending_verify_hotfix_tag"
    private const val KEY_PENDING_HOTFIX_PROBE = "pending_verify_hotfix_probe"
    private const val KEY_PENDING_HOTFIX_TS = "pending_verify_hotfix_ts"
    private const val MAX_MANIFEST_BYTES = 64 * 1024

    private val ALLOWED_APK_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com"
    )

    data class OtaReleaseEntry(
        val tag: String,
        val versionCode: Int,
        val apkUrl: String,
        val notes: String = "",
        val isDeviceHotfix: Boolean = false,
        val hotfixId: String = "",
        val verifyProbe: String = ""
    )

    data class DeviceHotfixRule(
        val id: String,
        val matchers: List<DeviceMatcher>,
        val tag: String,
        val versionCode: Int,
        val apkUrl: String,
        val notes: String = "",
        val verifyProbe: String = ""
    ) {
        fun matches(identity: DeviceIdentity): Boolean = matchers.any { it.matches(identity) }
    }

    data class OtaManifest(
        val schemaVersion: Int,
        val updatedUtc: String,
        val stable: OtaReleaseEntry?,
        val deviceHotfixes: List<DeviceHotfixRule>
    )

    data class PendingHotfixVerification(
        val hotfixId: String,
        val targetTag: String,
        val verifyProbe: String,
        val recordedAtMs: Long
    )

    // ==================== Pure Logic (JVM unit-testable) ====================

    fun isAllowedApkUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val path = uri.path.orEmpty()
            if (host !in ALLOWED_APK_HOSTS) return false
            if (host == "github.com" || host == "raw.githubusercontent.com") {
                path.startsWith("/Wladawa/new-smart-tv/", ignoreCase = true)
            } else {
                true
            }
        }.getOrDefault(false)
    }

    fun computeSignatureHex(rawJson: String, secret: String): String {
        val canonical = RemoteQuirksManager.canonicalBodyForSigning(rawJson)
        return DiagnosticsSanitizer.hmacSha256Hex("ota_manifest", canonical, secret)
    }

    fun verifySignature(
        rawJson: String,
        secret: String,
        requireSignature: Boolean = false
    ): Boolean {
        if (secret.isBlank()) return true
        val parsed = RemoteQuirksManager.parseJsonObject(rawJson) ?: return false
        val sig = (parsed["signature"] as? String)?.trim().orEmpty()
        if (sig.isEmpty()) return !requireSignature
        val expected = computeSignatureHex(rawJson, secret)
        if (expected.isEmpty() || expected.length != sig.length) return false
        var diff = 0
        for (i in expected.indices) {
            diff = diff or (expected[i].lowercaseChar().code xor sig[i].lowercaseChar().code)
        }
        return diff == 0
    }

    fun parseManifestJson(rawJson: String): OtaManifest? {
        val root = RemoteQuirksManager.parseJsonObject(rawJson) ?: return null
        val schema = (root["schema"] as? Number)?.toInt() ?: 1
        if (schema !in 1..2) return null
        val updatedUtc = (root["updated_utc"] as? String).orEmpty().take(48)

        val stableObj = root["stable"] as? Map<*, *>
        val stable = stableObj?.let { obj ->
            val tag = (obj["tag"] as? String)?.trim().orEmpty()
            val code = (obj["versionCode"] as? Number)?.toInt() ?: 0
            val url = (obj["apkUrl"] as? String)?.trim().orEmpty()
            val notes = (obj["notes"] as? String)?.trim().orEmpty()
            if (tag.isNotEmpty() && isAllowedApkUrl(url)) {
                OtaReleaseEntry(
                    tag = tag,
                    versionCode = code,
                    apkUrl = url,
                    notes = notes,
                    isDeviceHotfix = false
                )
            } else {
                null
            }
        }

        val rawHotfixes = root["device_hotfixes"] as? List<*> ?: emptyList<Any?>()
        val hotfixes = mutableListOf<DeviceHotfixRule>()
        for (entry in rawHotfixes) {
            val obj = entry as? Map<*, *> ?: continue
            val enabled = (obj["enabled"] as? Boolean) ?: true
            if (!enabled) continue

            val id = (obj["id"] as? String)?.trim().orEmpty()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "")
                .take(48)
            val tag = (obj["tag"] as? String)?.trim().orEmpty()
            val code = (obj["versionCode"] as? Number)?.toInt() ?: 0
            val url = (obj["apkUrl"] as? String)?.trim().orEmpty()
            val notes = (obj["notes"] as? String)?.trim().orEmpty()
            val verifyProbe = (obj["verify_probe"] as? String)?.trim().orEmpty()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "")
                .take(32)
            if (id.isEmpty() || tag.isEmpty() || code <= 0 || !isAllowedApkUrl(url)) continue

            val rawMatchers = obj["matchers"] as? List<*> ?: continue
            val matchers = rawMatchers.mapNotNull { mAny ->
                val mObj = mAny as? Map<*, *> ?: return@mapNotNull null
                val osStr = (mObj["osKind"] as? String)?.trim()?.uppercase(Locale.US)
                val osKind = osStr?.let { name -> TvOsKind.entries.firstOrNull { it.name == name } }
                val matcher = DeviceMatcher(
                    manufacturerContains = (mObj["manufacturerContains"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                    modelContains = (mObj["modelContains"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                    deviceExact = (mObj["deviceExact"] as? String)?.trim()?.takeIf { it.isNotEmpty() },
                    minApi = (mObj["minApi"] as? Number)?.toInt(),
                    maxApi = (mObj["maxApi"] as? Number)?.toInt(),
                    osKind = osKind
                )
                matcher.takeIf { it.hasAnyConstraint() }
            }
            if (matchers.isEmpty()) continue

            hotfixes.add(
                DeviceHotfixRule(
                    id = id,
                    matchers = matchers,
                    tag = tag,
                    versionCode = code,
                    apkUrl = url,
                    notes = notes,
                    verifyProbe = verifyProbe
                )
            )
        }

        if (stable == null && hotfixes.isEmpty()) return null
        return OtaManifest(
            schemaVersion = schema,
            updatedUtc = updatedUtc,
            stable = stable,
            deviceHotfixes = hotfixes
        )
    }

    private fun parseNumericParts(version: String): List<Int> {
        val core = version.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        return Regex("\\d+").findAll(core).mapNotNull { it.value.toIntOrNull() }.toList()
    }

    fun isSemverNewer(remoteTag: String, currentVersionName: String): Boolean {
        val rParts = parseNumericParts(remoteTag)
        val cParts = parseNumericParts(currentVersionName)
        if (rParts.isEmpty()) return false
        val len = maxOf(rParts.size, cParts.size)
        for (i in 0 until len) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    /**
     * Выбирает наилучшее доступное обновление для конкретного устройства [identity]:
     * - Если есть целевой `deviceHotfix` с `versionCode > currentVersionCode`, он предлагается
     *   ТОЛЬКО совпадающим устройствам.
     * - Если `stable` имеет `versionCode >= hotfix.versionCode`, побеждает `stable`
     *   (промоушен проверенного хотфикса в общий стабильный релиз).
     */
    fun resolveBestUpdate(
        identity: DeviceIdentity,
        currentVersionCode: Int,
        currentVersionName: String,
        manifest: OtaManifest
    ): OtaReleaseEntry? {
        val matchingHotfix = manifest.deviceHotfixes
            .filter { it.matches(identity) && it.versionCode > currentVersionCode }
            .maxByOrNull { it.versionCode }
            ?.let { hf ->
                OtaReleaseEntry(
                    tag = hf.tag,
                    versionCode = hf.versionCode,
                    apkUrl = hf.apkUrl,
                    notes = hf.notes,
                    isDeviceHotfix = true,
                    hotfixId = hf.id,
                    verifyProbe = hf.verifyProbe
                )
            }

        val stableCandidate = manifest.stable?.takeIf { st ->
            if (st.versionCode > 0) {
                st.versionCode > currentVersionCode
            } else {
                isSemverNewer(st.tag, currentVersionName)
            }
        }

        return when {
            matchingHotfix != null && stableCandidate != null -> {
                if (stableCandidate.versionCode >= matchingHotfix.versionCode) {
                    stableCandidate
                } else {
                    matchingHotfix
                }
            }
            matchingHotfix != null -> matchingHotfix
            else -> stableCandidate
        }
    }

    // ==================== Runtime Fetch & Verification Bookmark ====================

    fun fetchManifestSync(context: Context): OtaManifest? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(DEFAULT_MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "NewSmartTV/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { input ->
                val buf = ByteArray(4096)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_MANIFEST_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            val raw = bytes.toString(Charsets.UTF_8)
            val secret = DiagnosticsReporter.getAppSecret(context.applicationContext)
            if (!verifySignature(raw, secret, requireSignature = false)) {
                Log.w(TAG, "Rejected ota_manifest.json: invalid HMAC signature")
                return null
            }
            parseManifestJson(raw)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun recordPendingHotfixVerification(
        context: Context,
        hotfixId: String,
        targetTag: String,
        verifyProbe: String
    ) {
        if (hotfixId.isBlank()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_HOTFIX_ID, hotfixId)
            .putString(KEY_PENDING_HOTFIX_TAG, targetTag)
            .putString(KEY_PENDING_HOTFIX_PROBE, verifyProbe)
            .putLong(KEY_PENDING_HOTFIX_TS, System.currentTimeMillis())
            .apply()
    }

    fun getPendingHotfixVerification(context: Context): PendingHotfixVerification? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val id = prefs.getString(KEY_PENDING_HOTFIX_ID, "").orEmpty()
        if (id.isBlank()) return null
        return PendingHotfixVerification(
            hotfixId = id,
            targetTag = prefs.getString(KEY_PENDING_HOTFIX_TAG, "").orEmpty(),
            verifyProbe = prefs.getString(KEY_PENDING_HOTFIX_PROBE, "").orEmpty(),
            recordedAtMs = prefs.getLong(KEY_PENDING_HOTFIX_TS, 0L)
        )
    }

    fun clearPendingHotfixVerification(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_HOTFIX_ID)
            .remove(KEY_PENDING_HOTFIX_TAG)
            .remove(KEY_PENDING_HOTFIX_PROBE)
            .remove(KEY_PENDING_HOTFIX_TS)
            .apply()
    }
}

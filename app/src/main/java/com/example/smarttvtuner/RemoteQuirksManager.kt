package com.example.smarttvtuner

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Менеджер удалённых профилей устройств и диагностических зондов (`remote_quirks.json`).
 *
 * Зачем нужен:
 * - Позволяет точечно включать/выключать временные диагностические зонды (Wi-Fi, голос, установка APK, пульт)
 *   для конкретных моделей ТВ БЕЗ выпуска промежуточных APK.
 * - Позволяет безопасно подбирать параметры существующих квирков (задержка Katniss, фильтры Accessibility,
 *   поведение громкости/сна) по строгому белому списку полей без исполнения какого-либо кода.
 * - Поддерживает проверку HMAC-SHA256 подписи и кэширование в SharedPreferences для мгновенного старта офлайн.
 */
object RemoteQuirksManager {

    private const val TAG = "REMOTE_QUIRKS"
    const val DEFAULT_REMOTE_QUIRKS_URL =
        "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/remote_quirks.json"

    private const val PREFS_NAME = "remote_quirks_prefs"
    private const val KEY_CACHED_JSON = "cached_remote_quirks_json"
    private const val KEY_LAST_SYNC_MS = "last_remote_quirks_sync_ms"
    private const val SYNC_TTL_MS = 12L * 60L * 60L * 1000L // 12 часов
    private const val MAX_BODY_BYTES = 64 * 1024
    private const val MIN_KATNISS_DELAY_MS = 150L
    private const val MAX_KATNISS_DELAY_MS = 1200L

    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile
    private var cachedConfig: RemoteQuirksConfig? = null

    @Volatile
    private var cacheLoaded: Boolean = false

    data class RemoteProbeFlags(
        val wifiStartupProbe: Boolean? = null,
        val voiceOnboardingProbe: Boolean? = null,
        val installProbe: Boolean? = null,
        val remoteKeyProbe: Boolean? = null
    )

    data class RemoteQuirkOverride(
        val id: String,
        val matchers: List<DeviceMatcher>,
        val katnissReleaseDelayMs: Long? = null,
        val disableSetupWraithOnHomePin: Boolean? = null,
        val forceStreamMusicVolumeAdjust: Boolean? = null,
        val interceptBrandedGlobalKeyApps: Boolean? = null,
        val disableAutoPowerOffOnTvPanel: Boolean? = null,
        val preferIntentSpeechOnHyperOsTv: Boolean? = null,
        val bypassAccessibilityKeyFilterForRemote: Boolean? = null,
        val recoverAudioFocusAndBackoffInIptv: Boolean? = null,
        val probeFlags: RemoteProbeFlags = RemoteProbeFlags()
    ) {
        fun matches(identity: DeviceIdentity): Boolean = matchers.any { it.matches(identity) }
    }

    data class RemoteQuirksConfig(
        val schemaVersion: Int,
        val revision: Int,
        val updatedUtc: String,
        val signatureHex: String,
        val overrides: List<RemoteQuirkOverride>
    )

    // ==================== Pure Logic (JVM unit-testable) ====================

    /**
     * Проверяет HMAC-SHA256 подпись конфига, если задан [secret] и в файле присутствует поле `signature`
     * (или при [requireSignature] = true). Каноническая строка подписи:
     * `schemaVersion|revision|updatedUtc|id1,id2,...` — либо полный очищенный JSON без поля signature.
     * Для максимальной целостности подписываем весь JSON-текст с удалённой строкой `"signature": "..."`.
     */
    fun verifySignature(
        rawJson: String,
        secret: String,
        requireSignature: Boolean = false
    ): Boolean {
        if (secret.isBlank()) return true
        val parsed = parseJsonObject(rawJson) ?: return false
        val sig = (parsed["signature"] as? String)?.trim().orEmpty()
        if (sig.isEmpty()) {
            return !requireSignature
        }
        val canonical = canonicalBodyForSigning(rawJson)
        val expected = DiagnosticsSanitizer.hmacSha256Hex("remote_quirks", canonical, secret)
        if (expected.isEmpty() || expected.length != sig.length) return false
        var diff = 0
        for (i in expected.indices) {
            diff = diff or (expected[i].lowercaseChar().code xor sig[i].lowercaseChar().code)
        }
        return diff == 0
    }

    fun canonicalBodyForSigning(rawJson: String): String {
        val stripped = rawJson
            .replace(Regex(",?\\s*\"signature\"\\s*:\\s*\"[^\"]*\""), "")
            .replace(Regex("\\{\\s*,"), "{")
        return stripped.replace(Regex("\\s+"), " ").trim()
    }

    fun computeSignatureHex(rawJson: String, secret: String): String {
        val canonical = canonicalBodyForSigning(rawJson)
        return DiagnosticsSanitizer.hmacSha256Hex("remote_quirks", canonical, secret)
    }

    fun parseConfigJson(rawJson: String): RemoteQuirksConfig? {
        val root = parseJsonObject(rawJson) ?: return null
        val schema = (root["schema"] as? Number)?.toInt() ?: 1
        if (schema !in 1..2) return null
        val revision = (root["revision"] as? Number)?.toInt() ?: 0
        val updatedUtc = (root["updated_utc"] as? String).orEmpty().take(48)
        val signatureHex = (root["signature"] as? String).orEmpty().trim()

        val rawOverrides = root["overrides"] as? List<*> ?: emptyList<Any?>()
        val parsedOverrides = mutableListOf<RemoteQuirkOverride>()

        for (entry in rawOverrides) {
            val obj = entry as? Map<*, *> ?: continue
            val id = (obj["id"] as? String)?.trim().orEmpty()
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "")
                .take(48)
            if (id.isEmpty()) continue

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

            val quirksObj = obj["quirks"] as? Map<*, *>
            val probesObj = obj["probes"] as? Map<*, *>

            val katnissDelay = (quirksObj?.get("katnissReleaseDelayMs") as? Number)?.toLong()
                ?.coerceIn(MIN_KATNISS_DELAY_MS, MAX_KATNISS_DELAY_MS)

            parsedOverrides.add(
                RemoteQuirkOverride(
                    id = id,
                    matchers = matchers,
                    katnissReleaseDelayMs = katnissDelay,
                    disableSetupWraithOnHomePin = quirksObj?.get("disableSetupWraithOnHomePin") as? Boolean,
                    forceStreamMusicVolumeAdjust = quirksObj?.get("forceStreamMusicVolumeAdjust") as? Boolean,
                    interceptBrandedGlobalKeyApps = quirksObj?.get("interceptBrandedGlobalKeyApps") as? Boolean,
                    disableAutoPowerOffOnTvPanel = quirksObj?.get("disableAutoPowerOffOnTvPanel") as? Boolean,
                    preferIntentSpeechOnHyperOsTv = quirksObj?.get("preferIntentSpeechOnHyperOsTv") as? Boolean,
                    bypassAccessibilityKeyFilterForRemote = quirksObj?.get("bypassAccessibilityKeyFilterForRemote") as? Boolean,
                    recoverAudioFocusAndBackoffInIptv = quirksObj?.get("recoverAudioFocusAndBackoffInIptv") as? Boolean,
                    probeFlags = RemoteProbeFlags(
                        wifiStartupProbe = probesObj?.get("wifi_startup") as? Boolean,
                        voiceOnboardingProbe = probesObj?.get("voice_onboarding") as? Boolean,
                        installProbe = probesObj?.get("install") as? Boolean,
                        remoteKeyProbe = probesObj?.get("remote_key") as? Boolean
                    )
                )
            )
        }

        return RemoteQuirksConfig(
            schemaVersion = schema,
            revision = revision,
            updatedUtc = updatedUtc,
            signatureHex = signatureHex,
            overrides = parsedOverrides
        )
    }

    fun applyOverrides(
        base: DeviceQuirkProfile,
        identity: DeviceIdentity,
        config: RemoteQuirksConfig?
    ): DeviceQuirkProfile {
        if (config == null || config.overrides.isEmpty()) return base
        val matching = config.overrides.filter { it.matches(identity) }
        if (matching.isEmpty()) return base

        var merged = base
        val ids = base.activeQuirkIds.toMutableSet()
        for (ov in matching) {
            ids.add("remote:${ov.id}")
            merged = merged.copy(
                activeQuirkIds = ids,
                katnissReleaseDelayMs = ov.katnissReleaseDelayMs ?: merged.katnissReleaseDelayMs,
                disableSetupWraithOnHomePin = ov.disableSetupWraithOnHomePin ?: merged.disableSetupWraithOnHomePin,
                forceStreamMusicVolumeAdjust = ov.forceStreamMusicVolumeAdjust ?: merged.forceStreamMusicVolumeAdjust,
                interceptBrandedGlobalKeyApps = ov.interceptBrandedGlobalKeyApps ?: merged.interceptBrandedGlobalKeyApps,
                disableAutoPowerOffOnTvPanel = ov.disableAutoPowerOffOnTvPanel ?: merged.disableAutoPowerOffOnTvPanel,
                preferIntentSpeechOnHyperOsTv = ov.preferIntentSpeechOnHyperOsTv ?: merged.preferIntentSpeechOnHyperOsTv,
                bypassAccessibilityKeyFilterForRemote = ov.bypassAccessibilityKeyFilterForRemote ?: merged.bypassAccessibilityKeyFilterForRemote,
                recoverAudioFocusAndBackoffInIptv = ov.recoverAudioFocusAndBackoffInIptv ?: merged.recoverAudioFocusAndBackoffInIptv
            )
        }
        return merged.copy(activeQuirkIds = ids)
    }

    fun resolveProbeFlags(
        identity: DeviceIdentity,
        config: RemoteQuirksConfig?
    ): RemoteProbeFlags {
        if (config == null || config.overrides.isEmpty()) return RemoteProbeFlags()
        var wifi: Boolean? = null
        var voice: Boolean? = null
        var install: Boolean? = null
        var remoteKey: Boolean? = null
        for (ov in config.overrides) {
            if (!ov.matches(identity)) continue
            ov.probeFlags.wifiStartupProbe?.let { wifi = it }
            ov.probeFlags.voiceOnboardingProbe?.let { voice = it }
            ov.probeFlags.installProbe?.let { install = it }
            ov.probeFlags.remoteKeyProbe?.let { remoteKey = it }
        }
        return RemoteProbeFlags(
            wifiStartupProbe = wifi,
            voiceOnboardingProbe = voice,
            installProbe = install,
            remoteKeyProbe = remoteKey
        )
    }

    // ==================== Runtime Cache & Sync ====================

    fun getCachedConfig(context: Context): RemoteQuirksConfig? {
        if (cacheLoaded) return cachedConfig
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CACHED_JSON, null)
        }.getOrNull()
        cachedConfig = raw?.takeIf { it.isNotBlank() }?.let { parseConfigJson(it) }
        cacheLoaded = true
        return cachedConfig
    }

    fun isProbeEnabled(context: Context, probeName: String, defaultEnabled: Boolean): Boolean {
        val cfg = getCachedConfig(context) ?: return defaultEnabled
        val identity = runCatching { DeviceIdentity.fromCurrentDevice(context) }.getOrNull() ?: return defaultEnabled
        val flags = resolveProbeFlags(identity, cfg)
        val overrideVal = when (probeName.lowercase(Locale.US)) {
            "wifi_startup" -> flags.wifiStartupProbe
            "voice_onboarding" -> flags.voiceOnboardingProbe
            "install" -> flags.installProbe
            "remote_key" -> flags.remoteKeyProbe
            else -> null
        }
        return overrideVal ?: defaultEnabled
    }

    fun syncIfStaleAsync(context: Context, force: Boolean = false) {
        val appCtx = context.applicationContext
        ioScope.launch {
            runCatching {
                val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val last = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
                if (!force && last > 0L && (now - last) < SYNC_TTL_MS) return@launch

                val raw = fetchRemoteJson(DEFAULT_REMOTE_QUIRKS_URL) ?: return@launch
                val secret = DiagnosticsReporter.getAppSecret(appCtx)
                if (!verifySignature(raw, secret, requireSignature = false)) {
                    Log.w(TAG, "Rejected remote_quirks.json: invalid HMAC signature")
                    return@launch
                }
                val parsed = parseConfigJson(raw)
                if (parsed == null) {
                    Log.w(TAG, "Rejected remote_quirks.json: malformed schema")
                    return@launch
                }
                prefs.edit()
                    .putString(KEY_CACHED_JSON, raw)
                    .putLong(KEY_LAST_SYNC_MS, now)
                    .apply()
                cachedConfig = parsed
                cacheLoaded = true
                Log.i(TAG, "Synced remote_quirks.json rev=${parsed.revision} rules=${parsed.overrides.size}")
                DiagnosticsReporter.breadcrumb(TAG, "Synced rev=${parsed.revision} rules=${parsed.overrides.size}")
            }
        }
    }

    private fun fetchRemoteJson(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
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
                    if (total > MAX_BODY_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    // ==================== Lightweight Pure-Kotlin RFC-8259 JSON Parser ====================

    @Suppress("UNCHECKED_CAST")
    internal fun parseJsonObject(src: String): Map<String, Any?>? {
        return runCatching {
            val parser = MiniJsonParser(src)
            val value = parser.parseValue()
            parser.skipWs()
            if (!parser.isEnd()) return null
            value as? Map<String, Any?>
        }.getOrNull()
    }

    private class MiniJsonParser(private val s: String) {
        private var pos = 0

        fun isEnd(): Boolean = pos >= s.length

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) error("Unexpected EOF")
            return when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> {
                    expectLiteral("true")
                    true
                }
                'f' -> {
                    expectLiteral("false")
                    false
                }
                'n' -> {
                    expectLiteral("null")
                    null
                }
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected char '${s[pos]}' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= s.length || s[pos] != '"') error("Expected string key at $pos")
                val key = parseString()
                skipWs()
                if (pos >= s.length || s[pos] != ':') error("Expected ':' at $pos")
                pos++
                map[key] = parseValue()
                skipWs()
                if (pos >= s.length) error("Unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                if (pos >= s.length) error("Unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) error("Unterminated escape")
                        when (val esc = s[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = s.substring(pos, (pos + 4).coerceAtMost(s.length))
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            error("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos].isDigit()) pos++
            var isFloat = false
            if (pos < s.length && s[pos] == '.') {
                isFloat = true
                pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos].isDigit()) pos++
            }
            val token = s.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun expectLiteral(lit: String) {
            if (!s.regionMatches(pos, lit, 0, lit.length)) error("Expected $lit at $pos")
            pos += lit.length
        }
    }
}

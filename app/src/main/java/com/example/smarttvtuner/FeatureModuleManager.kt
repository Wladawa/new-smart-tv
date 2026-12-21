package com.example.smarttvtuner

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

enum class FeatureModuleId(
    val key: String,
    val title: String,
    val subtitle: String,
    val iconKey: String,
    val defaultEnabled: Boolean
) {
    IPTV(
        key = "iptv",
        title = "Встроенное IPTV и телегид",
        subtitle = "Плейлисты, EPG и кэш телеканалов",
        iconKey = "cinema",
        defaultEnabled = true
    ),
    LAMPA_RECS(
        key = "lampa_recs",
        title = "Рекомендации Lampa и постеры",
        subtitle = "Полка новинок кино и кэш обложек",
        iconKey = "sparkles",
        defaultEnabled = true
    ),
    AI_ASSISTANT(
        key = "ai_assistant",
        title = "ИИ-ассистент и голосовой чат",
        subtitle = "Gemini-поиск фильмов и озвучка TTS",
        iconKey = "voice",
        defaultEnabled = true
    ),
    WEB_REMOTE(
        key = "web_remote",
        title = "Веб-пульт и QR-управление",
        subtitle = "Локальный сервер :8080 (экономит ОЗУ, когда выкл)",
        iconKey = "qr",
        defaultEnabled = false
    ),
    LIVE_WALLPAPERS(
        key = "live_wallpapers",
        title = "Живые обои и автосмена",
        subtitle = "Подгрузка и ротация HD-фонов рабочего стола",
        iconKey = "wallpaper",
        defaultEnabled = true
    );

    companion object {
        fun fromKey(key: String?): FeatureModuleId? =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) }
    }
}

@Immutable
data class FeatureModuleState(
    val id: FeatureModuleId,
    val enabled: Boolean,
    val lastUsedAtMs: Long,
    val cacheBytes: Long,
    val isIdleStale: Boolean
)

@Immutable
data class RemoteFeaturePack(
    val id: String,
    val title: String,
    val description: String,
    val kind: String,
    val version: Int,
    val sizeKb: Int,
    val downloadUrl: String,
    val isInstalled: Boolean = false,
    val installedBytes: Long = 0L
)

@Immutable
data class FeatureModulesOverview(
    val modules: List<FeatureModuleState> = emptyList(),
    val packs: List<RemoteFeaturePack> = emptyList(),
    val autoPurgeEnabled: Boolean = true,
    val totalCacheBytes: Long = 0L,
    val isLoadingPacks: Boolean = false,
    val busyPackId: String? = null,
    val statusMessage: String? = null
) {
    val activeCount: Int
        get() = modules.count { it.enabled }

    val installedPacksCount: Int
        get() = packs.count { it.isInstalled }

    fun summaryBadge(): String {
        val total = modules.size.coerceAtLeast(1)
        val sizeStr = FeatureModuleManager.formatBytesShort(totalCacheBytes)
        return "$activeCount/$total активно · $sizeStr"
    }
}

/**
 * Центр модулей и памяти New Smart:
 * - Ленивая загрузка опциональных модулей (выключенные модули не тратят ОЗУ, потоки и трафик).
 * - Автоочистка кэшей и неиспользуемых расширений через 14 дней простоя.
 * - Догрузка дополнительных «желаний» и подборок по требованию с GitHub (`feature_packs.json`)
 *   и полное удаление их с диска в 1 клик.
 */
object FeatureModuleManager {

    const val AUTO_PURGE_IDLE_DAYS = 14
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val PREFS_NAME = "feature_modules_prefs"
    private const val KEY_AUTO_PURGE = "auto_purge_unused_v1"
    private const val KEY_LAST_PURGE_RUN_MS = "last_auto_purge_run_ms"
    private const val KEY_PACKS_MANIFEST_CACHE = "feature_packs_manifest_cache_v1"
    private const val MAX_PACK_BYTES = 1024 * 1024 // 1 МБ макс. на один догружаемый пакет

    const val DEFAULT_MANIFEST_URL =
        "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/feature_packs.json"

    private val allowedDownloadPrefixes = listOf(
        "https://raw.githubusercontent.com/Wladawa/new-smart-tv/",
        "https://github.com/Wladawa/new-smart-tv/"
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun packsDir(context: Context): File =
        File(context.applicationContext.filesDir, "feature_packs").apply { if (!exists()) mkdirs() }

    fun isAllowedPackUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        return allowedDownloadPrefixes.any { trimmed.startsWith(it, ignoreCase = true) }
    }

    fun isModuleEnabled(context: Context, id: FeatureModuleId): Boolean {
        val p = prefs(context)
        val key = "mod_enabled_${id.key}"
        return if (p.contains(key)) p.getBoolean(key, id.defaultEnabled) else id.defaultEnabled
    }

    fun setModuleEnabled(context: Context, id: FeatureModuleId, enabled: Boolean) {
        val now = System.currentTimeMillis()
        prefs(context).edit().apply {
            putBoolean("mod_enabled_${id.key}", enabled)
            if (enabled) {
                putLong("mod_last_used_${id.key}", now)
            }
        }.apply()
    }

    fun markModuleUsed(context: Context, id: FeatureModuleId, nowMs: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putLong("mod_last_used_${id.key}", nowMs)
            .apply()
    }

    fun getLastUsedAtMs(context: Context, id: FeatureModuleId): Long {
        return prefs(context).getLong("mod_last_used_${id.key}", 0L)
    }

    fun isAutoPurgeEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_PURGE, true)
    }

    fun setAutoPurgeEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_PURGE, enabled).apply()
    }

    /**
     * Чистая функция выбора модулей, простаивающих дольше `idleDays` дней (покрыта JVM-тестами).
     */
    fun findIdleModulesToPurge(
        states: List<FeatureModuleState>,
        nowMs: Long,
        idleDays: Int = AUTO_PURGE_IDLE_DAYS
    ): List<FeatureModuleId> {
        val thresholdMs = idleDays.coerceAtLeast(1) * DAY_MS
        return states.filter { st ->
            st.cacheBytes > 0L && (!st.enabled || (st.lastUsedAtMs > 0L && (nowMs - st.lastUsedAtMs) >= thresholdMs))
        }.map { it.id }
    }

    fun inspectModuleStates(context: Context, nowMs: Long = System.currentTimeMillis()): List<FeatureModuleState> {
        val thresholdMs = AUTO_PURGE_IDLE_DAYS * DAY_MS
        return FeatureModuleId.entries.map { id ->
            val enabled = isModuleEnabled(context, id)
            val lastUsed = getLastUsedAtMs(context, id)
            val bytes = measureModuleDiskBytes(context, id)
            val isStale = !enabled || (lastUsed > 0L && (nowMs - lastUsed) >= thresholdMs)
            FeatureModuleState(
                id = id,
                enabled = enabled,
                lastUsedAtMs = lastUsed,
                cacheBytes = bytes,
                isIdleStale = isStale
            )
        }
    }

    fun measureModuleDiskBytes(context: Context, id: FeatureModuleId): Long {
        val app = context.applicationContext
        return when (id) {
            FeatureModuleId.IPTV -> {
                dirSizeBytes(File(app.filesDir, "iptv_cache")) +
                    dirSizeBytes(File(app.cacheDir, "epg_cache"))
            }
            FeatureModuleId.LAMPA_RECS -> {
                dirSizeBytes(File(app.filesDir, "lampa_backup")) +
                    dirSizeBytes(File(app.cacheDir, "lampa_recs_cache"))
            }
            FeatureModuleId.LIVE_WALLPAPERS -> {
                dirSizeBytes(File(app.cacheDir, "image_cache"))
            }
            FeatureModuleId.AI_ASSISTANT -> 0L
            FeatureModuleId.WEB_REMOTE -> 0L
        }
    }

    fun measureInstalledPacksBytes(context: Context): Long = dirSizeBytes(packsDir(context))

    fun purgeModuleDiskCache(context: Context, id: FeatureModuleId): Long {
        val app = context.applicationContext
        return when (id) {
            FeatureModuleId.IPTV -> {
                deleteDirContents(File(app.filesDir, "iptv_cache")) +
                    deleteDirContents(File(app.cacheDir, "epg_cache"))
            }
            FeatureModuleId.LAMPA_RECS -> {
                deleteDirContents(File(app.filesDir, "lampa_backup")) +
                    deleteDirContents(File(app.cacheDir, "lampa_recs_cache"))
            }
            FeatureModuleId.LIVE_WALLPAPERS -> {
                deleteDirContents(File(app.cacheDir, "image_cache"))
            }
            FeatureModuleId.AI_ASSISTANT,
            FeatureModuleId.WEB_REMOTE -> 0L
        }
    }

    /**
     * Фоновая автоочистка (не чаще 1 раза в сутки): удаляет кэши отключённых или неиспользуемых > 14 дней модулей.
     */
    fun runIdleAutoPurgeIfDue(
        context: Context,
        force: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Int, Long> {
        if (!force && !isAutoPurgeEnabled(context)) return 0 to 0L
        val p = prefs(context)
        val lastRun = p.getLong(KEY_LAST_PURGE_RUN_MS, 0L)
        if (!force && lastRun > 0L && (nowMs - lastRun) < DAY_MS) {
            return 0 to 0L
        }
        p.edit().putLong(KEY_LAST_PURGE_RUN_MS, nowMs).apply()

        val states = inspectModuleStates(context, nowMs)
        val targets = findIdleModulesToPurge(states, nowMs)
        var freed = 0L
        for (modId in targets) {
            freed += purgeModuleDiskCache(context, modId)
        }
        // Также удаляем неиспользуемые > 14 дней скачанные пакеты расширений, если они отмечены устаревшими
        val thresholdMs = AUTO_PURGE_IDLE_DAYS * DAY_MS
        var cleanedPacks = 0
        runCatching {
            packsDir(context).listFiles()?.forEach { f ->
                if (f.isFile && f.name.endsWith(".json") && (nowMs - f.lastModified()) >= thresholdMs) {
                    val lastPackUse = p.getLong("pack_last_used_${f.nameWithoutExtension}", f.lastModified())
                    if ((nowMs - lastPackUse) >= thresholdMs) {
                        freed += f.length()
                        if (f.delete()) cleanedPacks++
                    }
                }
            }
        }
        return (targets.size + cleanedPacks) to freed
    }

    suspend fun fetchAvailablePacks(context: Context): Pair<List<RemoteFeaturePack>, String?> =
        withContext(Dispatchers.IO) {
            val rawRemote = downloadSmallText(DEFAULT_MANIFEST_URL, maxBytes = 256 * 1024)
            val jsonText = if (!rawRemote.isNullOrBlank()) {
                prefs(context).edit().putString(KEY_PACKS_MANIFEST_CACHE, rawRemote).apply()
                rawRemote
            } else {
                prefs(context).getString(KEY_PACKS_MANIFEST_CACHE, null)
            }

            val parsed = if (!jsonText.isNullOrBlank()) {
                parseFeaturePacksManifest(jsonText)
            } else {
                defaultBuiltInPackHints()
            }

            val dir = packsDir(context)
            val hydrated = parsed.map { pack ->
                val f = File(dir, "${sanitizePackId(pack.id)}.json")
                pack.copy(
                    isInstalled = f.exists() && f.length() > 2,
                    installedBytes = if (f.exists()) f.length() else 0L
                )
            }
            val note = if (rawRemote == null) {
                "Показан локальный каталог расширений (офлайн)"
            } else {
                null
            }
            hydrated to note
        }

    suspend fun installPack(context: Context, pack: RemoteFeaturePack): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            if (!isAllowedPackUrl(pack.downloadUrl)) {
                return@withContext false to "Отклонено: источник пакета не в белом списке GitHub"
            }
            val body = downloadSmallText(pack.downloadUrl, maxBytes = MAX_PACK_BYTES)
                ?: return@withContext false to "Не удалось скачать «${pack.title}» с GitHub"
            val safeId = sanitizePackId(pack.id)
            val outFile = File(packsDir(context), "$safeId.json")
            runCatching {
                outFile.writeText(body, Charsets.UTF_8)
                prefs(context).edit()
                    .putLong("pack_last_used_$safeId", System.currentTimeMillis())
                    .apply()
            }.onFailure {
                return@withContext false to "Ошибка сохранения «${pack.title}»"
            }
            true to "Установлено: ${pack.title} (${formatBytesShort(outFile.length())})"
        }

    fun removePack(context: Context, packId: String): Pair<Boolean, Long> {
        val safeId = sanitizePackId(packId)
        val f = File(packsDir(context), "$safeId.json")
        val freed = if (f.exists()) f.length() else 0L
        val deleted = if (f.exists()) f.delete() else false
        prefs(context).edit().remove("pack_last_used_$safeId").apply()
        return deleted to freed
    }

    fun getInstalledPackIds(context: Context): Set<String> {
        return runCatching {
            packsDir(context).listFiles()
                ?.filter { it.isFile && it.name.endsWith(".json") && it.length() > 2 }
                ?.map { it.nameWithoutExtension }
                ?.toSet()
                .orEmpty()
        }.getOrDefault(emptySet())
    }

    /**
     * Чистый парсер `feature_packs.json` без Android-зависимостей (для JVM unit-тестов).
     */
    fun parseFeaturePacksManifest(rawJson: String): List<RemoteFeaturePack> {
        val root = runCatching { RemoteQuirksManager.parseJsonObject(rawJson) }.getOrNull() ?: return emptyList()
        val rawPacks = root["packs"] as? List<*> ?: return emptyList()
        val result = mutableListOf<RemoteFeaturePack>()
        for (entry in rawPacks) {
            val map = entry as? Map<*, *> ?: continue
            val id = (map["id"] as? String)?.trim().orEmpty()
            val title = (map["title"] as? String)?.trim().orEmpty()
            val desc = (map["description"] as? String)?.trim().orEmpty()
            val kind = (map["kind"] as? String)?.trim().orEmpty().ifBlank { "addon" }
            val url = (map["download_url"] as? String)?.trim().orEmpty()
            val version = (map["version"] as? Number)?.toInt() ?: 1
            val sizeKb = (map["size_kb"] as? Number)?.toInt() ?: 0
            if (id.isBlank() || title.isBlank() || !isAllowedPackUrl(url)) continue
            result.add(
                RemoteFeaturePack(
                    id = sanitizePackId(id),
                    title = title,
                    description = desc,
                    kind = kind,
                    version = version,
                    sizeKb = sizeKb.coerceAtLeast(1),
                    downloadUrl = url
                )
            )
        }
        return result
    }

    private fun defaultBuiltInPackHints(): List<RemoteFeaturePack> = listOf(
        RemoteFeaturePack(
            id = "lampa_cinema_preset",
            title = "Пресет Lampa (настроенные плагины)",
            description = "Готовый очищенный профиль Lampa с GitHub",
            kind = "lampa_preset",
            version = 1,
            sizeKb = 24,
            downloadUrl = "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/lampa_backup/lampa_preset.json"
        ),
        RemoteFeaturePack(
            id = "extra_wallpapers_pack",
            title = "Доп. коллекция 4K-обоев",
            description = "Подборка пейзажей, космоса и кино-фонов",
            kind = "wallpaper_pack",
            version = 1,
            sizeKb = 12,
            downloadUrl = "https://raw.githubusercontent.com/Wladawa/new-smart-tv/main/feature_packs/extra_wallpapers_pack.json"
        )
    )

    fun formatBytesShort(bytes: Long): String {
        if (bytes <= 0L) return "0 КБ"
        return when {
            bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} КБ"
            else -> String.format(Locale.US, "%.1f МБ", bytes.toDouble() / (1024.0 * 1024.0))
        }
    }

    private fun sanitizePackId(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9_\\-]"), "_").take(48)

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    private fun deleteDirContents(dir: File): Long {
        if (!dir.exists()) return 0L
        var freed = 0L
        runCatching {
            dir.walkBottomUp().forEach { f ->
                if (f != dir) {
                    if (f.isFile) freed += f.length()
                    f.delete()
                }
            }
        }
        return freed
    }

    private fun downloadSmallText(rawUrl: String, maxBytes: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "NewSmartTV-Modules/1.0")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return null
                    out.write(buf, 0, n)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}

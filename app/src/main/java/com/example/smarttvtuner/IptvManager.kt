package com.example.smarttvtuner

import android.content.Context
import com.example.smarttvtuner.model.IptvCategoryTab
import com.example.smarttvtuner.model.IptvChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class IptvManager(private val context: Context) {

    companion object {
        const val CATEGORY_FAVORITES = "favorites"
        const val CATEGORY_CUSTOM = "custom"
        const val DEFAULT_CATEGORY_ID = "ua"
        const val BUILTIN_IPTV_PACKAGE = "builtin://smarttv.iptv"

        private const val PREFS_NAME = "smart_tv_iptv_prefs"
        private const val KEY_FAVORITES_JSON = "iptv_favorite_channels_v1"
        private const val KEY_LAST_CHANNEL_JSON = "iptv_last_channel_v1"
        private const val KEY_LAST_CATEGORY_ID = "iptv_last_category_v1"
        private const val KEY_CUSTOM_PLAYLIST_URL = "iptv_custom_playlist_url"
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // автообновление каждые 6 часов
        private const val MAX_CHANNELS_PER_CATEGORY = 180
    }

    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val cacheDir by lazy {
        File(context.filesDir, "iptv_cache").apply { if (!exists()) mkdirs() }
    }
    private val lock = Any()
    private val memoryCache = mutableMapOf<String, List<IptvChannel>>()
    private val categoryEpgUrlCache = mutableMapOf<String, String>()
    private val favoriteChannels = linkedMapOf<String, IptvChannel>()

    fun getDiscoveredEpgUrl(categoryId: String): String? = synchronized(lock) {
        categoryEpgUrlCache[categoryId]
    }

    init {
        purgeLegacyRussianData()
        loadFavoritesFromPrefs()
    }

    /**
     * Удаляет устаревший кеш и сохранённые ссылки российских каналов после обновления.
     */
    private fun purgeLegacyRussianData() {
        runCatching {
            val rusFile = File(cacheDir, "rus.m3u")
            if (rusFile.exists()) rusFile.delete()
        }
        val lastCat = prefs.getString(KEY_LAST_CATEGORY_ID, DEFAULT_CATEGORY_ID)
        if (lastCat.equals("rus", ignoreCase = true) || lastCat.equals("ru", ignoreCase = true)) {
            prefs.edit().putString(KEY_LAST_CATEGORY_ID, DEFAULT_CATEGORY_ID).apply()
        }
        val lastRaw = prefs.getString(KEY_LAST_CHANNEL_JSON, null)
        if (!lastRaw.isNullOrBlank()) {
            val ch = runCatching { channelFromJson(JSONObject(lastRaw)) }.getOrNull()
            if (ch != null && IptvPlayerHelpers.isRussianChannel(ch.name, ch.streamUrl, ch.group, ch.tvgId, ch.categoryId)) {
                prefs.edit().remove(KEY_LAST_CHANNEL_JSON).apply()
            }
        }
    }

    /**
     * Полностью освобождает дисковый и оперативный кеш IPTV (вызывается из Центра модулей и автоочистки памяти).
     */
    fun clearCaches(): Long {
        synchronized(lock) {
            memoryCache.clear()
            categoryEpgUrlCache.clear()
        }
        var freed = 0L
        runCatching {
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    freed += file.length()
                    file.delete()
                }
            }
        }
        return freed
    }

    fun getCustomPlaylistUrl(): String {
        return prefs.getString(KEY_CUSTOM_PLAYLIST_URL, "").orEmpty().trim()
    }

    fun saveCustomPlaylistUrl(rawUrl: String): String {
        val cleaned = rawUrl.trim()
        prefs.edit().putString(KEY_CUSTOM_PLAYLIST_URL, cleaned).apply()
        synchronized(lock) {
            memoryCache.remove(CATEGORY_CUSTOM)
        }
        val cacheFile = File(cacheDir, "$CATEGORY_CUSTOM.m3u")
        if (cacheFile.exists()) cacheFile.delete()
        return cleaned
    }

    fun getLastCategoryId(): String {
        val saved = prefs.getString(KEY_LAST_CATEGORY_ID, DEFAULT_CATEGORY_ID) ?: DEFAULT_CATEGORY_ID
        return if (saved.equals("rus", ignoreCase = true) || saved.equals("ru", ignoreCase = true)) {
            DEFAULT_CATEGORY_ID
        } else {
            saved
        }
    }

    fun saveLastCategoryId(categoryId: String) {
        prefs.edit().putString(KEY_LAST_CATEGORY_ID, categoryId).apply()
    }

    fun getCategories(): List<IptvCategoryTab> {
        val list = mutableListOf(
            IptvCategoryTab(id = CATEGORY_FAVORITES, label = "★ Избранные"),
            IptvCategoryTab(
                id = "ua",
                label = "🇺🇦 Украина",
                url = "https://iptv-org.github.io/iptv/countries/ua.m3u"
            ),
            IptvCategoryTab(
                id = "movies",
                label = "🎬 Кино",
                url = "https://iptv-org.github.io/iptv/categories/movies.m3u"
            ),
            IptvCategoryTab(
                id = "sports",
                label = "⚽ Спорт",
                url = "https://iptv-org.github.io/iptv/categories/sports.m3u"
            ),
            IptvCategoryTab(
                id = "music",
                label = "🎵 Музыка",
                url = "https://iptv-org.github.io/iptv/categories/music.m3u"
            ),
            IptvCategoryTab(
                id = "kids",
                label = "🧸 Детские",
                url = "https://iptv-org.github.io/iptv/categories/kids.m3u"
            ),
            IptvCategoryTab(
                id = "doc",
                label = "🔬 Докум.",
                url = "https://iptv-org.github.io/iptv/categories/documentary.m3u"
            ),
            IptvCategoryTab(
                id = "news",
                label = "📰 Новости",
                url = "https://iptv-org.github.io/iptv/categories/news.m3u"
            )
        )
        val customUrl = getCustomPlaylistUrl()
        if (customUrl.isNotBlank()) {
            list.add(
                1,
                IptvCategoryTab(
                    id = CATEGORY_CUSTOM,
                    label = "📋 Мой плейлист",
                    url = customUrl,
                    isCustom = true
                )
            )
        }
        return list
    }

    fun getFavoriteIds(): Set<String> = synchronized(lock) {
        favoriteChannels.keys.toSet()
    }

    fun getFavoriteChannels(): List<IptvChannel> = synchronized(lock) {
        favoriteChannels.values.toList()
    }

    fun exportFavoritesRawJson(): String = prefs.getString(KEY_FAVORITES_JSON, "[]") ?: "[]"

    fun importFavoritesRawJson(rawJson: String) {
        if (rawJson.isBlank()) return
        runCatching {
            val arr = JSONArray(rawJson)
            synchronized(lock) {
                favoriteChannels.clear()
                for (i in 0 until arr.length()) {
                    val ch = channelFromJson(arr.optJSONObject(i) ?: continue) ?: continue
                    favoriteChannels[ch.id] = ch
                }
                saveFavoritesToPrefsLocked()
            }
        }
    }

    fun toggleFavorite(channel: IptvChannel): Boolean {
        val added = synchronized(lock) {
            if (favoriteChannels.containsKey(channel.id)) {
                favoriteChannels.remove(channel.id)
                false
            } else {
                favoriteChannels[channel.id] = channel
                true
            }.also {
                saveFavoritesToPrefsLocked()
            }
        }
        return added
    }

    fun getLastWatchedChannel(): IptvChannel? {
        val raw = prefs.getString(KEY_LAST_CHANNEL_JSON, null) ?: return null
        return try {
            channelFromJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    fun saveLastWatchedChannel(channel: IptvChannel) {
        try {
            prefs.edit().putString(KEY_LAST_CHANNEL_JSON, channelToJson(channel).toString()).apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Самоподтягивающаяся загрузка каналов категории:
     * 1) Если есть свежий кеш (< 6 часов) и не запрошено принудительное обновление — отдаёт мгновенно.
     * 2) Иначе скачивает свежий M3U8 плейлист из GitHub / пользовательского URL и обновляет кеш.
     * 3) При временной недоступности сети безопасно откатывается на сохранённый дисковый кеш.
     */
    suspend fun loadChannelsForCategory(
        categoryId: String,
        forceRefresh: Boolean = false
    ): Pair<List<IptvChannel>, String?> = withContext(Dispatchers.IO) {
        if (categoryId == CATEGORY_FAVORITES) {
            val favs = getFavoriteChannels()
            val msg = if (favs.isEmpty()) "Удерживайте OK на любом канале, чтобы добавить в избранные" else null
            return@withContext favs to msg
        }

        val tab = getCategories().firstOrNull { it.id == categoryId }
            ?: return@withContext emptyList<IptvChannel>() to "Категория не найдена"

        if (!forceRefresh) {
            synchronized(lock) { memoryCache[categoryId] }?.let { cached ->
                if (cached.isNotEmpty()) {
                    return@withContext cached to null
                }
            }
        }

        val cacheFile = File(cacheDir, "$categoryId.m3u")
        val now = System.currentTimeMillis()
        val isDiskCacheFresh = cacheFile.exists() &&
            cacheFile.length() > 64 &&
            (now - cacheFile.lastModified()) < CACHE_TTL_MS

        if (!forceRefresh && isDiskCacheFresh) {
            val parsed = parseM3u(cacheFile.readText(Charsets.UTF_8), categoryId)
            if (parsed.isNotEmpty()) {
                synchronized(lock) { memoryCache[categoryId] = parsed }
                return@withContext parsed to null
            }
        }

        // Скачиваем актуальный список каналов
        val downloaded = downloadTextWithRedirects(tab.url)
        if (!downloaded.isNullOrBlank() && downloaded.contains("#EXT", ignoreCase = true)) {
            runCatching { cacheFile.writeText(downloaded, Charsets.UTF_8) }
            val parsed = parseM3u(downloaded, categoryId)
            if (parsed.isNotEmpty()) {
                synchronized(lock) { memoryCache[categoryId] = parsed }
                return@withContext parsed to null
            }
        }

        // Фоллбэк на локальный кеш при сбое сети
        if (cacheFile.exists() && cacheFile.length() > 64) {
            val fallbackParsed = parseM3u(cacheFile.readText(Charsets.UTF_8), categoryId)
            if (fallbackParsed.isNotEmpty()) {
                synchronized(lock) { memoryCache[categoryId] = fallbackParsed }
                return@withContext fallbackParsed to "Загружен сохранённый список (нет ответа от сервера)"
            }
        }

        emptyList<IptvChannel>() to "Не удалось загрузить плейлист «${tab.label}». Проверьте интернет."
    }

    /**
     * Тихое фоновое обновление только основной/последней категории без перегрузки ОЗУ и сети при старте.
     */
    suspend fun preloadPrimaryCategories() = withContext(Dispatchers.IO) {
        val lastCat = getLastCategoryId()
        val targetId = when {
            getCustomPlaylistUrl().isNotBlank() && lastCat == CATEGORY_CUSTOM -> CATEGORY_CUSTOM
            lastCat != CATEGORY_FAVORITES -> lastCat
            else -> DEFAULT_CATEGORY_ID
        }
        runCatching { loadChannelsForCategory(targetId, forceRefresh = false) }
    }

    /**
     * Поиск телеканала по голосовой команде («включи канал 1+1», «включи канал Euronews»).
     */
    suspend fun findChannelByQuery(rawQuery: String): IptvChannel? = withContext(Dispatchers.IO) {
        val needle = rawQuery.lowercase(Locale.getDefault())
            .replace(Regex("[^a-zа-яё0-9+\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (needle.length < 2) return@withContext null

        val searchOrder = buildList {
            add(CATEGORY_FAVORITES)
            if (getCustomPlaylistUrl().isNotBlank()) add(CATEGORY_CUSTOM)
            add("ua")
            add("movies")
            add("news")
            add("sports")
            add("music")
            add("kids")
            add("doc")
        }

        var bestMatch: IptvChannel? = null
        var bestScore = 0

        for (catId in searchOrder) {
            val (channels, _) = loadChannelsForCategory(catId, forceRefresh = false)
            for (ch in channels) {
                val lowerName = ch.name.lowercase(Locale.getDefault())
                val score = when {
                    lowerName == needle -> 120
                    lowerName.startsWith(needle) -> 95
                    lowerName.contains(needle) -> 75
                    needle.split(" ").filter { it.length >= 2 }.all { lowerName.contains(it) } -> 60
                    else -> 0
                } - (if (ch.isGeoRestricted) 15 else 0)

                if (score > bestScore) {
                    bestScore = score
                    bestMatch = ch
                }
            }
            if (bestScore >= 95) break
        }

        bestMatch
    }

    private fun parseM3u(rawContent: String, categoryId: String): List<IptvChannel> {
        val channels = mutableListOf<IptvChannel>()
        val seenUrls = hashSetOf<String>()

        var pendingName = ""
        var pendingLogo: String? = null
        var pendingGroup = ""
        var pendingTvgId = ""
        var pendingUserAgent: String? = null
        var pendingReferrer: String? = null
        var pendingGeoBlocked = false

        val logoRegex = Regex("""tvg-logo="([^"]+)"""")
        val groupRegex = Regex("""group-title="([^"]+)"""")
        val tvgIdRegex = Regex("""tvg-id="([^"]+)"""")
        val headerEpgRegex = Regex("""(?:url-tvg|x-tvg-url)="([^"]+)"""")

        for (rawLine in rawContent.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val epgUrl = headerEpgRegex.find(line)?.groupValues?.getOrNull(1)
                        ?.split(",")?.firstOrNull()?.trim()
                    if (!epgUrl.isNullOrBlank()) {
                        synchronized(lock) { categoryEpgUrlCache[categoryId] = epgUrl }
                    }
                }

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingLogo = logoRegex.find(line)?.groupValues?.getOrNull(1)?.trim()?.takeIf {
                        it.startsWith("http://", true) || it.startsWith("https://", true)
                    }
                    pendingGroup = groupRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    pendingTvgId = tvgIdRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                    val commaIdx = line.lastIndexOf(',')
                    val rawTitle = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        ""
                    }
                    pendingGeoBlocked = rawTitle.contains("Geo-blocked", ignoreCase = true) ||
                        rawTitle.contains("Not 24/7", ignoreCase = true)
                    pendingName = rawTitle
                        .replace(Regex("""\s*\[[^\]]*]"""), "")
                        .replace(Regex("""\s*\(\d{3,4}p\)"""), "")
                        .trim()
                    pendingUserAgent = null
                    pendingReferrer = null
                }

                line.startsWith("#EXTVLCOPT:http-user-agent=", ignoreCase = true) -> {
                    pendingUserAgent = line.substringAfter("=").trim().takeIf { it.isNotBlank() }
                }

                line.startsWith("#EXTVLCOPT:http-referrer=", ignoreCase = true) -> {
                    pendingReferrer = line.substringAfter("=").trim().takeIf { it.isNotBlank() }
                }

                line.startsWith("#") -> Unit

                line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true) -> {
                    val streamUrl = line
                    // Пропускаем неподдерживаемые веб-страницы (YouTube/Twitch html) и дубликаты
                    val lowerUrl = streamUrl.lowercase(Locale.US)
                    val isUnsupportedWeb = lowerUrl.contains("youtube.com/watch") ||
                        lowerUrl.contains("youtu.be/") ||
                        lowerUrl.contains("twitch.tv/")
                    val safeName = pendingName.ifBlank {
                        streamUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Канал ${channels.size + 1}" }
                    }
                    val isBlockedRussian = IptvPlayerHelpers.isRussianChannel(
                        name = safeName,
                        streamUrl = streamUrl,
                        group = pendingGroup,
                        tvgId = pendingTvgId,
                        categoryId = categoryId
                    )
                    if (!isUnsupportedWeb && !isBlockedRussian && seenUrls.add(streamUrl)) {
                        val id = "${categoryId}_${streamUrl.hashCode().toUInt()}"
                        channels.add(
                            IptvChannel(
                                id = id,
                                name = safeName,
                                streamUrl = streamUrl,
                                logoUrl = pendingLogo,
                                group = pendingGroup.ifBlank { "ТВ" },
                                categoryId = categoryId,
                                userAgent = pendingUserAgent,
                                referrer = pendingReferrer,
                                isGeoRestricted = pendingGeoBlocked,
                                tvgId = pendingTvgId
                            )
                        )
                    }
                    pendingName = ""
                    pendingLogo = null
                    pendingGroup = ""
                    pendingTvgId = ""
                    pendingUserAgent = null
                    pendingReferrer = null
                    pendingGeoBlocked = false
                }
            }
        }

        // Сначала стабильные незаблокированные HLS-потоки (.m3u8), затем остальные
        return channels
            .sortedWith(
                compareBy<IptvChannel> { it.isGeoRestricted }
                    .thenByDescending { it.streamUrl.contains(".m3u8", ignoreCase = true) }
                    .thenByDescending { !it.logoUrl.isNullOrBlank() }
                    .thenBy { it.name.lowercase(Locale.getDefault()) }
            )
            .take(MAX_CHANNELS_PER_CATEGORY)
    }

    private fun downloadTextWithRedirects(rawUrl: String): String? {
        var currentUrl = rawUrl
        var redirects = 0
        while (redirects < 5) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "SmartTVTuner-IPTV/1.0 (Android TV)")
                    setRequestProperty("Accept", "*/*")
                    connectTimeout = 10_000
                    readTimeout = 15_000
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val location = conn.getHeaderField("Location") ?: return null
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code != 200) return null
                // Ограничиваем чтение до 3 МБ для защиты 1.5-2 ГБ ТВ-стиков от OOM
                val bytes = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        total += n
                        if (total >= 3 * 1024 * 1024) break
                    }
                    out.toByteArray()
                }
                return String(bytes, Charsets.UTF_8)
            } catch (_: Exception) {
                return null
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    private fun loadFavoritesFromPrefs() {
        val raw = prefs.getString(KEY_FAVORITES_JSON, null) ?: return
        try {
            val arr = JSONArray(raw)
            var removedAny = false
            synchronized(lock) {
                favoriteChannels.clear()
                for (i in 0 until arr.length()) {
                    val ch = channelFromJson(arr.optJSONObject(i) ?: continue) ?: continue
                    if (IptvPlayerHelpers.isRussianChannel(ch.name, ch.streamUrl, ch.group, ch.tvgId, ch.categoryId)) {
                        removedAny = true
                        continue
                    }
                    favoriteChannels[ch.id] = ch
                }
                if (removedAny) {
                    saveFavoritesToPrefsLocked()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun saveFavoritesToPrefsLocked() {
        val arr = JSONArray()
        for (ch in favoriteChannels.values) {
            arr.put(channelToJson(ch))
        }
        prefs.edit().putString(KEY_FAVORITES_JSON, arr.toString()).apply()
    }

    private fun channelToJson(ch: IptvChannel): JSONObject = JSONObject().apply {
        put("id", ch.id)
        put("name", ch.name)
        put("streamUrl", ch.streamUrl)
        put("logoUrl", ch.logoUrl.orEmpty())
        put("group", ch.group)
        put("categoryId", ch.categoryId)
        put("userAgent", ch.userAgent.orEmpty())
        put("referrer", ch.referrer.orEmpty())
        put("isGeoRestricted", ch.isGeoRestricted)
        put("tvgId", ch.tvgId)
    }

    private fun channelFromJson(o: JSONObject): IptvChannel? {
        val id = o.optString("id", "").trim()
        val name = o.optString("name", "").trim()
        val url = o.optString("streamUrl", "").trim()
        if (id.isBlank() || name.isBlank() || url.isBlank()) return null
        return IptvChannel(
            id = id,
            name = name,
            streamUrl = url,
            logoUrl = o.optString("logoUrl", "").takeIf { it.isNotBlank() },
            group = o.optString("group", "ТВ"),
            categoryId = o.optString("categoryId", DEFAULT_CATEGORY_ID),
            userAgent = o.optString("userAgent", "").takeIf { it.isNotBlank() },
            referrer = o.optString("referrer", "").takeIf { it.isNotBlank() },
            isGeoRestricted = o.optBoolean("isGeoRestricted", false),
            tvgId = o.optString("tvgId", "")
        )
    }
}

package com.example.smarttvtuner

import android.content.Context
import android.util.Xml
import com.example.smarttvtuner.model.IptvChannel
import com.example.smarttvtuner.model.IptvEpgNowNext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

/**
 * Ультра-лёгкий потоковый XMLTV EPG-менеджер для Android TV (1.5–2 ГБ ОЗУ):
 * - Читает .xml.gz / .xml потоково через XmlPullParser без загрузки DOM в память.
 * - Хранит только программы в окне [-2ч .. +8ч], кэширует архив на диске на 6 часов.
 * - Матчит каналы по tvg-id и нормализованному названию канала.
 */
class IptvEpgManager(private val context: Context) {

    companion object {
        private const val EPG_UA_URL = "https://iptv-epg.org/files/epg-ua.xml.gz"
        private const val EPG_TTL_MS = 6L * 60L * 60L * 1000L
        private const val MAX_EPG_DOWNLOAD_BYTES = 12L * 1024L * 1024L
    }

    private data class EpgProgram(
        val startMs: Long,
        val stopMs: Long,
        val title: String
    )

    private val epgCacheDir by lazy {
        File(context.cacheDir, "epg_cache").apply { if (!exists()) mkdirs() }
    }
    private val lock = Any()
    private val programsByChannelId = HashMap<String, MutableList<EpgProgram>>()
    private val normalizedNameToChannelId = HashMap<String, String>()
    private val loadedSources = HashSet<String>()

    fun clearCaches(): Long {
        synchronized(lock) {
            programsByChannelId.clear()
            normalizedNameToChannelId.clear()
            loadedSources.clear()
        }
        var freed = 0L
        runCatching {
            epgCacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    freed += file.length()
                    file.delete()
                }
            }
        }
        return freed
    }

    fun normalizeChannelName(raw: String): String {
        return raw.lowercase(Locale.getDefault())
            .replace(Regex("""\b(hd|fhd|uhd|4k|sd|tv|тв|ua|ru|plus|\+)\b"""), " ")
            .replace(Regex("[^a-zа-яё0-9]+"), "")
            .trim()
    }

    /**
     * Загружает EPG для категории/плейлиста (если ещё не загружен) и строит карту
     * `channel.id -> IptvEpgNowNext` для списка каналов.
     */
    suspend fun loadEpgForChannels(
        categoryId: String,
        channels: List<IptvChannel>,
        playlistEpgUrl: String? = null
    ): Map<String, IptvEpgNowNext> = withContext(Dispatchers.IO) {
        if (channels.isEmpty()) return@withContext emptyMap()

        val urlsToLoad = buildList {
            if (!playlistEpgUrl.isNullOrBlank() &&
                (playlistEpgUrl.startsWith("http://", true) || playlistEpgUrl.startsWith("https://", true))
            ) {
                add(playlistEpgUrl.trim())
            }
            add(EPG_UA_URL)
        }.distinct()

        for (url in urlsToLoad) {
            ensureSourceLoaded(url)
        }

        buildNowNextMap(channels)
    }

    fun getNowNextForChannel(channel: IptvChannel): IptvEpgNowNext? {
        val nowMs = System.currentTimeMillis()
        return synchronized(lock) {
            resolveNowNextLocked(channel, nowMs)
        }
    }

    fun buildNowNextMap(channels: List<IptvChannel>): Map<String, IptvEpgNowNext> {
        val nowMs = System.currentTimeMillis()
        val result = HashMap<String, IptvEpgNowNext>(channels.size)
        synchronized(lock) {
            for (ch in channels) {
                resolveNowNextLocked(ch, nowMs)?.let { result[ch.id] = it }
            }
        }
        return result
    }

    private fun resolveNowNextLocked(channel: IptvChannel, nowMs: Long): IptvEpgNowNext? {
        val idCandidates = buildList {
            if (channel.tvgId.isNotBlank()) add(channel.tvgId.lowercase(Locale.US))
            val norm = normalizeChannelName(channel.name)
            if (norm.isNotBlank()) {
                normalizedNameToChannelId[norm]?.let { add(it) }
                // Пробуем мягкое вхождение, если точного совпадения имени нет
                if (isEmpty()) {
                    normalizedNameToChannelId.entries.firstOrNull { (k, _) ->
                        k.length >= 3 && norm.length >= 3 && (k == norm || k.contains(norm) || norm.contains(k))
                    }?.value?.let { add(it) }
                }
            }
        }

        val programs = idCandidates.firstNotNullOfOrNull { programsByChannelId[it] } ?: return null
        val currentIdx = programs.indexOfFirst { nowMs in it.startMs until it.stopMs }
        if (currentIdx < 0) return null

        val cur = programs[currentIdx]
        val next = programs.getOrNull(currentIdx + 1)
        val total = (cur.stopMs - cur.startMs).coerceAtLeast(60_000L)
        val progress = ((nowMs - cur.startMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val range = "${fmt.format(Date(cur.startMs))}–${fmt.format(Date(cur.stopMs))}"

        return IptvEpgNowNext(
            currentTitle = cur.title,
            currentTimeRange = range,
            progressFraction = progress,
            nextTitle = next?.title.orEmpty()
        )
    }

    private fun ensureSourceLoaded(url: String) {
        val alreadyLoaded = synchronized(lock) { loadedSources.contains(url) }
        if (alreadyLoaded) return

        val cacheFile = File(epgCacheDir, "epg_${url.hashCode().toUInt()}.bin")
        val now = System.currentTimeMillis()
        val isFresh = cacheFile.exists() && cacheFile.length() > 128 && (now - cacheFile.lastModified()) < EPG_TTL_MS

        if (!isFresh) {
            downloadToFile(url, cacheFile)
        }
        if (!cacheFile.exists() || cacheFile.length() <= 128) return

        val parsedChannels = HashMap<String, String>()
        val parsedPrograms = HashMap<String, MutableList<EpgProgram>>()
        runCatching {
            parseXmlTvFile(cacheFile, parsedChannels, parsedPrograms)
        }

        if (parsedPrograms.isNotEmpty()) {
            synchronized(lock) {
                for ((normName, chId) in parsedChannels) {
                    normalizedNameToChannelId.putIfAbsent(normName, chId)
                }
                for ((chId, list) in parsedPrograms) {
                    list.sortBy { it.startMs }
                    programsByChannelId[chId] = list
                }
                loadedSources.add(url)
            }
        }
    }

    private fun downloadToFile(rawUrl: String, destFile: File): Boolean {
        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        var currentUrl = rawUrl
        var redirects = 0
        while (redirects < 5) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "SmartTVTuner-IPTV/1.3 (Android TV)")
                    connectTimeout = 10_000
                    readTimeout = 20_000
                }
                val code = conn.responseCode
                if (code in 301..308) {
                    val loc = conn.getHeaderField("Location") ?: return false
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code != 200) return false
                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_EPG_DOWNLOAD_BYTES) {
                                return false
                            }
                            output.write(buf, 0, n)
                        }
                        output.flush()
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }
                return true
            } catch (_: Exception) {
                if (partFile.exists()) runCatching { partFile.delete() }
                return false
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return false
    }

    private fun parseXmlTvFile(
        file: File,
        outNameToId: MutableMap<String, String>,
        outPrograms: MutableMap<String, MutableList<EpgProgram>>
    ) {
        val nowMs = System.currentTimeMillis()
        val windowStartMs = nowMs - 2L * 60L * 60L * 1000L
        val windowEndMs = nowMs + 8L * 60L * 60L * 1000L

        BufferedInputStream(FileInputStream(file), 32 * 1024).use { rawStream ->
            rawStream.mark(4)
            val b0 = rawStream.read()
            val b1 = rawStream.read()
            rawStream.reset()
            val isGzip = (b0 == 0x1F && b1 == 0x8B)
            val xmlStream = if (isGzip) GZIPInputStream(rawStream, 32 * 1024) else rawStream

            xmlStream.use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, "UTF-8")

                var currentChannelId: String? = null
                var progChannelId: String? = null
                var progStartMs = 0L
                var progStopMs = 0L
                var inDisplayName = false
                var inProgTitle = false
                var textBuf = StringBuilder()

                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name) {
                                "channel" -> {
                                    currentChannelId = parser.getAttributeValue(null, "id")
                                        ?.trim()?.lowercase(Locale.US)
                                }
                                "display-name" -> {
                                    if (currentChannelId != null) {
                                        inDisplayName = true
                                        textBuf.setLength(0)
                                    }
                                }
                                "programme" -> {
                                    val ch = parser.getAttributeValue(null, "channel")
                                        ?.trim()?.lowercase(Locale.US)
                                    val st = parseXmlTvTime(parser.getAttributeValue(null, "start"))
                                    val sp = parseXmlTvTime(parser.getAttributeValue(null, "stop"))
                                    if (ch != null && st > 0L && sp > st &&
                                        sp >= windowStartMs && st <= windowEndMs
                                    ) {
                                        progChannelId = ch
                                        progStartMs = st
                                        progStopMs = sp
                                    } else {
                                        progChannelId = null
                                    }
                                }
                                "title" -> {
                                    if (progChannelId != null) {
                                        inProgTitle = true
                                        textBuf.setLength(0)
                                    }
                                }
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inDisplayName || inProgTitle) {
                                textBuf.append(parser.text)
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (parser.name) {
                                "display-name" -> {
                                    if (inDisplayName && currentChannelId != null) {
                                        val norm = normalizeChannelName(textBuf.toString())
                                        if (norm.length >= 2) {
                                            outNameToId.putIfAbsent(norm, currentChannelId)
                                        }
                                    }
                                    inDisplayName = false
                                }
                                "channel" -> {
                                    currentChannelId = null
                                    inDisplayName = false
                                }
                                "title" -> {
                                    if (inProgTitle && progChannelId != null) {
                                        val title = textBuf.toString().trim()
                                        if (title.isNotEmpty()) {
                                            val list = outPrograms.getOrPut(progChannelId) { ArrayList(6) }
                                            if (list.size < 16) {
                                                list.add(EpgProgram(progStartMs, progStopMs, title))
                                            }
                                        }
                                    }
                                    inProgTitle = false
                                }
                                "programme" -> {
                                    progChannelId = null
                                    inProgTitle = false
                                }
                            }
                        }
                    }
                    eventType = parser.next()
                }
            }
        }
    }

    private fun parseXmlTvTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        // Формат XMLTV: yyyyMMddHHmmss +0200 (или без смещения)
        return try {
            if (trimmed.length >= 19 && (trimmed[15] == '+' || trimmed[15] == '-')) {
                val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
                fmt.parse(trimmed.substring(0, 20))?.time ?: 0L
            } else if (trimmed.length >= 14) {
                val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.parse(trimmed.substring(0, 14))?.time ?: 0L
            } else {
                0L
            }
        } catch (_: Exception) {
            0L
        }
    }
}

package com.example.smarttvtuner

import androidx.compose.runtime.Immutable
import com.example.smarttvtuner.model.IptvChannel
import java.util.Locale

enum class IptvAspectMode(val labelRu: String, val badge: String) {
    FIT("Авто (оригинал)", ""),
    FILL_16_9("16:9 (во весь экран)", "16:9"),
    ZOOM_CINEMA("Увеличение (Zoom)", "ZOOM"),
    RATIO_4_3("4:3 (классика)", "4:3");

    fun next(): IptvAspectMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

@Immutable
data class IptvTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean
)

/**
 * Чистые утилиты встроенного IPTV-плеера (ввод номера 0–9, поиск каналов, реконнект).
 * Без Android/Compose-зависимостей — покрываются JVM unit-тестами.
 */
object IptvPlayerHelpers {

    /**
     * Преобразует код клавиши Android KeyEvent (0–9 или Numpad 0–9) в цифру 0..9.
     * KEYCODE_0..KEYCODE_9 = 7..16, KEYCODE_NUMPAD_0..KEYCODE_NUMPAD_9 = 144..153.
     */
    fun keyCodeToDigit(keyCode: Int): Int? {
        return when (keyCode) {
            in 7..16 -> keyCode - 7
            in 144..153 -> keyCode - 144
            else -> null
        }
    }

    /**
     * Преобразует введённый пользователем 1-based номер канала ("12") в 0-based индекс списка.
     */
    fun resolveChannelIndexByNumber(totalChannels: Int, digits: String): Int? {
        if (totalChannels <= 0 || digits.isBlank()) return null
        val num = digits.trim().toIntOrNull() ?: return null
        return if (num in 1..totalChannels) num - 1 else null
    }

    /**
     * Быстрая фильтрация каналов по названию, группе или 1-based номеру канала.
     * Возвращает пары (1-based номер в исходном списке, канал).
     */
    fun filterChannelsIndexed(
        channels: List<IptvChannel>,
        rawQuery: String
    ): List<Pair<Int, IptvChannel>> {
        val q = rawQuery.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) {
            return channels.mapIndexed { idx, ch -> (idx + 1) to ch }
        }
        val numQuery = q.toIntOrNull()
        return channels.mapIndexedNotNull { idx, ch ->
            val oneBased = idx + 1
            val matchesNumber = numQuery != null && (oneBased == numQuery || oneBased.toString().startsWith(q))
            val matchesText = ch.name.lowercase(Locale.getDefault()).contains(q) ||
                ch.group.lowercase(Locale.getDefault()).contains(q)
            if (matchesNumber || matchesText) (oneBased to ch) else null
        }
    }

    /**
     * Экспоненциальная задержка переподключения с ограничением в 15_000L мс.
     */
    fun computeReconnectBackoffMs(attempt: Int, isLowRam: Boolean): Long {
        val base = if (isLowRam) 1500L else 1000L
        if (attempt <= 0) return base
        val factor = 1L shl (attempt - 1).coerceAtMost(30)
        return (base * factor).coerceAtMost(15_000L)
    }

    /**
     * Проверяет сброс/восстановление AudioFocus при переключении или ошибках канала.
     */
    fun shouldResetAudioFocusOnChannelSwitch(quirkActive: Boolean, consecutiveErrors: Int): Boolean {
        return quirkActive && consecutiveErrors >= 1
    }

    /**
     * Вычисляет задержку автопереподключения ExoPlayer (2.5с -> 4.5с -> 7.0с) при кратковременном обрыве Wi-Fi.
     */
    fun reconnectDelayMs(attemptNumber: Int): Long {
        return when (attemptNumber) {
            1 -> 2_500L
            2 -> 4_500L
            else -> 7_000L
        }
    }

    /**
     * Сдвиг индекса жанра/категории IPTV кнопками пульта ◀ / ▶ с циклическим переходом.
     * В полноэкранном режиме можно пропускать пустую вкладку «Избранные», чтобы не упираться в пустой список.
     */
    fun stepCategoryIndex(
        categoryIds: List<String>,
        currentCategoryId: String,
        delta: Int,
        skipFavoritesIfEmpty: Boolean = false,
        favoritesEmpty: Boolean = false,
        favoritesCategoryId: String = "favorites"
    ): Int? {
        if (categoryIds.isEmpty()) return null
        val size = categoryIds.size
        val curIdx = categoryIds.indexOf(currentCategoryId).let { if (it < 0) 0 else it }
        val step = if (delta >= 0) 1 else -1
        for (attempt in 1..size) {
            val candidate = ((curIdx + step * attempt) % size + size) % size
            val id = categoryIds[candidate]
            if (skipFavoritesIfEmpty && favoritesEmpty && id == favoritesCategoryId && size > 1) {
                continue
            }
            return candidate
        }
        return curIdx
    }

    private val russianHostSuffixes = listOf(
        ".ru", ".su", ".xn--p1ai", ".рф"
    )

    private val russianHostKeywords = listOf(
        "rt.com", "russiatoday", "sputniknews", "smotrim.", "vgtrk",
        "1tv.com", "ntv.", "matchtv.", "rutube.", "vkvideo.", "okko.",
        "mediavitrina", "cdnvideo.", "peers.tv", "tvzavr", "wink.",
        "kinopoisk.", "yandex.", "mail.ru", "iz.ru", "rbc.ru", "tvc.ru",
        "5-tv.", "ren.tv", "ctc.", "tnt-online", "tv3.ru", "friday.ru",
        "spastv", "tvzvezda", "tsargrad", "soloviev", "m24.ru", "360tv"
    )

    private val russianGroupKeywords = listOf(
        "russia", "россия", "российск", "рф"
    )

    private val russianChannelExactTokens = listOf(
        "первый канал", "1 канал", "первый hd", "channel one russia",
        "россия 1", "россия-1", "россия 24", "россия-24", "россия к", "россия культура",
        "russia 1", "russia 24", "russia today", "rtr planeta", "ртр планета",
        "нтв", "ntv", "тнт", "тнт4", "tnt", "стс", "стс love", "ctc",
        "рен тв", "рен-тв", "ren tv", "звезда", "телеканал звезда", "zvezda",
        "матч тв", "матч!", "match tv", "match!", "спас", "spas",
        "пятница!", "тв-3", "тв3", "tv-3", "твц", "тв центр", "tvc",
        "пятый канал", "5 канал (рф)", "отр", "домашний", "карусель",
        "соловьев", "соловьёв", "soloviev", "царьград", "tsargrad",
        "известия", "iz.ru", "рбк", "rbc", "москва 24", "moscow 24",
        "мир 24", "муз-тв", "муз тв", "ru.tv", "шансон тв", "суббота!",
        "ю тв", "че!", "sputnik", "спутник", "рт ", "rt ", "rt-", "rt:",
        "rt news", "rt documentary", "rt doc", "rt arabic", "rt español", "rt france", "rt de",
        "360°", "360 новости", "телеканал 360", "победа тв", "дом кино", "киносемья",
        "кинопремьера", "киносвидание", "кинохит (рф)", "мосфильм", "русский роман",
        "русский детектив", "русский бестселлер", "русский иллюзион", "наше новое кино",
        "телекафе", "бобёр", "бобер", "живая планета", "моя планета", "наука 2.0",
        "история (рф)", "авто плюс", "охота и рыбалка", "усадьба", "кхл тв", "khl"
    )

    /**
     * Фильтрует российские телеканалы из встроенных IPTV-плейлистов (по категории, tvg-id, домену потока,
     * группе и названию канала), не затрагивая украинские и международные телеканалы.
     */
    fun isRussianChannel(
        name: String,
        streamUrl: String,
        group: String = "",
        tvgId: String = "",
        categoryId: String = ""
    ): Boolean {
        if (categoryId.equals("rus", ignoreCase = true) || categoryId.equals("ru", ignoreCase = true)) {
            return true
        }
        val lowerTvg = tvgId.trim().lowercase(Locale.US)
        if (lowerTvg.endsWith(".ru") || lowerTvg.contains(".ru@") || lowerTvg.contains("@ru")) {
            return true
        }
        val host = extractUrlHost(streamUrl)
        if (host.isNotEmpty()) {
            if (russianHostSuffixes.any { host.endsWith(it) }) return true
            if (russianHostKeywords.any { host.contains(it) }) return true
        }
        val lowerGroup = group.trim().lowercase(Locale.getDefault())
        if (lowerGroup.isNotEmpty() && russianGroupKeywords.any { lowerGroup.contains(it) }) {
            return true
        }
        val normName = name.trim().lowercase(Locale.getDefault())
            .replace(Regex("""\s+"""), " ")
        if (normName.isEmpty()) return false
        if (normName == "rt" || normName == "рт") return true
        if (normName.contains("(ru)") || normName.contains("[ru]") || normName.endsWith(" ru")) {
            return true
        }
        return russianChannelExactTokens.any { token ->
            if (token.length <= 3) {
                // Короткие аббревиатуры ("нтв", "тнт", "стс", "отр", "рбк", "твц", "rt ", "ntv") проверяем по границам слов
                val cleanToken = token.trim()
                val regex = Regex("""(^|[\s(\[\-·/])${Regex.escape(cleanToken)}($|[\s)\]\-·/+!])""")
                regex.containsMatchIn(normName)
            } else {
                normName.contains(token)
            }
        }
    }

    private fun extractUrlHost(rawUrl: String): String {
        val afterScheme = rawUrl.trim().substringAfter("://", "").lowercase(Locale.US)
        if (afterScheme.isEmpty()) return ""
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        return hostPort.substringBefore(':').trim()
    }

    /**
     * Форматирует читаемую подпись аудио/субтитров для ТВ-меню.
     */
    fun formatTrackLabel(
        language: String?,
        label: String?,
        channelCount: Int,
        fallbackIndex: Int
    ): String {
        val langDisplay = language?.trim()?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }?.let { code ->
            when (code.lowercase(Locale.US)) {
                "ru", "rus" -> "Русский"
                "uk", "ukr" -> "Українська"
                "en", "eng" -> "English"
                "de", "deu", "ger" -> "Deutsch"
                "pl", "pol" -> "Polski"
                "fr", "fra", "fre" -> "Français"
                "es", "spa" -> "Español"
                else -> code.uppercase(Locale.US)
            }
        }
        val chSuffix = when {
            channelCount >= 6 -> " 5.1"
            channelCount == 2 -> " 2.0"
            else -> ""
        }
        val cleanLabel = label?.trim().orEmpty()
        return when {
            langDisplay != null && cleanLabel.isNotBlank() && !cleanLabel.equals(langDisplay, ignoreCase = true) ->
                "$langDisplay ($cleanLabel)$chSuffix"
            langDisplay != null -> "$langDisplay$chSuffix"
            cleanLabel.isNotBlank() -> "$cleanLabel$chSuffix"
            else -> "Дорожка #$fallbackIndex$chSuffix"
        }
    }
}

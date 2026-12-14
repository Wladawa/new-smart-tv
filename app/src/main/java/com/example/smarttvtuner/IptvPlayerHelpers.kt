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

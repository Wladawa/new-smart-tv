package com.example.smarttvtuner

import com.example.smarttvtuner.ui.theme.UiThemeStyle

/**
 * Этап S2: единый локальный роутер голосовых команд (0 мс, работает даже без Gemini)
 * и детектор симптомов ИИ-Доктора для безопасного самолечения перед эскалацией облачному агенту.
 */
object VoiceCommandAndDoctorRouter {

    enum class DoctorSymptom(val titleRu: String, val symptomTag: String) {
        TORRSERVE_DOWN("TorrServe", "doctor_torrserve"),
        LAMPA_ISSUE("Lampa", "doctor_lampa"),
        NO_SOUND("Звук", "doctor_sound"),
        WIFI_ISSUE("Сеть / Wi-Fi", "doctor_wifi"),
        SLOW_MEMORY("Память и скорость", "doctor_slow_memory"),
        VOICE_CHECK("Голос и микрофон", "doctor_voice"),
        GENERAL_CHECK("Диагностика ТВ", "doctor_general")
    }

    sealed interface LocalVoiceAction {
        data class AdjustVolume(val direction: VolumeDirection) : LocalVoiceAction
        data class OpenIptvCategory(val categoryId: String, val labelRu: String) : LocalVoiceAction
        data class SwitchTheme(val style: UiThemeStyle) : LocalVoiceAction
        data object CycleTheme : LocalVoiceAction
        data object CleanMemoryAndCaches : LocalVoiceAction
        data object RunSelfTest : LocalVoiceAction
        data object BootstrapCoreStack : LocalVoiceAction
        data class InstallCoreApp(val appId: String, val titleRu: String) : LocalVoiceAction
        data object SmartTubeGoogleSignInHelper : LocalVoiceAction
        data class RunDoctorHeal(val symptom: DoctorSymptom) : LocalVoiceAction
    }

    enum class VolumeDirection { UP, DOWN, MUTE, UNMUTE }

    fun normalizeQuery(raw: String): String {
        return raw.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^а-яa-z0-9+\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun matchLocalAction(rawQuery: String): LocalVoiceAction? {
        val q = normalizeQuery(rawQuery)
        if (q.isEmpty()) return null

        // 1. Громкость и звук (игнорируем жалобы «пропал звук» — их обработает ИИ-Доктор)
        val isSoundComplaint = q.contains("пропал") || q.contains("нет звук") ||
            q.contains("не работает звук") || q.contains("тихо слышно")
        if (!isSoundComplaint) {
            when {
                q.contains("выключи звук") || q.contains("выключить звук") ||
                    q.contains("без звука") || q == "мут" || q == "mute" ||
                    q.contains("убери звук") -> return LocalVoiceAction.AdjustVolume(VolumeDirection.MUTE)
                q.contains("включи звук") || q.contains("включить звук") ||
                    q.contains("верни звук") || q == "unmute" -> return LocalVoiceAction.AdjustVolume(VolumeDirection.UNMUTE)
                q.contains("громче") || q.contains("прибавь громк") || q.contains("добавь громк") ||
                    q.contains("увеличь громк") -> return LocalVoiceAction.AdjustVolume(VolumeDirection.UP)
                q.contains("тише") || q.contains("убавь громк") || q.contains("уменьши громк") ||
                    q.contains("потише") -> return LocalVoiceAction.AdjustVolume(VolumeDirection.DOWN)
            }
        }

        // 2. Темы оформления A / B / C
        if (q.contains("тем") || q.contains("оформлени") || q.contains("дизайн окон") || q.contains("стиль")) {
            when {
                q.contains("кинотеатр") || q.contains("тепл") || q.contains("стиль б") || q.contains("стиль b") ->
                    return LocalVoiceAction.SwitchTheme(UiThemeStyle.WARM_CINEMA)
                q.contains("бирюз") || q.contains("голуб") || q.contains("циан") || q.contains("стиль с") || q.contains("стиль c") ->
                    return LocalVoiceAction.SwitchTheme(UiThemeStyle.DEEP_CYAN)
                q.contains("гугл") || q.contains("google") || q.contains("бел") || q.contains("обсидиан") || q.contains("стиль а") || q.contains("стиль a") ->
                    return LocalVoiceAction.SwitchTheme(UiThemeStyle.OBSIDIAN_WHITE)
                q.contains("смени") || q.contains("помен") || q.contains("следующ") || q.contains("друг") ->
                    return LocalVoiceAction.CycleTheme
            }
        }

        // 3. Очистка памяти и кэша
        if ((q.contains("очист") || q.contains("освобод") || q.contains("почист") || q.contains("ускор")) &&
            (q.contains("памят") || q.contains("кэш") || q.contains("кеш") || q.contains("мусор") || q.contains("телевиз") || q.contains("приставк"))
        ) {
            return LocalVoiceAction.CleanMemoryAndCaches
        }

        // 4. Самопроверка ТВ
        if (q.contains("проверь телевиз") || q.contains("проверить телевиз") ||
            q.contains("проверь систем") || q.contains("самопроверк") ||
            q.contains("тест систем") || q.contains("проверь тв")
        ) {
            return LocalVoiceAction.RunSelfTest
        }

        // 5. Установка базового стека 4-в-1 (IPTV + Lampa + TorrServe + SmartTube)
        if (q.contains("установи") || q.contains("поставь") || q.contains("настрой")) {
            when {
                q.contains("баз") || q.contains("все приложен") || q.contains("все сразу") ->
                    return LocalVoiceAction.BootstrapCoreStack
                q.contains("торсерв") || q.contains("torrserve") || q.contains("торрент") ->
                    return LocalVoiceAction.InstallCoreApp("torrserve", "TorrServe")
                q.contains("смарттуб") || q.contains("смарт туб") || q.contains("smarttube") ->
                    return LocalVoiceAction.InstallCoreApp("smarttube", "SmartTube")
                q.contains("ламп") || q.contains("lampa") ->
                    return LocalVoiceAction.InstallCoreApp("lampa", "Lampa")
            }
        }

        // 6. Помощник входа в Google-аккаунт для SmartTube / YouTube
        if ((q.contains("войд") || q.contains("войт") || q.contains("вход") || q.contains("аккаунт") || q.contains("логин")) &&
            (q.contains("ютуб") || q.contains("youtube") || q.contains("смарттуб") || q.contains("smarttube") || q.contains("гугл") || q.contains("google"))
        ) {
            return LocalVoiceAction.SmartTubeGoogleSignInHelper
        }

        // 7. Жанры встроенного IPTV напрямую голосом («включи спорт», «включи новости», «включи детские»)
        val hasIptvVerb = q.startsWith("включи ") || q.startsWith("открой ") || q.startsWith("покажи ") ||
            q.contains("канал") || q.contains("иптв") || q.contains("iptv")
        if (hasIptvVerb && !q.contains("фильм ") && !q.contains("сериал ")) {
            when {
                q.contains("спорт") || q.contains("футбол") ->
                    return LocalVoiceAction.OpenIptvCategory("sport", "Спорт")
                q.contains("новост") ->
                    return LocalVoiceAction.OpenIptvCategory("news", "Новости")
                q.contains("детск") || q.contains("мульт") ->
                    return LocalVoiceAction.OpenIptvCategory("kids", "Детские")
                q.contains("музык") ->
                    return LocalVoiceAction.OpenIptvCategory("music", "Музыка")
                q.contains("украин") ->
                    return LocalVoiceAction.OpenIptvCategory("ua", "Украина")
                q.contains("кино") && (q.contains("канал") || q.contains("иптв") || q.contains("тв")) ->
                    return LocalVoiceAction.OpenIptvCategory("movies", "Кино")
            }
        }

        // 8. ИИ-Доктор: автодиагностика и безопасное локальное лечение при жалобах
        detectDoctorSymptom(q)?.let { symptom ->
            return LocalVoiceAction.RunDoctorHeal(symptom)
        }

        return null
    }

    fun detectDoctorSymptom(normalizedQuery: String): DoctorSymptom? {
        val q = normalizedQuery
        val isComplaint = q.contains("не работа") || q.contains("не груз") || q.contains("тормоз") ||
            q.contains("зависа") || q.contains("лага") || q.contains("пропал") ||
            q.contains("нет звук") || q.contains("нет интерн") || q.contains("не наход") ||
            q.contains("вылета") || q.contains("не открыв") || q.contains("почин") ||
            q.contains("исправ") || q.contains("сломал") || q.contains("глюч")

        if (!isComplaint) return null

        return when {
            q.contains("торсерв") || q.contains("torrserve") || q.contains("торрент") -> DoctorSymptom.TORRSERVE_DOWN
            q.contains("ламп") || q.contains("lampa") -> DoctorSymptom.LAMPA_ISSUE
            q.contains("звук") || q.contains("громк") || q.contains("не слышн") -> DoctorSymptom.NO_SOUND
            q.contains("вайфа") || q.contains("wi fi") || q.contains("wifi") || q.contains("интерн") || q.contains("сет") -> DoctorSymptom.WIFI_ISSUE
            q.contains("микрофон") || q.contains("голос") -> DoctorSymptom.VOICE_CHECK
            q.contains("тормоз") || q.contains("зависа") || q.contains("лага") || q.contains("медлен") || q.contains("памят") || q.contains("кино") -> DoctorSymptom.SLOW_MEMORY
            else -> null
        }
    }
}

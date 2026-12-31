package com.example.smarttvtuner

import android.content.Context
import androidx.compose.runtime.Immutable

@Immutable
data class WhatsNewTip(
    val emoji: String,
    val title: String,
    val description: String,
    val howToUse: String
)

@Immutable
data class WhatsNewRelease(
    val versionCode: Int,
    val versionName: String,
    val headline: String,
    val tips: List<WhatsNewTip>
)

enum class StartupExperience {
    NONE,
    WELCOME_WIZARD,
    WHATS_NEW
}

object ReleaseNotesManager {

    private const val PREFS_NAME = "launcher_prefs"
    private const val KEY_LAST_SEEN_WHATS_NEW_CODE = "last_seen_whats_new_version_code"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1"
    private const val KEY_PENDING_OTA_TAG = "pending_ota_release_tag"
    private const val KEY_PENDING_OTA_NOTES = "pending_ota_release_notes"

    fun decideStartupExperience(
        hasExistingUserState: Boolean,
        onboardingCompleted: Boolean,
        lastSeenWhatsNewCode: Int,
        currentVersionCode: Int
    ): StartupExperience {
        if (currentVersionCode <= 0) return StartupExperience.NONE
        if (lastSeenWhatsNewCode >= currentVersionCode) return StartupExperience.NONE
        return if (!hasExistingUserState && !onboardingCompleted && lastSeenWhatsNewCode <= 0) {
            StartupExperience.WELCOME_WIZARD
        } else {
            StartupExperience.WHATS_NEW
        }
    }

    fun getStartupExperience(context: Context, currentVersionCode: Int): StartupExperience {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasExisting = prefs.contains("favorite_packages") ||
            prefs.contains("afr_auto_bootstrapped_v1") ||
            prefs.contains("lampa_first_run_checked")
        val onboardingDone = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        val lastSeen = prefs.getInt(KEY_LAST_SEEN_WHATS_NEW_CODE, 0)
        return decideStartupExperience(
            hasExistingUserState = hasExisting,
            onboardingCompleted = onboardingDone,
            lastSeenWhatsNewCode = lastSeen,
            currentVersionCode = currentVersionCode
        )
    }

    fun markOnboardingCompleted(context: Context, currentVersionCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_COMPLETED, true)
            .putInt(KEY_LAST_SEEN_WHATS_NEW_CODE, currentVersionCode)
            .apply()
    }

    fun markWhatsNewSeen(context: Context, currentVersionCode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LAST_SEEN_WHATS_NEW_CODE, currentVersionCode)
            .apply()
    }

    fun savePendingOtaNotes(context: Context, tag: String, rawNotes: String) {
        val normalizedTag = tag.trim().removePrefix("v").removePrefix("V").trim()
        if (normalizedTag.isEmpty() || rawNotes.isBlank()) return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_OTA_TAG, normalizedTag)
            .putString(KEY_PENDING_OTA_NOTES, rawNotes.trim())
            .apply()
    }

    fun resolveForVersion(context: Context, versionCode: Int, versionName: String): WhatsNewRelease {
        val cleanVersion = versionName.trim().removePrefix("v").removePrefix("V")
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pendingTag = prefs.getString(KEY_PENDING_OTA_TAG, "").orEmpty()
            .trim().removePrefix("v").removePrefix("V")
        val pendingNotes = prefs.getString(KEY_PENDING_OTA_NOTES, "").orEmpty()

        val parsedOtaTips = if (pendingTag.equals(cleanVersion, ignoreCase = true) && pendingNotes.isNotBlank()) {
            parseReleaseNotesBullets(pendingNotes)
        } else {
            emptyList()
        }

        val curated = curatedReleaseForVersion(versionCode, cleanVersion)
        if (parsedOtaTips.isEmpty()) {
            return curated
        }

        val merged = buildList {
            addAll(parsedOtaTips)
            for (tip in curated.tips) {
                if (size >= 6) break
                if (none { it.title.equals(tip.title, ignoreCase = true) }) {
                    add(tip)
                }
            }
        }.take(6)

        return curated.copy(tips = merged)
    }

    fun parseReleaseNotesBullets(rawMarkdown: String): List<WhatsNewTip> {
        if (rawMarkdown.isBlank()) return emptyList()
        val boilerplateMarkers = listOf(
            "devicequirks isolation",
            "substance & wiring",
            "testdebugunittest",
            "lintvitalrelease",
            "assemblerelease",
            "автоматический релиз",
            "проверки перед публикацией"
        )

        val result = mutableListOf<WhatsNewTip>()
        for (rawLine in rawMarkdown.lineSequence()) {
            val trimmed = rawLine.trim()
            if (!trimmed.startsWith("-") && !trimmed.startsWith("*") && !trimmed.startsWith("•")) {
                continue
            }
            var line = trimmed.drop(1).trim()
            if (line.isBlank()) continue
            val lower = line.lowercase()
            if (boilerplateMarkers.any { lower.contains(it) }) continue

            // Очищаем markdown-ссылки, жирный шрифт и технические суффиксы (Closes #N)
            line = line
                .replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("\\s*\\(Closes\\s*#\\d+\\)", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (line.length < 8) continue

            val boldTitleMatch = Regex("^\\*\\*([^*]+)\\*\\*\\s*[:—\\-–]?\\s*(.*)$").find(line)
            val (rawTitle, rawDesc) = if (boldTitleMatch != null) {
                boldTitleMatch.groupValues[1].trim() to boldTitleMatch.groupValues[2].replace("**", "").trim()
            } else {
                val cleanPlain = line.replace("**", "").trim()
                val colonIdx = cleanPlain.indexOf(':')
                if (colonIdx in 4..42) {
                    cleanPlain.substring(0, colonIdx).trim() to cleanPlain.substring(colonIdx + 1).trim()
                } else {
                    "Улучшение New Smart" to cleanPlain
                }
            }

            val cleanDesc = rawDesc.ifBlank { rawTitle }
            result.add(
                WhatsNewTip(
                    emoji = pickEmojiForText("$rawTitle $cleanDesc"),
                    title = rawTitle,
                    description = cleanDesc,
                    howToUse = inferHowToUse("$rawTitle $cleanDesc")
                )
            )
            if (result.size >= 6) break
        }
        return result
    }

    private fun pickEmojiForText(text: String): String {
        val t = text.lowercase()
        return when {
            t.contains("погод") || t.contains("город") -> "🌤️"
            t.contains("iptv") || t.contains("канал") -> "📺"
            t.contains("голос") || t.contains("микрофон") || t.contains("ии") -> "🎙️"
            t.contains("lampa") || t.contains("фильм") || t.contains("жанр") || t.contains("поиск") -> "🎬"
            t.contains("настрой") || t.contains("мастер") || t.contains("понятный") -> "🧭"
            t.contains("безопас") || t.contains("ключ") -> "🛡️"
            else -> "✨"
        }
    }

    private fun inferHowToUse(text: String): String {
        val t = text.lowercase()
        return when {
            t.contains("погод") || t.contains("город") ->
                "Нажмите OK на погоде вверху экрана для прогноза; кнопка «📍 Город» или долгое OK — смена города."
            t.contains("iptv") || t.contains("канал") ->
                "Откройте ТВ-иконку вверху. При ошибке потока подождите 5 сек или нажмите OK на «Следующий»."
            t.contains("жанр") || t.contains("рекоменд") ->
                "Опуститесь вниз на полку «Рекомендации Lampa» и нажмите OK на первой плитке жанра."
            t.contains("голос") || t.contains("микрофон") ->
                "Нажмите кнопку микрофона на пульте (или ✨ вверху) и скажите название фильма или команду."
            t.contains("настрой") ->
                "Откройте значок шестерёнки ⚙️ справа вверху — основные пункты сразу на первом экране."
            else ->
                "Доступно сразу на главном экране; внизу всегда отображается подсказка кнопок пульта."
        }
    }

    private fun curatedReleaseForVersion(versionCode: Int, cleanVersion: String): WhatsNewRelease {
        if (cleanVersion == "2.1.0") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "С Новым 2027 годом! Новогодний релиз New Smart 2.1.0",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "🎄",
                        title = "Новогодняя и Рождественская заставки 2027",
                        description = "С 18:00 31.12.2026 до конца дня 01.01.2027 — открытка «С Новым 2027 Годом!», а с 10:00 06.01.2027 до 00:00 08.01.2027 — открытка «С Рождеством Христовым!». После праздников всё само вернётся к вашим обычным обоям.",
                        howToUse = "Включается и отключается полностью автоматически по времени телевизора."
                    ),
                    WhatsNewTip(
                        emoji = "📡",
                        title = "Кабельное цифровое ТВ (DVB-C / T2)",
                        description = "На телевизорах в верхней панели доступна кнопка «Кабель» для быстрого запуска встроенного тюнера, входов HDMI и поиска каналов.",
                        howToUse = "Короткое OK на «Кабель» — кабельное ТВ; долгое OK / Меню — входы и сканирование каналов."
                    ),
                    WhatsNewTip(
                        emoji = "🎙️",
                        title = "Стабильный голос и диагностика",
                        description = "Улучшена работа BLE-микрофона на Xiaomi TV Stick 4K и Xiaomi TV A2 (L50M7-EAEU), а также понятная диагностика статуса облачного ИИ-агента.",
                        howToUse = "Нажмите кнопку микрофона на пульте и говорите команду."
                    )
                )
            )
        }
        if (cleanVersion == "2.0.2") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "New Smart 2.0.2: кабельное цифровое ТВ и фикс голоса Xiaomi TV A2",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "📡",
                        title = "Кабельное цифровое ТВ (DVB-C / DVB-T2)",
                        description = "На телевизорах в верхней панели появилась кнопка «Кабель» для быстрого запуска встроенного цифрового ТВ-тюнера, входов HDMI и поиска каналов.",
                        howToUse = "Короткое OK на «Кабель» — сразу кабельное ТВ; долгое OK / Меню — выбор входов и сканирование каналов. Голосом: «включи кабельное» или «настрой кабельные каналы»."
                    ),
                    WhatsNewTip(
                        emoji = "🎙️",
                        title = "Исправлен микрофон на Xiaomi TV A2 / P1 (L50M7-EAEU)",
                        description = "Добавлен изолированный профиль для телевизоров Xiaomi Android TV 10/11: стабильное освобождение BLE-микрофона пульта 360°, автоперезапуск при 0-байтном старте и защита экрана от автовыключения.",
                        howToUse = "Нажмите кнопку микрофона на пульте и сразу диктуйте запрос ИИ-агенту."
                    ),
                    WhatsNewTip(
                        emoji = "🎮",
                        title = "Кнопка «Кабельное ТВ» для пульта",
                        description = "Кабельное цифровое ТВ теперь можно привязать к любой свободной кнопке пульта в «Режиме для продвинутых → Кнопки пульта».",
                        howToUse = "Настройки → Режим для продвинутых → Кнопки пульта."
                    )
                )
            )
        }
        if (cleanVersion == "2.0.1") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "New Smart 2.0.1: стабильный голос, точный поиск и лёгкий APK",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "🎙️",
                        title = "Голосовой ввод без перехвата Google Ассистентом",
                        description = "На Xiaomi TV Stick 4K (MiTV-AYFR0) микрофон пульта открывает ИИ-агент напрямую без полосы Google; на Amlogic W2 ускорен старт микрофона.",
                        howToUse = "Нажмите кнопку микрофона на пульте и сразу говорите команду — повторные запросы подряд тоже работают с первого раза."
                    ),
                    WhatsNewTip(
                        emoji = "🎬",
                        title = "Умный поиск кино, YouTube и LazyMedia",
                        description = "Прямой переход в поиск LazyMedia Deluxe, исправлен запуск YouTube-каналов («открой канал ...» больше не открывает IPTV), память старого фильма очищается автоматически.",
                        howToUse = "Скажите: «открой Дюну» или «открой в ютубе ...» — выберите нужный кинотеатр прямо под постером."
                    ),
                    WhatsNewTip(
                        emoji = "🇺🇦",
                        title = "Обновлённый характер ИИ-агента",
                        description = "ИИ-агент отвечает на русском или украинском языке, поддерживает независимость Украины и чётко отличает обычных людей от оккупантов.",
                        howToUse = "Задайте любой вопрос голосом или текстом в окне «ИИ-агент»."
                    ),
                    WhatsNewTip(
                        emoji = "⚡",
                        title = "Облегчённый современный APK (~3.8 МБ)",
                        description = "Ретро-ветка Android 7 вынесена отдельно, современное приложение стало чище и легче (Android 8.0+), плюс подправлены плитки погоды и иконки жанров IPTV.",
                        howToUse = "Все обновления и профили под конкретную приставку подтягиваются автоматически."
                    )
                )
            )
        }
        if (cleanVersion == "2.0.0") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "New Smart 2.0: лёгкий, стильный, всё работает сразу",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "🎬",
                        title = "Новый дизайн и 4K-обои",
                        description = "Тёплый кинотеатральный стиль B во всех окнах, заголовок «Избранное» над плитками, живая «Коллекция 4K (GitHub)» и Bing 4K UHD (3840×2160).",
                        howToUse = "Листайте обои кнопкой «Обои» вверху или клавишами CH+/CH-. Сменить стиль A/B/C можно в Настройках → «Оформление окон»."
                    ),
                    WhatsNewTip(
                        emoji = "🌤️",
                        title = "Погода на 3 дня с переключением стрелками",
                        description = "Сегодня — ближайшие 6 часов; Завтра и Послезавтра — температура, давление, направление и сила ветра, осадки.",
                        howToUse = "Нажмите OK на погоде вверху экрана, затем OK на любом дне. Стрелки ◀/▶ сразу меняют детали. Закрытие: ▲, Назад или Домой."
                    ),
                    WhatsNewTip(
                        emoji = "⚡",
                        title = "База 4-в-1 в одно нажатие",
                        description = "Встроенное IPTV + Lampa + TorrServe + SmartTube автоматически настраиваются и связываются (127.0.0.1:8090 и RAM-кэш под ваш ТВ).",
                        howToUse = "Откройте Настройки → «Кинотеатры и база» → «Установить и настроить базу 4-в-1»."
                    ),
                    WhatsNewTip(
                        emoji = "🎙️",
                        title = "Голосовой пульт и ИИ-Доктор",
                        description = "Мгновенные команды без ожидания: громкость, жанры IPTV, темы, очистка памяти, самопроверка, вход в SmartTube и автолечение сбоев.",
                        howToUse = "Нажмите микрофон или «ИИ-агент» вверху: «включи спорт», «громче», «очисти память», «не грузится Lampa»."
                    ),
                    WhatsNewTip(
                        emoji = "📺",
                        title = "Улучшенное IPTV и лёгкий APK",
                        description = "Убраны лишние каналы и утечки звука при выключении ТВ, жанры переключаются стрелками ◀/▶, а размер APK снижен до ~3.8 МБ.",
                        howToUse = "В плеере IPTV нажимайте ◀/▶ для быстрой смены жанра. Неиспользуемые модули очищаются сами через 14 дней."
                    ),
                    WhatsNewTip(
                        emoji = "🧭",
                        title = "Простые Настройки + «Для продвинутых»",
                        description = "На первом экране только 6 понятных пунктов. AFR, модули, пульт, полки, Bluetooth и диагностика собраны в «Режиме для продвинутых».",
                        howToUse = "Настройки → «Режим для продвинутых»."
                    )
                )
            )
        }
        if (cleanVersion == "1.9.1") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "Промежуточное обновление: проверка автоподключения Wi-Fi",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "📶",
                        title = "Временная автодиагностика Wi-Fi после включения",
                        description = "На телевизорах Xiaomi и приставках Mi Box 3 приложение тихо фиксирует технические параметры Wi-Fi при сбое автоподключения (без паролей, имён сетей и IP-адресов).",
                        howToUse = "Ничего нажимать не нужно: если сеть не поднялась сама, отчёт автоматически отправится после восстановления связи. В следующем патче проблема будет исправлена, а проверяльщик удалён."
                    ),
                    WhatsNewTip(
                        emoji = "🔄",
                        title = "Мгновенное обновление статуса сети",
                        description = "Значок Wi-Fi на верхней панели и в меню сети теперь обновляется сразу при подключении или потере соединения.",
                        howToUse = "Если сети нет, нажмите ▲ Вверх и выберите значок «Сеть», чтобы сразу открыть настройки Wi-Fi."
                    )
                )
            )
        }
        if (cleanVersion == "1.9.0") {
            return WhatsNewRelease(
                versionCode = versionCode,
                versionName = cleanVersion,
                headline = "Главный экран стал ещё понятнее с первого запуска",
                tips = listOf(
                    WhatsNewTip(
                        emoji = "🏷️",
                        title = "Понятные подписи кнопок вверху",
                        description = "Иконки верхней панели теперь раскрываются с названием при наведении, а внизу экрана появилась строка подсказок для пульта.",
                        howToUse = "Нажмите ▲ Вверх на пульте и двигайтесь вправо — каждая кнопка подпишется (ТВ, Обои, Поиск кино, Настройки)."
                    ),
                    WhatsNewTip(
                        emoji = "🌤️",
                        title = "Выпадающий прогноз и простой выбор города",
                        description = "Почасовой прогноз открывается аккуратной лентой карточек, а город можно определить авто или назвать голосом.",
                        howToUse = "Нажмите OK на погоде слева вверху → прокручивайте часы ◀ ▶ → в конце есть плитка «📍 Город»."
                    ),
                    WhatsNewTip(
                        emoji = "🎭",
                        title = "Видимая кнопка выбора жанра в Lampa",
                        description = "Не нужно гадать о скрытом нажатии ◀: перед постерами появилась отдельная плитка текущего жанра.",
                        howToUse = "Спуститесь к полке «Рекомендации Lampa» и нажмите OK на первой плитке жанра."
                    ),
                    WhatsNewTip(
                        emoji = "🧭",
                        title = "Упрощённые настройки и установка кино в 1 клик",
                        description = "Главное меню настроек очищено от сложных терминов, а при открытии фильма без кинотеатров можно сразу установить Lampa.",
                        howToUse = "Откройте ⚙️ Настройки (сложные опции вынесены в «Расширенные настройки»)."
                    ),
                    WhatsNewTip(
                        emoji = "📺",
                        title = "IPTV без зависаний и поиск фильмов без ключа ИИ",
                        description = "При сбое канала IPTV через 5 сек сам переключает на следующий рабочий, а голосовой поиск кино работает всегда через каталог.",
                        howToUse = "Откройте ТВ вверху или нажмите микрофон — всё работает сразу без лишних настроек."
                    )
                )
            )
        }

        return WhatsNewRelease(
            versionCode = versionCode,
            versionName = cleanVersion,
            headline = "Приложение успешно обновлено — все ваши настройки сохранены",
            tips = listOf(
                WhatsNewTip(
                    emoji = "🚀",
                    title = "Обновление до v$cleanVersion установлено",
                    description = "Улучшены стабильность работы на Android TV / Google TV, скорость запуска и исправлены найденные ошибки.",
                    howToUse = "Навигация пультом осталась прежней: ▲ вверх — ТВ, погода, обои и поиск; ▼ вниз — фильмы и все приложения."
                ),
                WhatsNewTip(
                    emoji = "🎬",
                    title = "Быстрый поиск фильмов и IPTV",
                    description = "Голосовой поиск находит фильмы по названию и открывает их в ваших любимых кинотеатрах.",
                    howToUse = "Нажмите кнопку микрофона или иконку ✨ вверху; для смены жанра в рекомендациях нажмите на первую плитку."
                ),
                WhatsNewTip(
                    emoji = "📖",
                    title = "Полная шпаргалка всегда под рукой",
                    description = "Если захотите вспомнить горячие клавиши пульта, настройку экрана или подключение с телефона — откройте справку.",
                    howToUse = "Нажмите «📖 ВСЕ ПОДСКАЗКИ» ниже или ⚙️ Настройки → Расширенные → Справка."
                )
            )
        )
    }
}

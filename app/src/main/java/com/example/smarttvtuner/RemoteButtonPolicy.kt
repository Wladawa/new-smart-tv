package com.example.smarttvtuner

import androidx.compose.runtime.Immutable

/**
 * Привязка аппаратной кнопки пульта ДУ к действию в New Smart.
 */
@Immutable
data class RemoteButtonBinding(
    val keyCode: Int,
    val keyLabel: String,
    val actionId: String,
    val actionLabel: String
)

/**
 * Чистая бизнес-логика переназначения кнопок пульта (без Android-зависимостей — покрыта JVM unit-тестами).
 * Защищает системные навигационные клавиши от случайного переназначения.
 */
object RemoteButtonPolicy {

    const val ACTION_LAUNCH_IPTV = "launch_iptv"
    const val ACTION_LAUNCH_CABLE_TV = "launch_cable_tv"
    const val ACTION_LAUNCH_AI_VOICE = "launch_ai_voice"
    const val ACTION_NEXT_WALLPAPER = "next_wallpaper"
    const val ACTION_SLEEP_NOW = "sleep_now"
    const val ACTION_OPEN_LAMPA = "open_lampa"
    const val ACTION_OPEN_SMARTTUBE = "open_smarttube"
    const val ACTION_OPEN_APP_PREFIX = "open_app:"

    // Виртуальные/системные коды брендовых кнопок пульта Xiaomi (GlobalKeyReceiver)
    const val KEYCODE_BRANDED_NETFLIX = 190       // KEYCODE_BUTTON_3 (com.droidlogic.GlobalKeyReceiver)
    const val KEYCODE_BRANDED_PRIME = 199         // KEYCODE_BUTTON_12 (partnercustomizer)
    const val KEYCODE_BRANDED_PATCHWALL = 200     // KEYCODE_BUTTON_13 (partnercustomizer)
    const val KEYCODE_BRANDED_MI_CHANNEL = 201    // KEYCODE_BUTTON_14 (partnercustomizer)

    /**
     * Сопоставление пакетов брендовых приложений, которые системный GlobalKeyReceiver на Xiaomi TV Stick 4K
     * запускает напрямую в обход AccessibilityService.onKeyEvent(), с их кодом кнопки для перехвата и захвата.
     */
    val BRANDED_BUTTON_PACKAGES: Map<String, Int> = mapOf(
        "com.netflix.ninja" to KEYCODE_BRANDED_NETFLIX,
        "com.amazon.amazonvideo.livingroom" to KEYCODE_BRANDED_PRIME,
        "com.mitv.tvhome.mitvplus" to KEYCODE_BRANDED_PATCHWALL,
        "com.mitv.tvhome.michannel" to KEYCODE_BRANDED_MI_CHANNEL
    )

    fun keyCodeForBrandedPackage(packageName: String): Int? {
        return BRANDED_BUTTON_PACKAGES[packageName.trim()]
    }

    // Коды ключевых системных кнопок (соответствуют android.view.KeyEvent.KEYCODE_*),
    // которые НИКОГДА нельзя переназначать, чтобы не сломать навигацию с пульта.
    private val PROTECTED_KEYCODES: Set<Int> = setOf(
        0,   // KEYCODE_UNKNOWN
        3,   // KEYCODE_HOME
        4,   // KEYCODE_BACK
        19,  // KEYCODE_DPAD_UP
        20,  // KEYCODE_DPAD_DOWN
        21,  // KEYCODE_DPAD_LEFT
        22,  // KEYCODE_DPAD_RIGHT
        23,  // KEYCODE_DPAD_CENTER
        24,  // KEYCODE_VOLUME_UP
        25,  // KEYCODE_VOLUME_DOWN
        26,  // KEYCODE_POWER
        66,  // KEYCODE_ENTER
        84,  // KEYCODE_SEARCH
        160, // KEYCODE_NUMPAD_ENTER
        164, // KEYCODE_VOLUME_MUTE
        219, // KEYCODE_ASSIST
        223, // KEYCODE_SLEEP
        224, // KEYCODE_WAKEUP
        231  // KEYCODE_VOICE_ASSIST
    )

    fun isRemappableKeyCode(keyCode: Int): Boolean {
        return keyCode > 0 && keyCode !in PROTECTED_KEYCODES
    }

    /**
     * Понятные названия распространённых кнопок на пультах Xiaomi / Google TV / Android TV.
     */
    fun describeKeyCode(keyCode: Int): String {
        return when (keyCode) {
            82 -> "Кнопка Меню (82)"
            165 -> "Кнопка INFO (165)"
            166 -> "Канал Вверх / CH+ (166)"
            167 -> "Канал Вниз / CH- (167)"
            170 -> "Кнопка TV / Live TV (170)"
            172 -> "Кнопка GUIDE / EPG (172)"
            174 -> "Кнопка Закладки (174)"
            175 -> "Кнопка Субтитры (175)"
            176 -> "Кнопка Настройки пульта (176)"
            178 -> "Кнопка Источник / Input (178)"
            183 -> "🔴 Красная кнопка (183)"
            184 -> "🟢 Зелёная кнопка (184)"
            185 -> "🟡 Жёлтая кнопка (185)"
            186 -> "🔵 Синяя кнопка (186)"
            188 -> "Кнопка пульта #1 (188)"
            189 -> "Кнопка пульта #2 (189)"
            190 -> "🎬 Кнопка Netflix (190)"
            191 -> "Кнопка Netflix / #4 (191)"
            192 -> "Кнопка Prime / #5 (192)"
            193 -> "Кнопка пульта #6 (193)"
            194 -> "Кнопка пульта #7 (194)"
            199 -> "📦 Кнопка Prime Video (199)"
            200 -> "📺 Кнопка PatchWall / Mi TV+ (200)"
            201 -> "📡 Кнопка Mi Channel / Live TV (201)"
            202 -> "🎯 Кнопка пульта Xiaomi (202)"
            229 -> "Кнопка Последние / Menu (229)"
            258 -> "Кнопка Приложения / PatchWall (258)"
            284 -> "Кнопка Все приложения (284)"
            else -> "Кнопка пульта (код $keyCode)"
        }
    }

    /**
     * Простой текстовый формат сериализации (без org.json, работает в чистых JVM-тестах и Android):
     * одна строка = keyCode|actionId|keyLabel|actionLabel
     */
    fun serializeBindings(bindings: List<RemoteButtonBinding>): String {
        return bindings
            .filter { isRemappableKeyCode(it.keyCode) && it.actionId.isNotBlank() }
            .sortedBy { it.keyCode }
            .joinToString("\n") { b ->
                val safeKey = b.keyLabel.replace("|", "/").replace("\n", " ").trim()
                val safeAct = b.actionLabel.replace("|", "/").replace("\n", " ").trim()
                "${b.keyCode}|${b.actionId.trim()}|$safeKey|$safeAct"
            }
    }

    fun deserializeBindings(raw: String): List<RemoteButtonBinding> {
        if (raw.isBlank()) return emptyList()
        val result = linkedMapOf<Int, RemoteButtonBinding>()
        raw.lineSequence().forEach { line ->
            val parts = line.split("|")
            if (parts.size >= 2) {
                val code = parts[0].trim().toIntOrNull() ?: return@forEach
                val actionId = parts[1].trim()
                if (isRemappableKeyCode(code) && actionId.isNotBlank()) {
                    val keyLabel = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: describeKeyCode(code)
                    val actionLabel = parts.getOrNull(3)?.takeIf { it.isNotBlank() } ?: defaultActionLabel(actionId)
                    result[code] = RemoteButtonBinding(code, keyLabel, actionId, actionLabel)
                }
            }
        }
        return result.values.sortedBy { it.keyCode }
    }

    fun defaultActionLabel(actionId: String): String {
        return when {
            actionId == ACTION_LAUNCH_IPTV -> "📺 Встроенное IPTV"
            actionId == ACTION_LAUNCH_AI_VOICE -> "🎙️ ИИ-помощник (голос)"
            actionId == ACTION_NEXT_WALLPAPER -> "🖼️ Следующие HD-обои"
            actionId == ACTION_SLEEP_NOW -> "🌙 Режим сна (часы)"
            actionId == ACTION_OPEN_LAMPA -> "🎬 Открыть LAMPA"
            actionId == ACTION_OPEN_SMARTTUBE -> "▶️ Открыть SmartTube / YouTube"
            actionId.startsWith(ACTION_OPEN_APP_PREFIX) ->
                "📦 ${actionId.removePrefix(ACTION_OPEN_APP_PREFIX)}"
            else -> actionId
        }
    }
}

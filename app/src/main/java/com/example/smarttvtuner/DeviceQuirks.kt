package com.example.smarttvtuner

import android.content.Context
import android.os.Build
import java.util.Locale

/**
 * Идентификатор конкретного ТВ-устройства для точечной изоляции исправлений (Device Quirks).
 *
 * КРИТИЧЕСКОЕ ПРАВИЛО:
 * Если неисправность проявляется на конкретной модели, прошивке, пульте или версии Android,
 * исправление ДОЛЖНО быть привязано через [DeviceMatcher] в [DeviceQuirks],
 * чтобы НЕ менять поведение и НЕ ломать остальные исправные устройства.
 */
data class DeviceIdentity(
    val manufacturer: String,
    val model: String,
    val device: String,
    val apiLevel: Int,
    val osKind: TvOsKind
) {
    companion object {
        fun fromCurrentDevice(context: Context): DeviceIdentity {
            val profile = TvPlatformDetector.detect(context.applicationContext)
            return DeviceIdentity(
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                device = Build.DEVICE.orEmpty(),
                apiLevel = Build.VERSION.SDK_INT,
                osKind = profile.osKind
            )
        }
    }
}

/**
 * Предикат совпадения с конкретным устройством/прошивкой.
 * Пустой [DeviceMatcher] без единого критерия намеренно ВСЕГДА возвращает false
 * (защита от случайного глобального применения квирка на все устройства).
 */
data class DeviceMatcher(
    val manufacturerContains: String? = null,
    val modelContains: String? = null,
    val deviceExact: String? = null,
    val minApi: Int? = null,
    val maxApi: Int? = null,
    val osKind: TvOsKind? = null
) {
    fun hasAnyConstraint(): Boolean {
        return !manufacturerContains.isNullOrBlank() ||
            !modelContains.isNullOrBlank() ||
            !deviceExact.isNullOrBlank() ||
            minApi != null ||
            maxApi != null ||
            osKind != null
    }

    fun matches(id: DeviceIdentity): Boolean {
        if (!hasAnyConstraint()) return false
        if (!manufacturerContains.isNullOrBlank() &&
            !id.manufacturer.contains(manufacturerContains, ignoreCase = true)
        ) {
            return false
        }
        if (!modelContains.isNullOrBlank() &&
            !id.model.contains(modelContains, ignoreCase = true)
        ) {
            return false
        }
        if (!deviceExact.isNullOrBlank() &&
            !id.device.equals(deviceExact, ignoreCase = true)
        ) {
            return false
        }
        if (minApi != null && id.apiLevel < minApi) return false
        if (maxApi != null && id.apiLevel > maxApi) return false
        if (osKind != null && id.osKind != osKind) return false
        return true
    }
}

data class DeviceQuirkRule(
    val id: String,
    val description: String,
    val matchers: List<DeviceMatcher>
) {
    fun matches(identity: DeviceIdentity): Boolean = matchers.any { it.matches(identity) }
}

data class DeviceQuirkProfile(
    val activeQuirkIds: Set<String> = emptySet(),
    val katnissReleaseDelayMs: Long = 280L,
    val bleRemotePostKatnissDelayMs: Long = 340L,
    val retryZeroAudioBleMicOnce: Boolean = false,
    val preferIntentSpeechForBleRemote: Boolean = false,
    val disableSetupWraithOnHomePin: Boolean = false,
    val forceStreamMusicVolumeAdjust: Boolean = false,
    val interceptBrandedGlobalKeyApps: Boolean = false,
    val disableAutoPowerOffOnTvPanel: Boolean = false,
    val preferIntentSpeechOnHyperOsTv: Boolean = false,
    val bypassAccessibilityKeyFilterForRemote: Boolean = false,
    val recoverAudioFocusAndBackoffInIptv: Boolean = false,
    val fastDirectSpeechStart: Boolean = false
) {
    fun hasQuirk(id: String): Boolean = id in activeQuirkIds
}

object DeviceQuirks {
    const val QUIRK_XIAOMI_GOOGLE_TV_SETUPWRAITH = "xiaomi_gtv11_setupwraith_home_hijack"
    const val QUIRK_XIAOMI_HYPEROS_MIC_RELEASE_DELAY = "xiaomi_hyperos_tv_mic_release_delay"
    const val QUIRK_XIAOMI_HYPEROS_TV_PANEL_POWER = "xiaomi_hyperos_tv_disable_auto_lock_screen"
    const val QUIRK_XIAOMI_HYPEROS_TV_VOICE = "xiaomi_hyperos_tv_intent_speech"
    const val QUIRK_MIBOX_LEGACY_VOLUME_ADJUST = "mibox_legacy_stream_music_volume"
    const val QUIRK_XIAOMI_STICK_4K_GLOBAL_KEYS = "xiaomi_stick_4k_global_key_branded_apps"
    const val QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY = "xiaomi_stick_4k_ble_mic_recovery"
    const val QUIRK_XIAOMI_TV_A2_P1_BLE_MIC = "xiaomi_tv_a2_p1_ble_mic_and_panel"
    const val QUIRK_XIAOMI_AFKR_REMOTE_PASSTHROUGH = "xiaomi_afkr_mibox3_remote_key_passthrough"
    const val QUIRK_TCL_GOOGLE_TV_AUDIO_FOCUS_RECOVERY = "tcl_gtv_iptv_audio_focus_recovery"
    const val QUIRK_W2_SLIMBOX_FAST_MIC = "w2_p281_slimbox_fast_direct_mic"
    const val QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT = "xiaomi_hyperos_wifi_reconnect_on_wake"

    /**
     * Реестр изолированных квирков для конкретных моделей/прошивок.
     * При добавлении нового device-specific исправления (вручную или облачным ИИ-агентом)
     * регистрируйте правило здесь с точным [DeviceMatcher] и добавляйте проверку в DeviceQuirksTest.
     */
    val rules: List<DeviceQuirkRule> = listOf(
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_GOOGLE_TV_SETUPWRAITH,
            description = "Xiaomi TV Box S 2nd Gen (MiTV-AFKR0 / jaws, Google TV 11): отключать tungsten.setupwraith при закреплении лаунчера",
            matchers = listOf(
                DeviceMatcher(modelContains = "MiTV-AFKR", osKind = TvOsKind.GOOGLE_TV, maxApi = 30),
                DeviceMatcher(deviceExact = "jaws", osKind = TvOsKind.GOOGLE_TV)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_HYPEROS_MIC_RELEASE_DELAY,
            description = "Xiaomi TV HyperOS (Android 13/14, MiTV-MZ* / L50MB): увеличенная пауза освобождения BT-микрофона Katniss (380 мс)",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-MZ", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L50M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L43M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L55M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L65M", minApi = 33)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_HYPEROS_TV_PANEL_POWER,
            description = "Xiaomi TV HyperOS (MiTV-MZTU0 / L32M..L75M, Android 13/14): отключить автовыключение экрана через GLOBAL_ACTION_LOCK_SCREEN, чтобы ТВ не выключался каждые 15 мин",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-MZ", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L32M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L43M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L50M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L55M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L65M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L75M", minApi = 33)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_HYPEROS_TV_VOICE,
            description = "Xiaomi TV HyperOS (MiTV-MZTU0 / L32M..L75M, Android 13/14): использовать системный ACTION_RECOGNIZE_SPEECH для стабильной работы BT-микрофона пульта",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-MZ", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L32M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L43M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L50M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L55M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L65M", minApi = 33),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L75M", minApi = 33)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_MIBOX_LEGACY_VOLUME_ADJUST,
            description = "Xiaomi Mi Box 3 / Mi Box 4 (Android TV 8/9, once/oneday): явная регулировка STREAM_MUSIC в IPTV-плеере",
            matchers = listOf(
                DeviceMatcher(modelContains = "MIBOX3", maxApi = 29),
                DeviceMatcher(modelContains = "MIBOX4", maxApi = 29),
                DeviceMatcher(deviceExact = "once", maxApi = 29),
                DeviceMatcher(deviceExact = "oneday", maxApi = 29)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_STICK_4K_GLOBAL_KEYS,
            description = "Xiaomi TV Stick 4K (MiTV-AYFR0 / soul, Android TV 11): перехват брендовых кнопок Netflix/Prime/PatchWall через окно, т.к. GlobalKeyReceiver перехватывает их до onKeyEvent",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-AYFR", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", deviceExact = "soul", maxApi = 31)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY,
            description = "Xiaomi TV Stick 4K (MiTV-AYFR0 / soul, Android TV 11): пауза 480 мс после закрытия Katniss PTT для освобождения AtvRemote.BleRemoteDevice + автоперезапуск при 0-байтном открытии BLE-микрофона (F04)",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-AYFR", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", deviceExact = "soul", maxApi = 31)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_TV_A2_P1_BLE_MIC,
            description = "Xiaomi TV A2 / P1 / P1E (L32M..L75M, L50M7-EAEU, MiTV-MOO*, Android TV 10/11): освобождение BLE-микрофона пульта 360° (480 мс + retry 0-audio + очистка voice_interaction_service при ADB) и защита ТВ-панели от автовыключения",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L32M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L43M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L50M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L55M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L65M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "L75M", maxApi = 31),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-MOO", maxApi = 31)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_AFKR_REMOTE_PASSTHROUGH,
            description = "Xiaomi TV Box S 2nd Gen (MiTV-AFKR0 / jaws) и Mi Box 3 (MIBOX3 / once): отключать FLAG_REQUEST_FILTER_KEY_EVENTS в AccessibilityService, чтобы аппаратные кнопки громкости и питания пульта Xiaomi RC проходили в систему напрямую",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-AFKR", maxApi = 30),
                DeviceMatcher(manufacturerContains = "Xiaomi", deviceExact = "jaws", maxApi = 30),
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MIBOX3", maxApi = 29),
                DeviceMatcher(manufacturerContains = "Xiaomi", deviceExact = "once", maxApi = 29)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_TCL_GOOGLE_TV_AUDIO_FOCUS_RECOVERY,
            description = "TCL Google TV (API 30+): восстановление AudioFocus и экспоненциальная пауза в IPTV после сетевой ошибки",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "TCL", osKind = TvOsKind.GOOGLE_TV, minApi = 30)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_W2_SLIMBOX_FAST_MIC,
            description = "Amlogic W2 / p281 (SlimBOXtv, Android TV 11): мгновенный старт SpeechRecognizer (0 мс) без ожидания SODA и с минимальной задержкой переоткрытия",
            matchers = listOf(
                DeviceMatcher(modelContains = "W2", deviceExact = "p281", maxApi = 31)
            )
        ),
        DeviceQuirkRule(
            id = QUIRK_XIAOMI_HYPEROS_WIFI_RECONNECT,
            description = "Xiaomi TV HyperOS (MiTV-MZTU0 / river, API 34): принудительное переподключение Wi-Fi при пробуждении, если сеть не поднялась за 2с",
            matchers = listOf(
                DeviceMatcher(manufacturerContains = "Xiaomi", modelContains = "MiTV-MZ", minApi = 34),
                DeviceMatcher(manufacturerContains = "Xiaomi", deviceExact = "river", minApi = 34)
            )
        )
    )

    fun resolve(identity: DeviceIdentity): DeviceQuirkProfile {
        val active = rules
            .filter { it.matches(identity) }
            .map { it.id }
            .toSet()

        return DeviceQuirkProfile(
            activeQuirkIds = active,
            katnissReleaseDelayMs = when {
                QUIRK_XIAOMI_HYPEROS_MIC_RELEASE_DELAY in active -> 380L
                QUIRK_XIAOMI_TV_A2_P1_BLE_MIC in active -> 340L
                QUIRK_W2_SLIMBOX_FAST_MIC in active -> 120L
                else -> 280L
            },
            bleRemotePostKatnissDelayMs = when {
                QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY in active -> 520L
                QUIRK_XIAOMI_TV_A2_P1_BLE_MIC in active -> 480L
                else -> 340L
            },
            retryZeroAudioBleMicOnce = QUIRK_XIAOMI_STICK_4K_BLE_MIC_RECOVERY in active ||
                QUIRK_XIAOMI_TV_A2_P1_BLE_MIC in active,
            preferIntentSpeechForBleRemote = false,
            disableSetupWraithOnHomePin = QUIRK_XIAOMI_GOOGLE_TV_SETUPWRAITH in active,
            forceStreamMusicVolumeAdjust = QUIRK_MIBOX_LEGACY_VOLUME_ADJUST in active,
            interceptBrandedGlobalKeyApps = QUIRK_XIAOMI_STICK_4K_GLOBAL_KEYS in active,
            disableAutoPowerOffOnTvPanel = QUIRK_XIAOMI_HYPEROS_TV_PANEL_POWER in active ||
                QUIRK_XIAOMI_TV_A2_P1_BLE_MIC in active,
            preferIntentSpeechOnHyperOsTv = false,
            bypassAccessibilityKeyFilterForRemote = QUIRK_XIAOMI_AFKR_REMOTE_PASSTHROUGH in active,
            recoverAudioFocusAndBackoffInIptv = QUIRK_TCL_GOOGLE_TV_AUDIO_FOCUS_RECOVERY in active,
            fastDirectSpeechStart = QUIRK_W2_SLIMBOX_FAST_MIC in active
        )
    }

    fun resolve(context: Context): DeviceQuirkProfile {
        val identity = DeviceIdentity.fromCurrentDevice(context)
        val base = resolve(identity)
        val remote = runCatching { RemoteQuirksManager.getCachedConfig(context) }.getOrNull()
        return RemoteQuirksManager.applyOverrides(base, identity, remote)
    }

    fun isQuirkActive(context: Context, quirkId: String): Boolean {
        return resolve(context).hasQuirk(quirkId)
    }

    fun formatActiveQuirksSummary(context: Context): String {
        val ids = resolve(context).activeQuirkIds
        return if (ids.isEmpty()) "none" else ids.sorted().joinToString(",")
    }

    /**
     * Удобный helper для точечных проверок модели/устройства без создания полного правила.
     */
    fun matchesCurrentDevice(context: Context, matcher: DeviceMatcher): Boolean {
        return matcher.matches(DeviceIdentity.fromCurrentDevice(context))
    }

    fun describeIdentity(identity: DeviceIdentity): String {
        return "${identity.manufacturer} ${identity.model} (${identity.device}, API ${identity.apiLevel}, ${identity.osKind.name.lowercase(Locale.US)})"
    }
}

package com.example.smarttvtuner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import androidx.compose.runtime.Immutable

@Immutable
data class CableTvInputOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val isTuner: Boolean,
    val hasSetup: Boolean,
    val packageName: String? = null
)

@Immutable
data class CableTvCapabilities(
    val isAvailable: Boolean = false,
    val hasHardwareTuner: Boolean = false,
    val tunerAppPackage: String? = null,
    val tunerAppLabel: String? = null,
    val inputs: List<CableTvInputOption> = emptyList()
)

/**
 * Поддержка кабельного и эфирного цифрового ТВ (DVB-C / DVB-T2 / Live TV / HDMI-входы)
 * для телевизоров Smart TV (Xiaomi TV, Google TV, TCL, Sony, Philips, Hisense и др.).
 * На ТВ-стиках и приставках без аппаратного тюнера автоматически скрыт (isAvailable = false).
 */
object DigitalCableTvManager {

    val KNOWN_TV_TUNER_PACKAGES: List<String> = listOf(
        "com.xiaomi.tv.tvplayer",
        "com.google.android.tv",
        "com.android.tv",
        "com.tcl.tv",
        "com.tcl.livetv",
        "com.sony.dtv.tvx",
        "org.droidtv.playtv",
        "com.hisense.tv.livetv",
        "com.jamdeo.tv.livetv",
        "com.mediatek.wwtv.tvcenter",
        "com.droidlogic.droidtv",
        "com.realtek.tv"
    )

    /**
     * Виртуальные/стриминговые TvInputService (Xiaomi TV+, VLC и т.д.), которые регистрируются
     * в TIF как TYPE_TUNER, но НЕ являются физическим антенным/кабельным DVB-тюнером.
     */
    val NON_HARDWARE_TUNER_PACKAGES: Set<String> = setOf(
        "com.mitv.tvhome.mitvplus",
        "org.videolan.vlc",
        "com.google.android.videos",
        "com.plexapp.android",
        "tv.pluto.android",
        "com.tubitv",
        "com.haystack.android"
    )

    fun isVirtualStreamingInput(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        return pkg.isNotEmpty() && pkg in NON_HARDWARE_TUNER_PACKAGES
    }

    /**
     * Классификация типа входа Android TV Input Framework (чистая функция для unit-тестов).
     * Возвращает пару: (читаемое название категории, является ли аппаратным ТВ-тюнером).
     */
    fun classifyTvInputType(type: Int): Pair<String, Boolean> = when (type) {
        TvInputInfo.TYPE_TUNER -> "Цифровой ТВ-тюнер (DVB-C / DVB-T2)" to true
        TvInputInfo.TYPE_HDMI -> "HDMI-вход" to false
        TvInputInfo.TYPE_COMPOSITE -> "AV-вход (Composite)" to false
        TvInputInfo.TYPE_COMPONENT -> "Компонентный вход" to false
        TvInputInfo.TYPE_VGA -> "VGA-вход" to false
        TvInputInfo.TYPE_DVI -> "DVI-вход" to false
        TvInputInfo.TYPE_DISPLAY_PORT -> "DisplayPort" to false
        else -> "ТВ-источник" to false
    }

    /**
     * Определяет голосовые команды запуска кабельного / эфирного цифрового ТВ.
     */
    fun isCableTvVoiceIntent(rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (q.isBlank()) return false
        if (q.contains("iptv") || q.contains("иптв") || q.contains("айпи")) return false
        val directSignals = listOf(
            "кабельн", "кабель тв", "цифровое тв", "цифрового тв", "цифрове тб", "цифрового тб", "кабельне",
            "тв тюнер", "тв-тюнер", "тюнер", "антенн", "антен",
            "эфирное тв", "эфирного тв", "ефірне тб", "ефірного тб", "dvb-c", "dvb-t2", "dvb c", "dvb t2",
            "т2", "t2", "live tv", "живое тв", "обычное тв", "телевизор каналы"
        )
        return directSignals.any { q.contains(it) }
    }

    /**
     * Определяет голосовые команды настройки / сканирования каналов кабельного ТВ.
     */
    fun isCableTvScanVoiceIntent(rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (!isCableTvVoiceIntent(q)) return false
        return listOf("настро", "поиск", "сканир", "найти канал", "знайди канал", "пошук").any { q.contains(it) }
    }

    fun detectCapabilities(context: Context): CableTvCapabilities {
        val pm = context.packageManager
        val tvInputManager = runCatching {
            context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        }.getOrNull()

        val rawInputs = runCatching { tvInputManager?.tvInputList.orEmpty() }.getOrDefault(emptyList())
        val mappedInputs = mutableListOf<CableTvInputOption>()
        var hasHardwareTuner = false

        for (info in rawInputs) {
            if (info.isHidden(context)) continue
            val pkg = runCatching { info.serviceInfo?.packageName }.getOrNull()
            val (categoryLabel, isRawTuner) = classifyTvInputType(info.type)
            val isTuner = isRawTuner && !isVirtualStreamingInput(pkg)
            if (isTuner) hasHardwareTuner = true
            val label = runCatching { info.loadCustomLabel(context)?.toString()?.trim() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { info.loadLabel(context)?.toString()?.trim() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                ?: categoryLabel
            val hasSetup = runCatching { info.createSetupIntent() != null }.getOrDefault(false)
            mappedInputs.add(
                CableTvInputOption(
                    id = info.id,
                    title = label,
                    subtitle = categoryLabel,
                    isTuner = isTuner,
                    hasSetup = hasSetup,
                    packageName = pkg
                )
            )
        }

        // Сначала аппаратные тюнеры (DVB-C / DVB-T2), затем HDMI и прочие входы
        val sortedInputs = mappedInputs.sortedWith(
            compareByDescending<CableTvInputOption> { it.isTuner }
                .thenBy { it.title.lowercase() }
        )

        val installedTunerPkg = KNOWN_TV_TUNER_PACKAGES.firstOrNull { pkg ->
            TvPlatformDetector.isPackageInstalled(context, pkg)
        }
        val installedTunerLabel = installedTunerPkg?.let { pkg ->
            runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString().trim().takeIf { it.isNotBlank() }
            }.getOrNull()
        }

        val platform = TvPlatformDetector.detect(context)
        val isPanel = platform.formFactor == DeviceFormFactor.SMART_TV_PANEL
        val isAvailable = isPanel || (platform.formFactor != DeviceFormFactor.TV_STICK && hasHardwareTuner)

        return CableTvCapabilities(
            isAvailable = isAvailable,
            hasHardwareTuner = hasHardwareTuner,
            tunerAppPackage = installedTunerPkg,
            tunerAppLabel = installedTunerLabel,
            inputs = sortedInputs
        )
    }

    /**
     * Открывает кабельное / эфирное цифровое ТВ (нативный ТВ-тюнер телевизора).
     */
    fun launchCableTv(context: Context, preferredInputId: String? = null): Pair<Boolean, String> {
        val pm = context.packageManager
        val caps = detectCapabilities(context)
        if (!caps.isAvailable) {
            return false to "На этом устройстве нет встроенного кабельного ТВ-тюнера. Используйте раздел «ТВ» (IPTV)."
        }

        val targetInput = preferredInputId?.let { id -> caps.inputs.firstOrNull { it.id == id } }
            ?: caps.inputs.firstOrNull { it.isTuner }

        // 1. Если выбран конкретный вход TIF — открываем его каналы через TvContract
        if (targetInput != null) {
            val inputUri = runCatching { TvContract.buildChannelsUriForInput(targetInput.id) }.getOrNull()
            if (inputUri != null) {
                val inputIntent = Intent(Intent.ACTION_VIEW, inputUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (tryLaunchResolvedTvIntent(context, pm, inputIntent)) {
                    return true to "Открываю «${targetInput.title}»…"
                }
            }
        }

        // 2. Прямой запуск установленного OEM-приложения ТВ-тюнера (Xiaomi TV Player, Google Live TV, TCL, Sony, Philips и др.)
        val preferredPkg = targetInput?.packageName?.takeIf { it in KNOWN_TV_TUNER_PACKAGES }
            ?: caps.tunerAppPackage
        if (!preferredPkg.isNullOrBlank()) {
            val appIntent = pm.getLeanbackLaunchIntentForPackage(preferredPkg)
                ?: pm.getLaunchIntentForPackage(preferredPkg)
            if (appIntent != null) {
                VoiceButtonService.allowExplicitPackageLaunch(preferredPkg, 15_000L)
                appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val ok = runCatching { context.startActivity(appIntent); true }.getOrDefault(false)
                if (ok) {
                    val label = caps.tunerAppLabel ?: "Кабельное ТВ"
                    return true to "Открываю $label…"
                }
            }
        }

        // 3. Стандартный Android TV Input Framework Live TV intent
        val liveChannelsIntent = Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryLaunchResolvedTvIntent(context, pm, liveChannelsIntent)) {
            return true to "Открываю цифровое ТВ…"
        }

        return false to "Не найдено приложение ТВ-тюнера на этом телевизоре."
    }

    /**
     * Запускает встроенный в телевизор мастер поиска/сканирования каналов DVB-C / DVB-T2.
     */
    fun launchChannelScan(context: Context, preferredInputId: String? = null): Pair<Boolean, String> {
        val tvInputManager = runCatching {
            context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        }.getOrNull()
        val inputs = runCatching { tvInputManager?.tvInputList.orEmpty() }.getOrDefault(emptyList())

        val targetInfo = preferredInputId?.let { id -> inputs.firstOrNull { it.id == id } }
            ?: inputs.firstOrNull { it.type == TvInputInfo.TYPE_TUNER && !it.isHidden(context) }
            ?: inputs.firstOrNull { !it.isHidden(context) }

        val setupIntent = runCatching { targetInfo?.createSetupIntent() }.getOrNull()
        if (setupIntent != null) {
            targetInfo?.serviceInfo?.packageName?.let { pkg ->
                VoiceButtonService.allowExplicitPackageLaunch(pkg, 30_000L)
            }
            setupIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { context.startActivity(setupIntent); true }.getOrDefault(false)
            if (ok) {
                return true to "Открываю поиск цифровых каналов (DVB-C / DVB-T2)…"
            }
        }

        // Фоллбэк: открываем сам ТВ-тюнер, где пользователь может запустить автопоиск каналов
        return launchCableTv(context, preferredInputId)
    }

    private fun tryLaunchResolvedTvIntent(
        context: Context,
        pm: PackageManager,
        intent: Intent
    ): Boolean {
        val resolved = runCatching {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull() ?: return false
        val pkg = resolved.activityInfo?.packageName?.trim().orEmpty()
        if (pkg.isBlank() || pkg == context.packageName || pkg == "android") return false
        VoiceButtonService.allowExplicitPackageLaunch(pkg, 15_000L)
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }
}

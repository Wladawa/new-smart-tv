package com.example.smarttvtuner

import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.Window
import com.example.smarttvtuner.model.AfrConfigState
import com.example.smarttvtuner.model.AfrDisplayDiagnostics
import com.example.smarttvtuner.model.AfrPlayerProfile
import com.example.smarttvtuner.model.AfrSupportTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class AfrAppliedResult(
    val sourceFps: Float,
    val targetHz: Float,
    val switchedDisplayMode: Boolean,
    val appliedSurfaceRate: Boolean,
    val badgeText: String
)

class AfrManager(private val context: Context) {

    companion object {
        private const val PREFS_NAME = "afr_prefs"
        private const val KEY_ENABLED = "afr_enabled"
        private const val KEY_ALLOW_NON_SEAMLESS = "afr_allow_non_seamless"
        private const val KEY_MATCH_FRACTIONAL = "afr_match_fractional"
        private const val KEY_MATCH_RESOLUTION = "afr_match_resolution"
        private const val KEY_RESTORE_ON_EXIT = "afr_restore_on_exit"
        private const val KEY_BOOSTED_PKGS = "afr_boosted_pkgs"
        private const val KEY_LAST_REPORT = "afr_last_report"

        const val BUILTIN_IPTV_PKG = "builtin://smarttv.iptv"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val displayManager: DisplayManager?
        get() = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, true)
    fun isAllowNonSeamless(): Boolean {
        val defaultVal = TvPlatformDetector.detect(context).tuning.defaultAfrAllowNonSeamless
        return prefs.getBoolean(KEY_ALLOW_NON_SEAMLESS, defaultVal)
    }
    fun isMatchFractional(): Boolean = prefs.getBoolean(KEY_MATCH_FRACTIONAL, true)
    fun isMatchResolution(): Boolean = prefs.getBoolean(KEY_MATCH_RESOLUTION, false)
    fun isRestoreOnExit(): Boolean = prefs.getBoolean(KEY_RESTORE_ON_EXIT, true)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun setAllowNonSeamless(allow: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_NON_SEAMLESS, allow).apply()
    }

    fun setMatchFractional(match: Boolean) {
        prefs.edit().putBoolean(KEY_MATCH_FRACTIONAL, match).apply()
    }

    fun setMatchResolution(match: Boolean) {
        prefs.edit().putBoolean(KEY_MATCH_RESOLUTION, match).apply()
    }

    fun setRestoreOnExit(restore: Boolean) {
        prefs.edit().putBoolean(KEY_RESTORE_ON_EXIT, restore).apply()
    }

    private fun getBoostedPackages(): Set<String> =
        prefs.getStringSet(KEY_BOOSTED_PKGS, emptySet())?.toSet() ?: emptySet()

    private fun saveBoostedPackages(pkgs: Set<String>) {
        prefs.edit().putStringSet(KEY_BOOSTED_PKGS, pkgs).apply()
    }

    private fun getDefaultDisplay(): Display? =
        displayManager?.getDisplay(Display.DEFAULT_DISPLAY)

    fun buildInitialState(): AfrConfigState {
        val players = discoverSupportedPlayers()
        val preferred = players.firstOrNull { it.tier == AfrSupportTier.NATIVE_PLAYER_AFR }?.title
            ?: "SmartTV IPTV"
        return AfrConfigState(
            enabled = isEnabled(),
            allowNonSeamless = isAllowNonSeamless(),
            matchFractional = isMatchFractional(),
            matchResolution = isMatchResolution(),
            restoreOnExit = isRestoreOnExit(),
            preferredPlayerLabel = preferred,
            diagnostics = buildLocalDisplayDiagnostics(),
            players = players,
            lastApplyReport = prefs.getString(KEY_LAST_REPORT, "").orEmpty()
        )
    }

    /**
     * Быстрая локальная диагностика DisplayManager без ADB (мгновенно для старта UI).
     */
    fun buildLocalDisplayDiagnostics(): AfrDisplayDiagnostics {
        val display = getDefaultDisplay()
        val activeMode = display?.mode
        val supportedModes = display?.supportedModes?.toList().orEmpty()
        val activeW = activeMode?.physicalWidth ?: 1920
        val activeH = activeMode?.physicalHeight ?: 1080
        val activeHz = activeMode?.refreshRate ?: 60f
        val modeLabel = "${activeW}×${activeH} @ ${formatHz(activeHz)} Гц"

        val rates = supportedModes.map { it.refreshRate }
            .distinctBy { (it * 100f).roundToInt() }
            .sorted()
        val ratesText = if (rates.size > 1) {
            rates.joinToString(" / ") { formatHz(it) } + " Гц"
        } else {
            "${formatHz(activeHz)} Гц (1 режим в Android API)"
        }

        val androidVer = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        val matchPrefLabel = readSystemMatchFrameRateLocal()
        val hasTqa = isPackageInstalled("dev.vodik7.tvquickactions")

        return AfrDisplayDiagnostics(
            activeModeLabel = modeLabel,
            activeRefreshRate = activeHz,
            androidSupportedModesCount = supportedModes.size.coerceAtLeast(1),
            tvEdidRatesSummary = ratesText,
            supports4k = supportedModes.any { it.physicalHeight >= 2100 } || activeH >= 2100,
            supports24p = rates.any { it in 23.5f..24.5f },
            supportsFractional = rates.any { isFractionalRate(it) },
            isAmlogicSingleModeLock = supportedModes.size <= 1 && Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
            androidVersionLabel = androidVer,
            systemMatchFrameRateLabel = matchPrefLabel,
            hasTvQuickActions = hasTqa,
            recommendation = buildRecommendation(
                activeHz = activeHz,
                supportedCount = supportedModes.size,
                hasTvQuickActions = hasTqa,
                supports24p = rates.any { it in 23.5f..24.5f },
                supports4k = supportedModes.any { it.physicalHeight >= 2100 }
            )
        )
    }

    /**
     * Полная диагностика дисплея и HDMI EDID (включая Amlogic MesonHwc2 / SurfaceFlinger через ADB).
     */
    suspend fun inspectDisplayDiagnostics(adbManager: AdbManager): AfrDisplayDiagnostics =
        withContext(Dispatchers.IO) {
            val base = buildLocalDisplayDiagnostics()
            val sfDump = adbManager.executeShell(
                "dumpsys SurfaceFlinger | grep -A 38 'Connector (HDMI'"
            ).getOrDefault("")
            val hwcModeDump = adbManager.executeShell(
                "dumpsys SurfaceFlinger | grep -E 'FixedSizeModeMgr|ModePolicy'"
            ).getOrDefault("")

            val parsedRates = mutableListOf<Float>()
            var edid4k = base.supports4k
            var edid24p = base.supports24p
            var edidFractional = base.supportsFractional

            if (sfDump.isNotBlank()) {
                val lineRegex = Regex(
                    """\|\s*([0-9a-zA-Z_]+)\s*\|\s*([0-9]+(?:\.[0-9]+)?)\s*\|\s*(\d+)\s*\|\s*(\d+)"""
                )
                sfDump.lineSequence().forEach { line ->
                    val m = lineRegex.find(line) ?: return@forEach
                    val modeName = m.groupValues[1].lowercase(Locale.US)
                    val hz = m.groupValues[2].toFloatOrNull() ?: return@forEach
                    val height = m.groupValues[4].toIntOrNull() ?: 0
                    if (modeName.contains("dummy") || hz < 20f || hz > 145f) return@forEach
                    if (height >= 2100) edid4k = true
                    if (hz in 23.5f..24.5f) edid24p = true
                    if (isFractionalRate(hz)) edidFractional = true
                    parsedRates.add(hz)
                }
            }

            val distinctEdidRates = parsedRates
                .distinctBy { (it * 100f).roundToInt() }
                .filter { it in 23f..125f && !isOddPcRate(it) }
                .sorted()

            val edidSummary = if (distinctEdidRates.isNotEmpty()) {
                val resTag = if (edid4k) "4K/FHD · " else "FHD · "
                resTag + distinctEdidRates.joinToString(" / ") { formatHz(it) } + " Гц"
            } else {
                base.tvEdidRatesSummary
            }

            val isAmlogicFixed = hwcModeDump.contains("FixedSizeModeMgr", ignoreCase = true) &&
                base.androidSupportedModesCount <= 1

            val sysMatchLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val raw = adbManager.executeShell("settings get global match_content_frame_rate")
                    .getOrDefault("").trim()
                when (raw) {
                    "2" -> "Системный AFR: Всегда (Android 12+)"
                    "1" -> "Системный AFR: Бесшовный (Android 12+)"
                    "0" -> "Системный AFR: Выключен"
                    else -> base.systemMatchFrameRateLabel
                }
            } else {
                if (isAmlogicFixed) {
                    "Android 11 Amlogic: Surface AFR + AFR плееров"
                } else {
                    "Android ${Build.VERSION.RELEASE}: Display.Mode + Surface AFR"
                }
            }

            val recommendation = buildRecommendation(
                activeHz = base.activeRefreshRate,
                supportedCount = base.androidSupportedModesCount,
                hasTvQuickActions = base.hasTvQuickActions,
                supports24p = edid24p,
                supports4k = edid4k,
                isAmlogicFixed = isAmlogicFixed
            )

            base.copy(
                tvEdidRatesSummary = edidSummary,
                supports4k = edid4k,
                supports24p = edid24p,
                supportsFractional = edidFractional,
                isAmlogicSingleModeLock = isAmlogicFixed,
                systemMatchFrameRateLabel = sysMatchLabel,
                recommendation = recommendation
            )
        }

    private fun readSystemMatchFrameRateLocal(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return runCatching {
                val pref = displayManager?.matchContentFrameRateUserPreference
                when (pref) {
                    DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS -> "Системный AFR: Всегда (Android 12+)"
                    DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER -> "Системный AFR: Выключен"
                    1 -> "Системный AFR: Бесшовный (Android 12+)"
                    else -> "Android ${Build.VERSION.RELEASE}: Нативный AFR"
                }
            }.getOrDefault("Android ${Build.VERSION.RELEASE}: Нативный AFR")
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "Android 11: Surface.setFrameRate + AFR плееров"
        } else {
            "Android ${Build.VERSION.RELEASE}: Display.Mode AFR"
        }
    }

    private fun buildRecommendation(
        activeHz: Float,
        supportedCount: Int,
        hasTvQuickActions: Boolean,
        supports24p: Boolean,
        supports4k: Boolean,
        isAmlogicFixed: Boolean = false
    ): String {
        val parts = mutableListOf<String>()
        if (abs(activeHz - 50f) < 0.5f && supports24p) {
            parts.add(
                "Сейчас экран в 50 Гц — для фильмов (23.976/24/60 fps) лучше выставить 60 Гц (или 4K 60 Гц) в «Экран ТВ»."
            )
        }
        if (isAmlogicFixed && hasTvQuickActions) {
            parts.add(
                "Обнаружен tvQuickActions: не включайте AFR одновременно в плеере и в tvQuickActions, чтобы избежать двойного моргания."
            )
        } else if (isAmlogicFixed) {
            parts.add(
                "Прошивка Amlogic Android 11 отдаёт 1 режим в Display API — для кино в LAMPA/NUM выберите внешним плеером Vimu или Nova с их AFR."
            )
        } else if (supportedCount > 1 && supports4k) {
            parts.add(
                "Приставка и ТВ поддерживают полную смену герцовки (${if (supports24p) "включая 23.976/24p" else "50/60 Гц"})."
            )
        }
        return parts.joinToString(" ")
    }

    /**
     * Сканирует установленные видеоплееры и кино-агрегаторы и строит профиль AFR для каждого.
     */
    fun discoverSupportedPlayers(): List<AfrPlayerProfile> {
        val boosted = getBoostedPackages()
        val list = mutableListOf<AfrPlayerProfile>()
        val enabledNow = isEnabled()

        // 1. Встроенный SmartTV IPTV (Media3 ExoPlayer — управляется напрямую из New Smart)
        list.add(
            AfrPlayerProfile(
                id = "builtin_iptv",
                title = "SmartTV IPTV (встроенный)",
                packageName = BUILTIN_IPTV_PKG,
                tier = AfrSupportTier.BUILTIN_CONTROLLED,
                badgeText = if (enabledNow) "✓ AFR активен" else "AFR выкл",
                badgeColorHex = if (enabledNow) 0xFF10B981 else 0xFF64748B,
                setupHint = "Media3 ExoPlayer: автоподстройка Display.Mode + Surface.setFrameRate и возврат частоты при выходе.",
                permissionsBoosted = true
            )
        )

        data class Candidate(
            val id: String,
            val title: String,
            val packages: List<String>,
            val tier: AfrSupportTier,
            val badgeText: String,
            val badgeColorHex: Long,
            val setupHint: String
        )

        val candidates = listOf(
            Candidate(
                id = "vimu",
                title = "Vimu Media Player",
                packages = listOf("net.gtvbox.videoplayer"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "★ Лучший AFR",
                badgeColorHex = 0xFF10B981,
                setupHint = "Настройки → Видео / Движок → Автоподстройка частоты (AFR): Вкл (23.976/24/50/60 Гц). Рекомендуется как внешний плеер для LAMPA и NUM."
            ),
            Candidate(
                id = "smarttube",
                title = "SmartTube",
                packages = listOf(
                    "org.smarttube.stable",
                    "org.smarttube.beta",
                    "com.teamsmart.videomanager.tv",
                    "com.liskovsoft.smarttubetv"
                ),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "✓ Нативный AFR",
                badgeColorHex = 0xFF22C55E,
                setupHint = "Настройки → Видеоплеер → Автофреймрейт (AFR): Вкл + дробные частоты (23.976/29.97/59.94)."
            ),
            Candidate(
                id = "nova",
                title = "Nova Video Player",
                packages = listOf("org.courville.nova", "com.archos.mediacenter.videofree"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "✓ Нативный AFR",
                badgeColorHex = 0xFF22C55E,
                setupHint = "Настройки → Видео → Автосмена частоты обновления экрана (Refresh rate switching): Вкл."
            ),
            Candidate(
                id = "kodi",
                title = "Kodi",
                packages = listOf("org.xbmc.kodi"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "★ Эталонный AFR",
                badgeColorHex = 0xFF10B981,
                setupHint = "Настройки → Плеер → Видео → Подстраивать частоту экрана: «При запуске и остановке»."
            ),
            Candidate(
                id = "just_player",
                title = "Just (Video) Player",
                packages = listOf("com.brouken.player"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "✓ Нативный AFR",
                badgeColorHex = 0xFF22C55E,
                setupHint = "Встроенный Media3/ExoPlayer AFR работает автоматически (23.976/24/25/50/60 Гц)."
            ),
            Candidate(
                id = "vlc",
                title = "VLC for Android",
                packages = listOf("org.videolan.vlc"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "✓ Нативный AFR",
                badgeColorHex = 0xFF38BDF8,
                setupHint = "Настройки → Видео → Подбирать частоту кадров дисплея (Match display frame rate): Вкл."
            ),
            Candidate(
                id = "tivimate",
                title = "TiviMate IPTV",
                packages = listOf("ar.tvplayer.tv"),
                tier = AfrSupportTier.NATIVE_PLAYER_AFR,
                badgeText = "✓ Нативный AFR",
                badgeColorHex = 0xFF22C55E,
                setupHint = "Настройки → Воспроизведение → Автофреймрейт (AFR): Вкл (50 Гц для ТВ / 24 Гц для кино)."
            ),
            Candidate(
                id = "lampa",
                title = "LAMPA",
                packages = listOf("top.rootu.lampa", "tv.lampa.app", "io.github.lampa", "ru.twicker.lampa"),
                tier = AfrSupportTier.AGGREGATOR_VIA_PLAYER,
                badgeText = "→ Через Vimu / Nova",
                badgeColorHex = 0xFF0EA5E9,
                setupHint = "Настройки → Плеер → Тип плеера: «Android» (или «Vimu») — кино откроется во внешнем плеере с полным AFR."
            ),
            Candidate(
                id = "num",
                title = "NUM (NoUI Movies)",
                packages = listOf("ru.yourok.num"),
                tier = AfrSupportTier.AGGREGATOR_VIA_PLAYER,
                badgeText = "→ Через Vimu / Nova",
                badgeColorHex = 0xFF8B5CF6,
                setupHint = "При запуске торрента выберите плеер Vimu или Nova — они автоматически подстроят 23.976/24 Гц."
            ),
            Candidate(
                id = "cloudstream",
                title = "CloudStream",
                packages = listOf("com.lagradost.cloudstream3", "com.lagradost.cloudstream3.prerelease"),
                tier = AfrSupportTier.AGGREGATOR_VIA_PLAYER,
                badgeText = "→ ExoPlayer / Vimu",
                badgeColorHex = 0xFF0EA5E9,
                setupHint = "Встроенный ExoPlayer использует системный AFR, либо включите внешний плеер Vimu/Nova в настройках плеера."
            ),
            Candidate(
                id = "hdvideobox",
                title = "HD VideoBox",
                packages = listOf("com.hd.videoboxalfa", "com.hd.videobox"),
                tier = AfrSupportTier.AGGREGATOR_VIA_PLAYER,
                badgeText = "→ Через Vimu / Nova",
                badgeColorHex = 0xFFF59E0B,
                setupHint = "Настройки → Видеоплеер → выберите Vimu или Nova вместо встроенного для плавного 24p AFR."
            ),
            Candidate(
                id = "mxplayer",
                title = "MX Player",
                packages = listOf("com.mxtech.videoplayer.pro", "com.mxtech.videoplayer.ad"),
                tier = AfrSupportTier.LIMITED_AFR,
                badgeText = "⚠ Огранич. AFR",
                badgeColorHex = 0xFFF59E0B,
                setupHint = "Штатный AFR ограничен: для фильмов лучше выбрать Vimu или Nova, либо использовать системный AFR / tvQuickActions."
            ),
            Candidate(
                id = "tvquickactions",
                title = "tvQuickActions Pro",
                packages = listOf("dev.vodik7.tvquickactions"),
                tier = AfrSupportTier.SYSTEM_HELPER,
                badgeText = "⚙ AFR-помощник",
                badgeColorHex = 0xFFA855F7,
                setupHint = "Может переключать AFR глобально на Android 11. Важно: отключайте AFR в самом плеере, если включён AFR в tvQuickActions."
            )
        )

        for (c in candidates) {
            val foundPkg = c.packages.firstOrNull { isPackageInstalled(it) } ?: continue
            val isBoosted = foundPkg in boosted
            val badge = if (isBoosted && c.tier == AfrSupportTier.NATIVE_PLAYER_AFR) {
                "${c.badgeText} · Готов"
            } else {
                c.badgeText
            }
            list.add(
                AfrPlayerProfile(
                    id = c.id,
                    title = c.title,
                    packageName = foundPkg,
                    tier = c.tier,
                    badgeText = badge,
                    badgeColorHex = c.badgeColorHex,
                    setupHint = c.setupHint,
                    permissionsBoosted = isBoosted
                )
            )
        }

        return list
    }

    /**
     * Комплексная настройка AFR для всех поддерживаемых плееров и ОС Android TV:
     * 1. Включает встроенный AFR-движок New Smart (Media3 IPTV + возврат частоты при выходе).
     * 2. На Android 12+ активирует системный Match Content Frame Rate (match_content_frame_rate).
     * 3. Выдаёт стандартные разрешения SYSTEM_ALERT_WINDOW / WRITE_SETTINGS установленным AFR-плеерам по ADB,
     *    чтобы их встроенный AFR и оверлеи переключения не блокировались системой.
     */
    suspend fun applyAfrAcrossAllSupportedPlayers(adbManager: AdbManager): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            setEnabled(true)
            setRestoreOnExit(true)

            val players = discoverSupportedPlayers()
            val boostedNow = getBoostedPackages().toMutableSet()
            var grantedPlayersCount = 0
            var systemMatchConfigured = false

            // 1. Android 12+ (API 31+): глобальное системное переключение частоты кадров под контент
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetValue = if (isAllowNonSeamless()) "2" else "1"
                val res = adbManager.executeShell("settings put global match_content_frame_rate $targetValue")
                if (res.isSuccess) {
                    systemMatchConfigured = true
                }
            }

            // 2. Разрешения SYSTEM_ALERT_WINDOW / WRITE_SETTINGS для всех установленных плееров с AFR
            val targetPackages = players
                .filter {
                    it.packageName != BUILTIN_IPTV_PKG &&
                        (it.tier == AfrSupportTier.NATIVE_PLAYER_AFR ||
                            it.tier == AfrSupportTier.SYSTEM_HELPER ||
                            it.tier == AfrSupportTier.AGGREGATOR_VIA_PLAYER)
                }
                .map { it.packageName }
                .distinct()

            for (pkg in targetPackages) {
                val overlayRes = adbManager.executeShell("appops set $pkg SYSTEM_ALERT_WINDOW allow")
                adbManager.executeShell("appops set $pkg WRITE_SETTINGS allow")
                if (overlayRes.isSuccess) {
                    boostedNow.add(pkg)
                    grantedPlayersCount++
                }
            }
            saveBoostedPackages(boostedNow)

            val profile = TvPlatformDetector.detect(context)
            val summary = buildString {
                append("✓ AFR активен в New Smart (IPTV)")
                if (systemMatchConfigured) {
                    append(" · Системный AFR Android 12+ включён")
                }
                if (grantedPlayersCount > 0) {
                    append(" · Права AFR выданы $grantedPlayersCount плеерам")
                } else {
                    append(" · Режим ${profile.osDisplayName} (нативный AFR без ADB)")
                }
            }
            prefs.edit().putString(KEY_LAST_REPORT, summary).apply()
            Pair(true, summary)
        }

    /**
     * Применяет оптимальную частоту экрана (Display.Mode + Android 11+ Surface.setFrameRate)
     * для встроенного Media3-плеера (SmartTV IPTV) или любого видеопотока внутри New Smart.
     */
    fun applyFrameRateToWindowAndSurface(
        window: Window?,
        surface: Surface?,
        rawVideoFps: Float,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ): AfrAppliedResult? {
        if (!isEnabled()) return null
        val normalizedFps = normalizeVideoFps(rawVideoFps) ?: return null

        val display = getDefaultDisplay()
        val activeMode = display?.mode
        val supportedModes = display?.supportedModes?.toList().orEmpty()
        val currentHz = activeMode?.refreshRate ?: 60f

        var appliedHz = currentHz
        var switchedMode = false
        var appliedSurface = false

        // 1. Подбор наилучшего Display.Mode (Display.getSupportedModes)
        if (window != null && supportedModes.size > 1 && activeMode != null) {
            val bestMode = selectBestDisplayMode(
                modes = supportedModes,
                activeMode = activeMode,
                videoFps = normalizedFps,
                videoWidth = videoWidth,
                videoHeight = videoHeight
            )
            if (bestMode != null && bestMode.modeId != activeMode.modeId) {
                runCatching {
                    val attrs = window.attributes
                    attrs.preferredDisplayModeId = bestMode.modeId
                    attrs.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = attrs
                    appliedHz = bestMode.refreshRate
                    switchedMode = true
                }
            } else if (bestMode != null) {
                appliedHz = bestMode.refreshRate
            }
        }

        // 2. Android 11+ (API 30+): нативный Surface.setFrameRate (официальный Android TV AFR API)
        if (surface != null && surface.isValid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val targetSurfaceRate = chooseSurfaceTargetRate(normalizedFps)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val strategy = if (isAllowNonSeamless()) {
                        Surface.CHANGE_FRAME_RATE_ALWAYS
                    } else {
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                    }
                    surface.setFrameRate(
                        targetSurfaceRate,
                        Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                        strategy
                    )
                } else {
                    surface.setFrameRate(
                        targetSurfaceRate,
                        Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                    )
                }
                appliedSurface = true
                if (!switchedMode) {
                    appliedHz = resolveDisplayedHzHint(normalizedFps, currentHz)
                }
            }
        }

        val fpsStr = formatHz(normalizedFps)
        val hzStr = formatHz(appliedHz)
        val badge = if (abs(normalizedFps - appliedHz) < 0.15f) {
            "AFR $hzStr Гц"
        } else if (isCleanMultiple(appliedHz, normalizedFps)) {
            "AFR $fpsStr→$hzStr Гц"
        } else {
            "$fpsStr fps · $hzStr Гц"
        }

        return AfrAppliedResult(
            sourceFps = normalizedFps,
            targetHz = appliedHz,
            switchedDisplayMode = switchedMode,
            appliedSurfaceRate = appliedSurface,
            badgeText = badge
        )
    }

    /**
     * Безопасный возврат экрана в стандартный режим интерфейса после закрытия плеера или возврата в лаунчер.
     */
    fun restoreDefaultDisplayMode(window: Window?, surface: Surface? = null) {
        if (!isRestoreOnExit()) return

        if (surface != null && surface.isValid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    surface.setFrameRate(
                        0f,
                        Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                    )
                } else {
                    surface.setFrameRate(0f, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                }
            }
        }

        if (window != null) {
            runCatching {
                val attrs = window.attributes
                if (attrs.preferredDisplayModeId != 0 || attrs.preferredRefreshRate != 0f) {
                    attrs.preferredDisplayModeId = 0
                    attrs.preferredRefreshRate = 0f
                    window.attributes = attrs
                }
            }
        }
    }

    fun buildOpenDisplaySettingsIntent(): Intent {
        val tvDisplayIntent = Intent().apply {
            setClassName(
                "com.android.tv.settings",
                "com.android.tv.settings.device.displaysound.DisplaySoundActivity"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolved = context.packageManager.resolveActivity(tvDisplayIntent, 0)
        return if (resolved != null) {
            tvDisplayIntent
        } else {
            Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun selectBestDisplayMode(
        modes: List<Display.Mode>,
        activeMode: Display.Mode,
        videoFps: Float,
        videoWidth: Int,
        videoHeight: Int
    ): Display.Mode? {
        val preferMatchRes = isMatchResolution() && videoWidth > 0 && videoHeight > 0
        val sameResModes = modes.filter {
            it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
        }
        val pool = if (preferMatchRes) {
            val targetH = if (videoHeight >= 1800) 2160 else 1080
            modes.filter { abs(it.physicalHeight - targetH) <= 100 }.ifEmpty { sameResModes.ifEmpty { modes } }
        } else {
            sameResModes.ifEmpty { modes }
        }

        val preferFractional = isMatchFractional()
        val desiredFps = if (preferFractional) videoFps else roundToIntegerRate(videoFps)

        return pool.minByOrNull { mode ->
            val hz = mode.refreshRate
            val exactDiff = abs(hz - desiredFps)
            val rawDiff = abs(hz - videoFps)
            val mult2Diff = abs(hz - videoFps * 2f)
            val mult3Diff = abs(hz - videoFps * 3f)
            val mult5Diff = abs(hz - videoFps * 5f)

            when {
                exactDiff < 0.05f -> exactDiff
                rawDiff < 0.08f -> 0.5f + rawDiff
                mult2Diff < 0.12f -> 1.0f + mult2Diff
                mult5Diff < 0.2f -> 1.5f + mult5Diff // 23.976/24 fps -> 119.88/120 Hz без 3:2 pulldown
                mult3Diff < 0.15f -> 2.0f + mult3Diff
                abs(hz - roundToIntegerRate(videoFps)) < 0.1f -> 3.0f
                abs(hz - roundToIntegerRate(videoFps) * 2f) < 0.15f -> 3.5f
                else -> 100f + abs(hz - videoFps)
            }
        }
    }

    private fun normalizeVideoFps(rawFps: Float): Float? {
        if (rawFps <= 1f || rawFps.isNaN() || rawFps.isInfinite() || rawFps > 144f) return null
        return when {
            rawFps in 23.90f..23.99f -> 23.976f
            rawFps in 23.99f..24.15f -> 24.0f
            rawFps in 24.85f..25.15f -> 25.0f
            rawFps in 29.90f..29.99f -> 29.97f
            rawFps in 29.99f..30.15f -> 30.0f
            rawFps in 47.90f..48.10f -> 48.0f
            rawFps in 49.85f..50.15f -> 50.0f
            rawFps in 59.85f..59.98f -> 59.94f
            rawFps in 59.98f..60.15f -> 60.0f
            rawFps in 119.80f..120.20f -> 120.0f
            else -> rawFps
        }
    }

    private fun chooseSurfaceTargetRate(normalizedFps: Float): Float {
        return if (isMatchFractional()) {
            normalizedFps
        } else {
            roundToIntegerRate(normalizedFps)
        }
    }

    private fun roundToIntegerRate(fps: Float): Float = when {
        fps in 23.8f..24.2f -> 24f
        fps in 29.8f..30.2f -> 30f
        fps in 59.8f..60.2f -> 60f
        fps in 119.7f..120.3f -> 120f
        else -> fps.roundToInt().toFloat()
    }

    private fun resolveDisplayedHzHint(videoFps: Float, fallbackHz: Float): Float {
        return if (isCleanMultiple(fallbackHz, videoFps)) fallbackHz else videoFps
    }

    private fun isCleanMultiple(displayHz: Float, videoFps: Float): Boolean {
        if (videoFps <= 0f) return false
        val ratio = displayHz / videoFps
        val nearest = ratio.roundToInt().coerceAtLeast(1)
        return abs(ratio - nearest) < 0.015f
    }

    private fun isFractionalRate(hz: Float): Boolean {
        return abs(hz - 23.976f) < 0.02f ||
            abs(hz - 29.97f) < 0.02f ||
            abs(hz - 59.94f) < 0.03f ||
            abs(hz - 119.88f) < 0.05f
    }

    private fun isOddPcRate(hz: Float): Boolean {
        return hz in 70f..105f
    }

    private fun formatHz(hz: Float): String {
        val rounded = hz.roundToInt().toFloat()
        return if (abs(hz - rounded) < 0.02f) {
            rounded.toInt().toString()
        } else if (abs(hz - 23.976f) < 0.01f) {
            "23.976"
        } else {
            String.format(Locale.US, "%.2f", hz).trimEnd('0').trimEnd('.')
        }
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
        }.isSuccess
    }
}

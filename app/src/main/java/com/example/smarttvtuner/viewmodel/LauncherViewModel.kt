package com.example.smarttvtuner.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smarttvtuner.AdbManager
import com.example.smarttvtuner.AfrManager
import com.example.smarttvtuner.AiAssistantManager
import com.example.smarttvtuner.ApkInstallOutcome
import com.example.smarttvtuner.ConnectivityStatus
import com.example.smarttvtuner.DesktopPersonalizationConfig
import com.example.smarttvtuner.DesktopPersonalizationPolicy
import com.example.smarttvtuner.DesktopPersonalizationStore
import com.example.smarttvtuner.DeviceQuirks
import com.example.smarttvtuner.DiagnosticsReporter
import com.example.smarttvtuner.IptvEpgManager
import com.example.smarttvtuner.IptvManager
import com.example.smarttvtuner.LampaRecommendationsManager
import com.example.smarttvtuner.LocalWebServer
import com.example.smarttvtuner.QuickConnectivityHelper
import com.example.smarttvtuner.RemoteButtonManager
import com.example.smarttvtuner.RemoteButtonPolicy
import com.example.smarttvtuner.TileSizeMode
import com.example.smarttvtuner.TvOsKind
import com.example.smarttvtuner.TvPlatformDetector
import com.example.smarttvtuner.VoiceButtonService
import com.example.smarttvtuner.WallpaperAndWeatherManager
import com.example.smarttvtuner.WatchHistoryManager
import com.example.smarttvtuner.system.UsbStorageReceiver
import com.example.smarttvtuner.model.ActiveOverlay
import com.example.smarttvtuner.model.AfrPlayerProfile
import com.example.smarttvtuner.model.AggregatorInstallItem
import com.example.smarttvtuner.model.CardVoiceContext
import com.example.smarttvtuner.model.DefaultLauncherState
import com.example.smarttvtuner.model.FocusTargetEvent
import com.example.smarttvtuner.model.IptvChannel
import com.example.smarttvtuner.model.LauncherUiState
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.ShelfType
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.model.WatchHistoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val MIN_SLEEP_TIMEOUT_MIN = 10
        private const val KEY_SLEEP_TIMEOUT_MIN = "sleep_timeout_min"
        private const val KEY_SLEEP_CLOCK_DURATION_MIN = "sleep_clock_duration_min"
    }

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
    private val initialStartupExperience = com.example.smarttvtuner.ReleaseNotesManager.getStartupExperience(
        appContext,
        com.example.smarttvtuner.BuildConfig.VERSION_CODE
    )
    private val weatherPrefs = appContext.getSharedPreferences("wallpaper_weather_prefs", Context.MODE_PRIVATE)

    val adbManager = AdbManager(appContext)
    val afrManager = AfrManager(appContext)
    val envManager = WallpaperAndWeatherManager(appContext)
    val watchHistoryManager = WatchHistoryManager(appContext)
    val lampaRecsManager = LampaRecommendationsManager(appContext)
    val iptvManager = IptvManager(appContext)
    val iptvEpgManager = IptvEpgManager(appContext)
    val aiManager = AiAssistantManager(appContext, adbManager)
    val webServer = LocalWebServer(
        context = appContext,
        adbManager = adbManager,
        aiManager = aiManager,
        getIptvPlaylistUrl = { iptvManager.getCustomPlaylistUrl() },
        onSaveIptvPlaylist = { rawUrl ->
            viewModelScope.launch(Dispatchers.Main) {
                saveCustomIptvPlaylistUrl(rawUrl)
            }
        },
        onExportProfileBackup = { exportProfileBackupJson() },
        onImportProfileBackup = { raw -> importProfileBackupJson(raw) }
    ) { remotePrompt ->
        viewModelScope.launch(Dispatchers.Main) {
            openAiAssistant(autoStartVoice = false)
            handleUserAiQuery(remotePrompt)
        }
    }

    private val initialCachedWeather = envManager.getCachedWeather()
    private val initialWallpaper = envManager.resolveWallpaper(initialCachedWeather?.conditionTag ?: "clear")

    private val _uiState = MutableStateFlow(
        LauncherUiState(
            lampaGenres = lampaRecsManager.getGenres(),
            lampaSelectedGenreId = lampaRecsManager.getLastSelectedGenreId(),
            watchHistory = watchHistoryManager.getHistoryList(),
            continueWatching = watchHistoryManager.getContinueWatchingList(),
            iptvCategories = iptvManager.getCategories(),
            iptvSelectedCategoryId = iptvManager.getLastCategoryId(),
            iptvFavoriteIds = iptvManager.getFavoriteIds(),
            iptvCustomPlaylistUrl = iptvManager.getCustomPlaylistUrl(),
            afrState = afrManager.buildInitialState(),
            weatherTemp = initialCachedWeather?.temp ?: "--°C",
            weatherCity = initialCachedWeather?.city ?: getSavedWeatherCity(),
            weatherConditionTag = initialCachedWeather?.conditionTag ?: "clear",
            weatherHourly = initialCachedWeather?.hourly.orEmpty(),
            weatherDaily = initialCachedWeather?.daily.orEmpty(),
            coreStackStatus = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext),
            isTorrServeInstalled = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext).torrServeInstalled,
            wallpaperUrl = initialWallpaper.url,
            wallpaperMode = envManager.getWallpaperMode(),
            wallpaperModeLabel = envManager.getWallpaperModeLabel(),
            sleepTimeoutMin = loadSleepTimeoutMin(),
            sleepClockDurationMin = loadSleepClockDurationMin(),
            voiceGender = aiManager.getVoiceGender(),
            aiStatus = aiManager.getSummaryStatus(),
            appVersionName = adbManager.getInstalledVersionName(),
            autoDiagnosticsEnabled = DiagnosticsReporter.isAutoReportEnabled(appContext),
            diagnosticsStatus = DiagnosticsReporter.getLastUploadStatus(appContext).ifBlank { null },
            remoteBindings = RemoteButtonManager.getAllBindings(appContext),
            personalization = DesktopPersonalizationStore.load(appContext),
            connectivityStatus = QuickConnectivityHelper.queryStatus(appContext),
            uiThemeStyle = com.example.smarttvtuner.ui.theme.UiThemeStore.load(appContext).also {
                com.example.smarttvtuner.ui.theme.GlassColors.applyStyle(it)
            },
            featureModulesOverview = com.example.smarttvtuner.FeatureModulesOverview(
                modules = com.example.smarttvtuner.FeatureModuleManager.inspectModuleStates(appContext),
                autoPurgeEnabled = com.example.smarttvtuner.FeatureModuleManager.isAutoPurgeEnabled(appContext)
            ),
            selfTestSummary = com.example.smarttvtuner.SelfTestEngine.getLastSummary(appContext)
        )
    )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private val _voiceTriggerEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val voiceTriggerEvents: SharedFlow<Unit> = _voiceTriggerEvents.asSharedFlow()

    private data class CachedAppBitmap(
        val lastUpdateTime: Long,
        val bitmap: ImageBitmap,
        val isWideBanner: Boolean
    )

    private val appIconCache = java.util.concurrent.ConcurrentHashMap<String, CachedAppBitmap>()
    private var builtinIptvTileCache: TvAppItem? = null
    private var allInstalledApps: List<TvAppItem> = emptyList()
    private var lastDiscussedMovies: List<MovieSearchResult> = emptyList()
    private var sleepTimerJob: Job? = null
    private var sleepClockOffJob: Job? = null
    private var wallpaperToastJob: Job? = null
    private var lampaRecsJob: Job? = null
    private var iptvLoadJob: Job? = null
    private var autoUpdateCheckJob: Job? = null
    private val unknownSourcesPromptCounts = mutableMapOf<String, Int>()
    @Volatile
    private var lastAutoUpdateCheckMs: Long = 0L
    @Volatile
    private var isSyncingLampaPreset = false
    @Volatile
    private var pendingAppListRefreshAfterUninstall = false
    @Volatile
    private var pendingAppListRefreshAfterInstall = false
    @Volatile
    private var isLauncherForeground = true

    init {
        aiManager.onMediaLaunched = { pkg, query, tmdbUrl ->
            viewModelScope.launch {
                val (label, color) = resolveMediaSourceBadge(pkg)
                watchHistoryManager.recordByQueryAndPackage(
                    rawQuery = query,
                    packageName = pkg,
                    sourceLabel = label,
                    badgeColorHex = color,
                    tmdbUrl = tmdbUrl
                )
                refreshWatchShelvesState()
            }
        }
        // Критический путь холодного старта (0 мс): плитки + конфигурация платформы + ленивые модули
        if (com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE)) {
            webServer.start()
        }
        loadAllApps()
        if (com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.LIVE_WALLPAPERS)) {
            startWallpaperRotationLoop()
        }
        resetIdleSleepTimer()
        autoConfigureForDetectedPlatform()

        // Поэтапная фоновая инициализация после отрисовки первого кадра (без борьбы за CPU/сеть)
        viewModelScope.launch {
            delay(350L)
            refreshEnvironment()
            autoDetectWeatherCityIfUnset()
        }
        viewModelScope.launch {
            delay(1_100L)
            if (_uiState.value.personalization.showRecommendationsShelf &&
                com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.LAMPA_RECS)
            ) {
                loadLampaRecommendations(
                    genreId = lampaRecsManager.getLastSelectedGenreId(),
                    forceRefresh = false,
                    prefetchNext = false
                )
            }
        }
        viewModelScope.launch {
            delay(3_500L)
            if (com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.IPTV)) {
                iptvManager.preloadPrimaryCategories()
            }
        }
        viewModelScope.launch {
            delay(4_500L)
            com.example.smarttvtuner.RemoteQuirksManager.syncIfStaleAsync(appContext)
        }
        viewModelScope.launch {
            delay(7_500L)
            if (com.example.smarttvtuner.SelfTestEngine.shouldRunAutomaticForCurrentVersion(appContext)) {
                val passport = com.example.smarttvtuner.SelfTestEngine.runSelfTest(
                    context = appContext,
                    trigger = "post_install",
                    force = false
                )
                _uiState.update { it.copy(selfTestSummary = passport.summaryBadge) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            delay(9_000L)
            val (purgedCount, freedBytes) = com.example.smarttvtuner.FeatureModuleManager.runIdleAutoPurgeIfDue(appContext)
            if (purgedCount > 0 && freedBytes > 0L) {
                refreshFeatureModulesOverviewState()
            }
        }
        ensureLampaInstalledOnFirstLaunch()
        bootstrapAfrOnFirstRun()
        scheduleAutoCheckSelfUpdate(delayMs = 5_500L)
        scheduleStartupExperience()
        com.example.smarttvtuner.WifiStartupDiagnosticsProbe.onConnectivityChanged = {
            viewModelScope.launch { refreshConnectivityStatus() }
        }
    }

    /**
     * Автоматически определяет ОС, форм-фактор и железо устройства (Google TV / Android TV / Fire TV / AOSP,
     * 1–4+ ГБ ОЗУ, ТВ-панель / стик / приставка) и применяет оптимальный профиль без ручной настройки.
     */
    private fun autoConfigureForDetectedPlatform() {
        val profile = TvPlatformDetector.detect(appContext)
        val currentState = queryDefaultLauncherState()
        val cableCaps = com.example.smarttvtuner.DigitalCableTvManager.detectCapabilities(appContext)
        _uiState.update {
            it.copy(
                defaultLauncherState = currentState,
                isCableTvAvailable = cableCaps.isAvailable,
                cableTvInputs = cableCaps.inputs
            )
        }

        // На Android TV с локальным ADB мягко восстанавливаем Accessibility-перехватчик, если система сбросила его после обновления
        if (!profile.useZeroAdbMode && adbManager.isLocalAdbUsable()) {
            viewModelScope.launch {
                delay(2_200L)
                val healed = com.example.smarttvtuner.CoreStackBootstrapManager.ensureVoiceAccessibilityViaLocalAdb(
                    appContext,
                    adbManager
                )
                if (healed) {
                    _uiState.update { it.copy(defaultLauncherState = queryDefaultLauncherState()) }
                }
            }
        }

        // На 1–2 ГБ Android TV боксах с активным локальным ADB однократно ускоряем системные анимации (0.5x)
        if (profile.tuning.autoAccelerateSystemAnimations && !profile.useZeroAdbMode && adbManager.isLocalAdbUsable()) {
            val animKey = "auto_anim_tuned_v1"
            if (!prefs.getBoolean(animKey, false)) {
                viewModelScope.launch {
                    delay(3_000L)
                    val probe = adbManager.executeShell("echo adb_ok", timeoutMs = 3_000L)
                    if (probe.isSuccess && probe.getOrDefault("").contains("adb_ok")) {
                        adbManager.executeShell("settings put global window_animation_scale 0.5", timeoutMs = 4_000L)
                        adbManager.executeShell("settings put global transition_animation_scale 0.5", timeoutMs = 4_000L)
                        adbManager.executeShell("settings put global animator_duration_scale 0.5", timeoutMs = 4_000L)
                        prefs.edit().putBoolean(animKey, true).apply()
                    }
                }
            }
        }

        if (profile.osKind == TvOsKind.GOOGLE_TV || profile.osKind == TvOsKind.FIRE_TV) {
            // На Google TV (Xiaomi L50MB-APEU, Chromecast, Sony/TCL) и Fire TV:
            // включаем автоперехват «Домой» по умолчанию и работаем полностью без ADB.
            VoiceButtonService.setHomeOverrideEnabled(appContext, true)
            VoiceButtonService.clearStockHomeBypass(appContext)

            if (!currentState.isEffectivelyActive) {
                viewModelScope.launch {
                    if (profile.isUsbDebuggingEnabled && adbManager.isLocalAdbUsable()) {
                        val (ok, msg) = adbManager.setAsDefaultLauncher()
                        val updated = queryDefaultLauncherState()
                        _uiState.update {
                            it.copy(defaultLauncherState = updated.copy(statusReport = msg))
                        }
                        if (ok) return@launch
                    }

                    val promptKey = "google_tv_home_prompt_shown_v1"
                    val isFreshForWizard = initialStartupExperience == com.example.smarttvtuner.StartupExperience.WELCOME_WIZARD
                    if (!isFreshForWizard && !prefs.getBoolean(promptKey, false)) {
                        delay(1800L)
                        val recheck = queryDefaultLauncherState()
                        if (!recheck.isEffectivelyActive && _uiState.value.activeOverlay is ActiveOverlay.None) {
                            prefs.edit().putBoolean(promptKey, true).apply()
                            _uiState.update {
                                it.copy(
                                    activeOverlay = ActiveOverlay.DefaultLauncherSetup,
                                    defaultLauncherState = recheck.copy(
                                        statusReport = "Обнаружен ${profile.osDisplayName} (${profile.deviceLabel}). Нажмите OK на первом пункте — New Smart станет главным экраном без ADB."
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun scheduleStartupExperience() {
        viewModelScope.launch {
            delay(1_100L)
            if (_uiState.value.isSleepMode || _uiState.value.activeOverlay !is ActiveOverlay.None) {
                return@launch
            }
            when (initialStartupExperience) {
                com.example.smarttvtuner.StartupExperience.WELCOME_WIZARD -> openWelcomeWizard()
                com.example.smarttvtuner.StartupExperience.WHATS_NEW -> openWhatsNew()
                com.example.smarttvtuner.StartupExperience.NONE -> Unit
            }
        }
    }

    /**
     * Если пользователь ещё ни разу не выбирал город погоды — тихо определяем его по IP при первом старте.
     */
    private fun autoDetectWeatherCityIfUnset() {
        val saved = weatherPrefs.getString("weather_city", null)
        if (!saved.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val detected = runCatching {
                val conn = (java.net.URL("https://ipwho.is/?lang=ru").openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "NewSmartTV/1.0")
                }
                if (conn.responseCode in 200..299) {
                    val json = org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    if (json.optBoolean("success", false)) {
                        json.optString("city").trim().takeIf { it.length >= 2 }
                    } else null
                } else null
            }.getOrNull()
            if (!detected.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    saveWeatherCity(detected)
                }
            }
        }
    }

    private fun bootstrapAfrOnFirstRun() {
        val key = "afr_auto_bootstrapped_v1"
        if (prefs.getBoolean(key, false)) return
        viewModelScope.launch {
            delay(2500L)
            val (ok, _) = afrManager.applyAfrAcrossAllSupportedPlayers(adbManager)
            if (ok) {
                prefs.edit().putBoolean(key, true).apply()
            }
            val updated = afrManager.buildInitialState()
            _uiState.update { it.copy(afrState = updated) }
        }
    }

    private fun loadSleepTimeoutMin(): Int {
        // На Xiaomi TV HyperOS (MiTV-MZTU0 и ТВ-панелях Android 13/14) автосон по умолчанию отключён,
        // чтобы ТВ не выключался каждые 15 мин поверх встроенного управления питанием телевизора.
        val disableAutoPowerOff = DeviceQuirks.resolve(appContext).disableAutoPowerOffOnTvPanel
        if (!prefs.contains(KEY_SLEEP_TIMEOUT_MIN) && disableAutoPowerOff) {
            return 0
        }
        val defaultMin = TvPlatformDetector.detect(appContext).tuning.defaultSleepTimeoutMin
        val raw = prefs.getInt(KEY_SLEEP_TIMEOUT_MIN, defaultMin)
        return if (raw <= 0) 0 else raw.coerceAtLeast(MIN_SLEEP_TIMEOUT_MIN)
    }

    private fun loadSleepClockDurationMin(): Int {
        return prefs.getInt(KEY_SLEEP_CLOCK_DURATION_MIN, 5).coerceAtLeast(0)
    }

    fun setSleepTimeoutMin(minutes: Int) {
        val normalized = if (minutes <= 0) 0 else minutes.coerceAtLeast(MIN_SLEEP_TIMEOUT_MIN)
        prefs.edit().putInt(KEY_SLEEP_TIMEOUT_MIN, normalized).apply()
        _uiState.update { it.copy(sleepTimeoutMin = normalized) }
        resetIdleSleepTimer()
        val msg = if (normalized == 0) "Автопереход в сон отключён" else "Переход в сон через $normalized мин"
        showToast(msg)
    }

    fun setSleepClockDurationMin(minutes: Int) {
        val normalized = minutes.coerceAtLeast(0)
        prefs.edit().putInt(KEY_SLEEP_CLOCK_DURATION_MIN, normalized).apply()
        _uiState.update { it.copy(sleepClockDurationMin = normalized) }
        val msg = if (normalized == 0) {
            "Часы в режиме сна не будут выключать экран"
        } else {
            "Часы будут показаны $normalized мин перед выключением"
        }
        showToast(msg)
    }

    fun onUserInteraction() {
        resetIdleSleepTimer()
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun consumeFocusTargetEvent() {
        _uiState.update { it.copy(focusTargetEvent = null) }
    }

    private fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    private fun showWallpaperPill(text: String) {
        wallpaperToastJob?.cancel()
        _uiState.update { it.copy(wallpaperBannerToast = text) }
        wallpaperToastJob = viewModelScope.launch {
            delay(2600L)
            _uiState.update { it.copy(wallpaperBannerToast = null) }
        }
    }

    fun setDrawerExpanded(expanded: Boolean) {
        onUserInteraction()
        if (_uiState.value.isDrawerExpanded == expanded) return
        val firstLower = _uiState.value.personalization.firstLowerShelf()
        _uiState.update {
            it.copy(
                isDrawerExpanded = expanded,
                focusTargetEvent = FocusTargetEvent(
                    shelf = if (expanded) firstLower else ShelfType.FAVORITES
                )
            )
        }
        if (expanded && _uiState.value.personalization.showRecommendationsShelf) {
            // При раскрытии шторки подгружаем рекомендации (если пусто) и тихо кэшируем следующие 2 жанра
            val state = _uiState.value
            if (state.lampaRecommendations.isEmpty() && !state.lampaRecsLoading) {
                loadLampaRecommendations(state.lampaSelectedGenreId, forceRefresh = false, prefetchNext = true)
            } else {
                viewModelScope.launch(Dispatchers.IO) {
                    val sources = aiManager.discoverMovieAggregators()
                    lampaRecsManager.prefetchNextGenres(state.lampaSelectedGenreId, sources)
                }
            }
        }
    }

    fun setSleepMode(enabled: Boolean) {
        sleepClockOffJob?.cancel()
        if (enabled) {
            iptvLoadJob?.cancel()
            _uiState.update {
                it.copy(
                    isSleepMode = true,
                    isSleepScreenBlackedOut = false,
                    activeOverlay = ActiveOverlay.None,
                    iptvCurrentChannel = null
                )
            }
            val clockDurationMin = _uiState.value.sleepClockDurationMin
            val disableAutoPowerOff = DeviceQuirks.resolve(appContext).disableAutoPowerOffOnTvPanel
            if (clockDurationMin > 0 && !disableAutoPowerOff) {
                sleepClockOffJob = viewModelScope.launch {
                    delay(clockDurationMin * 60_000L)
                    if (_uiState.value.isSleepMode && isLauncherForeground) {
                        _uiState.update { it.copy(isSleepScreenBlackedOut = true) }
                        delay(1200L)
                        if (_uiState.value.isSleepMode && isLauncherForeground) {
                            // Нативная блокировка экрана через AccessibilityService (без ADB);
                            // резерв через ADB только на Android TV при включённой отладке.
                            if (!VoiceButtonService.performLockScreenAction()) {
                                adbManager.executeShell("input keyevent 223")
                            }
                        }
                    }
                }
            }
        } else {
            resetIdleSleepTimer()
            _uiState.update {
                it.copy(
                    isSleepMode = false,
                    isSleepScreenBlackedOut = false,
                    focusTargetEvent = FocusTargetEvent(shelf = ShelfType.FAVORITES)
                )
            }
            scheduleAutoCheckSelfUpdate(delayMs = 2_500L)
        }
    }

    fun resetToCleanHomeScreen() {
        sleepClockOffJob?.cancel()
        iptvLoadJob?.cancel()
        aiManager.stopSpeaking()
        VoiceButtonService.setKeyCaptureListener(null)
        if (!com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE)) {
            webServer.stop()
        }
        val hadIptvOpen = _uiState.value.activeOverlay is ActiveOverlay.IptvPlayer
        _uiState.update {
            it.copy(
                isSleepMode = false,
                isSleepScreenBlackedOut = false,
                isDrawerExpanded = false,
                isHourlyWeatherExpanded = false,
                activeOverlay = ActiveOverlay.None,
                iptvCurrentChannel = null,
                cardVoiceContext = null,
                isListening = false,
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = null,
                focusTargetEvent = FocusTargetEvent(shelf = ShelfType.FAVORITES)
            )
        }
        if (hadIptvOpen) {
            runCatching {
                coil.Coil.imageLoader(appContext).memoryCache?.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            }
        }
        resetIdleSleepTimer()
    }

    fun dismissOverlay() {
        iptvLoadJob?.cancel()
        aiManager.stopSpeaking()
        VoiceButtonService.setKeyCaptureListener(null)
        val closingOverlay = _uiState.value.activeOverlay
        if (closingOverlay is ActiveOverlay.IptvPlayer) {
            runCatching {
                coil.Coil.imageLoader(appContext).memoryCache?.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            }
        }
        if (closingOverlay is ActiveOverlay.QrKeys &&
            !com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE)
        ) {
            webServer.stop()
        }
        if (closingOverlay is ActiveOverlay.WhatsNew) {
            com.example.smarttvtuner.ReleaseNotesManager.markWhatsNewSeen(
                appContext,
                com.example.smarttvtuner.BuildConfig.VERSION_CODE
            )
        } else if (closingOverlay is ActiveOverlay.WelcomeWizard) {
            com.example.smarttvtuner.ReleaseNotesManager.markOnboardingCompleted(
                appContext,
                com.example.smarttvtuner.BuildConfig.VERSION_CODE
            )
        }
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.None,
                iptvCurrentChannel = if (closingOverlay is ActiveOverlay.IptvPlayer) null else it.iptvCurrentChannel,
                cardVoiceContext = null,
                isListening = false,
                isCityVoiceListening = false,
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = null
            )
        }
    }

    fun openAdvancedSettings() {
        onUserInteraction()
        val launcherState = queryDefaultLauncherState()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.AdvancedSettings,
                defaultLauncherState = launcherState,
                remoteBindings = RemoteButtonManager.getAllBindings(appContext)
            )
        }
    }

    fun openWhatsNew() {
        onUserInteraction()
        val rel = com.example.smarttvtuner.ReleaseNotesManager.resolveForVersion(
            appContext,
            com.example.smarttvtuner.BuildConfig.VERSION_CODE,
            com.example.smarttvtuner.BuildConfig.VERSION_NAME
        )
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.WhatsNew,
                whatsNewRelease = rel
            )
        }
    }

    fun dismissWhatsNew() {
        com.example.smarttvtuner.ReleaseNotesManager.markWhatsNewSeen(
            appContext,
            com.example.smarttvtuner.BuildConfig.VERSION_CODE
        )
        dismissOverlay()
    }

    fun openWelcomeWizard() {
        onUserInteraction()
        val launcherState = queryDefaultLauncherState()
        val stackStatus = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.WelcomeWizard,
                defaultLauncherState = launcherState,
                coreStackStatus = stackStatus,
                isLampaInstalled = stackStatus.lampaInstalled,
                isTorrServeInstalled = stackStatus.torrServeInstalled,
                isSmartTubeInstalled = stackStatus.smartTubeInstalled,
                onboardingVoiceStatus = null,
                onboardingVoicePassed = false,
                onboardingVoiceFailed = false
            )
        }
    }

    fun finishWelcomeWizard() {
        com.example.smarttvtuner.ReleaseNotesManager.markOnboardingCompleted(
            appContext,
            com.example.smarttvtuner.BuildConfig.VERSION_CODE
        )
        dismissOverlay()
    }

    fun openSettings() {
        onUserInteraction()
        VoiceButtonService.setKeyCaptureListener(null)
        val launcherState = queryDefaultLauncherState()
        val connStatus = QuickConnectivityHelper.queryStatus(appContext)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.Settings,
                defaultLauncherState = launcherState,
                connectivityStatus = connStatus,
                wallpaperMode = envManager.getWallpaperMode(),
                wallpaperModeLabel = envManager.getWallpaperModeLabel(),
                sleepTimeoutMin = loadSleepTimeoutMin(),
                sleepClockDurationMin = loadSleepClockDurationMin(),
                voiceGender = aiManager.getVoiceGender(),
                remoteBindings = RemoteButtonManager.getAllBindings(appContext),
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = null
            )
        }
    }

    fun cycleUiThemeStyle() {
        onUserInteraction()
        val next = _uiState.value.uiThemeStyle.next()
        com.example.smarttvtuner.ui.theme.UiThemeStore.save(appContext, next)
        com.example.smarttvtuner.ui.theme.GlassColors.applyStyle(next)
        _uiState.update { it.copy(uiThemeStyle = next) }
        showToast(next.fullLabel)
    }

    fun runManualSelfTest() {
        onUserInteraction()
        _uiState.update { it.copy(selfTestSummary = "Проверяю системы ТВ...") }
        viewModelScope.launch {
            val passport = com.example.smarttvtuner.SelfTestEngine.runSelfTest(
                context = appContext,
                trigger = "manual",
                force = true
            )
            _uiState.update { it.copy(selfTestSummary = passport.summaryBadge) }
            showToast("Самопроверка: ${passport.summaryBadge}")
        }
    }

    private fun refreshFeatureModulesOverviewState(
        packsOverride: List<com.example.smarttvtuner.RemoteFeaturePack>? = null,
        statusMsg: String? = null,
        isLoadingPacks: Boolean? = null,
        busyPackId: String? = null
    ) {
        val modules = com.example.smarttvtuner.FeatureModuleManager.inspectModuleStates(appContext)
        val packsBytes = com.example.smarttvtuner.FeatureModuleManager.measureInstalledPacksBytes(appContext)
        val totalBytes = modules.sumOf { it.cacheBytes } + packsBytes
        val autoPurge = com.example.smarttvtuner.FeatureModuleManager.isAutoPurgeEnabled(appContext)
        _uiState.update { state ->
            val cur = state.featureModulesOverview
            state.copy(
                featureModulesOverview = cur.copy(
                    modules = modules,
                    packs = packsOverride ?: cur.packs,
                    autoPurgeEnabled = autoPurge,
                    totalCacheBytes = totalBytes,
                    isLoadingPacks = isLoadingPacks ?: cur.isLoadingPacks,
                    busyPackId = busyPackId,
                    statusMessage = statusMsg ?: cur.statusMessage
                )
            )
        }
    }

    fun openFeatureModules() {
        onUserInteraction()
        refreshFeatureModulesOverviewState(isLoadingPacks = true, statusMsg = null)
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.FeatureModules) }
        viewModelScope.launch {
            val (packs, note) = com.example.smarttvtuner.FeatureModuleManager.fetchAvailablePacks(appContext)
            refreshFeatureModulesOverviewState(
                packsOverride = packs,
                statusMsg = note,
                isLoadingPacks = false
            )
        }
    }

    fun toggleFeatureModule(id: com.example.smarttvtuner.FeatureModuleId) {
        onUserInteraction()
        val currentlyEnabled = com.example.smarttvtuner.FeatureModuleManager.isModuleEnabled(appContext, id)
        val nextEnabled = !currentlyEnabled
        com.example.smarttvtuner.FeatureModuleManager.setModuleEnabled(appContext, id, nextEnabled)
        viewModelScope.launch {
            var freedBytes = 0L
            if (!nextEnabled) {
                freedBytes = withContext(Dispatchers.IO) {
                    when (id) {
                        com.example.smarttvtuner.FeatureModuleId.IPTV -> {
                            iptvLoadJob?.cancel()
                            iptvManager.clearCaches() + iptvEpgManager.clearCaches()
                        }
                        com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE -> {
                            webServer.stop()
                            0L
                        }
                        com.example.smarttvtuner.FeatureModuleId.AI_ASSISTANT -> {
                            aiManager.stopSpeaking()
                            0L
                        }
                        com.example.smarttvtuner.FeatureModuleId.LAMPA_RECS -> {
                            lampaRecsJob?.cancel()
                            _uiState.update { it.copy(lampaRecommendations = emptyList()) }
                            com.example.smarttvtuner.FeatureModuleManager.purgeModuleDiskCache(appContext, id)
                        }
                        com.example.smarttvtuner.FeatureModuleId.LIVE_WALLPAPERS -> {
                            com.example.smarttvtuner.FeatureModuleManager.purgeModuleDiskCache(appContext, id)
                        }
                    }
                }
                val freedStr = if (freedBytes > 0L) {
                    " · очищено ${com.example.smarttvtuner.FeatureModuleManager.formatBytesShort(freedBytes)}"
                } else ""
                showToast("${id.title}: выкл$freedStr")
            } else {
                when (id) {
                    com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE -> webServer.start()
                    com.example.smarttvtuner.FeatureModuleId.LIVE_WALLPAPERS -> startWallpaperRotationLoop()
                    com.example.smarttvtuner.FeatureModuleId.LAMPA_RECS -> {
                        if (_uiState.value.personalization.showRecommendationsShelf) {
                            loadLampaRecommendations(lampaRecsManager.getLastSelectedGenreId(), forceRefresh = false, prefetchNext = false)
                        }
                    }
                    else -> Unit
                }
                showToast("${id.title}: включено")
            }
            refreshFeatureModulesOverviewState()
        }
    }

    fun toggleAutoPurgeUnused() {
        onUserInteraction()
        val next = !com.example.smarttvtuner.FeatureModuleManager.isAutoPurgeEnabled(appContext)
        com.example.smarttvtuner.FeatureModuleManager.setAutoPurgeEnabled(appContext, next)
        refreshFeatureModulesOverviewState()
        showToast(
            if (next) "Автоочистка неиспользуемых модулей (14 дн): ВКЛ"
            else "Автоочистка неиспользуемых модулей: ВЫКЛ"
        )
    }

    fun purgeUnusedModulesNow() {
        onUserInteraction()
        viewModelScope.launch {
            val (count, freed) = withContext(Dispatchers.IO) {
                com.example.smarttvtuner.FeatureModuleManager.runIdleAutoPurgeIfDue(appContext, force = true)
            }
            val msg = if (freed > 0L) {
                "Очищено модулей: $count (освобождено ${com.example.smarttvtuner.FeatureModuleManager.formatBytesShort(freed)})"
            } else {
                "Неиспользуемых кэшей не найдено — память чиста"
            }
            refreshFeatureModulesOverviewState(statusMsg = msg)
            showToast(msg)
        }
    }

    fun installOrRemoveFeaturePack(pack: com.example.smarttvtuner.RemoteFeaturePack) {
        onUserInteraction()
        if (_uiState.value.featureModulesOverview.busyPackId != null) return
        viewModelScope.launch {
            refreshFeatureModulesOverviewState(busyPackId = pack.id)
            if (pack.isInstalled) {
                val (ok, freed) = withContext(Dispatchers.IO) {
                    com.example.smarttvtuner.FeatureModuleManager.removePack(appContext, pack.id)
                }
                val msg = if (ok) {
                    "Удалено «${pack.title}» (освобождено ${com.example.smarttvtuner.FeatureModuleManager.formatBytesShort(freed)})"
                } else {
                    "Пакет уже удалён"
                }
                val (packs, _) = com.example.smarttvtuner.FeatureModuleManager.fetchAvailablePacks(appContext)
                refreshFeatureModulesOverviewState(packsOverride = packs, statusMsg = msg, busyPackId = null)
                showToast(msg)
            } else {
                val (ok, msg) = com.example.smarttvtuner.FeatureModuleManager.installPack(appContext, pack)
                if (ok && pack.kind == "lampa_preset") {
                    applyLampaPresetFromGithub(autoRestoreInLampa = false, force = true)
                }
                val (packs, _) = com.example.smarttvtuner.FeatureModuleManager.fetchAvailablePacks(appContext)
                refreshFeatureModulesOverviewState(packsOverride = packs, statusMsg = msg, busyPackId = null)
                showToast(msg)
            }
        }
    }

    fun openDefaultLauncherSetup() {
        onUserInteraction()
        val stateNow = queryDefaultLauncherState()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.DefaultLauncherSetup,
                defaultLauncherState = stateNow.copy(statusReport = it.defaultLauncherState.statusReport)
            )
        }
    }

    fun refreshDefaultLauncherState() {
        val stateNow = queryDefaultLauncherState()
        _uiState.update {
            it.copy(
                defaultLauncherState = stateNow.copy(
                    isApplyingAdb = it.defaultLauncherState.isApplyingAdb,
                    statusReport = it.defaultLauncherState.statusReport
                )
            )
        }
    }

    private fun queryDefaultLauncherState(): DefaultLauncherState {
        val pm = appContext.packageManager
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolved = runCatching {
            pm.resolveActivity(homeIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()
        val resolvedPkg = resolved?.activityInfo?.packageName.orEmpty()
        val isSysDefault = resolvedPkg == appContext.packageName
        val homeLabel = when {
            isSysDefault -> "New Smart"
            resolvedPkg.contains("launcherx", ignoreCase = true) -> "Google TV"
            resolvedPkg.contains("tvlauncher", ignoreCase = true) -> "Android TV Home"
            resolvedPkg.contains("mitv", ignoreCase = true) || resolvedPkg.contains("xiaomi", ignoreCase = true) -> "Xiaomi TV Home"
            resolvedPkg == "android" || resolvedPkg.isBlank() -> "Не выбран (системный)"
            else -> runCatching { resolved?.loadLabel(pm)?.toString() }.getOrNull().orEmpty().ifBlank { resolvedPkg }
        }
        val profile = TvPlatformDetector.detect(appContext)
        return DefaultLauncherState(
            osDisplayName = profile.osDisplayName,
            deviceAutoProfileSubtitle = profile.autoProfileSubtitle,
            isGoogleTv = profile.osKind == TvOsKind.GOOGLE_TV,
            isFireTv = profile.osKind == TvOsKind.FIRE_TV,
            isAospTv = profile.osKind == TvOsKind.AOSP_TV,
            supportsStandardHomePicker = profile.supportsStandardHomePicker,
            needsRestrictedSettingsHint = profile.needsRestrictedSettingsHint,
            isLowStorage = profile.isLowStorage,
            freeStorageMb = profile.freeStorageMb,
            isUsbDebuggingEnabled = profile.isUsbDebuggingEnabled,
            isSystemDefaultHome = isSysDefault,
            isAccessibilityServiceEnabled = VoiceButtonService.isServiceEnabledInSystem(appContext),
            isHomeOverrideEnabled = VoiceButtonService.isHomeOverrideEnabled(appContext),
            currentHomeLabel = homeLabel
        )
    }

    fun openAccessibilitySettingsForLauncher() {
        onUserInteraction()
        VoiceButtonService.setHomeOverrideEnabled(appContext, true)
        // Даём 6 секунд паузы перехвата, чтобы Google TV спокойно сохранил тумблер в «Спец. возможностях»
        VoiceButtonService.allowStockHomeTemporarily(appContext, 6_000L)
        refreshDefaultLauncherState()
        showToast("В «Спец. возможностях» включите «New Smart», затем нажмите «Домой»")
        try {
            appContext.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            openAndroidSettings()
        }
    }

    fun openAppDetailsForRestrictedSettings() {
        onUserInteraction()
        showToast("Откройте внизу «Разрешить ограниченные настройки» (если есть), затем включите Спец. возможности")
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        } catch (_: Exception) {
            openAndroidSettings()
        }
    }

    fun toggleHomeOverrideEnabled() {
        onUserInteraction()
        val next = !VoiceButtonService.isHomeOverrideEnabled(appContext)
        VoiceButtonService.setHomeOverrideEnabled(appContext, next)
        if (next) {
            VoiceButtonService.clearStockHomeBypass(appContext)
        }
        refreshDefaultLauncherState()
        showToast(
            if (next) "✓ Автоперехват «Домой» и автозапуск New Smart включены"
            else "Автоперехват «Домой» отключён"
        )
    }

    fun openSleepSettings() {
        onUserInteraction()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.SleepSettings,
                sleepTimeoutMin = loadSleepTimeoutMin(),
                sleepClockDurationMin = loadSleepClockDurationMin()
            )
        }
    }

    fun openUserGuide() {
        onUserInteraction()
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.UserGuide) }
    }

    fun openAfrSettings() {
        onUserInteraction()
        val initial = afrManager.buildInitialState()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.AfrSettings,
                afrState = initial
            )
        }
        viewModelScope.launch {
            val fullDiag = afrManager.inspectDisplayDiagnostics(adbManager)
            val players = afrManager.discoverSupportedPlayers()
            _uiState.update { state ->
                state.copy(
                    afrState = state.afrState.copy(
                        diagnostics = fullDiag,
                        players = players
                    )
                )
            }
        }
    }

    fun applyAfrForAllSupportedPlayers() {
        onUserInteraction()
        if (_uiState.value.afrState.isApplyingAll) return
        _uiState.update { it.copy(afrState = it.afrState.copy(isApplyingAll = true)) }
        viewModelScope.launch {
            val (_, summary) = afrManager.applyAfrAcrossAllSupportedPlayers(adbManager)
            val fullDiag = afrManager.inspectDisplayDiagnostics(adbManager)
            val players = afrManager.discoverSupportedPlayers()
            _uiState.update { state ->
                state.copy(
                    afrState = state.afrState.copy(
                        enabled = afrManager.isEnabled(),
                        allowNonSeamless = afrManager.isAllowNonSeamless(),
                        matchFractional = afrManager.isMatchFractional(),
                        restoreOnExit = afrManager.isRestoreOnExit(),
                        diagnostics = fullDiag,
                        players = players,
                        isApplyingAll = false,
                        lastApplyReport = summary
                    )
                )
            }
            showToast(summary)
        }
    }

    fun toggleAfrEnabled() {
        onUserInteraction()
        val next = !afrManager.isEnabled()
        afrManager.setEnabled(next)
        _uiState.update { state ->
            state.copy(
                afrState = state.afrState.copy(
                    enabled = next,
                    players = afrManager.discoverSupportedPlayers()
                )
            )
        }
        showToast(if (next) "✓ Автофреймрейт (AFR) включён" else "Автофреймрейт (AFR) выключен")
    }

    fun toggleAfrMatchFractional() {
        onUserInteraction()
        val next = !afrManager.isMatchFractional()
        afrManager.setMatchFractional(next)
        _uiState.update { state ->
            state.copy(afrState = state.afrState.copy(matchFractional = next))
        }
        showToast(
            if (next) "Точные кино-частоты 23.976 / 29.97 / 59.94 Гц включены"
            else "Целые частоты 24 / 30 / 60 Гц"
        )
    }

    fun toggleAfrAllowNonSeamless() {
        onUserInteraction()
        val next = !afrManager.isAllowNonSeamless()
        afrManager.setAllowNonSeamless(next)
        _uiState.update { state ->
            state.copy(afrState = state.afrState.copy(allowNonSeamless = next))
        }
        viewModelScope.launch {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                adbManager.executeShell("settings put global match_content_frame_rate ${if (next) 2 else 1}")
            }
        }
        showToast(
            if (next) "Полный AFR 24p/50p/60p (с коротким переключением HDMI)"
            else "Только бесшовный AFR (без моргания экрана)"
        )
    }

    fun openTvDisplaySettings() {
        onUserInteraction()
        try {
            appContext.startActivity(afrManager.buildOpenDisplaySettingsIntent())
        } catch (_: Exception) {
            showToast("Не удалось открыть настройки экрана Android TV")
        }
    }

    fun openAfrPlayerProfile(profile: AfrPlayerProfile) {
        onUserInteraction()
        if (profile.packageName == AfrManager.BUILTIN_IPTV_PKG) {
            openIptvPlayer()
            return
        }
        val pm = appContext.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(profile.packageName)
            ?: pm.getLaunchIntentForPackage(profile.packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            dismissOverlay()
            showToast("${profile.title}: ${profile.setupHint}")
            runCatching { appContext.startActivity(intent) }
        } else {
            showToast("Не удалось запустить ${profile.title}")
        }
    }

    fun openAggregatorCatalog() {
        onUserInteraction()
        val catalog = buildAggregatorCatalog()
        val stackStatus = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.AggregatorCatalog,
                aggregatorCatalog = catalog,
                coreStackStatus = stackStatus,
                isLampaInstalled = stackStatus.lampaInstalled,
                isTorrServeInstalled = stackStatus.torrServeInstalled,
                isSmartTubeInstalled = stackStatus.smartTubeInstalled
            )
        }
    }

    private fun isPackageInstalledSync(vararg packages: String): Boolean {
        val pm = appContext.packageManager
        return packages.any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    private fun buildAggregatorCatalog(): List<AggregatorInstallItem> = listOf(
        AggregatorInstallItem(
            id = "lampa",
            title = "LAMPA",
            description = "Кино, сериалы и торренты через TMDB (прямое открытие карточек)",
            packageName = "top.rootu.lampa",
            githubRepo = "lampa-app/LAMPA",
            isInstalled = isPackageInstalledSync("top.rootu.lampa", "ru.twicker.lampa", "tv.lampa.app")
        ),
        AggregatorInstallItem(
            id = "num",
            title = "NUM (NoUI Movies)",
            description = "Быстрый каталог фильмов и торрентов с нативным открытием карточек TMDB",
            packageName = "ru.yourok.num",
            githubRepo = "YouROK/NUM",
            isInstalled = isPackageInstalledSync("ru.yourok.num")
        ),
        AggregatorInstallItem(
            id = "cloudstream",
            title = "CloudStream",
            description = "Открытый мульти-агрегатор онлайн-кинотеатров для Android TV",
            packageName = "com.lagradost.cloudstream3",
            githubRepo = "recloudstream/cloudstream",
            isInstalled = isPackageInstalledSync("com.lagradost.cloudstream3", "com.lagradost.cloudstream3.prerelease")
        ),
        AggregatorInstallItem(
            id = "torrserve",
            title = "TorrServe",
            description = "Движок потокового воспроизведения торрентов для Lampa и NUM",
            packageName = "ru.yourok.torrserve",
            githubRepo = "YouROK/TorrServe",
            preferredKeyword = "MatriX",
            isInstalled = isPackageInstalledSync("ru.yourok.torrserve", "ru.yourok.torrserve.silo", "ru.yourok.torrserve.matriX")
        ),
        AggregatorInstallItem(
            id = "smarttube",
            title = "SmartTube",
            description = "YouTube для ТВ без рекламы — фильмы, трейлеры и обзоры",
            packageName = "org.smarttube.stable",
            githubRepo = "yuliskov/SmartTube",
            preferredKeyword = "stable",
            isInstalled = isPackageInstalledSync("org.smarttube.stable", "org.smarttube.beta", "com.teamsmart.videomanager.tv")
        ),
        AggregatorInstallItem(
            id = "nova",
            title = "Nova Video Player",
            description = "Мощный всеядный видеоплеер с нативным AFR для Lampa, NUM и локальных файлов",
            packageName = "org.courville.nova",
            githubRepo = "nova-video-player/aos-AVP",
            isInstalled = isPackageInstalledSync("org.courville.nova")
        ),
        AggregatorInstallItem(
            id = "justplayer",
            title = "Just (Video) Player",
            description = "Лёгкий ExoPlayer-плеер для Android TV с идеальным автофреймрейтом 23.976/24p и HDR",
            packageName = "com.brouken.player",
            githubRepo = "moneytoo/Player",
            isInstalled = isPackageInstalledSync("com.brouken.player")
        ),
        AggregatorInstallItem(
            id = "iptv",
            title = "M3UAndroid (IPTV)",
            description = "Открытый внешний IPTV-плеер для Android TV с поддержкой M3U/Xtream",
            packageName = "com.m3u.androidApp",
            githubRepo = "oxyroid/M3UAndroid",
            isInstalled = isPackageInstalledSync("com.m3u.androidApp", "com.m3u.androidApp.beta")
        )
    )

    fun quickInstallLampa() {
        val lampaItem = buildAggregatorCatalog().firstOrNull { it.id == "lampa" } ?: return
        installAggregator(lampaItem)
    }

    fun quickInstallTorrServe() {
        val tsItem = buildAggregatorCatalog().firstOrNull { it.id == "torrserve" } ?: return
        installAggregator(tsItem)
    }

    fun quickInstallSmartTube() {
        val stItem = buildAggregatorCatalog().firstOrNull { it.id == "smarttube" } ?: return
        installAggregator(stItem)
    }

    /**
     * Этап S1: автонастройка базовой «Большой четвёрки» в 1 нажатие:
     * устанавливает недостающие Lampa / TorrServe / SmartTube, применяет пресет Lampa с http://127.0.0.1:8090
     * и настраивает безопасный RAM-кэш TorrServe под класс устройства.
     */
    fun bootstrapCoreStackAll() {
        onUserInteraction()
        if (_uiState.value.isBootstrappingCoreStack || _uiState.value.installingAggregatorId != null) {
            showToast("Дождитесь завершения текущей настройки базы")
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBootstrappingCoreStack = true,
                    coreStackProgressText = "Проверяю базовый стек (IPTV · Lampa · TorrServe · SmartTube)..."
                )
            }
            val summaryParts = mutableListOf<String>()
            try {
                val coreIds = listOf("lampa", "torrserve", "smarttube")
                val catalogById = buildAggregatorCatalog().associateBy { it.id }
                var stoppedForUserInstallPrompt = false

                for (id in coreIds) {
                    val item = catalogById[id] ?: continue
                    if (item.isInstalled) continue
                    _uiState.update {
                        it.copy(
                            installingAggregatorId = item.id,
                            coreStackProgressText = "Устанавливаю ${item.title}..."
                        )
                    }
                    val sb = StringBuilder()
                    val outcome = withContext(Dispatchers.IO) {
                        val url = adbManager.resolveGithubApkUrl(item.githubRepo, item.preferredKeyword)
                        if (url == null) {
                            ApkInstallOutcome.FAILED
                        } else {
                            adbManager.downloadAndInstallApkDetailed(
                                appTitle = item.title,
                                familyKey = item.id,
                                defaultPackageName = item.packageName,
                                downloadUrl = url,
                                log = sb,
                                allowSystemInstallerFallback = true,
                                onStage = { stage ->
                                    viewModelScope.launch(Dispatchers.Main) {
                                        _uiState.update { st -> st.copy(coreStackProgressText = stage) }
                                    }
                                }
                            )
                        }
                    }
                    when (outcome) {
                        ApkInstallOutcome.INSTALLED_SILENTLY,
                        ApkInstallOutcome.ALREADY_INSTALLED -> summaryParts.add("${item.title}: ✓")
                        ApkInstallOutcome.OPENED_SYSTEM_INSTALLER,
                        ApkInstallOutcome.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                            pendingAppListRefreshAfterInstall = true
                            stoppedForUserInstallPrompt = true
                            summaryParts.add("${item.title}: подтвердите на экране")
                            break
                        }
                        ApkInstallOutcome.SIGNATURE_MISMATCH -> summaryParts.add("${item.title}: другая подпись (удалите старую)")
                        ApkInstallOutcome.FAILED -> summaryParts.add("${item.title}: ошибка")
                    }
                }

                _uiState.update { it.copy(installingAggregatorId = null) }

                val statusNow = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
                if (!stoppedForUserInstallPrompt && statusNow.torrServeInstalled) {
                    _uiState.update {
                        it.copy(coreStackProgressText = "Настраиваю RAM-кэш TorrServe (${statusNow.recommendedTorrServeCacheMb} МБ)...")
                    }
                    val (tsOk, tsMsg) = com.example.smarttvtuner.CoreStackBootstrapManager.tuneTorrServeForDevice(
                        context = appContext,
                        adbManager = adbManager,
                        force = true
                    )
                    summaryParts.add(if (tsOk) "TorrServe ${statusNow.recommendedTorrServeCacheMb} МБ: ✓" else tsMsg)
                }

                if (!stoppedForUserInstallPrompt && statusNow.lampaInstalled) {
                    _uiState.update {
                        it.copy(coreStackProgressText = "Применяю пресет Lampa + связку TorrServe (127.0.0.1:8090)...")
                    }
                    val (_, lampaMsg) = adbManager.syncLampaPresetFromGithub(
                        autoRestoreInLampa = true,
                        force = true
                    )
                    summaryParts.add(lampaMsg)
                }
            } finally {
                val finalStatus = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
                val updatedCatalog = buildAggregatorCatalog()
                _uiState.update {
                    it.copy(
                        isBootstrappingCoreStack = false,
                        installingAggregatorId = null,
                        coreStackProgressText = null,
                        aggregatorCatalog = updatedCatalog,
                        coreStackStatus = finalStatus,
                        isLampaInstalled = finalStatus.lampaInstalled,
                        isTorrServeInstalled = finalStatus.torrServeInstalled,
                        isSmartTubeInstalled = finalStatus.smartTubeInstalled
                    )
                }
                loadAllApps()
            }
            val finalBadge = _uiState.value.coreStackStatus.summaryBadge
            showToast(
                if (summaryParts.isNotEmpty()) "$finalBadge · ${summaryParts.joinToString(" | ")}"
                else finalBadge
            )
        }
    }

    fun autoDetectWeatherCityNow() {
        onUserInteraction()
        showToast("📍 Определяю город по сети...")
        viewModelScope.launch(Dispatchers.IO) {
            val detected = runCatching {
                val conn = (java.net.URL("https://ipwho.is/?lang=ru").openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "NewSmartTV/1.0")
                }
                if (conn.responseCode in 200..299) {
                    val json = org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    if (json.optBoolean("success", false)) {
                        json.optString("city").trim().takeIf { it.length >= 2 }
                    } else null
                } else null
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (!detected.isNullOrBlank()) {
                    saveWeatherCity(detected)
                } else {
                    showToast("Не удалось определить город — выберите из списка или скажите голосом")
                }
            }
        }
    }

    fun startCityVoicePick() {
        onUserInteraction()
        _uiState.update { it.copy(isCityVoiceListening = true) }
    }

    fun onCityVoiceResult(spoken: String) {
        val clean = spoken.trim()
        _uiState.update { it.copy(isCityVoiceListening = false) }
        if (clean.isEmpty()) return
        val extracted = AiAssistantManager.extractCityFromWeatherPhrase("погода $clean") ?: clean
        saveWeatherCity(extracted)
        dismissOverlay()
    }

    fun onOnboardingWeatherVoiceResult(spoken: String) {
        val clean = spoken.trim()
        if (clean.isEmpty()) {
            onOnboardingWeatherVoiceFailed(-1, "Пустой ответ распознавания", "unknown")
            return
        }
        val extracted = AiAssistantManager.extractCityFromWeatherPhrase("погода $clean") ?: clean
        saveWeatherCity(extracted)
        com.example.smarttvtuner.DiagnosticsReporter.breadcrumb("VOICE_ONBOARD", "PASS city=$extracted")
        _uiState.update {
            it.copy(
                isCityVoiceListening = false,
                onboardingVoicePassed = true,
                onboardingVoiceFailed = false,
                onboardingVoiceStatus = "Город $extracted установлен — голос и микрофон работают!"
            )
        }
    }

    fun onOnboardingWeatherVoiceFailed(errorCode: Int, reason: String, audioSummary: String) {
        _uiState.update {
            it.copy(
                isCityVoiceListening = false,
                onboardingVoicePassed = false,
                onboardingVoiceFailed = true,
                onboardingVoiceStatus = "Микрофон не откликнулся ($reason) — отчёт отправлен. Выберите «Определить автоматически»."
            )
        }
        com.example.smarttvtuner.DiagnosticsReporter.recordBehavioralAnomaly(
            code = "voice_onboarding_city_failed",
            expectedOutcome = "При настройке города погоды на первом запуске голосовой ввод с пульта должен распознать название города",
            actualOutcome = "[${android.os.Build.MODEL} / API ${android.os.Build.VERSION.SDK_INT}] Ошибка голоса в мастере погоды: $reason (code=$errorCode)",
            extra = mapOf(
                "voice_error_code" to errorCode.toString(),
                "audio_inputs" to audioSummary,
                "overlay" to "WelcomeWizard"
            )
        )
    }

    fun autoDetectWeatherCityInWizard() {
        onUserInteraction()
        com.example.smarttvtuner.DiagnosticsReporter.breadcrumb("VOICE_ONBOARD", "Skipped via auto-detect (no_mic_remote)")
        autoDetectWeatherCityNow()
        _uiState.update {
            it.copy(
                isCityVoiceListening = false,
                onboardingVoiceFailed = false,
                onboardingVoiceStatus = "Город определяется автоматически по сети"
            )
        }
    }

    fun installAggregator(item: AggregatorInstallItem) {
        if (item.isInstalled) {
            val installedApp = allInstalledApps.firstOrNull {
                it.packageName.equals(item.packageName, ignoreCase = true) ||
                    it.packageName.contains(item.id, ignoreCase = true)
            }
            if (installedApp != null) {
                dismissOverlay()
                launchApp(installedApp)
            } else {
                showToast("${item.title} уже установлен")
            }
            return
        }
        if (_uiState.value.installingAggregatorId != null) {
            showToast("Дождитесь завершения текущей установки")
            return
        }

        _uiState.update { it.copy(installingAggregatorId = item.id) }
        showToast("Ищу релиз ${item.title} на GitHub...")

        viewModelScope.launch {
            val sb = StringBuilder()
            var outcome = ApkInstallOutcome.FAILED
            try {
                outcome = withContext(Dispatchers.IO) {
                    val url = adbManager.resolveGithubApkUrl(item.githubRepo, item.preferredKeyword)
                    if (url == null) {
                        sb.append("Не удалось найти APK для ${item.title}")
                        ApkInstallOutcome.FAILED
                    } else {
                        adbManager.downloadAndInstallApkDetailed(
                            appTitle = item.title,
                            familyKey = item.id,
                            defaultPackageName = item.packageName,
                            downloadUrl = url,
                            log = sb,
                            allowSystemInstallerFallback = true,
                            onStage = { stage ->
                                viewModelScope.launch(Dispatchers.Main) { showToast(stage) }
                            }
                        )
                    }
                }
            } catch (e: Exception) {
                sb.append("Ошибка: ${e.message ?: "сбой установки"}")
                outcome = ApkInstallOutcome.FAILED
            } finally {
                val updatedCatalog = buildAggregatorCatalog()
                _uiState.update {
                    it.copy(
                        installingAggregatorId = null,
                        aggregatorCatalog = updatedCatalog
                    )
                }
            }

            when (outcome) {
                ApkInstallOutcome.ALREADY_INSTALLED -> {
                    loadAllApps()
                    showToast("✓ ${item.title} уже установлен")
                }
                ApkInstallOutcome.INSTALLED_SILENTLY -> {
                    loadAllApps()
                    showToast("✅ ${item.title} установлен!")
                    if (item.id == "lampa") {
                        applyLampaPresetFromGithub(autoRestoreInLampa = true, force = true)
                    } else if (item.id == "torrserve") {
                        viewModelScope.launch {
                            val (_, msg) = com.example.smarttvtuner.CoreStackBootstrapManager.tuneTorrServeForDevice(
                                context = appContext,
                                adbManager = adbManager,
                                force = true
                            )
                            val updatedStack = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
                            _uiState.update {
                                it.copy(
                                    coreStackStatus = updatedStack,
                                    isTorrServeInstalled = updatedStack.torrServeInstalled
                                )
                            }
                            showToast(msg)
                        }
                    }
                }
                ApkInstallOutcome.OPENED_SYSTEM_INSTALLER -> {
                    pendingAppListRefreshAfterInstall = true
                    showToast("📦 Подтвердите установку ${item.title} на экране")
                    if (item.id == "lampa") {
                        applyLampaPresetFromGithub(autoRestoreInLampa = false, force = true)
                    }
                }
                ApkInstallOutcome.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                    pendingAppListRefreshAfterInstall = true
                    val prevAttempts = unknownSourcesPromptCounts[item.id] ?: 0
                    unknownSourcesPromptCounts[item.id] = prevAttempts + 1
                    if (prevAttempts >= 1) {
                        DiagnosticsReporter.recordBehavioralAnomaly(
                            code = "apk_unknown_sources_loop",
                            expectedOutcome = "После разрешения «Неизвестных источников» установка ${item.title} должна стартовать",
                            actualOutcome = "Повторный запрос разрешения canRequestPackageInstalls()=false для ${item.title}",
                            extra = mapOf("app" to item.title, "repo" to item.githubRepo)
                        )
                    }
                    showToast("🔓 Включите «New Smart» в списке и нажмите НАЗАД — установка начнётся автоматически!")
                }
                ApkInstallOutcome.SIGNATURE_MISMATCH -> {
                    showToast("⚠️ Другая подпись APK — удалите старую версию ${item.title} и установите заново")
                }
                ApkInstallOutcome.FAILED -> {
                    val reason = sb.toString().lines().lastOrNull { it.isNotBlank() }.orEmpty()
                    DiagnosticsReporter.recordBehavioralAnomaly(
                        code = "apk_install_failed_${item.id}",
                        expectedOutcome = "Скачать и установить ${item.title} (${item.githubRepo}) с GitHub",
                        actualOutcome = reason.ifBlank { "Установка завершилась со статусом FAILED" },
                        extra = mapOf("app" to item.title, "repo" to item.githubRepo, "pkg" to item.packageName)
                    )
                    showToast(if (reason.isNotBlank()) reason else "❌ Не удалось установить ${item.title}")
                }
            }
        }
    }

    fun onMoviePosterClick(movie: MovieSearchResult) {
        onUserInteraction()
        if (movie.sources.size == 1) {
            openMovieInSource(movie, movie.sources.first())
        } else if (movie.sources.isNotEmpty()) {
            _uiState.update { it.copy(activeOverlay = ActiveOverlay.MovieSourcePicker(movie)) }
        } else {
            showToast("Установите кино-агрегатор (Lampa / NUM) в настройках")
        }
    }

    private val aiDialogEntries = mutableListOf<String>()

    private fun renderAiDialog(footerStatus: String? = null): String {
        val base = aiDialogEntries.joinToString("\n\n──────────\n\n")
        return when {
            footerStatus.isNullOrBlank() -> base.ifBlank {
                "Нажми «ГОЛОС» или введи команду («Найди Дюну», «Включи спорт», «Сделай громче», «Очисти память», «Не грузится Lampa»)."
            }
            base.isBlank() -> footerStatus
            else -> "$base\n\n──────────\n\n$footerStatus"
        }
    }

    private fun appendAiDialogTurn(userQuery: String, sourceLabel: String, replyText: String) {
        aiDialogEntries.add("🗣️ Вы: «$userQuery»\n🤖 [$sourceLabel]\n$replyText")
        while (aiDialogEntries.size > 16) {
            aiDialogEntries.removeAt(0)
        }
    }

    fun openMovieInSource(movie: MovieSearchResult, source: MovieAggregatorApp) {
        onUserInteraction()
        lastDiscussedMovies = emptyList()
        _uiState.update { it.copy(aiMovieResults = emptyList(), aiSuggestions = emptyList()) }
        dismissOverlay()
        if (source.packageName.contains("lampa", true) || source.packageName.contains("yourok.num", true)) {
            viewModelScope.launch(Dispatchers.IO) { adbManager.ensureTorrServeRunning() }
        }
        showToast("▶ Открываю «${movie.title}» в ${source.label}")
        val saved = watchHistoryManager.recordOpenedMovie(movie, source)
        refreshWatchShelvesState()
        viewModelScope.launch {
            if (watchHistoryManager.enrichItemFromTmdb(saved.id)) {
                refreshWatchShelvesState()
            }
        }
        aiManager.openMovieInAggregator(movie, source)
    }

    fun onLauncherPaused() {
        isLauncherForeground = false
        // КРИТИЧНО: когда открыто другое приложение (YouTube, LAMPA, ТВ-каналы, HDMI),
        // таймер автосна New Smart обязан останавливаться, чтобы ТВ не выключался во время просмотра!
        sleepTimerJob?.cancel()
        sleepClockOffJob?.cancel()
    }

    fun onLauncherResumed() {
        isLauncherForeground = true
        resetIdleSleepTimer()
        refreshDefaultLauncherState()
        refreshUsbDrives()
        refreshConnectivityStatus()
        adbManager.tryResumePendingSystemInstall()?.let { (_, msg) ->
            pendingAppListRefreshAfterInstall = true
            showToast(msg)
        }
        if (pendingAppListRefreshAfterUninstall || pendingAppListRefreshAfterInstall) {
            pendingAppListRefreshAfterUninstall = false
            pendingAppListRefreshAfterInstall = false
            loadAllApps()
        }
        if (_uiState.value.activeOverlay is ActiveOverlay.AggregatorCatalog) {
            _uiState.update { it.copy(aggregatorCatalog = buildAggregatorCatalog()) }
        }
        viewModelScope.launch {
            if (watchHistoryManager.syncPlaybackOnResume(adbManager)) {
                refreshWatchShelvesState()
            }
        }
    }

    fun loadLampaRecommendations(
        genreId: String,
        forceRefresh: Boolean = false,
        prefetchNext: Boolean = true
    ) {
        lampaRecsManager.saveSelectedGenreId(genreId)
        val instant = if (!forceRefresh) lampaRecsManager.getCachedInstant(genreId) else null
        _uiState.update {
            it.copy(
                lampaSelectedGenreId = genreId,
                lampaRecommendations = instant ?: it.lampaRecommendations,
                lampaRecsLoading = instant == null
            )
        }
        lampaRecsJob?.cancel()
        lampaRecsJob = viewModelScope.launch {
            val sources = withContext(Dispatchers.IO) { aiManager.discoverMovieAggregators() }
            val items = lampaRecsManager.loadRecommendations(
                genreId = genreId,
                sources = sources,
                forceRefresh = forceRefresh
            )
            if (_uiState.value.lampaSelectedGenreId == genreId) {
                _uiState.update {
                    it.copy(
                        lampaRecommendations = items,
                        lampaRecsLoading = false
                    )
                }
            }
            if (prefetchNext) {
                lampaRecsManager.prefetchNextGenres(genreId, sources)
            }
        }
    }

    fun cycleLampaGenreLeft() {
        onUserInteraction()
        val currentId = _uiState.value.lampaSelectedGenreId
        val nextId = lampaRecsManager.getNextGenreId(currentId)
        val tab = lampaRecsManager.getGenreById(nextId)
        showWallpaperPill("🎬 Рекомендации LAMPA: ${tab.emoji} ${tab.label}")
        loadLampaRecommendations(genreId = nextId, forceRefresh = false)
    }

    fun onLampaRecommendationClick(movie: MovieSearchResult) {
        onUserInteraction()
        val sources = movie.sources.ifEmpty { aiManager.discoverMovieAggregators() }
        val lampaSource = sources.firstOrNull {
            it.packageName.contains("lampa", ignoreCase = true) || it.id.equals("lampa", ignoreCase = true)
        } ?: sources.firstOrNull()
        if (lampaSource != null) {
            showToast("Открываю «${movie.title}» в ${lampaSource.label}")
            openMovieInSource(movie.copy(sources = sources), lampaSource)
        } else {
            showToast("Установите LAMPA в Настройки → Кино-агрегаторы")
        }
    }

    fun onLampaRecommendationLongClick(movie: MovieSearchResult) {
        onUserInteraction()
        val sources = movie.sources.ifEmpty { aiManager.discoverMovieAggregators() }
        if (sources.isNotEmpty()) {
            _uiState.update {
                it.copy(activeOverlay = ActiveOverlay.MovieSourcePicker(movie.copy(sources = sources)))
            }
        } else {
            showToast("Установите кино-агрегатор (LAMPA / NUM) в настройках")
        }
    }

    fun onHistoryItemClick(item: WatchHistoryItem) {
        onUserInteraction()
        val updated = watchHistoryManager.recordResumedItem(item)
        refreshWatchShelvesState()
        showToast("Открываю «${updated.title}» в ${updated.sourceAppLabel}")
        aiManager.resumeWatchHistoryItem(updated, autoStartPlayback = false)
    }

    fun onContinueItemClick(item: WatchHistoryItem) {
        onUserInteraction()
        val wasNextReady = item.isSeries && item.isNextEpisodeReady
        val updated = watchHistoryManager.recordResumedItem(item)
        refreshWatchShelvesState()
        val msg = when {
            wasNextReady ->
                "▶ Следующая серия «${updated.title}» (S${updated.seasonNumber} E${updated.episodeNumber}) в ${updated.sourceAppLabel}"
            updated.isSeries && updated.seasonNumber > 0 && updated.episodeNumber > 0 ->
                "▶ Продолжаем «${updated.title}» (S${updated.seasonNumber} E${updated.episodeNumber}) в ${updated.sourceAppLabel}"
            else ->
                "▶ Продолжаем «${updated.title}» в ${updated.sourceAppLabel}"
        }
        showToast(msg)
        aiManager.resumeWatchHistoryItem(updated, autoStartPlayback = true)
    }

    fun openMediaItemMenu(item: WatchHistoryItem, fromContinueWatching: Boolean) {
        onUserInteraction()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.MediaItemMenu(
                    item = item,
                    fromContinueWatching = fromContinueWatching
                )
            )
        }
    }

    fun advanceMediaSeriesEpisode(item: WatchHistoryItem, delta: Int) {
        onUserInteraction()
        viewModelScope.launch {
            val updated = watchHistoryManager.shiftSeriesEpisode(item.id, delta)
            refreshWatchShelvesState()
            if (updated == null) {
                dismissOverlay()
                return@launch
            }
            if (updated.isCompleted) {
                dismissOverlay()
                showToast("✓ Сериал «${updated.title}» отмечен просмотренным")
            } else {
                val curOverlay = _uiState.value.activeOverlay
                if (curOverlay is ActiveOverlay.MediaItemMenu) {
                    _uiState.update {
                        it.copy(activeOverlay = curOverlay.copy(item = updated))
                    }
                }
                showToast("Серия: S${updated.seasonNumber} E${updated.episodeNumber}")
            }
        }
    }

    fun openMediaItemInOtherSource(item: WatchHistoryItem) {
        onUserInteraction()
        val sources = aiManager.discoverMovieAggregators()
        val movie = MovieSearchResult(
            tmdbId = item.tmdbId,
            mediaType = item.mediaType,
            title = item.title,
            originalTitle = item.originalTitle,
            year = item.year,
            rating = item.rating,
            overview = item.overview,
            posterUrl = item.posterUrl,
            tmdbUrl = item.tmdbUrl,
            sources = sources
        )
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.MovieSourcePicker(movie)) }
    }

    fun markMediaItemWatched(item: WatchHistoryItem) {
        onUserInteraction()
        watchHistoryManager.markFullyFinished(item.id)
        refreshWatchShelvesState()
        dismissOverlay()
        showToast("✓ «${item.title}» убран из «Продолжить просмотр»")
    }

    fun removeMediaItemFromHistory(item: WatchHistoryItem) {
        onUserInteraction()
        watchHistoryManager.removeFromHistory(item.id)
        refreshWatchShelvesState()
        dismissOverlay()
        showToast("Удалено из истории: «${item.title}»")
    }

    private fun refreshWatchShelvesState() {
        _uiState.update {
            it.copy(
                watchHistory = watchHistoryManager.getHistoryList(),
                continueWatching = watchHistoryManager.getContinueWatchingList()
            )
        }
    }

    private fun resolveMediaSourceBadge(pkg: String): Pair<String, Long> {
        val p = pkg.lowercase()
        return when {
            p.contains("lampa") -> "LAMPA" to 0xFF0EA5E9
            p.contains("yourok.num") -> "NUM" to 0xFFF59E0B
            p.contains("cloudstream") -> "CloudStream" to 0xFF8B5CF6
            p.contains("stremio") -> "Stremio" to 0xFFA855F7
            p.contains("netflix") -> "Netflix" to 0xFFE50914
            p.contains("amazonvideo") || p.contains("primevideo") -> "Prime Video" to 0xFF00A8E1
            p == "com.wbd.stream" || p.contains("hbo") -> "Max" to 0xFF002BE7
            p.contains("iqiyi") -> "iQIYI" to 0xFF00BE06
            p.contains("smarttube") -> "SmartTube" to 0xFFEF4444
            p.contains("youtube") -> "YouTube" to 0xFFDC2626
            p.contains("kodi") -> "Kodi" to 0xFF0284C7
            else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() } to 0xFF64748B
        }
    }

    fun backToAiAssistantFromMoviePicker() {
        _uiState.update { it.copy(activeOverlay = ActiveOverlay.AiAssistant(autoStartVoice = false)) }
    }

    fun openCityPicker() {
        onUserInteraction()
        _uiState.update {
            it.copy(
                isHourlyWeatherExpanded = false,
                activeOverlay = ActiveOverlay.CityPicker
            )
        }
    }

    fun toggleHourlyWeather() {
        onUserInteraction()
        val opening = !_uiState.value.isHourlyWeatherExpanded
        if (!opening) {
            _uiState.update { it.copy(isHourlyWeatherExpanded = false) }
            return
        }
        val needsRefresh = _uiState.value.weatherDaily.size < 3 || _uiState.value.weatherHourly.isEmpty()
        _uiState.update {
            it.copy(
                isHourlyWeatherExpanded = true,
                isHourlyWeatherLoading = needsRefresh,
                hourlyWeatherError = null
            )
        }
        loadHourlyForecast(forceRefresh = needsRefresh)
    }

    fun closeHourlyWeather() {
        _uiState.update { it.copy(isHourlyWeatherExpanded = false) }
    }

    fun refreshHourlyWeather() {
        onUserInteraction()
        _uiState.update {
            it.copy(
                isHourlyWeatherExpanded = true,
                isHourlyWeatherLoading = true,
                hourlyWeatherError = null
            )
        }
        loadHourlyForecast(forceRefresh = true)
    }

    private fun loadHourlyForecast(forceRefresh: Boolean) {
        viewModelScope.launch {
            val info = envManager.fetchWeather(forceRefresh = forceRefresh)
            _uiState.update {
                it.copy(
                    weatherTemp = info.temp,
                    weatherCity = info.city,
                    weatherConditionTag = info.conditionTag,
                    weatherHourly = info.hourly,
                    weatherDaily = info.daily,
                    isHourlyWeatherLoading = false,
                    hourlyWeatherError = if (info.daily.isEmpty() && info.hourly.isEmpty()) "Не удалось загрузить прогноз" else null
                )
            }
        }
    }

    fun openWallpaperModePicker() {
        onUserInteraction()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.WallpaperMode,
                wallpaperMode = envManager.getWallpaperMode()
            )
        }
    }

    fun openQrKeys() {
        onUserInteraction()
        com.example.smarttvtuner.FeatureModuleManager.markModuleUsed(appContext, com.example.smarttvtuner.FeatureModuleId.WEB_REMOTE)
        webServer.start()
        _uiState.update {
            it.copy(activeOverlay = ActiveOverlay.QrKeys(serverUrl = webServer.getServerUrl()))
        }
    }

    fun openCardMenu(item: TvAppItem, shelf: ShelfType, position: Int) {
        onUserInteraction()
        val shelfSize = when (shelf) {
            ShelfType.FAVORITES -> _uiState.value.favorites.size
            ShelfType.RECOMMENDATIONS -> _uiState.value.lampaRecommendations.size
            ShelfType.MEDIA -> _uiState.value.mediaApps.size
            ShelfType.ALL -> _uiState.value.allApps.size
            ShelfType.HISTORY -> _uiState.value.watchHistory.size
            ShelfType.CONTINUE_WATCHING -> _uiState.value.continueWatching.size
        }
        val isFav = getFavoritePackagesList().contains(item.packageName)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.CardMenu(
                    item = item,
                    shelf = shelf,
                    position = position,
                    shelfSize = shelfSize,
                    isFavorite = isFav
                )
            )
        }
    }

    fun openAiAssistant(
        autoStartVoice: Boolean = false,
        cardContext: CardVoiceContext? = null
    ) {
        onUserInteraction()
        com.example.smarttvtuner.FeatureModuleManager.markModuleUsed(appContext, com.example.smarttvtuner.FeatureModuleId.AI_ASSISTANT)
        aiManager.stopSpeaking()
        val isFreshOpen = _uiState.value.activeOverlay !is ActiveOverlay.AiAssistant
        if (isFreshOpen) {
            lastDiscussedMovies = emptyList()
        }
        val historyText = cardContext?.let {
            "Карточка «${it.item.label}»: скажите «в избранное», «убрать из избранного», «влево», «вправо» или «удалить»."
        } ?: renderAiDialog()

        _uiState.update { state ->
            state.copy(
                isSleepMode = false,
                isSleepScreenBlackedOut = false,
                activeOverlay = ActiveOverlay.AiAssistant(autoStartVoice = autoStartVoice),
                cardVoiceContext = cardContext,
                aiStatus = aiManager.getSummaryStatus(),
                aiHistory = historyText,
                aiSuggestions = if (cardContext != null || isFreshOpen) emptyList() else state.aiSuggestions,
                aiMovieResults = if (cardContext != null || isFreshOpen) emptyList() else state.aiMovieResults,
                isListening = false
            )
        }
        if (autoStartVoice) {
            _voiceTriggerEvents.tryEmit(Unit)
        }
    }

    fun openCardVoiceAssistant(item: TvAppItem, shelf: ShelfType, position: Int) {
        val list = when (shelf) {
            ShelfType.FAVORITES -> _uiState.value.favorites
            ShelfType.MEDIA -> _uiState.value.mediaApps
            ShelfType.ALL -> _uiState.value.allApps
            else -> emptyList()
        }
        openAiAssistant(
            autoStartVoice = true,
            cardContext = CardVoiceContext(
                item = item,
                shelf = shelf,
                items = list,
                position = position
            )
        )
    }

    fun clearAiConversation() {
        aiManager.stopSpeaking()
        aiManager.clearConversationHistory()
        aiDialogEntries.clear()
        lastDiscussedMovies = emptyList()
        _uiState.update {
            it.copy(
                aiHistory = "Контекст очищен. Задай новый запрос голосом или текстом.",
                aiSuggestions = emptyList(),
                aiMovieResults = emptyList(),
                cardVoiceContext = null
            )
        }
    }

    fun updateSpeechUi(statusText: String, listening: Boolean) {
        _uiState.update {
            it.copy(
                aiHistory = renderAiDialog(footerStatus = statusText),
                isListening = listening,
                isCityVoiceListening = if (it.activeOverlay is ActiveOverlay.CityPicker || it.activeOverlay is ActiveOverlay.WelcomeWizard) listening else false
            )
        }
    }

    fun loadAllApps(focusShelf: ShelfType? = null, focusPackage: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = appContext.packageManager
            val leanbackIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
            }
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val raw = pm.queryIntentActivities(leanbackIntent, 0) + pm.queryIntentActivities(mainIntent, 0)
            val seenPackages = HashSet<String>()
            val unique = raw
                .distinctBy { it.activityInfo.packageName }
                .filter { it.activityInfo.packageName != appContext.packageName }
                .map { info ->
                    val pkg = info.activityInfo.packageName
                    seenPackages.add(pkg)
                    val lastUpdate = runCatching { pm.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L)
                    val cached = appIconCache[pkg]?.takeIf { it.lastUpdateTime == lastUpdate }
                    val (bitmap, isWideBanner) = if (cached != null) {
                        cached.bitmap to cached.isWideBanner
                    } else {
                        val bannerDrawable = info.activityInfo.loadBanner(pm)
                            ?: runCatching { pm.getApplicationBanner(pkg) }.getOrNull()
                        val drawable = bannerDrawable ?: info.loadIcon(pm)
                        val wide = bannerDrawable != null || isDrawableWide(drawable)
                        val bmp = drawableToBoundedBitmap(drawable, wide)
                        appIconCache[pkg] = CachedAppBitmap(lastUpdate, bmp, wide)
                        bmp to wide
                    }
                    TvAppItem(
                        packageName = pkg,
                        label = info.loadLabel(pm).toString(),
                        imageBitmap = bitmap,
                        isWideBanner = isWideBanner
                    )
                }
                .sortedBy { it.label.lowercase(Locale.getDefault()) }

            // Удаляем из кэша иконки удалённых приложений
            appIconCache.keys.removeAll { it !in seenPackages }

            val builtinIptvTile = builtinIptvTileCache ?: TvAppItem(
                packageName = IptvManager.BUILTIN_IPTV_PACKAGE,
                label = "SmartTV IPTV",
                imageBitmap = createBuiltinIptvBanner(),
                isWideBanner = true
            ).also { builtinIptvTileCache = it }

            withContext(Dispatchers.Main) {
                allInstalledApps = listOf(builtinIptvTile) + unique
                val lampaInstalledNow = allInstalledApps.any { it.packageName.contains("lampa", ignoreCase = true) }
                val smartTubeInstalledNow = allInstalledApps.any {
                    it.packageName.contains("smarttube", ignoreCase = true) ||
                        it.packageName.contains("vanced.tuber", ignoreCase = true)
                }
                val stackStatus = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
                bindShelves(focusShelf = focusShelf, focusPackage = focusPackage)
                _uiState.update {
                    it.copy(
                        isLampaInstalled = lampaInstalledNow || stackStatus.lampaInstalled,
                        isTorrServeInstalled = stackStatus.torrServeInstalled,
                        isSmartTubeInstalled = smartTubeInstalledNow || stackStatus.smartTubeInstalled,
                        coreStackStatus = stackStatus,
                        aggregatorCatalog = if (it.activeOverlay is ActiveOverlay.AggregatorCatalog) {
                            buildAggregatorCatalog()
                        } else {
                            it.aggregatorCatalog
                        }
                    )
                }
            }
        }
    }

    private fun createBuiltinIptvBanner(): ImageBitmap {
        val w = 320
        val h = 180
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)

        val bgPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFF0B1F3A.toInt(), 0xFF0E4A7B.toInt(), 0xFF1D4ED8.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // Бейдж LIVE
        val liveBg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFDC2626.toInt()
        }
        canvas.drawRoundRect(22f, 20f, 94f, 46f, 10f, 10f, liveBg)
        val liveText = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 18f
            isFakeBoldText = true
        }
        canvas.drawText("● LIVE", 31f, 39f, liveText)

        // Заголовок IPTV
        val titlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 48f
            isFakeBoldText = true
        }
        canvas.drawText("IPTV", 22f, 114f, titlePaint)

        val subPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFBAE6FD.toInt()
            textSize = 20f
        }
        canvas.drawText("Авто-списки ТВ", 22f, 148f, subPaint)

        // Декоративная кнопка Play справа
        val circlePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x4438BDF8.toInt()
        }
        canvas.drawCircle(256f, 92f, 36f, circlePaint)
        val triPath = android.graphics.Path().apply {
            moveTo(246f, 75f)
            lineTo(274f, 92f)
            lineTo(246f, 109f)
            close()
        }
        val triPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
        }
        canvas.drawPath(triPath, triPaint)

        return bmp.asImageBitmap()
    }

    private fun isDrawableWide(d: Drawable): Boolean {
        return d.intrinsicWidth > 0 && d.intrinsicHeight > 0 &&
            (d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()) >= 1.25f
    }

    private fun drawableToBoundedBitmap(drawable: Drawable, isWide: Boolean): ImageBitmap {
        val tuning = TvPlatformDetector.detect(appContext).tuning
        val maxW = if (isWide) tuning.appBannerWidth else tuning.appIconSizePx
        val maxH = if (isWide) tuning.appBannerHeight else tuning.appIconSizePx
        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        val (targetW, targetH) = if (iw > 0 && ih > 0) {
            val scale = minOf(maxW.toFloat() / iw, maxH.toFloat() / ih, 1f)
            ((iw * scale).toInt().coerceAtLeast(48)) to ((ih * scale).toInt().coerceAtLeast(48))
        } else {
            maxW to maxH
        }
        return drawable.toBitmap(width = targetW, height = targetH, config = Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }

    private fun getFavoritePackagesList(): MutableList<String> {
        val raw = prefs.getString("favorite_packages", null)
        if (raw == null) {
            val initial = allInstalledApps.filter {
                val p = it.packageName.lowercase()
                p.contains("lampa") || p.contains("smarttube") || p.contains("youtube") ||
                    p.contains("torrserve") || p.contains("iptv") || p.contains("televizo") || p.contains("nova")
            }.take(8).ifEmpty { allInstalledApps.take(6) }.map { it.packageName }.toMutableList()
            prefs.edit().putString("favorite_packages", initial.joinToString(",")).apply()
            return initial
        }
        return raw.split(",").filter { it.isNotBlank() }.toMutableList()
    }

    private fun applyCustomOrder(items: List<TvAppItem>, prefKey: String): List<TvAppItem> {
        val saved = prefs.getString(prefKey, "") ?: ""
        if (saved.isBlank()) return items
        val order = saved.split(",").filter { it.isNotBlank() }
        val byPkg = items.associateBy { it.packageName }
        val ordered = order.mapNotNull { byPkg[it] }.toMutableList()
        val existing = ordered.map { it.packageName }.toHashSet()
        items.forEach { if (!existing.contains(it.packageName)) ordered.add(it) }
        return ordered
    }

    private fun bindShelves(focusShelf: ShelfType? = null, focusPackage: String? = null) {
        val personalization = _uiState.value.personalization
        val hiddenSet = personalization.hiddenPackages
        val visibleInstalled = DesktopPersonalizationPolicy.filterVisibleApps(
            apps = allInstalledApps,
            hiddenPackages = hiddenSet,
            packageSelector = { it.packageName }
        )
        val hiddenList = allInstalledApps.filter { it.packageName in hiddenSet }

        val favPkgs = getFavoritePackagesList()
        val byPkg = visibleInstalled.associateBy { it.packageName }
        val favList = favPkgs.mapNotNull { byPkg[it] }.ifEmpty { visibleInstalled.take(6) }

        val rawMedia = visibleInstalled.filter {
            val p = it.packageName.lowercase()
            val l = it.label.lowercase()
            p.contains("lampa") || p.contains("youtube") || p.contains("smarttube") ||
                p.contains("kodi") || p.contains("nova") || p.contains("vlc") ||
                p.contains("iptv") || p.contains("televizo") || p.contains("ott") ||
                p.contains("spotify") || l.contains("tv") || l.contains("кино")
        }.ifEmpty { visibleInstalled }

        val mediaList = applyCustomOrder(rawMedia, "media_order").let { ordered ->
            val savedOrder = prefs.getString("media_order", "").orEmpty()
            val iptvTile = ordered.firstOrNull { it.packageName == IptvManager.BUILTIN_IPTV_PACKAGE }
            if (iptvTile != null && !savedOrder.contains(IptvManager.BUILTIN_IPTV_PACKAGE)) {
                listOf(iptvTile) + ordered.filterNot { it.packageName == IptvManager.BUILTIN_IPTV_PACKAGE }
            } else {
                ordered
            }
        }
        val allList = applyCustomOrder(visibleInstalled, "all_apps_order")

        _uiState.update { state ->
            state.copy(
                favorites = favList,
                mediaApps = mediaList,
                allApps = allList,
                hiddenApps = hiddenList,
                focusTargetEvent = focusShelf?.let {
                    FocusTargetEvent(shelf = it, packageName = focusPackage)
                } ?: state.focusTargetEvent
            )
        }
    }

    fun launchApp(item: TvAppItem) {
        onUserInteraction()
        if (item.packageName == IptvManager.BUILTIN_IPTV_PACKAGE) {
            openIptvPlayer()
            return
        }
        if (item.packageName.contains("lampa", true) || item.packageName.contains("yourok.num", true)) {
            viewModelScope.launch(Dispatchers.IO) { adbManager.ensureTorrServeRunning() }
        }
        val pm = appContext.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(item.packageName)
            ?: pm.getLaunchIntentForPackage(item.packageName)
        if (intent != null) {
            VoiceButtonService.allowExplicitPackageLaunch(item.packageName, 8_000L)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(intent) }
                .onFailure { showToast("Не удалось запустить ${item.label}") }
        } else {
            showToast("Не удалось запустить ${item.label}")
        }
    }

    fun toggleFavoritePackage(pkg: String, fromShelf: ShelfType = ShelfType.FAVORITES) {
        val current = getFavoritePackagesList()
        val msg = if (current.contains(pkg)) {
            current.remove(pkg)
            "Удалено из избранного"
        } else {
            current.add(pkg)
            "Добавлено в избранное"
        }
        prefs.edit().putString("favorite_packages", current.joinToString(",")).apply()
        showToast(msg)
        bindShelves(focusShelf = fromShelf, focusPackage = pkg)
    }

    fun moveItemOnShelf(shelf: ShelfType, position: Int, delta: Int) {
        val items = when (shelf) {
            ShelfType.FAVORITES -> _uiState.value.favorites
            ShelfType.MEDIA -> _uiState.value.mediaApps
            ShelfType.ALL -> _uiState.value.allApps
            else -> return
        }
        val newPos = position + delta
        if (position !in items.indices || newPos !in items.indices) return
        val mutable = items.map { it.packageName }.toMutableList()
        val movedPkg = mutable.removeAt(position)
        mutable.add(newPos, movedPkg)

        val prefKey = when (shelf) {
            ShelfType.FAVORITES -> "favorite_packages"
            ShelfType.MEDIA -> "media_order"
            ShelfType.ALL -> "all_apps_order"
            ShelfType.RECOMMENDATIONS, ShelfType.HISTORY, ShelfType.CONTINUE_WATCHING -> return
        }
        prefs.edit().putString(prefKey, mutable.joinToString(",")).apply()
        bindShelves(focusShelf = shelf, focusPackage = movedPkg)
    }

    fun uninstallApp(item: TvAppItem) {
        if (item.packageName == IptvManager.BUILTIN_IPTV_PACKAGE) {
            showToast("Встроенный модуль SmartTV IPTV нельзя удалить")
            return
        }
        pendingAppListRefreshAfterUninstall = true
        try {
            val appInfo = appContext.packageManager.getApplicationInfo(item.packageName, 0)
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (isSystem) {
                showToast("Системное приложение — открываю настройки пакета")
                openAppDetailsSettings(item.packageName, item.label)
            } else {
                val deleteIntent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${item.packageName}")).apply {
                    putExtra(Intent.EXTRA_RETURN_RESULT, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val started = runCatching {
                    appContext.startActivity(deleteIntent)
                    true
                }.getOrDefault(false)
                if (!started) {
                    openAppDetailsSettings(item.packageName, item.label)
                }
            }
        } catch (_: Exception) {
            openAppDetailsSettings(item.packageName, item.label)
        }
    }

    private fun openAppDetailsSettings(packageName: String, label: String) {
        val settingsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            appContext.startActivity(settingsIntent)
        }.onFailure {
            showToast("Не удалось открыть удаление: $label")
        }
    }

    fun saveWeatherCity(city: String) {
        val trimmed = city.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { it.copy(weatherCity = trimmed, weatherTemp = "...") }
        refreshWeatherImmediately(trimmed, validateCity = true)
    }

    private fun refreshWeatherImmediately(cityOverride: String? = null, validateCity: Boolean = false) {
        viewModelScope.launch {
            val weather = envManager.fetchWeather(
                cityOverride = cityOverride,
                forceRefresh = cityOverride != null
            )
            if (validateCity && cityOverride != null && weather.errorDetail?.startsWith("geo_empty") == true) {
                val fallback = envManager.getCachedWeather()
                _uiState.update {
                    it.copy(
                        weatherTemp = fallback?.temp ?: weather.temp,
                        weatherCity = fallback?.city ?: envManager.getCity(),
                        weatherConditionTag = fallback?.conditionTag ?: it.weatherConditionTag,
                        weatherHourly = fallback?.hourly ?: it.weatherHourly,
                        weatherDaily = fallback?.daily ?: it.weatherDaily
                    )
                }
                showToast("Город «$cityOverride» не найден")
                return@launch
            }
            if (validateCity && cityOverride != null && weather.errorDetail != null && !weather.errorDetail.startsWith("geo_empty")) {
                envManager.setCity(cityOverride)
            }
            val resolved = envManager.resolveWallpaper(weather.conditionTag)
            _uiState.update {
                it.copy(
                    weatherTemp = weather.temp,
                    weatherCity = weather.city,
                    weatherConditionTag = weather.conditionTag,
                    weatherHourly = weather.hourly,
                    weatherDaily = weather.daily,
                    hourlyWeatherError = null,
                    wallpaperUrl = if (envManager.getWallpaperMode() == "weather") resolved.url else it.wallpaperUrl
                )
            }
            if (validateCity && cityOverride != null) {
                showToast("Город: ${weather.city}")
            }
        }
    }

    private fun getSavedWeatherCity(): String {
        return weatherPrefs.getString("weather_city", "Kyiv")?.trim().takeIf { !it.isNullOrEmpty() } ?: "Kyiv"
    }

    fun setWallpaperMode(modeKey: String, displayLabel: String) {
        onUserInteraction()
        envManager.setWallpaperMode(modeKey)
        viewModelScope.launch {
            if (modeKey == "bing" || modeKey == "minimal4k") {
                envManager.refreshDynamicFeedsIfNeeded(force = true)
            }
            val resolved = envManager.resolveWallpaper(_uiState.value.weatherConditionTag)
            _uiState.update {
                it.copy(
                    wallpaperMode = envManager.getWallpaperMode(),
                    wallpaperModeLabel = envManager.getWallpaperModeLabel(),
                    wallpaperUrl = resolved.url
                )
            }
            if (resolved.total > 0) {
                showWallpaperPill("🖼️ ${resolved.title} (${resolved.index}/${resolved.total}) · ${resolved.categoryLabel}")
            } else {
                showWallpaperPill("Обои: $displayLabel")
            }
        }
    }

    /**
     * Мгновенно переключает обои вперёд (+1) или назад (-1) по нажатию кнопки на пульте.
     */
    fun stepWallpaper(delta: Int) {
        onUserInteraction()
        viewModelScope.launch {
            val currentMode = envManager.getWallpaperMode()
            if (currentMode == "dark" || currentMode == "custom") {
                envManager.setWallpaperMode("glass")
            } else {
                envManager.stepWallpaperOffset(delta)
            }
            if (envManager.getWallpaperMode() == "bing" || envManager.getWallpaperMode() == "minimal4k") {
                envManager.refreshDynamicFeedsIfNeeded()
            }
            val resolved = envManager.resolveWallpaper(_uiState.value.weatherConditionTag)
            _uiState.update {
                it.copy(
                    wallpaperMode = envManager.getWallpaperMode(),
                    wallpaperModeLabel = envManager.getWallpaperModeLabel(),
                    wallpaperUrl = resolved.url
                )
            }
            if (resolved.total > 0) {
                showWallpaperPill("🖼️ ${resolved.title} (${resolved.index}/${resolved.total}) · ${resolved.categoryLabel}")
            }
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            // Сначала мгновенно обновляем погоду, не дожидаясь загрузки ленты обоев
            val weather = envManager.fetchWeather()
            _uiState.update {
                it.copy(
                    weatherTemp = weather.temp,
                    weatherCity = weather.city,
                    weatherConditionTag = weather.conditionTag,
                    weatherHourly = weather.hourly,
                    weatherDaily = weather.daily
                )
            }
            envManager.refreshDynamicFeedsIfNeeded()
            val resolved = envManager.resolveWallpaper(weather.conditionTag)
            _uiState.update {
                it.copy(
                    wallpaperUrl = resolved.url,
                    wallpaperMode = envManager.getWallpaperMode(),
                    wallpaperModeLabel = envManager.getWallpaperModeLabel()
                )
            }
        }
    }

    private fun startWallpaperRotationLoop() {
        viewModelScope.launch {
            while (true) {
                delay(300_000L)
                if (!_uiState.value.isSleepMode && envManager.isRotatingMode()) {
                    if (envManager.getWallpaperMode() == "bing" || envManager.getWallpaperMode() == "minimal4k") {
                        envManager.refreshDynamicFeedsIfNeeded()
                    }
                    val resolved = envManager.resolveWallpaper(_uiState.value.weatherConditionTag)
                    _uiState.update { it.copy(wallpaperUrl = resolved.url) }
                }
            }
        }
    }

    private fun resetIdleSleepTimer() {
        sleepTimerJob?.cancel()
        if (!isLauncherForeground) return
        val timeoutMin = loadSleepTimeoutMin()
        if (timeoutMin <= 0) return
        sleepTimerJob = viewModelScope.launch {
            delay(timeoutMin * 60_000L)
            val state = _uiState.value
            if (
                isLauncherForeground &&
                !state.isSleepMode &&
                state.activeOverlay !is ActiveOverlay.AiAssistant &&
                state.activeOverlay !is ActiveOverlay.IptvPlayer
            ) {
                setSleepMode(true)
            }
        }
    }

    fun setAsDefaultLauncherViaAdb() {
        onUserInteraction()
        if (_uiState.value.defaultLauncherState.isApplyingAdb) return
        _uiState.update {
            it.copy(defaultLauncherState = it.defaultLauncherState.copy(isApplyingAdb = true, statusReport = "Подключаюсь к локальному ADB..."))
        }
        viewModelScope.launch {
            val (_, message) = adbManager.setAsDefaultLauncher()
            val refreshed = queryDefaultLauncherState()
            _uiState.update {
                it.copy(
                    defaultLauncherState = refreshed.copy(
                        isApplyingAdb = false,
                        statusReport = message
                    )
                )
            }
            showToast(message)
        }
    }

    fun openAndroidSettings() {
        try {
            appContext.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                appContext.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                showToast("Не удалось открыть настройки Android: ${e.message}")
            }
        }
    }

    fun toggleVoiceGender() {
        val next = if (aiManager.getVoiceGender() == "male") "female" else "male"
        aiManager.setVoiceGenderAndPreview(next)
        _uiState.update {
            it.copy(
                voiceGender = next,
                aiStatus = aiManager.getSummaryStatus()
            )
        }
    }

    fun returnToStockAndroidTv() {
        onUserInteraction()
        viewModelScope.launch {
            adbManager.restoreStockLauncherOnly()
            refreshDefaultLauncherState()
            val pm = appContext.packageManager
            val stockPkg = listOf(
                "com.google.android.apps.tv.launcherx",
                "com.google.android.tvlauncher",
                "com.mitv.tvhome.atv",
                "com.mitv.tvhome.mitvplus",
                "com.xiaomi.tv.launcher"
            ).firstOrNull { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }

            val launchedStock = if (stockPkg != null) {
                val stockIntent = pm.getLeanbackLaunchIntentForPackage(stockPkg)
                    ?: pm.getLaunchIntentForPackage(stockPkg)
                    ?: Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        setPackage(stockPkg)
                    }
                stockIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { appContext.startActivity(stockIntent); true }.getOrDefault(false)
            } else {
                false
            }

            if (!launchedStock) {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    appContext.startActivity(homeIntent)
                } catch (_: Exception) {
                    adbManager.executeShell("am start -a android.intent.action.MAIN -c android.intent.category.HOME")
                }
            }
        }
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    fun trimCachesViaAdb() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val loader = coil.Coil.imageLoader(appContext)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                }
                runCatching {
                    appContext.cacheDir.listFiles()?.forEach { f ->
                        if (f.name != "apks") {
                            f.deleteRecursively()
                        }
                    }
                }
                adbManager.executeShell("pm trim-caches 512M")
            }
            showToast("✓ Кэш очищен!")
        }
    }

    fun onSystemScreenOff() {
        // КРИТИЧНО: при выключении ТВ кнопкой POWER немедленно закрываем IPTV и останавливаем все потоки,
        // чтобы звук телеканала никогда не продолжал играть в фоне/сне.
        iptvLoadJob?.cancel()
        aiManager.stopSpeaking()
        if (_uiState.value.activeOverlay is ActiveOverlay.IptvPlayer) {
            dismissOverlay()
        }
    }

    fun onSystemScreenWake() {
        scheduleAutoCheckSelfUpdate(delayMs = 3_500L)
        DiagnosticsReporter.triggerFlushAsync()
    }

    /**
     * Фоновая проверка обновлений New Smart на GitHub при включении ТВ или выходе из сна.
     * Не чаще 1 раза в 30 минут, с отложенным стартом, чтобы Wi-Fi успел подключиться.
     */
    private fun scheduleAutoCheckSelfUpdate(delayMs: Long = 5_000L) {
        val now = System.currentTimeMillis()
        if (lastAutoUpdateCheckMs > 0L && (now - lastAutoUpdateCheckMs) < 30L * 60_000L) {
            return
        }
        autoUpdateCheckJob?.cancel()
        autoUpdateCheckJob = viewModelScope.launch {
            delay(delayMs)
            if (_uiState.value.isCheckingSelfUpdate) return@launch
            val check = adbManager.checkSelfUpdateFromGithub()
            if (!check.reachable) return@launch
            lastAutoUpdateCheckMs = System.currentTimeMillis()
            if (check.hasUpdate && !check.downloadUrl.isNullOrBlank()) {
                val badge = if (check.isDeviceHotfix) {
                    "Спецпатч для вашего ТВ ${check.latestTag} — нажмите для установки"
                } else {
                    "Доступно ${check.latestTag} — нажмите для установки"
                }
                _uiState.update {
                    it.copy(selfUpdateStatus = badge)
                }
                if (!_uiState.value.isSleepMode && _uiState.value.activeOverlay !is ActiveOverlay.IptvPlayer) {
                    val pillText = if (check.isDeviceHotfix) {
                        "Доступен спецпатч New Smart ${check.latestTag} для вашего ТВ · Настройки → Обновления"
                    } else {
                        "Доступно обновление New Smart ${check.latestTag} · Настройки → Обновления"
                    }
                    showWallpaperPill(pillText)
                }
            }
            // Тихо синхронизируем свежий пресет Lampa с GitHub в /sdcard/Documents/LAMPA/ (без прерывания просмотра)
            runCatching {
                adbManager.syncLampaPresetFromGithub(autoRestoreInLampa = false, force = false)
            }
        }
    }

    fun onLampaPackageInstalledOrUpdated(pkg: String) {
        if (!pkg.contains("lampa", ignoreCase = true)) return
        applyLampaPresetFromGithub(autoRestoreInLampa = true, force = true)
    }

    fun applyLampaPresetFromGithub(
        autoRestoreInLampa: Boolean = true,
        force: Boolean = true
    ) {
        onUserInteraction()
        if (isSyncingLampaPreset) {
            showToast("⏳ Пресет Lampa уже загружается...")
            return
        }
        isSyncingLampaPreset = true
        viewModelScope.launch {
            try {
                val (outcome, message) = adbManager.syncLampaPresetFromGithub(
                    autoRestoreInLampa = autoRestoreInLampa,
                    force = force,
                    onStage = { stage ->
                        viewModelScope.launch(Dispatchers.Main) { showToast(stage) }
                    }
                )
                if (outcome != com.example.smarttvtuner.LampaPresetOutcome.ALREADY_UP_TO_DATE || force) {
                    showToast(message)
                }
            } finally {
                isSyncingLampaPreset = false
            }
        }
    }

    fun toggleAutoDiagnostics() {
        onUserInteraction()
        val next = !DiagnosticsReporter.isAutoReportEnabled(appContext)
        DiagnosticsReporter.setAutoReportEnabled(appContext, next)
        _uiState.update { it.copy(autoDiagnosticsEnabled = next) }
        showToast(
            if (next) "✓ Автоотправка логов неисправностей в облако включена"
            else "Автоотправка логов отключена"
        )
    }

    fun openReportIssueOverlay(initialDraft: String = "") {
        onUserInteraction()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.ReportIssue,
                bugReportDraft = if (initialDraft.isNotBlank()) initialDraft else it.bugReportDraft,
                isListening = false
            )
        }
    }

    fun updateBugReportDraft(text: String) {
        _uiState.update { it.copy(bugReportDraft = text) }
    }

    fun onBugReportVoiceResult(spoken: String) {
        val trimmed = spoken.trim()
        if (trimmed.isEmpty()) return
        _uiState.update {
            it.copy(
                bugReportDraft = trimmed,
                isListening = false,
                diagnosticsStatus = "🎙️ Распознано — нажмите «ОТПРАВИТЬ ИИ-АГЕНТУ»"
            )
        }
        showToast("🎙️ Записано: «$trimmed» — нажмите «ОТПРАВИТЬ ИИ-АГЕНТУ»")
    }

    fun submitUserBugReport(
        description: String,
        symptomTag: String = "general",
        isFeatureRequest: Boolean = false
    ) {
        onUserInteraction()
        if (_uiState.value.isSendingDiagnostics) return
        val cleanDesc = description.trim()
        val emptyPlaceholders = setOf(
            "Пользователь сообщил о неисправности в New Smart",
            "Пользователь сообщил о неисправности без текста",
            "Пользователь предложил улучшение New Smart"
        )
        if (cleanDesc.length < 4 || cleanDesc in emptyPlaceholders) {
            showToast(
                if (isFeatureRequest) "Сначала опишите идею голосом или текстом"
                else "Сначала опишите неисправность голосом или текстом"
            )
            return
        }
        _uiState.update {
            it.copy(
                isSendingDiagnostics = true,
                diagnosticsStatus = if (isFeatureRequest) {
                    "⏳ Отправляю идею на утверждение владельцу..."
                } else {
                    "⏳ Отправляю задачу облачному ИИ-агенту..."
                }
            )
        }
        viewModelScope.launch {
            try {
                val (ok, msg) = if (isFeatureRequest) {
                    DiagnosticsReporter.sendFeatureRequest(
                        context = appContext,
                        ideaDescription = description,
                        areaTag = symptomTag
                    )
                } else {
                    DiagnosticsReporter.sendUserBugReport(
                        context = appContext,
                        userDescription = description,
                        symptomTag = symptomTag
                    )
                }
                _uiState.update {
                    it.copy(
                        bugReportDraft = if (ok) "" else it.bugReportDraft,
                        diagnosticsStatus = DiagnosticsReporter.getLastUploadStatus(appContext)
                            .ifBlank { if (ok) "Отправлено" else "В очереди" }
                    )
                }
                showToast(msg)
            } finally {
                _uiState.update { it.copy(isSendingDiagnostics = false) }
            }
        }
    }

    fun sendDiagnosticsToCloud(note: String = "Ручная отправка диагностики с ТВ") {
        onUserInteraction()
        if (_uiState.value.isSendingDiagnostics) return
        _uiState.update {
            it.copy(
                isSendingDiagnostics = true,
                diagnosticsStatus = "Отправляю..."
            )
        }
        viewModelScope.launch {
            try {
                val (ok, msg) = DiagnosticsReporter.sendManualDiagnosticSnapshot(appContext, note)
                _uiState.update {
                    it.copy(
                        diagnosticsStatus = DiagnosticsReporter.getLastUploadStatus(appContext)
                            .ifBlank { if (ok) "Отправлено" else "Сохранено локально" }
                    )
                }
                showToast(msg)
            } finally {
                _uiState.update { it.copy(isSendingDiagnostics = false) }
            }
        }
    }

    fun checkAndInstallSelfUpdate() {
        onUserInteraction()
        if (_uiState.value.isCheckingSelfUpdate) return

        _uiState.update {
            it.copy(
                isCheckingSelfUpdate = true,
                selfUpdateStatus = "Проверяю обновления New Smart..."
            )
        }
        viewModelScope.launch {
            try {
                val check = adbManager.checkSelfUpdateFromGithub()
                if (!check.reachable) {
                    val msg = "Не удалось проверить обновления (проверьте интернет)"
                    _uiState.update { it.copy(selfUpdateStatus = "Нет связи с GitHub") }
                    showToast(msg)
                    return@launch
                }
                if (!check.hasUpdate || check.downloadUrl.isNullOrBlank()) {
                    val msg = "Установлена актуальная версия v${check.currentVersion}"
                    _uiState.update { it.copy(selfUpdateStatus = "✓ Актуальная v${check.currentVersion}") }
                    showToast(msg)
                    return@launch
                }

                com.example.smarttvtuner.ReleaseNotesManager.savePendingOtaNotes(
                    appContext,
                    check.latestTag,
                    check.releaseNotes
                )
                if (check.isDeviceHotfix && check.hotfixId.isNotBlank()) {
                    com.example.smarttvtuner.OtaManifestManager.recordPendingHotfixVerification(
                        context = appContext,
                        hotfixId = check.hotfixId,
                        targetTag = check.latestTag,
                        verifyProbe = check.verifyProbe
                    )
                }

                val (_, installMessage) = adbManager.downloadAndInstallSelfUpdate(
                    downloadUrl = check.downloadUrl,
                    targetTag = check.latestTag,
                    onStage = { stage ->
                        _uiState.update { it.copy(selfUpdateStatus = stage) }
                    }
                )
                _uiState.update { it.copy(selfUpdateStatus = installMessage) }
                showToast(installMessage)
            } finally {
                _uiState.update { it.copy(isCheckingSelfUpdate = false) }
            }
        }
    }

    fun onSuggestionClicked(title: String) {
        dismissOverlay()
        aiManager.openSearchOnTv(title, preferYouTube = false)
    }

    fun handleUserAiQuery(query: String) {
        onUserInteraction()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        val cleanConfirm = trimmed.lowercase().replace(Regex("[^а-яёa-z0-9\\s]"), "").trim()
        if (tryHandleCardVoiceCommand(trimmed, cleanConfirm)) {
            return
        }
        if (tryHandleStage2VoiceOrDoctor(trimmed)) {
            return
        }
        if (tryHandleExtendedTvVoiceCommand(trimmed, cleanConfirm)) {
            return
        }

        // Голосовые команды для автофреймрейта (AFR)
        if (cleanConfirm.contains("афр") || cleanConfirm.contains("afr") ||
            cleanConfirm.contains("автофрейм") || cleanConfirm.contains("герцовк") ||
            cleanConfirm.contains("частот кадр")
        ) {
            openAfrSettings()
            return
        }

        // Голосовые команды для кабельного / эфирного цифрового ТВ (DVB-C / DVB-T2)
        if (com.example.smarttvtuner.DigitalCableTvManager.isCableTvScanVoiceIntent(trimmed)) {
            scanCableTvChannels()
            return
        }
        if (com.example.smarttvtuner.DigitalCableTvManager.isCableTvVoiceIntent(trimmed)) {
            openCableTv()
            return
        }

        // Голосовые команды для встроенного IPTV («включи тв», «иптв», «включи канал 1+1»)
        // Если запрос выглядит как «открой канал <блогер>», сначала асинхронно проверяем наличие в IPTV-плейлисте,
        // иначе отдаём в ИИ/YouTube/SmartTube.
        if (tryHandleIptvVoiceCommand(trimmed, cleanConfirm)) {
            return
        }

        continueAiQueryAfterIptv(trimmed, cleanConfirm)
    }

    private fun continueAiQueryAfterIptv(trimmed: String, cleanConfirm: String) {

        val currentMovies = _uiState.value.aiMovieResults
        val candidateMovies = currentMovies.ifEmpty { lastDiscussedMovies }
        if (candidateMovies.isNotEmpty() && cleanConfirm.isNotEmpty()) {
            // Если пользователь назвал один из кинотеатров («в Лампе», «в ViewBox», «в Мегого», «в HD VideoBox»…)
            val mentionedSource = candidateMovies.first().sources.firstOrNull { src ->
                val lbl = src.label.lowercase().trim()
                val pkgTail = src.packageName.substringAfterLast('.').lowercase()
                val extraAliases = when {
                    lbl.contains("lampa") -> listOf("ламп", "lampa")
                    lbl.contains("viewbox") -> listOf("вьюбокс", "вью бокс", "viewbox", "view box")
                    lbl.contains("hd videobox") || pkgTail.contains("hdbox") || pkgTail.contains("videobox") -> listOf(
                        "hd videobox", "videobox", "video box", "видеобокс", "видео бокс", "хдбокс", "хд видеобокс", "hdbox", "альфа", "alfa"
                    )
                    lbl.contains("cloudstream") -> listOf("cloudstream", "клаудстрим", "клауд стрим")
                    lbl.contains("lazymedia") || pkgTail == "lmd" -> listOf(
                        "lazymedia", "lazy media", "лейзи", "лэйзи", "лмд"
                    )
                    lbl.contains("megogo") -> listOf("мегого", "megogo")
                    lbl.contains("tubi") -> listOf("туби", "tubi")
                    lbl.contains("num") -> listOf("нум", "num")
                    lbl.contains("smarttube") -> listOf("смарттуб", "смарт туб", "smarttube")
                    lbl.contains("videotube") -> listOf("видеотуб", "видеотюб", "videotube")
                    lbl.contains("youtube") -> listOf("ютуб", "ютьюб", "youtube")
                    lbl.contains("netflix") -> listOf("нетфликс", "netflix")
                    lbl.contains("prime") -> listOf("прайм", "prime video", "prime")
                    lbl == "max" || pkgTail == "stream" -> listOf("max", "макс", "hbo")
                    lbl.contains("iqiyi") -> listOf("iqiyi", "айкии", "айчии", "икии")
                    lbl.contains("oll") -> listOf("олл", "oll")
                    lbl.contains("volia") -> listOf("вол", "volia")
                    lbl.contains("docubay") -> listOf("докуб", "docubay")
                    lbl.contains("media station") -> listOf("media station", "медиа стейшн", "msx")
                    else -> emptyList()
                }
                val aliases = (extraAliases + listOf(lbl, pkgTail)).distinct()
                aliases.any { a -> a.length >= 2 && cleanConfirm.contains(a) }
            }

            val movieMatch = candidateMovies.firstOrNull { m ->
                val cleanTitle = m.title.lowercase().replace(Regex("[^а-яёa-z0-9\\s]"), "").trim()
                cleanTitle.isNotEmpty() && (
                    cleanConfirm == cleanTitle ||
                        cleanConfirm.contains(cleanTitle) ||
                        cleanTitle.contains(cleanConfirm)
                    )
            }

            val indexedMovie = when {
                cleanConfirm.contains("втор") || cleanConfirm == "2" || cleanConfirm == "два" -> candidateMovies.getOrNull(1)
                cleanConfirm.contains("трет") || cleanConfirm == "3" || cleanConfirm == "три" -> candidateMovies.getOrNull(2)
                cleanConfirm.contains("четв") || cleanConfirm == "4" -> candidateMovies.getOrNull(3)
                cleanConfirm.contains("перв") || cleanConfirm == "1" -> candidateMovies.getOrNull(0)
                else -> null
            }

            val isQuestionAboutService = trimmed.endsWith("?") ||
                listOf("сколько", "почему", "зачем", "что такое", "кто такой", "как работает").any { cleanConfirm.startsWith(it) }

            // Проверяем, что пользователь действительно просит открыть текущий найденный фильм в указанном кинотеатре
            // (например «в лампе», «открой второй в viewbox»), а не задал новый поисковый запрос («открой в ютубе сталика...»).
            val isPureCinemaSelectionForCurrentMovie = if (mentionedSource != null) {
                var leftover = cleanConfirm
                val matchedMovieTitle = movieMatch?.title
                    ?.lowercase()
                    ?.replace(Regex("[^а-яёa-z0-9\\s]"), "")
                    ?.trim()
                if (!matchedMovieTitle.isNullOrBlank()) {
                    leftover = leftover.replace(matchedMovieTitle, " ")
                }
                val sourceLbl = mentionedSource.label.lowercase().trim()
                val sourcePkgTail = mentionedSource.packageName.substringAfterLast('.').lowercase()
                val stripTokens = listOf(
                    sourceLbl, sourcePkgTail,
                    "лампа", "лампу", "лампе", "lampa",
                    "вьюбокс", "вью бокс", "viewbox", "view box",
                    "hd videobox", "videobox", "видеобокс", "хдбокс", "hdbox", "альфа", "alfa",
                    "cloudstream", "клаудстрим", "lazymedia", "lazy media", "лейзимедиа", "лейзи медиа", "лейзи", "лэйзи", "лмд", "lmd",
                    "мегого", "megogo", "туби", "tubi", "нум", "num",
                    "смарттуб", "смарт туб", "smarttube", "видеотуб", "видеотюб", "videotube",
                    "ютубе", "ютьюбе", "ютуб", "ютьюб", "youtube",
                    "нетфликс", "netflix", "прайм", "prime video", "prime", "макс", "max", "hbo"
                )
                for (tok in stripTokens) {
                    if (tok.isNotBlank()) leftover = leftover.replace(tok, " ")
                }
                val fillerWords = setOf(
                    "в", "на", "через", "открой", "открыть", "включи", "включить", "запусти", "запустить",
                    "покажи", "показать", "смотреть", "посмотреть", "поставь", "давай", "пожалуйста",
                    "фильм", "сериал", "кино", "этот", "его", "ее", "её", "тут", "там",
                    "первый", "первую", "первое", "второй", "вторую", "второе", "третий", "третью", "четвертый", "четвёртый",
                    "1", "2", "3", "4", "один", "два", "три"
                )
                val remainingMeaningful = leftover.split(Regex("\\s+"))
                    .map { it.trim() }
                    .filter { it.length >= 2 && it !in fillerWords }
                remainingMeaningful.isEmpty()
            } else {
                false
            }

            if (mentionedSource != null && !isQuestionAboutService && currentMovies.isNotEmpty() && isPureCinemaSelectionForCurrentMovie) {
                val targetMovie = movieMatch ?: indexedMovie ?: candidateMovies.first()
                appendAiDialogTurn(trimmed, "Поиск кино", "Открываю «${targetMovie.title}» в ${mentionedSource.label}.")
                _uiState.update { it.copy(aiHistory = renderAiDialog()) }
                openMovieInSource(targetMovie, mentionedSource)
                return
            }

            if (currentMovies.isNotEmpty()) {
                if (movieMatch != null) {
                    onMoviePosterClick(movieMatch)
                    return
                }

                if (cleanConfirm.split(" ").size <= 3) {
                    val selectedMovie = indexedMovie ?: if (
                        listOf("хочу", "да", "давай", "включай", "включи", "открой", "поехали", "этот")
                            .any { cleanConfirm.contains(it) }
                    ) currentMovies.getOrNull(0) else null
                    if (selectedMovie != null) {
                        onMoviePosterClick(selectedMovie)
                        return
                    }
                }
            }
        }

        val currentSuggestions = _uiState.value.aiSuggestions
        if (currentSuggestions.isNotEmpty() && cleanConfirm.isNotEmpty()) {
            val titleMatch = currentSuggestions.firstOrNull { title ->
                val cleanTitle = title.lowercase().replace(Regex("[^а-яёa-z0-9\\s]"), "").trim()
                cleanTitle.isNotEmpty() && (
                    cleanConfirm == cleanTitle ||
                        cleanConfirm.contains(cleanTitle) ||
                        cleanTitle.contains(cleanConfirm)
                    )
            }
            if (titleMatch != null) {
                onSuggestionClicked(titleMatch)
                return
            }

            if (cleanConfirm.split(" ").size <= 3) {
                val selectedTitle = when {
                    cleanConfirm.contains("втор") || cleanConfirm == "2" || cleanConfirm == "два" ->
                        currentSuggestions.getOrNull(1)
                    cleanConfirm.contains("трет") || cleanConfirm == "3" || cleanConfirm == "три" ->
                        currentSuggestions.getOrNull(2)
                    cleanConfirm.contains("перв") || cleanConfirm == "1" ||
                        listOf("хочу", "да", "давай", "включай", "включи", "открой", "поехали", "этот")
                            .any { cleanConfirm.contains(it) } ->
                        currentSuggestions.getOrNull(0)
                    else -> null
                }
                if (selectedTitle != null) {
                    onSuggestionClicked(selectedTitle)
                    return
                }
            }
        }

        _uiState.update {
            it.copy(
                aiHistory = renderAiDialog(footerStatus = "🗣️ Вы: «$trimmed»\n⏳ Ищу..."),
                isListening = false
            )
        }

        viewModelScope.launch {
            val result = aiManager.processVoiceOrText(
                rawQuery = trimmed,
                onSleepRequest = { setSleepMode(true) },
                onWeatherRequest = { newCity ->
                    if (!newCity.isNullOrBlank()) {
                        saveWeatherCity(newCity)
                    } else {
                        refreshEnvironment()
                    }
                }
            )

            appendAiDialogTurn(trimmed, result.sourceLabel, result.replyText)
            if (result.movieResults.isNotEmpty()) {
                lastDiscussedMovies = result.movieResults
            }
            _uiState.update { state ->
                val nextMovies = when {
                    result.directActionExecuted -> emptyList()
                    result.movieResults.isNotEmpty() -> result.movieResults
                    else -> state.aiMovieResults.takeIf { false } ?: emptyList()
                }
                state.copy(
                    aiStatus = aiManager.getSummaryStatus(),
                    aiHistory = renderAiDialog(),
                    aiSuggestions = if (result.directActionExecuted || nextMovies.isNotEmpty()) emptyList() else result.suggestedTitles.take(3),
                    aiMovieResults = nextMovies
                )
            }

            if (result.directActionExecuted) {
                aiManager.speak(result.replyText) {
                    viewModelScope.launch(Dispatchers.Main) { dismissOverlay() }
                }
            } else {
                aiManager.speak(result.replyText) {
                    if (result.expectFollowUpVoice && _uiState.value.activeOverlay is ActiveOverlay.AiAssistant) {
                        _voiceTriggerEvents.tryEmit(Unit)
                    }
                }
            }
        }
    }

    private fun resolveAppForVoiceCommand(cleanQuery: String): TvAppItem? {
        _uiState.value.cardVoiceContext?.let { return it.item }
        if (allInstalledApps.isEmpty()) return null

        val aliases = mapOf(
            "лампа" to "lampa",
            "лампу" to "lampa",
            "смарттуб" to "smarttube",
            "смарт туб" to "smarttube",
            "ютуб" to "youtube",
            "ютьюб" to "youtube",
            "спотифай" to "spotify",
            "телевизо" to "televizo",
            "торсервер" to "torrserve",
            "коди" to "kodi",
            "нум" to "num"
        )
        var normalized = cleanQuery
        aliases.forEach { (ru, en) ->
            if (normalized.contains(ru)) normalized = "$normalized $en"
        }

        return allInstalledApps
            .sortedByDescending { it.label.length }
            .firstOrNull { app ->
                val lbl = app.label.lowercase().replace(Regex("[^а-яёa-z0-9\\s]"), "").trim()
                val pkgTail = app.packageName.substringAfterLast('.').lowercase()
                (lbl.length >= 2 && normalized.contains(lbl)) ||
                    (pkgTail.length >= 3 && normalized.contains(pkgTail))
            }
    }

    private fun tryHandleCardVoiceCommand(rawQuery: String, cleanQuery: String): Boolean {
        val isFavCmd = cleanQuery.contains("избранн")
        val isMoveCmd = cleanQuery.contains("перемест") || cleanQuery.contains("сдвин") ||
            cleanQuery.contains("влево") || cleanQuery.contains("вправо") ||
            cleanQuery.contains("левее") || cleanQuery.contains("правее")
        val isDeleteAppCmd = !isFavCmd && (
            cleanQuery.startsWith("удали") || cleanQuery.startsWith("удалить") ||
                cleanQuery.startsWith("убери") || cleanQuery.startsWith("убрать") ||
                cleanQuery.contains("удали приложение") || cleanQuery.contains("удалить приложение")
            )

        if (!isFavCmd && !isMoveCmd && !isDeleteAppCmd) return false

        val targetApp = resolveAppForVoiceCommand(cleanQuery) ?: return false
        val ctx = _uiState.value.cardVoiceContext
        val shelf = ctx?.shelf ?: ShelfType.FAVORITES

        fun finishVoiceCardAction(reply: String, dismissAfterSpeech: Boolean = true) {
            _uiState.update {
                it.copy(
                    aiHistory = "🗣️ Вы: «$rawQuery»\n\n🤖 [SmartTV]\n$reply",
                    aiSuggestions = emptyList(),
                    isListening = false
                )
            }
            aiManager.speak(reply) {
                if (dismissAfterSpeech) {
                    viewModelScope.launch(Dispatchers.Main) { dismissOverlay() }
                }
            }
        }

        if (isFavCmd) {
            val isCurrentlyFav = getFavoritePackagesList().contains(targetApp.packageName)
            val wantsRemove = cleanQuery.contains("удал") || cleanQuery.contains("убер") || cleanQuery.contains("убра")
            val wantsAdd = cleanQuery.contains("добав") || cleanQuery.contains("в избранн")

            return when {
                wantsRemove && !isCurrentlyFav -> {
                    finishVoiceCardAction("Приложение «${targetApp.label}» и так не в избранном.")
                    true
                }
                wantsAdd && !wantsRemove && isCurrentlyFav -> {
                    finishVoiceCardAction("Приложение «${targetApp.label}» уже есть в избранном.")
                    true
                }
                else -> {
                    toggleFavoritePackage(targetApp.packageName, shelf)
                    val msg = if (isCurrentlyFav) {
                        "Убрала «${targetApp.label}» из избранного."
                    } else {
                        "Добавила «${targetApp.label}» в избранное."
                    }
                    finishVoiceCardAction(msg)
                    true
                }
            }
        }

        if (isMoveCmd) {
            val delta = when {
                cleanQuery.contains("влево") || cleanQuery.contains("левее") || cleanQuery.contains("налево") -> -1
                cleanQuery.contains("вправо") || cleanQuery.contains("правее") || cleanQuery.contains("направо") -> 1
                else -> 0
            }
            if (delta == 0) return false

            val listToMove: List<TvAppItem>
            val targetShelf: ShelfType
            if (ctx != null) {
                listToMove = ctx.items
                targetShelf = ctx.shelf
            } else {
                val favs = _uiState.value.favorites
                if (favs.any { it.packageName == targetApp.packageName }) {
                    listToMove = favs
                    targetShelf = ShelfType.FAVORITES
                } else {
                    listToMove = _uiState.value.allApps
                    targetShelf = ShelfType.ALL
                }
            }

            val pos = listToMove.indexOfFirst { it.packageName == targetApp.packageName }
            if (pos == -1) return false

            val newPos = pos + delta
            if (newPos !in listToMove.indices) {
                val edge = if (delta < 0) "в самом начале" else "в самом конце"
                finishVoiceCardAction("Карточка «${targetApp.label}» уже находится $edge полки.")
                return true
            }

            moveItemOnShelf(targetShelf, pos, delta)
            val dirWord = if (delta < 0) "влево" else "вправо"
            finishVoiceCardAction("Переместила «${targetApp.label}» $dirWord.")
            return true
        }

        if (isDeleteAppCmd) {
            finishVoiceCardAction("Открываю удаление приложения «${targetApp.label}».", dismissAfterSpeech = true)
            uninstallApp(targetApp)
            return true
        }

        return false
    }

    // ==================== РАСШИРЕННЫЕ ГОЛОСОВЫЕ КОМАНДЫ УПРАВЛЕНИЯ ТВ И EPG ====================

    private fun setUiThemeStyle(style: com.example.smarttvtuner.ui.theme.UiThemeStyle) {
        com.example.smarttvtuner.ui.theme.UiThemeStore.save(appContext, style)
        com.example.smarttvtuner.ui.theme.GlassColors.applyStyle(style)
        _uiState.update { it.copy(uiThemeStyle = style) }
        showToast(style.fullLabel)
    }

    /**
     * Этап S2: единый локальный роутер голосового пульта (0 мс) + ИИ-Доктор самолечения.
     */
    private fun tryHandleStage2VoiceOrDoctor(rawQuery: String): Boolean {
        val action = com.example.smarttvtuner.VoiceCommandAndDoctorRouter.matchLocalAction(rawQuery) ?: return false

        fun replyAndSpeak(reply: String, dismissAfter: Boolean = false) {
            appendAiDialogTurn(rawQuery, "ИИ-пульт", reply)
            _uiState.update {
                it.copy(
                    aiHistory = renderAiDialog(),
                    aiSuggestions = emptyList(),
                    isListening = false
                )
            }
            aiManager.speak(reply) {
                if (dismissAfter) {
                    viewModelScope.launch(Dispatchers.Main) { dismissOverlay() }
                }
            }
        }

        when (action) {
            is com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.AdjustVolume -> {
                val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                if (audio == null) {
                    replyAndSpeak("Не удалось получить доступ к системной громкости.")
                    return true
                }
                when (action.direction) {
                    com.example.smarttvtuner.VoiceCommandAndDoctorRouter.VolumeDirection.UP -> {
                        audio.adjustStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.ADJUST_RAISE,
                            android.media.AudioManager.FLAG_SHOW_UI
                        )
                        replyAndSpeak("Сделала громче.", dismissAfter = true)
                    }
                    com.example.smarttvtuner.VoiceCommandAndDoctorRouter.VolumeDirection.DOWN -> {
                        audio.adjustStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.ADJUST_LOWER,
                            android.media.AudioManager.FLAG_SHOW_UI
                        )
                        replyAndSpeak("Сделала тише.", dismissAfter = true)
                    }
                    com.example.smarttvtuner.VoiceCommandAndDoctorRouter.VolumeDirection.MUTE -> {
                        audio.adjustStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.ADJUST_MUTE,
                            android.media.AudioManager.FLAG_SHOW_UI
                        )
                        replyAndSpeak("Звук выключен.", dismissAfter = true)
                    }
                    com.example.smarttvtuner.VoiceCommandAndDoctorRouter.VolumeDirection.UNMUTE -> {
                        audio.adjustStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.ADJUST_UNMUTE,
                            android.media.AudioManager.FLAG_SHOW_UI
                        )
                        replyAndSpeak("Звук включён.", dismissAfter = true)
                    }
                }
                return true
            }

            is com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.OpenIptvCategory -> {
                replyAndSpeak("Открываю IPTV: ${action.labelRu}.", dismissAfter = false)
                openIptvPlayer(initialCategoryId = action.categoryId)
                return true
            }

            is com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.SwitchTheme -> {
                setUiThemeStyle(action.style)
                replyAndSpeak("Включила тему: ${action.style.shortLabel}.", dismissAfter = true)
                return true
            }

            com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.CycleTheme -> {
                cycleUiThemeStyle()
                replyAndSpeak("Переключила тему на ${_uiState.value.uiThemeStyle.shortLabel}.", dismissAfter = true)
                return true
            }

            com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.CleanMemoryAndCaches -> {
                _uiState.update {
                    it.copy(aiHistory = renderAiDialog("🗣️ Вы: «$rawQuery»\n⏳ Очищаю память и неиспользуемые кэши..."), isListening = false)
                }
                viewModelScope.launch {
                    trimCachesViaAdb()
                    val (purged, freedBytes) = com.example.smarttvtuner.FeatureModuleManager.runIdleAutoPurgeIfDue(appContext)
                    val extra = if (purged > 0 && freedBytes > 0L) {
                        " Дополнительно освобождено ${freedBytes / 1024} КБ кэша модулей."
                    } else ""
                    replyAndSpeak("Память и временные кэши очищены.$extra", dismissAfter = false)
                }
                return true
            }

            com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.RunSelfTest -> {
                _uiState.update {
                    it.copy(aiHistory = renderAiDialog("🗣️ Вы: «$rawQuery»\n⏳ Проверяю подсистемы ТВ..."), isListening = false)
                }
                viewModelScope.launch {
                    val passport = com.example.smarttvtuner.SelfTestEngine.runSelfTest(
                        context = appContext,
                        trigger = "voice",
                        force = true
                    )
                    _uiState.update { it.copy(selfTestSummary = passport.summaryBadge) }
                    replyAndSpeak("Самопроверка завершена: ${passport.summaryBadge}.", dismissAfter = false)
                }
                return true
            }

            com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.BootstrapCoreStack -> {
                replyAndSpeak("Запускаю автонастройку базы: IPTV, Lampa, TorrServe и SmartTube.", dismissAfter = true)
                bootstrapCoreStackAll()
                return true
            }

            is com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.InstallCoreApp -> {
                val item = buildAggregatorCatalog().firstOrNull { it.id == action.appId }
                if (item != null) {
                    if (item.isInstalled) {
                        replyAndSpeak("${action.titleRu} уже установлен — открываю.", dismissAfter = false)
                    } else {
                        replyAndSpeak("Начинаю установку ${action.titleRu}.", dismissAfter = true)
                    }
                    installAggregator(item)
                } else {
                    replyAndSpeak("Открываю каталог приложений.")
                    openAggregatorCatalog()
                }
                return true
            }

            com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.SmartTubeGoogleSignInHelper -> {
                val stPkg = com.example.smarttvtuner.CoreStackBootstrapManager.SMARTTUBE_PACKAGES.firstOrNull { pkg ->
                    runCatching { appContext.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                }
                if (stPkg == null) {
                    replyAndSpeak("SmartTube ещё не установлен. Сначала скажите «Установи SmartTube».")
                    return true
                }
                val launchIntent = appContext.packageManager.getLeanbackLaunchIntentForPackage(stPkg)
                    ?: appContext.packageManager.getLaunchIntentForPackage(stPkg)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { appContext.startActivity(launchIntent) }
                    showToast("В SmartTube: Настройки → Аккаунты → Добавить → введите код на google.com/device")
                    replyAndSpeak(
                        "Открываю SmartTube. Перейдите в «Аккаунты → Добавить» и подтвердите код на телефоне через google.com/device — пароль на пульте вводить не нужно.",
                        dismissAfter = true
                    )
                } else {
                    replyAndSpeak("Не удалось открыть SmartTube.")
                }
                return true
            }

            is com.example.smarttvtuner.VoiceCommandAndDoctorRouter.LocalVoiceAction.RunDoctorHeal -> {
                runDoctorSelfHeal(rawQuery, action.symptom)
                return true
            }
        }
    }

    private fun runDoctorSelfHeal(
        rawQuery: String,
        symptom: com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom
    ) {
        _uiState.update {
            it.copy(
                aiHistory = renderAiDialog("🗣️ Вы: «$rawQuery»\n🩺 ИИ-Доктор проверяет: ${symptom.titleRu}..."),
                aiSuggestions = emptyList(),
                isListening = false
            )
        }
        viewModelScope.launch {
            val steps = mutableListOf<String>()
            var escalatedToCloud = false

            when (symptom) {
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.TORRSERVE_DOWN -> {
                    val (ok, msg) = com.example.smarttvtuner.CoreStackBootstrapManager.tuneTorrServeForDevice(
                        context = appContext,
                        adbManager = adbManager,
                        force = true
                    )
                    steps.add(msg)
                    if (!ok) {
                        escalatedToCloud = true
                        submitUserBugReport(description = rawQuery, symptomTag = symptom.symptomTag)
                    }
                }
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.LAMPA_ISSUE -> {
                    val (_, tsMsg) = com.example.smarttvtuner.CoreStackBootstrapManager.tuneTorrServeForDevice(
                        context = appContext,
                        adbManager = adbManager,
                        force = true
                    )
                    val (_, lampaMsg) = adbManager.syncLampaPresetFromGithub(
                        autoRestoreInLampa = false,
                        force = true
                    )
                    steps.add(tsMsg)
                    steps.add(lampaMsg)
                }
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.NO_SOUND -> {
                    val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                    if (audio != null) {
                        audio.adjustStreamVolume(
                            android.media.AudioManager.STREAM_MUSIC,
                            android.media.AudioManager.ADJUST_UNMUTE,
                            android.media.AudioManager.FLAG_SHOW_UI
                        )
                        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val cur = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                        if (cur < (max * 0.25f).toInt().coerceAtLeast(1)) {
                            audio.setStreamVolume(
                                android.media.AudioManager.STREAM_MUSIC,
                                (max * 0.35f).toInt().coerceAtLeast(1),
                                android.media.AudioManager.FLAG_SHOW_UI
                            )
                        }
                        steps.add("✓ Звук размучен и поднят до комфортного уровня.")
                    } else {
                        steps.add("Не удалось проверить системный звук.")
                        escalatedToCloud = true
                    }
                }
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.WIFI_ISSUE -> {
                    val net = QuickConnectivityHelper.queryStatus(appContext)
                    _uiState.update { it.copy(connectivityStatus = net) }
                    if (net.isOnline) {
                        steps.add("✓ Интернет работает (${net.networkLabel}).")
                    } else {
                        steps.add("Сеть не подключена — открываю настройки Wi-Fi.")
                        escalatedToCloud = true
                        submitUserBugReport(description = rawQuery, symptomTag = symptom.symptomTag)
                        openWifiSettings()
                    }
                }
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.SLOW_MEMORY -> {
                    trimCachesViaAdb()
                    val (purged, freed) = com.example.smarttvtuner.FeatureModuleManager.runIdleAutoPurgeIfDue(appContext)
                    steps.add("✓ Кэш приложений очищен.")
                    if (purged > 0 && freed > 0L) {
                        steps.add("✓ Удалены старые кэши модулей (${freed / 1024} КБ).")
                    }
                    val status = com.example.smarttvtuner.CoreStackBootstrapManager.inspectStatus(appContext)
                    if (status.torrServeInstalled) {
                        val (_, tsMsg) = com.example.smarttvtuner.CoreStackBootstrapManager.tuneTorrServeForDevice(
                            context = appContext,
                            adbManager = adbManager,
                            force = false
                        )
                        steps.add(tsMsg)
                    }
                }
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.VOICE_CHECK,
                com.example.smarttvtuner.VoiceCommandAndDoctorRouter.DoctorSymptom.GENERAL_CHECK -> {
                    val passport = com.example.smarttvtuner.SelfTestEngine.runSelfTest(
                        context = appContext,
                        trigger = "doctor",
                        force = true
                    )
                    _uiState.update { it.copy(selfTestSummary = passport.summaryBadge) }
                    steps.add("Диагностика: ${passport.summaryBadge}.")
                    if (passport.shouldReportAnomaly) {
                        escalatedToCloud = true
                        submitUserBugReport(description = rawQuery, symptomTag = symptom.symptomTag)
                    }
                }
            }

            val tail = if (escalatedToCloud) {
                " Если проблема осталась — отчёт уже отправлен облачному ИИ-агенту."
            } else {
                " Проверьте работу сейчас."
            }
            val reply = "ИИ-Доктор (${symptom.titleRu}): ${steps.joinToString(" ")}$tail"
            appendAiDialogTurn(rawQuery, "ИИ-Доктор", reply)
            _uiState.update {
                it.copy(
                    aiHistory = renderAiDialog(),
                    aiSuggestions = emptyList(),
                    isListening = false
                )
            }
            aiManager.speak(reply)
        }
    }

    private fun tryHandleExtendedTvVoiceCommand(rawQuery: String, cleanQuery: String): Boolean {
        fun replyAndSpeak(reply: String, dismissAfter: Boolean = false) {
            appendAiDialogTurn(rawQuery, "SmartTV", reply)
            _uiState.update {
                it.copy(
                    aiHistory = renderAiDialog(),
                    aiSuggestions = emptyList(),
                    isListening = false
                )
            }
            aiManager.speak(reply) {
                if (dismissAfter) {
                    viewModelScope.launch(Dispatchers.Main) { dismissOverlay() }
                }
            }
        }

        // 1. Голосовой запрос телепрограммы («что сейчас по 1+1», «программа ICTV», «телепрограмма»)
        val epgRegex = Regex("""(?:что\s+(?:сейчас\s+)?(?:идет|идёт)\s+(?:по|на)|телепрограмма|программа(?:\s+передач)?(?:\s+на|\s+по)?)\s+(.+)""")
        val epgMatch = epgRegex.find(cleanQuery)
        if (epgMatch != null) {
            val chQuery = epgMatch.groupValues[1]
                .replace(Regex("""^(?:каналу|канал|тв)\s+"""), "")
                .trim()
            if (chQuery.length >= 2) {
                _uiState.update {
                    it.copy(aiHistory = renderAiDialog("🗣️ Вы: «$rawQuery»\n⏳ Проверяю телепрограмму..."), isListening = false)
                }
                viewModelScope.launch {
                    val channel = iptvManager.findChannelByQuery(chQuery)
                    if (channel == null) {
                        replyAndSpeak("Канал «$chQuery» не найден в списках IPTV.")
                        return@launch
                    }
                    val (catChannels, _) = iptvManager.loadChannelsForCategory(channel.categoryId, forceRefresh = false)
                    val epgMap = iptvEpgManager.loadEpgForChannels(
                        categoryId = channel.categoryId,
                        channels = catChannels.ifEmpty { listOf(channel) },
                        playlistEpgUrl = iptvManager.getDiscoveredEpgUrl(channel.categoryId)
                    )
                    val info = epgMap[channel.id] ?: iptvEpgManager.getNowNextForChannel(channel)
                    if (info != null) {
                        val nextPart = if (info.nextTitle.isNotBlank()) " Далее: «${info.nextTitle}»." else ""
                        replyAndSpeak("На канале «${channel.name}» сейчас идёт «${info.currentTitle}» (${info.currentTimeRange}).$nextPart")
                    } else {
                        replyAndSpeak("Телепрограмма для канала «${channel.name}» сейчас недоступна в EPG.")
                    }
                }
                return true
            }
        }

        // 2. Таймер сна («таймер сна на 30 минут», «сон через 15 минут», «выключи автосон»)
        if (cleanQuery.contains("автосон") || cleanQuery.contains("таймер сна") ||
            Regex("""сон\s+через\s+\d+""").containsMatchIn(cleanQuery)
        ) {
            if (cleanQuery.contains("выкл") || cleanQuery.contains("откл") || cleanQuery.contains("убер")) {
                setSleepTimeoutMin(0)
                replyAndSpeak("Автопереход в режим сна отключён.", dismissAfter = true)
                return true
            }
            val mins = Regex("""(\d{1,3})""").find(cleanQuery)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (mins != null && mins > 0) {
                val applied = mins.coerceAtLeast(MIN_SLEEP_TIMEOUT_MIN)
                setSleepTimeoutMin(applied)
                replyAndSpeak("Таймер сна установлен на $applied минут.", dismissAfter = true)
                return true
            }
        }

        // 3. Обои голосом («обои космос», «обои природа», «обои погода», «следующие обои», «смени обои»)
        if (cleanQuery.contains("обои") || cleanQuery.contains("обоев") || cleanQuery.contains("фон экрана")) {
            when {
                cleanQuery.contains("космос") || cleanQuery.contains("неон") -> {
                    setWallpaperMode("space", "Космос и неон")
                    replyAndSpeak("Включила обои «Космос и неон».", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("природ") || cleanQuery.contains("пейзаж") -> {
                    setWallpaperMode("landscapes", "Природа и пейзажи")
                    replyAndSpeak("Включила обои «Природа и пейзажи».", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("погод") -> {
                    setWallpaperMode("weather", "Погода и сезон")
                    replyAndSpeak("Включила обои по погоде.", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("бинг") || cleanQuery.contains("bing") || cleanQuery.contains("фото дня") -> {
                    setWallpaperMode("bing", "Фото дня Bing")
                    replyAndSpeak("Включила фото дня Bing.", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("стекл") || cleanQuery.contains("атмосфер") -> {
                    setWallpaperMode("glass", "Атмосфера и Стекло")
                    replyAndSpeak("Включила обои «Атмосфера и Стекло».", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("темн") || cleanQuery.contains("тёмн") || cleanQuery.contains("черн") || cleanQuery.contains("выкл") -> {
                    setWallpaperMode("dark", "Тёмный фон")
                    replyAndSpeak("Включила тёмный фон без фото.", dismissAfter = true)
                    return true
                }
                cleanQuery.contains("смен") || cleanQuery.contains("следующ") || cleanQuery.contains("помен") || cleanQuery.contains("друг") -> {
                    stepWallpaper(1)
                    replyAndSpeak("Переключила обои.", dismissAfter = true)
                    return true
                }
            }
        }

        // 4. Проверка обновлений New Smart голосом
        if ((cleanQuery.contains("обнов") && (cleanQuery.contains("лаунчер") || cleanQuery.contains("new smart") || cleanQuery.contains("приложен") || cleanQuery.contains("провер"))) ||
            cleanQuery == "проверь обновления" || cleanQuery == "проверить обновления"
        ) {
            replyAndSpeak("Проверяю обновления New Smart на GitHub.", dismissAfter = false)
            checkAndInstallSelfUpdate()
            return true
        }

        // 5. Применение пресета Lampa голосом
        if (cleanQuery.contains("пресет ламп") || cleanQuery.contains("настройки ламп") || cleanQuery.contains("настрой ламп")) {
            replyAndSpeak("Загружаю и применяю настройки и плагины Lampa с GitHub.", dismissAfter = true)
            applyLampaPresetFromGithub(autoRestoreInLampa = true, force = true)
            return true
        }

        // 6. Пожелания / идеи новых функций от эксплуатанта (на утверждение владельцу)
        if (cleanQuery.startsWith("пожелани") ||
            cleanQuery.startsWith("предложени") ||
            cleanQuery.startsWith("идея ") ||
            cleanQuery.startsWith("идея для ") ||
            cleanQuery.startsWith("добавь функц") ||
            cleanQuery.startsWith("добавьте функц") ||
            cleanQuery.startsWith("добавь в приложени") ||
            cleanQuery.startsWith("добавьте в приложени") ||
            cleanQuery.startsWith("хочу чтобы ") ||
            cleanQuery.startsWith("хочу чтоб ") ||
            cleanQuery.startsWith("сделай чтобы ") ||
            cleanQuery.startsWith("сделайте чтобы ") ||
            cleanQuery.startsWith("было бы удобно ")
        ) {
            replyAndSpeak(
                "Записала ваше пожелание и отправила владельцу на утверждение. После одобрения облачный ИИ-агент реализует его и выпустит обновление.",
                dismissAfter = true
            )
            submitUserBugReport(description = rawQuery, symptomTag = "voice_wish", isFeatureRequest = true)
            return true
        }

        // 6b. Отправка жалобы о неисправности или диагностики в облако голосом
        if (cleanQuery.contains("сообщ") && (cleanQuery.contains("проблем") || cleanQuery.contains("ошибк") || cleanQuery.contains("неисправ") || cleanQuery.contains("баг")) ||
            cleanQuery.startsWith("не работает ") ||
            cleanQuery.startsWith("ошибка ") ||
            cleanQuery.startsWith("баг ") ||
            cleanQuery.contains("почини ")
        ) {
            replyAndSpeak("Записала описание неисправности и отправляю облачному ИИ-агенту для исправления.", dismissAfter = true)
            submitUserBugReport(description = rawQuery, symptomTag = "voice_complaint")
            return true
        }
        if (cleanQuery.contains("диагностик") || cleanQuery.contains("отправь лог") || cleanQuery.contains("отправить лог")) {
            replyAndSpeak("Открываю окно отправки неисправности ИИ-агенту.", dismissAfter = false)
            openReportIssueOverlay()
            return true
        }

        // 7. Настройка кнопок пульта и USB-флешки голосом
        if (cleanQuery.contains("кнопк") && cleanQuery.contains("пульт")) {
            replyAndSpeak("Открываю переназначение кнопок пульта.", dismissAfter = false)
            openRemoteButtonsSetup()
            return true
        }
        if (cleanQuery.contains("флешк") || cleanQuery.contains("usb") || cleanQuery.contains("юсб")) {
            replyAndSpeak("Открываю подключённые USB-накопители.", dismissAfter = false)
            openUsbStorageOverlay()
            return true
        }

        // 8. Этап 5: Персонализация рабочего стола, полок, Wi-Fi и Bluetooth голосом
        if (cleanQuery.contains("персонализ") || cleanQuery.contains("размер плит") ||
            cleanQuery.contains("скрыт") && cleanQuery.contains("прилож") ||
            (cleanQuery.contains("настро") && cleanQuery.contains("полк"))
        ) {
            replyAndSpeak("Открываю настройки рабочего стола, плиток и полок.", dismissAfter = false)
            openDesktopPersonalization()
            return true
        }
        if (cleanQuery.contains("wi fi") || cleanQuery.contains("wifi") || cleanQuery.contains("вай фай") || cleanQuery.contains("вайфай")) {
            replyAndSpeak("Открываю настройки Wi-Fi.", dismissAfter = true)
            openWifiSettings()
            return true
        }
        if (cleanQuery.contains("bluetooth") || cleanQuery.contains("блютуз") || cleanQuery.contains("блютус") || cleanQuery.contains("пульт") && cleanQuery.contains("подключ")) {
            replyAndSpeak("Открываю настройки Bluetooth и пультов.", dismissAfter = true)
            openBluetoothSettings()
            return true
        }

        return false
    }

    // ==================== ЭТАП 5: ПЕРСОНАЛИЗАЦИЯ РАБОЧЕГО СТОЛА, ПОЛОК И WI-FI / BLUETOOTH ====================

    fun refreshConnectivityStatus() {
        val status = QuickConnectivityHelper.queryStatus(appContext)
        _uiState.update { it.copy(connectivityStatus = status) }
    }

    fun openQuickConnectivity() {
        onUserInteraction()
        val status = QuickConnectivityHelper.queryStatus(appContext)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.QuickConnectivity,
                connectivityStatus = status
            )
        }
    }

    fun openDesktopPersonalization() {
        onUserInteraction()
        val status = QuickConnectivityHelper.queryStatus(appContext)
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.DesktopPersonalization,
                connectivityStatus = status
            )
        }
    }

    fun setTileSizeMode(mode: TileSizeMode) {
        onUserInteraction()
        val updated = _uiState.value.personalization.copy(tileSizeMode = mode)
        DesktopPersonalizationStore.save(appContext, updated)
        _uiState.update { it.copy(personalization = updated) }
        showToast("Размер плиток: ${mode.label}")
    }

    fun toggleShelfVisibility(shelf: ShelfType) {
        onUserInteraction()
        val current = _uiState.value.personalization
        val updated = when (shelf) {
            ShelfType.RECOMMENDATIONS -> current.copy(showRecommendationsShelf = !current.showRecommendationsShelf)
            ShelfType.HISTORY -> current.copy(showHistoryShelf = !current.showHistoryShelf)
            ShelfType.CONTINUE_WATCHING -> current.copy(showContinueWatchingShelf = !current.showContinueWatchingShelf)
            ShelfType.MEDIA -> current.copy(showMediaShelf = !current.showMediaShelf)
            else -> return
        }
        DesktopPersonalizationStore.save(appContext, updated)
        _uiState.update { it.copy(personalization = updated) }
        if (shelf == ShelfType.RECOMMENDATIONS && updated.showRecommendationsShelf && _uiState.value.lampaRecommendations.isEmpty()) {
            loadLampaRecommendations(_uiState.value.lampaSelectedGenreId, forceRefresh = false, prefetchNext = false)
        }
        val (title, enabled) = when (shelf) {
            ShelfType.RECOMMENDATIONS -> "Рекомендации LAMPA" to updated.showRecommendationsShelf
            ShelfType.HISTORY -> "История просмотров" to updated.showHistoryShelf
            ShelfType.CONTINUE_WATCHING -> "Продолжить просмотр" to updated.showContinueWatchingShelf
            ShelfType.MEDIA -> "Медиа и кинотеатры" to updated.showMediaShelf
        }
        showToast(if (enabled) "Полка «$title» включена" else "Полка «$title» скрыта")
    }

    fun hideAppFromDesktop(item: TvAppItem, fromShelf: ShelfType) {
        onUserInteraction()
        val current = _uiState.value.personalization
        val allPkgs = allInstalledApps.map { it.packageName }
        if (!DesktopPersonalizationPolicy.canHidePackage(item.packageName, allPkgs, current.hiddenPackages)) {
            showToast("Нельзя скрыть последнее приложение на экране")
            return
        }
        val updated = current.copy(hiddenPackages = current.hiddenPackages + item.packageName)
        DesktopPersonalizationStore.save(appContext, updated)
        _uiState.update { it.copy(personalization = updated) }
        bindShelves(focusShelf = fromShelf)
        showToast("🙈 Скрыто: ${item.label}. Вернуть можно в Настройки → Рабочий стол и полки")
    }

    fun unhideAppOnDesktop(packageName: String) {
        onUserInteraction()
        val current = _uiState.value.personalization
        if (packageName !in current.hiddenPackages) return
        val updated = current.copy(hiddenPackages = current.hiddenPackages - packageName)
        DesktopPersonalizationStore.save(appContext, updated)
        val label = allInstalledApps.firstOrNull { it.packageName == packageName }?.label ?: packageName
        _uiState.update { it.copy(personalization = updated) }
        bindShelves()
        showToast("👁️ Возвращено на экран: $label")
    }

    fun unhideAllAppsOnDesktop() {
        onUserInteraction()
        val current = _uiState.value.personalization
        if (current.hiddenPackages.isEmpty()) return
        val updated = current.copy(hiddenPackages = emptySet())
        DesktopPersonalizationStore.save(appContext, updated)
        _uiState.update { it.copy(personalization = updated) }
        bindShelves()
        showToast("👁️ Все скрытые приложения возвращены на главный экран")
    }

    fun openWifiSettings() {
        onUserInteraction()
        if (!QuickConnectivityHelper.openWifiSettings(appContext)) {
            showToast("Не удалось открыть настройки Wi-Fi")
        }
    }

    fun openBluetoothSettings() {
        onUserInteraction()
        if (!QuickConnectivityHelper.openBluetoothSettings(appContext)) {
            showToast("Не удалось открыть настройки Bluetooth")
        }
    }

    // ==================== ЭТАП 3: ПЕРЕНАЗНАЧЕНИЕ КНОПОК ПУЛЬТА И USB-МОНИТОР ====================

    fun openRemoteButtonsSetup() {
        onUserInteraction()
        VoiceButtonService.setKeyCaptureListener(null)
        val launcherState = queryDefaultLauncherState()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.RemoteButtons,
                defaultLauncherState = launcherState,
                remoteBindings = RemoteButtonManager.getAllBindings(appContext),
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = null
            )
        }
    }

    fun startCapturingRemoteKey() {
        onUserInteraction()
        _uiState.update { it.copy(isCapturingRemoteKey = true, capturedRemoteKeyCode = null) }
        VoiceButtonService.setKeyCaptureListener { code ->
            onRemoteKeyCaptured(code)
        }
    }

    fun onRemoteKeyCaptured(keyCode: Int) {
        if (!RemoteButtonPolicy.isRemappableKeyCode(keyCode)) {
            showToast("Эта системная кнопка защищена и не может быть переназначена")
            return
        }
        VoiceButtonService.setKeyCaptureListener(null)
        _uiState.update {
            it.copy(
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = keyCode
            )
        }
        showToast("Захвачена кнопка: ${RemoteButtonPolicy.describeKeyCode(keyCode)}")
    }

    fun cancelCapturingRemoteKey() {
        VoiceButtonService.setKeyCaptureListener(null)
        _uiState.update { it.copy(isCapturingRemoteKey = false, capturedRemoteKeyCode = null) }
    }

    fun saveRemoteButtonBinding(keyCode: Int, actionId: String, actionLabel: String) {
        onUserInteraction()
        VoiceButtonService.setKeyCaptureListener(null)
        val ok = RemoteButtonManager.saveBinding(appContext, keyCode, actionId, actionLabel)
        _uiState.update {
            it.copy(
                remoteBindings = RemoteButtonManager.getAllBindings(appContext),
                isCapturingRemoteKey = false,
                capturedRemoteKeyCode = null
            )
        }
        if (ok) {
            showToast("✓ Назначено: ${RemoteButtonPolicy.describeKeyCode(keyCode)} → $actionLabel")
        }
    }

    fun removeRemoteButtonBinding(keyCode: Int) {
        onUserInteraction()
        RemoteButtonManager.removeBinding(appContext, keyCode)
        _uiState.update { it.copy(remoteBindings = RemoteButtonManager.getAllBindings(appContext)) }
        showToast("Правило удалено: ${RemoteButtonPolicy.describeKeyCode(keyCode)}")
    }

    fun executeRemoteAction(actionId: String) {
        onUserInteraction()
        when {
            actionId == RemoteButtonPolicy.ACTION_LAUNCH_IPTV -> openIptvPlayer()
            actionId == RemoteButtonPolicy.ACTION_LAUNCH_CABLE_TV -> openCableTv()
            actionId == RemoteButtonPolicy.ACTION_LAUNCH_AI_VOICE -> openAiAssistant(autoStartVoice = true)
            actionId == RemoteButtonPolicy.ACTION_NEXT_WALLPAPER -> stepWallpaper(1)
            actionId == RemoteButtonPolicy.ACTION_SLEEP_NOW -> setSleepMode(true)
            actionId == RemoteButtonPolicy.ACTION_OPEN_LAMPA -> {
                val lampaPkg = listOf("top.rootu.lampa", "tv.lampa.app", "io.lampa.app")
                    .firstOrNull { isPackageInstalledSync(it) }
                if (lampaPkg != null) {
                    viewModelScope.launch(Dispatchers.IO) { adbManager.ensureTorrServeRunning() }
                    launchPackageDirect(lampaPkg, "LAMPA")
                } else {
                    showToast("LAMPA не установлена — откройте Настройки → Кино-агрегаторы")
                }
            }
            actionId == RemoteButtonPolicy.ACTION_OPEN_SMARTTUBE -> {
                val ytPkg = listOf(
                    "org.smarttube.stable",
                    "org.smarttube.beta",
                    "com.teamsmart.videomanager.tv",
                    "com.google.android.youtube.tv"
                ).firstOrNull { isPackageInstalledSync(it) }
                if (ytPkg != null) {
                    launchPackageDirect(ytPkg, "SmartTube / YouTube")
                } else {
                    showToast("SmartTube / YouTube не найден")
                }
            }
            actionId.startsWith(RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX) -> {
                val pkg = actionId.removePrefix(RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX).trim()
                if (pkg.isNotEmpty()) {
                    launchPackageDirect(pkg, pkg.substringAfterLast('.'))
                }
            }
        }
    }

    private fun launchPackageDirect(pkg: String, fallbackLabel: String) {
        val pm = appContext.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            VoiceButtonService.allowExplicitPackageLaunch(pkg, 8_000L)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { appContext.startActivity(intent) }
                .onFailure { err ->
                    DiagnosticsReporter.recordBehavioralAnomaly(
                        code = "app_launch_exception",
                        expectedOutcome = "Запустить приложение $fallbackLabel ($pkg)",
                        actualOutcome = "startActivity выбросил ${err.javaClass.simpleName}: ${err.message}",
                        extra = mapOf("pkg" to pkg)
                    )
                    showToast("Не удалось открыть $fallbackLabel")
                }
        } else {
            DiagnosticsReporter.recordBehavioralAnomaly(
                code = "app_launch_no_intent",
                expectedOutcome = "Найти launcher Intent для $fallbackLabel ($pkg)",
                actualOutcome = "getLeanbackLaunchIntentForPackage и getLaunchIntentForPackage вернули null",
                extra = mapOf("pkg" to pkg)
            )
            showToast("Приложение $fallbackLabel не найдено")
        }
    }

    fun onUsbStorageEvent(mountedLabel: String?, ejected: Boolean) {
        viewModelScope.launch {
            if (!ejected) {
                delay(700L) // Даём Android завершить монтирование файловой системы
            }
            refreshUsbDrives()
            val drivesNow = _uiState.value.usbDrives
            if (ejected) {
                showWallpaperPill("⏏️ USB-накопитель отключён")
            } else if (drivesNow.isNotEmpty()) {
                val name = drivesNow.first().label.ifBlank { mountedLabel ?: "USB-накопитель" }
                showWallpaperPill("💾 Подключён $name · откройте «💾 USB» вверху")
            }
        }
    }

    fun refreshUsbDrives() {
        viewModelScope.launch(Dispatchers.IO) {
            val drives = UsbStorageReceiver.scanMountedDrives(appContext)
            val usbCapableApps = discoverUsbCapableApps()
            _uiState.update {
                it.copy(
                    usbDrives = drives,
                    usbApps = usbCapableApps
                )
            }
        }
    }

    private fun discoverUsbCapableApps(): List<TvAppItem> {
        val preferredKeywords = listOf(
            "courville.nova", "xbmc.kodi", "videolan.vlc", "brouken.player", "gtvbox.videoplayer",
            "mxtech.videoplayer", "lonelycatgames.xplore", "alphainventor.filemanager",
            "cxinventor.file", "nextapp.fx", "pl.solidexplorer", "mixplorer", "filemanager",
            "files", "explorer", "commander"
        )
        return allInstalledApps.filter { app ->
            val p = app.packageName.lowercase()
            val l = app.label.lowercase()
            preferredKeywords.any { kw -> p.contains(kw) || l.contains("file") || l.contains("файл") || l.contains("explorer") }
        }.distinctBy { it.packageName }.take(12)
    }

    fun openUsbStorageOverlay() {
        onUserInteraction()
        refreshUsbDrives()
        _uiState.update {
            it.copy(
                activeOverlay = ActiveOverlay.UsbStorage,
                usbApps = discoverUsbCapableApps()
            )
        }
    }

    fun openUsbInApp(app: TvAppItem) {
        onUserInteraction()
        launchApp(app)
    }

    fun openAndroidStorageSettings() {
        onUserInteraction()
        val ok = runCatching {
            appContext.startActivity(
                Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (!ok) {
            openAndroidSettings()
        }
    }

    // ==================== ЭКСПОРТ И ИМПОРТ ПРОФИЛЯ NEW SMART (QR :8080) ====================

    fun exportProfileBackupJson(): String {
        return runCatching {
            val root = org.json.JSONObject()
            root.put("schema", "new_smart_profile_v1")
            root.put("appVersion", adbManager.getInstalledVersionName())
            root.put("exportedAtMs", System.currentTimeMillis())

            root.put("favoritePackages", prefs.getString("favorite_packages", "").orEmpty())
            root.put("mediaOrder", prefs.getString("media_order", "").orEmpty())
            root.put("allAppsOrder", prefs.getString("all_apps_order", "").orEmpty())
            root.put("sleepTimeoutMin", loadSleepTimeoutMin())
            root.put("sleepClockDurationMin", loadSleepClockDurationMin())
            root.put("weatherCity", getSavedWeatherCity())
            root.put("wallpaperMode", envManager.getWallpaperMode())
            root.put("voiceGender", aiManager.getVoiceGender())
            root.put("iptvCustomPlaylistUrl", iptvManager.getCustomPlaylistUrl())
            root.put("iptvFavorites", org.json.JSONArray(iptvManager.exportFavoritesRawJson()))
            root.put("remoteButtonBindings", RemoteButtonManager.exportRaw(appContext))
            root.put("desktopPersonalization", _uiState.value.personalization.toJson())

            val afrObj = org.json.JSONObject().apply {
                put("enabled", afrManager.isEnabled())
                put("matchFractional", afrManager.isMatchFractional())
                put("allowNonSeamless", afrManager.isAllowNonSeamless())
            }
            root.put("afr", afrObj)

            val aiArr = org.json.JSONArray()
            for (p in aiManager.getProfiles()) {
                aiArr.put(
                    org.json.JSONObject().apply {
                        put("id", p.id)
                        put("wakeWords", p.wakeWords.joinToString(", "))
                        put("apiKey", p.apiKey)
                        put("model", p.model)
                        put("endpoint", p.endpoint)
                    }
                )
            }
            root.put("aiProfiles", aiArr)
            root.toString(2)
        }.getOrDefault("{}")
    }

    fun importProfileBackupJson(rawJson: String): Pair<Boolean, String> {
        return try {
            val root = org.json.JSONObject(rawJson)
            if (root.optString("schema") != "new_smart_profile_v1") {
                return false to "Неизвестный формат файла бэкапа New Smart"
            }

            val editor = prefs.edit()
            root.optString("favoritePackages", "").takeIf { it.isNotBlank() }?.let {
                editor.putString("favorite_packages", it)
            }
            root.optString("mediaOrder", "").takeIf { it.isNotBlank() }?.let {
                editor.putString("media_order", it)
            }
            root.optString("allAppsOrder", "").takeIf { it.isNotBlank() }?.let {
                editor.putString("all_apps_order", it)
            }
            if (root.has("sleepTimeoutMin")) {
                editor.putInt(KEY_SLEEP_TIMEOUT_MIN, root.optInt("sleepTimeoutMin", 15))
            }
            if (root.has("sleepClockDurationMin")) {
                editor.putInt(KEY_SLEEP_CLOCK_DURATION_MIN, root.optInt("sleepClockDurationMin", 5))
            }
            editor.apply()

            root.optString("weatherCity", "").takeIf { it.isNotBlank() }?.let { envManager.setCity(it) }
            root.optString("wallpaperMode", "").takeIf { it.isNotBlank() }?.let { envManager.setWallpaperMode(it) }
            root.optString("voiceGender", "").takeIf { it == "male" || it == "female" }?.let {
                appContext.getSharedPreferences("ai_assistant_prefs", Context.MODE_PRIVATE)
                    .edit().putString("tts_voice_gender", it).apply()
            }
            if (root.has("iptvCustomPlaylistUrl")) {
                iptvManager.saveCustomPlaylistUrl(root.optString("iptvCustomPlaylistUrl", ""))
            }
            root.optJSONArray("iptvFavorites")?.let { arr ->
                iptvManager.importFavoritesRawJson(arr.toString())
            }
            if (root.has("remoteButtonBindings")) {
                RemoteButtonManager.importRaw(appContext, root.optString("remoteButtonBindings", ""))
            }
            root.optJSONObject("desktopPersonalization")?.let { persObj ->
                val loadedPers = DesktopPersonalizationConfig.fromJson(persObj)
                DesktopPersonalizationStore.save(appContext, loadedPers)
                _uiState.update { it.copy(personalization = loadedPers) }
            }
            root.optJSONObject("afr")?.let { afr ->
                if (afr.has("enabled")) afrManager.setEnabled(afr.optBoolean("enabled", true))
                if (afr.has("matchFractional")) afrManager.setMatchFractional(afr.optBoolean("matchFractional", true))
                if (afr.has("allowNonSeamless")) afrManager.setAllowNonSeamless(afr.optBoolean("allowNonSeamless", true))
            }
            root.optJSONArray("aiProfiles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim()
                    if (id.isNotBlank()) {
                        aiManager.saveProfile(
                            id = id,
                            wakeWords = o.optString("wakeWords", ""),
                            apiKey = o.optString("apiKey", ""),
                            model = o.optString("model", ""),
                            endpoint = o.optString("endpoint", "")
                        )
                    }
                }
            }

            viewModelScope.launch(Dispatchers.Main) {
                loadAllApps()
                refreshEnvironment()
                _uiState.update {
                    it.copy(
                        sleepTimeoutMin = loadSleepTimeoutMin(),
                        sleepClockDurationMin = loadSleepClockDurationMin(),
                        voiceGender = aiManager.getVoiceGender(),
                        aiStatus = aiManager.getSummaryStatus(),
                        iptvCategories = iptvManager.getCategories(),
                        iptvFavoriteIds = iptvManager.getFavoriteIds(),
                        iptvCustomPlaylistUrl = iptvManager.getCustomPlaylistUrl(),
                        afrState = afrManager.buildInitialState()
                    )
                }
                showToast("✅ Профиль New Smart восстановлен!")
            }
            true to "Профиль New Smart успешно восстановлен!"
        } catch (e: Exception) {
            false to "Ошибка разбора бэкапа: ${e.message ?: "неверный JSON"}"
        }
    }

    // ==================== ВСТРОЕННЫЙ IPTV-ПЛЕЕР С АВТООБНОВЛЯЕМЫМИ СПИСКАМИ ====================

    fun openCableTv(preferredInputId: String? = null) {
        onUserInteraction()
        val (ok, msg) = com.example.smarttvtuner.DigitalCableTvManager.launchCableTv(appContext, preferredInputId)
        if (ok) {
            dismissOverlay()
        }
        showToast(msg)
    }

    fun openCableTvHub() {
        onUserInteraction()
        val caps = com.example.smarttvtuner.DigitalCableTvManager.detectCapabilities(appContext)
        _uiState.update {
            it.copy(
                isCableTvAvailable = caps.isAvailable,
                cableTvInputs = caps.inputs,
                activeOverlay = ActiveOverlay.CableTvHub
            )
        }
    }

    fun scanCableTvChannels(preferredInputId: String? = null) {
        onUserInteraction()
        val (ok, msg) = com.example.smarttvtuner.DigitalCableTvManager.launchChannelScan(appContext, preferredInputId)
        if (ok) {
            dismissOverlay()
        }
        showToast(msg)
    }

    fun openIptvPlayer(initialChannelQuery: String? = null, initialCategoryId: String? = null) {
        onUserInteraction()
        com.example.smarttvtuner.FeatureModuleManager.markModuleUsed(appContext, com.example.smarttvtuner.FeatureModuleId.AI_ASSISTANT)
        aiManager.stopSpeaking()
        val categories = iptvManager.getCategories()
        com.example.smarttvtuner.FeatureModuleManager.markModuleUsed(appContext, com.example.smarttvtuner.FeatureModuleId.IPTV)
        val requestedCat = initialCategoryId?.takeIf { id -> categories.any { it.id == id } }
        val savedCat = requestedCat ?: iptvManager.getLastCategoryId().let { saved ->
            if (categories.any { it.id == saved }) saved else IptvManager.DEFAULT_CATEGORY_ID
        }
        val lastWatched = iptvManager.getLastWatchedChannel()

        _uiState.update {
            it.copy(
                isSleepMode = false,
                isSleepScreenBlackedOut = false,
                activeOverlay = ActiveOverlay.IptvPlayer,
                iptvCategories = categories,
                iptvSelectedCategoryId = savedCat,
                iptvFavoriteIds = iptvManager.getFavoriteIds(),
                iptvCurrentChannel = if (initialChannelQuery.isNullOrBlank()) lastWatched else it.iptvCurrentChannel,
                iptvIsLoading = true,
                iptvStatusMessage = null
            )
        }

        iptvLoadJob?.cancel()
        iptvLoadJob = viewModelScope.launch {
            if (!initialChannelQuery.isNullOrBlank()) {
                val matched = iptvManager.findChannelByQuery(initialChannelQuery)
                if (_uiState.value.activeOverlay !is ActiveOverlay.IptvPlayer) return@launch
                if (matched != null) {
                    val catId = matched.categoryId
                    val (channels, err) = iptvManager.loadChannelsForCategory(catId, forceRefresh = false)
                    if (_uiState.value.activeOverlay !is ActiveOverlay.IptvPlayer) return@launch
                    iptvManager.saveLastCategoryId(catId)
                    iptvManager.saveLastWatchedChannel(matched)
                    _uiState.update {
                        it.copy(
                            iptvSelectedCategoryId = catId,
                            iptvChannels = channels,
                            iptvCurrentChannel = matched,
                            iptvIsLoading = false,
                            iptvStatusMessage = err
                        )
                    }
                    refreshIptvEpgAsync(catId, channels)
                    showToast("📺 Включаю канал «${matched.name}»")
                    return@launch
                } else {
                    showToast("Канал «$initialChannelQuery» не найден — открываю список IPTV")
                }
            }

            val (channels, err) = iptvManager.loadChannelsForCategory(savedCat, forceRefresh = false)
            if (_uiState.value.activeOverlay !is ActiveOverlay.IptvPlayer) return@launch
            val targetChannel = lastWatched?.takeIf { lw -> channels.any { it.id == lw.id } }
                ?: channels.firstOrNull()
            if (targetChannel != null) {
                iptvManager.saveLastWatchedChannel(targetChannel)
            }
            _uiState.update {
                it.copy(
                    iptvChannels = channels,
                    iptvCurrentChannel = targetChannel ?: it.iptvCurrentChannel,
                    iptvIsLoading = false,
                    iptvStatusMessage = err
                )
            }
            refreshIptvEpgAsync(savedCat, channels)
        }
    }

    private fun refreshIptvEpgAsync(categoryId: String, channels: List<IptvChannel>) {
        if (channels.isEmpty()) return
        viewModelScope.launch {
            val epgMap = iptvEpgManager.loadEpgForChannels(
                categoryId = categoryId,
                channels = channels,
                playlistEpgUrl = iptvManager.getDiscoveredEpgUrl(categoryId)
            )
            if (epgMap.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(iptvEpgMap = state.iptvEpgMap + epgMap)
                }
            }
        }
    }

    fun selectIptvCategory(
        categoryId: String,
        forceRefresh: Boolean = false,
        autoPlayFirst: Boolean = false
    ) {
        onUserInteraction()
        iptvManager.saveLastCategoryId(categoryId)
        _uiState.update {
            it.copy(
                iptvSelectedCategoryId = categoryId,
                iptvIsLoading = true,
                iptvStatusMessage = null
            )
        }
        iptvLoadJob?.cancel()
        iptvLoadJob = viewModelScope.launch {
            val (channels, err) = iptvManager.loadChannelsForCategory(categoryId, forceRefresh = forceRefresh)
            if (_uiState.value.activeOverlay !is ActiveOverlay.IptvPlayer) return@launch
            val autoChannel = if (autoPlayFirst) channels.firstOrNull() else null
            if (autoChannel != null) {
                iptvManager.saveLastWatchedChannel(autoChannel)
            }
            _uiState.update {
                it.copy(
                    iptvChannels = channels,
                    iptvCurrentChannel = autoChannel ?: it.iptvCurrentChannel,
                    iptvIsLoading = false,
                    iptvStatusMessage = err
                )
            }
            refreshIptvEpgAsync(categoryId, channels)
            if (forceRefresh && channels.isNotEmpty()) {
                showToast("✅ Список каналов обновлён (${channels.size})")
            }
        }
    }

    fun stepIptvCategory(delta: Int, autoPlayFirst: Boolean) {
        onUserInteraction()
        val state = _uiState.value
        val cats = state.iptvCategories
        if (cats.size <= 1) return
        val nextIdx = com.example.smarttvtuner.IptvPlayerHelpers.stepCategoryIndex(
            categoryIds = cats.map { it.id },
            currentCategoryId = state.iptvSelectedCategoryId,
            delta = delta,
            skipFavoritesIfEmpty = autoPlayFirst,
            favoritesEmpty = state.iptvFavoriteIds.isEmpty(),
            favoritesCategoryId = IptvManager.CATEGORY_FAVORITES
        ) ?: return
        val nextCat = cats[nextIdx]
        if (nextCat.id == state.iptvSelectedCategoryId) return
        showToast("Жанр: ${nextCat.label}")
        selectIptvCategory(nextCat.id, forceRefresh = false, autoPlayFirst = autoPlayFirst)
    }

    fun refreshCurrentIptvCategory() {
        selectIptvCategory(_uiState.value.iptvSelectedCategoryId, forceRefresh = true)
    }

    fun selectIptvChannel(channel: IptvChannel) {
        onUserInteraction()
        iptvManager.saveLastWatchedChannel(channel)
        _uiState.update { it.copy(iptvCurrentChannel = channel) }
    }

    fun stepIptvChannel(delta: Int) {
        onUserInteraction()
        val list = _uiState.value.iptvChannels
        if (list.isEmpty()) return
        val cur = _uiState.value.iptvCurrentChannel
        val curIdx = cur?.let { c -> list.indexOfFirst { it.id == c.id } } ?: -1
        val nextIdx = if (curIdx < 0) {
            0
        } else {
            ((curIdx + delta) % list.size + list.size) % list.size
        }
        selectIptvChannel(list[nextIdx])
    }

    fun toggleIptvFavorite(channel: IptvChannel) {
        onUserInteraction()
        val added = iptvManager.toggleFavorite(channel)
        val favIds = iptvManager.getFavoriteIds()
        val updatedChannels = if (_uiState.value.iptvSelectedCategoryId == IptvManager.CATEGORY_FAVORITES) {
            iptvManager.getFavoriteChannels()
        } else {
            _uiState.value.iptvChannels
        }
        _uiState.update {
            it.copy(
                iptvFavoriteIds = favIds,
                iptvChannels = updatedChannels
            )
        }
        showToast(if (added) "★ «${channel.name}» добавлен в избранные каналы" else "Убран из избранных: «${channel.name}»")
    }

    fun saveCustomIptvPlaylistUrl(rawUrl: String) {
        val cleaned = iptvManager.saveCustomPlaylistUrl(rawUrl)
        val cats = iptvManager.getCategories()
        _uiState.update {
            it.copy(
                iptvCategories = cats,
                iptvCustomPlaylistUrl = cleaned
            )
        }
        if (cleaned.isNotBlank()) {
            showToast("📺 Свой M3U плейлист подключён — загружаю каналы")
            if (_uiState.value.activeOverlay is ActiveOverlay.IptvPlayer) {
                selectIptvCategory(IptvManager.CATEGORY_CUSTOM, forceRefresh = true)
            }
        } else {
            showToast("Пользовательский M3U плейлист очищен")
        }
    }

    private fun tryHandleIptvVoiceCommand(rawQuery: String, cleanQuery: String): Boolean {
        val nonIptvPlatformHints = listOf(
            "ютуб", "ютьюб", "youtube", "смарттуб", "смарт туб", "smarttube",
            "рутуб", "rutube", "твич", "twitch", "тикток", "tiktok", "телеграм", "telegram"
        )
        if (nonIptvPlatformHints.any { cleanQuery.contains(it) }) {
            return false
        }

        val channelMatch = Regex("""(?:включи|открой|покажи|запусти)?\s*(телеканал|канал)\s+(.+)""")
            .find(cleanQuery)
        if (channelMatch != null) {
            val keyword = channelMatch.groupValues[1]
            val channelQuery = channelMatch.groupValues[2].trim()
            if (channelQuery.length >= 2) {
                val explicitTvChannel = keyword == "телеканал" ||
                    cleanQuery.contains("иптв") ||
                    cleanQuery.contains("iptv") ||
                    cleanQuery.contains("тв канал") ||
                    cleanQuery.contains("телевид")
                if (explicitTvChannel) {
                    openIptvPlayer(initialChannelQuery = channelQuery)
                } else {
                    _uiState.update {
                        it.copy(
                            aiHistory = renderAiDialog(footerStatus = "🗣️ Вы: «$rawQuery»\n⏳ Проверяю..."),
                            isListening = false
                        )
                    }
                    viewModelScope.launch {
                        val matched = iptvManager.findChannelByQuery(channelQuery)
                        if (matched != null) {
                            openIptvPlayer(initialChannelQuery = channelQuery)
                        } else {
                            continueAiQueryAfterIptv(rawQuery, cleanQuery)
                        }
                    }
                }
                return true
            }
        }

        val isOpenIptv = cleanQuery == "тв" || cleanQuery == "иптв" || cleanQuery == "iptv" ||
            cleanQuery.contains("включи тв") || cleanQuery.contains("открой тв") ||
            cleanQuery.contains("включи телев") || cleanQuery.contains("открой телев") ||
            cleanQuery.contains("телеканал") || cleanQuery.contains("иптв") ||
            cleanQuery.contains("iptv")
        if (isOpenIptv) {
            openIptvPlayer()
            return true
        }
        return false
    }

    private fun ensureLampaInstalledOnFirstLaunch() {
        if (prefs.getBoolean("lampa_first_run_checked", false)) return
        val profile = TvPlatformDetector.detect(appContext)
        // Тихую автоустановку выполняем только на Android TV с уже авторизованным локальным ADB;
        // на Google TV без ADB не прерываем первый запуск окном установщика — LAMPA доступна в 1 клик в каталоге.
        if (profile.useZeroAdbMode) {
            prefs.edit().putBoolean("lampa_first_run_checked", true).apply()
            return
        }
        viewModelScope.launch {
            delay(4_500L)
            if (_uiState.value.installingAggregatorId != null) return@launch
            val lampaPkgs = listOf("top.rootu.lampa", "tv.lampa.app", "io.github.lampa", "ru.twicker.lampa")
            val installedNow = withContext(Dispatchers.IO) {
                lampaPkgs.any { pkg ->
                    runCatching { appContext.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                }
            }
            if (installedNow) {
                prefs.edit().putBoolean("lampa_first_run_checked", true).apply()
                return@launch
            }
            val adbReady = adbManager.executeShell("echo adb_ok", timeoutMs = 3_000L)
                .getOrDefault("")
                .contains("adb_ok")
            if (!adbReady) {
                prefs.edit().putBoolean("lampa_first_run_checked", true).apply()
                return@launch
            }
            val outcome = withContext(Dispatchers.IO) {
                val sb = StringBuilder()
                val url = adbManager.resolveGithubApkUrl("lampa-app/LAMPA")
                if (url != null) {
                    adbManager.downloadAndInstallApkDetailed(
                        appTitle = "Lampa",
                        familyKey = "lampa",
                        defaultPackageName = "top.rootu.lampa",
                        downloadUrl = url,
                        log = sb,
                        allowSystemInstallerFallback = false
                    )
                } else {
                    ApkInstallOutcome.FAILED
                }
            }
            if (outcome == ApkInstallOutcome.INSTALLED_SILENTLY || outcome == ApkInstallOutcome.ALREADY_INSTALLED) {
                loadAllApps()
                if (outcome == ApkInstallOutcome.INSTALLED_SILENTLY) {
                    applyLampaPresetFromGithub(autoRestoreInLampa = true, force = true)
                }
            }
            prefs.edit().putBoolean("lampa_first_run_checked", true).apply()
        }
    }

    override fun onCleared() {
        super.onCleared()
        sleepTimerJob?.cancel()
        sleepClockOffJob?.cancel()
        wallpaperToastJob?.cancel()
        webServer.stop()
        aiManager.shutdown()
        com.example.smarttvtuner.WifiStartupDiagnosticsProbe.onConnectivityChanged = null
    }
}

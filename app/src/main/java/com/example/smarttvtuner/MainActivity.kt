package com.example.smarttvtuner

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.smarttvtuner.model.ActiveOverlay
import com.example.smarttvtuner.system.PackageChangeReceiver
import com.example.smarttvtuner.system.UsbStorageReceiver
import com.example.smarttvtuner.ui.LauncherScreen
import com.example.smarttvtuner.ui.theme.SmartTvTunerTheme
import com.example.smarttvtuner.viewmodel.LauncherViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()
    private var directSpeechRecognizer: SpeechRecognizer? = null
    private var speechStartJob: Job? = null
    private var speechWatchdogJob: Job? = null
    private var bleDeadMicWatchdogJob: Job? = null
    private var lastSpeechStopElapsedMs: Long = 0L
    private var speechRetryCount: Int = 0
    private var zeroAudioRetryCount: Int = 0
    private var sessionGotSpeechActivity: Boolean = false
    private var sessionRmsCallbackCount: Int = 0
    private var isSpeechSessionRunning: Boolean = false

    private val packageChangeReceiver = PackageChangeReceiver(
        onPackagesChanged = { viewModel.loadAllApps() },
        onLampaInstalledOrUpdated = { pkg -> viewModel.onLampaPackageInstalledOrUpdated(pkg) }
    )

    private val usbStorageReceiver = UsbStorageReceiver { label, ejected ->
        viewModel.onUsbStorageEvent(label, ejected)
    }

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    viewModel.onSystemScreenWake()
                    WifiStartupDiagnosticsProbe.onScreenWake(this@MainActivity)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    viewModel.onSystemScreenOff()
                }
            }
        }
    }

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDefaultLauncherState()
    }

    private fun requestSystemHomeRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (roleManager.isRoleHeld(RoleManager.ROLE_HOME)) {
                    Toast.makeText(this, "✓ New Smart уже выбран главным экраном!", Toast.LENGTH_SHORT).show()
                    viewModel.refreshDefaultLauncherState()
                    return
                }
                val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
                val launched = runCatching {
                    homeRoleLauncher.launch(intent)
                    true
                }.getOrDefault(false)
                if (launched) return
            }
        }
        val homeSettingsOk = runCatching {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        if (!homeSettingsOk) {
            Toast.makeText(
                this,
                "Google TV скрывает выбор Home — используйте Способ 1 («Спец. возможности»)",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val voiceInputLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        VoiceButtonService.setIntentSpeechActive(false)
        VoiceButtonService.setDirectSpeechActive(false)
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim()
            if (!spoken.isNullOrEmpty()) {
                when (viewModel.uiState.value.activeOverlay) {
                    is ActiveOverlay.ReportIssue -> viewModel.onBugReportVoiceResult(spoken)
                    is ActiveOverlay.CityPicker -> viewModel.onCityVoiceResult(spoken)
                    is ActiveOverlay.WelcomeWizard -> viewModel.onOnboardingWeatherVoiceResult(spoken)
                    else -> viewModel.handleUserAiQuery(spoken)
                }
                return@registerForActivityResult
            }
        }
        if (viewModel.uiState.value.activeOverlay is ActiveOverlay.WelcomeWizard) {
            viewModel.onOnboardingWeatherVoiceFailed(
                errorCode = result.resultCode,
                reason = "Голосовой ввод отменён или пуст",
                audioSummary = summarizeAudioInputs()
            )
        } else {
            viewModel.updateSpeechUi("🎙 Голосовой ввод завершён. Нажмите «ГОЛОС» ещё раз.", listening = false)
        }
    }

    private fun launchIntentSpeechFallback(recognizerIntent: Intent): Boolean {
        val intentWithPrompt = Intent(recognizerIntent).apply {
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите запрос для New Smart")
        }
        return runCatching {
            VoiceButtonService.setIntentSpeechActive(true)
            VoiceButtonService.setDirectSpeechActive(true)
            viewModel.updateSpeechUi("🎙 Говорите в пульт...", listening = true)
            voiceInputLauncher.launch(intentWithPrompt)
            true
        }.onFailure { err ->
            VoiceButtonService.setIntentSpeechActive(false)
            VoiceButtonService.setDirectSpeechActive(false)
            Log.w("NewSmartVoice", "ACTION_RECOGNIZE_SPEECH fallback failed", err)
        }.getOrDefault(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC

        packageChangeReceiver.register(this)
        usbStorageReceiver.register(this)
        RemoteButtonManager.ensureLoaded(this)
        ContextCompat.registerReceiver(
            this,
            screenWakeReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        lifecycleScope.launch {
            viewModel.voiceTriggerEvents.collect {
                delay(25)
                startSystemVoiceRecognition()
            }
        }

        setContent {
            SmartTvTunerTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.toastMessage) {
                    val msg = uiState.toastMessage
                    if (!msg.isNullOrBlank()) {
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        viewModel.consumeToast()
                    }
                }

                LauncherScreen(
                    state = uiState,
                    onUserInteraction = viewModel::onUserInteraction,
                    onConsumeFocusEvent = viewModel::consumeFocusTargetEvent,
                    onExpandDrawerChange = viewModel::setDrawerExpanded,
                    onSleepModeChange = viewModel::setSleepMode,
                    onAppClick = viewModel::launchApp,
                    onAppLongClick = viewModel::openCardMenu,
                    onCycleLampaGenreLeft = viewModel::cycleLampaGenreLeft,
                    onLampaRecClick = viewModel::onLampaRecommendationClick,
                    onLampaRecLongClick = viewModel::onLampaRecommendationLongClick,
                    onHistoryItemClick = viewModel::onHistoryItemClick,
                    onHistoryItemLongClick = { item -> viewModel.openMediaItemMenu(item, fromContinueWatching = false) },
                    onContinueItemClick = viewModel::onContinueItemClick,
                    onContinueItemLongClick = { item -> viewModel.openMediaItemMenu(item, fromContinueWatching = true) },
                    onMediaNextEpisode = { item -> viewModel.advanceMediaSeriesEpisode(item, +1) },
                    onMediaPrevEpisode = { item -> viewModel.advanceMediaSeriesEpisode(item, -1) },
                    onMediaOpenOtherApp = viewModel::openMediaItemInOtherSource,
                    onMediaMarkWatched = viewModel::markMediaItemWatched,
                    onMediaRemove = viewModel::removeMediaItemFromHistory,
                    onToggleHourlyWeather = viewModel::toggleHourlyWeather,
                    onCloseHourlyWeather = viewModel::closeHourlyWeather,
                    onRefreshHourlyWeather = viewModel::refreshHourlyWeather,
                    onOpenWeatherCity = viewModel::openCityPicker,
                    onOpenIptv = { viewModel.openIptvPlayer() },
                    onSelectIptvCategory = { catId -> viewModel.selectIptvCategory(catId, forceRefresh = false) },
                    onStepIptvCategory = viewModel::stepIptvCategory,
                    onRefreshIptvCategory = viewModel::refreshCurrentIptvCategory,
                    onSelectIptvChannel = viewModel::selectIptvChannel,
                    onStepIptvChannel = viewModel::stepIptvChannel,
                    onToggleIptvFavorite = viewModel::toggleIptvFavorite,
                    onNextWallpaper = { viewModel.stepWallpaper(1) },
                    onPrevWallpaper = { viewModel.stepWallpaper(-1) },
                    onOpenAiAssistant = { viewModel.openAiAssistant(autoStartVoice = false) },
                    onOpenSettings = viewModel::openSettings,
                    onOpenSleepSettings = viewModel::openSleepSettings,
                    onOpenAfrSettings = viewModel::openAfrSettings,
                    onApplyAllAfr = viewModel::applyAfrForAllSupportedPlayers,
                    onToggleAfrEnabled = viewModel::toggleAfrEnabled,
                    onToggleAfrMatchFractional = viewModel::toggleAfrMatchFractional,
                    onToggleAfrAllowNonSeamless = viewModel::toggleAfrAllowNonSeamless,
                    onOpenTvDisplaySettings = viewModel::openTvDisplaySettings,
                    onOpenAfrPlayerProfile = viewModel::openAfrPlayerProfile,
                    onOpenUserGuide = viewModel::openUserGuide,
                    onDismissOverlay = {
                        speechStartJob?.cancel()
                        stopDirectSpeech()
                        viewModel.dismissOverlay()
                    },
                    onToggleFavorite = { menu ->
                        viewModel.toggleFavoritePackage(menu.item.packageName, menu.shelf)
                    },
                    onMoveCard = { menu, delta ->
                        viewModel.moveItemOnShelf(menu.shelf, menu.position, delta)
                    },
                    onHideCard = { menu ->
                        viewModel.hideAppFromDesktop(menu.item, menu.shelf)
                    },
                    onUninstallCard = { menu ->
                        viewModel.uninstallApp(menu.item)
                    },
                    onCardVoiceAssistant = { menu ->
                        viewModel.openCardVoiceAssistant(menu.item, menu.shelf, menu.position)
                    },
                    onStartVoice = { handleForegroundVoiceKey() },
                    onSendAiQuery = viewModel::handleUserAiQuery,
                    onClearAiChat = viewModel::clearAiConversation,
                    onSuggestionClick = viewModel::onSuggestionClicked,
                    onMoviePosterClick = viewModel::onMoviePosterClick,
                    onSelectMovieSource = viewModel::openMovieInSource,
                    onBackToPosters = viewModel::backToAiAssistantFromMoviePicker,
                    onOpenQrKeys = viewModel::openQrKeys,
                    onOpenDefaultLauncherSetup = viewModel::openDefaultLauncherSetup,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettingsForLauncher,
                    onOpenRestrictedSettingsHelp = viewModel::openAppDetailsForRestrictedSettings,
                    onRequestSystemHomeRole = ::requestSystemHomeRole,
                    onSetDefaultLauncher = viewModel::setAsDefaultLauncherViaAdb,
                    onToggleHomeOverride = viewModel::toggleHomeOverrideEnabled,
                    onOpenAndroidSettings = viewModel::openAndroidSettings,
                    onOpenWallpaperModes = viewModel::openWallpaperModePicker,
                    onOpenAggregatorCatalog = viewModel::openAggregatorCatalog,
                    onInstallAggregator = viewModel::installAggregator,
                    onApplyLampaPreset = { viewModel.applyLampaPresetFromGithub(autoRestoreInLampa = true, force = true) },
                    onToggleVoiceGender = viewModel::toggleVoiceGender,
                    onReturnToStockTv = viewModel::returnToStockAndroidTv,
                    onTrimCaches = viewModel::trimCachesViaAdb,
                    onCheckSelfUpdate = viewModel::checkAndInstallSelfUpdate,
                    onOpenReportIssue = viewModel::openReportIssueOverlay,
                    onUpdateBugReportDraft = viewModel::updateBugReportDraft,
                    onSubmitUserBugReport = { desc, tag, isFeature ->
                        viewModel.submitUserBugReport(desc, tag, isFeature)
                    },
                    onToggleAutoDiagnostics = viewModel::toggleAutoDiagnostics,
                    onOpenRemoteButtons = viewModel::openRemoteButtonsSetup,
                    onStartCaptureRemoteKey = viewModel::startCapturingRemoteKey,
                    onCancelCaptureRemoteKey = viewModel::cancelCapturingRemoteKey,
                    onCapturedRemoteKey = viewModel::onRemoteKeyCaptured,
                    onSaveRemoteBinding = viewModel::saveRemoteButtonBinding,
                    onRemoveRemoteBinding = viewModel::removeRemoteButtonBinding,
                    onOpenUsbStorage = viewModel::openUsbStorageOverlay,
                    onOpenUsbWithApp = viewModel::openUsbInApp,
                    onOpenAndroidStorageSettings = viewModel::openAndroidStorageSettings,
                    onOpenQuickConnectivity = viewModel::openQuickConnectivity,
                    onOpenDesktopPersonalization = viewModel::openDesktopPersonalization,
                    onSelectTileSize = viewModel::setTileSizeMode,
                    onToggleShelfVisibility = viewModel::toggleShelfVisibility,
                    onUnhideApp = viewModel::unhideAppOnDesktop,
                    onUnhideAllApps = viewModel::unhideAllAppsOnDesktop,
                    onOpenWifiSettings = viewModel::openWifiSettings,
                    onOpenBluetoothSettings = viewModel::openBluetoothSettings,
                    onSelectCity = viewModel::saveWeatherCity,
                    onSelectWallpaperMode = viewModel::setWallpaperMode,
                    onSetSleepTimeout = viewModel::setSleepTimeoutMin,
                    onSetSleepClockDuration = viewModel::setSleepClockDurationMin,
                    onOpenAdvancedSettings = viewModel::openAdvancedSettings,
                    onOpenWhatsNew = { viewModel.openWhatsNew() },
                    onDismissWhatsNew = viewModel::dismissWhatsNew,
                    onOpenWelcomeWizard = viewModel::openWelcomeWizard,
                    onFinishWelcomeWizard = viewModel::finishWelcomeWizard,
                    onQuickInstallLampa = viewModel::quickInstallLampa,
                    onQuickInstallTorrServe = viewModel::quickInstallTorrServe,
                    onQuickInstallSmartTube = viewModel::quickInstallSmartTube,
                    onBootstrapCoreStackAll = viewModel::bootstrapCoreStackAll,
                    onAutoDetectCity = viewModel::autoDetectWeatherCityNow,
                    onAutoDetectCityNoMic = viewModel::autoDetectWeatherCityInWizard,
                    onCycleUiThemeStyle = viewModel::cycleUiThemeStyle,
                    onRunManualSelfTest = viewModel::runManualSelfTest,
                    onOpenFeatureModules = viewModel::openFeatureModules,
                    onToggleFeatureModule = viewModel::toggleFeatureModule,
                    onToggleAutoPurgeUnused = viewModel::toggleAutoPurgeUnused,
                    onPurgeUnusedModulesNow = viewModel::purgeUnusedModulesNow,
                    onInstallOrRemoveFeaturePack = viewModel::installOrRemoveFeaturePack,
                    onVoicePickCity = {
                        viewModel.startCityVoicePick()
                        handleForegroundVoiceKey()
                    },
                    onOpenCableTv = { viewModel.openCableTv() },
                    onOpenCableTvHub = viewModel::openCableTvHub,
                    onLaunchCableTvInput = { inputId -> viewModel.openCableTv(inputId) },
                    onScanCableTvChannels = { inputId -> viewModel.scanCableTvChannels(inputId) }
                )
            }
        }

        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        VoiceButtonService.setMainActivityForeground(
            resumed = true,
            onVoiceTrigger = { handleForegroundVoiceKey() },
            onRemoteAction = { actionId -> viewModel.executeRemoteAction(actionId) }
        )
        viewModel.afrManager.restoreDefaultDisplayMode(window)
        viewModel.onLauncherResumed()
        WifiStartupDiagnosticsProbe.onActivityResumed()
    }

    override fun onPause() {
        WifiStartupDiagnosticsProbe.onActivityPaused()
        VoiceButtonService.setMainActivityForeground(false, null, null)
        VoiceButtonService.setKeyCaptureListener(null)
        viewModel.onLauncherPaused()
        super.onPause()
    }

    private var lastVoiceKeyTriggerElapsedMs: Long = 0L

    private fun handleForegroundVoiceKey() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastVoiceKeyTriggerElapsedMs < 350L) return
        lastVoiceKeyTriggerElapsedMs = now
        viewModel.onUserInteraction()
        val overlay = viewModel.uiState.value.activeOverlay
        if (overlay is ActiveOverlay.AiAssistant ||
            overlay is ActiveOverlay.ReportIssue ||
            overlay is ActiveOverlay.CityPicker ||
            overlay is ActiveOverlay.WelcomeWizard
        ) {
            startSystemVoiceRecognition()
        } else {
            viewModel.openAiAssistant(autoStartVoice = false)
            startSystemVoiceRecognition()
        }
    }

    private fun summarizeAudioInputs(): String {
        val hasPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val recAvail = runCatching { SpeechRecognizer.isRecognitionAvailable(this) }.getOrDefault(false)
        val inputs = runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && am != null) {
                am.getDevices(AudioManager.GET_DEVICES_INPUTS).joinToString(",") { it.type.toString() }
            } else {
                "legacy"
            }
        }.getOrDefault("err")
        return "perm=$hasPerm,rec=$recAvail,inputs=$inputs"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        speechStartJob?.cancel()
        stopDirectSpeech()
        setIntent(intent)
        val isHomeIntent = intent.action == Intent.ACTION_MAIN &&
            (intent.categories?.contains(Intent.CATEGORY_HOME) == true || intent.categories.isNullOrEmpty())
        if (isHomeIntent) {
            viewModel.resetToCleanHomeScreen()
            return
        }
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        val remoteAction = intent.getStringExtra(VoiceButtonService.EXTRA_REMOTE_ACTION)?.trim()
        if (!remoteAction.isNullOrEmpty()) {
            intent.removeExtra(VoiceButtonService.EXTRA_REMOTE_ACTION)
            viewModel.executeRemoteAction(remoteAction)
            return
        }
        val actionStr = intent.action ?: ""
        if (actionStr == Intent.ACTION_MAIN) return

        val hasVoiceExtra = intent.extras?.keySet()?.any { key ->
            key.equals("open_ai", ignoreCase = true) ||
                key.equals("start_voice", ignoreCase = true) ||
                key.equals("open_voice", ignoreCase = true) ||
                key.contains("voice_button", ignoreCase = true)
        } == true

        val shouldOpenVoice = hasVoiceExtra ||
            actionStr.contains("VOICE", ignoreCase = true) ||
            actionStr.contains("ASSIST", ignoreCase = true)

        if (shouldOpenVoice) {
            intent.action = null
            handleForegroundVoiceKey()
        }
    }

    private fun readableOverlayName(overlay: ActiveOverlay): String = when (overlay) {
        is ActiveOverlay.None -> "Home"
        is ActiveOverlay.CardMenu -> "CardMenu"
        is ActiveOverlay.AiAssistant -> "AiAssistant"
        is ActiveOverlay.MovieSourcePicker -> "MovieSourcePicker"
        is ActiveOverlay.MediaItemMenu -> "MediaItemMenu"
        is ActiveOverlay.Settings -> "Settings"
        is ActiveOverlay.AdvancedSettings -> "AdvancedSettings"
        is ActiveOverlay.FeatureModules -> "FeatureModules"
        is ActiveOverlay.WelcomeWizard -> "WelcomeWizard"
        is ActiveOverlay.WhatsNew -> "WhatsNew"
        is ActiveOverlay.DefaultLauncherSetup -> "DefaultLauncherSetup"
        is ActiveOverlay.AfrSettings -> "AfrSettings"
        is ActiveOverlay.RemoteButtons -> "RemoteButtons"
        is ActiveOverlay.UsbStorage -> "UsbStorage"
        is ActiveOverlay.DesktopPersonalization -> "DesktopPersonalization"
        is ActiveOverlay.QuickConnectivity -> "QuickConnectivity"
        is ActiveOverlay.ReportIssue -> "ReportIssue"
        is ActiveOverlay.UserGuide -> "UserGuide"
        is ActiveOverlay.SleepSettings -> "SleepSettings"
        is ActiveOverlay.AggregatorCatalog -> "AggregatorCatalog"
        is ActiveOverlay.CityPicker -> "CityPicker"
        is ActiveOverlay.WallpaperMode -> "WallpaperMode"
        is ActiveOverlay.IptvPlayer -> "IptvPlayer"
        is ActiveOverlay.CableTvHub -> "CableTvHub"
        is ActiveOverlay.QrKeys -> "QrKeys"
    }

    @SuppressLint("GestureBackNavigation")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_POWER ||
            event.keyCode == KeyEvent.KEYCODE_SLEEP ||
            event.keyCode == KeyEvent.KEYCODE_WAKEUP
        ) {
            return super.dispatchKeyEvent(event)
        }
        viewModel.onUserInteraction()
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            event.keyCode !in setOf(
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
            )
        ) {
            val screenName = readableOverlayName(viewModel.uiState.value.activeOverlay)
            DiagnosticsReporter.recordKeyTrace(event.keyCode, screenName, "MainActivity.dispatchKeyEvent")
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_HOME -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    speechStartJob?.cancel()
                    stopDirectSpeech()
                    viewModel.resetToCleanHomeScreen()
                }
                return true
            }
            KeyEvent.KEYCODE_ASSIST,
            KeyEvent.KEYCODE_VOICE_ASSIST,
            KeyEvent.KEYCODE_SEARCH -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    handleForegroundVoiceKey()
                }
                return true
            }
        }
        if (RemoteButtonPolicy.isRemappableKeyCode(event.keyCode)) {
            val binding = RemoteButtonManager.getBinding(this, event.keyCode)
            if (binding != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    viewModel.executeRemoteAction(binding.actionId)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun stopDirectSpeech(updateTimestamp: Boolean = true, alreadyEnded: Boolean = false) {
        speechWatchdogJob?.cancel()
        speechWatchdogJob = null
        bleDeadMicWatchdogJob?.cancel()
        bleDeadMicWatchdogJob = null
        val active = directSpeechRecognizer
        directSpeechRecognizer = null
        if (active != null) {
            if (!alreadyEnded) {
                runCatching { active.cancel() }
            }
            runCatching { active.destroy() }
            if (updateTimestamp) {
                lastSpeechStopElapsedMs = SystemClock.elapsedRealtime()
            }
        }
        isSpeechSessionRunning = false
        VoiceButtonService.setIntentSpeechActive(false)
        VoiceButtonService.setDirectSpeechActive(false)
    }

    private fun armSpeechWatchdog(timeoutMs: Long = 15_000L) {
        speechWatchdogJob?.cancel()
        speechWatchdogJob = lifecycleScope.launch {
            delay(timeoutMs)
            if (isSpeechSessionRunning || directSpeechRecognizer != null) {
                Log.w("NewSmartVoice", "SpeechRecognizer watchdog timeout (${timeoutMs}ms) — resetting recognizer")
                DiagnosticsReporter.recordNonFatal(
                    category = "voice",
                    code = "speech_watchdog_timeout",
                    message = "SpeechRecognizer did not finish within ${timeoutMs}ms"
                )
                stopDirectSpeech()
                viewModel.updateSpeechUi(
                    "⚠️ Микрофон не ответил. Нажмите «ГОЛОС» или кнопку микрофона ещё раз.",
                    listening = false
                )
            }
        }
    }

    private fun startSystemVoiceRecognition(retryAttempt: Int = 0, isZeroAudioRecovery: Boolean = false) {
        speechStartJob?.cancel()
        if (retryAttempt == 0 && !isZeroAudioRecovery) {
            speechRetryCount = 0
            zeroAudioRetryCount = 0
        }
        sessionGotSpeechActivity = false
        sessionRmsCallbackCount = 0

        val wasTtsSpeaking = viewModel.aiManager.isSpeakingNow()
        viewModel.aiManager.stopSpeaking()

        val quirks = DeviceQuirks.resolve(this)
        val baseRecognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }

        // Изолированный квирк для устройств с BLE-пультом ATV v1.0 (Xiaomi TV Stick 4K / HyperOS TV):
        // системный ACTION_RECOGNIZE_SPEECH (VoiceInputActivity) корректно активирует AtvRemote.AudioBridgeX
        // и возвращает распознанный текст напрямую в New Smart, не открывая Google Assistant.
        if (quirks.preferIntentSpeechOnHyperOsTv || quirks.preferIntentSpeechForBleRemote) {
            stopDirectSpeech(updateTimestamp = true)
            if (launchIntentSpeechFallback(baseRecognizerIntent)) {
                return
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (launchIntentSpeechFallback(baseRecognizerIntent)) {
                return
            }
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            Toast.makeText(this, "Разрешите доступ к микрофону и нажмите ГОЛОС ещё раз", Toast.LENGTH_LONG).show()
            return
        }

        val hadActiveRecognizer = directSpeechRecognizer != null || isSpeechSessionRunning
        stopDirectSpeech(updateTimestamp = hadActiveRecognizer)

        // Даём Bluetooth-микрофону пульта, TTS и KatnissRecognitionService освободить аудиоканал.
        // Увеличенная пауза (380 мс) применяется изолированно через DeviceQuirks только для Xiaomi HyperOS (Android 13/14).
        val katnissDelayMs = quirks.katnissReleaseDelayMs
        val now = SystemClock.elapsedRealtime()
        val sinceLastStop = if (lastSpeechStopElapsedMs > 0L) now - lastSpeechStopElapsedMs else Long.MAX_VALUE
        val settleDelayMs = when {
            retryAttempt > 0 -> 460L + retryAttempt * 240L
            hadActiveRecognizer -> katnissDelayMs
            wasTtsSpeaking -> 360L
            sinceLastStop < katnissDelayMs -> (katnissDelayMs - sinceLastStop).coerceAtLeast(80L)
            else -> 0L
        }

        viewModel.updateSpeechUi("⏳ Открываю микрофон (дождитесь сигнала)...", listening = true)

        speechStartJob = lifecycleScope.launch {
            if (settleDelayMs > 0L) {
                delay(settleDelayMs)
            }

            val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, if (quirks.fastDirectSpeechStart) 2400L else 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            }

            if (SpeechRecognizer.isRecognitionAvailable(this@MainActivity)) {
                isSpeechSessionRunning = true
                VoiceButtonService.setDirectSpeechActive(true)
                armSpeechWatchdog(15_000L)
                try {
                    directSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this@MainActivity).apply {
                        setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) {
                                speechRetryCount = 0
                                VoiceButtonService.setDirectSpeechActive(true)
                                armSpeechWatchdog(15_000L)
                                viewModel.updateSpeechUi("🎙 ГОВОРИТЕ! Микрофон слушает", listening = true)
                                // Изолированный квирк для Xiaomi TV Stick 4K (AtvRemote.BleRemoteDevice):
                                // если BLE-микрофон пульта не открылся (ошибка F04 / 0 байт, 0 вызовов onRmsChanged за 1.7с),
                                // один раз тихо переоткрываем SpeechRecognizer, чтобы AudioBridgeX активировал поток.
                                if (quirks.retryZeroAudioBleMicOnce && zeroAudioRetryCount < 1) {
                                    bleDeadMicWatchdogJob?.cancel()
                                    bleDeadMicWatchdogJob = lifecycleScope.launch {
                                        delay(1_700L)
                                        if (isSpeechSessionRunning && !sessionGotSpeechActivity && sessionRmsCallbackCount == 0 && zeroAudioRetryCount < 1) {
                                            Log.w("NewSmartVoice", "BLE remote mic delivered 0 RMS frames in 1.7s — recycling SpeechRecognizer once")
                                            zeroAudioRetryCount += 1
                                            stopDirectSpeech(updateTimestamp = true)
                                            startSystemVoiceRecognition(retryAttempt = 1, isZeroAudioRecovery = true)
                                        }
                                    }
                                }
                            }

                            override fun onBeginningOfSpeech() {
                                sessionGotSpeechActivity = true
                                bleDeadMicWatchdogJob?.cancel()
                                VoiceButtonService.setDirectSpeechActive(true)
                                armSpeechWatchdog(18_000L)
                            }

                            override fun onRmsChanged(rmsdB: Float) {
                                sessionRmsCallbackCount += 1
                                if (sessionRmsCallbackCount >= 3) {
                                    bleDeadMicWatchdogJob?.cancel()
                                }
                            }
                            override fun onBufferReceived(buffer: ByteArray?) {}

                            override fun onEndOfSpeech() {
                                bleDeadMicWatchdogJob?.cancel()
                                armSpeechWatchdog(8_000L)
                                viewModel.updateSpeechUi("⏳ Распознаю речь...", listening = false)
                            }

                            override fun onError(error: Int) {
                                Log.w("NewSmartVoice", "SpeechRecognizer onError=$error retry=$speechRetryCount rms=$sessionRmsCallbackCount")
                                // ВСЕГДА освобождаем SpeechRecognizer, чтобы следующий запрос работал с первого раза!
                                stopDirectSpeech(alreadyEnded = true)
                                val isZeroAudioBleFailure = quirks.retryZeroAudioBleMicOnce &&
                                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                                    !sessionGotSpeechActivity &&
                                    sessionRmsCallbackCount <= 2 &&
                                    zeroAudioRetryCount < 1
                                if (isZeroAudioBleFailure) {
                                    zeroAudioRetryCount += 1
                                    Log.w("NewSmartVoice", "Recovering 0-byte BLE mic error=$error (attempt $zeroAudioRetryCount)")
                                    startSystemVoiceRecognition(retryAttempt = 1, isZeroAudioRecovery = true)
                                    return
                                }
                                val isRetryableBusy = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                                    error == SpeechRecognizer.ERROR_AUDIO ||
                                    error == SpeechRecognizer.ERROR_CLIENT ||
                                    error == 11 /* ERROR_SERVER_DISCONNECTED (API 31+) */
                                if (isRetryableBusy && speechRetryCount < 3) {
                                    speechRetryCount += 1
                                    startSystemVoiceRecognition(retryAttempt = speechRetryCount)
                                    return
                                }
                                // НИКОГДА не открываем системный ACTION_RECOGNIZE_SPEECH (Google Assistant) на повторном
                                // запросе при временной занятости микрофона — используем его только при отсутствии разрешения.
                                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                    if (launchIntentSpeechFallback(recognizerIntent)) {
                                        return
                                    }
                                }
                                if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                                    error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                                ) {
                                    DiagnosticsReporter.recordNonFatal(
                                        category = "voice",
                                        code = "speech_error_$error",
                                        message = "SpeechRecognizer failed after $speechRetryCount retries (error=$error)"
                                    )
                                }
                                val reason = when (error) {
                                    SpeechRecognizer.ERROR_NO_MATCH -> "Не расслышал фразу"
                                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Время ожидания истекло"
                                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Микрофон был занят, попробуйте ещё раз"
                                    SpeechRecognizer.ERROR_AUDIO -> "Микрофон пульта недоступен"
                                    SpeechRecognizer.ERROR_NETWORK,
                                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Нет связи с сервисом распознавания"
                                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Нет разрешения на микрофон"
                                    else -> "Ошибка микрофона ($error)"
                                }
                                SelfTestEngine.recordVoiceAttemptResult(
                                    success = false,
                                    errorCode = error,
                                    rmsCallbacks = sessionRmsCallbackCount,
                                    gotSpeechActivity = sessionGotSpeechActivity
                                )
                                if (viewModel.uiState.value.activeOverlay is ActiveOverlay.WelcomeWizard) {
                                    viewModel.onOnboardingWeatherVoiceFailed(
                                        errorCode = error,
                                        reason = reason,
                                        audioSummary = summarizeAudioInputs()
                                    )
                                } else {
                                    viewModel.updateSpeechUi("⚠️ $reason. Нажмите «ГОЛОС» ещё раз.", listening = false)
                                }
                            }

                            override fun onResults(results: Bundle?) {
                                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()?.trim()
                                // ВСЕГДА закрываем и уничтожаем SpeechRecognizer сразу после получения фразы!
                                stopDirectSpeech(alreadyEnded = true)
                                if (!spoken.isNullOrEmpty()) {
                                    SelfTestEngine.recordVoiceAttemptResult(success = true)
                                    when (viewModel.uiState.value.activeOverlay) {
                                        is ActiveOverlay.ReportIssue -> viewModel.onBugReportVoiceResult(spoken)
                                        is ActiveOverlay.CityPicker -> viewModel.onCityVoiceResult(spoken)
                                        is ActiveOverlay.WelcomeWizard -> viewModel.onOnboardingWeatherVoiceResult(spoken)
                                        else -> viewModel.handleUserAiQuery(spoken)
                                    }
                                } else if (viewModel.uiState.value.activeOverlay is ActiveOverlay.WelcomeWizard) {
                                    viewModel.onOnboardingWeatherVoiceFailed(
                                        errorCode = SpeechRecognizer.ERROR_NO_MATCH,
                                        reason = "Не удалось распознать город",
                                        audioSummary = summarizeAudioInputs()
                                    )
                                } else {
                                    viewModel.updateSpeechUi("⚠️ Не удалось распознать речь.", listening = false)
                                }
                            }

                            override fun onPartialResults(partialResults: Bundle?) {
                                sessionGotSpeechActivity = true
                                bleDeadMicWatchdogJob?.cancel()
                                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull()?.trim()
                                if (!partial.isNullOrEmpty()) {
                                    viewModel.updateSpeechUi("🎙 $partial...", listening = true)
                                }
                            }

                            override fun onEvent(eventType: Int, params: Bundle?) {}
                        })
                        startListening(recognizerIntent)
                    }
                } catch (e: Exception) {
                    Log.e("NewSmartVoice", "startListening failed", e)
                    DiagnosticsReporter.recordNonFatal(
                        category = "voice",
                        code = "speech_start_exception",
                        message = "SpeechRecognizer.startListening threw ${e.javaClass.simpleName}",
                        throwable = e
                    )
                    stopDirectSpeech()
                    if (!launchIntentSpeechFallback(recognizerIntent)) {
                        viewModel.updateSpeechUi("⚠️ Не удалось запустить микрофон. Попробуйте ещё раз.", listening = false)
                    }
                }
                return@launch
            }

            if (!launchIntentSpeechFallback(recognizerIntent)) {
                viewModel.updateSpeechUi("⚠️ Голосовой ввод недоступен", listening = false)
                Toast.makeText(this@MainActivity, "Голосовой ввод недоступен", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        speechStartJob?.cancel()
        stopDirectSpeech()
        viewModel.aiManager.stopSpeaking()
    }

    override fun onDestroy() {
        super.onDestroy()
        VoiceButtonService.setMainActivityForeground(false, null, null)
        VoiceButtonService.setKeyCaptureListener(null)
        speechStartJob?.cancel()
        stopDirectSpeech()
        packageChangeReceiver.unregister(this)
        usbStorageReceiver.unregister(this)
        runCatching { unregisterReceiver(screenWakeReceiver) }
    }
}

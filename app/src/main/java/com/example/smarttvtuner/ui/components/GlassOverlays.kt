package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.RemoteButtonPolicy
import com.example.smarttvtuner.TileSizeMode
import com.example.smarttvtuner.model.ActiveOverlay
import com.example.smarttvtuner.model.AfrPlayerProfile
import com.example.smarttvtuner.model.AggregatorInstallItem
import com.example.smarttvtuner.model.LauncherUiState
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.ShelfType
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.model.WatchHistoryItem
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GlassOverlayHost(
    state: LauncherUiState,
    onDismiss: () -> Unit,
    onToggleFavorite: (ActiveOverlay.CardMenu) -> Unit,
    onMoveCard: (ActiveOverlay.CardMenu, Int) -> Unit,
    onHideCard: (ActiveOverlay.CardMenu) -> Unit,
    onUninstallCard: (ActiveOverlay.CardMenu) -> Unit,
    onCardVoiceAssistant: (ActiveOverlay.CardMenu) -> Unit,
    onStartVoice: () -> Unit,
    onSendAiQuery: (String) -> Unit,
    onClearAiChat: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onMoviePosterClick: (MovieSearchResult) -> Unit,
    onSelectMovieSource: (MovieSearchResult, MovieAggregatorApp) -> Unit,
    onBackToPosters: () -> Unit,
    onMediaResumeInSource: (WatchHistoryItem, Boolean) -> Unit,
    onMediaNextEpisode: (WatchHistoryItem) -> Unit,
    onMediaPrevEpisode: (WatchHistoryItem) -> Unit,
    onMediaOpenOtherApp: (WatchHistoryItem) -> Unit,
    onMediaMarkWatched: (WatchHistoryItem) -> Unit,
    onMediaRemove: (WatchHistoryItem) -> Unit,
    onOpenQrKeys: () -> Unit,
    onOpenDefaultLauncherSetup: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenRestrictedSettingsHelp: () -> Unit,
    onRequestSystemHomeRole: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onToggleHomeOverride: () -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onOpenCityPicker: () -> Unit,
    onOpenWallpaperModes: () -> Unit,
    onOpenSleepSettings: () -> Unit,
    onOpenAfrSettings: () -> Unit,
    onApplyAllAfr: () -> Unit,
    onToggleAfrEnabled: () -> Unit,
    onToggleAfrMatchFractional: () -> Unit,
    onToggleAfrAllowNonSeamless: () -> Unit,
    onOpenTvDisplaySettings: () -> Unit,
    onOpenAfrPlayerProfile: (AfrPlayerProfile) -> Unit,
    onOpenUserGuide: () -> Unit,
    onBackToSettings: () -> Unit,
    onOpenAggregatorCatalog: () -> Unit,
    onInstallAggregator: (AggregatorInstallItem) -> Unit,
    onApplyLampaPreset: () -> Unit,
    onToggleVoiceGender: () -> Unit,
    onReturnToStockTv: () -> Unit,
    onTrimCaches: () -> Unit,
    onCheckSelfUpdate: () -> Unit,
    onOpenReportIssue: () -> Unit,
    onUpdateBugReportDraft: (String) -> Unit,
    onSubmitUserBugReport: (String, String, Boolean) -> Unit,
    onToggleAutoDiagnostics: () -> Unit,
    onOpenRemoteButtons: () -> Unit,
    onStartCaptureRemoteKey: () -> Unit,
    onCancelCaptureRemoteKey: () -> Unit,
    onCapturedRemoteKey: (Int) -> Unit,
    onSaveRemoteBinding: (Int, String, String) -> Unit,
    onRemoveRemoteBinding: (Int) -> Unit,
    onOpenUsbWithApp: (TvAppItem) -> Unit,
    onOpenAndroidStorageSettings: () -> Unit,
    onOpenDesktopPersonalization: () -> Unit,
    onSelectTileSize: (TileSizeMode) -> Unit,
    onToggleShelfVisibility: (ShelfType) -> Unit,
    onUnhideApp: (String) -> Unit,
    onUnhideAllApps: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onSelectCity: (String) -> Unit,
    onSelectWallpaperMode: (String, String) -> Unit,
    onNextWallpaper: () -> Unit,
    onPrevWallpaper: () -> Unit,
    onSetSleepTimeout: (Int) -> Unit,
    onSetSleepClockDuration: (Int) -> Unit,
    onPreviewSleepNow: () -> Unit,
    onOpenAdvancedSettings: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onDismissWhatsNew: () -> Unit = {},
    onOpenWelcomeWizard: () -> Unit = {},
    onFinishWelcomeWizard: () -> Unit = {},
    onQuickInstallLampa: () -> Unit = {},
    onQuickInstallTorrServe: () -> Unit = {},
    onQuickInstallSmartTube: () -> Unit = {},
    onBootstrapCoreStackAll: () -> Unit = {},
    onAutoDetectCity: () -> Unit = {},
    onAutoDetectCityNoMic: () -> Unit = {},
    onCycleUiThemeStyle: () -> Unit = {},
    onRunManualSelfTest: () -> Unit = {},
    onOpenFeatureModules: () -> Unit = {},
    onToggleFeatureModule: (com.example.smarttvtuner.FeatureModuleId) -> Unit = {},
    onToggleAutoPurgeUnused: () -> Unit = {},
    onPurgeUnusedModulesNow: () -> Unit = {},
    onInstallOrRemoveFeaturePack: (com.example.smarttvtuner.RemoteFeaturePack) -> Unit = {},
    onVoicePickCity: () -> Unit = {},
    onLaunchCableTv: (String?) -> Unit = {},
    onScanCableTvChannels: (String?) -> Unit = {}
) {
    val overlay = state.activeOverlay
    if (overlay is ActiveOverlay.None || overlay is ActiveOverlay.IptvPlayer) return

    val isSideDrawer = overlay is ActiveOverlay.Settings ||
        overlay is ActiveOverlay.AdvancedSettings ||
        overlay is ActiveOverlay.FeatureModules ||
        overlay is ActiveOverlay.CityPicker ||
        overlay is ActiveOverlay.WallpaperMode ||
        overlay is ActiveOverlay.SleepSettings ||
        overlay is ActiveOverlay.CardMenu ||
        overlay is ActiveOverlay.QuickConnectivity ||
        overlay is ActiveOverlay.DesktopPersonalization ||
        overlay is ActiveOverlay.AfrSettings ||
        overlay is ActiveOverlay.DefaultLauncherSetup ||
        overlay is ActiveOverlay.RemoteButtons ||
        overlay is ActiveOverlay.UsbStorage ||
        overlay is ActiveOverlay.AggregatorCatalog ||
        overlay is ActiveOverlay.MediaItemMenu ||
        overlay is ActiveOverlay.UserGuide ||
        overlay is ActiveOverlay.ReportIssue ||
        overlay is ActiveOverlay.CableTvHub

    // Защита от «хвостового» KeyUp и автоповторов OK/Enter после долгого нажатия (onLongClick):
    // оверлей принимает подтверждение кликом только после свежего KeyDown (repeatCount == 0) уже внутри окна.
    var sawFreshConfirmDown by remember(overlay) { mutableStateOf(false) }

    // Изолированное Dialog-окно: фокус D-Pad не убегает на полки/верхнюю панель,
    // а BACK сначала корректно закрывает клавиатуру или возвращает к постерам, и только потом закрывает окно.
    Dialog(
        onDismissRequest = {
            when (overlay) {
                is ActiveOverlay.MovieSourcePicker -> onBackToPosters()
                is ActiveOverlay.WhatsNew -> onDismissWhatsNew()
                is ActiveOverlay.WelcomeWizard -> onFinishWelcomeWizard()
                is ActiveOverlay.UserGuide,
                is ActiveOverlay.AdvancedSettings,
                is ActiveOverlay.FeatureModules,
                is ActiveOverlay.AfrSettings,
                is ActiveOverlay.RemoteButtons,
                is ActiveOverlay.DesktopPersonalization,
                is ActiveOverlay.ReportIssue,
                is ActiveOverlay.DefaultLauncherSetup -> onBackToSettings()
                else -> onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        val backdropModifier = if (isSideDrawer) {
            Modifier.background(GlassColors.DrawerScrim)
        } else {
            Modifier.background(GlassColors.OverlayScrim)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropModifier)
                .onPreviewKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    if (state.isCapturingRemoteKey && RemoteButtonPolicy.isRemappableKeyCode(native.keyCode)) {
                        if (keyEvent.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                            onCapturedRemoteKey(native.keyCode)
                        }
                        return@onPreviewKeyEvent true
                    }
                    val isVoiceKey = native.keyCode == AndroidKeyEvent.KEYCODE_ASSIST ||
                        native.keyCode == AndroidKeyEvent.KEYCODE_VOICE_ASSIST ||
                        native.keyCode == AndroidKeyEvent.KEYCODE_SEARCH
                    if (isVoiceKey) {
                        if (keyEvent.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                            if (overlay is ActiveOverlay.CityPicker || overlay is ActiveOverlay.WelcomeWizard) {
                                onVoicePickCity()
                            } else {
                                onStartVoice()
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    val isConfirmKey = native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        native.keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
                        native.keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                    if (isConfirmKey) {
                        when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (native.repeatCount == 0) {
                                    sawFreshConfirmDown = true
                                    false
                                } else {
                                    !sawFreshConfirmDown
                                }
                            }
                            KeyEventType.KeyUp -> {
                                if (!sawFreshConfirmDown) {
                                    true
                                } else {
                                    sawFreshConfirmDown = false
                                    false
                                }
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                },
            contentAlignment = if (isSideDrawer) Alignment.CenterEnd else Alignment.Center
        ) {
            when (overlay) {
            is ActiveOverlay.CardMenu -> CardMenuOverlay(
                menu = overlay,
                onToggleFavorite = { onToggleFavorite(overlay) },
                onMoveLeft = { onMoveCard(overlay, -1) },
                onMoveRight = { onMoveCard(overlay, 1) },
                onHideApp = { onHideCard(overlay) },
                onUninstall = { onUninstallCard(overlay) },
                onVoiceAssistant = { onCardVoiceAssistant(overlay) },
                onDismiss = onDismiss
            )

            is ActiveOverlay.AiAssistant -> AiAssistantOverlay(
                status = state.aiStatus,
                history = state.aiHistory,
                suggestions = state.aiSuggestions,
                movieResults = state.aiMovieResults,
                isListening = state.isListening,
                onStartVoice = onStartVoice,
                onSendQuery = onSendAiQuery,
                onClearChat = onClearAiChat,
                onOpenQrKeys = onOpenQrKeys,
                onSuggestionClick = onSuggestionClick,
                onMoviePosterClick = onMoviePosterClick,
                onSelectMovieSource = onSelectMovieSource,
                onDismiss = onDismiss
            )

            is ActiveOverlay.MovieSourcePicker -> MovieSourcePickerOverlay(
                movie = overlay.movie,
                onSelectSource = { src -> onSelectMovieSource(overlay.movie, src) },
                isInstallingLampa = state.installingAggregatorId == "lampa",
                onQuickInstallLampa = onQuickInstallLampa,
                onBackToPosters = onBackToPosters,
                onDismiss = onDismiss
            )

            is ActiveOverlay.MediaItemMenu -> MediaItemMenuOverlay(
                item = overlay.item,
                fromContinueWatching = overlay.fromContinueWatching,
                onResumeInSource = {
                    onDismiss()
                    onMediaResumeInSource(overlay.item, overlay.fromContinueWatching)
                },
                onNextEpisode = { onMediaNextEpisode(overlay.item) },
                onPrevEpisode = { onMediaPrevEpisode(overlay.item) },
                onOpenInOtherApp = { onMediaOpenOtherApp(overlay.item) },
                onMarkWatched = { onMediaMarkWatched(overlay.item) },
                onRemove = { onMediaRemove(overlay.item) },
                onDismiss = onDismiss
            )

            is ActiveOverlay.Settings -> SettingsOverlay(
                wallpaperModeLabel = state.wallpaperModeLabel,
                sleepTimeoutMin = state.sleepTimeoutMin,
                launcherState = state.defaultLauncherState,
                appVersionName = state.appVersionName,
                selfUpdateStatus = state.selfUpdateStatus,
                personalizationSummary = state.personalization.summaryBadge(),
                connectivityStatus = state.connectivityStatus,
                voiceGender = state.voiceGender,
                uiThemeStyleLabel = state.uiThemeStyle.fullLabel,
                modulesSummary = state.featureModulesOverview.summaryBadge(),
                onCycleUiThemeStyle = onCycleUiThemeStyle,
                onOpenFeatureModules = onOpenFeatureModules,
                onOpenUserGuide = onOpenUserGuide,
                onOpenDefaultLauncherSetup = onOpenDefaultLauncherSetup,
                onOpenDesktopPersonalization = onOpenDesktopPersonalization,
                onOpenWifiSettings = { onDismiss(); onOpenWifiSettings() },
                onOpenBluetoothSettings = { onDismiss(); onOpenBluetoothSettings() },
                onOpenWallpaperModes = onOpenWallpaperModes,
                onOpenSleepSettings = onOpenSleepSettings,
                onOpenAggregatorCatalog = onOpenAggregatorCatalog,
                onToggleVoiceGender = onToggleVoiceGender,
                onCheckSelfUpdate = onCheckSelfUpdate,
                onOpenWhatsNew = onOpenWhatsNew,
                onOpenAdvancedSettings = onOpenAdvancedSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.FeatureModules -> FeatureModulesOverlay(
                overview = state.featureModulesOverview,
                onToggleModule = onToggleFeatureModule,
                onToggleAutoPurge = onToggleAutoPurgeUnused,
                onPurgeUnusedNow = onPurgeUnusedModulesNow,
                onInstallOrRemovePack = onInstallOrRemoveFeaturePack,
                onBack = onBackToSettings
            )

            is ActiveOverlay.AdvancedSettings -> AdvancedSettingsOverlay(
                afrEnabled = state.afrState.enabled,
                afrActiveMode = state.afrState.diagnostics.activeModeLabel,
                launcherState = state.defaultLauncherState,
                autoDiagnosticsEnabled = state.autoDiagnosticsEnabled,
                diagnosticsStatus = state.diagnosticsStatus,
                selfTestSummary = state.selfTestSummary,
                remoteBindingsCount = state.remoteBindings.size,
                voiceGender = state.voiceGender,
                modulesSummary = state.featureModulesOverview.summaryBadge(),
                personalizationSummary = state.personalization.summaryBadge(),
                bluetoothLabel = state.connectivityStatus.bluetoothLabel,
                appVersionName = state.appVersionName,
                onOpenFeatureModules = onOpenFeatureModules,
                onOpenDesktopPersonalization = onOpenDesktopPersonalization,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onOpenWhatsNew = onOpenWhatsNew,
                onOpenAfrSettings = onOpenAfrSettings,
                onOpenRemoteButtons = onOpenRemoteButtons,
                onOpenQrKeys = onOpenQrKeys,
                onOpenDefaultLauncherSetup = onOpenDefaultLauncherSetup,
                onOpenWelcomeWizard = onOpenWelcomeWizard,
                onRunManualSelfTest = onRunManualSelfTest,
                onTrimCaches = { onDismiss(); onTrimCaches() },
                onOpenReportIssue = onOpenReportIssue,
                onOpenAndroidSettings = { onDismiss(); onOpenAndroidSettings() },
                onToggleAutoDiagnostics = onToggleAutoDiagnostics,
                onOpenUserGuide = onOpenUserGuide,
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.WelcomeWizard -> WelcomeWizardOverlay(
                launcherState = state.defaultLauncherState,
                weatherCity = state.weatherCity,
                weatherTemp = state.weatherTemp,
                weatherConditionTag = state.weatherConditionTag,
                isLampaInstalled = state.isLampaInstalled,
                isTorrServeInstalled = state.isTorrServeInstalled,
                isSmartTubeInstalled = state.isSmartTubeInstalled,
                coreStackStatus = state.coreStackStatus,
                isBootstrappingCoreStack = state.isBootstrappingCoreStack,
                coreStackProgressText = state.coreStackProgressText,
                installingAggregatorId = state.installingAggregatorId,
                isCityVoiceListening = state.isCityVoiceListening,
                onboardingVoiceStatus = state.onboardingVoiceStatus,
                onboardingVoicePassed = state.onboardingVoicePassed,
                onboardingVoiceFailed = state.onboardingVoiceFailed,
                onOpenRestrictedSettings = onOpenRestrictedSettingsHelp,
                onOpenAccessibility = onOpenAccessibilitySettings,
                onSetDefaultLauncher = onSetDefaultLauncher,
                onInstallLampa = onQuickInstallLampa,
                onInstallTorrServe = onQuickInstallTorrServe,
                onInstallSmartTube = onQuickInstallSmartTube,
                onBootstrapCoreStackAll = onBootstrapCoreStackAll,
                onVoicePickCity = onVoicePickCity,
                onAutoDetectCityNoMic = onAutoDetectCityNoMic,
                onOpenCityPicker = onOpenCityPicker,
                onFinish = onFinishWelcomeWizard
            )

            is ActiveOverlay.WhatsNew -> {
                val rel = state.whatsNewRelease
                if (rel != null) {
                    WhatsNewOverlay(
                        release = rel,
                        onOpenUserGuide = onOpenUserGuide,
                        onDismiss = onDismissWhatsNew
                    )
                } else {
                    onDismissWhatsNew()
                }
            }

            is ActiveOverlay.DefaultLauncherSetup -> DefaultLauncherSetupOverlay(
                launcherState = state.defaultLauncherState,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenRestrictedSettingsHelp = onOpenRestrictedSettingsHelp,
                onRequestSystemHomeRole = onRequestSystemHomeRole,
                onPinViaAdb = onSetDefaultLauncher,
                onToggleHomeOverride = onToggleHomeOverride,
                onReturnToStockTv = { onDismiss(); onReturnToStockTv() },
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.AfrSettings -> AfrSettingsOverlay(
                afrState = state.afrState,
                onApplyAllAfr = onApplyAllAfr,
                onToggleAfrEnabled = onToggleAfrEnabled,
                onToggleMatchFractional = onToggleAfrMatchFractional,
                onToggleAllowNonSeamless = onToggleAfrAllowNonSeamless,
                onOpenTvDisplaySettings = onOpenTvDisplaySettings,
                onOpenPlayerProfile = onOpenAfrPlayerProfile,
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.RemoteButtons -> RemoteButtonsOverlay(
                bindings = state.remoteBindings,
                isCapturing = state.isCapturingRemoteKey,
                capturedKeyCode = state.capturedRemoteKeyCode,
                isAccessibilityEnabled = state.defaultLauncherState.isAccessibilityServiceEnabled,
                quickApps = (state.favorites + state.mediaApps).distinctBy { it.packageName },
                onStartCapture = onStartCaptureRemoteKey,
                onCancelCapture = onCancelCaptureRemoteKey,
                onSaveBinding = onSaveRemoteBinding,
                onRemoveBinding = onRemoveRemoteBinding,
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.UsbStorage -> UsbStorageOverlay(
                drives = state.usbDrives,
                usbApps = state.usbApps,
                onOpenWithApp = { app ->
                    onDismiss()
                    onOpenUsbWithApp(app)
                },
                onOpenSystemStorage = {
                    onDismiss()
                    onOpenAndroidStorageSettings()
                },
                onDismiss = onDismiss
            )

            is ActiveOverlay.DesktopPersonalization -> DesktopPersonalizationOverlay(
                config = state.personalization,
                hiddenApps = state.hiddenApps,
                connectivity = state.connectivityStatus,
                onSelectTileSize = onSelectTileSize,
                onToggleShelf = onToggleShelfVisibility,
                onUnhideApp = onUnhideApp,
                onUnhideAll = onUnhideAllApps,
                onOpenWifi = { onDismiss(); onOpenWifiSettings() },
                onOpenBluetooth = { onDismiss(); onOpenBluetoothSettings() },
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.QuickConnectivity -> QuickConnectivityOverlay(
                connectivity = state.connectivityStatus,
                personalizationSummary = state.personalization.summaryBadge(),
                onOpenWifi = onOpenWifiSettings,
                onOpenBluetooth = onOpenBluetoothSettings,
                onOpenPersonalization = onOpenDesktopPersonalization,
                onOpenAndroidSettings = onOpenAndroidSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.ReportIssue -> ReportIssueOverlay(
                draftText = state.bugReportDraft,
                isListening = state.isListening,
                isSending = state.isSendingDiagnostics,
                statusText = state.diagnosticsStatus,
                onDraftChange = onUpdateBugReportDraft,
                onStartVoiceDescribe = onStartVoice,
                onSubmitReport = onSubmitUserBugReport,
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.UserGuide -> UserGuideOverlay(
                onBackToSettings = onBackToSettings,
                onDismiss = onDismiss
            )

            is ActiveOverlay.AggregatorCatalog -> AggregatorCatalogOverlay(
                catalog = state.aggregatorCatalog,
                installingId = state.installingAggregatorId,
                coreStackStatus = state.coreStackStatus,
                isBootstrappingCoreStack = state.isBootstrappingCoreStack,
                coreStackProgressText = state.coreStackProgressText,
                onBootstrapCoreStackAll = onBootstrapCoreStackAll,
                onInstallOrOpen = onInstallAggregator,
                onApplyLampaPreset = onApplyLampaPreset,
                onDismiss = onDismiss
            )

            is ActiveOverlay.SleepSettings -> SleepSettingsOverlay(
                sleepTimeoutMin = state.sleepTimeoutMin,
                sleepClockDurationMin = state.sleepClockDurationMin,
                onSelectSleepTimeout = onSetSleepTimeout,
                onSelectClockDuration = onSetSleepClockDuration,
                onPreviewSleepNow = onPreviewSleepNow,
                onDismiss = onDismiss
            )

            is ActiveOverlay.CityPicker -> CityPickerOverlay(
                currentCity = state.weatherCity,
                isVoiceListening = state.isCityVoiceListening,
                onAutoDetectCity = {
                    onAutoDetectCity()
                    onDismiss()
                },
                onVoicePickCity = onVoicePickCity,
                onSelectCity = { city ->
                    onSelectCity(city)
                    onDismiss()
                },
                onDismiss = onDismiss
            )

            is ActiveOverlay.WallpaperMode -> WallpaperModeOverlay(
                currentMode = state.wallpaperMode,
                onPrevWallpaper = onPrevWallpaper,
                onNextWallpaper = onNextWallpaper,
                onSelectMode = { key, label ->
                    onSelectWallpaperMode(key, label)
                    onDismiss()
                },
                onDismiss = onDismiss
            )

            is ActiveOverlay.QrKeys -> QrKeysOverlay(
                serverUrl = overlay.serverUrl,
                onDismiss = onDismiss
            )

            is ActiveOverlay.CableTvHub -> CableTvHubOverlay(
                inputs = state.cableTvInputs,
                onLaunchCableTv = { inputId ->
                    onDismiss()
                    onLaunchCableTv(inputId)
                },
                onScanChannels = { inputId ->
                    onDismiss()
                    onScanCableTvChannels(inputId)
                },
                onDismiss = onDismiss
            )

            ActiveOverlay.None,
            ActiveOverlay.IptvPlayer -> Unit
        }
        }
    }
}

@Composable
internal fun ModernSideDrawer(
    title: String,
    subtitle: String? = null,
    widthDp: Int = 440,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(widthDp.dp)
            .clip(shape)
            .background(GlassColors.DrawerBrush)
            .border(1.dp, GlassColors.TopSpecularBrush, shape)
            .padding(horizontal = 24.dp, vertical = 22.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = GlassColors.TextDim,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        content()
    }
}

@Composable
internal fun GlassPanelContainer(
    title: String,
    subtitle: String? = null,
    headerIconKey: String? = null,
    maxWidthDp: Int = 540,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 380.dp, max = maxWidthDp.dp)
            .clip(shape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.TopSpecularBrush, shape)
            .padding(horizontal = 28.dp, vertical = 24.dp)
    ) {
        if (title.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!headerIconKey.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0x16FFFFFF)),
                        contentAlignment = Alignment.Center
                    ) {
                        MenuVectorIcon(
                            iconKey = headerIconKey,
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            color = GlassColors.TextDim,
                            fontSize = 13.5.sp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GlassListOption(
    text: String,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconKey: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = false
) {
    val shape = RoundedCornerShape(14.dp)
    var isFocused by remember { mutableStateOf(false) }
    val primaryTint = if (isFocused) GlassColors.FocusPillContent else Color.White
    val secondaryTint = if (isFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim
    val iconTint = if (isFocused) GlassColors.FocusPillContent else Color(0xFFCBD5E1)

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) GlassColors.SelectedRowFill else Color.Transparent,
            focusedContainerColor = GlassColors.FocusPillContainer,
            pressedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (subtitle.isNullOrBlank()) 10.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!iconKey.isNullOrBlank()) {
                MenuVectorIcon(
                    iconKey = iconKey,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(13.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    color = primaryTint,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected || isFocused) FontWeight.SemiBold else FontWeight.Medium
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = subtitle,
                        color = secondaryTint,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    color = secondaryTint,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (isSelected && !showChevron) {
                Spacer(modifier = Modifier.width(8.dp))
                MenuVectorIcon(
                    iconKey = "check",
                    tint = if (isFocused) GlassColors.FocusPillContent else GlassColors.SuccessMint,
                    modifier = Modifier.size(18.dp)
                )
            } else if (showChevron) {
                Spacer(modifier = Modifier.width(6.dp))
                MenuVectorIcon(
                    iconKey = "chevron",
                    tint = if (isFocused) GlassColors.FocusPillContent else GlassColors.TextDim,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GlassActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val shape = RoundedCornerShape(50)
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) Color(0x36FFFFFF) else GlassColors.SecondaryPillFill,
            focusedContainerColor = GlassColors.FocusPillContainer,
            pressedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    width = 1.dp,
                    color = if (highlighted) Color(0x44FFFFFF) else GlassColors.BorderSubtle
                ),
                shape = shape
            ),
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
    ) {
        Text(
            text = text,
            color = if (isFocused) GlassColors.FocusPillContent else Color.White,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun CardMenuOverlay(
    menu: ActiveOverlay.CardMenu,
    onToggleFavorite: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onHideApp: () -> Unit,
    onUninstall: () -> Unit,
    onVoiceAssistant: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(menu.item.packageName) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    data class CardAction(val title: String, val iconKey: String, val onClick: () -> Unit)

    val actions = buildList {
        add(
            CardAction(
                if (menu.isFavorite) "Убрать из избранного" else "Добавить в избранное",
                "star"
            ) {
                onDismiss()
                onToggleFavorite()
            }
        )
        if (menu.position > 0) {
            add(CardAction("Переместить влево", "move") {
                onDismiss()
                onMoveLeft()
            })
        }
        if (menu.position < menu.shelfSize - 1) {
            add(CardAction("Переместить вправо", "move") {
                onDismiss()
                onMoveRight()
            })
        }
        add(CardAction("Скрыть с экрана", "hide") {
            onDismiss()
            onHideApp()
        })
        add(CardAction("Удалить приложение", "trash") {
            onDismiss()
            onUninstall()
        })
        add(CardAction("Голосовой помощник", "mic") {
            onVoiceAssistant()
        })
    }

    ModernSideDrawer(
        title = menu.item.label,
        subtitle = "Управление плиткой на главном экране",
        widthDp = 400
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            actions.forEachIndexed { index, act ->
                GlassListOption(
                    text = act.title,
                    iconKey = act.iconKey,
                    onClick = act.onClick,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AiAssistantOverlay(
    status: String,
    history: String,
    suggestions: List<String>,
    movieResults: List<MovieSearchResult>,
    isListening: Boolean,
    onStartVoice: () -> Unit,
    onSendQuery: (String) -> Unit,
    onClearChat: () -> Unit,
    onOpenQrKeys: () -> Unit,
    onSuggestionClick: (String) -> Unit,
    onMoviePosterClick: (MovieSearchResult) -> Unit,
    onSelectMovieSource: (MovieSearchResult, MovieAggregatorApp) -> Unit,
    onDismiss: () -> Unit
) {
    var queryText by remember { mutableStateOf("") }
    var isEditingText by remember { mutableStateOf(false) }
    val micFocusRequester = remember { FocusRequester() }
    val inputFieldFocusRequester = remember { FocusRequester() }
    val sendFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val historyScroll = rememberScrollState()
    val hasPosters = movieResults.isNotEmpty()

    LaunchedEffect(Unit) {
        keyboardController?.hide()
        if (!hasPosters) {
            runCatching { micFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isEditingText) {
        if (isEditingText) {
            delay(40)
            runCatching { inputFieldFocusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    LaunchedEffect(history) {
        historyScroll.animateScrollTo(historyScroll.maxValue)
    }

    GlassPanelContainer(
        title = if (hasPosters) "Поиск фильмов и сериалов" else "ИИ-ассистент New Smart",
        subtitle = status,
        headerIconKey = "sparkles",
        maxWidthDp = if (hasPosters) 860 else 660
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (hasPosters) 54.dp else 155.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(GlassColors.IdleRowFill)
                .border(1.dp, GlassColors.BorderSubtle, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = if (hasPosters) 6.dp else 10.dp)
                .verticalScroll(historyScroll)
        ) {
            Text(
                text = history,
                color = Color.White,
                fontSize = if (hasPosters) 13.sp else 14.5.sp,
                lineHeight = if (hasPosters) 16.sp else 20.sp
            )
        }

        if (hasPosters) {
            Spacer(modifier = Modifier.height(6.dp))
            MoviePosterShowcase(
                movies = movieResults,
                onMovieClick = onMoviePosterClick,
                onSelectSource = onSelectMovieSource
            )
        } else if (suggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(items = suggestions, key = { it }) { title ->
                    GlassActionButton(
                        text = title,
                        onClick = { onSuggestionClick(title) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (hasPosters) 8.dp else 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isEditingText) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassColors.IdleRowFill)
                        .border(1.5.dp, GlassColors.FocusPillContainer, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    if (queryText.isEmpty()) {
                        Text(
                            text = "Введите фразу...",
                            color = GlassColors.TextDim,
                            fontSize = 14.5.sp
                        )
                    }
                    BasicTextField(
                        value = queryText,
                        onValueChange = { queryText = it },
                        singleLine = true,
                        cursorBrush = SolidColor(Color.White),
                        textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (queryText.isNotBlank()) {
                                    val sent = queryText
                                    queryText = ""
                                    isEditingText = false
                                    onSendQuery(sent)
                                } else {
                                    isEditingText = false
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(inputFieldFocusRequester)
                            .onPreviewKeyEvent { keyEvent ->
                                if (keyEvent.type == KeyEventType.KeyDown) {
                                    when (keyEvent.nativeKeyEvent.keyCode) {
                                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                            isEditingText = false
                                            runCatching { micFocusRequester.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            isEditingText = false
                                            runCatching { sendFocusRequester.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                        AndroidKeyEvent.KEYCODE_BACK -> {
                                            isEditingText = false
                                            runCatching { micFocusRequester.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                        AndroidKeyEvent.KEYCODE_ENTER,
                                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                            if (queryText.isNotBlank()) {
                                                val sent = queryText
                                                queryText = ""
                                                isEditingText = false
                                                onSendQuery(sent)
                                                return@onPreviewKeyEvent true
                                            }
                                        }
                                    }
                                }
                                false
                            }
                    )
                }
            } else {
                val inputShape = RoundedCornerShape(14.dp)
                var inputBtnFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = { isEditingText = true },
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { inputBtnFocused = it.isFocused },
                    shape = ClickableSurfaceDefaults.shape(inputShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = GlassColors.IdleRowFill,
                        focusedContainerColor = GlassColors.FocusPillContainer,
                        pressedContainerColor = GlassColors.FocusPillContainer,
                        contentColor = Color.White,
                        focusedContentColor = GlassColors.FocusPillContent
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = inputShape),
                        focusedBorder = Border.None
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
                ) {
                    Text(
                        text = queryText.ifEmpty { "Ввести запрос текстом..." },
                        color = if (inputBtnFocused) {
                            GlassColors.FocusPillContent
                        } else if (queryText.isEmpty()) {
                            GlassColors.TextDim
                        } else {
                            Color.White
                        },
                        fontSize = 14.5.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                    )
                }
            }

            GlassActionButton(
                text = "Спросить",
                onClick = {
                    if (queryText.isNotBlank()) {
                        val sent = queryText
                        queryText = ""
                        isEditingText = false
                        onSendQuery(sent)
                    } else {
                        isEditingText = true
                    }
                },
                modifier = Modifier.focusRequester(sendFocusRequester)
            )
        }

        Spacer(modifier = Modifier.height(if (hasPosters) 8.dp else 14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = if (isListening) "Слушаю..." else "Голос",
                highlighted = true,
                onClick = onStartVoice,
                modifier = Modifier.focusRequester(micFocusRequester)
            )
            GlassActionButton(text = "Новый чат", onClick = onClearChat)
            GlassActionButton(text = "Ключи / QR", onClick = onOpenQrKeys)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@Composable
private fun SettingsOverlay(
    wallpaperModeLabel: String,
    sleepTimeoutMin: Int,
    launcherState: com.example.smarttvtuner.model.DefaultLauncherState,
    appVersionName: String,
    selfUpdateStatus: String?,
    personalizationSummary: String,
    connectivityStatus: com.example.smarttvtuner.ConnectivityStatus,
    voiceGender: String,
    uiThemeStyleLabel: String,
    modulesSummary: String,
    onCycleUiThemeStyle: () -> Unit,
    onOpenFeatureModules: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onOpenDefaultLauncherSetup: () -> Unit,
    onOpenDesktopPersonalization: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenWallpaperModes: () -> Unit,
    onOpenSleepSettings: () -> Unit,
    onOpenAggregatorCatalog: () -> Unit,
    onToggleVoiceGender: () -> Unit,
    onCheckSelfUpdate: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onOpenAdvancedSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    data class DrawerItem(
        val title: String,
        val subtitle: String,
        val iconKey: String,
        val showChevron: Boolean = true,
        val onClick: () -> Unit
    )

    val voiceLabel = if (voiceGender == "male") "Мужской" else "Женский"
    val sleepIdleText = if (sleepTimeoutMin <= 0) "выкл" else "$sleepTimeoutMin мин"
    val osName = launcherState.osDisplayName

    val items = buildList {
        if (!launcherState.isEffectivelyActive) {
            add(DrawerItem("Главный экран", launcherState.shortBadge, "home", true, onOpenDefaultLauncherSetup))
        }
        add(DrawerItem("Кинотеатры и база", "IPTV · Lampa · TorrServe · SmartTube", "cinema", true, onOpenAggregatorCatalog))
        add(DrawerItem("Оформление окон", "$uiThemeStyleLabel (OK — сменить)", "sparkles", false, onCycleUiThemeStyle))
        add(DrawerItem("Обои и темы", wallpaperModeLabel, "wallpaper", true, onOpenWallpaperModes))
        add(DrawerItem("Wi-Fi и сеть", connectivityStatus.networkLabel, "wifi", true, onOpenWifiSettings))
        add(DrawerItem("Режим сна и часы", "Автосон: $sleepIdleText", "sleep", true, onOpenSleepSettings))
        val updateSub = if (!selfUpdateStatus.isNullOrBlank()) selfUpdateStatus else "Версия v$appVersionName"
        add(DrawerItem("Обновления", updateSub, "update", false, onCheckSelfUpdate))
        add(DrawerItem("Режим для продвинутых", "Модули, полки, Bluetooth, AFR, пульт", "sliders", true, onOpenAdvancedSettings))
    }

    ModernSideDrawer(
        title = "Настройки",
        subtitle = launcherState.deviceAutoProfileSubtitle.ifBlank { "Профиль $osName" },
        widthDp = 445
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, _ -> "settings_$idx" }
            ) { index, item ->
                GlassListOption(
                    text = item.title,
                    subtitle = item.subtitle,
                    iconKey = item.iconKey,
                    showChevron = item.showChevron,
                    onClick = item.onClick,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(text = "Голос: $voiceLabel", onClick = onToggleVoiceGender)
            GlassActionButton(text = "Справка", onClick = onOpenUserGuide)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@Composable
private fun AdvancedSettingsOverlay(
    afrEnabled: Boolean,
    afrActiveMode: String,
    launcherState: com.example.smarttvtuner.model.DefaultLauncherState,
    autoDiagnosticsEnabled: Boolean,
    diagnosticsStatus: String?,
    selfTestSummary: String,
    remoteBindingsCount: Int,
    voiceGender: String,
    modulesSummary: String = "",
    personalizationSummary: String = "",
    bluetoothLabel: String = "",
    appVersionName: String = "",
    onOpenFeatureModules: () -> Unit = {},
    onOpenDesktopPersonalization: () -> Unit = {},
    onOpenBluetoothSettings: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    onOpenAfrSettings: () -> Unit,
    onOpenRemoteButtons: () -> Unit,
    onOpenQrKeys: () -> Unit,
    onOpenDefaultLauncherSetup: () -> Unit,
    onOpenWelcomeWizard: () -> Unit,
    onRunManualSelfTest: () -> Unit,
    onTrimCaches: () -> Unit,
    onOpenReportIssue: () -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onToggleAutoDiagnostics: () -> Unit,
    onOpenUserGuide: () -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    data class AdvItem(
        val title: String,
        val subtitle: String,
        val iconKey: String,
        val showChevron: Boolean = true,
        val onClick: () -> Unit
    )

    val voiceLabel = if (voiceGender == "male") "Мужской" else "Женский"
    val afrStatusText = if (afrEnabled) "Авто · ${afrActiveMode.substringAfter("@ ").ifBlank { "вкл" }}" else "Выключен"
    val osName = launcherState.osDisplayName
    val cacheSub = if (launcherState.isLowStorage) {
        "Свободно ${launcherState.freeStorageMb} МБ"
    } else {
        "Освободить временные файлы"
    }
    val remoteSub = if (remoteBindingsCount > 0) {
        "Настроено кнопок: $remoteBindingsCount"
    } else {
        "Netflix, Live TV и цветные кнопки"
    }
    val diagSub = if (!diagnosticsStatus.isNullOrBlank()) {
        diagnosticsStatus
    } else {
        "Идея или отчёт ИИ-агенту"
    }

    val items = buildList {
        add(AdvItem("Модули и память", "$modulesSummary · автоочистка", "memory", true, onOpenFeatureModules))
        add(AdvItem("Рабочий стол и полки", personalizationSummary, "desktop", true, onOpenDesktopPersonalization))
        add(AdvItem("Bluetooth", "Пульты и наушники · $bluetoothLabel", "bluetooth", true, onOpenBluetoothSettings))
        add(AdvItem("Автофреймрейт (AFR)", afrStatusText, "afr", true, onOpenAfrSettings))
        add(AdvItem("Кнопки пульта", remoteSub, "remote", true, onOpenRemoteButtons))
        add(AdvItem("Подключить телефон", "QR-код · Голос: $voiceLabel", "phone", true, onOpenQrKeys))
        if (launcherState.isEffectivelyActive) {
            add(AdvItem("Главный экран", launcherState.shortBadge, "home", true, onOpenDefaultLauncherSetup))
        }
        add(AdvItem("Мастер запуска", "Повторить первичную настройку", "sparkles", true, onOpenWelcomeWizard))
        add(AdvItem("Что нового", "Подсказки для v$appVersionName", "sparkles", true, onOpenWhatsNew))
        add(
            AdvItem(
                "Самопроверка ТВ",
                selfTestSummary.ifBlank { "Нажмите OK для диагностики 6 систем" },
                "check",
                false,
                onRunManualSelfTest
            )
        )
        add(AdvItem("Очистить кэш", cacheSub, "trash", false, onTrimCaches))
        add(AdvItem("Идея или сбой", diagSub, "bug", true, onOpenReportIssue))
        add(AdvItem("Настройки $osName", "Системное меню ТВ", "sliders", true, onOpenAndroidSettings))
    }

    ModernSideDrawer(
        title = "Для продвинутых",
        subtitle = "Модули, полки, AFR, пульт, QR и диагностика",
        widthDp = 445
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, _ -> "adv_settings_$idx" }
            ) { index, item ->
                GlassListOption(
                    text = item.title,
                    subtitle = item.subtitle,
                    iconKey = item.iconKey,
                    showChevron = item.showChevron,
                    onClick = item.onClick,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(text = "Назад", onClick = onBackToSettings)
            GlassActionButton(
                text = if (autoDiagnosticsEnabled) "Логи: вкл" else "Логи: выкл",
                onClick = onToggleAutoDiagnostics
            )
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UserGuideOverlay(
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstSectionFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstSectionFocus.requestFocus() }
    }

    val sections = remember {
        listOf(
            Triple(
                "home",
                "Главный экран и полки",
                "Нажимайте ▼ с полки «Избранное», чтобы открыть «Рекомендации Lampa», «История», «Продолжить просмотр», «Медиа» и «Все приложения». В рекомендациях Lampa нажмите OK на первой плитке жанра, чтобы переключить подборку; OK на фильме открывает Lampa, долгое OK — выбор кинотеатра."
            ),
            Triple(
                "mic",
                "Голосовой ИИ-агент и постеры",
                "Нажмите микрофон на пульте (или иконку «ИИ-агент» вверху) и скажите, например: «Найди Дюна» или «Посоветуй комедию». Появится витрина HD-постеров — выберите фильм и кинотеатр."
            ),
            Triple(
                "update",
                "История и продолжение просмотра",
                "Все открытые фильмы и сериалы сохраняются на полке «История», а незавершённые — в «Продолжить просмотр». Удерживайте OK на постере, чтобы вручную переключить серию или выбрать другое приложение."
            ),
            Triple(
                "cinema",
                "Встроенное IPTV (автосписки ТВ)",
                "Откройте иконку «ТВ» вверху или скажите «Включи ТВ». В эфире: ◀ / ▶ — сменить жанр, ▲ / ▼ (CH+ / CH-) — переключить канал, OK — список каналов, MENU — настройки и избранное, BACK — выйти."
            ),
            Triple(
                "afr",
                "Автофреймрейт (AFR) во всех плеерах",
                "Откройте Настройки → Расширенные → «Автофреймрейт (AFR)» и нажмите «Настроить AFR везде». Встроенный IPTV-плеер сам подстраивает герцовку, а Vimu, SmartTube, Nova, Kodi и VLC получают права на нативный AFR."
            ),
            Triple(
                "wallpaper",
                "Обои, погода и режим сна",
                "Иконка «Обои» вверху (или CH+ / CH- на главном экране) меняет HD-обои, долгое OK открывает коллекции. Нажатие OK на погоде открывает почасовой прогноз; иконка луны запускает ночные часы."
            ),
            Triple(
                "phone",
                "Настройка с телефона по QR-коду",
                "Откройте Расширенные → «Подключить телефон» и наведите камеру смартфона: удобно ввести ключи ИИ, вставить свой M3U-плейлист и управлять приставкой как пультом."
            )
        )
    }

    ModernSideDrawer(
        title = "Справка New Smart",
        subtitle = "Листайте разделы ▲ / ▼ · BACK — возврат",
        widthDp = 540
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = sections,
                key = { idx, _ -> "guide_$idx" }
            ) { index, (iconKey, heading, body) ->
                val cardShape = RoundedCornerShape(16.dp)
                var isFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {},
                    shape = ClickableSurfaceDefaults.shape(cardShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = GlassColors.IdleRowFill,
                        focusedContainerColor = GlassColors.FocusPillContainer,
                        pressedContainerColor = GlassColors.FocusPillContainer,
                        contentColor = Color.White,
                        focusedContentColor = GlassColors.FocusPillContent
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border.None,
                        focusedBorder = Border.None
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .then(if (index == 0) Modifier.focusRequester(firstSectionFocus) else Modifier)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isFocused) Color(0x140D1117) else Color(0x14FFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            MenuVectorIcon(
                                iconKey = iconKey,
                                tint = if (isFocused) GlassColors.FocusPillContent else Color(0xFFE2E8F0),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = heading,
                                color = if (isFocused) GlassColors.FocusPillContent else Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = body,
                                color = if (isFocused) GlassColors.FocusPillSubtitle else Color(0xFFCBD5E1),
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassActionButton(text = "В настройки", onClick = onBackToSettings)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Закрыть", highlighted = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun SleepSettingsOverlay(
    sleepTimeoutMin: Int,
    sleepClockDurationMin: Int,
    onSelectSleepTimeout: (Int) -> Unit,
    onSelectClockDuration: (Int) -> Unit,
    onPreviewSleepNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    // Минимум 10 минут для автоперехода в режим сна
    val idleOptions = listOf(10, 15, 20, 30, 45, 60, 0)
    val clockDurationOptions = listOf(1, 3, 5, 10, 15, 30, 0)

    ModernSideDrawer(
        title = "Режим сна",
        subtitle = "Пауза до перехода в сон и показ ночных часов",
        widthDp = 440
    ) {
        Text(
            text = "Автопереход в сон",
            color = GlassColors.TextDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
        ) {
            itemsIndexed(items = idleOptions, key = { _, m -> "idle_$m" }) { idx, mins ->
                val label = if (mins == 0) "Выкл" else "$mins мин"
                GlassActionButton(
                    text = label,
                    highlighted = sleepTimeoutMin == mins,
                    onClick = { onSelectSleepTimeout(mins) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "Показ часов перед выключением",
            color = GlassColors.TextDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
        ) {
            items(items = clockDurationOptions, key = { "clock_$it" }) { mins ->
                val label = if (mins == 0) "Не выкл" else "$mins мин"
                GlassActionButton(
                    text = label,
                    highlighted = sleepClockDurationMin == mins,
                    onClick = { onSelectClockDuration(mins) }
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = "Проверить часы",
                highlighted = true,
                onClick = onPreviewSleepNow
            )
            GlassActionButton(text = "Готово", onClick = onDismiss)
        }
    }
}

@Composable
private fun CityPickerOverlay(
    currentCity: String,
    isVoiceListening: Boolean = false,
    onAutoDetectCity: () -> Unit = {},
    onVoicePickCity: () -> Unit = {},
    onSelectCity: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf("Запорожье", "Киев", "Одесса", "Днепр", "Львов", "Харьков")
    var customCity by remember { mutableStateOf("") }
    var isInputFocused by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    ModernSideDrawer(
        title = "Город погоды",
        subtitle = "Сейчас выбран: $currentCity",
        widthDp = 440
    ) {
        GlassListOption(
            text = if (isVoiceListening) "Слушаю... Назовите город" else "Назвать голосом",
            subtitle = "Нажмите OK или кнопку микрофона",
            iconKey = "mic",
            onClick = onVoicePickCity,
            modifier = Modifier.focusRequester(firstFocus)
        )
        Spacer(modifier = Modifier.height(4.dp))
        GlassListOption(
            text = "Определить автоматически",
            subtitle = "По текущему подключению",
            iconKey = "location",
            onClick = onAutoDetectCity
        )

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Быстрый выбор",
            color = GlassColors.TextDim,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            itemsIndexed(items = presets, key = { _, c -> c }) { _, city ->
                GlassListOption(
                    text = city,
                    isSelected = city.equals(currentCity, ignoreCase = true),
                    onClick = { onSelectCity(city) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlassColors.IdleRowFill)
                    .border(
                        width = if (isInputFocused) 1.5.dp else 1.dp,
                        color = if (isInputFocused) GlassColors.FocusPillContainer else GlassColors.BorderSubtle,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                if (customCity.isEmpty()) {
                    Text(
                        text = "Другой город...",
                        color = GlassColors.TextDim,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = customCity,
                    onValueChange = { customCity = it },
                    singleLine = true,
                    cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { if (customCity.isNotBlank()) onSelectCity(customCity) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isInputFocused = it.isFocused }
                )
            }
            GlassActionButton(
                text = "Ок",
                highlighted = true,
                onClick = { if (customCity.isNotBlank()) onSelectCity(customCity) }
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@Composable
private fun WallpaperModeOverlay(
    currentMode: String,
    onPrevWallpaper: () -> Unit,
    onNextWallpaper: () -> Unit,
    onSelectMode: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val modes = listOf(
        Triple("minimal4k", "Коллекция 4K (GitHub)", "Живая лента · пейзажи и арт"),
        Triple("bing", "Фото дня Bing (4K UHD)", "3840×2160 · 16 фото дня"),
        Triple("glass", "Атмосфера и Стекло", "4K · Unsplash / Pexels"),
        Triple("landscapes", "Природа и пейзажи", "4K · Unsplash / Pexels"),
        Triple("space", "Космос и неон", "4K · Unsplash / Pexels"),
        Triple("weather", "Погода и сезон", "Автоподбор по погоде"),
        Triple("dark", "Тёмный фон", "Минимализм без фото"),
        Triple("custom", "Свой URL", "Настраивается через QR")
    )
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    ModernSideDrawer(
        title = "Обои 4K",
        subtitle = "Переключение и выбор коллекции",
        widthDp = 435
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassActionButton(
                text = "Предыдущие",
                onClick = onPrevWallpaper,
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = "Следующие",
                highlighted = true,
                onClick = onNextWallpaper,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(firstFocus)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(items = modes, key = { it.first }) { (key, title, sub) ->
                GlassListOption(
                    text = title,
                    subtitle = sub,
                    iconKey = "wallpaper",
                    isSelected = key == currentMode,
                    onClick = { onSelectMode(key, title) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@Composable
private fun QrKeysOverlay(
    serverUrl: String,
    onDismiss: () -> Unit
) {
    val qrBitmap = remember(serverUrl) { generateQrImageBitmap(serverUrl, sizePx = 400) }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { closeFocus.requestFocus() }
    }

    GlassPanelContainer(
        title = "Настройка с телефона",
        subtitle = "Отсканируйте камерой или откройте адрес в браузере",
        headerIconKey = "phone",
        maxWidthDp = 480
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "$serverUrl\n\nНа веб-странице удобно задать город погоды, ключи ИИ, свой M3U-плейлист и управлять ТВ как пультом.",
                color = GlassColors.TextMuted,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
            if (qrBitmap != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(10.dp)
                ) {
                    Image(
                        bitmap = qrBitmap,
                        contentDescription = "QR код настроек",
                        modifier = Modifier.size(190.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            GlassActionButton(
                text = "Готово",
                highlighted = true,
                onClick = onDismiss,
                modifier = Modifier.focusRequester(closeFocus)
            )
        }
    }
}

/**
 * Современный ночной экран режима сна:
 * - Тёплый лунно-шампань градиент, комфортный для глаз в темноте
 * - Современный тонкий геометрический шрифт (ExtraLight, tabular numerals)
 * - Мягкий сдвиг раз в минуту против выгорания OLED/TV матрицы
 * - Плавное затухание в чистый чёрный перед отключением экрана
 */
@Composable
fun SleepModeOverlay(
    weatherTemp: String,
    weatherCity: String,
    isScreenBlackedOut: Boolean,
    onWakeUp: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val context = androidx.compose.ui.platform.LocalContext.current
    var timeText by remember { mutableStateOf(formatSleepTime()) }
    var dateText by remember { mutableStateOf(formatSleepDate()) }
    var driftStep by remember { mutableIntStateOf(0) }
    var activeHoliday by remember {
        mutableStateOf(com.example.smarttvtuner.HolidayWallpaperPolicy.activeHolidayGreeting())
    }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { focusRequester.requestFocus() }
        while (true) {
            val now = System.currentTimeMillis()
            timeText = formatSleepTime()
            dateText = formatSleepDate()
            activeHoliday = com.example.smarttvtuner.HolidayWallpaperPolicy.activeHolidayGreeting(now)
            driftStep = (driftStep + 1) % 4
            val msUntilNextMinute = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(msUntilNextMinute)
        }
    }

    val driftX by animateDpAsState(
        targetValue = when (driftStep) {
            0 -> (-12).dp
            1 -> 12.dp
            2 -> 8.dp
            else -> (-8).dp
        },
        animationSpec = tween(durationMillis = 1500),
        label = "sleep_drift_x"
    )
    val driftY by animateDpAsState(
        targetValue = when (driftStep) {
            0 -> (-8).dp
            1 -> (-6).dp
            2 -> 10.dp
            else -> 6.dp
        },
        animationSpec = tween(durationMillis = 1500),
        label = "sleep_drift_y"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (isScreenBlackedOut) 0f else 1f,
        animationSpec = tween(durationMillis = 1000),
        label = "sleep_fade_alpha"
    )

    val nightClockBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFE7DFCF), // мягкий тёплый лунный свет
                Color(0xFFAAB8CC)  // спокойный сумеречный оттенок
            )
        )
    }

    val holidayDrawableRes = when (activeHoliday) {
        com.example.smarttvtuner.HolidayGreetingKind.NEW_YEAR_2027 -> com.example.smarttvtuner.R.drawable.new_year_2027_wallpaper
        com.example.smarttvtuner.HolidayGreetingKind.CHRISTMAS_2027 -> com.example.smarttvtuner.R.drawable.christmas_2027_wallpaper
        com.example.smarttvtuner.HolidayGreetingKind.NONE -> null
    }
    val isHolidayActive = holidayDrawableRes != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    onWakeUp()
                    true
                } else {
                    false
                }
            },
        contentAlignment = if (isHolidayActive) Alignment.BottomCenter else Alignment.Center
    ) {
        if (holidayDrawableRes != null && !isScreenBlackedOut) {
            val holidayBgReq = remember(context, holidayDrawableRes) {
                coil.request.ImageRequest.Builder(context)
                    .data(holidayDrawableRes)
                    .size(coil.size.Size(1920, 1080))
                    .allowRgb565(true)
                    .crossfade(false)
                    .allowHardware(true)
                    .build()
            }
            coil.compose.AsyncImage(
                model = holidayBgReq,
                contentDescription = if (activeHoliday == com.example.smarttvtuner.HolidayGreetingKind.CHRISTMAS_2027) {
                    "С Рождеством Христовым!"
                } else {
                    "С Новым 2027 Годом!"
                },
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(contentAlpha)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.62f to Color.Transparent,
                            1.0f to Color(0xCC020612)
                        )
                    )
            )
        }
        Column(
            modifier = Modifier
                .padding(bottom = if (isHolidayActive) 34.dp else 0.dp)
                .offset(x = driftX, y = driftY)
                .alpha(contentAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeText,
                style = TextStyle(
                    brush = nightClockBrush,
                    fontSize = if (isHolidayActive) 68.sp else 120.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.ExtraLight,
                    letterSpacing = 6.sp,
                    fontFeatureSettings = "tnum",
                    shadow = Shadow(
                        color = Color(0x45D9C7A3),
                        offset = Offset.Zero,
                        blurRadius = 22f
                    )
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = dateText,
                style = TextStyle(
                    color = Color(0xFF8392A7),
                    fontSize = 20.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 1.6.sp
                )
            )
            if (weatherTemp.isNotBlank() && weatherTemp != "--°C") {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "$weatherTemp  ·  $weatherCity",
                    style = TextStyle(
                        color = Color(0xFF5D6B7E),
                        fontSize = 16.sp,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = 1.sp
                    )
                )
            }
        }
    }
}

private fun formatSleepTime(): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}

private fun formatSleepDate(): String {
    val ruLocale = Locale.forLanguageTag("ru-RU")
    val raw = SimpleDateFormat("EEEE, d MMMM", ruLocale).format(Date())
    return raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(ruLocale) else it.toString() }
}

@Composable
private fun FeatureModulesOverlay(
    overview: com.example.smarttvtuner.FeatureModulesOverview,
    onToggleModule: (com.example.smarttvtuner.FeatureModuleId) -> Unit,
    onToggleAutoPurge: () -> Unit,
    onPurgeUnusedNow: () -> Unit,
    onInstallOrRemovePack: (com.example.smarttvtuner.RemoteFeaturePack) -> Unit,
    onBack: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { firstFocus.requestFocus() }
    }

    ModernSideDrawer(
        title = "Модули и память",
        subtitle = "${overview.summaryBadge()} · автоудаление > 14 дн",
        widthDp = 470
    ) {
        if (!overview.statusMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlassColors.SelectedRowFill)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = overview.statusMessage,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            item(key = "fm_autopurge") {
                GlassListOption(
                    text = "Автоудаление неиспользуемого",
                    subtitle = "Очищать кэш и модули без запусков 14 дней",
                    iconKey = "memory",
                    trailingText = if (overview.autoPurgeEnabled) "Вкл" else "Выкл",
                    isSelected = overview.autoPurgeEnabled,
                    onClick = onToggleAutoPurge,
                    modifier = Modifier.focusRequester(firstFocus)
                )
            }
            item(key = "fm_purge_now") {
                GlassListOption(
                    text = "Очистить неиспользуемые кэши",
                    subtitle = "Занято сейчас: ${com.example.smarttvtuner.FeatureModuleManager.formatBytesShort(overview.totalCacheBytes)}",
                    iconKey = "update",
                    trailingText = "Очистить",
                    onClick = onPurgeUnusedNow
                )
            }
            item(key = "fm_header_builtin") {
                Text(
                    text = "Встроенные модули (ленивая загрузка)",
                    color = GlassColors.TextDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp)
                )
            }
            itemsIndexed(
                items = overview.modules,
                key = { _, m -> "fm_mod_${m.id.key}" }
            ) { _, mod ->
                val sizeTag = if (mod.cacheBytes > 0L) {
                    " · ${com.example.smarttvtuner.FeatureModuleManager.formatBytesShort(mod.cacheBytes)}"
                } else ""
                GlassListOption(
                    text = mod.id.title,
                    subtitle = "${mod.id.subtitle}$sizeTag",
                    iconKey = mod.id.iconKey,
                    trailingText = if (mod.enabled) "Вкл" else "Выкл",
                    isSelected = mod.enabled,
                    onClick = { onToggleModule(mod.id) }
                )
            }
            item(key = "fm_header_packs") {
                Text(
                    text = if (overview.isLoadingPacks) {
                        "Догружаемые расширения (GitHub — загрузка...)"
                    } else {
                        "Догружаемые расширения (GitHub)"
                    },
                    color = GlassColors.TextDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp)
                )
            }
            itemsIndexed(
                items = overview.packs,
                key = { _, p -> "fm_pack_${p.id}" }
            ) { _, pack ->
                val isBusy = overview.busyPackId == pack.id
                val trailing = when {
                    isBusy -> "..."
                    pack.isInstalled -> "Удалить"
                    else -> "+ ${pack.sizeKb} КБ"
                }
                GlassListOption(
                    text = pack.title,
                    subtitle = pack.description,
                    iconKey = if (pack.isInstalled) "check" else "download",
                    trailingText = trailing,
                    isSelected = pack.isInstalled,
                    onClick = { onInstallOrRemovePack(pack) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        GlassActionButton(
            text = "Назад",
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        )
    }
}


@Composable
private fun CableTvHubOverlay(
    inputs: List<com.example.smarttvtuner.CableTvInputOption>,
    onLaunchCableTv: (String?) -> Unit,
    onScanChannels: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    val primaryTuner = remember(inputs) { inputs.firstOrNull { it.isTuner } }

    ModernSideDrawer(
        title = "Кабельное цифровое ТВ",
        subtitle = "Встроенный ТВ-тюнер телевизора (DVB-C / DVB-T2) и внешние входы"
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "cable_watch_now") {
                GlassListOption(
                    text = "Смотреть кабельное ТВ",
                    subtitle = primaryTuner?.let { "${it.title} · ${it.subtitle}" }
                        ?: "Открыть встроенный цифровой ТВ-тюнер",
                    iconKey = "cable",
                    isSelected = true,
                    showChevron = true,
                    onClick = { onLaunchCableTv(primaryTuner?.id) },
                    modifier = Modifier.focusRequester(firstFocus)
                )
            }
            item(key = "cable_scan_channels") {
                GlassListOption(
                    text = "Поиск цифровых каналов (DVB-C / T2)",
                    subtitle = "Запустить системное сканирование кабельных и эфирных каналов",
                    iconKey = "sliders",
                    showChevron = true,
                    onClick = { onScanChannels(primaryTuner?.id) }
                )
            }
            if (inputs.isNotEmpty()) {
                item(key = "cable_inputs_header") {
                    Text(
                        text = "ВХОДЫ ТЕЛЕВИЗОРА (${inputs.size})",
                        color = GlassColors.TextDim,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                    )
                }
                items(
                    count = inputs.size,
                    key = { idx -> "cable_in_${inputs[idx].id}" }
                ) { idx ->
                    val input = inputs[idx]
                    GlassListOption(
                        text = input.title,
                        subtitle = input.subtitle,
                        iconKey = if (input.isTuner) "cable" else "desktop",
                        trailingText = if (input.isTuner) "Тюнер" else "Вход",
                        onClick = { onLaunchCableTv(input.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        GlassActionButton(
            text = "Закрыть",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

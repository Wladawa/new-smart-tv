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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
    onQuickInstallSmartTube: () -> Unit = {},
    onAutoDetectCity: () -> Unit = {},
    onVoicePickCity: () -> Unit = {}
) {
    val overlay = state.activeOverlay
    if (overlay is ActiveOverlay.None || overlay is ActiveOverlay.IptvPlayer) return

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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(GlassColors.OverlayScrim)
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
                            onStartVoice()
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
            contentAlignment = Alignment.Center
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

            is ActiveOverlay.AdvancedSettings -> AdvancedSettingsOverlay(
                afrEnabled = state.afrState.enabled,
                afrActiveMode = state.afrState.diagnostics.activeModeLabel,
                launcherState = state.defaultLauncherState,
                autoDiagnosticsEnabled = state.autoDiagnosticsEnabled,
                diagnosticsStatus = state.diagnosticsStatus,
                remoteBindingsCount = state.remoteBindings.size,
                voiceGender = state.voiceGender,
                onOpenAfrSettings = onOpenAfrSettings,
                onOpenRemoteButtons = onOpenRemoteButtons,
                onOpenQrKeys = onOpenQrKeys,
                onOpenDefaultLauncherSetup = onOpenDefaultLauncherSetup,
                onOpenWelcomeWizard = onOpenWelcomeWizard,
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
                isLampaInstalled = state.isLampaInstalled,
                isSmartTubeInstalled = state.isSmartTubeInstalled,
                installingAggregatorId = state.installingAggregatorId,
                onOpenRestrictedSettings = onOpenRestrictedSettingsHelp,
                onOpenAccessibility = onOpenAccessibilitySettings,
                onSetDefaultLauncher = onSetDefaultLauncher,
                onInstallLampa = onQuickInstallLampa,
                onInstallSmartTube = onQuickInstallSmartTube,
                onTestVoice = {
                    onFinishWelcomeWizard()
                    onStartVoice()
                },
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

            ActiveOverlay.None,
            ActiveOverlay.IptvPlayer -> Unit
        }
        }
    }
}

@Composable
internal fun GlassPanelContainer(
    title: String,
    subtitle: String? = null,
    maxWidthDp: Int = 540,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 380.dp, max = maxWidthDp.dp)
            .clip(shape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, shape)
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = GlassColors.AccentBlue,
                fontSize = 14.sp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GlassListOption(
    text: String,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0x363B82F6) else Color(0x1EFFFFFF),
            focusedContainerColor = Color(0x883B82F6),
            pressedContainerColor = Color(0xAA3B82F6),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x28FFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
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
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) Color(0x662563EB) else GlassColors.ButtonNormal,
            focusedContainerColor = GlassColors.ButtonFocused,
            pressedContainerColor = GlassColors.ButtonFocused,
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    width = if (highlighted) 1.5.dp else 1.dp,
                    color = if (highlighted) GlassColors.AccentBlue else GlassColors.BorderSubtle
                ),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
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

    val actions = buildList<Pair<String, () -> Unit>> {
        add((if (menu.isFavorite) "Удалить из избранного" else "Добавить в избранное") to {
            onDismiss()
            onToggleFavorite()
        })
        if (menu.position > 0) {
            add("Переместить влево ◀" to {
                onDismiss()
                onMoveLeft()
            })
        }
        if (menu.position < menu.shelfSize - 1) {
            add("Переместить вправо ▶" to {
                onDismiss()
                onMoveRight()
            })
        }
        add("🙈 Скрыть с рабочего стола" to {
            onDismiss()
            onHideApp()
        })
        add("Удалить приложение" to {
            onDismiss()
            onUninstall()
        })
        add("Голосовой помощник" to {
            onVoiceAssistant()
        })
    }

    GlassPanelContainer(title = menu.item.label, maxWidthDp = 460) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEachIndexed { index, (label, action) ->
                GlassListOption(
                    text = label,
                    onClick = action,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
            }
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
        title = if (hasPosters) "Поиск фильмов и сериалов" else "ИИ-собеседник и агент New Smart",
        subtitle = status,
        maxWidthDp = if (hasPosters) 860 else 640
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (hasPosters) 54.dp else 155.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x360F172A))
                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = if (hasPosters) 6.dp else 9.dp)
                .verticalScroll(historyScroll)
        ) {
            Text(
                text = history,
                color = Color.White,
                fontSize = if (hasPosters) 13.sp else 15.sp,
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
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(items = suggestions, key = { it }) { title ->
                    GlassActionButton(
                        text = "🎬 $title",
                        onClick = { onSuggestionClick(title) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(if (hasPosters) 6.dp else 10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isEditingText) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x520F172A))
                        .border(2.dp, GlassColors.BorderFocused, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (queryText.isEmpty()) {
                        Text(
                            text = "Введите фразу...",
                            color = GlassColors.TextSecondary,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = queryText,
                        onValueChange = { queryText = it },
                        singleLine = true,
                        cursorBrush = SolidColor(GlassColors.AccentCyan),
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
                val inputShape = RoundedCornerShape(10.dp)
                Surface(
                    onClick = { isEditingText = true },
                    modifier = Modifier.weight(1f),
                    shape = ClickableSurfaceDefaults.shape(inputShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0x3D0F172A),
                        focusedContainerColor = Color(0x5A1E3A8A),
                        pressedContainerColor = Color(0x661E3A8A),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = inputShape),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = inputShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f)
                ) {
                    Text(
                        text = queryText.ifEmpty { "Ввести запрос текстом..." },
                        color = if (queryText.isEmpty()) GlassColors.TextSecondary else Color.White,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            GlassActionButton(
                text = "СПРОСИТЬ",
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

        Spacer(modifier = Modifier.height(if (hasPosters) 6.dp else 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = if (isListening) "🎙 СЛУШАЮ..." else "ГОЛОС",
                highlighted = true,
                onClick = onStartVoice,
                modifier = Modifier.focusRequester(micFocusRequester)
            )
            GlassActionButton(text = "НОВЫЙ ЧАТ", onClick = onClearChat)
            GlassActionButton(text = "КЛЮЧИ / QR", onClick = onOpenQrKeys)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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

    val voiceLabel = if (voiceGender == "male") "Мужской" else "Женский"
    val sleepIdleText = if (sleepTimeoutMin <= 0) "выкл" else "$sleepTimeoutMin мин"
    val osName = launcherState.osDisplayName
    val homeItem = "🏠 Главный экран · ${launcherState.shortBadge}" to onOpenDefaultLauncherSetup

    val items = buildList {
        if (!launcherState.isEffectivelyActive) {
            add(homeItem)
        }
        add("🎬 Установить кинотеатры (Lampa, SmartTube...)" to onOpenAggregatorCatalog)
        add("🎨 Рабочий стол и полки · $personalizationSummary" to onOpenDesktopPersonalization)
        add("🖼️ Обои и темы · $wallpaperModeLabel" to onOpenWallpaperModes)
        add("📶 Wi-Fi и сеть · ${connectivityStatus.networkLabel}" to onOpenWifiSettings)
        add("🔵 Bluetooth (пульты, наушники) · ${connectivityStatus.bluetoothLabel}" to onOpenBluetoothSettings)
        add("🌙 Режим сна и часы · $sleepIdleText" to onOpenSleepSettings)
        val updateLabel = if (!selfUpdateStatus.isNullOrBlank()) {
            "🔄 $selfUpdateStatus"
        } else {
            "🔄 Проверить обновление · v$appVersionName"
        }
        add(updateLabel to onCheckSelfUpdate)
        add("✨ Что нового в v$appVersionName (подсказки)" to onOpenWhatsNew)
        add("🔧 Расширенные настройки (AFR, пульт, телефон QR, сбой)" to onOpenAdvancedSettings)
    }

    GlassPanelContainer(
        title = "Настройки New Smart",
        subtitle = launcherState.deviceAutoProfileSubtitle.ifBlank { "Всё уже настроено под $osName" },
        maxWidthDp = 640
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 312.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, _ -> "settings_$idx" }
            ) { index, (label, action) ->
                GlassListOption(
                    text = label,
                    onClick = action,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(text = "🗣️ ГОЛОС: ${voiceLabel.uppercase()}", onClick = onToggleVoiceGender)
            GlassActionButton(text = "📖 СПРАВКА", onClick = onOpenUserGuide)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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
    remoteBindingsCount: Int,
    voiceGender: String,
    onOpenAfrSettings: () -> Unit,
    onOpenRemoteButtons: () -> Unit,
    onOpenQrKeys: () -> Unit,
    onOpenDefaultLauncherSetup: () -> Unit,
    onOpenWelcomeWizard: () -> Unit,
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

    val voiceLabel = if (voiceGender == "male") "Мужской" else "Женский"
    val afrStatusText = if (afrEnabled) "Авто · ${afrActiveMode.substringAfter("@ ").ifBlank { "ВКЛ" }}" else "Выкл"
    val osName = launcherState.osDisplayName
    val cacheLabel = if (launcherState.isLowStorage) {
        "🧹 Освободить память (свободно ${launcherState.freeStorageMb} МБ)"
    } else {
        "🧹 Очистить кэш"
    }
    val remoteLabel = if (remoteBindingsCount > 0) {
        "🎮 Кнопки пульта · настроено $remoteBindingsCount"
    } else {
        "🎮 Кнопки пульта (Netflix, Live TV, цветные)"
    }
    val diagLabel = if (!diagnosticsStatus.isNullOrBlank()) {
        "💡 Предложить идею / 🐞 Сбой · $diagnosticsStatus"
    } else {
        "💡 Предложить идею / 🐞 Сообщить о сбое (ИИ-агент)"
    }

    val items = buildList {
        add("🎞️ Автофреймрейт (AFR) · $afrStatusText" to onOpenAfrSettings)
        add(remoteLabel to onOpenRemoteButtons)
        add("📱 Подключить телефон (QR) · Голос: $voiceLabel" to onOpenQrKeys)
        if (launcherState.isEffectivelyActive) {
            add("🏠 Главный экран · ${launcherState.shortBadge}" to onOpenDefaultLauncherSetup)
        }
        add("👋 Повторить мастер первого запуска" to onOpenWelcomeWizard)
        add(cacheLabel to onTrimCaches)
        add(diagLabel to onOpenReportIssue)
        add("⚙️ Системные настройки $osName" to onOpenAndroidSettings)
    }

    GlassPanelContainer(
        title = "Расширенные настройки",
        subtitle = "Тонкая настройка плееров, пульта, подключения с телефона и диагностики",
        maxWidthDp = 640
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 312.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = items,
                key = { idx, _ -> "adv_settings_$idx" }
            ) { index, (label, action) ->
                GlassListOption(
                    text = label,
                    onClick = action,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(text = "◄ НАЗАД", onClick = onBackToSettings)
            GlassActionButton(
                text = if (autoDiagnosticsEnabled) "📡 АВТОЛОГИ: ВКЛ" else "📡 АВТОЛОГИ: ВЫКЛ",
                onClick = onToggleAutoDiagnostics
            )
            GlassActionButton(text = "📖 СПРАВКА", onClick = onOpenUserGuide)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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
            "🏠 Главный экран и полки" to
                "Нажимайте ▼ с полки «ИЗБРАННОЕ», чтобы открыть «РЕКОМЕНДАЦИИ LAMPA», «ИСТОРИЯ», «ПРОДОЛЖИТЬ ПРОСМОТР», «МЕДИА И КИНОТЕАТРЫ» и «ВСЕ ПРИЛОЖЕНИЯ». В рекомендациях LAMPA нажимайте ◀ на первом постере для мгновенной смены жанра (В тренде, Фантастика, Боевики, Комедии, Триллеры, Сериалы и др.), OK — открыть сразу в LAMPA, долгое OK — выбрать другой плеер.",
            "🎬 Голосовой поиск кино и постеры" to
                "Нажмите иконку ✨ ИИ вверху (или микрофон на пульте) и скажите, например: «Найди Дюна» или «Посоветуй комедию». Появится витрина HD-постеров — выберите фильм и кино-агрегатор (LAMPA, NUM, CloudStream, Netflix, SmartTube).",
            "▶ История и Продолжить просмотр" to
                "Все открытые фильмы и сериалы попадают на полку «ИСТОРИЯ» с бейджем источника, а незавершённые — в «ПРОДОЛЖИТЬ ПРОСМОТР». Нажатие OK сразу продолжает в том же приложении; для сериалов после завершения серии автоматически готовится следующая (удерживайте OK на постере для ручного переключения серии).",
            "📺 Встроенное IPTV (автосписки ТВ)" to
                "Откройте иконку ТВ вверху, плитку «SmartTV IPTV» или скажите «Включи ТВ» / «Включи канал 1+1». Каналы подтягиваются и обновляются автоматически. В эфире: OK или ◀ — список каналов, ▲ / ▼ (CH+ / CH-) — переключить канал, ▶ — добавить в ★ Избранные, BACK — закрыть гид / выйти.",
            "🎞️ Автофреймрейт (AFR) во всех плеерах" to
                "Откройте Настройки → «Автофреймрейт (AFR)» (или скажите голосом «Настройки АФР») и нажмите «⚡ Настроить AFR везде». Встроенный IPTV-плеер автоматически подстраивает герцовку и возвращает частоту при выходе, а Vimu, SmartTube, Nova, Kodi и VLC получают все необходимые права для нативного AFR.",
            "🖼️ Обои, погода и режим сна" to
                "Кнопка 🖼️ вверху (или CH+ / CH- на главном экране) мгновенно меняет HD-обои, долгое нажатие OK на ней открывает выбор тем. Кнопка 🌙 включает ночные часы; время автосна (от 10 мин) и отключения экрана задаётся в «Режим сна и часы».",
            "📱 Настройка с телефона по QR-коду" to
                "Откройте «Настройка с телефона (QR)» и наведите камеру смартфона: на веб-странице удобно ввести API-ключи ИИ, вставить свой M3U-плейлист для IPTV и управлять приставкой как пультом."
        )
    }

    GlassPanelContainer(
        title = "📖 Инструкция по эксплуатации New Smart",
        subtitle = "Листайте разделы стрелками ▲ / ▼ на пульте · BACK — возврат в настройки",
        maxWidthDp = 760
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = sections,
                key = { idx, _ -> "guide_$idx" }
            ) { index, (heading, body) ->
                val cardShape = RoundedCornerShape(12.dp)
                Surface(
                    onClick = {},
                    shape = ClickableSurfaceDefaults.shape(cardShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0x26FFFFFF),
                        focusedContainerColor = Color(0x4D1E3A8A),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color(0x2AFFFFFF)), shape = cardShape),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = cardShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstSectionFocus) else Modifier)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(
                            text = heading,
                            color = Color(0xFF7DD3FC),
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = body,
                            color = Color(0xFFF1F5F9),
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassActionButton(text = "◄ В НАСТРОЙКИ", onClick = onBackToSettings)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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

    GlassPanelContainer(
        title = "Режим сна и ночные часы",
        subtitle = "Настройте паузу до перехода в сон и длительность показа часов перед выключением экрана",
        maxWidthDp = 660
    ) {
        Text(
            text = "Переход в режим сна (не менее 10 мин):",
            color = GlassColors.TextSecondary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Показ часов перед выключением экрана:",
            color = GlassColors.TextSecondary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(8.dp))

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

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = "🌙 ПРОВЕРИТЬ ЧАСЫ СЕЙЧАС",
                highlighted = true,
                onClick = onPreviewSleepNow
            )
            GlassActionButton(text = "ГОТОВО", onClick = onDismiss)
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

    GlassPanelContainer(
        title = "Город погоды",
        subtitle = "Сейчас выбран: $currentCity",
        maxWidthDp = 560
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassActionButton(
                text = "📍 ОПРЕДЕЛИТЬ АВТО",
                highlighted = true,
                onClick = onAutoDetectCity,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(firstFocus)
            )
            GlassActionButton(
                text = if (isVoiceListening) "🎙️ СЛУШАЮ ГОРОД..." else "🎙️ НАЗВАТЬ ГОЛОСОМ",
                onClick = onVoicePickCity,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(items = presets, key = { _, c -> c }) { _, city ->
                GlassListOption(
                    text = city,
                    isSelected = city.equals(currentCity, ignoreCase = true),
                    onClick = { onSelectCity(city) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x3D0F172A))
                    .border(
                        width = if (isInputFocused) 2.dp else 1.dp,
                        color = if (isInputFocused) GlassColors.BorderFocused else GlassColors.BorderSubtle,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (customCity.isEmpty()) {
                    Text(
                        text = "Другой город (например: Kyiv)",
                        color = GlassColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = customCity,
                    onValueChange = { customCity = it },
                    singleLine = true,
                    cursorBrush = SolidColor(GlassColors.AccentCyan),
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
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
                text = "СОХРАНИТЬ",
                onClick = { if (customCity.isNotBlank()) onSelectCity(customCity) }
            )
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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
        "glass" to "Атмосфера и Стекло (HD · Unsplash / Pexels)",
        "bing" to "Фото дня Bing (живая лента HD · 16 фото)",
        "landscapes" to "Природа и пейзажи (HD · Unsplash / Pexels)",
        "space" to "Космос и неон (HD · Unsplash / Pexels)",
        "weather" to "Погода и сезон (автоподбор по погоде)",
        "dark" to "Тёмный фон (без фото)",
        "custom" to "Свой URL (из настроек / QR)"
    )
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    GlassPanelContainer(
        title = "Обои HD — выбор коллекции",
        maxWidthDp = 620
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassActionButton(
                text = "◀ ПРЕДЫДУЩАЯ",
                onClick = onPrevWallpaper,
                modifier = Modifier.weight(1f)
            )
            GlassActionButton(
                text = "СЛЕДУЮЩАЯ ▶",
                highlighted = true,
                onClick = onNextWallpaper,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(firstFocus)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 265.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            items(items = modes, key = { it.first }) { (key, label) ->
                val prefix = if (key == currentMode) "✓ " else ""
                GlassListOption(
                    text = "$prefix$label",
                    isSelected = key == currentMode,
                    onClick = { onSelectMode(key, label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            GlassActionButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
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

    GlassPanelContainer(title = "📱 Настройка с телефона", maxWidthDp = 480) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Отсканируй телефоном или открой в браузере:\n$serverUrl\n\nТам можно задать город погоды, ключи ИИ и ссылки на обои.",
                color = GlassColors.TextSecondary,
                fontSize = 14.5.sp,
                textAlign = TextAlign.Center
            )
            if (qrBitmap != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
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
                text = "ГОТОВО",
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
    var timeText by remember { mutableStateOf(formatSleepTime()) }
    var dateText by remember { mutableStateOf(formatSleepDate()) }
    var driftStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { focusRequester.requestFocus() }
        while (true) {
            val now = System.currentTimeMillis()
            timeText = formatSleepTime()
            dateText = formatSleepDate()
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
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .offset(x = driftX, y = driftY)
                .alpha(contentAlpha),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeText,
                style = TextStyle(
                    brush = nightClockBrush,
                    fontSize = 120.sp,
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

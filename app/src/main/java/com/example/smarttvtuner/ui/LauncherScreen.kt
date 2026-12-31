package com.example.smarttvtuner.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.smarttvtuner.DailyWeatherEntry
import com.example.smarttvtuner.HourlyWeatherEntry
import com.example.smarttvtuner.TileSizeMode
import com.example.smarttvtuner.model.ActiveOverlay
import com.example.smarttvtuner.model.AfrPlayerProfile
import com.example.smarttvtuner.model.AggregatorInstallItem
import com.example.smarttvtuner.model.IptvChannel
import com.example.smarttvtuner.model.LauncherUiState
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.ShelfType
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.model.WatchHistoryItem
import com.example.smarttvtuner.ui.components.GlassOverlayHost
import com.example.smarttvtuner.ui.components.IptvPlayerOverlay
import com.example.smarttvtuner.ui.components.LauncherTopBar
import com.example.smarttvtuner.ui.components.MenuVectorIcon
import com.example.smarttvtuner.ui.components.ShelvesDrawer
import com.example.smarttvtuner.ui.components.SleepModeOverlay
import com.example.smarttvtuner.ui.components.WeatherVectorIcon
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@Composable
fun LauncherScreen(
    state: LauncherUiState,
    onUserInteraction: () -> Unit,
    onConsumeFocusEvent: () -> Unit,
    onExpandDrawerChange: (Boolean) -> Unit,
    onSleepModeChange: (Boolean) -> Unit,
    onAppClick: (TvAppItem) -> Unit,
    onAppLongClick: (TvAppItem, ShelfType, Int) -> Unit,
    onCycleLampaGenreLeft: () -> Unit,
    onLampaRecClick: (MovieSearchResult) -> Unit,
    onLampaRecLongClick: (MovieSearchResult) -> Unit,
    onHistoryItemClick: (WatchHistoryItem) -> Unit,
    onHistoryItemLongClick: (WatchHistoryItem) -> Unit,
    onContinueItemClick: (WatchHistoryItem) -> Unit,
    onContinueItemLongClick: (WatchHistoryItem) -> Unit,
    onMediaNextEpisode: (WatchHistoryItem) -> Unit,
    onMediaPrevEpisode: (WatchHistoryItem) -> Unit,
    onMediaOpenOtherApp: (WatchHistoryItem) -> Unit,
    onMediaMarkWatched: (WatchHistoryItem) -> Unit,
    onMediaRemove: (WatchHistoryItem) -> Unit,
    onToggleHourlyWeather: () -> Unit,
    onCloseHourlyWeather: () -> Unit,
    onRefreshHourlyWeather: () -> Unit,
    onOpenWeatherCity: () -> Unit,
    onOpenIptv: () -> Unit,
    onSelectIptvCategory: (String) -> Unit,
    onStepIptvCategory: (Int, Boolean) -> Unit = { _, _ -> },
    onRefreshIptvCategory: () -> Unit,
    onSelectIptvChannel: (IptvChannel) -> Unit,
    onStepIptvChannel: (Int) -> Unit,
    onToggleIptvFavorite: (IptvChannel) -> Unit,
    onNextWallpaper: () -> Unit,
    onPrevWallpaper: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSleepSettings: () -> Unit,
    onOpenAfrSettings: () -> Unit,
    onApplyAllAfr: () -> Unit,
    onToggleAfrEnabled: () -> Unit,
    onToggleAfrMatchFractional: () -> Unit,
    onToggleAfrAllowNonSeamless: () -> Unit,
    onOpenTvDisplaySettings: () -> Unit,
    onOpenAfrPlayerProfile: (AfrPlayerProfile) -> Unit,
    onOpenUserGuide: () -> Unit,
    onDismissOverlay: () -> Unit,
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
    onOpenQrKeys: () -> Unit,
    onOpenDefaultLauncherSetup: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenRestrictedSettingsHelp: () -> Unit,
    onRequestSystemHomeRole: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onToggleHomeOverride: () -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onOpenWallpaperModes: () -> Unit,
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
    onOpenUsbStorage: () -> Unit,
    onOpenUsbWithApp: (TvAppItem) -> Unit,
    onOpenAndroidStorageSettings: () -> Unit,
    onOpenQuickConnectivity: () -> Unit,
    onOpenDesktopPersonalization: () -> Unit,
    onSelectTileSize: (TileSizeMode) -> Unit,
    onToggleShelfVisibility: (ShelfType) -> Unit,
    onUnhideApp: (String) -> Unit,
    onUnhideAllApps: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onSelectCity: (String) -> Unit,
    onSelectWallpaperMode: (String, String) -> Unit,
    onSetSleepTimeout: (Int) -> Unit,
    onSetSleepClockDuration: (Int) -> Unit,
    onOpenAdvancedSettings: () -> Unit,
    onOpenWhatsNew: () -> Unit,
    onDismissWhatsNew: () -> Unit,
    onOpenWelcomeWizard: () -> Unit,
    onFinishWelcomeWizard: () -> Unit,
    onQuickInstallLampa: () -> Unit,
    onQuickInstallTorrServe: () -> Unit = {},
    onQuickInstallSmartTube: () -> Unit,
    onBootstrapCoreStackAll: () -> Unit = {},
    onAutoDetectCity: () -> Unit,
    onAutoDetectCityNoMic: () -> Unit = {},
    onCycleUiThemeStyle: () -> Unit = {},
    onRunManualSelfTest: () -> Unit = {},
    onOpenFeatureModules: () -> Unit = {},
    onToggleFeatureModule: (com.example.smarttvtuner.FeatureModuleId) -> Unit = {},
    onToggleAutoPurgeUnused: () -> Unit = {},
    onPurgeUnusedModulesNow: () -> Unit = {},
    onInstallOrRemoveFeaturePack: (com.example.smarttvtuner.RemoteFeaturePack) -> Unit = {},
    onVoicePickCity: () -> Unit,
    onOpenCableTv: () -> Unit = {},
    onOpenCableTvHub: () -> Unit = {},
    onLaunchCableTvInput: (String?) -> Unit = {},
    onScanCableTvChannels: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val topBarFocusRequester = remember { FocusRequester() }
    val hourlyWeatherFocusRequester = remember { FocusRequester() }
    val favoritesFocusRequester = remember { FocusRequester() }
    var remoteHintText by remember {
        mutableStateOf("OK — открыть  ·  Долгое OK — меню карточки  ·  ▲ — ТВ, погода и поиск")
    }

    LaunchedEffect(state.isHourlyWeatherExpanded) {
        if (state.isHourlyWeatherExpanded) {
            delay(60)
            runCatching { hourlyWeatherFocusRequester.requestFocus() }
        }
    }

    val fallbackGradient = remember(state.wallpaperMode, state.weatherConditionTag) {
        val colors = when (state.wallpaperMode) {
            "landscapes", "bing" -> listOf(Color(0xFF0F2942), Color(0xFF1B4332), GlassColors.DeepBackground)
            "space" -> listOf(Color(0xFF1A1038), Color(0xFF0B1C38), GlassColors.DeepBackground)
            "glass" -> listOf(Color(0xFF141E30), Color(0xFF1E293B), GlassColors.DeepBackground)
            "dark" -> listOf(GlassColors.DeepBackground, Color(0xFF090D16))
            else -> when (state.weatherConditionTag.lowercase()) {
                "snow" -> listOf(Color(0xFF1E3A5F), Color(0xFF3B5998), GlassColors.DeepBackground)
                "rain" -> listOf(Color(0xFF18222F), Color(0xFF2C3E50), Color(0xFF090D16))
                "fog" -> listOf(Color(0xFF28303D), Color(0xFF434C5E), GlassColors.DeepBackground)
                "clouds" -> listOf(Color(0xFF1B2838), Color(0xFF2D3E50), GlassColors.DeepBackground)
                else -> listOf(Color(0xFF102A43), Color(0xFF1E4E79), GlassColors.DeepBackground)
            }
        }
        Brush.linearGradient(colors)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(fallbackGradient)
            .onPreviewKeyEvent { keyEvent ->
                onUserInteraction()
                if (keyEvent.type == KeyEventType.KeyDown && !state.isSleepMode) {
                    val code = keyEvent.nativeKeyEvent.keyCode
                    if (state.activeOverlay is ActiveOverlay.None) {
                        when (code) {
                            AndroidKeyEvent.KEYCODE_BACK -> when {
                                state.isHourlyWeatherExpanded -> {
                                    onCloseHourlyWeather()
                                    runCatching { topBarFocusRequester.requestFocus() }
                                    return@onPreviewKeyEvent true
                                }
                                state.isDrawerExpanded -> {
                                    onExpandDrawerChange(false)
                                    return@onPreviewKeyEvent true
                                }
                            }
                            AndroidKeyEvent.KEYCODE_CHANNEL_UP,
                            AndroidKeyEvent.KEYCODE_PAGE_UP -> {
                                onNextWallpaper()
                                return@onPreviewKeyEvent true
                            }
                            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN,
                            AndroidKeyEvent.KEYCODE_PAGE_DOWN -> {
                                onPrevWallpaper()
                                return@onPreviewKeyEvent true
                            }
                        }
                    }
                }
                false
            }
    ) {
        val deviceTuning = remember(context) {
            com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning
        }
        var activeHoliday by remember {
            mutableStateOf(com.example.smarttvtuner.HolidayWallpaperPolicy.activeHolidayGreeting())
        }
        LaunchedEffect(Unit) {
            while (true) {
                val now = System.currentTimeMillis()
                activeHoliday = com.example.smarttvtuner.HolidayWallpaperPolicy.activeHolidayGreeting(now)
                val msUntilNextMinute = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
                delay(msUntilNextMinute)
            }
        }
        val isFullScreenOverlay = state.isSleepMode || state.activeOverlay is ActiveOverlay.IptvPlayer

        // 1. Фоновые HD-обои через Coil с адаптивным даунсэмплингом под железо устройства (960p / 720p / 1080p, RGB_565).
        // В праздничные окна (Новый год 2027 / Рождество 2027) автоматически показывается праздничная открытка.
        // При открытом полноэкранном IPTV-плеере или режиме сна фон и полки не рисуются (0% GPU overdraw).
        if (!isFullScreenOverlay) {
            val holidayDrawableRes = when (activeHoliday) {
                com.example.smarttvtuner.HolidayGreetingKind.NEW_YEAR_2027 -> com.example.smarttvtuner.R.drawable.new_year_2027_wallpaper
                com.example.smarttvtuner.HolidayGreetingKind.CHRISTMAS_2027 -> com.example.smarttvtuner.R.drawable.christmas_2027_wallpaper
                com.example.smarttvtuner.HolidayGreetingKind.NONE -> null
            }
            if (holidayDrawableRes != null) {
                val holidayRequest = remember(holidayDrawableRes, deviceTuning) {
                    ImageRequest.Builder(context)
                        .data(holidayDrawableRes)
                        .size(Size(deviceTuning.wallpaperWidth, deviceTuning.wallpaperHeight))
                        .allowRgb565(true)
                        .crossfade(false)
                        .allowHardware(true)
                        .build()
                }
                AsyncImage(
                    model = holidayRequest,
                    contentDescription = if (activeHoliday == com.example.smarttvtuner.HolidayGreetingKind.CHRISTMAS_2027) {
                        "С Рождеством Христовым!"
                    } else {
                        "С Новым 2027 Годом!"
                    },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (state.wallpaperMode != "dark" && !state.wallpaperUrl.isNullOrBlank()) {
                val imageRequest = remember(state.wallpaperUrl, deviceTuning) {
                    ImageRequest.Builder(context)
                        .data(state.wallpaperUrl)
                        .size(Size(deviceTuning.wallpaperWidth, deviceTuning.wallpaperHeight))
                        .allowRgb565(true)
                        .apply {
                            if (deviceTuning.wallpaperCrossfadeMs > 0) {
                                crossfade(deviceTuning.wallpaperCrossfadeMs)
                            } else {
                                crossfade(false)
                            }
                        }
                        .allowHardware(true)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = if (state.wallpaperMode == "weather") 0.88f else 0.95f,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Градиентная вуаль для высокой контрастности 10-Foot UI
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(GlassColors.WallpaperScrimBrush)
            )

            // 2. Основной слой лаунчера с учётом Safe Zones (Overscan >= 24dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, top = 20.dp, end = 28.dp, bottom = 32.dp)
            ) {
                LauncherTopBar(
                    weatherTemp = state.weatherTemp,
                    weatherCity = state.weatherCity,
                    weatherConditionTag = state.weatherConditionTag,
                    isHourlyWeatherExpanded = state.isHourlyWeatherExpanded,
                    usbDrivesCount = state.usbDrives.size,
                    isNetworkOnline = state.connectivityStatus.isOnline,
                    isCableTvAvailable = state.isCableTvAvailable,
                    topBarEntryFocusRequester = topBarFocusRequester,
                    downFocusRequester = if (state.isHourlyWeatherExpanded) hourlyWeatherFocusRequester else favoritesFocusRequester,
                    onWeatherClick = onToggleHourlyWeather,
                    onWeatherLongClick = onOpenWeatherCity,
                    onUsbClick = onOpenUsbStorage,
                    onIptvClick = onOpenIptv,
                    onCableTvClick = onOpenCableTv,
                    onCableTvLongClick = onOpenCableTvHub,
                    onNextWallpaper = onNextWallpaper,
                    onOpenWallpaperModes = onOpenWallpaperModes,
                    onAiClick = onOpenAiAssistant,
                    onConnectivityClick = onOpenQuickConnectivity,
                    onSettingsClick = onOpenSettings,
                    onSleepClick = { onSleepModeChange(true) },
                    onHintChange = { remoteHintText = it }
                )

                AnimatedVisibility(
                    visible = state.isHourlyWeatherExpanded && !state.isSleepMode,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    WeatherForecastDropdownPanel(
                        city = state.weatherCity,
                        currentTemp = state.weatherTemp,
                        hourly = state.weatherHourly,
                        daily = state.weatherDaily,
                        isLoading = state.isHourlyWeatherLoading,
                        errorMessage = state.hourlyWeatherError,
                        firstFocusRequester = hourlyWeatherFocusRequester,
                        downFocusRequester = favoritesFocusRequester,
                        onOpenCityPicker = onOpenWeatherCity,
                        onRefresh = onRefreshHourlyWeather,
                        onClose = {
                            onCloseHourlyWeather()
                            runCatching { topBarFocusRequester.requestFocus() }
                        },
                        onHintChange = { remoteHintText = it }
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                ShelvesDrawer(
                    favorites = state.favorites,
                    lampaGenres = state.lampaGenres,
                    lampaSelectedGenreId = state.lampaSelectedGenreId,
                    lampaRecommendations = state.lampaRecommendations,
                    lampaRecsLoading = state.lampaRecsLoading,
                    watchHistory = state.watchHistory,
                    continueWatching = state.continueWatching,
                    mediaApps = state.mediaApps,
                    allApps = state.allApps,
                    personalization = state.personalization,
                    isExpanded = state.isDrawerExpanded,
                    focusTargetEvent = state.focusTargetEvent,
                    favoritesFocusRequester = favoritesFocusRequester,
                    topBarFocusRequester = topBarFocusRequester,
                    onConsumeFocusEvent = onConsumeFocusEvent,
                    onExpandChange = onExpandDrawerChange,
                    onAppClick = onAppClick,
                    onAppLongClick = onAppLongClick,
                    onCycleLampaGenreLeft = onCycleLampaGenreLeft,
                    onLampaRecClick = onLampaRecClick,
                    onLampaRecLongClick = onLampaRecLongClick,
                    onHistoryItemClick = onHistoryItemClick,
                    onHistoryItemLongClick = onHistoryItemLongClick,
                    onContinueItemClick = onContinueItemClick,
                    onContinueItemLongClick = onContinueItemLongClick,
                    onOpenMovieSearch = onOpenAiAssistant,
                    onHintChange = { remoteHintText = it }
                )
            }
        }

        // Ненавязчивая 1-строчная подсказка кнопок пульта у нижнего края
        if (!state.isSleepMode && state.activeOverlay is ActiveOverlay.None) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 32.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x52090D16))
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Text(
                    text = remoteHintText,
                    color = Color(0xBAE2E8F0),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Стеклянный бейдж-индикатор при переключении обоев
        AnimatedVisibility(
            visible = !state.wallpaperBannerToast.isNullOrBlank() && !state.isSleepMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 78.dp)
        ) {
            val pillShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(Color(0xB80F172A))
                    .border(1.dp, GlassColors.BorderSubtle, pillShape)
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = state.wallpaperBannerToast.orEmpty(),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3. Стеклянные Compose-оверлеи
        GlassOverlayHost(
            state = state,
            onDismiss = onDismissOverlay,
            onToggleFavorite = onToggleFavorite,
            onMoveCard = onMoveCard,
            onHideCard = onHideCard,
            onUninstallCard = onUninstallCard,
            onCardVoiceAssistant = onCardVoiceAssistant,
            onStartVoice = onStartVoice,
            onSendAiQuery = onSendAiQuery,
            onClearAiChat = onClearAiChat,
            onSuggestionClick = onSuggestionClick,
            onMoviePosterClick = onMoviePosterClick,
            onSelectMovieSource = onSelectMovieSource,
            onBackToPosters = onBackToPosters,
            onMediaResumeInSource = { item, fromContinue ->
                if (fromContinue) onContinueItemClick(item) else onHistoryItemClick(item)
            },
            onMediaNextEpisode = onMediaNextEpisode,
            onMediaPrevEpisode = onMediaPrevEpisode,
            onMediaOpenOtherApp = onMediaOpenOtherApp,
            onMediaMarkWatched = onMediaMarkWatched,
            onMediaRemove = onMediaRemove,
            onOpenQrKeys = onOpenQrKeys,
            onOpenDefaultLauncherSetup = onOpenDefaultLauncherSetup,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenRestrictedSettingsHelp = onOpenRestrictedSettingsHelp,
            onRequestSystemHomeRole = onRequestSystemHomeRole,
            onSetDefaultLauncher = onSetDefaultLauncher,
            onToggleHomeOverride = onToggleHomeOverride,
            onOpenAndroidSettings = onOpenAndroidSettings,
            onOpenCityPicker = onOpenWeatherCity,
            onOpenWallpaperModes = onOpenWallpaperModes,
            onOpenSleepSettings = onOpenSleepSettings,
            onOpenAfrSettings = onOpenAfrSettings,
            onApplyAllAfr = onApplyAllAfr,
            onToggleAfrEnabled = onToggleAfrEnabled,
            onToggleAfrMatchFractional = onToggleAfrMatchFractional,
            onToggleAfrAllowNonSeamless = onToggleAfrAllowNonSeamless,
            onOpenTvDisplaySettings = onOpenTvDisplaySettings,
            onOpenAfrPlayerProfile = onOpenAfrPlayerProfile,
            onOpenUserGuide = onOpenUserGuide,
            onBackToSettings = onOpenSettings,
            onOpenAggregatorCatalog = onOpenAggregatorCatalog,
            onInstallAggregator = onInstallAggregator,
            onApplyLampaPreset = onApplyLampaPreset,
            onToggleVoiceGender = onToggleVoiceGender,
            onReturnToStockTv = onReturnToStockTv,
            onTrimCaches = onTrimCaches,
            onCheckSelfUpdate = onCheckSelfUpdate,
            onOpenReportIssue = onOpenReportIssue,
            onUpdateBugReportDraft = onUpdateBugReportDraft,
            onSubmitUserBugReport = onSubmitUserBugReport,
            onToggleAutoDiagnostics = onToggleAutoDiagnostics,
            onOpenRemoteButtons = onOpenRemoteButtons,
            onStartCaptureRemoteKey = onStartCaptureRemoteKey,
            onCancelCaptureRemoteKey = onCancelCaptureRemoteKey,
            onCapturedRemoteKey = onCapturedRemoteKey,
            onSaveRemoteBinding = onSaveRemoteBinding,
            onRemoveRemoteBinding = onRemoveRemoteBinding,
            onOpenUsbWithApp = onOpenUsbWithApp,
            onOpenAndroidStorageSettings = onOpenAndroidStorageSettings,
            onOpenDesktopPersonalization = onOpenDesktopPersonalization,
            onSelectTileSize = onSelectTileSize,
            onToggleShelfVisibility = onToggleShelfVisibility,
            onUnhideApp = onUnhideApp,
            onUnhideAllApps = onUnhideAllApps,
            onOpenWifiSettings = onOpenWifiSettings,
            onOpenBluetoothSettings = onOpenBluetoothSettings,
            onSelectCity = onSelectCity,
            onSelectWallpaperMode = onSelectWallpaperMode,
            onNextWallpaper = onNextWallpaper,
            onPrevWallpaper = onPrevWallpaper,
            onSetSleepTimeout = onSetSleepTimeout,
            onSetSleepClockDuration = onSetSleepClockDuration,
            onPreviewSleepNow = { onSleepModeChange(true) },
            onOpenAdvancedSettings = onOpenAdvancedSettings,
            onOpenWhatsNew = onOpenWhatsNew,
            onDismissWhatsNew = onDismissWhatsNew,
            onOpenWelcomeWizard = onOpenWelcomeWizard,
            onFinishWelcomeWizard = onFinishWelcomeWizard,
            onQuickInstallLampa = onQuickInstallLampa,
            onQuickInstallTorrServe = onQuickInstallTorrServe,
            onQuickInstallSmartTube = onQuickInstallSmartTube,
            onBootstrapCoreStackAll = onBootstrapCoreStackAll,
            onAutoDetectCity = onAutoDetectCity,
            onAutoDetectCityNoMic = onAutoDetectCityNoMic,
            onCycleUiThemeStyle = onCycleUiThemeStyle,
            onRunManualSelfTest = onRunManualSelfTest,
            onOpenFeatureModules = onOpenFeatureModules,
            onToggleFeatureModule = onToggleFeatureModule,
            onToggleAutoPurgeUnused = onToggleAutoPurgeUnused,
            onPurgeUnusedModulesNow = onPurgeUnusedModulesNow,
            onInstallOrRemoveFeaturePack = onInstallOrRemoveFeaturePack,
            onVoicePickCity = onVoicePickCity,
            onLaunchCableTv = onLaunchCableTvInput,
            onScanCableTvChannels = onScanCableTvChannels
        )

        // 4. Полноэкранный встроенный IPTV-плеер (Media3 ExoPlayer + нативный AFR)
        if (state.activeOverlay is ActiveOverlay.IptvPlayer) {
            IptvPlayerOverlay(
                categories = state.iptvCategories,
                selectedCategoryId = state.iptvSelectedCategoryId,
                channels = state.iptvChannels,
                epgMap = state.iptvEpgMap,
                currentChannel = state.iptvCurrentChannel,
                favoriteIds = state.iptvFavoriteIds,
                isLoadingList = state.iptvIsLoading,
                statusMessage = state.iptvStatusMessage,
                afrEnabled = state.afrState.enabled,
                afrAllowNonSeamless = state.afrState.allowNonSeamless,
                onToggleAfr = onToggleAfrEnabled,
                onSelectCategory = onSelectIptvCategory,
                onStepCategory = onStepIptvCategory,
                onRefreshCurrentCategory = onRefreshIptvCategory,
                onSelectChannel = onSelectIptvChannel,
                onStepChannel = onStepIptvChannel,
                onToggleFavorite = onToggleIptvFavorite,
                onOpenQrPlaylistSetup = onOpenQrKeys,
                onVoiceKeyPressed = {
                    onDismissOverlay()
                    onStartVoice()
                },
                onClose = onDismissOverlay
            )
        }

        // 5. Современный ночной режим сна
        if (state.isSleepMode) {
            SleepModeOverlay(
                weatherTemp = state.weatherTemp,
                weatherCity = state.weatherCity,
                isScreenBlackedOut = state.isSleepScreenBlackedOut,
                onWakeUp = { onSleepModeChange(false) }
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WeatherForecastDropdownPanel(
    city: String,
    currentTemp: String,
    hourly: List<HourlyWeatherEntry>,
    daily: List<DailyWeatherEntry>,
    isLoading: Boolean,
    errorMessage: String?,
    firstFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onOpenCityPicker: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    onHintChange: (String) -> Unit
) {
    val containerShape = RoundedCornerShape(22.dp)
    val tileShape = RoundedCornerShape(16.dp)
    val detailShape = RoundedCornerShape(16.dp)
    var expandedDayIndex by remember { mutableStateOf<Int?>(null) }

    val closeOnUpModifier = Modifier.onPreviewKeyEvent { keyEvent ->
        if (
            keyEvent.type == KeyEventType.KeyDown &&
            keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
        ) {
            onClose()
            true
        } else {
            false
        }
    }

    val daysToShow = remember(daily) { daily.take(3) }
    val nextSixHours = remember(hourly) { hourly.take(6) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(containerShape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.TopSpecularBrush, containerShape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .focusProperties {
                down = downFocusRequester
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (daysToShow.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage ?: if (isLoading) "Загрузка прогноза на 3 дня для $city..." else "Нет данных прогноза для $city",
                    color = GlassColors.TextMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                DropdownWeatherChipTile(
                    title = "Обновить",
                    subtitle = "Повторить",
                    iconKey = "update",
                    modifier = Modifier
                        .focusRequester(firstFocusRequester)
                        .then(closeOnUpModifier)
                        .focusProperties { down = downFocusRequester },
                    onClick = onRefresh
                )
                DropdownWeatherChipTile(
                    title = "Город",
                    subtitle = city,
                    iconKey = "location",
                    modifier = closeOnUpModifier.focusProperties { down = downFocusRequester },
                    onClick = onOpenCityPicker
                )
            }
        } else {
            // Верхняя строка: 3 дня (Сегодня / Завтра / Послезавтра) + Город / Обновить
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                daysToShow.forEachIndexed { idx, day ->
                    val isExpanded = expandedDayIndex == idx
                    var cardFocused by remember { mutableStateOf(false) }
                    Surface(
                        onClick = {
                            expandedDayIndex = if (expandedDayIndex == idx) null else idx
                        },
                        modifier = Modifier
                            .weight(1f)
                            .then(if (idx == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                            .onFocusChanged {
                                cardFocused = it.isFocused
                                if (it.isFocused) {
                                    if (expandedDayIndex != null) {
                                        expandedDayIndex = idx
                                    }
                                    val detailHint = if (expandedDayIndex != null) {
                                        "◀ ▶ — сменить день  ·  OK — свернуть  ·  ▲ / Назад / Домой — закрыть"
                                    } else if (day.isToday) {
                                        "OK — прогноз на 6 часов  ·  ▲ / Назад / Домой — закрыть"
                                    } else {
                                        "OK — детали (давление, ветер, осадки)  ·  ▲ / Назад / Домой — закрыть"
                                    }
                                    onHintChange(detailHint)
                                }
                            }
                            .then(closeOnUpModifier)
                            .focusProperties { down = downFocusRequester },
                        shape = ClickableSurfaceDefaults.shape(tileShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isExpanded) GlassColors.SelectedRowFill else GlassColors.IdleRowFill,
                            focusedContainerColor = GlassColors.FocusPillContainer,
                            pressedContainerColor = GlassColors.FocusPillContainer,
                            contentColor = Color.White,
                            focusedContentColor = GlassColors.FocusPillContent
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = if (isExpanded) {
                                Border(BorderStroke(1.2.dp, GlassColors.AccentCyan.copy(alpha = 0.65f)), shape = tileShape)
                            } else {
                                Border.None
                            },
                            focusedBorder = Border.None
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            WeatherVectorIcon(
                                conditionTag = day.conditionTag,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = day.dayLabel,
                                    color = if (cardFocused) GlassColors.FocusPillContent else Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${day.dateLabel} · ${day.conditionLabel}",
                                    color = if (cardFocused) GlassColors.FocusPillSubtitle else GlassColors.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (day.isToday && currentTemp != "--°C") currentTemp else day.tempMax,
                                    color = if (cardFocused) GlassColors.FocusPillContent else Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (day.isToday) {
                                        "${day.tempMin}..${day.tempMax}"
                                    } else {
                                        "ночь ${day.tempMin}"
                                    },
                                    color = if (cardFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim,
                                    fontSize = 11.5.sp
                                )
                                Text(
                                    text = if (day.isToday) {
                                        if (isExpanded) "6 ч ▴" else "6 ч ▾"
                                    } else {
                                        if (isExpanded) "детали ▴" else "детали ▾"
                                    },
                                    color = if (cardFocused) GlassColors.FocusPillContent else GlassColors.AccentCyan,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                DropdownWeatherChipTile(
                    title = "Город",
                    subtitle = city,
                    iconKey = "location",
                    modifier = closeOnUpModifier
                        .focusProperties { down = downFocusRequester }
                        .onFocusChanged {
                            if (it.isFocused) onHintChange("OK — сменить город погоды  ·  ▲ / Назад / Домой — закрыть")
                        },
                    onClick = onOpenCityPicker
                )
                DropdownWeatherChipTile(
                    title = if (isLoading) "Загрузка" else "Обновить",
                    subtitle = if (isLoading) "..." else "Сейчас",
                    iconKey = "update",
                    modifier = closeOnUpModifier
                        .focusProperties { down = downFocusRequester }
                        .onFocusChanged {
                            if (it.isFocused) onHintChange("OK — обновить прогноз погоды  ·  ▲ / Назад / Домой — закрыть")
                        },
                    onClick = onRefresh
                )
            }

            // Вторая секция: раскрывается по OK на карточке дня
            val selectedDay = expandedDayIndex?.let { daysToShow.getOrNull(it) }
            if (selectedDay != null) {
                if (selectedDay.isToday) {
                    // Сегодня -> прогноз на ближайшие 6 часов (все 6 карточек видны одновременно)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(detailShape)
                            .background(GlassColors.IdleRowFill)
                            .border(1.dp, GlassColors.TopSpecularBrush, detailShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Сегодня · ближайшие 6 часов ($city)",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val todayQuickMetrics = buildList {
                                selectedDay.pressureMmHg?.let { add("$it мм рт. ст.") }
                                if (selectedDay.windSpeedMs != null) {
                                    val dir = selectedDay.windDirectionLabel?.let { "$it " }.orEmpty()
                                    add("ветер $dir${selectedDay.windSpeedMs}")
                                }
                            }.joinToString("  ·  ")
                            if (todayQuickMetrics.isNotEmpty()) {
                                Text(
                                    text = todayQuickMetrics,
                                    color = GlassColors.TextDim,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (nextSixHours.isEmpty()) {
                            Text(
                                text = "Почасовые данные загружаются...",
                                color = GlassColors.TextMuted,
                                fontSize = 13.sp
                            )
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                nextSixHours.forEach { item ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(GlassColors.OverlayTop.copy(alpha = 0.55f))
                                            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(13.dp))
                                            .padding(horizontal = 6.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = item.timeLabel,
                                            color = GlassColors.TextDim,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        WeatherVectorIcon(
                                            conditionTag = item.conditionTag,
                                            modifier = Modifier.size(26.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = item.temp,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val pop = item.precipitationProb
                                        Text(
                                            text = if (pop != null && pop > 0) "осадки $pop%" else "сухо",
                                            color = if (pop != null && pop >= 30) GlassColors.AccentCyan else GlassColors.TextDim,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Завтра / Послезавтра -> подробные детали дня: температура, давление, ветер, осадки
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(detailShape)
                            .background(GlassColors.IdleRowFill)
                            .border(1.dp, GlassColors.TopSpecularBrush, detailShape)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedDay.dayLabel} (${selectedDay.dateLabel}) · ${selectedDay.conditionLabel}",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "▲ / Назад / Домой — закрыть",
                                color = GlassColors.TextDim,
                                fontSize = 11.5.sp
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WeatherMetricTile(
                                title = "Температура",
                                primary = "${selectedDay.tempMin} .. ${selectedDay.tempMax}",
                                secondary = "ночь / день",
                                modifier = Modifier.weight(1f)
                            )
                            WeatherMetricTile(
                                title = "Давление",
                                primary = selectedDay.pressureMmHg?.let { "$it мм рт. ст." } ?: "—",
                                secondary = selectedDay.pressureHpa?.let { "$it гПа" } ?: "нет данных",
                                modifier = Modifier.weight(1f)
                            )
                            WeatherMetricTile(
                                title = "Ветер",
                                primary = buildString {
                                    selectedDay.windDirectionLabel?.let { append(it).append(" · ") }
                                    append(selectedDay.windSpeedMs ?: "—")
                                },
                                secondary = "направление и сила",
                                modifier = Modifier.weight(1f)
                            )
                            WeatherMetricTile(
                                title = "Осадки",
                                primary = selectedDay.precipitationProb?.let { "$it%" } ?: "0%",
                                secondary = selectedDay.precipitationMm ?: "0 мм",
                                accentValue = (selectedDay.precipitationProb ?: 0) >= 40,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherMetricTile(
    title: String,
    primary: String,
    secondary: String,
    accentValue: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(GlassColors.OverlayTop.copy(alpha = 0.55f))
            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            color = GlassColors.TextDim,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = primary,
            color = if (accentValue) GlassColors.AccentCyan else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = secondary,
            color = GlassColors.TextMuted,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DropdownWeatherChipTile(
    title: String,
    subtitle: String,
    iconKey: String = "location",
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tileShape = RoundedCornerShape(16.dp)
    var tileFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier
            .width(88.dp)
            .onFocusChanged { tileFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(tileShape),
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
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            MenuVectorIcon(
                iconKey = iconKey,
                tint = if (tileFocused) GlassColors.FocusPillContent else Color(0xFFE2E8F0),
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                color = if (tileFocused) GlassColors.FocusPillContent else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = subtitle,
                color = if (tileFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

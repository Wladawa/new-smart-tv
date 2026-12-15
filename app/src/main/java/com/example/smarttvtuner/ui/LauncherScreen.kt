package com.example.smarttvtuner.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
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
import com.example.smarttvtuner.ui.components.ShelvesDrawer
import com.example.smarttvtuner.ui.components.SleepModeOverlay
import com.example.smarttvtuner.ui.theme.GlassColors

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
    onOpenHourlyWeather: () -> Unit,
    onOpenWeatherCity: () -> Unit,
    onOpenIptv: () -> Unit,
    onSelectIptvCategory: (String) -> Unit,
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
    onSetSleepClockDuration: (Int) -> Unit
) {
    val context = LocalContext.current
    val topBarFocusRequester = remember { FocusRequester() }
    val favoritesFocusRequester = remember { FocusRequester() }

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
                            AndroidKeyEvent.KEYCODE_BACK -> if (state.isDrawerExpanded) {
                                onExpandDrawerChange(false)
                                return@onPreviewKeyEvent true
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
        val isFullScreenOverlay = state.isSleepMode || state.activeOverlay is ActiveOverlay.IptvPlayer

        // 1. Фоновые HD-обои через Coil с адаптивным даунсэмплингом под железо устройства (960p / 720p / 1080p, RGB_565).
        // При открытом полноэкранном IPTV-плеере или режиме сна фон и полки не рисуются (0% GPU overdraw).
        if (!isFullScreenOverlay) {
            if (state.wallpaperMode != "dark" && !state.wallpaperUrl.isNullOrBlank()) {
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
                    .padding(start = 28.dp, top = 20.dp, end = 28.dp, bottom = 14.dp)
            ) {
                LauncherTopBar(
                    weatherTemp = state.weatherTemp,
                    weatherCity = state.weatherCity,
                    weatherConditionTag = state.weatherConditionTag,
                    usbDrivesCount = state.usbDrives.size,
                    isNetworkOnline = state.connectivityStatus.isOnline,
                    topBarEntryFocusRequester = topBarFocusRequester,
                    downFocusRequester = favoritesFocusRequester,
                    onWeatherClick = onOpenHourlyWeather,
                    onUsbClick = onOpenUsbStorage,
                    onIptvClick = onOpenIptv,
                    onNextWallpaper = onNextWallpaper,
                    onOpenWallpaperModes = onOpenWallpaperModes,
                    onAiClick = onOpenAiAssistant,
                    onConnectivityClick = onOpenQuickConnectivity,
                    onSettingsClick = onOpenSettings,
                    onSleepClick = { onSleepModeChange(true) }
                )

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
                    onOpenMovieSearch = onOpenAiAssistant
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
            onPreviewSleepNow = { onSleepModeChange(true) }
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

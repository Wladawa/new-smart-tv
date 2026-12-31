package com.example.smarttvtuner.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

enum class ShelfType {
    FAVORITES,
    RECOMMENDATIONS,
    HISTORY,
    CONTINUE_WATCHING,
    MEDIA,
    ALL
}

@Immutable
data class TvAppItem(
    val packageName: String,
    val label: String,
    val imageBitmap: ImageBitmap,
    val isWideBanner: Boolean
)

@Immutable
data class MovieAggregatorApp(
    val id: String,
    val label: String,
    val packageName: String,
    val badgeColorHex: Long
)

@Immutable
data class MovieSearchResult(
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val year: String,
    val rating: Double,
    val overview: String,
    val posterUrl: String?,
    val tmdbUrl: String,
    val sources: List<MovieAggregatorApp>
)

@Immutable
data class LampaGenreTab(
    val id: String,
    val label: String,
    val emoji: String
)

@Immutable
data class WatchHistoryItem(
    val id: String,
    val tmdbId: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val year: String,
    val rating: Double,
    val overview: String,
    val posterUrl: String?,
    val tmdbUrl: String,
    val sourceAppLabel: String,
    val sourcePackageName: String,
    val sourceBadgeColorHex: Long,
    val lastWatchedAtMs: Long,
    val isSeries: Boolean = false,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val totalEpisodesInSeason: Int = 0,
    val totalSeasons: Int = 0,
    val episodeTitle: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isCompleted: Boolean = false,
    val isNextEpisodeReady: Boolean = false,
    val resumeIntentUri: String? = null
) {
    val progressFraction: Float
        get() = when {
            isNextEpisodeReady -> 0f
            durationMs > 0L && positionMs > 0L -> (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val episodeBadgeText: String
        get() = if (!isSeries || seasonNumber <= 0 || episodeNumber <= 0) {
            ""
        } else if (isNextEpisodeReady) {
            "▶ S${seasonNumber}·E${episodeNumber}"
        } else {
            "S${seasonNumber}·E${episodeNumber}"
        }

    val remainingLabel: String
        get() = when {
            isSeries && isNextEpisodeReady -> {
                val ep = if (episodeTitle.isNotBlank()) " · $episodeTitle" else ""
                "S${seasonNumber} E${episodeNumber}$ep"
            }
            durationMs > 0L && positionMs > 0L -> {
                val leftMin = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L).toInt()
                val pct = (progressFraction * 100f).toInt().coerceIn(1, 99)
                if (leftMin > 0) "Осталось $leftMin мин ($pct%)" else "$pct%"
            }
            isSeries && seasonNumber > 0 && episodeNumber > 0 -> {
                val ep = if (episodeTitle.isNotBlank()) " · $episodeTitle" else ""
                "Сезон $seasonNumber, Серия $episodeNumber$ep"
            }
            else -> "Продолжить в $sourceAppLabel"
        }
}

@Immutable
data class AggregatorInstallItem(
    val id: String,
    val title: String,
    val description: String,
    val packageName: String,
    val githubRepo: String,
    val preferredKeyword: String = "",
    val isInstalled: Boolean = false
)

@Immutable
data class IptvCategoryTab(
    val id: String,
    val label: String,
    val url: String = "",
    val isCustom: Boolean = false
)

@Immutable
data class IptvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val group: String,
    val categoryId: String,
    val userAgent: String? = null,
    val referrer: String? = null,
    val isGeoRestricted: Boolean = false,
    val tvgId: String = ""
)

@Immutable
data class IptvEpgNowNext(
    val currentTitle: String,
    val currentTimeRange: String,
    val progressFraction: Float,
    val nextTitle: String = ""
)

enum class AfrSupportTier {
    BUILTIN_CONTROLLED,
    NATIVE_PLAYER_AFR,
    AGGREGATOR_VIA_PLAYER,
    SYSTEM_HELPER,
    LIMITED_AFR
}

@Immutable
data class AfrPlayerProfile(
    val id: String,
    val title: String,
    val packageName: String,
    val tier: AfrSupportTier,
    val badgeText: String,
    val badgeColorHex: Long,
    val setupHint: String,
    val permissionsBoosted: Boolean = false
)

@Immutable
data class AfrDisplayDiagnostics(
    val activeModeLabel: String = "Определяю...",
    val activeRefreshRate: Float = 60f,
    val androidSupportedModesCount: Int = 1,
    val tvEdidRatesSummary: String = "",
    val supports4k: Boolean = false,
    val supports24p: Boolean = false,
    val supportsFractional: Boolean = false,
    val isAmlogicSingleModeLock: Boolean = false,
    val androidVersionLabel: String = "",
    val systemMatchFrameRateLabel: String = "",
    val hasTvQuickActions: Boolean = false,
    val recommendation: String = ""
)

@Immutable
data class AfrConfigState(
    val enabled: Boolean = true,
    val allowNonSeamless: Boolean = true,
    val matchFractional: Boolean = true,
    val matchResolution: Boolean = false,
    val restoreOnExit: Boolean = true,
    val preferredPlayerLabel: String = "Авто",
    val diagnostics: AfrDisplayDiagnostics = AfrDisplayDiagnostics(),
    val players: List<AfrPlayerProfile> = emptyList(),
    val isApplyingAll: Boolean = false,
    val lastApplyReport: String = ""
)

@Immutable
data class DefaultLauncherState(
    val osDisplayName: String = "Android TV",
    val deviceAutoProfileSubtitle: String = "",
    val isGoogleTv: Boolean = false,
    val isFireTv: Boolean = false,
    val isAospTv: Boolean = false,
    val supportsStandardHomePicker: Boolean = true,
    val needsRestrictedSettingsHint: Boolean = false,
    val isLowStorage: Boolean = false,
    val freeStorageMb: Int = 1024,
    val isUsbDebuggingEnabled: Boolean = false,
    val isSystemDefaultHome: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isHomeOverrideEnabled: Boolean = true,
    val currentHomeLabel: String = "Неизвестно",
    val isApplyingAdb: Boolean = false,
    val statusReport: String = ""
) {
    val isEffectivelyActive: Boolean
        get() = isSystemDefaultHome || (isAccessibilityServiceEnabled && isHomeOverrideEnabled)

    val shortBadge: String
        get() = when {
            isSystemDefaultHome -> "Активен"
            isAccessibilityServiceEnabled && isHomeOverrideEnabled -> "Активен"
            else -> "Настроить в 1 шаг"
        }
}

@Immutable
data class CardVoiceContext(
    val item: TvAppItem,
    val shelf: ShelfType,
    val items: List<TvAppItem>,
    val position: Int
)

@Immutable
data class FocusTargetEvent(
    val id: Long = System.nanoTime(),
    val shelf: ShelfType,
    val packageName: String? = null
)

@Immutable
sealed interface ActiveOverlay {
    data object None : ActiveOverlay

    @Immutable
    data class CardMenu(
        val item: TvAppItem,
        val shelf: ShelfType,
        val position: Int,
        val shelfSize: Int,
        val isFavorite: Boolean
    ) : ActiveOverlay

    @Immutable
    data class AiAssistant(
        val autoStartVoice: Boolean = false
    ) : ActiveOverlay

    @Immutable
    data class MovieSourcePicker(
        val movie: MovieSearchResult
    ) : ActiveOverlay

    @Immutable
    data class MediaItemMenu(
        val item: WatchHistoryItem,
        val fromContinueWatching: Boolean
    ) : ActiveOverlay

    data object Settings : ActiveOverlay
    data object AdvancedSettings : ActiveOverlay
    data object FeatureModules : ActiveOverlay
    data object WelcomeWizard : ActiveOverlay
    data object WhatsNew : ActiveOverlay
    data object DefaultLauncherSetup : ActiveOverlay
    data object AfrSettings : ActiveOverlay
    data object RemoteButtons : ActiveOverlay
    data object UsbStorage : ActiveOverlay
    data object DesktopPersonalization : ActiveOverlay
    data object QuickConnectivity : ActiveOverlay
    data object ReportIssue : ActiveOverlay
    data object UserGuide : ActiveOverlay
    data object SleepSettings : ActiveOverlay
    data object AggregatorCatalog : ActiveOverlay
    data object CityPicker : ActiveOverlay
    data object WallpaperMode : ActiveOverlay
    data object IptvPlayer : ActiveOverlay
    data object CableTvHub : ActiveOverlay

    @Immutable
    data class QrKeys(
        val serverUrl: String
    ) : ActiveOverlay
}

@Immutable
data class LauncherUiState(
    val favorites: List<TvAppItem> = emptyList(),
    val lampaGenres: List<LampaGenreTab> = emptyList(),
    val lampaSelectedGenreId: String = "trending",
    val lampaRecommendations: List<MovieSearchResult> = emptyList(),
    val lampaRecsLoading: Boolean = false,
    val watchHistory: List<WatchHistoryItem> = emptyList(),
    val continueWatching: List<WatchHistoryItem> = emptyList(),
    val mediaApps: List<TvAppItem> = emptyList(),
    val allApps: List<TvAppItem> = emptyList(),
    val weatherTemp: String = "+12°C",
    val weatherCity: String = "Kyiv",
    val weatherConditionTag: String = "clear",
    val weatherHourly: List<com.example.smarttvtuner.HourlyWeatherEntry> = emptyList(),
    val weatherDaily: List<com.example.smarttvtuner.DailyWeatherEntry> = emptyList(),
    val isHourlyWeatherExpanded: Boolean = false,
    val isHourlyWeatherLoading: Boolean = false,
    val hourlyWeatherError: String? = null,
    val wallpaperUrl: String? = null,
    val wallpaperMode: String = "glass",
    val wallpaperModeLabel: String = "Атмосфера и Стекло (HD)",
    val wallpaperBannerToast: String? = null,
    val isDrawerExpanded: Boolean = false,
    val isSleepMode: Boolean = false,
    val isSleepScreenBlackedOut: Boolean = false,
    val sleepTimeoutMin: Int = 15,
    val sleepClockDurationMin: Int = 5,
    val voiceGender: String = "female",
    val activeOverlay: ActiveOverlay = ActiveOverlay.None,
    val aiStatus: String = "",
    val aiHistory: String = "Нажми «ГОЛОС» или введи команду («Найди Дюну», «Включи спорт», «Сделай громче», «Очисти память», «Не грузится Lampa»).",
    val aiSuggestions: List<String> = emptyList(),
    val aiMovieResults: List<MovieSearchResult> = emptyList(),
    val aggregatorCatalog: List<AggregatorInstallItem> = emptyList(),
    val installingAggregatorId: String? = null,
    val iptvCategories: List<IptvCategoryTab> = emptyList(),
    val iptvSelectedCategoryId: String = "ua",
    val iptvChannels: List<IptvChannel> = emptyList(),
    val iptvEpgMap: Map<String, IptvEpgNowNext> = emptyMap(),
    val iptvCurrentChannel: IptvChannel? = null,
    val iptvFavoriteIds: Set<String> = emptySet(),
    val iptvIsLoading: Boolean = false,
    val iptvStatusMessage: String? = null,
    val iptvCustomPlaylistUrl: String = "",
    val afrState: AfrConfigState = AfrConfigState(),
    val defaultLauncherState: DefaultLauncherState = DefaultLauncherState(),
    val whatsNewRelease: com.example.smarttvtuner.WhatsNewRelease? = null,
    val isLampaInstalled: Boolean = false,
    val isTorrServeInstalled: Boolean = false,
    val isSmartTubeInstalled: Boolean = false,
    val coreStackStatus: com.example.smarttvtuner.CoreStackStatus = com.example.smarttvtuner.CoreStackStatus(),
    val isBootstrappingCoreStack: Boolean = false,
    val coreStackProgressText: String? = null,
    val isCityVoiceListening: Boolean = false,
    val onboardingVoiceStatus: String? = null,
    val onboardingVoicePassed: Boolean = false,
    val onboardingVoiceFailed: Boolean = false,
    val uiThemeStyle: com.example.smarttvtuner.ui.theme.UiThemeStyle = com.example.smarttvtuner.ui.theme.UiThemeStyle.WARM_CINEMA,
    val featureModulesOverview: com.example.smarttvtuner.FeatureModulesOverview = com.example.smarttvtuner.FeatureModulesOverview(),
    val selfTestSummary: String = "",
    val appVersionName: String = "2.1.2",
    val isCheckingSelfUpdate: Boolean = false,
    val selfUpdateStatus: String? = null,
    val autoDiagnosticsEnabled: Boolean = true,
    val isSendingDiagnostics: Boolean = false,
    val diagnosticsStatus: String? = null,
    val bugReportDraft: String = "",
    val remoteBindings: List<com.example.smarttvtuner.RemoteButtonBinding> = emptyList(),
    val isCapturingRemoteKey: Boolean = false,
    val capturedRemoteKeyCode: Int? = null,
    val usbDrives: List<com.example.smarttvtuner.system.UsbDriveInfo> = emptyList(),
    val usbApps: List<TvAppItem> = emptyList(),
    val personalization: com.example.smarttvtuner.DesktopPersonalizationConfig = com.example.smarttvtuner.DesktopPersonalizationConfig(),
    val hiddenApps: List<TvAppItem> = emptyList(),
    val connectivityStatus: com.example.smarttvtuner.ConnectivityStatus = com.example.smarttvtuner.ConnectivityStatus(),
    val isCableTvAvailable: Boolean = false,
    val cableTvInputs: List<com.example.smarttvtuner.CableTvInputOption> = emptyList(),
    val isListening: Boolean = false,
    val cardVoiceContext: CardVoiceContext? = null,
    val toastMessage: String? = null,
    val focusTargetEvent: FocusTargetEvent? = null
)

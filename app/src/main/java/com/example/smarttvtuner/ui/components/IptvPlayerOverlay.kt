package com.example.smarttvtuner.ui.components

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import android.view.TextureView
import android.view.ViewGroup
import android.view.Window
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.smarttvtuner.AfrManager
import com.example.smarttvtuner.IptvAspectMode
import com.example.smarttvtuner.IptvPlayerHelpers
import com.example.smarttvtuner.IptvTrackOption
import com.example.smarttvtuner.model.IptvCategoryTab
import com.example.smarttvtuner.model.IptvChannel
import com.example.smarttvtuner.model.IptvEpgNowNext
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun IptvPlayerOverlay(
    categories: List<IptvCategoryTab>,
    selectedCategoryId: String,
    channels: List<IptvChannel>,
    epgMap: Map<String, IptvEpgNowNext> = emptyMap(),
    currentChannel: IptvChannel?,
    favoriteIds: Set<String>,
    isLoadingList: Boolean,
    statusMessage: String?,
    afrEnabled: Boolean,
    afrAllowNonSeamless: Boolean,
    onToggleAfr: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onStepCategory: (delta: Int, autoPlayFirst: Boolean) -> Unit,
    onRefreshCurrentCategory: () -> Unit,
    onSelectChannel: (IptvChannel) -> Unit,
    onStepChannel: (Int) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
    onOpenQrPlaylistSetup: () -> Unit,
    onVoiceKeyPressed: () -> Unit = {},
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val afrManager = remember(context) { AfrManager(context.applicationContext) }
    var dialogWindowRef by remember { mutableStateOf<Window?>(null) }

    var isGuideOpen by remember { mutableStateOf(true) }
    var isQuickControlsOpen by remember { mutableStateOf(false) }
    var isSearchOpen by remember { mutableStateOf(false) }
    var isChannelListFocused by remember { mutableStateOf(false) }
    var isClosing by remember { mutableStateOf(false) }
    var isLifecyclePaused by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var zapDigits by remember { mutableStateOf("") }
    var zapFeedback by remember { mutableStateOf<String?>(null) }

    var showOsdBanner by remember { mutableStateOf(true) }
    var osdTriggerTick by remember { mutableIntStateOf(0) }
    var retryTick by remember { mutableIntStateOf(0) }
    var autoReconnectAttempt by remember { mutableIntStateOf(0) }
    var isAutoReconnecting by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(IptvAspectMode.FIT) }
    var audioTracks by remember { mutableStateOf<List<IptvTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<IptvTrackOption>>(emptyList()) }
    val quirkProfile = remember(context) { com.example.smarttvtuner.DeviceQuirks.resolve(context) }

    var isBuffering by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var consecutiveAutoSkips by remember { mutableIntStateOf(0) }
    var autoSkipSecondsLeft by remember { mutableIntStateOf(0) }
    var videoQualityTag by remember { mutableStateOf("") }
    var afrBadgeTag by remember { mutableStateOf("") }
    var detectedVideoFps by remember { mutableFloatStateOf(0f) }
    var detectedVideoWidth by remember { mutableIntStateOf(0) }
    var detectedVideoHeight by remember { mutableIntStateOf(0) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    val fullScreenFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    val errorNextFocus = remember { FocusRequester() }
    val quickControlsFocus = remember { FocusRequester() }
    val searchFieldFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val channelListState = rememberLazyListState()
    val categoryListState = rememberLazyListState()

    val filteredChannels by remember(channels, searchQuery) {
        derivedStateOf { IptvPlayerHelpers.filterChannelsIndexed(channels, searchQuery) }
    }

    // Адаптивный буфер ExoPlayer под класс железа устройства (LOW_RAM / MID_RANGE / HIGH_END) + нативный Media3 AFR
    val exoPlayer = remember(context) {
        val tuning = com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                tuning.iptvMinBufferMs,
                tuning.iptvMaxBufferMs,
                tuning.iptvPlaybackBufferMs,
                tuning.iptvRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaAudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setAudioAttributes(mediaAudioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                playWhenReady = true
                videoChangeFrameRateStrategy = if (afrEnabled) {
                    C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
                } else {
                    C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
                }
            }
    }

    fun silenceAndStopPlayer() {
        runCatching {
            exoPlayer.volume = 0f
            exoPlayer.playWhenReady = false
            exoPlayer.pause()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    fun closePlayerSafely() {
        if (isClosing) return
        isClosing = true
        isAutoReconnecting = false
        silenceAndStopPlayer()
        onClose()
    }

    // Гарантированная остановка звука IPTV при выключении ТВ (POWER / ACTION_SCREEN_OFF), сворачивании или переключении приложения
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> {
                    isLifecyclePaused = true
                    isAutoReconnecting = false
                    silenceAndStopPlayer()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!isClosing && isLifecyclePaused) {
                        isLifecyclePaused = false
                        exoPlayer.volume = 1f
                        retryTick++
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Применение AFR при изменении настроек или обнаружении FPS потока
    LaunchedEffect(afrEnabled, afrAllowNonSeamless, detectedVideoFps, detectedVideoWidth, detectedVideoHeight, dialogWindowRef) {
        exoPlayer.videoChangeFrameRateStrategy = if (afrEnabled) {
            C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
        } else {
            C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        }
        if (afrEnabled && detectedVideoFps > 1f) {
            val applied = afrManager.applyFrameRateToWindowAndSurface(
                window = dialogWindowRef,
                surface = null,
                rawVideoFps = detectedVideoFps,
                videoWidth = detectedVideoWidth,
                videoHeight = detectedVideoHeight
            )
            afrBadgeTag = applied?.badgeText.orEmpty()
        } else {
            afrBadgeTag = ""
            if (!afrEnabled) {
                afrManager.restoreDefaultDisplayMode(dialogWindowRef)
            }
        }
    }

    DisposableEffect(exoPlayer) {
        fun extractSelectedVideoFps(tracks: Tracks): Float {
            val direct = exoPlayer.videoFormat?.frameRate ?: Format.NO_VALUE.toFloat()
            if (direct > 1f) return direct
            for (group in tracks.groups) {
                if (group.type == C.TRACK_TYPE_VIDEO && group.isSelected) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            val fps = group.getTrackFormat(i).frameRate
                            if (fps > 1f) return fps
                        }
                    }
                }
            }
            return 0f
        }

        fun extractMediaTracks(tracks: Tracks) {
            val foundAudio = mutableListOf<IptvTrackOption>()
            val foundSubs = mutableListOf<IptvTrackOption>()
            tracks.groups.forEachIndexed { gIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (tIdx in 0 until group.length) {
                            if (!group.isTrackSupported(tIdx)) continue
                            val fmt = group.getTrackFormat(tIdx)
                            foundAudio.add(
                                IptvTrackOption(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    label = IptvPlayerHelpers.formatTrackLabel(
                                        fmt.language, fmt.label, fmt.channelCount, foundAudio.size + 1
                                    ),
                                    isSelected = group.isTrackSelected(tIdx)
                                )
                            )
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (tIdx in 0 until group.length) {
                            if (!group.isTrackSupported(tIdx)) continue
                            val fmt = group.getTrackFormat(tIdx)
                            foundSubs.add(
                                IptvTrackOption(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    label = IptvPlayerHelpers.formatTrackLabel(
                                        fmt.language, fmt.label, 0, foundSubs.size + 1
                                    ),
                                    isSelected = group.isTrackSelected(tIdx)
                                )
                            )
                        }
                    }
                }
            }
            audioTracks = foundAudio
            subtitleTracks = foundSubs
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playbackError = null
                    autoReconnectAttempt = 0
                    isAutoReconnecting = false
                    consecutiveAutoSkips = 0
                    extractMediaTracks(exoPlayer.currentTracks)
                    val fps = extractSelectedVideoFps(exoPlayer.currentTracks)
                    if (fps > 1f) detectedVideoFps = fps
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                extractMediaTracks(tracks)
                val fps = extractSelectedVideoFps(tracks)
                if (fps > 1f) {
                    detectedVideoFps = fps
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    detectedVideoWidth = videoSize.width
                    detectedVideoHeight = videoSize.height
                    val ar = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                    if (ar in 0.5f..3.0f) {
                        videoAspectRatio = ar
                    }
                }
                videoQualityTag = when {
                    videoSize.height >= 2000 -> "4K"
                    videoSize.height >= 1000 -> "FHD 1080p"
                    videoSize.height >= 700 -> "HD 720p"
                    videoSize.height > 0 -> "SD ${videoSize.height}p"
                    else -> ""
                }
                val fps = extractSelectedVideoFps(exoPlayer.currentTracks)
                if (fps > 1f) detectedVideoFps = fps
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                val isTransient = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                if (isTransient && autoReconnectAttempt < 3) {
                    autoReconnectAttempt += 1
                    isAutoReconnecting = true
                    playbackError = null
                    return
                }
                isAutoReconnecting = false
                playbackError = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Поток недоступен или превышено время ожидания"
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Канал временно офлайн или ограничен по региону"
                    else ->
                        "Не удалось воспроизвести поток (${error.errorCodeName})"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            isClosing = true
            afrManager.restoreDefaultDisplayMode(dialogWindowRef)
            exoPlayer.removeListener(listener)
            silenceAndStopPlayer()
            exoPlayer.release()
        }
    }

    // Умный автопропуск мёртвых каналов (до 3 подряд через 5 с), чтобы зритель не застревал на ошибке
    LaunchedEffect(playbackError, isGuideOpen, currentChannel?.id, isClosing, isLifecyclePaused) {
        if (playbackError != null && !isGuideOpen && !isClosing && !isLifecyclePaused && consecutiveAutoSkips < 3) {
            for (sec in 5 downTo 1) {
                autoSkipSecondsLeft = sec
                delay(1_000L)
                if (isClosing || isLifecyclePaused) return@LaunchedEffect
            }
            autoSkipSecondsLeft = 0
            consecutiveAutoSkips += 1
            onStepChannel(+1)
        } else {
            autoSkipSecondsLeft = 0
        }
    }

    // Умное автопереподключение при кратковременном обрыве Wi-Fi
    LaunchedEffect(isAutoReconnecting, autoReconnectAttempt, isClosing, isLifecyclePaused) {
        if (isAutoReconnecting && !isClosing && !isLifecyclePaused && autoReconnectAttempt in 1..3) {
            val isLowRam = com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning.tier == com.example.smarttvtuner.HardwareTier.LOW_RAM
            val delayMs = if (quirkProfile.recoverAudioFocusAndBackoffInIptv) {
                IptvPlayerHelpers.computeReconnectBackoffMs(autoReconnectAttempt, isLowRam)
            } else {
                IptvPlayerHelpers.reconnectDelayMs(autoReconnectAttempt)
            }
            delay(delayMs)
            if (isAutoReconnecting && !isClosing && !isLifecyclePaused) {
                retryTick++
            }
        }
    }

    // Прокручиваем ленту жанров к активной категории при переключении кнопками ◀ / ▶
    LaunchedEffect(selectedCategoryId, categories) {
        val idx = categories.indexOfFirst { it.id == selectedCategoryId }
        if (idx >= 0) {
            runCatching { categoryListState.animateScrollToItem(idx) }
        }
    }

    // Автоматический переход на канал после набора цифр 0-9 с пульта (пауза 1.4 сек)
    LaunchedEffect(zapDigits) {
        if (zapDigits.isNotEmpty()) {
            zapFeedback = null
            delay(1400L)
            val idx = IptvPlayerHelpers.resolveChannelIndexByNumber(channels.size, zapDigits)
            val typed = zapDigits
            zapDigits = ""
            if (idx != null) {
                onSelectChannel(channels[idx])
                showOsdBanner = true
                osdTriggerTick++
            } else {
                zapFeedback = "Канал #$typed не найден"
            }
        }
    }

    LaunchedEffect(zapFeedback) {
        if (!zapFeedback.isNullOrBlank()) {
            delay(1800L)
            zapFeedback = null
        }
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            delay(50)
            runCatching { searchFieldFocus.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    fun cycleAudioTrack() {
        val tracks = audioTracks
        if (tracks.size <= 1) return
        val curIdx = tracks.indexOfFirst { it.isSelected }.coerceAtLeast(0)
        val next = tracks[(curIdx + 1) % tracks.size]
        val group = exoPlayer.currentTracks.groups.getOrNull(next.groupIndex) ?: return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(next.trackIndex)))
            .build()
    }

    fun cycleSubtitleTrack() {
        val tracks = subtitleTracks
        if (tracks.isEmpty()) return
        val curIdx = tracks.indexOfFirst { it.isSelected }
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (curIdx == tracks.lastIndex) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val next = tracks[curIdx + 1]
            val group = exoPlayer.currentTracks.groups.getOrNull(next.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(next.trackIndex)))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    // Сброс счётчика автореконнекта при ручной смене канала
    LaunchedEffect(currentChannel?.streamUrl) {
        autoReconnectAttempt = 0
        isAutoReconnecting = false
        audioTracks = emptyList()
        subtitleTracks = emptyList()
    }

    // Переключение потока при смене канала или ручном/авто повторе
    LaunchedEffect(currentChannel?.streamUrl, retryTick, isClosing, isLifecyclePaused) {
        if (isClosing || isLifecyclePaused) return@LaunchedEffect
        val channel = currentChannel ?: return@LaunchedEffect
        playbackError = null
        exoPlayer.volume = 1f
        if (IptvPlayerHelpers.shouldResetAudioFocusOnChannelSwitch(quirkProfile.recoverAudioFocusAndBackoffInIptv, autoReconnectAttempt)) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                                .build()
                        )
                        .build()
                    am.requestAudioFocus(req)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                }
                com.example.smarttvtuner.DiagnosticsReporter.breadcrumb("IPTV", "Re-requested AUDIOFOCUS_GAIN for TCL quirk")
            }
        }
        if (!isAutoReconnecting) {
            videoQualityTag = ""
            afrBadgeTag = ""
            detectedVideoFps = 0f
            showOsdBanner = true
            osdTriggerTick++
        }
        isBuffering = true

        val headers = buildMap {
            if (!channel.referrer.isNullOrBlank()) {
                put("Referer", channel.referrer)
            }
        }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(12_000)
            .setUserAgent(
                channel.userAgent?.takeIf { it.isNotBlank() }
                    ?: "Mozilla/5.0 (Linux; Android TV) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36"
            )
            .apply {
                if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
            }

        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
        val mediaItem = MediaItem.fromUri(channel.streamUrl)
        val mediaSource = mediaSourceFactory.createMediaSource(mediaItem)
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Автоскрытие нижнего инфобаннера канала через 4.5 сек
    LaunchedEffect(osdTriggerTick, isGuideOpen) {
        if (!isGuideOpen && showOsdBanner) {
            delay(4500L)
            showOsdBanner = false
        }
    }

    // Управление фокусом между полноэкранным плеером, быстрыми настройками, ошибкой и списком каналов
    // Ключ isLoadingList + channels.firstOrNull()?.id гарантирует возврат фокуса на канал #01 после смены жанра,
    // даже если у старого и нового жанра одинаковое количество каналов (например, по 180).
    LaunchedEffect(isGuideOpen, isQuickControlsOpen, playbackError, selectedCategoryId, isLoadingList, channels.firstOrNull()?.id) {
        delay(60)
        when {
            isQuickControlsOpen -> {
                runCatching { quickControlsFocus.requestFocus() }
            }
            isGuideOpen -> {
                if (!isSearchOpen && !isLoadingList && filteredChannels.isNotEmpty()) {
                    val activeIdx = currentChannel?.let { cur -> filteredChannels.indexOfFirst { it.second.id == cur.id } } ?: -1
                    val targetIdx = if (activeIdx >= 0) activeIdx else 0
                    channelListState.scrollToItem(targetIdx)
                    delay(40)
                    runCatching { firstChannelFocus.requestFocus() }
                }
            }
            playbackError != null -> {
                runCatching { errorNextFocus.requestFocus() }
            }
            else -> {
                runCatching { fullScreenFocus.requestFocus() }
            }
        }
    }

    // Полноэкранный изолированный Dialog: D-Pad фокус никогда не убегает на домашний экран,
    // а TextureView корректно композитится под стеклянными панелями Compose на Amlogic / Android TV.
    Dialog(
        onDismissRequest = {
            if (isGuideOpen && currentChannel != null) {
                isGuideOpen = false
            } else {
                closePlayerSafely()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        LaunchedEffect(dialogView) {
            dialogWindowRef = (dialogView.parent as? DialogWindowProvider)?.window?.also { win ->
                win.volumeControlStream = AudioManager.STREAM_MUSIC
            }
        }

        val audioManager = remember(context) {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { keyEvent ->
                    val code = keyEvent.nativeKeyEvent.keyCode

                    // 1. Кнопка микрофона / голосового поиска в IPTV (работает поверх видео, гида и меню!)
                    val isVoiceKey = code == AndroidKeyEvent.KEYCODE_ASSIST ||
                        code == AndroidKeyEvent.KEYCODE_VOICE_ASSIST ||
                        code == AndroidKeyEvent.KEYCODE_SEARCH
                    if (isVoiceKey) {
                        if (keyEvent.type == KeyEventType.KeyDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                            isClosing = true
                            silenceAndStopPlayer()
                            onVoiceKeyPressed()
                        }
                        return@onPreviewKeyEvent true
                    }

                    // 2. Прямая регулировка громкости в Dialog IPTV (критично для Mi Box 3/4 Android TV 9!)
                    val isVolumeKey = code == AndroidKeyEvent.KEYCODE_VOLUME_UP ||
                        code == AndroidKeyEvent.KEYCODE_VOLUME_DOWN ||
                        code == AndroidKeyEvent.KEYCODE_VOLUME_MUTE
                    if (isVolumeKey) {
                        val am = audioManager
                        if (am != null && !am.isVolumeFixed) {
                            if (keyEvent.type == KeyEventType.KeyDown) {
                                val beforeVol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
                                val maxVol = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
                                when (code) {
                                    AndroidKeyEvent.KEYCODE_VOLUME_UP -> {
                                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                                        val afterVol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
                                        if (beforeVol in 0 until maxVol && afterVol == beforeVol) {
                                            com.example.smarttvtuner.DiagnosticsReporter.recordBehavioralAnomaly(
                                                code = "iptv_volume_up_no_effect",
                                                expectedOutcome = "Увеличение громкости STREAM_MUSIC в IPTV (было $beforeVol из $maxVol)",
                                                actualOutcome = "Громкость STREAM_MUSIC осталась $afterVol после adjustStreamVolume"
                                            )
                                        }
                                    }
                                    AndroidKeyEvent.KEYCODE_VOLUME_DOWN -> {
                                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                                        val afterVol = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
                                        if (beforeVol > 0 && afterVol == beforeVol) {
                                            com.example.smarttvtuner.DiagnosticsReporter.recordBehavioralAnomaly(
                                                code = "iptv_volume_down_no_effect",
                                                expectedOutcome = "Уменьшение громкости STREAM_MUSIC в IPTV (было $beforeVol)",
                                                actualOutcome = "Громкость STREAM_MUSIC осталась $afterVol после adjustStreamVolume"
                                            )
                                        }
                                    }
                                    AndroidKeyEvent.KEYCODE_VOLUME_MUTE -> {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                                        }
                                    }
                                }
                            }
                            return@onPreviewKeyEvent true
                        }
                        return@onPreviewKeyEvent false
                    }

                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (keyEvent.nativeKeyEvent.repeatCount == 0 && code !in setOf(
                            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                        )
                    ) {
                        com.example.smarttvtuner.DiagnosticsReporter.recordKeyTrace(code, "IPTV", "IptvPlayerOverlay")
                    }

                    if (isQuickControlsOpen) {
                        if (code == AndroidKeyEvent.KEYCODE_BACK || code == AndroidKeyEvent.KEYCODE_MENU || code == AndroidKeyEvent.KEYCODE_INFO) {
                            isQuickControlsOpen = false
                            true
                        } else {
                            false
                        }
                    } else if (isGuideOpen) {
                        when {
                            code == AndroidKeyEvent.KEYCODE_BACK -> {
                                if (isSearchOpen) {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    true
                                } else if (currentChannel != null) {
                                    isGuideOpen = false
                                    true
                                } else {
                                    closePlayerSafely()
                                    true
                                }
                            }
                            !isSearchOpen && isChannelListFocused && code == AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                onStepCategory(-1, false)
                                true
                            }
                            !isSearchOpen && isChannelListFocused && code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onStepCategory(+1, false)
                                true
                            }
                            else -> false
                        }
                    } else {
                        val digit = IptvPlayerHelpers.keyCodeToDigit(code)
                        if (digit != null) {
                            zapDigits = if (zapDigits.length >= 3) digit.toString() else zapDigits + digit.toString()
                            return@onPreviewKeyEvent true
                        }
                        when (code) {
                            AndroidKeyEvent.KEYCODE_BACK -> {
                                if (zapDigits.isNotEmpty()) {
                                    zapDigits = ""
                                } else {
                                    closePlayerSafely()
                                }
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER,
                            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (zapDigits.isNotEmpty()) {
                                    val idx = IptvPlayerHelpers.resolveChannelIndexByNumber(channels.size, zapDigits)
                                    val typed = zapDigits
                                    zapDigits = ""
                                    if (idx != null) {
                                        onSelectChannel(channels[idx])
                                        showOsdBanner = true
                                        osdTriggerTick++
                                    } else {
                                        zapFeedback = "Канал #$typed не найден"
                                    }
                                    true
                                } else if (playbackError == null) {
                                    isGuideOpen = true
                                    true
                                } else {
                                    false
                                }
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                onStepCategory(-1, true)
                                showOsdBanner = true
                                osdTriggerTick++
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onStepCategory(+1, true)
                                showOsdBanner = true
                                osdTriggerTick++
                                true
                            }
                            AndroidKeyEvent.KEYCODE_MENU,
                            AndroidKeyEvent.KEYCODE_INFO -> {
                                isQuickControlsOpen = true
                                true
                            }
                            AndroidKeyEvent.KEYCODE_CHANNEL_UP,
                            AndroidKeyEvent.KEYCODE_PAGE_UP,
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                if (playbackError == null) {
                                    onStepChannel(-1)
                                    showOsdBanner = true
                                    osdTriggerTick++
                                    true
                                } else {
                                    false
                                }
                            }
                            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN,
                            AndroidKeyEvent.KEYCODE_PAGE_DOWN,
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                if (playbackError == null) {
                                    onStepChannel(+1)
                                    showOsdBanner = true
                                    osdTriggerTick++
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                }
        ) {
            // 1. Полноэкранный TextureView для Media3 ExoPlayer (не перекрывает Compose-оверлеи!)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(fullScreenFocus)
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            keepScreenOn = true
                            isFocusable = false
                            isFocusableInTouchMode = false
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            exoPlayer.setVideoTextureView(this)
                        }
                    },
                    update = { view ->
                        exoPlayer.setVideoTextureView(view)
                    },
                    onRelease = { view ->
                        exoPlayer.clearVideoTextureView(view)
                    },
                    modifier = when (aspectMode) {
                        IptvAspectMode.FIT -> Modifier
                            .fillMaxSize()
                            .aspectRatio(videoAspectRatio)
                        IptvAspectMode.FILL_16_9 -> Modifier.fillMaxSize()
                        IptvAspectMode.ZOOM_CINEMA -> Modifier
                            .fillMaxSize()
                            .aspectRatio(videoAspectRatio)
                            .graphicsLayer {
                                scaleX = 1.18f
                                scaleY = 1.18f
                            }
                        IptvAspectMode.RATIO_4_3 -> Modifier
                            .fillMaxSize()
                            .aspectRatio(4f / 3f)
                    }
                )
            }

        // 1.5. Верхний правый бейдж ввода номера канала 0–9 (Numeric Zapping)
        if (zapDigits.isNotEmpty() || !zapFeedback.isNullOrBlank()) {
            val zapShape = RoundedCornerShape(16.dp)
            val previewIdx = IptvPlayerHelpers.resolveChannelIndexByNumber(channels.size, zapDigits)
            val previewName = previewIdx?.let { channels[it].name }.orEmpty()
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 36.dp)
                    .clip(zapShape)
                    .background(GlassColors.DrawerBrush)
                    .border(1.dp, GlassColors.TopSpecularBrush, zapShape)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (zapDigits.isNotEmpty()) "📺 #$zapDigits" else zapFeedback.orEmpty(),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (previewName.isNotBlank()) {
                        Text(
                            text = previewName,
                            color = GlassColors.BorderFocused,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. Индикатор буферизации / автопереподключения по центру
        if ((isBuffering || isAutoReconnecting) && playbackError == null && !isGuideOpen && !isQuickControlsOpen) {
            val pillShape = RoundedCornerShape(999.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(pillShape)
                    .background(GlassColors.OverlayBrush)
                    .border(1.dp, GlassColors.TopSpecularBrush, pillShape)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(
                    text = if (isAutoReconnecting) {
                        "🔄 Переподключение «${currentChannel?.name.orEmpty()}» ($autoReconnectAttempt/3)..."
                    } else {
                        "⏳ Загрузка потока «${currentChannel?.name.orEmpty()}»..."
                    },
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 3. Карточка ошибки потока с мгновенным переходом к следующему каналу
        if (playbackError != null && !isGuideOpen) {
            val errShape = RoundedCornerShape(20.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(460.dp)
                    .clip(errShape)
                    .background(GlassColors.OverlayBrush)
                    .border(1.dp, GlassColors.BorderSubtle, errShape)
                    .padding(24.dp)
            ) {
                Text(
                    text = "📡 ${currentChannel?.name ?: "IPTV"}",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = playbackError.orEmpty(),
                    color = Color(0xFFFCA5A5),
                    fontSize = 14.sp
                )
                if (autoSkipSecondsLeft > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "⏭ Автопереключение на следующий канал через $autoSkipSecondsLeft с...",
                        color = GlassColors.BorderFocused,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IptvGlassButton(
                        text = "⏭ Следующий",
                        isAccent = true,
                        onClick = {
                            consecutiveAutoSkips = 0
                            onStepChannel(+1)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(errorNextFocus)
                    )
                    IptvGlassButton(
                        text = "📋 Каналы",
                        onClick = { isGuideOpen = true },
                        modifier = Modifier.weight(1f)
                    )
                    IptvGlassButton(
                        text = "🔄 Повтор",
                        onClick = {
                            consecutiveAutoSkips = 0
                            retryTick++
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Нижний стеклянный OSD-баннер текущего канала
        AnimatedVisibility(
            visible = showOsdBanner && !isGuideOpen && currentChannel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 36.dp, vertical = 26.dp)
        ) {
            val ch = currentChannel
            if (ch != null) {
                val chIndex = channels.indexOfFirst { it.id == ch.id }
                val isFav = ch.id in favoriteIds
                val bannerShape = RoundedCornerShape(20.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(bannerShape)
                        .background(GlassColors.DrawerBrush)
                        .border(1.dp, GlassColors.TopSpecularBrush, bannerShape)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    // Логотип канала (с даунсэмплингом 96×96)
                    ChannelLogoBox(logoUrl = ch.logoUrl, fallbackText = ch.name, sizeDp = 50)
                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (chIndex >= 0) {
                                Text(
                                    text = "${(chIndex + 1).toString().padStart(2, '0')}  ",
                                    color = GlassColors.BorderFocused,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = ch.name,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isFav) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = "★", color = Color(0xFFFBBF24), fontSize = 18.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xCCDC2626))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (videoQualityTag.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x3838BDF8))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = videoQualityTag,
                                        color = Color(0xFFBAE6FD),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (afrBadgeTag.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x3810B981))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = afrBadgeTag,
                                        color = Color(0xFFA7F3D0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (aspectMode.badge.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x38A855F7))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = aspectMode.badge,
                                        color = Color(0xFFE9D5FF),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = ch.group,
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                        val currentEpg = epgMap[ch.id]
                        if (currentEpg != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${currentEpg.currentTimeRange} · ${currentEpg.currentTitle}",
                                    color = Color(0xFFE0F2FE),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (currentEpg.nextTitle.isNotBlank()) {
                                    Text(
                                        text = "Далее: ${currentEpg.nextTitle}",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0x33FFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(currentEpg.progressFraction.coerceIn(0.03f, 1f))
                                        .fillMaxHeight()
                                        .background(GlassColors.AccentCyan)
                                )
                            }
                        }
                    }

                    val activeGenreLabel = categories.firstOrNull { it.id == selectedCategoryId }?.label.orEmpty()
                    Column(horizontalAlignment = Alignment.End) {
                        if (activeGenreLabel.isNotBlank()) {
                            Text(
                                text = "◀  $activeGenreLabel  ▶",
                                color = GlassColors.BorderFocused,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                        Text(
                            text = "◀▶: Жанр · ▲▼: Канал · OK: Список · MENU: Настройки",
                            color = GlassColors.TextDim,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // 5. Левая стеклянная панель списка каналов и автообновляемых категорий
        AnimatedVisibility(
            visible = isGuideOpen,
            enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(452.dp)
                .padding(start = 24.dp, top = 22.dp, bottom = 22.dp)
        ) {
            val drawerShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(drawerShape)
                    .background(GlassColors.DrawerBrush)
                    .border(1.dp, GlassColors.TopSpecularBrush, drawerShape)
                    .padding(16.dp)
            ) {
                // Шапка панели каналов (без переноса заголовка)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "SmartTV IPTV",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (isLoadingList) "Обновление..." else "${channels.size} каналов · ◀▶ жанр",
                        color = GlassColors.TextDim,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IptvMiniIconButton(
                        text = if (isSearchOpen) "Поиск ✓" else "Поиск",
                        onClick = {
                            isSearchOpen = !isSearchOpen
                            if (!isSearchOpen) searchQuery = ""
                        }
                    )
                    IptvMiniIconButton(
                        text = "Эфир",
                        onClick = {
                            isGuideOpen = false
                            isQuickControlsOpen = true
                        }
                    )
                    IptvMiniIconButton(
                        text = if (afrEnabled) "AFR ✓" else "AFR",
                        onClick = onToggleAfr
                    )
                    IptvMiniIconButton(
                        text = "Обнов.",
                        onClick = onRefreshCurrentCategory
                    )
                    IptvMiniIconButton(
                        text = "M3U",
                        onClick = {
                            isClosing = true
                            silenceAndStopPlayer()
                            onOpenQrPlaylistSetup()
                        }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IptvMiniIconButton(
                        text = "✕",
                        onClick = { closePlayerSafely() }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Горизонтальная полка категорий плейлистов
                LazyRow(
                    state = categoryListState,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                ) {
                    itemsIndexed(
                        items = categories,
                        key = { _, tab -> tab.id },
                        contentType = { _, _ -> "iptv_cat_tab" }
                    ) { _, tab ->
                        val selected = tab.id == selectedCategoryId
                        IptvCategoryChip(
                            label = tab.label,
                            isSelected = selected,
                            onClick = { onSelectCategory(tab.id) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Быстрый D-Pad поиск каналов по названию, группе или номеру
                if (isSearchOpen) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(GlassColors.IdleRowFill)
                                .border(1.5.dp, GlassColors.BorderFocused, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Поиск канала (название, спорт, номер)...",
                                    color = GlassColors.TextSecondary,
                                    fontSize = 13.5.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                cursorBrush = SolidColor(GlassColors.AccentCyan),
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        keyboardController?.hide()
                                        runCatching { firstChannelFocus.requestFocus() }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFieldFocus)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown &&
                                            ev.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN
                                        ) {
                                            keyboardController?.hide()
                                            runCatching { firstChannelFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IptvMiniIconButton(
                                text = "✕",
                                onClick = { searchQuery = "" }
                            )
                        }
                    }
                    Text(
                        text = "Найдено: ${filteredChannels.size} из ${channels.size}",
                        color = GlassColors.TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage,
                        color = Color(0xFFFDE68A),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                // Список телеканалов категории
                if (isLoadingList && channels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⏳ Загружаю свежий список каналов...",
                            color = GlassColors.TextMuted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (filteredChannels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "По запросу «$searchQuery» ничего не найдено" else "Список пуст",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            IptvGlassButton(
                                text = if (searchQuery.isNotBlank()) "✕ Сбросить поиск" else "🔄 Обновить плейлист",
                                isAccent = true,
                                onClick = {
                                    if (searchQuery.isNotBlank()) {
                                        searchQuery = ""
                                    } else {
                                        onRefreshCurrentCategory()
                                    }
                                },
                                modifier = Modifier.focusRequester(firstChannelFocus)
                            )
                        }
                    }
                } else {
                    val hasCurrentInList = currentChannel != null && filteredChannels.any { it.second.id == currentChannel.id }
                    LazyColumn(
                        state = channelListState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onFocusChanged { isChannelListFocused = it.hasFocus }
                            .focusGroup()
                    ) {
                        itemsIndexed(
                            items = filteredChannels,
                            key = { _, (_, ch) -> ch.id },
                            contentType = { _, _ -> "iptv_channel_row" }
                        ) { listIdx, (origNumber, channel) ->
                            val isPlaying = currentChannel?.id == channel.id
                            val isFav = channel.id in favoriteIds
                            val isFocusAnchor = if (searchQuery.isBlank() && hasCurrentInList) {
                                isPlaying
                            } else {
                                listIdx == 0
                            }
                            IptvChannelRow(
                                number = origNumber,
                                channel = channel,
                                epg = epgMap[channel.id],
                                isPlaying = isPlaying,
                                isFavorite = isFav,
                                onClick = {
                                    onSelectChannel(channel)
                                    isGuideOpen = false
                                    isSearchOpen = false
                                    searchQuery = ""
                                },
                                onLongClick = { onToggleFavorite(channel) },
                                modifier = if (isFocusAnchor) {
                                    Modifier.focusRequester(firstChannelFocus)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Быстрая панель настроек потока (Масштаб, Аудиодорожка, Субтитры, AFR) — по кнопке MENU/INFO или ⚙
        AnimatedVisibility(
            visible = isQuickControlsOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 32.dp)
        ) {
            val ctrlShape = RoundedCornerShape(20.dp)
            val activeAudio = audioTracks.firstOrNull { it.isSelected }?.label
                ?: if (audioTracks.isEmpty()) "По умолчанию" else audioTracks.first().label
            val activeSub = subtitleTracks.firstOrNull { it.isSelected }?.label ?: "Выкл"
            val chNow = currentChannel
            val isFavNow = chNow != null && chNow.id in favoriteIds

            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .width(380.dp)
                    .clip(ctrlShape)
                    .background(GlassColors.DrawerBrush)
                    .border(1.dp, GlassColors.TopSpecularBrush, ctrlShape)
                    .padding(18.dp)
            ) {
                Text(
                    text = "⚙ Настройки эфира",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                IptvGlassButton(
                    text = "📐 Масштаб: ${aspectMode.labelRu}",
                    isAccent = true,
                    onClick = {
                        aspectMode = aspectMode.next()
                        showOsdBanner = true
                        osdTriggerTick++
                    },
                    modifier = Modifier.focusRequester(quickControlsFocus)
                )
                IptvGlassButton(
                    text = if (audioTracks.size > 1) {
                        "🔊 Аудио (${audioTracks.size}): $activeAudio"
                    } else {
                        "🔊 Аудио: $activeAudio"
                    },
                    onClick = { cycleAudioTrack() }
                )
                IptvGlassButton(
                    text = if (subtitleTracks.isNotEmpty()) {
                        "💬 Субтитры (${subtitleTracks.size}): $activeSub"
                    } else {
                        "💬 Субтитры: нет в потоке"
                    },
                    onClick = { cycleSubtitleTrack() }
                )
                IptvGlassButton(
                    text = if (afrEnabled) "🎞️ Автофреймрейт (AFR): ВКЛ" else "🎞️ Автофреймрейт (AFR): ВЫКЛ",
                    onClick = onToggleAfr
                )
                if (chNow != null) {
                    IptvGlassButton(
                        text = if (isFavNow) "★ Убрать из избранного" else "☆ Добавить в избранное",
                        onClick = { onToggleFavorite(chNow) }
                    )
                }
                IptvGlassButton(
                    text = "📋 Список каналов и поиск",
                    onClick = {
                        isQuickControlsOpen = false
                        isGuideOpen = true
                    }
                )
                IptvGlassButton(
                    text = "ЗАКРЫТЬ (BACK)",
                    onClick = { isQuickControlsOpen = false }
                )
            }
        }
        }
    }
}

@Composable
private fun ChannelLogoBox(
    logoUrl: String?,
    fallbackText: String,
    sizeDp: Int
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(10.dp)
    val imageRequest = remember(logoUrl) {
        if (!logoUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(logoUrl)
                .size(Size(96, 96))
                .crossfade(180)
                .allowHardware(true)
                .build()
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(Color(0x28FFFFFF))
            .border(1.dp, Color(0x33FFFFFF), shape),
        contentAlignment = Alignment.Center
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = fallbackText,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            )
        } else {
            Text(
                text = fallbackText.take(2).uppercase(),
                color = GlassColors.BorderFocused,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IptvCategoryChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(999.dp)
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) GlassColors.SelectedRowFill else GlassColors.IdleRowFill,
            focusedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isSelected) GlassColors.BorderFocused else Color.Transparent),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent), shape = shape)
        ),
        modifier = Modifier.onFocusChanged { isFocused = it.isFocused }
    ) {
        Text(
            text = label,
            color = if (isFocused) GlassColors.FocusPillContent else Color.White,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IptvChannelRow(
    number: Int,
    channel: IptvChannel,
    epg: IptvEpgNowNext?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    var isFocused by remember { mutableStateOf(false) }
    val primaryInk = if (isFocused) GlassColors.FocusPillContent else Color.White
    val secondaryInk = if (isFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPlaying) GlassColors.SelectedRowFill else GlassColors.IdleRowFill,
            focusedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isPlaying) GlassColors.BorderFocused else Color.Transparent),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent), shape = shape)
        ),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = number.toString().padStart(2, '0'),
                color = if (isFocused) GlassColors.FocusPillSubtitle else if (isPlaying) GlassColors.BorderFocused else GlassColors.TextDim,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(26.dp)
            )
            ChannelLogoBox(logoUrl = channel.logoUrl, fallbackText = channel.name, sizeDp = 36)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = primaryInk,
                    fontSize = 14.5.sp,
                    fontWeight = if (isPlaying || isFocused) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (epg != null) {
                        "${epg.currentTimeRange} · ${epg.currentTitle}"
                    } else {
                        channel.group
                    },
                    color = secondaryInk,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (epg != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isFocused) Color(0x33000000) else Color(0x2AFFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(epg.progressFraction.coerceIn(0.04f, 1f))
                                .fillMaxHeight()
                                .background(if (isFocused) GlassColors.FocusPillContent else GlassColors.BorderFocused)
                        )
                    }
                }
            }
            if (isFavorite) {
                Text(
                    text = "★",
                    color = Color(0xFFFBBF24),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCCDC2626))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "LIVE",
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IptvMiniIconButton(
    text: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(999.dp)
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassColors.SecondaryPillFill,
            focusedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(0.dp, Color.Transparent), shape = shape),
            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent), shape = shape)
        ),
        modifier = Modifier.onFocusChanged { isFocused = it.isFocused }
    ) {
        Text(
            text = text,
            color = if (isFocused) GlassColors.FocusPillContent else Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun IptvGlassButton(
    text: String,
    isAccent: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isAccent) GlassColors.SelectedRowFill else GlassColors.IdleRowFill,
            focusedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isAccent) GlassColors.BorderSubtle else Color.Transparent),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent), shape = shape)
        ),
        modifier = modifier.onFocusChanged { isFocused = it.isFocused }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = if (isFocused) GlassColors.FocusPillContent else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

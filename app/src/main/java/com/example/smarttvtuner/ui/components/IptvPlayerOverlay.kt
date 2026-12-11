package com.example.smarttvtuner.ui.components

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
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
    onRefreshCurrentCategory: () -> Unit,
    onSelectChannel: (IptvChannel) -> Unit,
    onStepChannel: (Int) -> Unit,
    onToggleFavorite: (IptvChannel) -> Unit,
    onOpenQrPlaylistSetup: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val afrManager = remember(context) { AfrManager(context.applicationContext) }
    var dialogWindowRef by remember { mutableStateOf<Window?>(null) }

    var isGuideOpen by remember { mutableStateOf(true) }
    var showOsdBanner by remember { mutableStateOf(true) }
    var osdTriggerTick by remember { mutableIntStateOf(0) }
    var retryTick by remember { mutableIntStateOf(0) }

    var isBuffering by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var videoQualityTag by remember { mutableStateOf("") }
    var afrBadgeTag by remember { mutableStateOf("") }
    var detectedVideoFps by remember { mutableFloatStateOf(0f) }
    var detectedVideoWidth by remember { mutableIntStateOf(0) }
    var detectedVideoHeight by remember { mutableIntStateOf(0) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }

    val fullScreenFocus = remember { FocusRequester() }
    val firstChannelFocus = remember { FocusRequester() }
    val errorNextFocus = remember { FocusRequester() }
    val channelListState = rememberLazyListState()
    val categoryListState = rememberLazyListState()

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

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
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

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playbackError = null
                    val fps = extractSelectedVideoFps(exoPlayer.currentTracks)
                    if (fps > 1f) detectedVideoFps = fps
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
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
            afrManager.restoreDefaultDisplayMode(dialogWindowRef)
            exoPlayer.removeListener(listener)
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    // Переключение потока при смене канала или ручном повторе
    LaunchedEffect(currentChannel?.streamUrl, retryTick) {
        val channel = currentChannel ?: return@LaunchedEffect
        playbackError = null
        videoQualityTag = ""
        afrBadgeTag = ""
        detectedVideoFps = 0f
        isBuffering = true
        showOsdBanner = true
        osdTriggerTick++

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

    // Управление фокусом между полноэкранным плеером, ошибкой и списком каналов
    LaunchedEffect(isGuideOpen, playbackError, channels.size) {
        delay(60)
        when {
            isGuideOpen -> {
                val activeIdx = currentChannel?.let { cur -> channels.indexOfFirst { it.id == cur.id } } ?: -1
                if (activeIdx >= 0) {
                    channelListState.scrollToItem(activeIdx)
                    delay(40)
                }
                runCatching { firstChannelFocus.requestFocus() }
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
                onClose()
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
            dialogWindowRef = (dialogView.parent as? DialogWindowProvider)?.window
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val code = keyEvent.nativeKeyEvent.keyCode

                    if (isGuideOpen) {
                        if (code == AndroidKeyEvent.KEYCODE_BACK) {
                            if (currentChannel != null) {
                                isGuideOpen = false
                                true
                            } else {
                                onClose()
                                true
                            }
                        } else {
                            false
                        }
                    } else {
                        when (code) {
                            AndroidKeyEvent.KEYCODE_BACK -> {
                                onClose()
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER,
                            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (playbackError == null) {
                                    isGuideOpen = true
                                    true
                                } else {
                                    false
                                }
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                            AndroidKeyEvent.KEYCODE_MENU -> {
                                isGuideOpen = true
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
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                if (playbackError == null && currentChannel != null) {
                                    onToggleFavorite(currentChannel)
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
                    modifier = Modifier
                        .fillMaxSize()
                        .aspectRatio(videoAspectRatio)
                )
            }

        // 2. Индикатор буферизации по центру
        if (isBuffering && playbackError == null && !isGuideOpen) {
            val pillShape = RoundedCornerShape(16.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(pillShape)
                    .background(Color(0xCC0A1120))
                    .border(1.dp, GlassColors.BorderSubtle, pillShape)
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "⏳ Загрузка потока «${currentChannel?.name.orEmpty()}»...",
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
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IptvGlassButton(
                        text = "⏭ Следующий",
                        isAccent = true,
                        onClick = { onStepChannel(+1) },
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
                        onClick = { retryTick++ },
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
                val bannerShape = RoundedCornerShape(18.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(bannerShape)
                        .background(Color(0xD60A1324))
                        .border(1.dp, GlassColors.BorderSubtle, bannerShape)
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

                    Text(
                        text = "OK: Каналы  ·  ↑↓: Канал  ·  →: ★",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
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
            val drawerShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(drawerShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xEB0B1325), Color(0xF0070D1A))
                        )
                    )
                    .border(1.dp, GlassColors.BorderSubtle, drawerShape)
                    .padding(16.dp)
            ) {
                // Шапка панели каналов
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📺 SmartTV IPTV",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isLoadingList) {
                                "Обновляю списки каналов..."
                            } else {
                                "Каналов: ${channels.size} · автообновление"
                            },
                            color = Color(0xFF93C5FD),
                            fontSize = 12.sp
                        )
                    }
                    IptvMiniIconButton(
                        text = if (afrEnabled) "AFR ✓" else "AFR",
                        onClick = onToggleAfr
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IptvMiniIconButton(
                        text = "🔄",
                        onClick = onRefreshCurrentCategory
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IptvMiniIconButton(
                        text = "📱 M3U",
                        onClick = onOpenQrPlaylistSetup
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IptvMiniIconButton(
                        text = "✕",
                        onClick = onClose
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

                Spacer(modifier = Modifier.height(10.dp))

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
                            color = Color(0xFFBAE6FD),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (channels.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Список пуст",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            IptvGlassButton(
                                text = "🔄 Обновить плейлист",
                                isAccent = true,
                                onClick = onRefreshCurrentCategory,
                                modifier = Modifier.focusRequester(firstChannelFocus)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = channelListState,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusGroup()
                    ) {
                        itemsIndexed(
                            items = channels,
                            key = { _, ch -> ch.id },
                            contentType = { _, _ -> "iptv_channel_row" }
                        ) { index, channel ->
                            val isPlaying = currentChannel?.id == channel.id
                            val isFav = channel.id in favoriteIds
                            val isFocusAnchor = if (currentChannel != null) isPlaying else index == 0
                            IptvChannelRow(
                                number = index + 1,
                                channel = channel,
                                epg = epgMap[channel.id],
                                isPlaying = isPlaying,
                                isFavorite = isFav,
                                onClick = {
                                    onSelectChannel(channel)
                                    isGuideOpen = false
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
                color = Color(0xFFBAE6FD),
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
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected) Color(0x660EA5E9) else Color(0x1EFFFFFF),
            focusedContainerColor = Color(0xCC0284C7),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isSelected) GlassColors.BorderFocused else Color(0x2AFFFFFF)),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape)
        )
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.5.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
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
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isPlaying) Color(0x450EA5E9) else Color(0x18FFFFFF),
            focusedContainerColor = Color(0x991D4ED8),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isPlaying) GlassColors.BorderFocused else Color(0x22FFFFFF)),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = number.toString().padStart(2, '0'),
                color = if (isPlaying) Color(0xFF7DD3FC) else Color(0xFF94A3B8),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(26.dp)
            )
            ChannelLogoBox(logoUrl = channel.logoUrl, fallbackText = channel.name, sizeDp = 36)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = Color.White,
                    fontSize = 14.5.sp,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (epg != null) {
                        "${epg.currentTimeRange} · ${epg.currentTitle}"
                    } else {
                        channel.group
                    },
                    color = if (epg != null) Color(0xFFBAE6FD) else Color(0xFF94A3B8),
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
                            .background(Color(0x2AFFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(epg.progressFraction.coerceIn(0.04f, 1f))
                                .fillMaxHeight()
                                .background(GlassColors.AccentCyan)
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
    val shape = RoundedCornerShape(9.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x22FFFFFF),
            focusedContainerColor = Color(0xAA0284C7),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x2EFFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape)
        )
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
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
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isAccent) Color(0x660EA5E9) else Color(0x24FFFFFF),
            focusedContainerColor = Color(0xCC0284C7),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isAccent) GlassColors.BorderFocused else Color(0x30FFFFFF)),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape)
        ),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

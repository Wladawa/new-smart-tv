package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.DesktopPersonalizationConfig
import com.example.smarttvtuner.model.FocusTargetEvent
import com.example.smarttvtuner.model.LampaGenreTab
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.ShelfType
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.model.WatchHistoryItem
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ShelvesDrawer(
    favorites: List<TvAppItem>,
    lampaGenres: List<LampaGenreTab>,
    lampaSelectedGenreId: String,
    lampaRecommendations: List<MovieSearchResult>,
    lampaRecsLoading: Boolean,
    watchHistory: List<WatchHistoryItem>,
    continueWatching: List<WatchHistoryItem>,
    mediaApps: List<TvAppItem>,
    allApps: List<TvAppItem>,
    personalization: DesktopPersonalizationConfig = DesktopPersonalizationConfig(),
    isExpanded: Boolean,
    focusTargetEvent: FocusTargetEvent?,
    favoritesFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    onConsumeFocusEvent: () -> Unit,
    onExpandChange: (Boolean) -> Unit,
    onAppClick: (TvAppItem) -> Unit,
    onAppLongClick: (TvAppItem, ShelfType, Int) -> Unit,
    onCycleLampaGenreLeft: () -> Unit,
    onLampaRecClick: (MovieSearchResult) -> Unit,
    onLampaRecLongClick: (MovieSearchResult) -> Unit,
    onHistoryItemClick: (WatchHistoryItem) -> Unit,
    onHistoryItemLongClick: (WatchHistoryItem) -> Unit,
    onContinueItemClick: (WatchHistoryItem) -> Unit,
    onContinueItemLongClick: (WatchHistoryItem) -> Unit,
    onOpenMovieSearch: () -> Unit,
    onHintChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val recsFocusRequester = remember { FocusRequester() }
    val historyFocusRequester = remember { FocusRequester() }
    val continueFocusRequester = remember { FocusRequester() }
    val mediaFocusRequester = remember { FocusRequester() }
    val allAppsFocusRequester = remember { FocusRequester() }

    val favListState = rememberLazyListState()
    val recsListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val continueListState = rememberLazyListState()
    val mediaListState = rememberLazyListState()
    val allGridState = rememberLazyGridState()

    val favItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val recsItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val historyItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val continueItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val mediaItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val allItemRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val emptyRecsRequester = remember { FocusRequester() }
    val genreTileRequester = remember { FocusRequester() }
    val emptyHistoryRequester = remember { FocusRequester() }
    val emptyContinueRequester = remember { FocusRequester() }

    var recsSectionY by remember { mutableIntStateOf(0) }
    var historySectionY by remember { mutableIntStateOf(0) }
    var continueSectionY by remember { mutableIntStateOf(0) }
    var mediaSectionY by remember { mutableIntStateOf(0) }
    var allSectionY by remember { mutableIntStateOf(0) }
    var lowerViewportHeightPx by remember { mutableIntStateOf(0) }
    var lowerContentHeightPx by remember { mutableIntStateOf(0) }

    val visibleLowerShelves = remember(personalization) { personalization.visibleLowerShelves() }
    val firstLowerShelf = visibleLowerShelves.first()

    fun requesterForShelf(shelf: ShelfType): FocusRequester = when (shelf) {
        ShelfType.RECOMMENDATIONS -> recsFocusRequester
        ShelfType.HISTORY -> historyFocusRequester
        ShelfType.CONTINUE_WATCHING -> continueFocusRequester
        ShelfType.MEDIA -> mediaFocusRequester
        ShelfType.ALL -> allAppsFocusRequester
        ShelfType.FAVORITES -> favoritesFocusRequester
    }

    var activeLowerShelf by remember { mutableStateOf(firstLowerShelf) }
    var genreSwitchTick by remember { mutableIntStateOf(0) }

    val maxLowerOffsetPx = (lowerContentHeightPx - lowerViewportHeightPx).coerceAtLeast(0)
    val targetLowerOffsetPx = when (activeLowerShelf) {
        ShelfType.FAVORITES -> 0
        ShelfType.RECOMMENDATIONS -> if (personalization.showRecommendationsShelf) recsSectionY else 0
        ShelfType.HISTORY -> if (personalization.showHistoryShelf) historySectionY else 0
        ShelfType.CONTINUE_WATCHING -> if (personalization.showContinueWatchingShelf) continueSectionY else 0
        ShelfType.MEDIA -> if (personalization.showMediaShelf) mediaSectionY else 0
        ShelfType.ALL -> allSectionY.coerceAtLeast(maxLowerOffsetPx)
    }.coerceIn(0, maxLowerOffsetPx)

    // GPU-анимация смены полки без рекомпозиции с адаптивной длительностью под железо устройства:
    // читаем State<Float> строго внутри лямбды graphicsLayer (0 рекомпозиций за всю анимацию!)
    val drawerContext = androidx.compose.ui.platform.LocalContext.current
    val shelfAnimMs = remember(drawerContext) {
        com.example.smarttvtuner.TvPlatformDetector.detect(drawerContext.applicationContext).tuning.shelfAnimDurationMs
    }
    val animatedLowerOffsetState = animateFloatAsState(
        targetValue = if (isExpanded) targetLowerOffsetPx.toFloat() else 0f,
        animationSpec = tween(durationMillis = shelfAnimMs),
        label = "lower_shelf_offset"
    )

    // Очищаем карту FocusRequester при смене жанра LAMPA, чтобы не копить утечку в ОЗУ
    LaunchedEffect(lampaSelectedGenreId) {
        val prefix = "rec_${lampaSelectedGenreId}_"
        recsItemRequesters.keys.removeAll { !it.startsWith(prefix) }
    }

    val shelfTitleStyle = remember {
        TextStyle(
            color = Color(0xFFE0F2FE),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            shadow = GlassColors.ReadableTextShadow
        )
    }

    fun selectLowerShelf(shelf: ShelfType) {
        if (activeLowerShelf != shelf) {
            activeLowerShelf = shelf
        }
        onHintChange(
            when (shelf) {
                ShelfType.FAVORITES -> "OK — открыть  ·  Долгое OK — переместить или скрыть  ·  ▼ — фильмы и приложения"
                ShelfType.RECOMMENDATIONS -> "OK — открыть фильм  ·  Долгое OK — выбрать кинотеатр  ·  Первая плитка «Жанр» — сменить"
                ShelfType.HISTORY -> "OK — продолжить  ·  Долгое OK — выбрать другой плеер или убрать"
                ShelfType.CONTINUE_WATCHING -> "OK — следующая серия  ·  Долгое OK — управление сериалом"
                ShelfType.MEDIA -> "OK — открыть кинотеатр  ·  Долгое OK — закрепить в Избранное"
                ShelfType.ALL -> "OK — запустить  ·  Долгое OK — Избранное, скрыть или удалить"
            }
        )
    }

    fun triggerGenreCycleLeft() {
        genreSwitchTick++
        onCycleLampaGenreLeft()
    }

    // Сброс активной нижней полки при сворачивании шторки или скрытии текущей полки
    LaunchedEffect(isExpanded, firstLowerShelf, visibleLowerShelves) {
        if (!isExpanded || activeLowerShelf !in visibleLowerShelves) {
            activeLowerShelf = firstLowerShelf
        }
    }

    // Удержание фокуса на первом постере рекомендаций при смене жанра кнопкой ◀
    LaunchedEffect(
        genreSwitchTick,
        lampaSelectedGenreId,
        lampaRecommendations.firstOrNull()?.tmdbId,
        lampaRecsLoading
    ) {
        if (genreSwitchTick > 0 && isExpanded && activeLowerShelf == ShelfType.RECOMMENDATIONS) {
            recsListState.scrollToItem(0)
            delay(45)
            if (lampaRecommendations.isNotEmpty()) {
                runCatching { genreTileRequester.requestFocus() }
                    .onFailure { runCatching { recsFocusRequester.requestFocus() } }
            } else {
                runCatching { emptyRecsRequester.requestFocus() }
                    .onFailure { runCatching { recsFocusRequester.requestFocus() } }
            }
        }
    }

    // Восстановление фокуса на конкретную полку/карточку
    LaunchedEffect(
        focusTargetEvent?.id,
        favorites.size,
        lampaRecommendations.size,
        watchHistory.size,
        continueWatching.size,
        mediaApps.size,
        allApps.size,
        isExpanded
    ) {
        val event = focusTargetEvent ?: return@LaunchedEffect
        delay(60)
        when (event.shelf) {
            ShelfType.FAVORITES -> {
                val idx = event.packageName?.let { pkg -> favorites.indexOfFirst { it.packageName == pkg } } ?: -1
                if (idx >= 0) {
                    favListState.scrollToItem(idx)
                    delay(40)
                    runCatching { favItemRequesters[event.packageName]?.requestFocus() }
                        .onFailure { runCatching { favoritesFocusRequester.requestFocus() } }
                } else {
                    val firstPkg = favorites.firstOrNull()?.packageName
                    if (firstPkg != null) {
                        runCatching { favItemRequesters[firstPkg]?.requestFocus() }
                            .onFailure { runCatching { favoritesFocusRequester.requestFocus() } }
                    }
                }
            }

            ShelfType.RECOMMENDATIONS -> {
                if (isExpanded) {
                    activeLowerShelf = ShelfType.RECOMMENDATIONS
                    val firstMovie = lampaRecommendations.firstOrNull()
                    if (firstMovie != null) {
                        recsListState.scrollToItem(0)
                        delay(40)
                        val key = "rec_${lampaSelectedGenreId}_${firstMovie.mediaType}_${firstMovie.tmdbId}"
                        runCatching { recsItemRequesters[key]?.requestFocus() }
                            .onFailure { runCatching { recsFocusRequester.requestFocus() } }
                    } else {
                        runCatching { emptyRecsRequester.requestFocus() }
                            .onFailure { runCatching { recsFocusRequester.requestFocus() } }
                    }
                }
            }

            ShelfType.HISTORY -> {
                if (isExpanded) {
                    activeLowerShelf = ShelfType.HISTORY
                    val firstId = watchHistory.firstOrNull()?.id
                    if (firstId != null) {
                        historyListState.scrollToItem(0)
                        delay(40)
                        runCatching { historyItemRequesters[firstId]?.requestFocus() }
                            .onFailure { runCatching { historyFocusRequester.requestFocus() } }
                    } else {
                        runCatching { emptyHistoryRequester.requestFocus() }
                            .onFailure { runCatching { historyFocusRequester.requestFocus() } }
                    }
                }
            }

            ShelfType.CONTINUE_WATCHING -> {
                if (isExpanded) {
                    activeLowerShelf = ShelfType.CONTINUE_WATCHING
                    val firstId = continueWatching.firstOrNull()?.id
                    if (firstId != null) {
                        continueListState.scrollToItem(0)
                        delay(40)
                        runCatching { continueItemRequesters[firstId]?.requestFocus() }
                            .onFailure { runCatching { continueFocusRequester.requestFocus() } }
                    } else {
                        runCatching { emptyContinueRequester.requestFocus() }
                            .onFailure { runCatching { continueFocusRequester.requestFocus() } }
                    }
                }
            }

            ShelfType.MEDIA -> {
                if (isExpanded) {
                    activeLowerShelf = ShelfType.MEDIA
                    val idx = event.packageName?.let { pkg -> mediaApps.indexOfFirst { it.packageName == pkg } } ?: -1
                    if (idx >= 0) {
                        mediaListState.scrollToItem(idx)
                        delay(40)
                        runCatching { mediaItemRequesters[event.packageName]?.requestFocus() }
                            .onFailure { runCatching { mediaFocusRequester.requestFocus() } }
                    } else {
                        val firstPkg = mediaApps.firstOrNull()?.packageName
                        if (firstPkg != null) {
                            runCatching { mediaItemRequesters[firstPkg]?.requestFocus() }
                                .onFailure { runCatching { mediaFocusRequester.requestFocus() } }
                        }
                    }
                }
            }

            ShelfType.ALL -> {
                if (isExpanded) {
                    activeLowerShelf = ShelfType.ALL
                    val idx = event.packageName?.let { pkg -> allApps.indexOfFirst { it.packageName == pkg } } ?: -1
                    if (idx >= 0) {
                        allGridState.scrollToItem(idx)
                        delay(40)
                        runCatching { allItemRequesters[event.packageName]?.requestFocus() }
                            .onFailure { runCatching { allAppsFocusRequester.requestFocus() } }
                    } else {
                        val firstPkg = allApps.firstOrNull()?.packageName
                        if (firstPkg != null) {
                            runCatching { allItemRequesters[firstPkg]?.requestFocus() }
                                .onFailure { runCatching { allAppsFocusRequester.requestFocus() } }
                        }
                    }
                }
            }
        }
        onConsumeFocusEvent()
    }

    // Первичный фокус на Избранное после загрузки приложений
    var initialFocusGranted by remember { mutableStateOf(false) }
    LaunchedEffect(favorites.isNotEmpty()) {
        if (favorites.isNotEmpty() && !initialFocusGranted) {
            initialFocusGranted = true
            delay(80)
            val firstPkg = favorites.firstOrNull()?.packageName
            if (firstPkg != null) {
                runCatching { favItemRequesters[firstPkg]?.requestFocus() }
            }
        }
    }

    // Прозрачный контейнер без тёмной подложки — полки парят поверх HD-обоев
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        // 1. Закреплённая полка «ИЗБРАННОЕ» (заголовок над плитками, как на Apple TV / Google TV)
        Text(
            text = "ИЗБРАННОЕ",
            style = shelfTitleStyle,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        val favRowHeight = (personalization.tileSizeMode.favHeightDp + 30).dp
        LazyRow(
            state = favListState,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(favRowHeight)
                .focusRequester(favoritesFocusRequester)
                .focusRestorer()
                .focusGroup()
                .focusProperties {
                    up = topBarFocusRequester
                    if (isExpanded) {
                        down = requesterForShelf(firstLowerShelf)
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (
                        keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN &&
                        !isExpanded
                    ) {
                        onExpandChange(true)
                        true
                    } else {
                        false
                    }
                }
        ) {
            itemsIndexed(
                items = favorites,
                key = { _, item -> item.packageName },
                contentType = { _, _ -> "fav_app_tile" }
            ) { index, item ->
                val itemRequester = favItemRequesters.getOrPut(item.packageName) { FocusRequester() }
                AppTileCard(
                    item = item,
                    isCompact = false,
                    tileSizeMode = personalization.tileSizeMode,
                    onClick = { onAppClick(item) },
                    onLongClick = { onAppLongClick(item, ShelfType.FAVORITES, index) },
                    onFocused = {
                        if (isExpanded) {
                            activeLowerShelf = firstLowerShelf
                        }
                        onHintChange("OK — открыть  ·  Долгое OK — переместить или скрыть  ·  ▲ — верхняя панель")
                    },
                    modifier = Modifier.focusRequester(itemRequester)
                )
            }
        }

        // 2. Раскрываемая область: РЕКОМЕНДАЦИИ LAMPA → ИСТОРИЯ → ПРОДОЛЖИТЬ ПРОСМОТР → МЕДИА И КИНОТЕАТРЫ → ВСЕ ПРИЛОЖЕНИЯ
        if (isExpanded) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(258.dp)
                    .clipToBounds()
                    .onSizeChanged { lowerViewportHeightPx = it.height }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(align = Alignment.Top, unbounded = true)
                        .onSizeChanged { lowerContentHeightPx = it.height }
                        .graphicsLayer { translationY = -animatedLowerOffsetState.value }
                ) {
                    // --- ПОЛКА 2: РЕКОМЕНДАЦИИ LAMPA (сразу под ИЗБРАННОЕ, смена жанра кнопкой ◀) ---
                    if (personalization.showRecommendationsShelf) {
                        val recsNextShelf = personalization.nextLowerShelf(ShelfType.RECOMMENDATIONS)
                        val activeGenreIdx = lampaGenres.indexOfFirst { it.id == lampaSelectedGenreId }.coerceAtLeast(0)
                        val activeGenre = lampaGenres.getOrNull(activeGenreIdx)
                        val nextGenre1 = if (lampaGenres.size > 1) lampaGenres[(activeGenreIdx + 1) % lampaGenres.size] else null
                        val nextGenre2 = if (lampaGenres.size > 2) lampaGenres[(activeGenreIdx + 2) % lampaGenres.size] else null

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    recsSectionY = coords.positionInParent().y.toInt()
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = "РЕКОМЕНДАЦИИ LAMPA",
                                    style = shelfTitleStyle
                                )
                                if (activeGenre != null) {
                                    val genrePillShape = RoundedCornerShape(999.dp)
                                    Box(
                                        modifier = Modifier
                                            .clip(genrePillShape)
                                            .background(GlassColors.SelectedRowFill)
                                            .border(1.dp, GlassColors.TopSpecularBrush, genrePillShape)
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "◀ ${activeGenre.emoji} ${activeGenre.label}",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (nextGenre1 != null) {
                                    val preview = buildString {
                                        append("${nextGenre1.emoji} ${nextGenre1.label}")
                                        if (nextGenre2 != null) {
                                            append("  ·  ${nextGenre2.emoji} ${nextGenre2.label}")
                                        }
                                    }
                                    Text(
                                        text = preview,
                                        color = Color(0xB3CBD5E1),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                                Text(
                                    text = "◀ сменить жанр",
                                    color = GlassColors.TextDim,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }

                            LazyRow(
                                state = recsListState,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(174.dp)
                                    .focusRequester(recsFocusRequester)
                                    .focusRestorer()
                                    .focusGroup()
                                    .focusProperties {
                                        if (recsNextShelf != null) {
                                            down = requesterForShelf(recsNextShelf)
                                        }
                                    }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (
                                            keyEvent.type == KeyEventType.KeyDown &&
                                            keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            onExpandChange(false)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            ) {
                                if (lampaRecommendations.isEmpty()) {
                                    item(key = "empty_lampa_recs", contentType = "empty_shelf_card") {
                                        val genreName = activeGenre?.let { "${it.emoji} ${it.label}" } ?: "LAMPA"
                                        EmptyMediaShelfCard(
                                            title = if (lampaRecsLoading) "⏳ Загрузка «$genreName»..." else "🎬 Рекомендации «$genreName»",
                                            subtitle = "Нажмите OK или ◀ на пульте, чтобы сменить жанр",
                                            onClick = { triggerGenreCycleLeft() },
                                            onFocused = { selectLowerShelf(ShelfType.RECOMMENDATIONS) },
                                            modifier = Modifier
                                                .focusRequester(emptyRecsRequester)
                                                .onPreviewKeyEvent { keyEvent ->
                                                    if (
                                                        keyEvent.type == KeyEventType.KeyDown &&
                                                        keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT
                                                    ) {
                                                        triggerGenreCycleLeft()
                                                        true
                                                    } else {
                                                        false
                                                    }
                                                }
                                        )
                                    }
                                } else {
                                    item(key = "lampa_genre_picker_tile", contentType = "lampa_genre_tile") {
                                        val genreShape = RoundedCornerShape(14.dp)
                                        var genreTileFocused by remember { mutableStateOf(false) }
                                        Surface(
                                            onClick = { triggerGenreCycleLeft() },
                                            modifier = Modifier
                                                .width(108.dp)
                                                .height(142.dp)
                                                .focusRequester(genreTileRequester)
                                                .onFocusChanged {
                                                    genreTileFocused = it.isFocused
                                                    if (it.isFocused) selectLowerShelf(ShelfType.RECOMMENDATIONS)
                                                },
                                            shape = ClickableSurfaceDefaults.shape(genreShape),
                                            colors = ClickableSurfaceDefaults.colors(
                                                containerColor = GlassColors.OverlayTop.copy(alpha = 0.72f),
                                                focusedContainerColor = GlassColors.FocusPillContainer,
                                                pressedContainerColor = GlassColors.FocusPillContainer,
                                                contentColor = Color.White,
                                                focusedContentColor = GlassColors.FocusPillContent
                                            ),
                                            border = ClickableSurfaceDefaults.border(
                                                border = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = genreShape),
                                                focusedBorder = Border.None
                                            ),
                                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(8.dp)
                                            ) {
                                                Text(
                                                    text = activeGenre?.emoji ?: "🎭",
                                                    fontSize = 26.sp
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = activeGenre?.label ?: "Жанр",
                                                    color = if (genreTileFocused) GlassColors.FocusPillContent else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    textAlign = TextAlign.Center,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = "OK · сменить",
                                                    color = if (genreTileFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                    itemsIndexed(
                                        items = lampaRecommendations,
                                        key = { _, movie -> "rec_${lampaSelectedGenreId}_${movie.mediaType}_${movie.tmdbId}" },
                                        contentType = { _, _ -> "lampa_rec_poster" }
                                    ) { index, movie ->
                                        val itemKey = "rec_${lampaSelectedGenreId}_${movie.mediaType}_${movie.tmdbId}"
                                        val req = recsItemRequesters.getOrPut(itemKey) { FocusRequester() }
                                        LampaRecommendationPosterCard(
                                            movie = movie,
                                            isFirstInRow = index == 0,
                                            onClick = { onLampaRecClick(movie) },
                                            onLongClick = { onLampaRecLongClick(movie) },
                                            onLeftAtFirstItem = {
                                                runCatching { genreTileRequester.requestFocus() }
                                                    .onFailure { triggerGenreCycleLeft() }
                                            },
                                            onFocused = { selectLowerShelf(ShelfType.RECOMMENDATIONS) },
                                            modifier = Modifier.focusRequester(req)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // --- ПОЛКА 3: ИСТОРИЯ ---
                    if (personalization.showHistoryShelf) {
                        val historyPrevShelf = personalization.previousLowerShelf(ShelfType.HISTORY)
                        val historyNextShelf = personalization.nextLowerShelf(ShelfType.HISTORY)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    historySectionY = coords.positionInParent().y.toInt()
                                }
                        ) {
                            Text(
                                text = "ИСТОРИЯ",
                                style = shelfTitleStyle,
                                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp)
                            )

                            LazyRow(
                                state = historyListState,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(174.dp)
                                    .focusRequester(historyFocusRequester)
                                    .focusRestorer()
                                    .focusGroup()
                                    .focusProperties {
                                        if (historyPrevShelf != null) {
                                            up = requesterForShelf(historyPrevShelf)
                                        }
                                        if (historyNextShelf != null) {
                                            down = requesterForShelf(historyNextShelf)
                                        }
                                    }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (
                                            historyPrevShelf == null &&
                                            keyEvent.type == KeyEventType.KeyDown &&
                                            keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            onExpandChange(false)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            ) {
                                if (watchHistory.isEmpty()) {
                                    item(key = "empty_history", contentType = "empty_shelf_card") {
                                        EmptyMediaShelfCard(
                                            title = "🔍 История просмотров",
                                            subtitle = "Найдите фильм или сериал через поиск — постеры с источниками появятся здесь",
                                            onClick = onOpenMovieSearch,
                                            onFocused = { selectLowerShelf(ShelfType.HISTORY) },
                                            modifier = Modifier.focusRequester(emptyHistoryRequester)
                                        )
                                    }
                                } else {
                                    itemsIndexed(
                                        items = watchHistory,
                                        key = { _, item -> "hist_${item.id}" },
                                        contentType = { _, _ -> "history_poster" }
                                    ) { _, item ->
                                        val req = historyItemRequesters.getOrPut(item.id) { FocusRequester() }
                                        HistoryPosterCard(
                                            item = item,
                                            onClick = { onHistoryItemClick(item) },
                                            onLongClick = { onHistoryItemLongClick(item) },
                                            onFocused = { selectLowerShelf(ShelfType.HISTORY) },
                                            modifier = Modifier.focusRequester(req)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // --- ПОЛКА 3: ПРОДОЛЖИТЬ ПРОСМОТР (ниже ИСТОРИИ) ---
                    if (personalization.showContinueWatchingShelf) {
                        val continuePrevShelf = personalization.previousLowerShelf(ShelfType.CONTINUE_WATCHING)
                        val continueNextShelf = personalization.nextLowerShelf(ShelfType.CONTINUE_WATCHING)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    continueSectionY = coords.positionInParent().y.toInt()
                                }
                        ) {
                            Text(
                                text = "ПРОДОЛЖИТЬ ПРОСМОТР",
                                style = shelfTitleStyle,
                                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp)
                            )

                            LazyRow(
                                state = continueListState,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(198.dp)
                                    .focusRequester(continueFocusRequester)
                                    .focusRestorer()
                                    .focusGroup()
                                    .focusProperties {
                                        if (continuePrevShelf != null) {
                                            up = requesterForShelf(continuePrevShelf)
                                        }
                                        if (continueNextShelf != null) {
                                            down = requesterForShelf(continueNextShelf)
                                        }
                                    }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (
                                            continuePrevShelf == null &&
                                            keyEvent.type == KeyEventType.KeyDown &&
                                            keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            onExpandChange(false)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            ) {
                                if (continueWatching.isEmpty()) {
                                    item(key = "empty_continue", contentType = "empty_shelf_card") {
                                        EmptyMediaShelfCard(
                                            title = "▶ Продолжить просмотр",
                                            subtitle = "Незавершённые фильмы и следующие серии сериалов будут ждать здесь",
                                            onClick = onOpenMovieSearch,
                                            onFocused = { selectLowerShelf(ShelfType.CONTINUE_WATCHING) },
                                            modifier = Modifier.focusRequester(emptyContinueRequester)
                                        )
                                    }
                                } else {
                                    itemsIndexed(
                                        items = continueWatching,
                                        key = { _, item -> "cont_${item.id}" },
                                        contentType = { _, _ -> "continue_poster" }
                                    ) { _, item ->
                                        val req = continueItemRequesters.getOrPut(item.id) { FocusRequester() }
                                        ContinueWatchingPosterCard(
                                            item = item,
                                            onClick = { onContinueItemClick(item) },
                                            onLongClick = { onContinueItemLongClick(item) },
                                            onFocused = { selectLowerShelf(ShelfType.CONTINUE_WATCHING) },
                                            modifier = Modifier.focusRequester(req)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // --- ПОЛКА 4: МЕДИА И КИНОТЕАТРЫ ---
                    if (personalization.showMediaShelf) {
                        val mediaPrevShelf = personalization.previousLowerShelf(ShelfType.MEDIA)
                        val mediaNextShelf = personalization.nextLowerShelf(ShelfType.MEDIA)
                        val mediaRowHeight = (personalization.tileSizeMode.compactHeightDp + 44).dp
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    mediaSectionY = coords.positionInParent().y.toInt()
                                }
                        ) {
                            Text(
                                text = "МЕДИА И КИНОТЕАТРЫ",
                                style = shelfTitleStyle,
                                modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp)
                            )

                            LazyRow(
                                state = mediaListState,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(mediaRowHeight)
                                    .focusRequester(mediaFocusRequester)
                                    .focusRestorer()
                                    .focusGroup()
                                    .focusProperties {
                                        if (mediaPrevShelf != null) {
                                            up = requesterForShelf(mediaPrevShelf)
                                        }
                                        if (mediaNextShelf != null) {
                                            down = requesterForShelf(mediaNextShelf)
                                        }
                                    }
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (
                                            mediaPrevShelf == null &&
                                            keyEvent.type == KeyEventType.KeyDown &&
                                            keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            onExpandChange(false)
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            ) {
                                itemsIndexed(
                                    items = mediaApps,
                                    key = { _, item -> item.packageName },
                                    contentType = { _, _ -> "media_app_tile" }
                                ) { index, item ->
                                    val itemRequester = mediaItemRequesters.getOrPut(item.packageName) { FocusRequester() }
                                    AppTileCard(
                                        item = item,
                                        isCompact = true,
                                        tileSizeMode = personalization.tileSizeMode,
                                        onClick = { onAppClick(item) },
                                        onLongClick = { onAppLongClick(item, ShelfType.MEDIA, index) },
                                        onFocused = { selectLowerShelf(ShelfType.MEDIA) },
                                        modifier = Modifier.focusRequester(itemRequester)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // --- ПОЛКА 5: ВСЕ ПРИЛОЖЕНИЯ ---
                    val allPrevShelf = personalization.previousLowerShelf(ShelfType.ALL)
                    val allColumns = personalization.tileSizeMode.allAppsColumns
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                allSectionY = coords.positionInParent().y.toInt()
                            }
                    ) {
                        Text(
                            text = "ВСЕ ПРИЛОЖЕНИЯ",
                            style = shelfTitleStyle,
                            modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp)
                        )

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(allColumns),
                            state = allGridState,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(228.dp)
                                .clipToBounds()
                                .focusRequester(allAppsFocusRequester)
                                .focusRestorer()
                                .focusGroup()
                        ) {
                            itemsIndexed(
                                items = allApps,
                                key = { _, item -> item.packageName },
                                contentType = { _, _ -> "all_app_tile" }
                            ) { index, item ->
                                val itemRequester = allItemRequesters.getOrPut(item.packageName) { FocusRequester() }
                                val isTopRow = index < allColumns
                                AppTileCard(
                                    item = item,
                                    isCompact = true,
                                    tileSizeMode = personalization.tileSizeMode,
                                    onClick = { onAppClick(item) },
                                    onLongClick = { onAppLongClick(item, ShelfType.ALL, index) },
                                    onFocused = { selectLowerShelf(ShelfType.ALL) },
                                    modifier = Modifier
                                        .focusRequester(itemRequester)
                                        .focusProperties {
                                            if (isTopRow && allPrevShelf != null) {
                                                up = requesterForShelf(allPrevShelf)
                                            }
                                        }
                                        .onPreviewKeyEvent { keyEvent ->
                                            if (
                                                isTopRow &&
                                                allPrevShelf == null &&
                                                keyEvent.type == KeyEventType.KeyDown &&
                                                keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP
                                            ) {
                                                onExpandChange(false)
                                                true
                                            } else {
                                                false
                                            }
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

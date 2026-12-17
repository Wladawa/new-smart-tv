package com.example.smarttvtuner.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.smarttvtuner.model.AggregatorInstallItem
import com.example.smarttvtuner.model.MovieAggregatorApp
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun MoviePosterShowcase(
    movies: List<MovieSearchResult>,
    onMovieClick: (MovieSearchResult) -> Unit,
    onSelectSource: (MovieSearchResult, MovieAggregatorApp) -> Unit,
    modifier: Modifier = Modifier
) {
    if (movies.isEmpty()) return
    var focusedIndex by remember(movies) { mutableIntStateOf(0) }
    val firstPosterRequester = remember(movies) { FocusRequester() }

    LaunchedEffect(movies) {
        delay(80)
        runCatching { firstPosterRequester.requestFocus() }
    }

    val focusedMovie = movies.getOrNull(focusedIndex) ?: movies.first()

    Column(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(fallback = firstPosterRequester)
                .focusGroup()
        ) {
            itemsIndexed(
                items = movies,
                key = { _, item -> "${item.mediaType}_${item.tmdbId}" },
                contentType = { _, _ -> "movie_poster" }
            ) { index, movie ->
                MoviePosterCard(
                    movie = movie,
                    onClick = { onMovieClick(movie) },
                    onFocused = { focusedIndex = index },
                    modifier = if (index == 0) Modifier.focusRequester(firstPosterRequester) else Modifier
                )
            }
        }

        // Карточка выбранного фильма + кликабельные карточки ВСЕХ установленных кинотеатров (нажми ▼ и OK)
        Spacer(modifier = Modifier.height(5.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x420F172A))
                .border(1.dp, Color(0x2AFFFFFF), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            val typeLabel = if (focusedMovie.mediaType == "tv") "Сериал" else "Фильм"
            val ratingStr = if (focusedMovie.rating > 0.1) {
                "  ·  ★ ${String.format(Locale.US, "%.1f", focusedMovie.rating)}"
            } else ""
            val yearStr = if (focusedMovie.year.isNotBlank()) " (${focusedMovie.year})" else ""

            Text(
                text = "${focusedMovie.title}$yearStr  ·  $typeLabel$ratingStr",
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (focusedMovie.overview.isNotBlank()) {
                Text(
                    text = focusedMovie.overview,
                    color = GlassColors.TextSecondary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (focusedMovie.sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                ) {
                    itemsIndexed(
                        items = focusedMovie.sources,
                        key = { _, src -> "${focusedMovie.tmdbId}_${src.packageName}" },
                        contentType = { _, _ -> "cinema_action_chip" }
                    ) { _, src ->
                        val chipShape = RoundedCornerShape(9.dp)
                        val accent = Color(src.badgeColorHex)
                        Surface(
                            onClick = { onSelectSource(focusedMovie, src) },
                            shape = ClickableSurfaceDefaults.shape(chipShape),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = accent.copy(alpha = 0.24f),
                                focusedContainerColor = accent.copy(alpha = 0.90f),
                                pressedContainerColor = accent,
                                contentColor = Color.White,
                                focusedContentColor = Color.White
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, accent.copy(alpha = 0.70f)), shape = chipShape),
                                focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = chipShape)
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                )
                                Text(
                                    text = "▶ ${src.label}",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MoviePosterCard(
    movie: MovieSearchResult,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(12.dp)
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(112.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .size(width = 108.dp, height = 148.dp)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) onFocused()
                },
            shape = ClickableSurfaceDefaults.shape(cardShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF131C2E),
                focusedContainerColor = Color(0xFF1E3A5F),
                pressedContainerColor = Color(0xFF1E3A5F),
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Color(0x38FFFFFF)), shape = cardShape),
                focusedBorder = Border(BorderStroke(2.5.dp, GlassColors.BorderFocused), shape = cardShape)
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cardShape)
            ) {
                if (!movie.posterUrl.isNullOrBlank()) {
                    val request = remember(movie.posterUrl) {
                        ImageRequest.Builder(context)
                            .data(movie.posterUrl)
                            .size(Size(240, 360))
                            .allowRgb565(true)
                            .crossfade(180)
                            .allowHardware(true)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = movie.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFF1E293B), Color(0xFF0F172A))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = movie.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                // Нижний мягкий градиент на постере для контраста бейджей
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD9050912))
                            )
                        )
                )

                // Бейдж рейтинга сверху справа
                if (movie.rating > 0.1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xC2090D16))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "★ ${String.format(Locale.US, "%.1f", movie.rating)}",
                            color = Color(0xFFFBBF24),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Год сверху слева
                if (movie.year.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xB8090D16))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = movie.year,
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Цветные маркеры установленных агрегаторов внизу постера
                if (movie.sources.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        movie.sources.take(4).forEach { src ->
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(src.badgeColorHex))
                            )
                        }
                        Text(
                            text = movie.sources.take(2).joinToString(" · ") { it.label },
                            color = Color(0xFFE2E8F0),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = movie.title,
            color = if (isFocused) Color.White else GlassColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun MovieSourcePickerOverlay(
    movie: MovieSearchResult,
    onSelectSource: (MovieAggregatorApp) -> Unit,
    isInstallingLampa: Boolean = false,
    onQuickInstallLampa: () -> Unit = {},
    onBackToPosters: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val firstSourceFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(18.dp)
    val hasFreeCinema = remember(movie.sources) {
        val cinemaIds = setOf("lampa", "viewbox", "num", "lazymedia", "hdvb", "hdvb_alfa", "cloudstream")
        movie.sources.any { it.id in cinemaIds }
    }

    LaunchedEffect(movie.tmdbId) {
        delay(60)
        runCatching { firstSourceFocus.requestFocus() }
    }

    Row(
        modifier = Modifier
            .widthIn(min = 560.dp, max = 740.dp)
            .clip(shape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, shape)
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Левая колонка — крупный HD-постер фильма
        Box(
            modifier = Modifier
                .size(width = 160.dp, height = 240.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF131C2E))
                .border(1.dp, GlassColors.BorderSubtle, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (!movie.posterUrl.isNullOrBlank()) {
                val request = remember(movie.posterUrl) {
                    ImageRequest.Builder(context)
                        .data(movie.posterUrl)
                        .size(Size(300, 450))
                        .allowRgb565(true)
                        .crossfade(180)
                        .allowHardware(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = movie.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // Правая колонка — описание + кнопки выбора приложения-агрегатора
        Column(modifier = Modifier.weight(1f)) {
            val typeStr = if (movie.mediaType == "tv") "Сериал" else "Фильм"
            val yearStr = if (movie.year.isNotBlank()) " (${movie.year})" else ""
            val ratingStr = if (movie.rating > 0.1) "  ·  ★ ${String.format(Locale.US, "%.1f", movie.rating)}" else ""

            Text(
                text = "${movie.title}$yearStr",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$typeStr$ratingStr",
                color = GlassColors.AccentBlue,
                fontSize = 14.sp
            )

            if (movie.overview.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 72.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = movie.overview,
                        color = GlassColors.TextSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Открыть в приложении:",
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 190.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(
                    items = movie.sources,
                    key = { _, src -> src.packageName }
                ) { idx, src ->
                    val btnShape = RoundedCornerShape(12.dp)
                    val accent = Color(src.badgeColorHex)
                    Surface(
                        onClick = { onSelectSource(src) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (idx == 0) Modifier.focusRequester(firstSourceFocus) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(btnShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = accent.copy(alpha = 0.22f),
                            focusedContainerColor = accent.copy(alpha = 0.85f),
                            pressedContainerColor = accent,
                            contentColor = Color.White,
                            focusedContentColor = Color.White
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(1.dp, accent.copy(alpha = 0.55f)), shape = btnShape),
                            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = btnShape)
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "▶  Смотреть в ${src.label}",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (!hasFreeCinema) {
                if (movie.sources.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                }
                val installShape = RoundedCornerShape(12.dp)
                Surface(
                    onClick = onQuickInstallLampa,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (movie.sources.isEmpty()) Modifier.focusRequester(firstSourceFocus) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(installShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0x440EA5E9),
                        focusedContainerColor = Color(0xCC0284C7),
                        pressedContainerColor = Color(0xFF0284C7),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color(0x8838BDF8)), shape = installShape),
                        focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = installShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
                ) {
                    Text(
                        text = if (isInstallingLampa) {
                            "⏳ Устанавливаю Lampa и настройки..."
                        } else {
                            "⬇️ Установить Lampa в 1 клик (бесплатно)"
                        },
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SourceDialogButton(text = "◀ К ПОСТЕРАМ", onClick = onBackToPosters)
                SourceDialogButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AggregatorCatalogOverlay(
    catalog: List<AggregatorInstallItem>,
    installingId: String?,
    onInstallOrOpen: (AggregatorInstallItem) -> Unit,
    onApplyLampaPreset: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    val shape = RoundedCornerShape(18.dp)

    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .widthIn(min = 480.dp, max = 660.dp)
            .clip(shape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, shape)
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Text(
            text = "Кино-агрегаторы для голосового поиска",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Все установленные агрегаторы автоматически подключаются к витрине постеров",
            color = GlassColors.AccentBlue,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(
                items = catalog,
                key = { _, item -> item.id }
            ) { idx, item ->
                val itemShape = RoundedCornerShape(12.dp)
                val isInstalling = installingId == item.id
                val badgeText = when {
                    isInstalling -> "⏳ Установка..."
                    item.isInstalled -> "✓ Установлен"
                    else -> "⬇ Установить"
                }
                val badgeColor = when {
                    isInstalling -> Color(0xFFF59E0B)
                    item.isInstalled -> Color(0xFF10B981)
                    else -> Color(0xFF38BDF8)
                }

                Surface(
                    onClick = { onInstallOrOpen(item) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(itemShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (item.isInstalled) Color(0x2410B981) else Color(0x1EFFFFFF),
                        focusedContainerColor = Color(0x883B82F6),
                        pressedContainerColor = Color(0xAA3B82F6),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color(0x28FFFFFF)), shape = itemShape),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = itemShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = item.description,
                                color = GlassColors.TextSecondary,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor.copy(alpha = 0.25f))
                                .border(1.dp, badgeColor.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        val isLampaInstalled = catalog.any { it.id == "lampa" && it.isInstalled }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLampaInstalled) {
                SourceDialogButton(text = "⚙️ ПРЕСЕТ LAMPA (GITHUB)", onClick = onApplyLampaPreset)
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            SourceDialogButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceDialogButton(
    text: String,
    onClick: () -> Unit
) {
    val btnShape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(btnShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassColors.ButtonNormal,
            focusedContainerColor = GlassColors.ButtonFocused,
            pressedContainerColor = GlassColors.ButtonFocused,
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = btnShape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = btnShape)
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

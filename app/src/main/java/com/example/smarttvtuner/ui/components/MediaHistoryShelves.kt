package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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
import com.example.smarttvtuner.model.MovieSearchResult
import com.example.smarttvtuner.model.WatchHistoryItem
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay
import java.util.Locale

private val PosterShape13 = RoundedCornerShape(13.dp)
private val PosterShape14 = RoundedCornerShape(14.dp)
private val SmallBadgeShape = RoundedCornerShape(5.dp)
private val SourceBadgeShape = RoundedCornerShape(7.dp)
private val FallbackPosterBrush = Brush.verticalGradient(listOf(Color(0xFF1E3A5F), Color(0xFF0F172A)))
private val PosterScrimBrush = Brush.verticalGradient(
    0.0f to Color(0x8A020617),
    0.28f to Color.Transparent,
    0.62f to Color.Transparent,
    1.0f to Color(0xE0020617)
)
private val ContinueScrimBrush = Brush.verticalGradient(
    0.0f to Color(0x96020617),
    0.30f to Color.Transparent,
    0.56f to Color.Transparent,
    1.0f to Color(0xE8020617)
)
private val PosterTitleNormal = TextStyle(
    color = Color(0xFFE2E8F0),
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    shadow = GlassColors.ReadableTextShadow
)
private val PosterTitleFocused = TextStyle(
    color = Color.White,
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
    shadow = GlassColors.ReadableTextShadow
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HistoryPosterCard(
    item: WatchHistoryItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tuning = remember(context) { com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning }
    var isFocused by remember { mutableStateOf(false) }
    val sourceColor = Color(item.sourceBadgeColorHex)

    val imageRequest = remember(item.posterUrl, tuning) {
        if (!item.posterUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(item.posterUrl)
                .size(Size(tuning.posterWidth, tuning.posterHeight))
                .allowRgb565(true)
                .apply {
                    if (tuning.posterCrossfadeMs > 0) crossfade(tuning.posterCrossfadeMs) else crossfade(false)
                }
                .allowHardware(true)
                .build()
        } else {
            null
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(104.dp)
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            shape = ClickableSurfaceDefaults.shape(PosterShape13),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f, pressedScale = 0.98f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF152036),
                focusedContainerColor = Color(0xFF1E293B),
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Color(0x52FFFFFF)), shape = PosterShape13),
                focusedBorder = Border(BorderStroke(2.5.dp, GlassColors.BorderFocused), shape = PosterShape13)
            ),
            modifier = modifier
                .width(100.dp)
                .height(142.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(FallbackPosterBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.title.take(18),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                // Мягкая затемняющая вуаль сверху и снизу для читаемости бейджей с 3 метров
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PosterScrimBrush)
                )

                // Год (левый верх) + Рейтинг (правый верх)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.year.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(SmallBadgeShape)
                                .background(Color(0xB3020617))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = item.year,
                                color = Color(0xFFE2E8F0),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (item.rating > 0.1) {
                        Box(
                            modifier = Modifier
                                .clip(SmallBadgeShape)
                                .background(Color(0xC80F172A))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", item.rating)}",
                                color = Color(0xFFFBBF24),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Цветной бейдж источника внизу постера (LAMPA / NUM / CloudStream / Netflix...)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 5.dp, vertical = 5.dp)
                        .clip(SourceBadgeShape)
                        .background(Color(0xCC0B1324))
                        .border(1.dp, sourceColor.copy(alpha = 0.72f), SourceBadgeShape)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(sourceColor)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = item.sourceAppLabel,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = item.title,
            style = if (isFocused) PosterTitleFocused else PosterTitleNormal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ContinueWatchingPosterCard(
    item: WatchHistoryItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tuning = remember(context) { com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning }
    var isFocused by remember { mutableStateOf(false) }
    val sourceColor = Color(item.sourceBadgeColorHex)
    val isNextReady = item.isSeries && item.isNextEpisodeReady
    val accentBorder = if (isNextReady) Color(0xFF34D399) else GlassColors.BorderFocused

    val imageRequest = remember(item.posterUrl, tuning) {
        if (!item.posterUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(item.posterUrl)
                .size(Size(tuning.posterWidth, tuning.posterHeight))
                .allowRgb565(true)
                .apply {
                    if (tuning.posterCrossfadeMs > 0) crossfade(tuning.posterCrossfadeMs) else crossfade(false)
                }
                .allowHardware(true)
                .build()
        } else {
            null
        }
    }

    Column(
        horizontalAlignment = Alignment.Start,
        modifier = Modifier.width(126.dp)
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            shape = ClickableSurfaceDefaults.shape(PosterShape14),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f, pressedScale = 0.98f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF152036),
                focusedContainerColor = Color(0xFF1E293B),
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Color(0x55FFFFFF)), shape = PosterShape14),
                focusedBorder = Border(BorderStroke(2.5.dp, accentBorder), shape = PosterShape14)
            ),
            modifier = modifier
                .width(122.dp)
                .height(146.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(FallbackPosterBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.title.take(20),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ContinueScrimBrush)
                )

                // Верхний ряд: источник + бейдж серии (S1·E2 / След. S1·E3)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC0B1324))
                            .border(1.dp, sourceColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 4.dp, vertical = 1.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(sourceColor)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = item.sourceAppLabel,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    if (item.episodeBadgeText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isNextReady) Color(0xE6059669) else Color(0xD60F172A)
                                )
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        ) {
                            Text(
                                text = item.episodeBadgeText,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Центральная кнопка ▶ при фокусе
                if (isFocused) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC020617))
                            .border(1.5.dp, accentBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "▶",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Нижняя полоса прогресса воспроизведения (или акцент «Следующая серия»)
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    if (isNextReady) {
                        Text(
                            text = "▶ Новая серия",
                            color = Color(0xFF6EE7B7),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF10B981))
                        )
                    } else {
                        val visualProgress = item.progressFraction.let { p ->
                            if (p > 0.02f) p else 0.08f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0x66FFFFFF))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(visualProgress)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(GlassColors.BorderFocused)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = item.title,
            style = TextStyle(
                color = if (isFocused) Color.White else Color(0xFFE2E8F0),
                fontSize = 12.sp,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                shadow = GlassColors.ReadableTextShadow
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = item.remainingLabel,
            style = TextStyle(
                color = if (isNextReady) Color(0xFF6EE7B7) else Color(0xFFBAE6FD),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                shadow = GlassColors.ReadableTextShadow
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun EmptyMediaShelfCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x660F172A),
            focusedContainerColor = Color(0xB81E3A5F),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x45FFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.5.dp, GlassColors.BorderFocused), shape = shape)
        ),
        modifier = modifier
            .width(240.dp)
            .height(132.dp)
            .onFocusChanged {
                if (it.isFocused) onFocused()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = Color(0xFFBAE6FD),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MediaItemMenuOverlay(
    item: WatchHistoryItem,
    fromContinueWatching: Boolean,
    onResumeInSource: () -> Unit,
    onNextEpisode: () -> Unit,
    onPrevEpisode: () -> Unit,
    onOpenInOtherApp: () -> Unit,
    onMarkWatched: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstButtonFocus = remember { FocusRequester() }
    LaunchedEffect(item.id) {
        delay(50)
        runCatching { firstButtonFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 380.dp, max = 540.dp)
            .clip(panelShape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, panelShape)
            .padding(22.dp)
    ) {
        Text(
            text = item.title,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = buildString {
                append("Источник: ${item.sourceAppLabel}")
                if (item.isSeries && item.seasonNumber > 0 && item.episodeNumber > 0) {
                    append("  ·  Сезон ${item.seasonNumber}, Серия ${item.episodeNumber}")
                }
                if (item.episodeTitle.isNotBlank()) {
                    append(" (${item.episodeTitle})")
                }
            },
            color = Color(0xFF93C5FD),
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(14.dp))

        val primaryLabel = when {
            item.isSeries && item.isNextEpisodeReady ->
                "▶ Смотреть след. серию S${item.seasonNumber} E${item.episodeNumber} в ${item.sourceAppLabel}"
            fromContinueWatching ->
                "▶ Продолжить в ${item.sourceAppLabel}"
            else ->
                "▶ Открыть в ${item.sourceAppLabel}"
        }

        MediaMenuOptionButton(
            text = primaryLabel,
            onClick = onResumeInSource,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(firstButtonFocus)
        )

        if (item.isSeries) {
            Spacer(modifier = Modifier.height(8.dp))
            MediaMenuOptionButton(
                text = "⏭ Серия просмотрена → следующая серия",
                onClick = onNextEpisode,
                modifier = Modifier.fillMaxWidth()
            )
            if (item.episodeNumber > 1 || item.seasonNumber > 1) {
                Spacer(modifier = Modifier.height(8.dp))
                MediaMenuOptionButton(
                    text = "⏮ Предыдущая серия",
                    onClick = onPrevEpisode,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        MediaMenuOptionButton(
            text = "🎬 Открыть в другом приложении",
            onClick = onOpenInOtherApp,
            modifier = Modifier.fillMaxWidth()
        )

        if (fromContinueWatching) {
            Spacer(modifier = Modifier.height(8.dp))
            MediaMenuOptionButton(
                text = "✓ Отметить полностью просмотренным",
                onClick = onMarkWatched,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        MediaMenuOptionButton(
            text = "🗑 Удалить из истории",
            onClick = onRemove,
            isDanger = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))
        MediaMenuOptionButton(
            text = "Отмена",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MediaMenuOptionButton(
    text: String,
    onClick: () -> Unit,
    isDanger: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isDanger) Color(0x30EF4444) else Color(0x1EFFFFFF),
            focusedContainerColor = if (isDanger) Color(0xB8DC2626) else Color(0x883B82F6),
            pressedContainerColor = if (isDanger) Color(0xD8DC2626) else Color(0xAA3B82F6),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (isDanger) Color(0x55F87171) else Color(0x28FFFFFF)),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LampaRecommendationPosterCard(
    movie: MovieSearchResult,
    isFirstInRow: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLeftAtFirstItem: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tuning = remember(context) { com.example.smarttvtuner.TvPlatformDetector.detect(context.applicationContext).tuning }
    var isFocused by remember { mutableStateOf(false) }
    val lampaAccent = Color(0xFF0EA5E9)
    val isSeries = movie.mediaType.equals("tv", ignoreCase = true)

    val imageRequest = remember(movie.posterUrl, tuning) {
        if (!movie.posterUrl.isNullOrBlank()) {
            ImageRequest.Builder(context)
                .data(movie.posterUrl)
                .size(Size(tuning.posterWidth, tuning.posterHeight))
                .allowRgb565(true)
                .apply {
                    if (tuning.posterCrossfadeMs > 0) crossfade(tuning.posterCrossfadeMs) else crossfade(false)
                }
                .allowHardware(true)
                .build()
        } else {
            null
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(104.dp)
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            shape = ClickableSurfaceDefaults.shape(PosterShape13),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f, pressedScale = 0.98f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF152036),
                focusedContainerColor = Color(0xFF1E293B),
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Color(0x52FFFFFF)), shape = PosterShape13),
                focusedBorder = Border(BorderStroke(2.5.dp, GlassColors.BorderFocused), shape = PosterShape13)
            ),
            modifier = modifier
                .width(100.dp)
                .height(142.dp)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (
                        isFirstInRow &&
                        keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT
                    ) {
                        onLeftAtFirstItem()
                        true
                    } else {
                        false
                    }
                }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = movie.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(FallbackPosterBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = movie.title.take(18),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                // Мягкая затемняющая вуаль для 10-Foot читаемости
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PosterScrimBrush)
                )

                // Год / TV (левый верх) + Рейтинг TMDB (правый верх)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 5.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val leftLabel = when {
                        isSeries && movie.year.isNotBlank() -> "TV·${movie.year.takeLast(2)}"
                        isSeries -> "TV"
                        else -> movie.year
                    }
                    if (leftLabel.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(SmallBadgeShape)
                                .background(if (isSeries) Color(0xCC7C3AED) else Color(0xB3020617))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = leftLabel,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (movie.rating > 0.1) {
                        Box(
                            modifier = Modifier
                                .clip(SmallBadgeShape)
                                .background(Color(0xC80F172A))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", movie.rating)}",
                                color = Color(0xFFFBBF24),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Нижний бейдж LAMPA (+ подсказка ◀ на первом постере при фокусе)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 5.dp, vertical = 5.dp)
                        .clip(SourceBadgeShape)
                        .background(Color(0xCC0B1324))
                        .border(1.dp, lampaAccent.copy(alpha = 0.78f), SourceBadgeShape)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(lampaAccent)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isFirstInRow && isFocused) "◀ Жанр" else "LAMPA",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = movie.title,
            style = if (isFocused) PosterTitleFocused else PosterTitleNormal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

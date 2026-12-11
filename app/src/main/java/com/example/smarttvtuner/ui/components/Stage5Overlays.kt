package com.example.smarttvtuner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.ConnectivityStatus
import com.example.smarttvtuner.DesktopPersonalizationConfig
import com.example.smarttvtuner.TileSizeMode
import com.example.smarttvtuner.model.ShelfType
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DesktopPersonalizationOverlay(
    config: DesktopPersonalizationConfig,
    hiddenApps: List<TvAppItem>,
    connectivity: ConnectivityStatus,
    onSelectTileSize: (TileSizeMode) -> Unit,
    onToggleShelf: (ShelfType) -> Unit,
    onUnhideApp: (String) -> Unit,
    onUnhideAll: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(55)
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 540.dp, max = 760.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xEE111B2E), Color(0xF50A111F))
                )
            )
            .border(1.2.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "🎨 Персонализация рабочего стола и полок",
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Размер плиток, видимость полок под «Избранным» и скрытые приложения",
            color = Color(0xFF7DD3FC),
            fontSize = 13.5.sp
        )
        Spacer(modifier = Modifier.height(12.dp))

        // 1. Размер плиток (3 пресета в ряд)
        Text(
            text = "РАЗМЕР ПЛИТОК ПРИЛОЖЕНИЙ",
            color = Color(0xFF93C5FD),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TileSizeMode.entries.forEachIndexed { idx, mode ->
                val selected = config.tileSizeMode == mode
                val subtitle = when (mode) {
                    TileSizeMode.COMPACT -> "6 в ряд"
                    TileSizeMode.STANDARD -> "5 в ряд"
                    TileSizeMode.LARGE -> "4 в ряд"
                }
                Stage5TileSizeChip(
                    title = if (selected) "✓ ${mode.label}" else mode.label,
                    subtitle = subtitle,
                    selected = selected,
                    onClick = { onSelectTileSize(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Полки + 3. Скрытые приложения (прокручиваемый D-Pad список)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 264.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            item(key = "hdr_shelves") {
                Text(
                    text = "ПОЛКИ ПОД «ИЗБРАННЫМ»",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }

            item(key = "shelf_recs") {
                Stage5ToggleRow(
                    label = "🎬 Рекомендации LAMPA (новинки и жанры)",
                    enabled = config.showRecommendationsShelf,
                    onClick = { onToggleShelf(ShelfType.RECOMMENDATIONS) }
                )
            }
            item(key = "shelf_history") {
                Stage5ToggleRow(
                    label = "🕒 История просмотров",
                    enabled = config.showHistoryShelf,
                    onClick = { onToggleShelf(ShelfType.HISTORY) }
                )
            }
            item(key = "shelf_continue") {
                Stage5ToggleRow(
                    label = "▶ Продолжить просмотр",
                    enabled = config.showContinueWatchingShelf,
                    onClick = { onToggleShelf(ShelfType.CONTINUE_WATCHING) }
                )
            }
            item(key = "shelf_media") {
                Stage5ToggleRow(
                    label = "📺 Медиа и кинотеатры",
                    enabled = config.showMediaShelf,
                    onClick = { onToggleShelf(ShelfType.MEDIA) }
                )
            }

            item(key = "hdr_hidden") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hiddenApps.isEmpty()) {
                            "СКРЫТЫЕ ПРИЛОЖЕНИЯ (0)"
                        } else {
                            "СКРЫТЫЕ ПРИЛОЖЕНИЯ (${hiddenApps.size}) — НАЖМИТЕ OK, ЧТОБЫ ВЕРНУТЬ"
                        },
                        color = Color(0xFF93C5FD),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp
                    )
                }
            }

            if (hiddenApps.isEmpty()) {
                item(key = "hidden_empty_hint") {
                    Text(
                        text = "Чтобы скрыть ненужное приложение, удерживайте OK на его плитке → «🙈 Скрыть с рабочего стола».",
                        color = GlassColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(
                    items = hiddenApps,
                    key = { "hidden_${it.packageName}" }
                ) { app ->
                    Stage5ActionRow(
                        text = "👁️ Вернуть на экран: ${app.label}",
                        badge = "ПОКАЗАТЬ",
                        onClick = { onUnhideApp(app.packageName) }
                    )
                }
                if (hiddenApps.size > 1) {
                    item(key = "unhide_all") {
                        Stage5ActionRow(
                            text = "👁️ Показать все скрытые приложения (${hiddenApps.size})",
                            badge = "СБРОС",
                            onClick = onUnhideAll
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Нижняя панель с быстрым Wi-Fi / Bluetooth и возвратом
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Stage5Button(
                text = if (connectivity.isOnline) "📶 WI-FI" else "⚠️ WI-FI",
                onClick = onOpenWifi
            )
            Stage5Button(
                text = "🔵 BLUETOOTH",
                onClick = onOpenBluetooth
            )
            Spacer(modifier = Modifier.weight(1f))
            Stage5Button(text = "◄ НАЗАД", onClick = onBackToSettings)
            Stage5Button(text = "ГОТОВО", onClick = onDismiss, highlighted = true)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QuickConnectivityOverlay(
    connectivity: ConnectivityStatus,
    personalizationSummary: String,
    onOpenWifi: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onOpenPersonalization: () -> Unit,
    onOpenAndroidSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 460.dp, max = 600.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xEE111B2E), Color(0xF50A111F))
                )
            )
            .border(1.2.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "📶 Сеть, Bluetooth и быстрый доступ",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Сеть: ${connectivity.networkLabel}  ·  Bluetooth: ${connectivity.bluetoothLabel}",
            color = if (connectivity.isOnline) Color(0xFF7DD3FC) else Color(0xFFFCD34D),
            fontSize = 13.5.sp
        )
        Spacer(modifier = Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Stage5ActionRow(
                text = "📶 Настройки Wi-Fi и сети",
                badge = if (connectivity.isOnline) "ОНЛАЙН" else "НЕТ СЕТИ",
                onClick = {
                    onDismiss()
                    onOpenWifi()
                },
                modifier = Modifier.focusRequester(firstFocus)
            )
            Stage5ActionRow(
                text = "🔵 Bluetooth · Пульты, наушники и геймпады",
                badge = connectivity.bluetoothLabel.uppercase(),
                onClick = {
                    onDismiss()
                    onOpenBluetooth()
                }
            )
            Stage5ActionRow(
                text = "🎨 Рабочий стол, плитки и полки",
                badge = personalizationSummary,
                onClick = onOpenPersonalization
            )
            Stage5ActionRow(
                text = "⚙️ Все системные настройки Android TV",
                badge = "СИСТЕМА",
                onClick = {
                    onDismiss()
                    onOpenAndroidSettings()
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Stage5Button(text = "ЗАКРЫТЬ", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage5TileSizeChip(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x552563EB) else Color(0x22FFFFFF),
            focusedContainerColor = Color(0xAA2563EB),
            pressedContainerColor = Color(0xCC2563EB),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) GlassColors.AccentCyan else Color(0x30FFFFFF)
                ),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = if (selected) Color(0xFFBAE6FD) else GlassColors.TextSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage5ToggleRow(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (enabled) Color(0x283B82F6) else Color(0x1AFFFFFF),
            focusedContainerColor = Color(0x883B82F6),
            pressedContainerColor = Color(0xAA3B82F6),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x2AFFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (enabled) "● ВКЛ" else "○ СКРЫТА",
                color = if (enabled) Color(0xFF86EFAC) else Color(0xFFFCA5A5),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage5ActionRow(
    text: String,
    badge: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x22FFFFFF),
            focusedContainerColor = Color(0x883B82F6),
            pressedContainerColor = Color(0xAA3B82F6),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x2AFFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = badge,
                color = Color(0xFF7DD3FC),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage5Button(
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
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
        )
    }
}

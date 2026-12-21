package com.example.smarttvtuner.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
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

    ModernSideDrawer(
        title = "Рабочий стол и полки",
        subtitle = "Размер плиток, видимость полок и скрытые приложения",
        widthDp = 465
    ) {
        Text(
            text = "Размер плиток",
            color = GlassColors.TextDim,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TileSizeMode.entries.forEachIndexed { idx, mode ->
                val selected = config.tileSizeMode == mode
                GlassActionButton(
                    text = mode.label,
                    highlighted = selected,
                    onClick = { onSelectTileSize(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            item(key = "hdr_shelves") {
                Text(
                    text = "Полки под «Избранным»",
                    color = GlassColors.TextDim,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }

            item(key = "shelf_recs") {
                GlassListOption(
                    text = "Рекомендации Lampa",
                    subtitle = if (config.showRecommendationsShelf) "Показана" else "Скрыта",
                    iconKey = "cinema",
                    isSelected = config.showRecommendationsShelf,
                    onClick = { onToggleShelf(ShelfType.RECOMMENDATIONS) }
                )
            }
            item(key = "shelf_history") {
                GlassListOption(
                    text = "История просмотров",
                    subtitle = if (config.showHistoryShelf) "Показана" else "Скрыта",
                    iconKey = "update",
                    isSelected = config.showHistoryShelf,
                    onClick = { onToggleShelf(ShelfType.HISTORY) }
                )
            }
            item(key = "shelf_continue") {
                GlassListOption(
                    text = "Продолжить просмотр",
                    subtitle = if (config.showContinueWatchingShelf) "Показана" else "Скрыта",
                    iconKey = "afr",
                    isSelected = config.showContinueWatchingShelf,
                    onClick = { onToggleShelf(ShelfType.CONTINUE_WATCHING) }
                )
            }
            item(key = "shelf_media") {
                GlassListOption(
                    text = "Медиа и кинотеатры",
                    subtitle = if (config.showMediaShelf) "Показана" else "Скрыта",
                    iconKey = "desktop",
                    isSelected = config.showMediaShelf,
                    onClick = { onToggleShelf(ShelfType.MEDIA) }
                )
            }

            item(key = "hdr_hidden") {
                Text(
                    text = if (hiddenApps.isEmpty()) "Скрытые приложения (0)" else "Скрытые приложения (${hiddenApps.size})",
                    color = GlassColors.TextDim,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp)
                )
            }

            if (hiddenApps.isEmpty()) {
                item(key = "hidden_empty_hint") {
                    Text(
                        text = "Удерживайте OK на плитке, чтобы скрыть лишнее приложение.",
                        color = GlassColors.TextDim,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            } else {
                items(
                    items = hiddenApps,
                    key = { "hidden_${it.packageName}" }
                ) { app ->
                    GlassListOption(
                        text = "Вернуть ${app.label}",
                        iconKey = "hide",
                        trailingText = "Показать",
                        onClick = { onUnhideApp(app.packageName) }
                    )
                }
                if (hiddenApps.size > 1) {
                    item(key = "unhide_all") {
                        GlassListOption(
                            text = "Показать все скрытые (${hiddenApps.size})",
                            iconKey = "check",
                            onClick = onUnhideAll
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(text = "Назад", onClick = onBackToSettings)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Готово", onClick = onDismiss, highlighted = true)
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

    ModernSideDrawer(
        title = "Сеть и Bluetooth",
        subtitle = "${connectivity.networkLabel}  ·  BT: ${connectivity.bluetoothLabel}",
        widthDp = 435
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassListOption(
                text = "Wi-Fi и сеть",
                subtitle = if (connectivity.isOnline) "Онлайн · ${connectivity.networkLabel}" else "Нет подключения",
                iconKey = "wifi",
                showChevron = true,
                onClick = {
                    onDismiss()
                    onOpenWifi()
                },
                modifier = Modifier.focusRequester(firstFocus)
            )
            GlassListOption(
                text = "Bluetooth",
                subtitle = "Пульты и наушники · ${connectivity.bluetoothLabel}",
                iconKey = "bluetooth",
                showChevron = true,
                onClick = {
                    onDismiss()
                    onOpenBluetooth()
                }
            )
            GlassListOption(
                text = "Рабочий стол и полки",
                subtitle = personalizationSummary,
                iconKey = "desktop",
                showChevron = true,
                onClick = onOpenPersonalization
            )
            GlassListOption(
                text = "Системные настройки ТВ",
                subtitle = "Полное меню Android TV",
                iconKey = "sliders",
                showChevron = true,
                onClick = {
                    onDismiss()
                    onOpenAndroidSettings()
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

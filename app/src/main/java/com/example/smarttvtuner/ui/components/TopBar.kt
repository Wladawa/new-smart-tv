package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val WeatherChipShape = RoundedCornerShape(14.dp)
private val ClockShadow = Shadow(color = Color(0xCC000000), offset = Offset(0f, 2f), blurRadius = 10f)
private val WeatherTempStyle = TextStyle(
    color = Color.White,
    fontSize = 20.sp,
    fontWeight = FontWeight.Bold,
    shadow = GlassColors.ReadableTextShadow
)
private val WeatherCityStyle = TextStyle(
    color = Color(0xFFF1F5F9),
    fontSize = 14.5.sp,
    fontWeight = FontWeight.Medium,
    shadow = GlassColors.ReadableTextShadow
)

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun LauncherTopBar(
    weatherTemp: String,
    weatherCity: String,
    weatherConditionTag: String,
    isHourlyWeatherExpanded: Boolean = false,
    usbDrivesCount: Int,
    isNetworkOnline: Boolean,
    topBarEntryFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onWeatherClick: () -> Unit,
    onWeatherLongClick: () -> Unit = {},
    onUsbClick: () -> Unit,
    onIptvClick: () -> Unit,
    onNextWallpaper: () -> Unit,
    onOpenWallpaperModes: () -> Unit,
    onAiClick: () -> Unit,
    onConnectivityClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSleepClick: () -> Unit,
    onHintChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .focusRestorer(fallback = topBarEntryFocusRequester)
            .focusGroup()
            .focusProperties {
                down = downFocusRequester
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Виджет погоды без тёмной подложки в покое (подсветка только при фокусе)
        Surface(
            onClick = onWeatherClick,
            onLongClick = onWeatherLongClick,
            modifier = Modifier
                .focusRequester(topBarEntryFocusRequester)
                .onFocusChanged {
                    if (it.isFocused) {
                        onHintChange("OK — почасовой прогноз  ·  Долгое OK / Меню — сменить город")
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (
                        keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_MENU
                    ) {
                        onWeatherLongClick()
                        true
                    } else {
                        false
                    }
                },
            shape = ClickableSurfaceDefaults.shape(WeatherChipShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = GlassColors.ChipFocused,
                pressedContainerColor = GlassColors.ChipFocused,
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border.None,
                focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = WeatherChipShape)
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WeatherVectorIcon(
                    conditionTag = weatherConditionTag,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "$weatherTemp ${if (isHourlyWeatherExpanded) "▴" else "▾"}",
                        style = WeatherTempStyle
                    )
                    Text(
                        text = weatherCity,
                        style = WeatherCityStyle
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (usbDrivesCount > 0) {
                Surface(
                    onClick = onUsbClick,
                    modifier = Modifier.onFocusChanged {
                        if (it.isFocused) onHintChange("OK — открыть файлы с USB-накопителя")
                    },
                    shape = ClickableSurfaceDefaults.shape(WeatherChipShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0x440EA5E9),
                        focusedContainerColor = GlassColors.ChipFocused,
                        pressedContainerColor = GlassColors.ChipFocused,
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color(0x667DD3FC)), shape = WeatherChipShape),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = WeatherChipShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.07f)
                ) {
                    Text(
                        text = if (usbDrivesCount > 1) "💾 USB ($usbDrivesCount)" else "💾 USB",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                    )
                }
            }
            TopBarActionIcon(
                iconKey = "iptv",
                label = "ТВ",
                hint = "OK — бесплатное встроенное ТВ и ваши плейлисты",
                onFocusedHint = onHintChange,
                onClick = onIptvClick
            )
            TopBarActionIcon(
                iconKey = "wallpaper",
                label = "Обои",
                hint = "OK — следующие обои  ·  Долгое OK — выбрать коллекцию",
                onFocusedHint = onHintChange,
                onClick = onNextWallpaper,
                onLongClick = onOpenWallpaperModes
            )
            TopBarActionIcon(
                iconKey = "ai",
                label = "Поиск кино",
                hint = "OK — голосовой поиск фильмов и помощник",
                onFocusedHint = onHintChange,
                onClick = onAiClick
            )
            TopBarActionIcon(
                iconKey = if (isNetworkOnline) "wifi" else "wifi_off",
                label = "Сеть",
                hint = "OK — Wi-Fi, Bluetooth и внешний вид рабочего стола",
                onFocusedHint = onHintChange,
                onClick = onConnectivityClick
            )
            TopBarActionIcon(
                iconKey = "settings",
                label = "Настройки",
                hint = "OK — установка кинотеатров, обои, главный экран и обновления",
                onFocusedHint = onHintChange,
                onClick = onSettingsClick
            )
            TopBarActionIcon(
                iconKey = "sleep",
                label = "Сон",
                hint = "OK — ночные часы и выключение экрана",
                onFocusedHint = onHintChange,
                onClick = onSleepClick
            )
            GlowingClock(modifier = Modifier.padding(start = 10.dp, end = 4.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarActionIcon(
    iconKey: String,
    label: String,
    hint: String,
    onFocusedHint: (String) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val pillShape = RoundedCornerShape(24.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocusedHint(hint)
            }
            .onPreviewKeyEvent { keyEvent ->
                if (
                    onLongClick != null &&
                    keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_MENU
                ) {
                    onLongClick()
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(if (isFocused) pillShape else CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = GlassColors.ChipFocused,
            pressedContainerColor = GlassColors.ChipFocused,
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = pillShape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f)
    ) {
        if (isFocused) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopBarVectorIcon(
                    iconKey = iconKey,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        } else {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                TopBarVectorIcon(
                    iconKey = iconKey,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
fun GlowingClock(
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 36f,
    glowEnabled: Boolean = true
) {
    val formatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var timeText by remember { mutableStateOf(formatter.format(Date())) }

    // Обновляем часы строго на границе минуты (0% нагрузки CPU/GPU в покое вместо 60 FPS анимации)
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            timeText = formatter.format(Date(now))
            val msUntilNextMinute = (60_000L - (now % 60_000L)).coerceIn(500L, 60_000L)
            delay(msUntilNextMinute)
        }
    }

    val clockStyle = remember(fontSizeSp, glowEnabled) {
        TextStyle(
            color = if (glowEnabled) Color.White else Color(0xFFB0B0B0),
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            fontFeatureSettings = "tnum",
            shadow = if (glowEnabled) ClockShadow else null
        )
    }

    Text(
        text = timeText,
        modifier = modifier,
        style = clockStyle
    )
}

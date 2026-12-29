package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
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

private val PillShape = RoundedCornerShape(50)
private val ClockShadow = Shadow(color = Color(0xCC000000), offset = Offset(0f, 2f), blurRadius = 10f)

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun LauncherTopBar(
    weatherTemp: String,
    weatherCity: String,
    weatherConditionTag: String,
    isHourlyWeatherExpanded: Boolean = false,
    usbDrivesCount: Int,
    isNetworkOnline: Boolean,
    isCableTvAvailable: Boolean = false,
    topBarEntryFocusRequester: FocusRequester,
    downFocusRequester: FocusRequester,
    onWeatherClick: () -> Unit,
    onWeatherLongClick: () -> Unit = {},
    onUsbClick: () -> Unit,
    onIptvClick: () -> Unit,
    onCableTvClick: () -> Unit = {},
    onCableTvLongClick: () -> Unit = {},
    onNextWallpaper: () -> Unit,
    onOpenWallpaperModes: () -> Unit,
    onAiClick: () -> Unit,
    onConnectivityClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSleepClick: () -> Unit,
    onHintChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var weatherFocused by remember { mutableStateOf(false) }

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
        // Современная капсула погоды в стиле активной темы (Google TV / Кинотеатр / Бирюза)
        Surface(
            onClick = onWeatherClick,
            onLongClick = onWeatherLongClick,
            modifier = Modifier
                .focusRequester(topBarEntryFocusRequester)
                .onFocusChanged {
                    weatherFocused = it.isFocused
                    if (it.isFocused) {
                        onHintChange("OK — прогноз на 3 дня  ·  Долгое OK / Меню — сменить город")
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
            shape = ClickableSurfaceDefaults.shape(PillShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassColors.OverlayTop.copy(alpha = 0.52f),
                focusedContainerColor = GlassColors.FocusPillContainer,
                pressedContainerColor = GlassColors.FocusPillContainer,
                contentColor = Color.White,
                focusedContentColor = GlassColors.FocusPillContent
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border.None,
                focusedBorder = Border.None
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)
        ) {
            Row(
                modifier = Modifier
                    .then(
                        if (!weatherFocused) {
                            Modifier.border(1.dp, GlassColors.TopSpecularBrush, PillShape)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WeatherVectorIcon(
                    conditionTag = weatherConditionTag,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "$weatherTemp ${if (isHourlyWeatherExpanded) "▴" else "▾"}",
                        color = if (weatherFocused) GlassColors.FocusPillContent else Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp
                    )
                    Text(
                        text = weatherCity,
                        color = if (weatherFocused) GlassColors.FocusPillSubtitle else GlassColors.TextMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Парящий док действий в едином стиле со шторками и Hero-окнами
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (usbDrivesCount > 0) {
                var usbFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = onUsbClick,
                    modifier = Modifier.onFocusChanged {
                        usbFocused = it.isFocused
                        if (it.isFocused) onHintChange("OK — открыть файлы с USB-накопителя")
                    },
                    shape = ClickableSurfaceDefaults.shape(PillShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = GlassColors.OverlayTop.copy(alpha = 0.62f),
                        focusedContainerColor = GlassColors.FocusPillContainer,
                        pressedContainerColor = GlassColors.FocusPillContainer,
                        contentColor = Color.White,
                        focusedContentColor = GlassColors.FocusPillContent
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border.None,
                        focusedBorder = Border.None
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
                ) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (!usbFocused) {
                                    Modifier.border(1.dp, GlassColors.TopSpecularBrush, PillShape)
                                } else {
                                    Modifier
                                }
                            )
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MenuVectorIcon(
                            iconKey = "desktop",
                            tint = if (usbFocused) GlassColors.FocusPillContent else GlassColors.SuccessMint,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (usbDrivesCount > 1) "USB ($usbDrivesCount)" else "USB",
                            color = if (usbFocused) GlassColors.FocusPillContent else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(GlassColors.OverlayTop.copy(alpha = 0.56f))
                    .border(1.dp, GlassColors.TopSpecularBrush, PillShape)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopBarActionIcon(
                    menuIconKey = "cinema",
                    label = "ТВ",
                    hint = "OK — бесплатное встроенное ТВ и ваши плейлисты",
                    onFocusedHint = onHintChange,
                    onClick = onIptvClick
                )
                if (isCableTvAvailable) {
                    TopBarActionIcon(
                        menuIconKey = "cable",
                        label = "Кабель",
                        hint = "OK — кабельное цифровое ТВ (DVB-C / T2)  ·  Долгое OK / Меню — входы и поиск каналов",
                        onFocusedHint = onHintChange,
                        onClick = onCableTvClick,
                        onLongClick = onCableTvLongClick
                    )
                }
                TopBarActionIcon(
                    menuIconKey = "wallpaper",
                    label = "Обои",
                    hint = "OK — следующие обои  ·  Долгое OK — выбрать коллекцию",
                    onFocusedHint = onHintChange,
                    onClick = onNextWallpaper,
                    onLongClick = onOpenWallpaperModes
                )
                TopBarActionIcon(
                    menuIconKey = "sparkles",
                    label = "ИИ-агент",
                    hint = "OK — голосовой ИИ-агент: кино, настройки и помощь",
                    onFocusedHint = onHintChange,
                    onClick = onAiClick
                )
                TopBarActionIcon(
                    menuIconKey = "wifi",
                    label = if (isNetworkOnline) "Сеть" else "Нет сети",
                    hint = "OK — Wi-Fi, Bluetooth и внешний вид рабочего стола",
                    idleTintOverride = if (isNetworkOnline) null else GlassColors.AccentAmber,
                    onFocusedHint = onHintChange,
                    onClick = onConnectivityClick
                )
                TopBarActionIcon(
                    menuIconKey = "sliders",
                    label = "Настройки",
                    hint = "OK — кинотеатры, оформление, обои и обновления",
                    onFocusedHint = onHintChange,
                    onClick = onSettingsClick
                )
                TopBarActionIcon(
                    menuIconKey = "sleep",
                    label = "Сон",
                    hint = "OK — ночные часы и выключение экрана",
                    onFocusedHint = onHintChange,
                    onClick = onSleepClick
                )
            }

            GlowingClock(modifier = Modifier.padding(start = 4.dp, end = 2.dp))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TopBarActionIcon(
    menuIconKey: String,
    label: String,
    hint: String,
    idleTintOverride: Color? = null,
    onFocusedHint: (String) -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val iconTint = when {
        isFocused -> GlassColors.FocusPillContent
        idleTintOverride != null -> idleTintOverride
        else -> Color(0xFFE2E8F0)
    }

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
        shape = ClickableSurfaceDefaults.shape(if (isFocused) PillShape else CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = GlassColors.FocusPillContainer,
            pressedContainerColor = GlassColors.FocusPillContainer,
            contentColor = Color.White,
            focusedContentColor = GlassColors.FocusPillContent
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        if (isFocused) {
            Row(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MenuVectorIcon(
                    iconKey = menuIconKey,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = label,
                    color = GlassColors.FocusPillContent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        } else {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center
            ) {
                MenuVectorIcon(
                    iconKey = menuIconKey,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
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
            fontWeight = FontWeight.Light,
            letterSpacing = 1.6.sp,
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

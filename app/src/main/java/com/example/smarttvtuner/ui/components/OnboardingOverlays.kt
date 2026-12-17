package com.example.smarttvtuner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.WhatsNewRelease
import com.example.smarttvtuner.model.DefaultLauncherState
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun WhatsNewOverlay(
    release: WhatsNewRelease,
    onOpenUserGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val okFocus = remember { FocusRequester() }
    LaunchedEffect(release.versionCode) {
        delay(60)
        runCatching { okFocus.requestFocus() }
    }

    val cardShape = RoundedCornerShape(13.dp)
    GlassPanelContainer(
        title = "✨ New Smart обновился до v${release.versionName}",
        subtitle = release.headline,
        maxWidthDp = 700
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 310.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = release.tips,
                key = { idx, tip -> "${idx}_${tip.title}" },
                contentType = { _, _ -> "whats_new_tip" }
            ) { _, tip ->
                Surface(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth(),
                    shape = ClickableSurfaceDefaults.shape(cardShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color(0x221E293B),
                        focusedContainerColor = Color(0x522563EB),
                        pressedContainerColor = Color(0x522563EB),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, Color(0x2AFFFFFF)), shape = cardShape),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = cardShape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "${tip.emoji} ${tip.title}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tip.description,
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "👉 Как пользоваться: ${tip.howToUse}",
                            color = Color(0xFF7DD3FC),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 17.5.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = "📖 ВСЕ ПОДСКАЗКИ",
                onClick = onOpenUserGuide
            )
            GlassActionButton(
                text = "✅ ПОНЯТНО, СМОТРЕТЬ ТВ",
                highlighted = true,
                onClick = onDismiss,
                modifier = Modifier.focusRequester(okFocus)
            )
        }
    }
}

@Composable
fun WelcomeWizardOverlay(
    launcherState: DefaultLauncherState,
    isLampaInstalled: Boolean,
    isSmartTubeInstalled: Boolean,
    installingAggregatorId: String?,
    onOpenRestrictedSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onInstallLampa: () -> Unit,
    onInstallSmartTube: () -> Unit,
    onTestVoice: () -> Unit,
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(step) {
        delay(60)
        runCatching { primaryFocus.requestFocus() }
    }

    val stepTitle = when (step) {
        0 -> "👋 Добро пожаловать в New Smart! · Шаг 1 из 3"
        1 -> "🎬 Кино и YouTube без рекламы · Шаг 2 из 3"
        else -> "🎙️ Пульт и голосовой поиск · Шаг 3 из 3"
    }
    val stepSubtitle = when (step) {
        0 -> "Сделайте экран «Домой» удобным: нажмите кнопку ниже, чтобы запускать New Smart сразу"
        1 -> "Установите бесплатный кинотеатр и YouTube без рекламы в 1 клик"
        else -> "Запомните 3 простых действия на пульте — и всё готово к просмотру"
    }

    GlassPanelContainer(
        title = stepTitle,
        subtitle = stepSubtitle,
        maxWidthDp = 660
    ) {
        // Индикатор шагов
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            repeat(3) { idx ->
                Box(
                    modifier = Modifier
                        .size(width = if (idx == step) 28.dp else 10.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(if (idx == step) GlassColors.AccentCyan else Color(0x44FFFFFF))
                )
            }
        }

        when (step) {
            0 -> {
                if (launcherState.isEffectivelyActive) {
                    GlassListOption(
                        text = "✅ New Smart уже работает как главный экран ТВ!",
                        isSelected = true,
                        onClick = { step = 1 },
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                } else if (launcherState.needsRestrictedSettingsHint) {
                    Text(
                        text = "На этом телевизоре (${launcherState.osDisplayName}) достаточно выполнить 2 простых шага:",
                        color = Color(0xFFE2E8F0),
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    GlassListOption(
                        text = "Шаг 1. Откройте карточку приложения → нажмите ⋮ (справа вверху) → Разрешить настройки",
                        onClick = onOpenRestrictedSettings,
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    GlassListOption(
                        text = "Шаг 2. Включите пункт «New Smart» в списке помощников кнопки «Домой»",
                        onClick = onOpenAccessibility
                    )
                } else {
                    GlassListOption(
                        text = "🏠 Сделать New Smart главным экраном (в 1 нажатие)",
                        isSelected = true,
                        onClick = onSetDefaultLauncher,
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    GlassActionButton(text = "ПРОПУСТИТЬ НАСТРОЙКУ", onClick = onFinish)
                    GlassActionButton(
                        text = "ДАЛЕЕ →",
                        highlighted = true,
                        onClick = { step = 1 }
                    )
                }
            }

            1 -> {
                val lampaLabel = when {
                    installingAggregatorId == "lampa" -> "⏳ Устанавливаю Lampa и готовый пресет фильмов..."
                    isLampaInstalled -> "✅ Lampa уже установлена (кино, сериалы, новинки)"
                    else -> "⬇️ Установить Lampa в 1 клик (фильмы и сериалы с готовыми настройками)"
                }
                val stLabel = when {
                    installingAggregatorId == "smarttube" -> "⏳ Устанавливаю SmartTube..."
                    isSmartTubeInstalled -> "✅ SmartTube уже установлен (YouTube без рекламы)"
                    else -> "⬇️ Установить SmartTube (YouTube без рекламы)"
                }

                GlassListOption(
                    text = lampaLabel,
                    isSelected = isLampaInstalled,
                    onClick = onInstallLampa,
                    modifier = Modifier.focusRequester(primaryFocus)
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlassListOption(
                    text = stLabel,
                    isSelected = isSmartTubeInstalled,
                    onClick = onInstallSmartTube
                )

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    GlassActionButton(text = "← НАЗАД", onClick = { step = 0 })
                    GlassActionButton(
                        text = "ДАЛЕЕ →",
                        highlighted = true,
                        onClick = { step = 2 }
                    )
                }
            }

            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "• 🎙️ Кнопка микрофона на пульте (или ✨ вверху экрана) — скажите название фильма, и мы сразу покажем постеры.",
                        color = Color(0xFFE2E8F0),
                        fontSize = 14.sp
                    )
                    Text(
                        text = "• ▲ Вверх с главного экрана — ТВ-каналы без настроек, прогноз погоды, смена красивых обоев и настройки.",
                        color = Color(0xFFE2E8F0),
                        fontSize = 14.sp
                    )
                    Text(
                        text = "• Долгое нажатие OK на любой плитке — закрепить в Избранном, передвинуть или скрыть лишнее.",
                        color = Color(0xFFE2E8F0),
                        fontSize = 14.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionButton(text = "← НАЗАД", onClick = { step = 1 })
                        GlassActionButton(text = "🎙️ ПРОВЕРИТЬ ГОЛОС", onClick = onTestVoice)
                    }
                    GlassActionButton(
                        text = "🎉 НАЧАТЬ СМОТРЕТЬ ТВ",
                        highlighted = true,
                        onClick = onFinish,
                        modifier = Modifier.focusRequester(primaryFocus)
                    )
                }
            }
        }
    }
}

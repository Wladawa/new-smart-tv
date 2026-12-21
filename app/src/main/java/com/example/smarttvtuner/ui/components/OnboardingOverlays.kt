package com.example.smarttvtuner.ui.components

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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

    val cardShape = RoundedCornerShape(16.dp)
    GlassPanelContainer(
        title = "Что нового в v${release.versionName}",
        subtitle = release.headline,
        headerIconKey = "sparkles",
        maxWidthDp = 760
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
                var isFocused by remember { mutableStateOf(false) }
                Surface(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused },
                    shape = ClickableSurfaceDefaults.shape(cardShape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = GlassColors.IdleRowFill,
                        focusedContainerColor = GlassColors.FocusPillContainer,
                        pressedContainerColor = GlassColors.FocusPillContainer,
                        contentColor = Color.White,
                        focusedContentColor = GlassColors.FocusPillContent
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border.None,
                        focusedBorder = Border.None
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isFocused) Color(0x140D1117) else Color(0x14FFFFFF)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            MenuVectorIcon(
                                iconKey = pickTipIconKey(tip.title),
                                tint = if (isFocused) GlassColors.FocusPillContent else Color(0xFFE2E8F0),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stripLeadingEmoji(tip.title),
                                color = if (isFocused) GlassColors.FocusPillContent else Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tip.description,
                                color = if (isFocused) GlassColors.FocusPillSubtitle else Color(0xFFCBD5E1),
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            Text(
                                text = "Как пользоваться: ${tip.howToUse}",
                                color = if (isFocused) GlassColors.FocusPillContent else GlassColors.BorderFocused,
                                fontSize = 12.8.sp,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = "Все подсказки",
                onClick = onOpenUserGuide
            )
            GlassActionButton(
                text = "Понятно, смотреть ТВ",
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
    weatherCity: String,
    weatherTemp: String,
    weatherConditionTag: String,
    isLampaInstalled: Boolean,
    isTorrServeInstalled: Boolean = false,
    isSmartTubeInstalled: Boolean,
    coreStackStatus: com.example.smarttvtuner.CoreStackStatus = com.example.smarttvtuner.CoreStackStatus(),
    isBootstrappingCoreStack: Boolean = false,
    coreStackProgressText: String? = null,
    installingAggregatorId: String?,
    isCityVoiceListening: Boolean,
    onboardingVoiceStatus: String?,
    onboardingVoicePassed: Boolean,
    onboardingVoiceFailed: Boolean,
    onOpenRestrictedSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onSetDefaultLauncher: () -> Unit,
    onInstallLampa: () -> Unit,
    onInstallTorrServe: () -> Unit = {},
    onInstallSmartTube: () -> Unit,
    onBootstrapCoreStackAll: () -> Unit = {},
    onVoicePickCity: () -> Unit,
    onAutoDetectCityNoMic: () -> Unit,
    onOpenCityPicker: () -> Unit,
    onFinish: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    val primaryFocus = remember { FocusRequester() }
    val finishFocus = remember { FocusRequester() }

    LaunchedEffect(step) {
        delay(60)
        runCatching { primaryFocus.requestFocus() }
    }

    LaunchedEffect(onboardingVoicePassed, step) {
        if (step == 2 && onboardingVoicePassed) {
            delay(80)
            runCatching { finishFocus.requestFocus() }
        }
    }

    val heroTitle = when (step) {
        0 -> "Главный экран ТВ"
        1 -> "Базовый стек: ТВ, кино и YouTube"
        else -> "Для какого города показывать погоду?"
    }
    val heroSubtitle = when (step) {
        0 -> "Настройте запуск New Smart по кнопке «Домой», чтобы не искать приложение каждый раз."
        1 -> "Встроенное IPTV уже работает. В одно нажатие доустановим Lampa, TorrServe (${coreStackStatus.recommendedTorrServeCacheMb} МБ RAM) и SmartTube и свяжем их."
        else -> "Назовите город голосом — мы сразу настроим погоду и проверим микрофон пульта."
    }
    val heroIconKey = when (step) {
        0 -> "home"
        1 -> "cinema"
        else -> "mic"
    }

    GlassPanelContainer(
        title = "",
        maxWidthDp = 840
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Левая колонка Hero: прогресс шагов + крупный визуал + спокойная типографика
            Column(
                modifier = Modifier.weight(0.43f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        Box(
                            modifier = Modifier
                                .size(width = if (idx == step) 30.dp else 8.dp, height = 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == step) GlassColors.FocusPillContainer else Color(0x36FFFFFF)
                                )
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Шаг ${step + 1} из 3",
                        color = GlassColors.TextDim,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0x16FFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    if (step == 2) {
                        WeatherVectorIcon(
                            conditionTag = weatherConditionTag,
                            modifier = Modifier.size(54.dp)
                        )
                    } else {
                        MenuVectorIcon(
                            iconKey = heroIconKey,
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Text(
                    text = heroTitle,
                    color = Color.White,
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = heroSubtitle,
                    color = GlassColors.TextDim,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )

                if (step == 2) {
                    val tempBadge = if (weatherTemp.isNotBlank() && weatherTemp != "--°C") " · $weatherTemp" else ""
                    Text(
                        text = "Сейчас: $weatherCity$tempBadge",
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x16FFFFFF))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Правая колонка: чистые действия без лишних рамок
            Column(
                modifier = Modifier.weight(0.57f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (step) {
                    0 -> {
                        if (launcherState.isEffectivelyActive) {
                            GlassListOption(
                                text = "New Smart уже главный экран",
                                subtitle = "Нажмите OK, чтобы перейти дальше",
                                iconKey = "check",
                                isSelected = true,
                                onClick = { step = 1 },
                                modifier = Modifier.focusRequester(primaryFocus)
                            )
                        } else if (launcherState.needsRestrictedSettingsHint) {
                            GlassListOption(
                                text = "Разрешить ограниченные настройки",
                                subtitle = "Откройте карточку приложения → ⋮ → Разрешить",
                                iconKey = "sliders",
                                onClick = onOpenRestrictedSettings,
                                modifier = Modifier.focusRequester(primaryFocus)
                            )
                            GlassListOption(
                                text = "Включить перехват кнопки «Домой»",
                                subtitle = "Откроется список специальных возможностей",
                                iconKey = "home",
                                onClick = onOpenAccessibility
                            )
                        } else {
                            GlassListOption(
                                text = "Сделать главным экраном",
                                subtitle = "Включается автоматически в одно нажатие",
                                iconKey = "home",
                                isSelected = true,
                                onClick = onSetDefaultLauncher,
                                modifier = Modifier.focusRequester(primaryFocus)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassActionButton(text = "Пропустить", onClick = onFinish)
                            GlassActionButton(
                                text = "Далее",
                                highlighted = true,
                                onClick = { step = 1 }
                            )
                        }
                    }

                    1 -> {
                        val lampaSub = when {
                            installingAggregatorId == "lampa" -> "Скачиваю и настраиваю пресет..."
                            isLampaInstalled -> "Установлена · связка с 127.0.0.1:8090"
                            else -> "Фильмы, сериалы и новинки в HD"
                        }
                        val tsSub = when {
                            installingAggregatorId == "torrserve" -> "Скачиваю TorrServe MatriX..."
                            isTorrServeInstalled && coreStackStatus.torrServeTuned -> "Настроен · RAM-кэш ${coreStackStatus.recommendedTorrServeCacheMb} МБ"
                            isTorrServeInstalled -> "Установлен · автонастройка кэша ${coreStackStatus.recommendedTorrServeCacheMb} МБ"
                            else -> "Торрент-движок для Lampa (${coreStackStatus.recommendedTorrServeCacheMb} МБ RAM)"
                        }
                        val stSub = when {
                            installingAggregatorId == "smarttube" -> "Идёт установка..."
                            isSmartTubeInstalled -> "Уже установлен"
                            else -> "YouTube без рекламы и со спонсор-блоком"
                        }

                        GlassListOption(
                            text = when {
                                isBootstrappingCoreStack -> "Настраиваю базу..."
                                coreStackStatus.isComplete -> "База готова (4/4) — синхронизировать"
                                else -> "Установить и настроить всё сразу"
                            },
                            subtitle = coreStackProgressText ?: if (coreStackStatus.isComplete) {
                                "Обновить пресет Lampa и RAM-кэш TorrServe"
                            } else {
                                "IPTV (✓) + Lampa + TorrServe + SmartTube в 1 клик"
                            },
                            iconKey = if (coreStackStatus.isComplete && !isBootstrappingCoreStack) "check" else "sparkles",
                            isSelected = coreStackStatus.isComplete,
                            trailingText = coreStackStatus.summaryBadge,
                            onClick = onBootstrapCoreStackAll,
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        GlassListOption(
                            text = if (isLampaInstalled) "Lampa установлена" else "Установить Lampa",
                            subtitle = lampaSub,
                            iconKey = if (isLampaInstalled) "check" else "cinema",
                            isSelected = isLampaInstalled,
                            onClick = onInstallLampa
                        )
                        GlassListOption(
                            text = if (isTorrServeInstalled) "TorrServe установлен" else "Установить TorrServe",
                            subtitle = tsSub,
                            iconKey = if (isTorrServeInstalled) "check" else "update",
                            isSelected = isTorrServeInstalled,
                            onClick = onInstallTorrServe
                        )
                        GlassListOption(
                            text = if (isSmartTubeInstalled) "SmartTube установлен" else "Установить SmartTube",
                            subtitle = stSub,
                            iconKey = if (isSmartTubeInstalled) "check" else "sparkles",
                            isSelected = isSmartTubeInstalled,
                            onClick = onInstallSmartTube
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassActionButton(text = "Назад", onClick = { step = 0 })
                            GlassActionButton(
                                text = "Далее",
                                highlighted = true,
                                onClick = { step = 2 }
                            )
                        }
                    }

                    else -> {
                        val voiceTitle = when {
                            isCityVoiceListening -> "Слушаю... Назовите город"
                            onboardingVoicePassed -> "Голос проверен"
                            else -> "Назвать город голосом"
                        }
                        val voiceSub = when {
                            isCityVoiceListening -> "Говорите прямо в пульт (например, «Киев»)"
                            onboardingVoicePassed -> "Город и микрофон успешно настроены"
                            else -> "Нажмите OK или кнопку микрофона на пульте"
                        }

                        GlassListOption(
                            text = voiceTitle,
                            subtitle = voiceSub,
                            iconKey = if (onboardingVoicePassed) "check" else "mic",
                            isSelected = onboardingVoicePassed,
                            onClick = onVoicePickCity,
                            modifier = Modifier.focusRequester(primaryFocus)
                        )
                        GlassListOption(
                            text = "Определить автоматически",
                            subtitle = "Если пульт без микрофона",
                            iconKey = "location",
                            onClick = onAutoDetectCityNoMic
                        )
                        GlassListOption(
                            text = "Выбрать из списка",
                            subtitle = "Ручной выбор города",
                            iconKey = "sliders",
                            showChevron = true,
                            onClick = onOpenCityPicker
                        )

                        if (!onboardingVoiceStatus.isNullOrBlank()) {
                            val statusBg = when {
                                onboardingVoicePassed -> Color(0x2634D399)
                                onboardingVoiceFailed -> Color(0x26F59E0B)
                                else -> Color(0x16FFFFFF)
                            }
                            val statusColor = when {
                                onboardingVoicePassed -> GlassColors.SuccessMint
                                onboardingVoiceFailed -> Color(0xFFFCD34D)
                                else -> Color(0xFFE2E8F0)
                            }
                            Text(
                                text = onboardingVoiceStatus,
                                color = statusColor,
                                fontSize = 12.8.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(statusBg)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassActionButton(text = "Назад", onClick = { step = 1 })
                            GlassActionButton(
                                text = "Начать смотреть ТВ",
                                highlighted = true,
                                onClick = onFinish,
                                modifier = Modifier.focusRequester(finishFocus)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pickTipIconKey(title: String): String {
    val t = title.lowercase()
    return when {
        t.contains("wi-fi") || t.contains("вайфай") || t.contains("сет") -> "wifi"
        t.contains("погод") || t.contains("город") -> "location"
        t.contains("жанр") || t.contains("lampa") || t.contains("фильм") || t.contains("кино") -> "cinema"
        t.contains("голос") || t.contains("микрофон") -> "mic"
        t.contains("настрой") || t.contains("подпис") -> "sliders"
        t.contains("iptv") || t.contains("канал") -> "afr"
        else -> "sparkles"
    }
}

private fun stripLeadingEmoji(raw: String): String {
    return raw.trim().replace(Regex("^[^\\p{L}\\p{N}]+"), "").trim().ifBlank { raw }
}

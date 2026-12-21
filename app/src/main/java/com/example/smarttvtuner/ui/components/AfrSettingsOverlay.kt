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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.model.AfrConfigState
import com.example.smarttvtuner.model.AfrPlayerProfile
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AfrSettingsOverlay(
    afrState: AfrConfigState,
    onApplyAllAfr: () -> Unit,
    onToggleAfrEnabled: () -> Unit,
    onToggleMatchFractional: () -> Unit,
    onToggleAllowNonSeamless: () -> Unit,
    onOpenTvDisplaySettings: () -> Unit,
    onOpenPlayerProfile: (AfrPlayerProfile) -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val primaryActionFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(55)
        runCatching { primaryActionFocus.requestFocus() }
    }

    val diag = afrState.diagnostics

    ModernSideDrawer(
        title = "Автофреймрейт (AFR)",
        subtitle = "${diag.androidVersionLabel} · ${diag.systemMatchFrameRateLabel}",
        widthDp = 520
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            // Карточка диагностики дисплея и EDID ТВ
            item(key = "afr_status") {
                val infoShape = RoundedCornerShape(12.dp)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(infoShape)
                            .background(Color(0x16FFFFFF))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Сейчас: ${diag.activeModeLabel}",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (afrState.enabled) "AFR включён" else "AFR выключен",
                                color = if (afrState.enabled) GlassColors.SuccessMint else GlassColors.TextDim,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                        if (diag.tvEdidRatesSummary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "ТВ (HDMI): ${diag.tvEdidRatesSummary}",
                                color = GlassColors.TextMuted,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    val noteText = afrState.lastApplyReport.ifBlank { diag.recommendation }
                    if (noteText.isNotBlank()) {
                        val hasReport = afrState.lastApplyReport.isNotBlank()
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(infoShape)
                                .background(if (hasReport) Color(0x2634D399) else Color(0x26F59E0B))
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = noteText,
                                color = if (hasReport) GlassColors.SuccessMint else Color(0xFFFCD34D),
                                fontSize = 12.5.sp,
                                lineHeight = 16.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            item(key = "afr_section_actions") {
                AfrSectionLabel(text = "Настройка")
            }

            item(key = "afr_apply_all") {
                GlassListOption(
                    text = if (afrState.isApplyingAll) "Настраиваю..." else "Настроить AFR везде",
                    subtitle = "Применить автофреймрейт во всех найденных плеерах",
                    iconKey = "afr",
                    onClick = onApplyAllAfr,
                    modifier = Modifier.focusRequester(primaryActionFocus)
                )
            }
            item(key = "afr_toggle_enabled") {
                GlassListOption(
                    text = "Автофреймрейт",
                    subtitle = "Подстраивать частоту ТВ под видео",
                    iconKey = "sliders",
                    trailingText = if (afrState.enabled) "Вкл" else "Выкл",
                    isSelected = afrState.enabled,
                    onClick = onToggleAfrEnabled
                )
            }
            item(key = "afr_toggle_fractional") {
                GlassListOption(
                    text = "Дробная частота 23.976",
                    subtitle = "Выкл — округлять до целых значений",
                    iconKey = "sliders",
                    trailingText = if (afrState.matchFractional) "Вкл" else "Целые",
                    isSelected = afrState.matchFractional,
                    onClick = onToggleMatchFractional
                )
            }
            item(key = "afr_toggle_non_seamless") {
                GlassListOption(
                    text = "Режимы 24p",
                    subtitle = if (afrState.allowNonSeamless) {
                        "Разрешены любые, включая переключение с миганием экрана"
                    } else {
                        "Только бесшовные, без мигания экрана"
                    },
                    iconKey = "sliders",
                    trailingText = if (afrState.allowNonSeamless) "Все" else "Бесшовные",
                    isSelected = afrState.allowNonSeamless,
                    onClick = onToggleAllowNonSeamless
                )
            }
            item(key = "afr_tv_display") {
                GlassListOption(
                    text = "Экран ТВ",
                    subtitle = "Открыть системные настройки дисплея",
                    iconKey = "desktop",
                    showChevron = true,
                    onClick = onOpenTvDisplaySettings
                )
            }

            item(key = "afr_section_players") {
                Spacer(modifier = Modifier.height(8.dp))
                AfrSectionLabel(
                    text = "Обнаруженные плееры и агрегаторы (${afrState.players.size}) — нажмите OK, чтобы открыть и проверить AFR"
                )
            }

            // Список всех установленных плееров с поддержкой AFR
            itemsIndexed(
                items = afrState.players,
                key = { _, item -> item.id },
                contentType = { _, _ -> "afr_player_card" }
            ) { _, profile ->
                AfrPlayerRowCard(
                    profile = profile,
                    onClick = { onOpenPlayerProfile(profile) }
                )
            }

            item(key = "afr_footer_note") {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Возврат частоты на главный экран: включён",
                    color = GlassColors.TextDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Нижние кнопки навигации
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassActionButton(
                text = "Назад",
                onClick = onBackToSettings
            )
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(
                text = "Закрыть",
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun AfrSectionLabel(text: String) {
    Text(
        text = text,
        color = GlassColors.TextDim,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 4.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AfrPlayerRowCard(
    profile: AfrPlayerProfile,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val badgeColor = Color(profile.badgeColorHex)
    var isFocused by remember { mutableStateOf(false) }
    val primaryTint = if (isFocused) GlassColors.FocusPillContent else Color.White
    val secondaryTint = if (isFocused) GlassColors.FocusPillSubtitle else GlassColors.TextDim

    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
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
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = profile.title,
                    color = primaryTint,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(badgeColor.copy(alpha = if (isFocused) 0.20f else 0.28f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = profile.badgeText,
                        color = primaryTint,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = profile.setupHint,
                color = secondaryTint,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
    val panelShape = RoundedCornerShape(18.dp)

    Column(
        modifier = Modifier
            .widthIn(min = 660.dp, max = 820.dp)
            .clip(panelShape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        // Шапка окна AFR
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🎞️ Автофреймрейт (AFR) для всех плееров",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${diag.androidVersionLabel} · ${diag.systemMatchFrameRateLabel}",
                    color = GlassColors.AccentBlue,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (afrState.enabled) Color(0x3810B981) else Color(0x3864748B))
                    .border(
                        1.dp,
                        if (afrState.enabled) Color(0xFF34D399) else Color(0xFF94A3B8),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (afrState.enabled) "AFR: ВКЛ" else "AFR: ВЫКЛ",
                    color = if (afrState.enabled) Color(0xFFA7F3D0) else Color(0xFFCBD5E1),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Карточка диагностики дисплея и EDID ТВ
        val infoShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(infoShape)
                .background(Color(0x2B0F172A))
                .border(1.dp, Color(0x3038BDF8), infoShape)
                .padding(horizontal = 14.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Сейчас: ${diag.activeModeLabel}",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (diag.tvEdidRatesSummary.isNotBlank()) {
                    Text(
                        text = "• ТВ (HDMI): ${diag.tvEdidRatesSummary}",
                        color = Color(0xFF7DD3FC),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            val noteText = afrState.lastApplyReport.ifBlank { diag.recommendation }
            if (noteText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = noteText,
                    color = if (afrState.lastApplyReport.isNotBlank()) Color(0xFF86EFAC) else Color(0xFFFDE68A),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Панель быстрых действий AFR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AfrControlChip(
                text = if (afrState.isApplyingAll) "⏳ Настраиваю..." else "⚡ Настроить AFR везде",
                highlighted = true,
                onClick = onApplyAllAfr,
                modifier = Modifier.focusRequester(primaryActionFocus)
            )
            AfrControlChip(
                text = if (afrState.enabled) "AFR: ВКЛ" else "AFR: ВЫКЛ",
                highlighted = afrState.enabled,
                onClick = onToggleAfrEnabled
            )
            AfrControlChip(
                text = if (afrState.matchFractional) "23.976: ВКЛ" else "23.976: ЦЕЛ.",
                highlighted = afrState.matchFractional,
                onClick = onToggleMatchFractional
            )
            AfrControlChip(
                text = if (afrState.allowNonSeamless) "24p: ВСЕ" else "24p: БЕСШ.",
                highlighted = afrState.allowNonSeamless,
                onClick = onToggleAllowNonSeamless
            )
            AfrControlChip(
                text = "📺 Экран ТВ",
                onClick = onOpenTvDisplaySettings
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Обнаруженные плееры и агрегаторы (${afrState.players.size}) — нажмите OK, чтобы открыть и проверить AFR:",
            color = Color(0xFFCBD5E1),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Список всех установленных плееров с поддержкой AFR
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 218.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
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
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Нижние кнопки навигации
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AfrControlChip(
                text = "◄ В НАСТРОЙКИ",
                onClick = onBackToSettings
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Возврат частоты на главный экран: ВКЛ",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.width(6.dp))
            AfrControlChip(
                text = "ЗАКРЫТЬ",
                onClick = onDismiss
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AfrPlayerRowCard(
    profile: AfrPlayerProfile,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val badgeColor = Color(profile.badgeColorHex)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x22FFFFFF),
            focusedContainerColor = Color(0x521E3A8A),
            pressedContainerColor = Color(0x721D4ED8),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color(0x28FFFFFF)), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = profile.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(badgeColor.copy(alpha = 0.24f))
                        .border(1.dp, badgeColor.copy(alpha = 0.72f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = profile.badgeText,
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = profile.setupHint,
                color = Color(0xFFE2E8F0),
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AfrControlChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val shape = RoundedCornerShape(10.dp)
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
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
        )
    }
}

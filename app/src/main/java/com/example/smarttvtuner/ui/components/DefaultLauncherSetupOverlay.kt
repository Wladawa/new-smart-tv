package com.example.smarttvtuner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.example.smarttvtuner.model.DefaultLauncherState
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DefaultLauncherSetupOverlay(
    launcherState: DefaultLauncherState,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenRestrictedSettingsHelp: () -> Unit,
    onRequestSystemHomeRole: () -> Unit,
    onPinViaAdb: () -> Unit,
    onToggleHomeOverride: () -> Unit,
    onReturnToStockTv: () -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(55)
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(18.dp)
    val isActive = launcherState.isEffectivelyActive

    data class SetupOption(
        val id: String,
        val title: String,
        val subtitle: String,
        val accent: Boolean = false,
        val onClick: () -> Unit
    )

    // Контекстный список: показываем ТОЛЬКО шаги, реально нужные для данного устройства и версии Android
    val options = buildList {
        if (launcherState.isGoogleTv || launcherState.isFireTv) {
            add(
                SetupOption(
                    id = "accessibility",
                    title = if (launcherState.isAccessibilityServiceEnabled) {
                        "✓ Главный экран ${launcherState.osDisplayName} (Спец. возможности включены)"
                    } else {
                        "⭐ Включить New Smart главным экраном (1 шаг)"
                    },
                    subtitle = "Откроются «Специальные возможности» → выберите «New Smart» → Вкл. Кнопка «Домой» и запуск ТВ сразу откроют New Smart.",
                    accent = !launcherState.isAccessibilityServiceEnabled,
                    onClick = onOpenAccessibilitySettings
                )
            )
            // Подсказку про «Ограниченные настройки» показываем ТОЛЬКО на Android 13+ и только пока служба выключена
            if (launcherState.needsRestrictedSettingsHint && !launcherState.isAccessibilityServiceEnabled) {
                add(
                    SetupOption(
                        id = "restricted_settings",
                        title = "🔓 Если тумблер сразу выключается: О приложении New Smart",
                        subtitle = "На Android 13/14 откройте здесь внизу «Разрешить ограниченные настройки», затем включите Спец. возможности.",
                        onClick = onOpenRestrictedSettingsHelp
                    )
                )
            }
        } else {
            // Android TV / AOSP TV: нативный системный выбор Home
            if (!launcherState.isSystemDefaultHome) {
                add(
                    SetupOption(
                        id = "role_home",
                        title = "🏠 Сделать главным экраном (${launcherState.osDisplayName})",
                        subtitle = "Открывает стандартный выбор главного экрана — выберите «New Smart» → «Всегда».",
                        accent = true,
                        onClick = onRequestSystemHomeRole
                    )
                )
            }
            if (!launcherState.isEffectivelyActive) {
                add(
                    SetupOption(
                        id = "accessibility",
                        title = "⭐ Перехват кнопки «Домой» (Спец. возможности)",
                        subtitle = "Надёжный перехват «Домой» и автозапуск New Smart без отладки по USB.",
                        accent = !launcherState.supportsStandardHomePicker,
                        onClick = onOpenAccessibilitySettings
                    )
                )
                if (launcherState.needsRestrictedSettingsHint && !launcherState.isAccessibilityServiceEnabled) {
                    add(
                        SetupOption(
                            id = "restricted_settings",
                            title = "🔓 Если тумблер сразу выключается: О приложении New Smart",
                            subtitle = "На Android 13/14 разрешите ограниченные настройки перед включением службы.",
                            onClick = onOpenRestrictedSettingsHelp
                        )
                    )
                }
            }
        }

        // Кнопку системного ADB-закрепления показываем ТОЛЬКО если включена отладка и системный Home ещё не New Smart
        if (launcherState.isUsbDebuggingEnabled && !launcherState.isSystemDefaultHome) {
            val isAndroid13Plus = launcherState.needsRestrictedSettingsHint
            add(
                SetupOption(
                    id = "adb",
                    title = when {
                        launcherState.isApplyingAdb -> "⏳ Закрепляю системно..."
                        isAndroid13Plus -> "⚡ Автонастройка главного экрана (Android 13/14)"
                        else -> "⚡ Отключить штатную оболочку (${launcherState.currentHomeLabel})"
                    },
                    subtitle = if (isAndroid13Plus) {
                        "Разрешает ограниченные настройки (ACCESS_RESTRICTED_SETTINGS), включает службу и закрепляет New Smart."
                    } else {
                        "Программно назначает New Smart главным экраном и скрывает штатную оболочку."
                    },
                    onClick = onPinViaAdb
                )
            )
        }

        if (launcherState.isAccessibilityServiceEnabled || launcherState.isGoogleTv || launcherState.isFireTv) {
            add(
                SetupOption(
                    id = "toggle_override",
                    title = if (launcherState.isHomeOverrideEnabled) {
                        "✓ Автоперехват «Домой» и автозапуск ТВ: ВКЛ"
                    } else {
                        "Автоперехват «Домой» и автозапуск ТВ: ВЫКЛ"
                    },
                    subtitle = "Автоматически возвращает на New Smart при включении ТВ и нажатии «Домой».",
                    onClick = onToggleHomeOverride
                )
            )
        }

        add(
            SetupOption(
                id = "return_stock",
                title = "↩ Вернуться в штатный ${launcherState.osDisplayName}",
                subtitle = "Восстанавливает штатный домашний экран ТВ и отключает перехват кнопки «Домой».",
                onClick = onReturnToStockTv
            )
        )
    }

    Column(
        modifier = Modifier
            .widthIn(min = 660.dp, max = 800.dp)
            .clip(panelShape)
            .background(GlassColors.OverlayBrush)
            .border(1.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        // Шапка окна
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "🏠 Сделать New Smart главным экраном",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = launcherState.deviceAutoProfileSubtitle.ifBlank {
                        "Система: ${launcherState.osDisplayName} · Отладка по USB не требуется"
                    },
                    color = GlassColors.AccentBlue,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActive) Color(0x3810B981) else Color(0x38F59E0B))
                    .border(
                        1.dp,
                        if (isActive) Color(0xFF34D399) else Color(0xFFFBBF24),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isActive) "✓ ${launcherState.shortBadge}" else "⚠ ${launcherState.shortBadge}",
                    color = if (isActive) Color(0xFFA7F3D0) else Color(0xFFFDE68A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Инфо-панель текущего статуса
        val infoShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(infoShape)
                .background(Color(0x2B0F172A))
                .border(1.dp, Color(0x3038BDF8), infoShape)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Системный Home: ${launcherState.currentHomeLabel}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "• Служба «Спец. возможности»: ${if (launcherState.isAccessibilityServiceEnabled) "ВКЛ ✓" else "ВЫКЛ"}",
                    color = if (launcherState.isAccessibilityServiceEnabled) Color(0xFF86EFAC) else Color(0xFFFDE68A),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (launcherState.statusReport.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = launcherState.statusReport,
                    color = Color(0xFFBAE6FD),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Список способов закрепления
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 264.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = options,
                key = { _, item -> item.id },
                contentType = { _, _ -> "launcher_setup_option" }
            ) { index, opt ->
                val shape = RoundedCornerShape(12.dp)
                Surface(
                    onClick = opt.onClick,
                    shape = ClickableSurfaceDefaults.shape(shape),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (opt.accent) Color(0x402563EB) else Color(0x22FFFFFF),
                        focusedContainerColor = Color(0x781D4ED8),
                        pressedContainerColor = Color(0x991D4ED8),
                        contentColor = Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(
                            BorderStroke(
                                width = if (opt.accent) 1.5.dp else 1.dp,
                                color = if (opt.accent) GlassColors.AccentBlue else Color(0x2AFFFFFF)
                            ),
                            shape = shape
                        ),
                        focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.015f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = opt.title,
                            color = Color.White,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = opt.subtitle,
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp,
                            lineHeight = 15.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LauncherDialogNavButton(text = "◄ В НАСТРОЙКИ", onClick = onBackToSettings)
            Spacer(modifier = Modifier.weight(1f))
            LauncherDialogNavButton(text = "ЗАКРЫТЬ", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LauncherDialogNavButton(
    text: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassColors.ButtonNormal,
            focusedContainerColor = GlassColors.ButtonFocused,
            pressedContainerColor = GlassColors.ButtonFocused,
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }
}

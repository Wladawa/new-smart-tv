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
import androidx.tv.material3.ExperimentalTvMaterial3Api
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

    val isActive = launcherState.isEffectivelyActive

    data class SetupOption(
        val id: String,
        val title: String,
        val subtitle: String,
        val accent: Boolean = false,
        val iconKey: String = "home",
        val isSelected: Boolean = false,
        val trailingText: String? = null,
        val onClick: () -> Unit
    )

    // Контекстный список: показываем ТОЛЬКО шаги, реально нужные для данного устройства и версии Android
    val options = buildList {
        if (launcherState.isGoogleTv || launcherState.isFireTv) {
            add(
                SetupOption(
                    id = "accessibility",
                    title = if (launcherState.isAccessibilityServiceEnabled) {
                        "Главный экран ${launcherState.osDisplayName} (Спец. возможности включены)"
                    } else {
                        "Включить New Smart главным экраном (1 шаг)"
                    },
                    subtitle = "Откроются «Специальные возможности» → выберите «New Smart» → Вкл. Кнопка «Домой» и запуск ТВ сразу откроют New Smart.",
                    accent = !launcherState.isAccessibilityServiceEnabled,
                    iconKey = "home",
                    isSelected = launcherState.isAccessibilityServiceEnabled,
                    onClick = onOpenAccessibilitySettings
                )
            )
            // Подсказку про «Ограниченные настройки» показываем ТОЛЬКО на Android 13+ и только пока служба выключена
            if (launcherState.needsRestrictedSettingsHint && !launcherState.isAccessibilityServiceEnabled) {
                add(
                    SetupOption(
                        id = "restricted_settings",
                        title = "Если тумблер сразу выключается: О приложении New Smart",
                        subtitle = "На Android 13/14 откройте здесь внизу «Разрешить ограниченные настройки», затем включите Спец. возможности.",
                        iconKey = "guide",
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
                        title = "Сделать главным экраном (${launcherState.osDisplayName})",
                        subtitle = "Открывает стандартный выбор главного экрана — выберите «New Smart» → «Всегда».",
                        accent = true,
                        iconKey = "home",
                        onClick = onRequestSystemHomeRole
                    )
                )
            }
            if (!launcherState.isEffectivelyActive) {
                add(
                    SetupOption(
                        id = "accessibility",
                        title = "Перехват кнопки «Домой» (Спец. возможности)",
                        subtitle = "Надёжный перехват «Домой» и автозапуск New Smart без отладки по USB.",
                        accent = !launcherState.supportsStandardHomePicker,
                        iconKey = "remote",
                        onClick = onOpenAccessibilitySettings
                    )
                )
                if (launcherState.needsRestrictedSettingsHint && !launcherState.isAccessibilityServiceEnabled) {
                    add(
                        SetupOption(
                            id = "restricted_settings",
                            title = "Если тумблер сразу выключается: О приложении New Smart",
                            subtitle = "На Android 13/14 разрешите ограниченные настройки перед включением службы.",
                            iconKey = "guide",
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
                        launcherState.isApplyingAdb -> "Закрепляю системно..."
                        isAndroid13Plus -> "Автонастройка главного экрана (Android 13/14)"
                        else -> "Отключить штатную оболочку (${launcherState.currentHomeLabel})"
                    },
                    subtitle = if (isAndroid13Plus) {
                        "Разрешает ограниченные настройки (ACCESS_RESTRICTED_SETTINGS), включает службу и закрепляет New Smart."
                    } else {
                        "Программно назначает New Smart главным экраном и скрывает штатную оболочку."
                    },
                    iconKey = "sliders",
                    onClick = onPinViaAdb
                )
            )
        }

        if (launcherState.isAccessibilityServiceEnabled || launcherState.isGoogleTv || launcherState.isFireTv) {
            add(
                SetupOption(
                    id = "toggle_override",
                    title = "Автоперехват «Домой» и автозапуск ТВ",
                    subtitle = "Автоматически возвращает на New Smart при включении ТВ и нажатии «Домой».",
                    iconKey = "sliders",
                    trailingText = if (launcherState.isHomeOverrideEnabled) "Вкл" else "Выкл",
                    isSelected = launcherState.isHomeOverrideEnabled,
                    onClick = onToggleHomeOverride
                )
            )
        }

        add(
            SetupOption(
                id = "return_stock",
                title = "Вернуться в штатный ${launcherState.osDisplayName}",
                subtitle = "Восстанавливает штатный домашний экран ТВ и отключает перехват кнопки «Домой».",
                iconKey = "desktop",
                onClick = onReturnToStockTv
            )
        )
    }

    ModernSideDrawer(
        title = "Сделать New Smart главным экраном",
        subtitle = launcherState.deviceAutoProfileSubtitle.ifBlank {
            "Система: ${launcherState.osDisplayName} · Отладка по USB не требуется"
        },
        widthDp = 520
    ) {
        // Инфо-панель текущего статуса
        val infoShape = RoundedCornerShape(12.dp)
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
                    text = "Статус",
                    color = GlassColors.TextDim,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = launcherState.shortBadge,
                    color = if (isActive) GlassColors.SuccessMint else Color(0xFFFCD34D),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Системный Home: ${launcherState.currentHomeLabel}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Служба «Спец. возможности»: ${if (launcherState.isAccessibilityServiceEnabled) "включена" else "выключена"}",
                color = if (launcherState.isAccessibilityServiceEnabled) GlassColors.SuccessMint else Color(0xFFFCD34D),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            if (launcherState.statusReport.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = launcherState.statusReport,
                    color = GlassColors.TextMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Список способов закрепления
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            itemsIndexed(
                items = options,
                key = { _, item -> item.id },
                contentType = { _, _ -> "launcher_setup_option" }
            ) { index, opt ->
                GlassListOption(
                    text = opt.title,
                    subtitle = opt.subtitle,
                    iconKey = opt.iconKey,
                    trailingText = opt.trailingText,
                    isSelected = opt.isSelected,
                    onClick = opt.onClick,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassActionButton(text = "Назад", onClick = onBackToSettings)
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

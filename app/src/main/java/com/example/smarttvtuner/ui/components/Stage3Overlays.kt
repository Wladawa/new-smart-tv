package com.example.smarttvtuner.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.example.smarttvtuner.RemoteButtonBinding
import com.example.smarttvtuner.RemoteButtonPolicy
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.system.UsbDriveInfo
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

@Composable
private fun Stage3SectionLabel(text: String) {
    Text(
        text = text,
        color = GlassColors.TextDim,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RemoteButtonsOverlay(
    bindings: List<RemoteButtonBinding>,
    isCapturing: Boolean,
    capturedKeyCode: Int?,
    isAccessibilityEnabled: Boolean,
    quickApps: List<TvAppItem>,
    onStartCapture: () -> Unit,
    onCancelCapture: () -> Unit,
    onSaveBinding: (keyCode: Int, actionId: String, actionLabel: String) -> Unit,
    onRemoveBinding: (keyCode: Int) -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPresetKeyCode by remember(capturedKeyCode) { mutableStateOf(capturedKeyCode) }
    val activeKeyCode = capturedKeyCode ?: selectedPresetKeyCode
    val mainFocus = remember { FocusRequester() }
    val actionFocus = remember { FocusRequester() }

    LaunchedEffect(activeKeyCode, isCapturing) {
        delay(60)
        if (activeKeyCode != null) {
            runCatching { actionFocus.requestFocus() }
        } else {
            runCatching { mainFocus.requestFocus() }
        }
    }

    ModernSideDrawer(
        title = "Кнопки пульта",
        subtitle = if (isAccessibilityEnabled) {
            "Служба New Smart активна — перехватывает Netflix, Prime, Live TV и цветные кнопки поверх любых приложений."
        } else {
            null
        },
        widthDp = 500
    ) {
        if (!isAccessibilityEnabled) {
            Text(
                text = "Подсказка: включите «Спец. возможности → New Smart», чтобы перехват работал поверх всех приложений.",
                color = GlassColors.AccentAmber,
                fontSize = 13.5.sp,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        when {
            isCapturing -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassColors.SelectedRowFill)
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MenuVectorIcon(
                            iconKey = "remote",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Нажмите любую кнопку на пульте",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Например: Netflix, Prime Video, Live TV, GUIDE или цветную кнопку.\nСистемные стрелки, OK, Назад, Домой и Громкость защищены.",
                            color = GlassColors.TextDim,
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    GlassActionButton(
                        text = "Отмена",
                        onClick = onCancelCapture,
                        modifier = Modifier.focusRequester(mainFocus)
                    )
                }
            }

            activeKeyCode != null -> {
                val keyLabel = RemoteButtonPolicy.describeKeyCode(activeKeyCode)
                Text(
                    text = "Выбрана кнопка: $keyLabel — выберите действие:",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(10.dp))

                val actionChoices = remember(quickApps) {
                    buildList {
                        add(Triple(RemoteButtonPolicy.ACTION_LAUNCH_IPTV, "Встроенное IPTV", "desktop"))
                        add(Triple(RemoteButtonPolicy.ACTION_LAUNCH_CABLE_TV, "Кабельное цифровое ТВ (DVB-C / T2)", "cable"))
                        add(Triple(RemoteButtonPolicy.ACTION_OPEN_LAMPA, "Открыть LAMPA (с прогревом TorrServe)", "cinema"))
                        add(Triple(RemoteButtonPolicy.ACTION_OPEN_SMARTTUBE, "Открыть SmartTube / YouTube", "cinema"))
                        add(Triple(RemoteButtonPolicy.ACTION_LAUNCH_AI_VOICE, "ИИ-помощник (голосовой ввод)", "mic"))
                        add(Triple(RemoteButtonPolicy.ACTION_NEXT_WALLPAPER, "Переключить HD-обои", "wallpaper"))
                        add(Triple(RemoteButtonPolicy.ACTION_SLEEP_NOW, "Режим сна (ночные часы)", "sleep"))
                        quickApps.take(10).forEach { app ->
                            add(Triple("${RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX}${app.packageName}", "Открыть: ${app.label}", "phone"))
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = actionChoices,
                        key = { _, (id, _, _) -> id }
                    ) { idx, (actionId, actionLabel, actionIcon) ->
                        GlassListOption(
                            text = actionLabel,
                            iconKey = actionIcon,
                            onClick = {
                                onSaveBinding(activeKeyCode, actionId, actionLabel)
                                selectedPresetKeyCode = null
                            },
                            modifier = if (idx == 0) Modifier.focusRequester(actionFocus) else Modifier
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    GlassActionButton(
                        text = "Назад к списку",
                        onClick = {
                            selectedPresetKeyCode = null
                            onCancelCapture()
                        }
                    )
                }
            }

            else -> {
                GlassListOption(
                    text = "Назначить кнопку пульта",
                    subtitle = "Нажмите кнопку на пульте: Netflix, Prime, Live TV...",
                    iconKey = "remote",
                    isSelected = true,
                    showChevron = true,
                    onClick = onStartCapture,
                    modifier = Modifier.focusRequester(mainFocus)
                )

                Spacer(modifier = Modifier.height(14.dp))
                Stage3SectionLabel("Быстрый выбор стандартных кнопок")
                Spacer(modifier = Modifier.height(8.dp))
                val quickPresets = remember {
                    listOf(
                        RemoteButtonPolicy.KEYCODE_BRANDED_NETFLIX to "Netflix",
                        RemoteButtonPolicy.KEYCODE_BRANDED_PRIME to "Prime Video",
                        RemoteButtonPolicy.KEYCODE_BRANDED_PATCHWALL to "PatchWall",
                        170 to "Live TV",
                        183 to "Красная",
                        184 to "Зелёная",
                        185 to "Жёлтая",
                        186 to "Синяя",
                        172 to "Guide"
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(items = quickPresets, key = { it.first }) { (code, label) ->
                        GlassActionButton(
                            text = label,
                            onClick = { selectedPresetKeyCode = code }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                if (bindings.isEmpty()) {
                    Text(
                        text = "Пока нет переназначенных кнопок. Нажмите «Назначить кнопку пульта» выше или выберите цветную кнопку.",
                        color = GlassColors.TextDim,
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.weight(1f))
                } else {
                    Stage3SectionLabel("Активные правила (OK — удалить правило)")
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(items = bindings, key = { it.keyCode }) { b ->
                            GlassListOption(
                                text = "${b.keyLabel}  →  ${b.actionLabel}",
                                iconKey = "trash",
                                trailingText = "Удалить",
                                onClick = { onRemoveBinding(b.keyCode) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassActionButton(text = "В настройки", onClick = onBackToSettings)
                    Spacer(modifier = Modifier.weight(1f))
                    GlassActionButton(text = "Закрыть", onClick = onDismiss)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun UsbStorageOverlay(
    drives: List<UsbDriveInfo>,
    usbApps: List<TvAppItem>,
    onOpenWithApp: (TvAppItem) -> Unit,
    onOpenSystemStorage: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { firstFocus.requestFocus() }
    }

    ModernSideDrawer(
        title = "USB-накопители",
        subtitle = "Подключённые флешки и диски",
        widthDp = 500
    ) {
        if (drives.isEmpty()) {
            Text(
                text = "Съёмные USB-флешки или диски сейчас не обнаружены.",
                color = GlassColors.TextDim,
                fontSize = 14.5.sp
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                drives.forEach { d ->
                    val spaceText = if (d.totalGb.isNotBlank()) "Свободно ${d.freeGb} из ${d.totalGb}" else null
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(GlassColors.IdleRowFill)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = d.label,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (spaceText != null) {
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = spaceText,
                                color = GlassColors.TextDim,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        Stage3SectionLabel("Открыть видео и файлы с флешки")
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(
                items = usbApps,
                key = { _, app -> app.packageName }
            ) { idx, app ->
                GlassListOption(
                    text = "Открыть в ${app.label}",
                    iconKey = "cinema",
                    showChevron = true,
                    onClick = { onOpenWithApp(app) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
            item(key = "sys_storage") {
                GlassListOption(
                    text = "Настройки хранилища Android",
                    subtitle = "Безопасное извлечение USB",
                    iconKey = "sliders",
                    showChevron = true,
                    onClick = onOpenSystemStorage,
                    modifier = if (usbApps.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            GlassActionButton(text = "Закрыть", onClick = onDismiss)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ReportIssueOverlay(
    draftText: String,
    isListening: Boolean,
    isSending: Boolean,
    statusText: String?,
    onDraftChange: (String) -> Unit,
    onStartVoiceDescribe: () -> Unit,
    onSubmitReport: (description: String, symptomTag: String, isFeatureRequest: Boolean) -> Unit,
    onBackToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var isFeatureMode by remember { mutableStateOf(false) }
    var selectedTag by remember(isFeatureMode) { mutableStateOf("general") }
    var isEditingText by remember { mutableStateOf(false) }
    var isInputFocused by remember { mutableStateOf(false) }
    var validationHint by remember(draftText, selectedTag, isFeatureMode) { mutableStateOf<String?>(null) }
    val voiceFocus = remember { FocusRequester() }
    val inputFocus = remember { FocusRequester() }
    val sendFocus = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { voiceFocus.requestFocus() }
    }

    LaunchedEffect(isEditingText) {
        if (isEditingText) {
            delay(40)
            runCatching { inputFocus.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    val quickSymptoms = remember {
        listOf(
            Triple("voice", "Микрофон / голос", "Проблема с кнопкой микрофона или голосовым поиском"),
            Triple("install", "Установка с GitHub", "Не скачивается или не устанавливается приложение с GitHub"),
            Triple("iptv", "IPTV (звук / видео)", "Проблема в встроенном IPTV-плеере (звук, видео или кнопки пульта)"),
            Triple("home", "Кнопка Домой / фокус", "Сбои кнопки Домой, потеря фокуса D-Pad или возврат на стоковый экран"),
            Triple("cinema", "Открытие фильма", "Фильм не открывается в выбранном кинотеатре (Lampa / ViewBox / NUM)")
        )
    }

    val quickIdeas = remember {
        listOf(
            Triple("iptv", "Новое в IPTV", "Хочу новую функцию во встроенном IPTV-плеере: "),
            Triple("desktop", "Рабочий стол / полки", "Хочу улучшить главный экран или полки приложений: "),
            Triple("voice", "Голос и ИИ", "Хочу новую голосовую команду или сценарий ИИ: "),
            Triple("remote", "Пульт и кнопки", "Хочу новое действие для кнопок пульта: "),
            Triple("design", "Дизайн / тема", "Хочу улучшить оформление или настройки экрана: ")
        )
    }

    val activeChips = if (isFeatureMode) quickIdeas else quickSymptoms

    ModernSideDrawer(
        title = if (isFeatureMode) {
            "Пожелание новой функции"
        } else {
            "Сообщить о неисправности"
        },
        subtitle = if (isFeatureMode) {
            "ИИ-архитектор составит план, после утверждения выпустит обновление"
        } else {
            "Приложатся логи, коды кнопок и модель ТВ · фикс изолируется"
        },
        widthDp = 560
    ) {
        // Переключатель режима: Сбой (автофикс) / Идея (соразработка с утверждением владельца)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = "Сообщить о сбое",
                highlighted = !isFeatureMode,
                onClick = { isFeatureMode = false }
            )
            GlassActionButton(
                text = "Предложить идею (соавтор)",
                highlighted = isFeatureMode,
                onClick = { isFeatureMode = true }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (isFeatureMode) {
                "Надиктуйте или напишите, какую функцию добавить в New Smart. ИИ-архитектор составит план, а после утверждения владельцем реализует идею и выпустит обновление."
            } else {
                "Опишите голосом или текстом, что не сработало — приложатся логи, коды нажатых кнопок и параметры ТВ. Фикс изолируется под ваше устройство."
            },
            color = GlassColors.TextDim,
            fontSize = 13.5.sp,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(14.dp))
        Stage3SectionLabel(
            if (isFeatureMode) "Раздел улучшения (по желанию)" else "Быстрый выбор симптома (по желанию)"
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(items = activeChips, key = { "${isFeatureMode}_${it.first}" }) { (tag, chipLabel, templateText) ->
                GlassActionButton(
                    text = chipLabel,
                    highlighted = selectedTag == tag,
                    onClick = {
                        selectedTag = tag
                        if (draftText.isBlank() || quickSymptoms.any { it.third == draftText } || quickIdeas.any { it.third == draftText }) {
                            onDraftChange(templateText)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        if (isEditingText) {
            val inputShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isInputFocused = it.hasFocus }
                    .clip(inputShape)
                    .background(GlassColors.IdleRowFill)
                    .border(
                        1.dp,
                        if (isInputFocused) GlassColors.FocusPillContainer else GlassColors.BorderSubtle,
                        inputShape
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (draftText.isEmpty()) {
                    Text(
                        text = if (isFeatureMode) {
                            "Например: добавьте таймер выключения в IPTV на 30 и 60 минут..."
                        } else {
                            "Например: при нажатии микрофона в IPTV ничего не происходит..."
                        },
                        color = GlassColors.TextDim,
                        fontSize = 14.5.sp
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    cursorBrush = SolidColor(Color.White),
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            isEditingText = false
                            runCatching { sendFocus.requestFocus() }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocus)
                )
            }
        } else {
            GlassListOption(
                text = if (draftText.isNotBlank()) {
                    draftText
                } else if (isFeatureMode) {
                    "Нажмите OK, чтобы написать пожелание текстом..."
                } else {
                    "Нажмите OK, чтобы ввести описание текстом..."
                },
                iconKey = "guide",
                isSelected = draftText.isNotBlank(),
                showChevron = true,
                onClick = { isEditingText = true }
            )
        }

        if (!validationHint.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = validationHint.orEmpty(),
                color = GlassColors.AccentAmber,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!statusText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusText,
                color = GlassColors.TextSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionButton(
                text = if (isListening) "Слушаю..." else if (isFeatureMode) "Надиктовать идею" else "Описать голосом",
                onClick = onStartVoiceDescribe,
                modifier = Modifier.focusRequester(voiceFocus)
            )
            GlassActionButton(
                text = if (isSending) {
                    "Отправляю..."
                } else if (isFeatureMode) {
                    "На утверждение"
                } else {
                    "Отправить ИИ-агенту"
                },
                highlighted = true,
                onClick = {
                    val desc = draftText.trim().ifBlank {
                        activeChips.firstOrNull { it.first == selectedTag }?.third.orEmpty()
                    }
                    if (desc.length < 4) {
                        validationHint = if (isFeatureMode) {
                            "Сначала надиктуйте или напишите идею (или выберите раздел)"
                        } else {
                            "Сначала опишите проблему голосом/текстом или выберите симптом выше"
                        }
                        runCatching { voiceFocus.requestFocus() }
                        return@GlassActionButton
                    }
                    validationHint = null
                    onSubmitReport(desc, selectedTag, isFeatureMode)
                },
                modifier = Modifier.focusRequester(sendFocus)
            )
            Spacer(modifier = Modifier.weight(1f))
            GlassActionButton(text = "Назад", onClick = onBackToSettings)
        }
    }
}

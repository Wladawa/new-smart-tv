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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.RemoteButtonBinding
import com.example.smarttvtuner.RemoteButtonPolicy
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.system.UsbDriveInfo
import com.example.smarttvtuner.ui.theme.GlassColors
import kotlinx.coroutines.delay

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

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 480.dp, max = 720.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xEE111B2E), Color(0xF50A111F))
                )
            )
            .border(1.2.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "🎮 Переназначение кнопок пульта",
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isAccessibilityEnabled) {
                "Служба New Smart активна — перехватывает Netflix, Prime, Live TV и цветные кнопки поверх любых приложений."
            } else {
                "Подсказка: включите «Спец. возможности → New Smart», чтобы перехват работал поверх всех приложений."
            },
            color = if (isAccessibilityEnabled) Color(0xFF7DD3FC) else Color(0xFFFCD34D),
            fontSize = 13.5.sp
        )
        Spacer(modifier = Modifier.height(14.dp))

        when {
            isCapturing -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x442563EB))
                        .border(1.5.dp, GlassColors.BorderFocused, RoundedCornerShape(14.dp))
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "🎯 Нажмите любую кнопку на пульте",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Например: Netflix, Prime Video, Live TV, GUIDE или цветную кнопку.\nСистемные стрелки, OK, Назад, Домой и Громкость защищены.",
                            color = GlassColors.TextSecondary,
                            fontSize = 13.5.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Stage3Button(
                        text = "ОТМЕНА",
                        onClick = onCancelCapture,
                        modifier = Modifier.focusRequester(mainFocus)
                    )
                }
            }

            activeKeyCode != null -> {
                val keyLabel = RemoteButtonPolicy.describeKeyCode(activeKeyCode)
                Text(
                    text = "Выбрана кнопка: $keyLabel — выберите действие:",
                    color = Color(0xFF93C5FD),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                val actionChoices = remember(quickApps) {
                    buildList {
                        add(RemoteButtonPolicy.ACTION_LAUNCH_IPTV to "📺 Встроенное IPTV")
                        add(RemoteButtonPolicy.ACTION_OPEN_LAMPA to "🎬 Открыть LAMPA (с прогревом TorrServe)")
                        add(RemoteButtonPolicy.ACTION_OPEN_SMARTTUBE to "▶️ Открыть SmartTube / YouTube")
                        add(RemoteButtonPolicy.ACTION_LAUNCH_AI_VOICE to "🎙️ ИИ-помощник (голосовой ввод)")
                        add(RemoteButtonPolicy.ACTION_NEXT_WALLPAPER to "🖼️ Переключить HD-обои")
                        add(RemoteButtonPolicy.ACTION_SLEEP_NOW to "🌙 Режим сна (ночные часы)")
                        quickApps.take(10).forEach { app ->
                            add("${RemoteButtonPolicy.ACTION_OPEN_APP_PREFIX}${app.packageName}" to "📦 Открыть: ${app.label}")
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    itemsIndexed(
                        items = actionChoices,
                        key = { _, (id, _) -> id }
                    ) { idx, (actionId, actionLabel) ->
                        Stage3OptionRow(
                            text = actionLabel,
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
                    Stage3Button(
                        text = "◄ НАЗАД К СПИСКУ",
                        onClick = {
                            selectedPresetKeyCode = null
                            onCancelCapture()
                        }
                    )
                }
            }

            else -> {
                Stage3OptionRow(
                    text = "➕ Нажать и переназначить кнопку пульта (Netflix, Prime, Live TV...)",
                    highlighted = true,
                    onClick = onStartCapture,
                    modifier = Modifier.focusRequester(mainFocus)
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Быстрый выбор стандартных кнопок:",
                    color = GlassColors.TextSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                val quickPresets = remember {
                    listOf(
                        RemoteButtonPolicy.KEYCODE_BRANDED_NETFLIX to "🎬 Netflix",
                        RemoteButtonPolicy.KEYCODE_BRANDED_PRIME to "📦 Prime Video",
                        RemoteButtonPolicy.KEYCODE_BRANDED_PATCHWALL to "📺 PatchWall",
                        170 to "📺 Live TV",
                        183 to "🔴 Красная",
                        184 to "🟢 Зелёная",
                        185 to "🟡 Жёлтая",
                        186 to "🔵 Синяя",
                        172 to "📅 Guide"
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(items = quickPresets, key = { it.first }) { (code, label) ->
                        Stage3Button(
                            text = label,
                            onClick = { selectedPresetKeyCode = code }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (bindings.isEmpty()) {
                    Text(
                        text = "Пока нет переназначенных кнопок. Нажмите «➕» выше или выберите цветную кнопку.",
                        color = GlassColors.TextSecondary,
                        fontSize = 14.sp
                    )
                } else {
                    Text(
                        text = "Активные правила (OK — удалить правило):",
                        color = GlassColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(items = bindings, key = { it.keyCode }) { b ->
                            Stage3OptionRow(
                                text = "${b.keyLabel}  →  ${b.actionLabel}   [🗑️ Удалить]",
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
                    Stage3Button(text = "◄ В НАСТРОЙКИ", onClick = onBackToSettings)
                    Spacer(modifier = Modifier.weight(1f))
                    Stage3Button(text = "ЗАКРЫТЬ", onClick = onDismiss)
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

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 460.dp, max = 660.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xEE111B2E), Color(0xF50A111F))
                )
            )
            .border(1.2.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = "💾 Подключённые USB-накопители",
            color = Color.White,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (drives.isEmpty()) {
            Text(
                text = "Съёмные USB-флешки или диски сейчас не обнаружены.",
                color = GlassColors.TextSecondary,
                fontSize = 14.5.sp
            )
        } else {
            drives.forEach { d ->
                val spaceText = if (d.totalGb.isNotBlank()) " · свободно ${d.freeGb} из ${d.totalGb}" else ""
                Text(
                    text = "• ${d.label}$spaceText",
                    color = Color(0xFF7DD3FC),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Открыть видео и файлы с флешки:",
            color = GlassColors.TextSecondary,
            fontSize = 13.5.sp
        )
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            itemsIndexed(
                items = usbApps,
                key = { _, app -> app.packageName }
            ) { idx, app ->
                Stage3OptionRow(
                    text = "▶ Открыть в ${app.label}",
                    onClick = { onOpenWithApp(app) },
                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
            item(key = "sys_storage") {
                Stage3OptionRow(
                    text = "⚙️ Настройки хранилища Android (безопасное извлечение USB)",
                    onClick = onOpenSystemStorage,
                    modifier = if (usbApps.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Stage3Button(text = "ЗАКРЫТЬ", onClick = onDismiss)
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
            Triple("voice", "🎙️ Микрофон / голос", "Проблема с кнопкой микрофона или голосовым поиском"),
            Triple("install", "📦 Установка с GitHub", "Не скачивается или не устанавливается приложение с GitHub"),
            Triple("iptv", "📺 IPTV (звук / видео)", "Проблема в встроенном IPTV-плеере (звук, видео или кнопки пульта)"),
            Triple("home", "🏠 Кнопка Домой / фокус", "Сбои кнопки Домой, потеря фокуса D-Pad или возврат на стоковый экран"),
            Triple("cinema", "🎬 Открытие фильма", "Фильм не открывается в выбранном кинотеатре (Lampa / ViewBox / NUM)")
        )
    }

    val quickIdeas = remember {
        listOf(
            Triple("iptv", "📺 Новое в IPTV", "Хочу новую функцию во встроенном IPTV-плеере: "),
            Triple("desktop", "🏠 Рабочий стол / полки", "Хочу улучшить главный экран или полки приложений: "),
            Triple("voice", "🎙️ Голос и ИИ", "Хочу новую голосовую команду или сценарий ИИ: "),
            Triple("remote", "🎮 Пульт и кнопки", "Хочу новое действие для кнопок пульта: "),
            Triple("design", "✨ Дизайн / тема", "Хочу улучшить оформление или настройки экрана: ")
        )
    }

    val activeChips = if (isFeatureMode) quickIdeas else quickSymptoms

    val panelShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(min = 520.dp, max = 760.dp)
            .clip(panelShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xEE111B2E), Color(0xF50A111F))
                )
            )
            .border(1.2.dp, GlassColors.BorderSubtle, panelShape)
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        // Переключатель режима: Сбой (автофикс) / Идея (соразработка с утверждением владельца)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Stage3Button(
                text = if (!isFeatureMode) "✓ 🐞 Сообщить о сбое" else "🐞 Сообщить о сбое",
                onClick = { isFeatureMode = false }
            )
            Stage3Button(
                text = if (isFeatureMode) "✓ 💡 Предложить идею (соавтор)" else "💡 Предложить идею (соавтор)",
                onClick = { isFeatureMode = true }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (isFeatureMode) {
                "💡 Пожелание новой функции (ИИ-разработчик)"
            } else {
                "🐞 Сообщить о неисправности ИИ-агенту"
            },
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isFeatureMode) {
                "Надиктуйте или напишите, какую функцию добавить в New Smart. ИИ-архитектор составит план, а после утверждения владельцем реализует идею и выпустит обновление."
            } else {
                "Опишите голосом или текстом, что не сработало — приложатся логи, коды нажатых кнопок и параметры ТВ. Фикс изолируется под ваше устройство."
            },
            color = if (isFeatureMode) Color(0xFFFDE68A) else Color(0xFF93C5FD),
            fontSize = 13.5.sp
        )

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (isFeatureMode) "Раздел улучшения (по желанию):" else "Быстрый выбор симптома (по желанию):",
            color = GlassColors.TextSecondary,
            fontSize = 13.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(items = activeChips, key = { "${isFeatureMode}_${it.first}" }) { (tag, chipLabel, templateText) ->
                Stage3Button(
                    text = if (selectedTag == tag) "✓ $chipLabel" else chipLabel,
                    onClick = {
                        selectedTag = tag
                        if (draftText.isBlank() || quickSymptoms.any { it.third == draftText } || quickIdeas.any { it.third == draftText }) {
                            onDraftChange(templateText)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        if (isEditingText) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x520F172A))
                    .border(2.dp, GlassColors.BorderFocused, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (draftText.isEmpty()) {
                    Text(
                        text = if (isFeatureMode) {
                            "Например: добавьте таймер выключения в IPTV на 30 и 60 минут..."
                        } else {
                            "Например: при нажатии микрофона в IPTV ничего не происходит..."
                        },
                        color = GlassColors.TextSecondary,
                        fontSize = 14.5.sp
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = onDraftChange,
                    cursorBrush = SolidColor(GlassColors.AccentCyan),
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
            Stage3OptionRow(
                text = if (draftText.isNotBlank()) {
                    "✏️ $draftText"
                } else if (isFeatureMode) {
                    "⌨️ Нажмите OK, чтобы написать пожелание текстом..."
                } else {
                    "⌨️ Нажмите OK, чтобы ввести описание текстом..."
                },
                onClick = { isEditingText = true }
            )
        }

        if (!validationHint.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = validationHint.orEmpty(),
                color = Color(0xFFFBBF24),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!statusText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = statusText,
                color = Color(0xFF7DD3FC),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Stage3Button(
                text = if (isListening) "🎙️ СЛУШАЮ..." else if (isFeatureMode) "🎙️ НАДИКТОВАТЬ ИДЕЮ" else "🎙️ ОПИСАТЬ ГОЛОСОМ",
                onClick = onStartVoiceDescribe,
                modifier = Modifier.focusRequester(voiceFocus)
            )
            Stage3Button(
                text = if (isSending) {
                    "⏳ ОТПРАВЛЯЮ..."
                } else if (isFeatureMode) {
                    "🚀 НА УТВЕРЖДЕНИЕ"
                } else {
                    "☁️ ОТПРАВИТЬ ИИ-АГЕНТУ"
                },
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
                        return@Stage3Button
                    }
                    validationHint = null
                    onSubmitReport(desc, selectedTag, isFeatureMode)
                },
                modifier = Modifier.focusRequester(sendFocus)
            )
            Spacer(modifier = Modifier.weight(1f))
            Stage3Button(text = "◄ НАЗАД", onClick = onBackToSettings)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage3OptionRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) Color(0x4A2563EB) else Color(0x1EFFFFFF),
            focusedContainerColor = Color(0x883B82F6),
            pressedContainerColor = Color(0xAA3B82F6),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (highlighted) GlassColors.AccentBlue else Color(0x28FFFFFF)),
                shape = shape
            ),
            focusedBorder = Border(BorderStroke(2.dp, GlassColors.BorderFocused), shape = shape)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Stage3Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        modifier = modifier,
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
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
        )
    }
}

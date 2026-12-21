package com.example.smarttvtuner.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

enum class UiThemeStyle(
    val id: String,
    val shortLabel: String,
    val fullLabel: String
) {
    OBSIDIAN_WHITE(
        id = "obsidian_white",
        shortLabel = "Стиль A · Google TV",
        fullLabel = "Стиль A · Обсидиан и белый фокус"
    ),
    WARM_CINEMA(
        id = "warm_cinema",
        shortLabel = "Стиль B · Кинотеатр",
        fullLabel = "Стиль B · Тёплый лунный кинотеатр"
    ),
    DEEP_CYAN(
        id = "deep_cyan",
        shortLabel = "Стиль C · Бирюза",
        fullLabel = "Стиль C · Глубокий бирюзовый акцент"
    );

    fun next(): UiThemeStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(raw: String?): UiThemeStyle {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: WARM_CINEMA
        }
    }
}

object UiThemeStore {
    private const val PREFS_NAME = "launcher_prefs"
    private const val KEY_UI_THEME = "ui_theme_style_v1"

    fun load(context: Context): UiThemeStyle {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_UI_THEME, null)
        }.getOrNull()
        return UiThemeStyle.fromId(raw)
    }

    fun save(context: Context, style: UiThemeStyle) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_UI_THEME, style.id)
                .apply()
        }
    }
}

object GlassColors {
    var activeStyle: UiThemeStyle by mutableStateOf(UiThemeStyle.WARM_CINEMA)
        private set

    fun applyStyle(style: UiThemeStyle) {
        activeStyle = style
    }

    val DeepBackground: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFF0A0C12)
            UiThemeStyle.WARM_CINEMA -> Color(0xFF0E0B09)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF070C16)
        }

    val OverlayTop: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xF011141C)
            UiThemeStyle.WARM_CINEMA -> Color(0xF21B1612)
            UiThemeStyle.DEEP_CYAN -> Color(0xF00C1524)
        }

    val OverlayBottom: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xF70A0D13)
            UiThemeStyle.WARM_CINEMA -> Color(0xF8100D0A)
            UiThemeStyle.DEEP_CYAN -> Color(0xF8070D17)
        }

    val OverlayScrim: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x8C04060A)
            UiThemeStyle.WARM_CINEMA -> Color(0x94080503)
            UiThemeStyle.DEEP_CYAN -> Color(0x8C030812)
        }

    val DrawerTop: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xF212161F)
            UiThemeStyle.WARM_CINEMA -> Color(0xF41D1814)
            UiThemeStyle.DEEP_CYAN -> Color(0xF20D1728)
        }

    val DrawerBottom: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFA0B0E14)
            UiThemeStyle.WARM_CINEMA -> Color(0xFA110D0A)
            UiThemeStyle.DEEP_CYAN -> Color(0xFA070E1A)
        }

    val CardTop = Color(0x5211141C)
    val CardBottom = Color(0x6B0A0D13)

    val ChipFocused: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x5C3B82F6)
            UiThemeStyle.WARM_CINEMA -> Color(0x66D9B98B)
            UiThemeStyle.DEEP_CYAN -> Color(0x660EA5E9)
        }

    val ButtonNormal: Color
        get() = SecondaryPillFill

    val ButtonFocused: Color
        get() = FocusPillContainer

    val BorderSubtle: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x24FFFFFF)
            UiThemeStyle.WARM_CINEMA -> Color(0x2AE7DFCF)
            UiThemeStyle.DEEP_CYAN -> Color(0x2E38BDF8)
        }

    val BorderFocused: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFFE2E8F0)
            UiThemeStyle.WARM_CINEMA -> Color(0xFFEFE6D5)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF7DD3FC)
        }

    val FocusTint = Color(0x28FFFFFF)

    val FocusPillContainer: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFFF3F6FB)
            UiThemeStyle.WARM_CINEMA -> Color(0xFFEFE6D5)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF38BDF8)
        }

    val FocusPillContent: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFF0D1117)
            UiThemeStyle.WARM_CINEMA -> Color(0xFF1A140F)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF041322)
        }

    val FocusPillSubtitle: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFF475569)
            UiThemeStyle.WARM_CINEMA -> Color(0xFF5C4E40)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF0C3654)
        }

    val IdleRowFill: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x0EFFFFFF)
            UiThemeStyle.WARM_CINEMA -> Color(0x11F5E9D3)
            UiThemeStyle.DEEP_CYAN -> Color(0x1238BDF8)
        }

    val SelectedRowFill: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x1EFFFFFF)
            UiThemeStyle.WARM_CINEMA -> Color(0x24E7DFCF)
            UiThemeStyle.DEEP_CYAN -> Color(0x2638BDF8)
        }

    val SecondaryPillFill: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0x1CFFFFFF)
            UiThemeStyle.WARM_CINEMA -> Color(0x20E7DFCF)
            UiThemeStyle.DEEP_CYAN -> Color(0x1E38BDF8)
        }

    val TextDim: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFF94A3B8)
            UiThemeStyle.WARM_CINEMA -> Color(0xFFB5A898)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF8CB4CF)
        }

    val SuccessMint: Color
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Color(0xFF34D399)
            UiThemeStyle.WARM_CINEMA -> Color(0xFFEAB308)
            UiThemeStyle.DEEP_CYAN -> Color(0xFF22D3EE)
        }

    val AccentBlue = Color(0xFF93C5FD)
    val AccentCyan = Color(0xFF38BDF8)
    val AccentAmber = Color(0xFFFBBF24)
    val TextPrimary = Color.White
    val TextSecondary = Color(0xFFE2E8F0)
    val TextMuted = Color(0xFFCBD5E1)

    val OverlayBrush: Brush
        get() = Brush.verticalGradient(listOf(OverlayTop, OverlayBottom))

    val DrawerBrush: Brush
        get() = Brush.verticalGradient(listOf(DrawerTop, DrawerBottom))

    val DrawerScrim: Brush
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Brush.horizontalGradient(listOf(Color(0x5204060A), Color(0xC204060A)))
            UiThemeStyle.WARM_CINEMA -> Brush.horizontalGradient(listOf(Color(0x58080503), Color(0xCC0A0704)))
            UiThemeStyle.DEEP_CYAN -> Brush.horizontalGradient(listOf(Color(0x52030812), Color(0xC6030916)))
        }

    val TopSpecularBrush: Brush
        get() = when (activeStyle) {
            UiThemeStyle.OBSIDIAN_WHITE -> Brush.verticalGradient(listOf(Color(0x36FFFFFF), Color(0x0DFFFFFF)))
            UiThemeStyle.WARM_CINEMA -> Brush.verticalGradient(listOf(Color(0x45E7DFCF), Color(0x10E7DFCF)))
            UiThemeStyle.DEEP_CYAN -> Brush.verticalGradient(listOf(Color(0x4A38BDF8), Color(0x1238BDF8)))
        }

    val CardBrush = Brush.verticalGradient(listOf(CardTop, CardBottom))

    /**
     * Мягкая бесшовная виньетка сверху и снизу без рамок:
     * центр фото остаётся чистым, а текст и иконки отлично читаются на любых обоях.
     */
    val WallpaperScrimBrush = Brush.verticalGradient(
        0.0f to Color(0x8A050912),
        0.18f to Color(0x38050912),
        0.42f to Color(0x05050912),
        0.62f to Color(0x3D050912),
        0.84f to Color(0x96050912),
        1.0f to Color(0xCC050912)
    )

    val ReadableTextShadow = Shadow(
        color = Color(0xE6000000),
        offset = Offset(0f, 1.5f),
        blurRadius = 8f
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
private val SmartTvColorScheme = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF090D16),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF090D16),
    background = Color(0xFF0A0C12),
    onBackground = Color.White,
    surface = Color(0xFF11141C),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SmartTvTunerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SmartTvColorScheme,
        content = content
    )
}

package com.example.smarttvtuner.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object GlassColors {
    val DeepBackground = Color(0xFF0B101D)

    val OverlayTop = Color(0xCC111827)
    val OverlayBottom = Color(0xD90F172A)
    val OverlayScrim = Color(0x78050810)

    val CardTop = Color(0x52111827)
    val CardBottom = Color(0x6B0F172A)

    val ChipFocused = Color(0x5C3B82F6)
    val ButtonNormal = Color(0x382563EB)
    val ButtonFocused = Color(0xAA3B82F6)

    val BorderSubtle = Color(0x3BFFFFFF)
    val BorderFocused = Color(0xFF60A5FA)
    val FocusTint = Color(0x283B82F6)

    val AccentBlue = Color(0xFF93C5FD)
    val AccentCyan = Color(0xFF38BDF8)
    val AccentAmber = Color(0xFFFBBF24)
    val TextPrimary = Color.White
    val TextSecondary = Color(0xFFE2E8F0)
    val TextMuted = Color(0xFFD0DCEB)

    val OverlayBrush = Brush.verticalGradient(listOf(OverlayTop, OverlayBottom))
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
    background = GlassColors.DeepBackground,
    onBackground = Color.White,
    surface = Color(0xFF111827),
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

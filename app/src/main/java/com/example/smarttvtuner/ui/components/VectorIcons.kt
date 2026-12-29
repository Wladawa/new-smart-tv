package com.example.smarttvtuner.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin

/**
 * Современные векторные иконки верхней панели с мягкой тенью для читаемости поверх любых обоев.
 */
@Composable
fun TopBarVectorIcon(
    iconKey: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val s = minOf(size.width, size.height)
        if (s <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f

        // Мягкое тёмное подсвечивание-тень под иконкой для контраста на светлых обоях
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x66000000), Color.Transparent),
                center = Offset(cx, cy + s * 0.04f),
                radius = s * 0.56f
            ),
            radius = s * 0.56f,
            center = Offset(cx, cy + s * 0.04f)
        )

        when (iconKey) {
            "iptv" -> drawModernIptvIcon(cx, cy, s)
            "wallpaper" -> drawModernWallpaperIcon(cx, cy, s)
            "ai" -> drawModernAiIcon(cx, cy, s)
            "wifi" -> drawModernWifiIcon(cx, cy, s, connected = true)
            "wifi_off" -> drawModernWifiIcon(cx, cy, s, connected = false)
            "settings" -> drawModernSettingsIcon(cx, cy, s)
            "sleep" -> drawModernSleepIcon(cx, cy, s)
        }
    }
}

private fun DrawScope.drawModernIptvIcon(cx: Float, cy: Float, s: Float) {
    val w = s * 0.78f
    val h = s * 0.56f
    val left = cx - w / 2f
    val top = cy - h / 2f + s * 0.05f
    val cr = CornerRadius(s * 0.13f, s * 0.13f)
    val strokeW = maxOf(2f, s * 0.072f)

    // Антенны сверху ТВ
    drawLine(
        color = Color(0xFF7DD3FC),
        start = Offset(cx - s * 0.15f, top - s * 0.14f),
        end = Offset(cx - s * 0.02f, top + s * 0.01f),
        strokeWidth = strokeW * 0.85f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFF7DD3FC),
        start = Offset(cx + s * 0.15f, top - s * 0.14f),
        end = Offset(cx + s * 0.02f, top + s * 0.01f),
        strokeWidth = strokeW * 0.85f,
        cap = StrokeCap.Round
    )

    // Свечение экрана
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color(0x660EA5E9), Color(0x446366F1)),
            start = Offset(left, top),
            end = Offset(left + w, top + h)
        ),
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = cr
    )

    // Кнопка Play внутри экрана
    val playPath = Path().apply {
        val px = cx - s * 0.08f
        val py = top + h / 2f
        moveTo(px, py - s * 0.13f)
        lineTo(px + s * 0.21f, py)
        lineTo(px, py + s * 0.13f)
        close()
    }
    drawPath(playPath, color = Color.White)

    // Красная точка LIVE в правом верхнем углу экрана
    drawCircle(
        color = Color(0xFFEF4444),
        radius = s * 0.052f,
        center = Offset(left + w - s * 0.11f, top + s * 0.11f)
    )

    // Рамка ТВ
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFBAE6FD)),
            start = Offset(left, top),
            end = Offset(left + w, top + h)
        ),
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = cr,
        style = Stroke(width = strokeW)
    )

    // Подставка
    drawLine(
        color = Color(0xFFE0F2FE),
        start = Offset(cx - s * 0.18f, top + h + s * 0.09f),
        end = Offset(cx + s * 0.18f, top + h + s * 0.09f),
        strokeWidth = strokeW * 0.9f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawModernWallpaperIcon(cx: Float, cy: Float, s: Float) {
    val w = s * 0.78f
    val h = s * 0.62f
    val left = cx - w / 2f
    val top = cy - h / 2f + s * 0.04f
    val cr = CornerRadius(s * 0.14f, s * 0.14f)
    val strokeW = maxOf(2f, s * 0.072f)

    // Лёгкая задняя карточка стопки (эффект галереи)
    drawRoundRect(
        color = Color(0x88CBD5E1),
        topLeft = Offset(left + s * 0.08f, top - s * 0.10f),
        size = Size(w - s * 0.16f, h * 0.25f),
        cornerRadius = CornerRadius(s * 0.09f, s * 0.09f),
        style = Stroke(width = strokeW * 0.75f)
    )

    // Полупрозрачное небо внутри кадра
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0x5538BDF8), Color(0x331E3A8A)),
            startY = top,
            endY = top + h
        ),
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = cr
    )

    // Золотое солнце в кадре
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFEF08A), Color(0xFFF59E0B)),
            center = Offset(left + w * 0.73f, top + h * 0.31f),
            radius = s * 0.09f
        ),
        radius = s * 0.082f,
        center = Offset(left + w * 0.73f, top + h * 0.31f)
    )

    // Передний и задний горные хребты
    val backHill = Path().apply {
        moveTo(left + w * 0.42f, top + h * 0.90f)
        lineTo(left + w * 0.70f, top + h * 0.48f)
        lineTo(left + w * 0.94f, top + h * 0.90f)
        close()
    }
    drawPath(
        path = backHill,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF7DD3FC), Color(0xFF2563EB)),
            startY = top + h * 0.48f,
            endY = top + h * 0.90f
        )
    )

    val frontMountain = Path().apply {
        moveTo(left + w * 0.06f, top + h * 0.90f)
        lineTo(left + w * 0.38f, top + h * 0.34f)
        lineTo(left + w * 0.68f, top + h * 0.90f)
        close()
    }
    drawPath(
        path = frontMountain,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8)),
            startY = top + h * 0.34f,
            endY = top + h * 0.90f
        )
    )

    // Чёткая современная рамка с металлическим градиентом
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFD8E6F8)),
            start = Offset(left, top),
            end = Offset(left + w, top + h)
        ),
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = cr,
        style = Stroke(width = strokeW)
    )
}

private fun DrawScope.drawModernAiIcon(cx: Float, cy: Float, s: Float) {
    fun buildFourPointStar(scx: Float, scy: Float, rOuter: Float, rInner: Float): Path {
        return Path().apply {
            moveTo(scx, scy - rOuter)
            quadraticTo(scx + rInner * 0.32f, scy - rInner * 0.32f, scx + rOuter, scy)
            quadraticTo(scx + rInner * 0.32f, scy + rInner * 0.32f, scx, scy + rOuter)
            quadraticTo(scx - rInner * 0.32f, scy + rInner * 0.32f, scx - rOuter, scy)
            quadraticTo(scx - rInner * 0.32f, scy - rInner * 0.32f, scx, scy - rOuter)
            close()
        }
    }

    // Нежное свечение
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x4D38BDF8), Color.Transparent),
            center = Offset(cx - s * 0.04f, cy + s * 0.02f),
            radius = s * 0.44f
        ),
        radius = s * 0.44f,
        center = Offset(cx - s * 0.04f, cy + s * 0.02f)
    )

    // Главная искра (циан -> небесно-белый -> нежный индиго)
    val mainStar = buildFourPointStar(cx - s * 0.05f, cy + s * 0.03f, s * 0.36f, s * 0.13f)
    drawPath(
        path = mainStar,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFF7DD3FC), Color.White, Color(0xFFA78BFA)),
            start = Offset(cx - s * 0.35f, cy - s * 0.35f),
            end = Offset(cx + s * 0.30f, cy + s * 0.35f)
        )
    )

    // Вторая золотая искра справа сверху
    val topSpark = buildFourPointStar(cx + s * 0.27f, cy - s * 0.24f, s * 0.14f, s * 0.05f)
    drawPath(
        path = topSpark,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFEF08A), Color(0xFFF59E0B)),
            start = Offset(cx + s * 0.15f, cy - s * 0.36f),
            end = Offset(cx + s * 0.38f, cy - s * 0.12f)
        )
    )

    // Маленькая бирюзовая искорка снизу справа
    val miniSpark = buildFourPointStar(cx + s * 0.25f, cy + s * 0.24f, s * 0.085f, s * 0.03f)
    drawPath(path = miniSpark, color = Color(0xFF67E8F9))
}

private fun DrawScope.drawModernWifiIcon(cx: Float, cy: Float, s: Float, connected: Boolean) {
    val strokeW = maxOf(2.2f, s * 0.08f)
    val baseY = cy + s * 0.24f
    val arcColorOuter = if (connected) Color(0xFF7DD3FC) else Color(0xAA94A3B8)
    val arcColorInner = if (connected) Color.White else Color(0xCCFCD34D)

    val radii = listOf(s * 0.42f, s * 0.28f, s * 0.15f)
    radii.forEachIndexed { idx, r ->
        drawArc(
            color = if (idx == 0) arcColorOuter else arcColorInner,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - r, baseY - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = strokeW, cap = StrokeCap.Round)
        )
    }

    drawCircle(
        color = if (connected) Color.White else Color(0xFFFCD34D),
        radius = s * 0.055f,
        center = Offset(cx, baseY)
    )

    if (!connected) {
        drawLine(
            color = Color(0xFFF87171),
            start = Offset(cx - s * 0.28f, cy - s * 0.28f),
            end = Offset(cx + s * 0.28f, cy + s * 0.28f),
            strokeWidth = strokeW * 0.95f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawModernSettingsIcon(cx: Float, cy: Float, s: Float) {
    // Современные минималистичные ползунки настроек (3 линии с градиентными бегунками)
    val strokeW = maxOf(2.2f, s * 0.075f)
    val left = cx - s * 0.34f
    val right = cx + s * 0.34f
    val rowOffsets = listOf(-s * 0.24f, 0f, s * 0.24f)
    val knobX = listOf(cx - s * 0.12f, cx + s * 0.15f, cx - s * 0.06f)
    val knobColors = listOf(Color(0xFF38BDF8), Color(0xFFFBBF24), Color(0xFF60A5FA))
    val knobR = s * 0.095f

    for (i in 0 until 3) {
        val y = cy + rowOffsets[i]
        val kx = knobX[i]
        // Трек слева и справа от бегунка
        drawLine(
            color = Color(0xFFE2E8F0),
            start = Offset(left, y),
            end = Offset(kx - knobR * 1.1f, y),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x99CBD5E1),
            start = Offset(kx + knobR * 1.1f, y),
            end = Offset(right, y),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        // Бегунок с белым контуром и цветным центром
        drawCircle(
            color = knobColors[i],
            radius = knobR,
            center = Offset(kx, y)
        )
        drawCircle(
            color = Color.White,
            radius = knobR,
            center = Offset(kx, y),
            style = Stroke(width = maxOf(1.6f, s * 0.05f))
        )
    }
}

private fun DrawScope.drawModernSleepIcon(cx: Float, cy: Float, s: Float) {
    // Настоящий прозрачный полумесяц через PathOperation.Difference (без тёмной заплатки!)
    val moonR = s * 0.35f
    val moonCenter = Offset(cx - s * 0.04f, cy + s * 0.02f)
    val outer = Path().apply {
        addOval(Rect(moonCenter.x - moonR, moonCenter.y - moonR, moonCenter.x + moonR, moonCenter.y + moonR))
    }
    val cutR = moonR * 0.86f
    val cutCenter = Offset(moonCenter.x + moonR * 0.48f, moonCenter.y - moonR * 0.24f)
    val inner = Path().apply {
        addOval(Rect(cutCenter.x - cutR, cutCenter.y - cutR, cutCenter.x + cutR, cutCenter.y + cutR))
    }
    val crescent = Path().apply {
        op(outer, inner, PathOperation.Difference)
    }

    drawPath(
        path = crescent,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFEF08A), Color(0xFFF59E0B)),
            start = Offset(moonCenter.x - moonR, moonCenter.y - moonR),
            end = Offset(moonCenter.x + moonR, moonCenter.y + moonR)
        )
    )

    // Две аккуратные звёздочки рядом с полумесяцем
    val star1 = Path().apply {
        val sx = cx + s * 0.24f
        val sy = cy - s * 0.24f
        val r = s * 0.095f
        val ri = r * 0.35f
        moveTo(sx, sy - r)
        quadraticTo(sx + ri, sy - ri, sx + r, sy)
        quadraticTo(sx + ri, sy + ri, sx, sy + r)
        quadraticTo(sx - ri, sy + ri, sx - r, sy)
        quadraticTo(sx - ri, sy - ri, sx, sy - r)
        close()
    }
    drawPath(path = star1, color = Color(0xFFE0F2FE))
    drawCircle(
        color = Color(0xFF7DD3FC),
        radius = maxOf(1.6f, s * 0.042f),
        center = Offset(cx + s * 0.31f, cy - s * 0.02f)
    )
}

/**
 * Объёмные иконки погоды в стиле сайта Sinoptik:
 * 3D-солнце с лучами и ореолом, многослойные пухлые облака с бликом и тенью,
 * капли-слезинки дождя, кристаллические снежинки, яркая молния.
 */
@Composable
fun WeatherVectorIcon(
    conditionTag: String,
    modifier: Modifier = Modifier
) {
    val tag = conditionTag.lowercase()
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val isNight = hour < 6 || hour >= 19

    Canvas(modifier = modifier) {
        val s = minOf(size.width, size.height)
        if (s <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f

        when {
            tag.contains("storm") || tag.contains("thunder") -> {
                drawSinoptikCloud(cx, cy - s * 0.10f, s, scale = 0.96f, mood = CloudMood.STORM)
                drawSinoptikLightning(cx - s * 0.02f, cy + s * 0.08f, s)
                drawSinoptikRaindrop(cx - s * 0.22f, cy + s * 0.26f, s * 0.13f)
                drawSinoptikRaindrop(cx + s * 0.20f, cy + s * 0.24f, s * 0.13f)
            }

            tag.contains("snow") -> {
                drawSinoptikCloud(cx, cy - s * 0.10f, s, scale = 0.94f, mood = CloudMood.COOL)
                drawSinoptikSnowflake(cx - s * 0.21f, cy + s * 0.30f, s * 0.085f)
                drawSinoptikSnowflake(cx + s * 0.02f, cy + s * 0.36f, s * 0.095f)
                drawSinoptikSnowflake(cx + s * 0.23f, cy + s * 0.28f, s * 0.08f)
            }

            tag.contains("rain") || tag.contains("drizzle") -> {
                drawSinoptikCloud(cx, cy - s * 0.10f, s, scale = 0.95f, mood = CloudMood.RAIN)
                drawSinoptikRaindrop(cx - s * 0.20f, cy + s * 0.26f, s * 0.145f)
                drawSinoptikRaindrop(cx + s * 0.01f, cy + s * 0.31f, s * 0.155f)
                drawSinoptikRaindrop(cx + s * 0.21f, cy + s * 0.25f, s * 0.14f)
            }

            tag.contains("fog") || tag.contains("mist") -> {
                drawSinoptikCloud(cx, cy - s * 0.15f, s, scale = 0.86f, mood = CloudMood.LIGHT)
                val sw = maxOf(2.2f, s * 0.058f)
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color(0x55E2E8F0), Color(0xFFE2E8F0), Color(0x55E2E8F0))),
                    start = Offset(cx - s * 0.34f, cy + s * 0.20f),
                    end = Offset(cx + s * 0.34f, cy + s * 0.20f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color(0x44CBD5E1), Color(0xFFCBD5E1), Color(0x44CBD5E1))),
                    start = Offset(cx - s * 0.26f, cy + s * 0.34f),
                    end = Offset(cx + s * 0.26f, cy + s * 0.34f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
            }

            tag.contains("overcast") -> {
                // Пасмурно — два многослойных облака как на Sinoptik
                drawSinoptikCloud(cx + s * 0.10f, cy - s * 0.14f, s, scale = 0.72f, mood = CloudMood.COOL)
                drawSinoptikCloud(cx - s * 0.05f, cy + s * 0.08f, s, scale = 0.92f, mood = CloudMood.LIGHT)
            }

            tag.contains("cloud") -> {
                // Переменная облачность — фирменное солнце/луна Sinoptik из-за пухлого белого облака
                if (isNight) {
                    drawSinoptikMoon(cx + s * 0.20f, cy - s * 0.16f, s * 0.20f, s)
                } else {
                    drawSinoptikSun(cx + s * 0.19f, cy - s * 0.16f, s * 0.185f, s)
                }
                drawSinoptikCloud(cx - s * 0.04f, cy + s * 0.10f, s, scale = 0.92f, mood = CloudMood.LIGHT)
            }

            else -> {
                if (isNight) {
                    drawSinoptikMoon(cx, cy, s * 0.29f, s)
                } else {
                    drawSinoptikSun(cx, cy, s * 0.24f, s)
                }
            }
        }
    }
}

private enum class CloudMood { LIGHT, COOL, RAIN, STORM }

private fun DrawScope.drawSinoptikSun(sunCx: Float, sunCy: Float, sunR: Float, s: Float) {
    // Мягкий солнечный ореол
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x99FDE047), Color(0x33F59E0B), Color.Transparent),
            center = Offset(sunCx, sunCy),
            radius = sunR * 2.0f
        ),
        radius = sunR * 2.0f,
        center = Offset(sunCx, sunCy)
    )

    // 10 аккуратных лучей Sinoptik
    val rayStroke = maxOf(1.8f, s * 0.05f)
    for (i in 0 until 10) {
        val angle = Math.toRadians(i * 36.0)
        val inner = sunR * 1.24f
        val outer = if (i % 2 == 0) sunR * 1.62f else sunR * 1.46f
        val x1 = sunCx + (cos(angle) * inner).toFloat()
        val y1 = sunCy + (sin(angle) * inner).toFloat()
        val x2 = sunCx + (cos(angle) * outer).toFloat()
        val y2 = sunCy + (sin(angle) * outer).toFloat()
        drawLine(
            color = Color(0xFFFBBF24),
            start = Offset(x1, y1),
            end = Offset(x2, y2),
            strokeWidth = rayStroke,
            cap = StrokeCap.Round
        )
    }

    // Объёмная 3D-сфера солнца
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFBEB), Color(0xFFFDE047), Color(0xFFF59E0B), Color(0xFFEA580C)),
            center = Offset(sunCx - sunR * 0.28f, sunCy - sunR * 0.28f),
            radius = sunR * 1.35f
        ),
        radius = sunR,
        center = Offset(sunCx, sunCy)
    )
}

private fun DrawScope.drawSinoptikMoon(moonCx: Float, moonCy: Float, moonR: Float, s: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x55FDE047), Color.Transparent),
            center = Offset(moonCx, moonCy),
            radius = moonR * 1.8f
        ),
        radius = moonR * 1.8f,
        center = Offset(moonCx, moonCy)
    )
    val outer = Path().apply {
        addOval(Rect(moonCx - moonR, moonCy - moonR, moonCx + moonR, moonCy + moonR))
    }
    val cutR = moonR * 0.85f
    val cutCx = moonCx + moonR * 0.46f
    val cutCy = moonCy - moonR * 0.24f
    val inner = Path().apply {
        addOval(Rect(cutCx - cutR, cutCy - cutR, cutCx + cutR, cutCy + cutR))
    }
    val crescent = Path().apply {
        op(outer, inner, PathOperation.Difference)
    }
    drawPath(
        path = crescent,
        brush = Brush.linearGradient(
            colors = listOf(Color(0xFFFEF9C3), Color(0xFFFBBF24), Color(0xFFD97706)),
            start = Offset(moonCx - moonR, moonCy - moonR),
            end = Offset(moonCx + moonR, moonCy + moonR)
        )
    )
    drawCircle(
        color = Color(0xFFE0F2FE),
        radius = maxOf(1.5f, s * 0.042f),
        center = Offset(moonCx + moonR * 0.85f, moonCy - moonR * 0.60f)
    )
}

private fun DrawScope.drawSinoptikCloud(
    cx: Float,
    cy: Float,
    s: Float,
    scale: Float,
    mood: CloudMood
) {
    val baseW = s * 0.80f * scale
    val baseH = s * 0.37f * scale
    val left = cx - baseW * 0.5f
    val bottom = cy + baseH * 0.42f
    val top = bottom - baseH

    // Мягкая тень-подушка под облаком для читаемости на любых обоях
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x66000000), Color.Transparent),
            center = Offset(cx, bottom + s * 0.03f),
            radius = baseW * 0.52f
        ),
        topLeft = Offset(left + baseW * 0.04f, bottom - baseH * 0.20f),
        size = Size(baseW * 0.92f, baseH * 0.48f)
    )

    val colors = when (mood) {
        CloudMood.LIGHT -> listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFCBD5E1), Color(0xFF94A3B8))
        CloudMood.COOL -> listOf(Color(0xFFF1F5F9), Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFF64748B))
        CloudMood.RAIN -> listOf(Color(0xFFE2E8F0), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
        CloudMood.STORM -> listOf(Color(0xFFCBD5E1), Color(0xFF64748B), Color(0xFF475569), Color(0xFF334155))
    }

    val cloudBrush = Brush.verticalGradient(
        colors = colors,
        startY = top - baseH * 0.55f,
        endY = bottom + baseH * 0.06f
    )

    // Многослойный пухлый силуэт облака Sinoptik (3 купола + скруглённая база)
    val cloudPath = Path().apply {
        addOval(
            Rect(
                left + baseW * 0.06f,
                top - baseH * 0.14f,
                left + baseW * 0.50f,
                top + baseH * 0.80f
            )
        )
        addOval(
            Rect(
                left + baseW * 0.25f,
                top - baseH * 0.56f,
                left + baseW * 0.80f,
                top + baseH * 0.66f
            )
        )
        addOval(
            Rect(
                left + baseW * 0.55f,
                top - baseH * 0.06f,
                left + baseW * 0.96f,
                top + baseH * 0.84f
            )
        )
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = Rect(left + baseW * 0.07f, top + baseH * 0.26f, left + baseW * 0.94f, bottom),
                cornerRadius = CornerRadius(baseH * 0.45f, baseH * 0.45f)
            )
        )
    }
    drawPath(path = cloudPath, brush = cloudBrush)

    // Тонкий глянцевый верхний блик на главном куполе облака
    drawArc(
        color = if (mood == CloudMood.LIGHT) Color(0xEEFFFFFF) else Color(0x88F8FAFC),
        startAngle = 205f,
        sweepAngle = 115f,
        useCenter = false,
        topLeft = Offset(left + baseW * 0.30f, top - baseH * 0.50f),
        size = Size(baseW * 0.44f, baseH * 0.72f),
        style = Stroke(width = maxOf(1.2f, s * 0.032f), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawSinoptikRaindrop(cx: Float, topY: Float, dropH: Float) {
    val dropW = dropH * 0.64f
    val path = Path().apply {
        moveTo(cx + dropW * 0.18f, topY)
        cubicTo(
            cx + dropW * 0.58f, topY + dropH * 0.52f,
            cx + dropW * 0.32f, topY + dropH,
            cx - dropW * 0.06f, topY + dropH
        )
        cubicTo(
            cx - dropW * 0.44f, topY + dropH,
            cx - dropW * 0.46f, topY + dropH * 0.52f,
            cx + dropW * 0.18f, topY
        )
        close()
    }
    drawPath(
        path = path,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFBAE6FD), Color(0xFF38BDF8), Color(0xFF0284C7)),
            startY = topY,
            endY = topY + dropH
        )
    )
}

private fun DrawScope.drawSinoptikSnowflake(fx: Float, fy: Float, fr: Float) {
    val sw = maxOf(1.4f, fr * 0.28f)
    for (i in 0 until 3) {
        val rad = Math.toRadians(i * 60.0)
        val dx = (cos(rad) * fr).toFloat()
        val dy = (sin(rad) * fr).toFloat()
        drawLine(
            color = Color(0xFFE0F2FE),
            start = Offset(fx - dx, fy - dy),
            end = Offset(fx + dx, fy + dy),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
    }
    drawCircle(color = Color.White, radius = fr * 0.26f, center = Offset(fx, fy))
}

private fun DrawScope.drawSinoptikLightning(cx: Float, topY: Float, s: Float) {
    val bolt = Path().apply {
        moveTo(cx + s * 0.05f, topY)
        lineTo(cx - s * 0.12f, topY + s * 0.20f)
        lineTo(cx - s * 0.01f, topY + s * 0.20f)
        lineTo(cx - s * 0.08f, topY + s * 0.40f)
        lineTo(cx + s * 0.14f, topY + s * 0.16f)
        lineTo(cx + s * 0.03f, topY + s * 0.16f)
        close()
    }
    drawPath(
        path = bolt,
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFF59E0B)),
            startY = topY,
            endY = topY + s * 0.40f
        )
    )
    drawPath(
        path = bolt,
        color = Color(0xAAFFFBEB),
        style = Stroke(width = 1f, join = StrokeJoin.Round)
    )
}

fun generateQrImageBitmap(content: String, sizePx: Int = 420): ImageBitmap? {
    return try {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(
                    x,
                    y,
                    if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                )
            }
        }
        bmp.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

/**
 * Единые минималистичные контурные векторные иконки для современных шторок и Hero-окон (без тяжёлых битмапов).
 */
@Composable
fun MenuVectorIcon(
    iconKey: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val s = minOf(size.width, size.height)
        if (s <= 0f) return@Canvas
        val cx = size.width / 2f
        val cy = size.height / 2f
        val sw = maxOf(1.6f, s * 0.088f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (iconKey) {
            "cinema" -> {
                val r = Rect(cx - s * 0.36f, cy - s * 0.28f, cx + s * 0.36f, cy + s * 0.30f)
                drawRoundRect(
                    color = tint,
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
                    style = stroke
                )
                val play = Path().apply {
                    moveTo(cx - s * 0.10f, cy - s * 0.12f)
                    lineTo(cx + s * 0.16f, cy + s * 0.01f)
                    lineTo(cx - s * 0.10f, cy + s * 0.14f)
                    close()
                }
                drawPath(play, color = tint, style = stroke)
            }

            "cable" -> {
                // Иконка цифрового кабельного ТВ: экран + V-образная антенна сверху
                val screenRect = Rect(cx - s * 0.36f, cy - s * 0.14f, cx + s * 0.36f, cy + s * 0.34f)
                drawRoundRect(
                    color = tint,
                    topLeft = screenRect.topLeft,
                    size = screenRect.size,
                    cornerRadius = CornerRadius(s * 0.09f, s * 0.09f),
                    style = stroke
                )
                drawLine(tint, Offset(cx, cy - s * 0.14f), Offset(cx - s * 0.22f, cy - s * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(cx, cy - s * 0.14f), Offset(cx + s * 0.22f, cy - s * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(cx - s * 0.16f, cy + s * 0.10f), Offset(cx + s * 0.16f, cy + s * 0.10f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            "desktop" -> {
                val box = s * 0.26f
                val gap = s * 0.09f
                val cr = CornerRadius(s * 0.06f, s * 0.06f)
                listOf(
                    Offset(cx - gap / 2f - box, cy - gap / 2f - box),
                    Offset(cx + gap / 2f, cy - gap / 2f - box),
                    Offset(cx - gap / 2f - box, cy + gap / 2f),
                    Offset(cx + gap / 2f, cy + gap / 2f)
                ).forEach { tl ->
                    drawRoundRect(tint, tl, Size(box, box), cr, style = stroke)
                }
            }

            "wallpaper" -> {
                val w = s * 0.72f
                val h = s * 0.58f
                val l = cx - w / 2f
                val t = cy - h / 2f
                drawRoundRect(tint, Offset(l, t), Size(w, h), CornerRadius(s * 0.10f, s * 0.10f), style = stroke)
                drawCircle(tint, radius = s * 0.06f, center = Offset(l + w * 0.70f, t + h * 0.30f), style = stroke)
                val mtn = Path().apply {
                    moveTo(l + w * 0.14f, t + h * 0.80f)
                    lineTo(l + w * 0.38f, t + h * 0.44f)
                    lineTo(l + w * 0.58f, t + h * 0.68f)
                    lineTo(l + w * 0.74f, t + h * 0.52f)
                    lineTo(l + w * 0.88f, t + h * 0.80f)
                }
                drawPath(mtn, tint, style = stroke)
            }

            "wifi" -> {
                val baseY = cy + s * 0.24f
                drawCircle(tint, radius = s * 0.065f, center = Offset(cx, baseY))
                listOf(0.24f, 0.42f, 0.60f).forEach { frac ->
                    val r = s * frac
                    drawArc(
                        color = tint,
                        startAngle = 225f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(cx - r, baseY - r),
                        size = Size(r * 2f, r * 2f),
                        style = stroke
                    )
                }
            }

            "bluetooth" -> {
                val p = Path().apply {
                    moveTo(cx - s * 0.18f, cy - s * 0.16f)
                    lineTo(cx + s * 0.18f, cy + s * 0.16f)
                    lineTo(cx, cy + s * 0.34f)
                    lineTo(cx, cy - s * 0.34f)
                    lineTo(cx + s * 0.18f, cy - s * 0.16f)
                    lineTo(cx - s * 0.18f, cy + s * 0.16f)
                }
                drawPath(p, tint, style = stroke)
            }

            "sleep" -> {
                val outer = Path().apply {
                    addOval(Rect(cx - s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy + s * 0.30f))
                }
                val cut = Path().apply {
                    addOval(Rect(cx - s * 0.12f, cy - s * 0.38f, cx + s * 0.46f, cy + s * 0.20f))
                }
                drawPath(Path.combine(PathOperation.Difference, outer, cut), tint, style = stroke)
            }

            "update" -> {
                val r = s * 0.29f
                drawArc(
                    color = tint,
                    startAngle = -55f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke
                )
                val arrow = Path().apply {
                    moveTo(cx + r * 0.56f, cy - r * 0.96f)
                    lineTo(cx + r * 0.62f, cy - r * 0.44f)
                    lineTo(cx + r * 0.12f, cy - r * 0.44f)
                }
                drawPath(arrow, tint, style = stroke)
            }

            "sparkles" -> {
                val p = Path().apply {
                    val ro = s * 0.34f
                    val ri = s * 0.10f
                    moveTo(cx, cy - ro)
                    quadraticTo(cx + ri, cy - ri, cx + ro, cy)
                    quadraticTo(cx + ri, cy + ri, cx, cy + ro)
                    quadraticTo(cx - ri, cy + ri, cx - ro, cy)
                    quadraticTo(cx - ri, cy - ri, cx, cy - ro)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }

            "sliders" -> {
                val ys = listOf(cy - s * 0.22f, cy, cy + s * 0.22f)
                val knobs = listOf(cx - s * 0.12f, cx + s * 0.14f, cx - s * 0.04f)
                ys.forEachIndexed { idx, y ->
                    val kx = knobs[idx]
                    val kr = s * 0.075f
                    drawLine(tint, Offset(cx - s * 0.34f, y), Offset(kx - kr, y), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(tint, Offset(kx + kr, y), Offset(cx + s * 0.34f, y), strokeWidth = sw, cap = StrokeCap.Round)
                    drawCircle(tint, radius = kr, center = Offset(kx, y), style = stroke)
                }
            }

            "home" -> {
                val roof = Path().apply {
                    moveTo(cx - s * 0.34f, cy - s * 0.02f)
                    lineTo(cx, cy - s * 0.32f)
                    lineTo(cx + s * 0.34f, cy - s * 0.02f)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(cx - s * 0.24f, cy - s * 0.08f)
                    lineTo(cx - s * 0.24f, cy + s * 0.30f)
                    lineTo(cx + s * 0.24f, cy + s * 0.30f)
                    lineTo(cx + s * 0.24f, cy - s * 0.08f)
                }
                drawPath(body, tint, style = stroke)
            }

            "mic" -> {
                val mw = s * 0.26f
                val mh = s * 0.42f
                drawRoundRect(
                    tint,
                    Offset(cx - mw / 2f, cy - s * 0.32f),
                    Size(mw, mh),
                    CornerRadius(mw / 2f, mw / 2f),
                    style = stroke
                )
                drawArc(
                    color = tint,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - s * 0.25f, cy - s * 0.16f),
                    size = Size(s * 0.50f, s * 0.42f),
                    style = stroke
                )
                drawLine(tint, Offset(cx, cy + s * 0.26f), Offset(cx, cy + s * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(cx - s * 0.14f, cy + s * 0.36f), Offset(cx + s * 0.14f, cy + s * 0.36f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            "location" -> {
                val pin = Path().apply {
                    moveTo(cx, cy + s * 0.36f)
                    cubicTo(cx - s * 0.30f, cy + s * 0.06f, cx - s * 0.30f, cy - s * 0.30f, cx, cy - s * 0.32f)
                    cubicTo(cx + s * 0.30f, cy - s * 0.30f, cx + s * 0.30f, cy + s * 0.06f, cx, cy + s * 0.36f)
                    close()
                }
                drawPath(pin, tint, style = stroke)
                drawCircle(tint, radius = s * 0.09f, center = Offset(cx, cy - s * 0.08f), style = stroke)
            }

            "guide" -> {
                drawCircle(tint, radius = s * 0.33f, center = Offset(cx, cy), style = stroke)
                drawLine(tint, Offset(cx, cy - s * 0.04f), Offset(cx, cy + s * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(tint, radius = sw * 0.72f, center = Offset(cx, cy - s * 0.16f))
            }

            "bug" -> {
                val shield = Path().apply {
                    moveTo(cx, cy - s * 0.33f)
                    lineTo(cx + s * 0.28f, cy - s * 0.20f)
                    lineTo(cx + s * 0.24f, cy + s * 0.10f)
                    quadraticTo(cx + s * 0.16f, cy + s * 0.26f, cx, cy + s * 0.34f)
                    quadraticTo(cx - s * 0.16f, cy + s * 0.26f, cx - s * 0.24f, cy + s * 0.10f)
                    lineTo(cx - s * 0.28f, cy - s * 0.20f)
                    close()
                }
                drawPath(shield, tint, style = stroke)
                drawLine(tint, Offset(cx, cy - s * 0.10f), Offset(cx, cy + s * 0.08f), strokeWidth = sw, cap = StrokeCap.Round)
                drawCircle(tint, radius = sw * 0.65f, center = Offset(cx, cy + s * 0.19f))
            }

            "remote" -> {
                drawRoundRect(
                    tint,
                    Offset(cx - s * 0.19f, cy - s * 0.35f),
                    Size(s * 0.38f, s * 0.70f),
                    CornerRadius(s * 0.12f, s * 0.12f),
                    style = stroke
                )
                drawCircle(tint, radius = s * 0.075f, center = Offset(cx, cy - s * 0.12f), style = stroke)
                drawCircle(tint, radius = s * 0.032f, center = Offset(cx - s * 0.07f, cy + s * 0.12f))
                drawCircle(tint, radius = s * 0.032f, center = Offset(cx + s * 0.07f, cy + s * 0.12f))
            }

            "phone" -> {
                drawRoundRect(
                    tint,
                    Offset(cx - s * 0.21f, cy - s * 0.34f),
                    Size(s * 0.42f, s * 0.68f),
                    CornerRadius(s * 0.09f, s * 0.09f),
                    style = stroke
                )
                drawLine(tint, Offset(cx - s * 0.08f, cy + s * 0.24f), Offset(cx + s * 0.08f, cy + s * 0.24f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            "afr" -> {
                drawRoundRect(
                    tint,
                    Offset(cx - s * 0.35f, cy - s * 0.24f),
                    Size(s * 0.70f, s * 0.46f),
                    CornerRadius(s * 0.08f, s * 0.08f),
                    style = stroke
                )
                val wave = Path().apply {
                    moveTo(cx - s * 0.22f, cy + s * 0.02f)
                    lineTo(cx - s * 0.10f, cy - s * 0.08f)
                    lineTo(cx + s * 0.04f, cy + s * 0.08f)
                    lineTo(cx + s * 0.22f, cy - s * 0.08f)
                }
                drawPath(wave, tint, style = stroke)
            }

            "trash" -> {
                drawLine(tint, Offset(cx - s * 0.28f, cy - s * 0.18f), Offset(cx + s * 0.28f, cy - s * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(cx - s * 0.11f, cy - s * 0.28f), Offset(cx + s * 0.11f, cy - s * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
                val bin = Path().apply {
                    moveTo(cx - s * 0.21f, cy - s * 0.18f)
                    lineTo(cx - s * 0.17f, cy + s * 0.30f)
                    lineTo(cx + s * 0.17f, cy + s * 0.30f)
                    lineTo(cx + s * 0.21f, cy - s * 0.18f)
                }
                drawPath(bin, tint, style = stroke)
            }

            "voice" -> {
                val xs = listOf(-0.26f, -0.13f, 0f, 0.13f, 0.26f)
                val hs = listOf(0.12f, 0.26f, 0.34f, 0.22f, 0.12f)
                xs.forEachIndexed { idx, xf ->
                    val h = s * hs[idx]
                    drawLine(tint, Offset(cx + s * xf, cy - h), Offset(cx + s * xf, cy + h), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }

            "star" -> {
                val star = Path()
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) s * 0.34f else s * 0.15f
                    val a = Math.toRadians((-90.0 + i * 36.0))
                    val x = cx + (r * cos(a)).toFloat()
                    val y = cy + (r * sin(a)).toFloat()
                    if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                drawPath(star, tint, style = stroke)
            }

            "move" -> {
                drawLine(tint, Offset(cx - s * 0.30f, cy), Offset(cx + s * 0.30f, cy), strokeWidth = sw, cap = StrokeCap.Round)
                val left = Path().apply {
                    moveTo(cx - s * 0.16f, cy - s * 0.14f)
                    lineTo(cx - s * 0.30f, cy)
                    lineTo(cx - s * 0.16f, cy + s * 0.14f)
                }
                val right = Path().apply {
                    moveTo(cx + s * 0.16f, cy - s * 0.14f)
                    lineTo(cx + s * 0.30f, cy)
                    lineTo(cx + s * 0.16f, cy + s * 0.14f)
                }
                drawPath(left, tint, style = stroke)
                drawPath(right, tint, style = stroke)
            }

            "hide" -> {
                drawArc(tint, 200f, 140f, false, Offset(cx - s * 0.34f, cy - s * 0.18f), Size(s * 0.68f, s * 0.42f), style = stroke)
                drawArc(tint, 20f, 140f, false, Offset(cx - s * 0.34f, cy - s * 0.24f), Size(s * 0.68f, s * 0.42f), style = stroke)
                drawLine(tint, Offset(cx - s * 0.28f, cy - s * 0.26f), Offset(cx + s * 0.28f, cy + s * 0.26f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            "check" -> {
                val p = Path().apply {
                    moveTo(cx - s * 0.28f, cy + s * 0.02f)
                    lineTo(cx - s * 0.06f, cy + s * 0.22f)
                    lineTo(cx + s * 0.30f, cy - s * 0.18f)
                }
                drawPath(p, tint, style = stroke)
            }

            "chevron" -> {
                val p = Path().apply {
                    moveTo(cx - s * 0.10f, cy - s * 0.22f)
                    lineTo(cx + s * 0.14f, cy)
                    lineTo(cx - s * 0.10f, cy + s * 0.22f)
                }
                drawPath(p, tint, style = stroke)
            }

            "close" -> {
                drawLine(tint, Offset(cx - s * 0.22f, cy - s * 0.22f), Offset(cx + s * 0.22f, cy + s * 0.22f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(cx + s * 0.22f, cy - s * 0.22f), Offset(cx - s * 0.22f, cy + s * 0.22f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            "memory" -> {
                val chipSize = s * 0.44f
                val tl = Offset(cx - chipSize / 2f, cy - chipSize / 2f)
                drawRoundRect(tint, topLeft = tl, size = Size(chipSize, chipSize), cornerRadius = CornerRadius(s * 0.08f), style = stroke)
                val pinOffsets = listOf(-s * 0.11f, s * 0.11f)
                for (o in pinOffsets) {
                    drawLine(tint, Offset(cx + o, tl.y), Offset(cx + o, tl.y - s * 0.12f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(tint, Offset(cx + o, tl.y + chipSize), Offset(cx + o, tl.y + chipSize + s * 0.12f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(tint, Offset(tl.x, cy + o), Offset(tl.x - s * 0.12f, cy + o), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(tint, Offset(tl.x + chipSize, cy + o), Offset(tl.x + chipSize + s * 0.12f, cy + o), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }

            "qr" -> {
                val q = s * 0.22f
                val r = CornerRadius(s * 0.04f)
                drawRoundRect(tint, topLeft = Offset(cx - s * 0.30f, cy - s * 0.30f), size = Size(q, q), cornerRadius = r, style = stroke)
                drawRoundRect(tint, topLeft = Offset(cx + s * 0.08f, cy - s * 0.30f), size = Size(q, q), cornerRadius = r, style = stroke)
                drawRoundRect(tint, topLeft = Offset(cx - s * 0.30f, cy + s * 0.08f), size = Size(q, q), cornerRadius = r, style = stroke)
                drawCircle(tint, radius = s * 0.06f, center = Offset(cx + s * 0.19f, cy + s * 0.19f))
            }

            "download" -> {
                drawLine(tint, Offset(cx, cy - s * 0.30f), Offset(cx, cy + s * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(cx - s * 0.16f, cy + s * 0.00f)
                    lineTo(cx, cy + s * 0.16f)
                    lineTo(cx + s * 0.16f, cy + s * 0.00f)
                }
                drawPath(arrow, tint, style = stroke)
                drawLine(tint, Offset(cx - s * 0.28f, cy + s * 0.30f), Offset(cx + s * 0.28f, cy + s * 0.30f), strokeWidth = sw, cap = StrokeCap.Round)
            }

            else -> {
                drawCircle(tint, radius = s * 0.14f, center = Offset(cx, cy), style = stroke)
            }
        }
    }
}

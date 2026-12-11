package com.example.smarttvtuner.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.smarttvtuner.TileSizeMode
import com.example.smarttvtuner.model.TvAppItem
import com.example.smarttvtuner.ui.theme.GlassColors

private val AppCardCornerShape = RoundedCornerShape(14.dp)
private val AppCardNormalBorder = Border(BorderStroke(1.dp, GlassColors.BorderSubtle), shape = AppCardCornerShape)
private val AppCardFocusedBorder = Border(BorderStroke(2.5.dp, GlassColors.BorderFocused), shape = AppCardCornerShape)
private val AppLabelRegular = TextStyle(
    color = Color(0xFFF1F5F9),
    fontSize = 14.5.sp,
    fontWeight = FontWeight.Medium,
    shadow = GlassColors.ReadableTextShadow
)
private val AppLabelRegularFocused = TextStyle(
    color = Color.White,
    fontSize = 14.5.sp,
    fontWeight = FontWeight.Bold,
    shadow = GlassColors.ReadableTextShadow
)
private val AppLabelCompact = TextStyle(
    color = Color(0xFFF1F5F9),
    fontSize = 14.sp,
    fontWeight = FontWeight.Medium,
    shadow = GlassColors.ReadableTextShadow
)
private val AppLabelCompactFocused = TextStyle(
    color = Color.White,
    fontSize = 14.sp,
    fontWeight = FontWeight.Bold,
    shadow = GlassColors.ReadableTextShadow
)

private val AppLabelLarge = TextStyle(
    color = Color(0xFFF1F5F9),
    fontSize = 15.5.sp,
    fontWeight = FontWeight.Medium,
    shadow = GlassColors.ReadableTextShadow
)
private val AppLabelLargeFocused = TextStyle(
    color = Color.White,
    fontSize = 15.5.sp,
    fontWeight = FontWeight.Bold,
    shadow = GlassColors.ReadableTextShadow
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTileCard(
    item: TvAppItem,
    isCompact: Boolean,
    tileSizeMode: TileSizeMode = TileSizeMode.STANDARD,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cardWidth = (if (isCompact) tileSizeMode.compactWidthDp else tileSizeMode.favWidthDp).dp
    val cardHeight = (if (isCompact) tileSizeMode.compactHeightDp else tileSizeMode.favHeightDp).dp
    var isFocused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.width(cardWidth + 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier
                .size(width = cardWidth, height = cardHeight)
                .onFocusChanged { state ->
                    isFocused = state.isFocused
                    if (state.isFocused) {
                        onFocused()
                    }
                },
            shape = ClickableSurfaceDefaults.shape(AppCardCornerShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = GlassColors.FocusTint,
                pressedContainerColor = GlassColors.FocusTint,
                contentColor = Color.White,
                focusedContentColor = Color.White
            ),
            border = ClickableSurfaceDefaults.border(
                border = AppCardNormalBorder,
                focusedBorder = AppCardFocusedBorder
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(AppCardCornerShape)
                    .background(GlassColors.CardBrush),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = item.imageBitmap,
                    contentDescription = item.label,
                    contentScale = if (item.isWideBanner) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (item.isWideBanner) 0.dp else 8.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Text(
            text = item.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(cardWidth),
            style = when {
                tileSizeMode == TileSizeMode.LARGE && !isCompact && isFocused -> AppLabelLargeFocused
                tileSizeMode == TileSizeMode.LARGE && !isCompact -> AppLabelLarge
                (isCompact || tileSizeMode == TileSizeMode.COMPACT) && isFocused -> AppLabelCompactFocused
                isCompact || tileSizeMode == TileSizeMode.COMPACT -> AppLabelCompact
                isFocused -> AppLabelRegularFocused
                else -> AppLabelRegular
            }
        )
    }
}

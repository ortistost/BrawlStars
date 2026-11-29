package com.brawl.siralama

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private val SHAPE = RoundedCornerShape(16.dp)
private val CARD_FILL = Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF1EFFF)))
private val CARD_LINE = Brush.horizontalGradient(listOf(Color(0xFFD5CEFF), Color(0xFFBFE3FF)))
private val BACKGROUND = Brush.verticalGradient(listOf(Color(0xFFEDE9FF), Color(0xFFF7F8FF), Color(0xFFE8F6FF)))

/** Bütün listelerde kullanılan kart görünümü. */
fun Modifier.card(): Modifier = clip(SHAPE).background(CARD_FILL).border(1.dp, CARD_LINE, SHAPE)

/** Ekran değişince hafif belirme ve yukarı kayma. Sadece çizim katmanında çalışır. */
fun Modifier.appear(key: Any?): Modifier = composed {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(key) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(220))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24f
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Color(0xFF4B3FD1),
        onPrimary = Color.White,
        secondaryContainer = Color(0xFFDCD6FF),
        onSecondaryContainer = Color(0xFF1D1660),
        surface = Color(0xFFFBFAFF),
    )
    MaterialTheme(colorScheme = colors) {
        Surface(color = Color.Transparent, contentColor = Color(0xFF17152B)) {
            Box(Modifier.fillMaxSize().background(BACKGROUND)) { content() }
        }
    }
}

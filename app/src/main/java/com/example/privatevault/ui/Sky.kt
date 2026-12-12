package com.example.privatevault.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import com.example.privatevault.R
import androidx.compose.ui.unit.dp

internal fun Modifier.skyBackdrop() = drawWithCache {
    val band = 230.dp.toPx().coerceAtMost(size.height).coerceAtLeast(1f)
    val sky = Brush.verticalGradient(
        listOf(if (nightMode) Color(0xFF10283B) else Color(0xFFB0E0F7),
            if (nightMode) Color(0xFF1B3C50) else Color(0xFFE5F4FD), Bg), endY = band
    )
    val cloudRadius = 22.dp.toPx()
    val centers = listOf(0.03f to 0.51f, 0.31f to 0.27f, 0.79f to 0.36f, 1.02f to 0.20f)
    onDrawBehind {
        drawRect(sky)
        if (nightMode) {
            val moon = Offset(size.width * 0.86f, band * 0.25f)
            drawCircle(Color(0xFFFFE8A3), 13.dp.toPx(), moon)
            drawCircle(Color(0xFF163748), 12.dp.toPx(), moon + Offset(6.dp.toPx(), -4.dp.toPx()))
            val stars = listOf(0.70f to 0.16f, 0.94f to 0.48f, 0.62f to 0.36f, 0.78f to 0.58f, 0.49f to 0.20f, 0.56f to 0.47f)
            stars.forEachIndexed { i, (x, y) ->
                val c = Offset(size.width * x, band * y)
                drawCircle(Color(0xFFFFE8A3), if (i % 2 == 0) 2.4.dp.toPx() else 1.6.dp.toPx(), c)
            }
        } else {
            val sun = Offset(size.width * 0.72f, band * 0.22f)
            val halo = 56.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFED96), Color(0x00FFED96)), sun, halo), halo, sun)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFCDD), Color(0xFFFFBD43)),
                sun, 21.dp.toPx()), 21.dp.toPx(), sun)
        }
        // Soft snow particles in the sky.
        listOf(0.11f to 0.16f, 0.23f to 0.38f, 0.42f to 0.13f, 0.56f to 0.33f, 0.92f to 0.61f).forEachIndexed { i, (x, y) ->
            val c = Offset(size.width * x, band * y)
            drawCircle(Color.White.copy(alpha = if (nightMode) 0.55f else 0.72f), (1.2f + (i % 2) * 0.7f).dp.toPx(), c)
        }
        for ((x, y) in centers) {
            val center = Offset(size.width * x, band * y)
            for (i in -2..2) {
                val r = cloudRadius * (1f - kotlin.math.abs(i) * 0.16f)
                drawCircle(if (nightMode) Color(0xFF263D4B) else Color(0xFFF0FAFF), r,
                    center + Offset(i * cloudRadius * 0.7f, (cloudRadius - r) * 0.9f))
            }
        }
    }
}

@Composable
internal fun WinterSkyAccent() {
    Box(Modifier.fillMaxWidth().height(if (nightMode) 78.dp else 54.dp), contentAlignment = Alignment.Center) {
        if (nightMode) {
            Image(
                painterResource(R.drawable.santa_flight), contentDescription = null,
                modifier = Modifier.fillMaxWidth(0.68f).height(54.dp).rotate(-7f)
            )
        }
    }
}

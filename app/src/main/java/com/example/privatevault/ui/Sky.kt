package com.example.privatevault.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal fun Modifier.skyBackdrop() = drawWithCache {
    val band = 210.dp.toPx().coerceAtMost(size.height).coerceAtLeast(1f)
    val sky = Brush.verticalGradient(listOf(if (nightMode) Color(0xFF163748) else Color(0xFFB0E0F7), if (nightMode) Card else Color(0xFFE5F4FD), Bg), endY = band)
    val radius = 22.dp.toPx()
    val centers = listOf(0.03f to 0.51f, 0.31f to 0.27f, 0.76f to 0.44f, 1.02f to 0.20f)
    onDrawBehind {
        drawRect(sky)
        if (nightMode) {
            val moon = Offset(size.width * 0.86f, band * 0.25f)
            drawCircle(Color(0xFFFFE8A3), 13.dp.toPx(), moon)
            drawCircle(Color(0xFF163748), 12.dp.toPx(), moon + Offset(6.dp.toPx(), -4.dp.toPx()))
            val stars = listOf(0.70f to 0.16f, 0.94f to 0.48f, 0.62f to 0.36f, 0.78f to 0.58f)
            stars.forEachIndexed { i, (x, y) ->
                val c = Offset(size.width * x, band * y)
                drawCircle(Color(0xFFFFE8A3), if (i % 2 == 0) 2.4.dp.toPx() else 1.6.dp.toPx(), c)
            }
        } else {
            val sun = Offset(size.width * 0.86f, band * 0.25f)
            drawCircle(Color(0xFFFFD36E).copy(alpha = 0.22f), 30.dp.toPx(), sun)
            drawCircle(Color(0xFFFFC857), 17.dp.toPx(), sun)
            drawCircle(Color(0xFFFFE8A6), 12.dp.toPx(), sun + Offset(-4.dp.toPx(), -4.dp.toPx()))
        }
        for ((x, y) in centers) {
            val center = Offset(size.width * x, band * y)
            for (i in -2..2) {
                val r = radius * (1f - kotlin.math.abs(i) * 0.16f)
                drawCircle(if (nightMode) Color(0xFF263D4B) else Color(0xFFF0FAFF), r, center + Offset(i * radius * 0.7f, (radius - r) * 0.9f))
            }
        }
    }
}

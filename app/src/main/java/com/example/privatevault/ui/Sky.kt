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
        for ((x, y) in centers) {
            val center = Offset(size.width * x, band * y)
            for (i in -2..2) {
                val r = radius * (1f - kotlin.math.abs(i) * 0.16f)
                drawCircle(if (nightMode) Color(0xFF263D4B) else Color(0xFFF0FAFF), r, center + Offset(i * radius * 0.7f, (radius - r) * 0.9f))
            }
        }
    }
}

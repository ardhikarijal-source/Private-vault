package com.example.privatevault.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

internal fun Modifier.skyBackdrop() = drawWithCache {
    val band = 230.dp.toPx().coerceAtMost(size.height).coerceAtLeast(1f)
    val sky = Brush.verticalGradient(
        listOf(if (nightMode) Color(0xFF10283B) else Color(0xFFB0E0F7),
            if (nightMode) Color(0xFF1B3C50) else Color(0xFFE5F4FD), Bg), endY = band
    )
    val cloudRadius = 22.dp.toPx()
    val centers = listOf(0.03f to 0.51f, 0.31f to 0.27f, 0.76f to 0.44f, 1.02f to 0.20f)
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
            // Siluet Santa dan kereta rusa terbang; tetap berupa dekorasi latar yang tidak mengganggu konten.
            val sx = size.width * 0.16f
            val sy = band * 0.64f
            val unit = 1.dp.toPx()
            fun p(x: Float, y: Float) = Offset(sx + x * unit, sy + y * unit)
            val deer = Color(0xFFB98A62)
            // Tiga rusa, digambar kecil dengan garis antler dan tubuh sederhana.
            listOf(0f, 23f, 46f).forEach { dx ->
                drawOval(deer, topLeft = p(dx, 5f), size = androidx.compose.ui.geometry.Size(15f * unit, 7f * unit))
                drawCircle(deer, 3.2f * unit, p(dx + 14f, 4f))
                drawLine(deer, p(dx + 4f, 10f), p(dx + 2f, 16f), 1.5f * unit)
                drawLine(deer, p(dx + 10f, 10f), p(dx + 12f, 16f), 1.5f * unit)
                drawLine(deer, p(dx + 15f, 2f), p(dx + 18f, -3f), 1.1f * unit)
                drawLine(deer, p(dx + 18f, -3f), p(dx + 21f, -5f), 1.1f * unit)
                drawLine(deer, p(dx + 18f, -3f), p(dx + 17f, -7f), 1.1f * unit)
            }
            // Tali kekang menuju kereta.
            drawLine(Color(0xFFD8B77C), p(60f, 7f), p(75f, 8f), 1.dp.toPx())
            val red = Color(0xFFD9474F)
            val sleigh = Path().apply {
                moveTo(p(73f, 7f).x, p(73f, 7f).y)
                lineTo(p(101f, 7f).x, p(101f, 7f).y)
                quadraticTo(p(110f, 8f).x, p(110f, 8f).y, p(106f, 14f).x, p(106f, 14f).y)
                lineTo(p(81f, 14f).x, p(81f, 14f).y)
                quadraticTo(p(70f, 14f).x, p(70f, 14f).y, p(73f, 7f).x, p(73f, 7f).y)
                close()
            }
            drawPath(sleigh, red)
            drawLine(Color(0xFFFFD58A), p(75f, 16f), p(109f, 16f), 1.6f * unit)
            drawLine(Color(0xFFFFD58A), p(109f, 16f), p(114f, 13f), 1.6f * unit)
            // Santa: badan merah, kepala, janggut dan topi putih-merah.
            drawCircle(Color(0xFFFFD2B4), 4.2f * unit, p(84f, 1f))
            drawOval(red, topLeft = p(80f, -4f), size = androidx.compose.ui.geometry.Size(10f * unit, 5f * unit))
            drawLine(Color.White, p(80f, -1f), p(90f, -1f), 2.1f * unit)
            drawCircle(Color.White, 2f * unit, p(90f, -5f))
            drawCircle(Color(0xFFF5F2E8), 3.5f * unit, p(85f, 5f))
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

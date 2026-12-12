package com.example.privatevault.ui

import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

internal var nightMode by androidx.compose.runtime.mutableStateOf(false)
private fun tone(light: Long, night: Long) = Color(if (nightMode) night else light)
val Bg get() = tone(0xFFF4FAFE, 0xFF0D1922)
val Card get() = tone(0xFFFFFFFF, 0xFF192A36)
val Card2 get() = tone(0xFFE7F2F9, 0xFF263C4A)
val Line get() = tone(0xFFB9CFDD, 0xFF496272)
val Accent get() = tone(0xFF006A96, 0xFF83D4FC)
val Muted get() = tone(0xFF455F70, 0xFFB6CADA)

/** Tandai bahwa aplikasi sengaja keluar sebentar (mis. membuka pemilih file) agar tidak ikut terkunci saat kembali. */
object ExternalFlow { @Volatile var active = false }

@Composable
fun VaultTheme(content: @Composable () -> Unit) = MaterialTheme(
    shapes = Shapes(small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
    colorScheme = if (nightMode) darkColorScheme(primary = Accent, onPrimary = Color(0xFF00364B),
        background = Bg, surface = Card, surfaceVariant = Card2, surfaceContainer = Card, surfaceContainerHigh = Card2,
        onSurfaceVariant = Muted, outline = Line) else lightColorScheme(
        primary = Accent, onPrimary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD7EDF9), onSecondaryContainer = Color(0xFF14364B),
        background = Bg, surface = Card,
        onBackground = Color(0xFF14364B), onSurface = Color(0xFF14364B),
        surfaceVariant = Card2, onSurfaceVariant = Muted,
        outline = Line, outlineVariant = Line,
        surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2),
    content = content)

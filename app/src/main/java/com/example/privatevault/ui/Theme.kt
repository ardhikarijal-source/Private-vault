package com.example.privatevault.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFFF4FAFE); val Card = Color(0xFFFFFFFF); val Card2 = Color(0xFFE7F2F9)
val Line = Color(0xFFB9CFDD); val Accent = Color(0xFF006A96); val Muted = Color(0xFF455F70)

/** Tandai bahwa aplikasi sengaja keluar sebentar (mis. membuka pemilih file) agar tidak ikut terkunci saat kembali. */
object ExternalFlow { @Volatile var active = false }

@Composable
fun VaultTheme(content: @Composable () -> Unit) = MaterialTheme(
    shapes = Shapes(small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
    colorScheme = lightColorScheme(
        primary = Accent, onPrimary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD7EDF9), onSecondaryContainer = Color(0xFF14364B),
        background = Bg, surface = Card,
        onBackground = Color(0xFF14364B), onSurface = Color(0xFF14364B),
        surfaceVariant = Card2, onSurfaceVariant = Muted,
        outline = Line, outlineVariant = Line,
        surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2),
    content = content)

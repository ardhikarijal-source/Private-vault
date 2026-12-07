package com.example.privatevault.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF111815); val Card = Color(0xFF1B2621); val Card2 = Color(0xFF293831)
val Line = Color(0xFF475B50); val Accent = Color(0xFFADF0BF); val Muted = Color(0xFFBACCC0)

/** Tandai bahwa aplikasi sengaja keluar sebentar (mis. membuka pemilih file) agar tidak ikut terkunci saat kembali. */
object ExternalFlow { @Volatile var active = false }

@Composable
fun VaultTheme(content: @Composable () -> Unit) = MaterialTheme(
    shapes = Shapes(small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
    colorScheme = darkColorScheme(
        primary = Accent, onPrimary = Color(0xFF123321),
        secondaryContainer = Color(0xFF314A3C), onSecondaryContainer = Color(0xFFEAF0FF),
        background = Bg, surface = Card,
        onBackground = Color(0xFFEAF0FF), onSurface = Color(0xFFEAF0FF),
        surfaceVariant = Card2, onSurfaceVariant = Muted,
        outline = Line, outlineVariant = Line,
        surfaceContainer = Card, surfaceContainerHigh = Card2, surfaceContainerHighest = Card2),
    content = content)

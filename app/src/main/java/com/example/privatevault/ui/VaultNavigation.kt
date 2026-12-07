package com.example.privatevault.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.privatevault.Screen

private val destinations = listOf(
    Triple(Screen.Home, "Beranda", Icons.Default.Home),
    Triple(Screen.RootFiles, "Gambar", Icons.Default.Image),
    Triple(Screen.Fav, "Favorit", Icons.Default.FavoriteBorder),
    Triple(Screen.Settings, "Pengaturan", Icons.Default.Settings)
)

@Composable
internal fun VaultNavigation(screen: Screen, select: (Screen) -> Unit, add: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.weight(1f), shape = CircleShape, color = Color(0xFF202C42)) {
            Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                destinations.forEach { (page, label, icon) ->
                    val active = page == screen
                    val ink = if (active) Color(0xFF17223A) else Color(0xFFCFD9EA)
                    Row(Modifier.clip(CircleShape).background(if (active) Color(0xFFE4EDFF) else Color.Transparent)
                        .selectable(active, role = Role.Tab) { select(page) }
                        .animateContentSize().sizeIn(minHeight = 48.dp, minWidth = 48.dp).padding(horizontal = 9.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, if (active) null else label, tint = ink)
                        if (active) Text(label, Modifier.padding(start = 5.dp), color = ink,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (screen == Screen.Home) FloatingActionButton(add, shape = CircleShape, containerColor = Color(0xFFFF918B)) {
            Icon(Icons.Default.Add, "Tambah file", tint = Color(0xFF381514))
        }
    }
}

@Composable
internal fun VaultPet(event: Any, face: String, waiting: Boolean = false) {
    val bounce = remember { Animatable(0f) }
    LaunchedEffect(event) {
        bounce.snapTo(1f)
        bounce.animateTo(0f, spring(dampingRatio = 0.45f))
    }
    val tilt = if (waiting) rememberInfiniteTransition(label = "Kucing").animateFloat(
        -8f, 8f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "Goyangan"
    ).value else 0f
    Text(face, Modifier.clearAndSetSemantics { }.graphicsLayer {
        translationY = -5.dp.toPx() * bounce.value
        rotationZ = tilt
    }, fontSize = 26.sp)
}

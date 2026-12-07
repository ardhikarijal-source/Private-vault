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
        Surface(Modifier.weight(1f), shape = CircleShape, color = Card2) {
            Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()).padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                destinations.forEach { (page, label, icon) ->
                    val active = page == screen
                    val ink = if (active) Color(0xFF17223A) else Color(0xFFCFD9EA)
                    Row(Modifier.clip(CircleShape).background(if (active) Accent else Color.Transparent)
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
        if (screen == Screen.Home) FloatingActionButton(add, shape = androidx.compose.foundation.shape.RoundedCornerShape(19.dp), containerColor = Color(0xFFFFCA98)) {
            Icon(Icons.Default.Add, "Tambah file", tint = Color(0xFF003B4C))
        }
    }
}

@Composable
internal fun VaultMark(event: Any) {
    val lift = remember { Animatable(0f) }
    LaunchedEffect(event) {
        lift.snapTo(1f)
        lift.animateTo(0f, spring(dampingRatio = 0.6f))
    }
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(com.example.privatevault.R.drawable.vault_mark), null,
        Modifier.size(42.dp).graphicsLayer { rotationZ = -9f * lift.value; translationY = -4.dp.toPx() * lift.value }
    )
}

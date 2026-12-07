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
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        color = Card, shadowElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Card2, Card)))
            .navigationBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            destinations.forEachIndexed { index, (page, label, icon) ->
                if (index == 2) {
                    Box(Modifier.size(56.dp).background(Card2, CircleShape), contentAlignment = Alignment.Center) {
                        if (screen == Screen.Home || screen == Screen.RootFiles) {
                            FilledIconButton(onClick = add, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Default.Add, "Tambah file")
                            }
                        } else {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.example.privatevault.R.drawable.vault_mark),
                                "Dhika App", Modifier.size(36.dp))
                        }
                    }
                }
                val active = screen == page
                val ink = if (active) Accent else Muted
                Column(Modifier.weight(1f).clip(CircleShape).selectable(active, role = Role.Tab) { select(page) }
                    .heightIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, null, tint = ink)
                    Text(label, color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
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

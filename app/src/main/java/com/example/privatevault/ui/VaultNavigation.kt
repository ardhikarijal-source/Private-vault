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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.privatevault.Screen

private val destinations = listOf(
    Triple(Screen.Home, "Beranda", Icons.Default.Home),
    Triple(Screen.RootFiles, "Utama", Icons.Default.Image),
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
                            IconButton(onClick = add, modifier = Modifier.size(48.dp)
                                .shadow(5.dp, CircleShape)
                                .background(Brush.verticalGradient(listOf(Color(0xFF66DEFF),
                                    Color(0xFF1386DD), Color(0xFF074BA4))), CircleShape)
                                .border(1.dp, Color(0x88E1FAFF), CircleShape)) {
                                Icon(Icons.Default.Add, null, Modifier.offset(y = 2.dp).size(32.dp), tint = Color(0x99002F70))
                                Icon(Icons.Default.Add, "Tambah file", Modifier.size(32.dp), tint = Color.White)
                            }
                        } else {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.example.privatevault.R.drawable.vault_mark),
                                "Dhika App", Modifier.size(36.dp))
                        }
                    }
                }
                val active = screen == page
                val emphasis by animateFloatAsState(
                    targetValue = if (active) 1f else 0f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
                    label = "Tab lift"
                )
                val ink = if (active) Accent else Muted
                Column(Modifier.weight(1f).clip(CircleShape).selectable(active, role = Role.Tab) { select(page) }
                    .heightIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, null, tint = ink, modifier = Modifier.graphicsLayer {
                        scaleX = 1f + 0.14f * emphasis
                        scaleY = scaleX
                        translationY = -3.dp.toPx() * emphasis
                    })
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

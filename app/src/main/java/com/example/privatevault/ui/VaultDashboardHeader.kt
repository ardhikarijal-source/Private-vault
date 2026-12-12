package com.example.privatevault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import java.time.LocalTime
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged

@Composable
internal fun VaultDashboardHeader(
    count: Int, folders: Int, ready: Boolean, search: () -> Unit, favorites: () -> Unit,
    background: CardBackground?, onAspect: (Float) -> Unit, onEditBackground: () -> Unit
) {
    val ink = if (nightMode) Color(0xFFE4F5FF) else Color(0xFF15374D)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.fillMaxWidth().onSizeChanged {
                if (it.height > 0) onAspect(it.width.toFloat() / it.height)
            }.clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 30.dp, bottomEnd = 10.dp)).snowTrim()
                .background(Brush.linearGradient(if (nightMode) listOf(Card2, Card, Bg) else listOf(Color(0xFFD3EEFE), Color(0xFFE4F5FF), Color(0xFFF7FCFF))))
        ) {
            if (background != null) {
                CardPhoto(background, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x18FFFFFF), Color(0x440A2638)))))
            }
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Brankas saya", Modifier.weight(1f), color = ink, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
                    FilledTonalIconButton(onClick = onEditBackground, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Default.Edit, "Ubah foto latar Brankas saya", tint = ink)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (ready) "$count file  ·  $folders folder" else "Memuat koleksi…", color = ink, modifier = Modifier.weight(1f))
                }
                Surface(onClick = search, color = Card, shape = CircleShape) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Search, null, tint = ink)
                        Spacer(Modifier.width(10.dp))
                        Text("Cari file atau folder", color = ink)
                    }
                }
            }
        }
        Surface(onClick = favorites, shape = RoundedCornerShape(18.dp), color = Card2) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Favorite, null, tint = Color(0xFF0075AF))
                Text("Favorit", Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
        }
    }
}

@Composable
internal fun HomeGreeting(onTrash: () -> Unit) {
    val greeting by produceState(currentGreeting()) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = currentGreeting()
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 76.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(greeting, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
        FilledTonalIconButton(onClick = onTrash) { Icon(Icons.Default.DeleteOutline, "Sampah") }
    }
}

private fun currentGreeting() = when (LocalTime.now().hour) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

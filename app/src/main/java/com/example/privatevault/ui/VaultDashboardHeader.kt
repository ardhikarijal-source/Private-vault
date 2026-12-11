package com.example.privatevault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
internal fun VaultDashboardHeader(
    count: Int, folders: Int, ready: Boolean, search: () -> Unit, favorites: () -> Unit,
    trash: () -> Unit, backgroundUri: String?, onEditBackground: () -> Unit
) {
    val ink = if (nightMode) Color(0xFFE4F5FF) else Color(0xFF15374D)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dhika Vault", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("❄️", fontSize = 18.sp)
            FilledTonalIconButton(onClick = trash, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.DeleteOutline, "Sampah")
            }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp, bottomStart = 30.dp, bottomEnd = 10.dp))
                .background(Brush.linearGradient(if (nightMode) listOf(Card2, Card, Bg) else listOf(Color(0xFFD3EEFE), Color(0xFFE4F5FF), Color(0xFFF7FCFF))))
        ) {
            if (backgroundUri != null) {
                AsyncImage(model = backgroundUri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(), alpha = 0.38f)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0xAAFFFFFF)))))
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
                    Text("🎄", fontSize = 18.sp)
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
                Text("✨", fontSize = 15.sp)
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
        }
    }
}

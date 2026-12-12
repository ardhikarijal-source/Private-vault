package com.example.privatevault.ui

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest

internal data class CardBackground(val uri: String, val zoom: Float = 1f, val x: Float = .5f, val y: Float = .5f) {
    fun save(prefs: SharedPreferences) {
        prefs.edit().putString("home_background_uri", uri).putFloat("card_zoom", zoom)
            .putFloat("card_x", x).putFloat("card_y", y).apply()
    }
}

internal fun SharedPreferences.readCardBackground(): CardBackground? {
    val uri = getString("home_background_uri", null) ?: return null
    return CardBackground(uri, getFloat("card_zoom", 1f), getFloat("card_x", .5f), getFloat("card_y", .5f))
}

@Composable
private fun cardPainter(uri: String): AsyncImagePainter {
    val context = LocalContext.current
    return rememberAsyncImagePainter(remember(uri, context) {
        ImageRequest.Builder(context).data(uri).size(2048).build()
    })
}

private fun Size.cover(frame: Size, zoom: Float): Size {
    val factor = maxOf(frame.width / width, frame.height / height) * zoom
    return Size(width * factor, height * factor)
}

@Composable
internal fun CardPhoto(crop: CardBackground, modifier: Modifier, painter: AsyncImagePainter = cardPainter(crop.uri)) {
    if (painter.state !is AsyncImagePainter.State.Success) return
    Canvas(modifier) {
        val image = painter.intrinsicSize.cover(size, crop.zoom)
        translate((size.width - image.width) * crop.x, (size.height - image.height) * crop.y) {
            with(painter) { draw(image) }
        }
    }
}

@Composable
internal fun CardCropDialog(initial: CardBackground, aspect: Float, cancel: () -> Unit, save: (CardBackground) -> Unit) {
    var crop by remember(initial) { mutableStateOf(initial) }
    val painter = cardPainter(initial.uri)
    val ready = painter.state is AsyncImagePainter.State.Success
    VaultDialog(onDismissRequest = cancel, title = { Text("Atur latar kartu") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Geser foto dan cubit untuk mengatur bagian yang terlihat.")
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(aspect).clip(MaterialTheme.shapes.large),
                contentAlignment = Alignment.Center) {
                when {
                    ready -> CardPhoto(crop, Modifier.matchParentSize().pointerInput(painter, aspect) {
                        detectTransformGestures { center, pan, scale, _ ->
                            val frame = Size(size.width.toFloat(), size.height.toFloat())
                            val zoom = (crop.zoom * scale).coerceIn(1f, 5f)
                            val old = painter.intrinsicSize.cover(frame, crop.zoom)
                            val next = painter.intrinsicSize.cover(frame, zoom)
                            fun focus(value: Float, before: Float, after: Float, pivot: Float, delta: Float): Float {
                                if (after < 0.5f) return .5f
                                return (((value * before + pivot) * zoom / crop.zoom - pivot - delta) / after).coerceIn(0f, 1f)
                            }
                            crop = crop.copy(zoom = zoom,
                                x = focus(crop.x, old.width - frame.width, next.width - frame.width, center.x, pan.x),
                                y = focus(crop.y, old.height - frame.height, next.height - frame.height, center.y, pan.y))
                        }
                    }, painter)
                    painter.state is AsyncImagePainter.State.Error -> Text("Foto gagal dibuka. Pilih gambar lain.")
                    else -> CircularProgressIndicator()
                }
            }
            Slider(value = crop.zoom, onValueChange = { crop = crop.copy(zoom = it) }, valueRange = 1f..5f, enabled = ready)
            TextButton(onClick = { crop = CardBackground(initial.uri) }) { Text("Atur ulang") }
        }
    }, confirmButton = {
        TextButton(enabled = ready, onClick = { save(crop) }) { Text("Simpan") }
    }, dismissButton = { CancelButton(onClick = cancel) })
}

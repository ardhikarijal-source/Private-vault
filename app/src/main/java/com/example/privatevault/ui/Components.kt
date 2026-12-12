package com.example.privatevault.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Danger = Color(0xFFAD3657)
private val DangerText = Color(0xFFA12847)

@Composable
fun ConfirmButton(text: String, destructive: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 9.dp else 20.dp, label = "Sudut tombol")
    Button(
        onClick = onClick, enabled = enabled, interactionSource = interaction,
        shape = RoundedCornerShape(topStart = corner, topEnd = corner, bottomStart = corner, bottomEnd = 8.dp),
        colors = if (destructive) ButtonDefaults.buttonColors(containerColor = Danger, contentColor = Color.White)
                 else ButtonDefaults.buttonColors()
    ) { Text(text) }
}

@Composable
fun CancelButton(text: String = "Batal", enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, shape = androidx.compose.foundation.shape.CircleShape) { Text(text) }
}

@Composable
fun ActionRow(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card2).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (destructive) DangerText else Accent)
        Spacer(Modifier.width(14.dp))
        Text(label, color = if (destructive) DangerText else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun ProgressChip(text: String, progress: Float?, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 96.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = Card2, tonalElevation = 6.dp, shadowElevation = 8.dp) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (progress != null) CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
                else CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
                Text(text, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
            }
        }
    }
}
 

/**
 * Slider scroll cepat di sisi kanan. Berupa overlay di atas gambar (tidak menggeser grid): meluncur masuk dari
 * kanan ke kiri hanya saat daftar digulir atau slider diseret, lalu meluncur keluar saat berhenti.
 * Posisi dihitung dari jarak gulir dalam piksel, termasuk bagian baris yang sudah lewat.
 */
@Composable
fun FastScrollbar(
    state: LazyGridState,
    totalItems: Int,
    modifier: Modifier = Modifier,
    label: (Int) -> String = { "${it + 1} / $totalItems" }
) {
    val layout = state.layoutInfo
    val first = layout.visibleItemsInfo.firstOrNull { it.row >= 0 } ?: return
    if (totalItems == 0 || layout.totalItemsCount != totalItems) return
    val columns = if (first.row > 0) (first.index - first.column) / first.row
        else layout.visibleItemsInfo.count { it.row == 0 }
    if (columns <= 0) return
    val stride = first.size.height + layout.mainAxisItemSpacing
    val rows = (totalItems + columns - 1) / columns
    val range = rows * stride - layout.mainAxisItemSpacing + layout.beforeContentPadding +
        layout.afterContentPadding - layout.viewportSize.height
    if (stride <= 0 || range <= 0) return
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var awake by remember { mutableStateOf(false) }
    var heightPx by remember { mutableFloatStateOf(0f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) awake = true else { delay(1000); awake = false }
    }
    val visible = awake || dragging
    val trackWidth by animateDpAsState(if (dragging) 48.dp else 36.dp, tween(150), label = "trackWidth")
    val thumbWidth by animateDpAsState(if (dragging) 14.dp else 8.dp, tween(150), label = "thumbWidth")
    // Posisi geser: 0 = terlihat penuh, trackWidth+12dp = tersembunyi di luar tepi kanan layar.
    val slideX by animateDpAsState(if (visible) 0.dp else trackWidth + 12.dp, tween(240), label = "slideX")
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(200), label = "alpha")
    val minThumbPx = with(density) { 72.dp.toPx() }

    val position = state.firstVisibleItemIndex / columns * stride + state.firstVisibleItemScrollOffset
    val naturalFraction = (position.toFloat() / range).coerceIn(0f, 1f)
    val fraction = if (dragging) dragFraction else naturalFraction
    val thumbPx = minOf(minThumbPx, heightPx * 0.5f)
    val thumbTop = ((heightPx - thumbPx) * fraction).coerceAtLeast(0f)
    val currentIndex = (fraction * (totalItems - 1)).roundToInt().coerceIn(0, totalItems - 1)

    // Sudah benar-benar hilang: lepas dari komposisi agar tidak menangkap sentuhan sama sekali.
    if (!visible && alpha == 0f) return

    Box(
        modifier.fillMaxHeight().width(trackWidth)
            .offset { IntOffset(slideX.roundToPx(), 0) }
            .onSizeChanged { heightPx = it.height.toFloat() }
            .pointerInput(state, totalItems, columns, stride, range) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val thumb = minOf(minThumbPx, size.height * 0.5f)
                    val travel = (size.height - thumb).coerceAtLeast(1f)
                    val start = (state.firstVisibleItemIndex / columns * stride + state.firstVisibleItemScrollOffset)
                    val grab = down.position.y - travel * start / range
                    val anchor = if (grab in 0f..thumb) grab else thumb / 2
                    fun seek(y: Float) {
                        dragFraction = ((y - anchor) / travel).coerceIn(0f, 1f)
                        val pixels = (dragFraction * range).roundToInt()
                        val row = minOf(pixels / stride, rows - 1)
                        state.requestScrollToItem(row * columns, pixels - row * stride)
                    }
                    dragging = true
                    try {
                        seek(down.position.y)
                        down.consume()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            seek(change.position.y)
                            change.consume()
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize().alpha(alpha)) {
            val tw = thumbWidth.toPx()
            val cx = size.width - 14.dp.toPx()
            drawRoundRect(Color(0x55000000), Offset(cx - 3.dp.toPx(), 0f), Size(6.dp.toPx(), size.height), CornerRadius(3.dp.toPx()))
            drawRoundRect(Color(0x66000000), Offset(cx - tw / 2f - 2.dp.toPx(), thumbTop - 2.dp.toPx()), Size(tw + 4.dp.toPx(), thumbPx + 4.dp.toPx()), CornerRadius((tw + 4.dp.toPx()) / 2f))
            drawRoundRect(if (dragging) Accent else Color(0xE68FB4FF), Offset(cx - tw / 2f, thumbTop), Size(tw, thumbPx), CornerRadius(tw / 2f))
        }
        if (dragging) Text(
            label(currentIndex), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopEnd)
                .offset { IntOffset(-(trackWidth.roundToPx() + 8.dp.roundToPx()), (thumbTop + thumbPx / 2f - 18.dp.toPx()).roundToInt()) }
                .wrapContentWidth(Alignment.End, unbounded = true)
                .background(Color(0xEE1A2644), RoundedCornerShape(22.dp))
                .border(1.dp, Accent, RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
internal fun VaultDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    AlertDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton, dismissButton = dismissButton,
        title = title, text = text, icon = icon, shape = RoundedCornerShape(28.dp), containerColor = Card,
        modifier = Modifier.snowTrim().border(1.dp, Line, RoundedCornerShape(28.dp)), tonalElevation = 6.dp)
}

// Draw above opaque surfaces, within the top padding of the card or dialog.
internal fun Modifier.snowTrim() = drawWithContent {
    drawContent()
    val unit = 1.dp.toPx()
    val start = 26f * unit
    val span = size.width - 2 * start
    if (span <= 0f) return@drawWithContent
    val snow = androidx.compose.ui.graphics.Path().apply {
        moveTo(start, 0f)
        lineTo(start + span, 0f)
        lineTo(start + span, 5f * unit)
        for (i in 5 downTo 0) {
            val x = start + span * i / 6f
            val depth = if (i % 2 == 0) 13f else 9f
            cubicTo(x + span * 0.12f, depth * unit, x + span * 0.05f, 3f * unit, x, 5f * unit)
        }
        close()
    }
    drawPath(snow, Color(0xFFB4D9ED))
    translate(top = -1.5f * unit) {
        drawPath(snow, Color.White)
    }
    for (i in 0..2) {
        val x = size.width - (35f + i * 12f) * unit
        val y = (if (i == 1) 15f else 11f) * unit
        drawLine(Color(0xFFCA9F51), Offset(x, 4f * unit), Offset(x, y), unit)
        val tint = when (i) {
            0 -> Color(0xFF168066)
            1 -> Color(0xFFCC3346)
            else -> Color(0xFFE5AD39)
        }
        drawCircle(tint, 4f * unit, Offset(x, y))
        drawCircle(Color.White.copy(alpha = 0.8f), unit, Offset(x - unit, y - unit))
    }
}

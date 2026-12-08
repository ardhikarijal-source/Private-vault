package com.example.privatevault.ui

import android.graphics.*
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.exifinterface.media.ExifInterface
import com.example.privatevault.data.*
import kotlinx.coroutines.*
import java.io.File

private fun isAnimatedWebP(file: File): Boolean = java.io.RandomAccessFile(file, "r").use { input ->
    require(input.readInt() == 0x52494646) { "Header WebP rusak." }
    input.skipBytes(4)
    require(input.readInt() == 0x57454250) { "Format WebP tidak valid." }
    when (input.readInt()) {
        0x56503858 -> {
            require(Integer.reverseBytes(input.readInt()) == 10) { "Header WebP rusak." }
            input.readUnsignedByte() and 2 != 0
        }
        0x56503820, 0x5650384c -> false
        else -> error("Format WebP tidak dikenali.")
    }
}

private fun readPhoto(file: File): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 12000000L) {
        "Editor mendukung foto hingga 12 megapiksel."
    }
    if (bounds.outMimeType == "image/png") {
        java.io.DataInputStream(file.inputStream().buffered()).use { data ->
            data.readLong()
            while (true) {
                val length = data.readInt()
                val type = data.readInt()
                require(type != 0x6163544C) { "PNG animasi tidak dapat diedit." }
                if (type == 0x49444154 || type == 0x49454E44) break
                require(length >= 0 && length.toLong() + 4 <= Int.MAX_VALUE && data.skipBytes(length + 4) == length + 4)
            }
        }
    }
    val exif = ExifInterface(file)
    val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
    if (!exif.isFlipped && exif.rotationDegrees == 0) return bitmap
    val matrix = Matrix().apply {
        if (exif.isFlipped) setScale(-1f, 1f)
        postRotate(exif.rotationDegrees.toFloat())
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also { if (it !== bitmap) bitmap.recycle() }
}

private class EditSurface(ctx: android.content.Context, val photo: Bitmap) : View(ctx) {
    var crop = 1f
    var saturation = 1f
    var label = ""
    var anchorX = 0.5f
    var anchorY = 0.5f
    var strokeScale = 1f
    private var lastX = 0f
    private var lastY = 0f
    val undone = mutableListOf<Path>()
    private val widths = mutableMapOf<Path, Float>()
    var ink = false
    val paths = mutableListOf<Path>()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(235, 64, 84); style = Paint.Style.STROKE
        strokeWidth = maxOf(photo.width, photo.height) / 160f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private fun filter() = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(saturation) })
    private fun drawLabel(canvas: Canvas, value: String, area: Rect) {
        if (value.isBlank()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = area.width() / 14f
            textAlign = Paint.Align.CENTER
            setShadowLayer(textSize / 15, 1f, 1f, Color.BLACK)
        }
        canvas.drawText(value, area.exactCenterX(), area.top + area.height() * .85f, paint)
    }
    private fun region(): Rect {
        val w = (photo.width * crop).toInt().coerceAtLeast(1)
        val h = (photo.height * crop).toInt().coerceAtLeast(1)
        val x = ((photo.width - w) * anchorX).toInt()
        val y = ((photo.height - h) * anchorY).toInt()
        return Rect(x, y, x + w, y + h)
    }
    private fun transform(): Matrix = Matrix().apply { setRectToRect(RectF(region()), RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER) }
    private fun render(c: Canvas) {
        c.clipRect(region())
        photoPaint.colorFilter = filter()
        c.drawBitmap(photo, null, Rect(0, 0, photo.width, photo.height), photoPaint)
        paths.forEach { path ->
            brush.strokeWidth = widths.getValue(path)
            c.drawPath(path, brush)
        }
        drawLabel(c, label, region())
    }
    override fun onDraw(canvas: Canvas) { canvas.save(); canvas.concat(transform()); render(canvas); canvas.restore() }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!ink) {
            if (crop >= 1f) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> parent.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_MOVE -> {
                    val area = region()
                    val scale = minOf(width.toFloat() / area.width(), height.toFloat() / area.height())
                    anchorX = (anchorX - (event.x - lastX) / (scale * (photo.width - area.width()).coerceAtLeast(1))).coerceIn(0f, 1f)
                    anchorY = (anchorY - (event.y - lastY) / (scale * (photo.height - area.height()).coerceAtLeast(1))).coerceIn(0f, 1f)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
            }
            lastX = event.x
            lastY = event.y
            return true
        }
        val pt = floatArrayOf(event.x, event.y)
        val inverse = Matrix()
        if (!transform().invert(inverse)) return false
        inverse.mapPoints(pt)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!region().contains(pt[0].toInt(), pt[1].toInt())) return false
                parent.requestDisallowInterceptTouchEvent(true)
                undone.forEach { widths.remove(it) }
                undone.clear()
                paths.add(Path().apply { moveTo(pt[0], pt[1]); lineTo(pt[0]+0.01f, pt[1]) })
                widths[paths.last()] = maxOf(photo.width, photo.height) / 160f * strokeScale
            }
            MotionEvent.ACTION_MOVE -> paths.lastOrNull()?.lineTo(pt[0], pt[1])
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
        }
        invalidate()
        return true
    }
    fun capture(): () -> Bitmap {
        val r = region()
        val lines = paths.map { Path(it) to widths.getValue(it) }
        val caption = label
        val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter() }
        val linePaint = Paint(brush)
        return {
            Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                canvas.translate(-r.left.toFloat(), -r.top.toFloat())
                canvas.drawBitmap(photo, null, Rect(0, 0, photo.width, photo.height), imagePaint)
                lines.forEach { (path, thickness) ->
                    linePaint.strokeWidth = thickness
                    canvas.drawPath(path, linePaint)
                }
                drawLabel(canvas, caption, r)
            }
        }
    }
}

@Composable
internal fun PhotoEditor(repo: VaultRepository, item: VaultFile, close: () -> Unit, saved: () -> Unit) {
    val ctx = LocalContext.current
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var frameOnly by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var crop by remember { mutableFloatStateOf(1f) }
    var tool by remember { mutableStateOf("Potong") }
    var saturation by remember { mutableFloatStateOf(1f) }
    var thickness by remember { mutableFloatStateOf(1f) }
    var caption by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(item) {
        try { val (bitmap, animated) = withContext(Dispatchers.IO) {
                val f = repo.open(item)
                try {
                    val animated = item.file.extension.equals("webp", true) && isAnimatedWebP(f)
                    readPhoto(f) to animated
                } finally { f.delete() }
            }
            frameOnly = animated
            photo = bitmap }
        catch (e: Exception) { error = e.message ?: "Foto tidak dapat dibuka." }
    }
    val surface = remember(photo) { photo?.let { EditSurface(ctx, it) } }
    androidx.activity.compose.BackHandler { if (!busy) close() }
    fun save(replace: Boolean) {
        val editor = surface ?: return
        if (busy || (replace && frameOnly)) return
        val render = editor.capture()
        busy = true; confirm = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val result = render()
                    try { repo.savePhotoEdit(item, result, replace) } finally { result.recycle() }
                }
                saved()
            } catch (e: Exception) { error = e.message ?: "Gagal menyimpan foto." }
            finally { busy = false }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row { TextButton(onClick = close, enabled = !busy) { Text("Kembali") }; Text("Edit foto", Modifier.padding(12.dp)) }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                surface?.let { editor -> AndroidView(factory = { editor }, modifier = Modifier.fillMaxSize(), update = {
                    it.crop = crop; it.saturation = saturation; it.ink = tool == "Kuas" && !busy; it.label = caption; it.strokeScale = thickness; it.invalidate()
                }) }
                if (surface == null && error.isEmpty()) CircularProgressIndicator()
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            if (surface != null) {
                if (frameOnly) Text("WebP animasi · Edit frame pertama sebagai salinan.")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Potong", "Kuas", "Teks", "Filter").forEach { name ->
                        FilterChip(tool == name, { tool = name }, { Text(name) }, enabled = !busy)
                    }
                }
                when (tool) {
                    "Potong" -> {
                        Text("Potong · ${(crop * 100).toInt()}% · Geser foto untuk membingkai")
                        Slider(crop, { crop = it }, enabled = !busy, valueRange = 0.25f..1f)
                    }
                    "Kuas" -> {
                        Text("Ketebalan kuas")
                        Slider(thickness, { thickness = it }, enabled = !busy, valueRange = 0.3f..4f)
                        Row {
                            TextButton({
                                surface.paths.removeLastOrNull()?.let { surface.undone.add(it) }
                                surface.invalidate()
                            }, enabled = !busy) { Text("Urungkan") }
                            TextButton({
                                surface.undone.removeLastOrNull()?.let { surface.paths.add(it) }
                                surface.invalidate()
                            }, enabled = !busy) { Text("Ulangi") }
                        }
                    }
                    "Teks" -> OutlinedTextField(caption, { caption = it }, singleLine = true,
                        label = { Text("Teks pada foto") }, enabled = !busy)
                    "Filter" -> {
                        Text("Saturasi · ${(saturation * 100).toInt()}%")
                        Slider(saturation, { saturation = it }, enabled = !busy, valueRange = 0f..2f)
                    }
                }
                Row {
                    OutlinedButton({ save(false) }, enabled = !busy) { Text("Simpan salinan") }
                    Spacer(Modifier.width(8.dp))
                    Button({ confirm = true }, enabled = !busy && !frameOnly) { Text("Simpan") }
                }
            }
        }
    }
    if (confirm) VaultDialog({ confirm = false }, title = { Text("Simpan perubahan?") },
        text = { Text("Apakah Anda ingin menyimpan perubahan ke gambar asli?") },
        confirmButton = { ConfirmButton("Iya") { save(true) } }, dismissButton = { CancelButton("Tidak") { confirm = false } })
}

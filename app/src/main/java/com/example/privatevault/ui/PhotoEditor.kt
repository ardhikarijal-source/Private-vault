package com.example.privatevault.ui

import android.graphics.*
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.layout.*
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
    var mono = false
    var ink = false
    val paths = mutableListOf<Path>()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(235, 64, 84); style = Paint.Style.STROKE
        strokeWidth = maxOf(photo.width, photo.height) / 160f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val gray = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private fun region(): Rect {
        val w = (photo.width * crop).toInt().coerceAtLeast(1)
        val h = (photo.height * crop).toInt().coerceAtLeast(1)
        val x = (photo.width - w) / 2
        val y = (photo.height - h) / 2
        return Rect(x, y, x + w, y + h)
    }
    private fun transform(): Matrix = Matrix().apply { setRectToRect(RectF(region()), RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER) }
    private fun render(c: Canvas) {
        c.clipRect(region())
        photoPaint.colorFilter = if (mono) gray else null
        c.drawBitmap(photo, null, Rect(0, 0, photo.width, photo.height), photoPaint)
        paths.forEach { c.drawPath(it, brush) }
    }
    override fun onDraw(canvas: Canvas) { canvas.save(); canvas.concat(transform()); render(canvas); canvas.restore() }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!ink) return false
        val pt = floatArrayOf(event.x, event.y)
        val inverse = Matrix()
        if (!transform().invert(inverse)) return false
        inverse.mapPoints(pt)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!region().contains(pt[0].toInt(), pt[1].toInt())) return false
                parent.requestDisallowInterceptTouchEvent(true)
                paths.add(Path().apply { moveTo(pt[0], pt[1]); lineTo(pt[0]+0.01f, pt[1]) })
            }
            MotionEvent.ACTION_MOVE -> paths.lastOrNull()?.lineTo(pt[0], pt[1])
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
        }
        invalidate()
        return true
    }
    fun capture(): () -> Bitmap {
        val r = region()
        val lines = paths.map { Path(it) }
        val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = if (mono) gray else null }
        val linePaint = Paint(brush)
        return {
            Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                canvas.translate(-r.left.toFloat(), -r.top.toFloat())
                canvas.drawBitmap(photo, null, Rect(0, 0, photo.width, photo.height), imagePaint)
                lines.forEach { path -> canvas.drawPath(path, linePaint) }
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
    var confirm by remember { mutableStateOf(false) }
    var crop by remember { mutableFloatStateOf(1f) }
    var mono by remember { mutableStateOf(false) }
    var ink by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(item) {
        try { photo = withContext(Dispatchers.IO) { val f = repo.open(item); try { readPhoto(f) } finally { f.delete() } } }
        catch (e: Exception) { error = e.message ?: "Foto tidak dapat dibuka." }
    }
    val surface = remember(photo) { photo?.let { EditSurface(ctx, it) } }
    androidx.activity.compose.BackHandler { if (!busy) close() }
    fun save(replace: Boolean) {
        val editor = surface ?: return
        if (busy) return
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
                    it.crop = crop; it.mono = mono; it.ink = ink && !busy; it.invalidate()
                }) }
                if (surface == null && error.isEmpty()) CircularProgressIndicator()
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            if (surface != null) {
                Text("Potong dari tengah · ${(crop * 100).toInt()}%")
                Slider(value = crop, onValueChange = { crop = it }, enabled = !busy, valueRange = 0.25f..1f)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(ink, { ink = !ink }, { Text("Coret") }, enabled = !busy)
                    FilterChip(mono, { mono = !mono }, { Text("Monokrom") }, enabled = !busy)
                    TextButton({ if (surface.paths.isNotEmpty()) surface.paths.removeAt(surface.paths.lastIndex); surface.invalidate() }, enabled = !busy) { Text("Urungkan") }
                }
                Row {
                    OutlinedButton({ save(false) }, enabled = !busy) { Text("Simpan salinan") }
                    Spacer(Modifier.width(8.dp))
                    Button({ confirm = true }, enabled = !busy) { Text("Simpan") }
                }
            }
        }
    }
    if (confirm) VaultDialog({ confirm = false }, title = { Text("Simpan perubahan?") },
        text = { Text("Apakah Anda ingin menyimpan perubahan ke gambar asli?") },
        confirmButton = { ConfirmButton("Iya") { save(true) } }, dismissButton = { CancelButton("Tidak") { confirm = false } })
}

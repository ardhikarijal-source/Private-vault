@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.privatevault.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.example.privatevault.R
import androidx.compose.ui.res.painterResource
import com.example.privatevault.data.*
import java.io.File
import java.security.KeyStore
import java.util.Date
import java.util.zip.ZipFile
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/* ---------- LOCK ---------- */
@Composable
fun LockScreen(pm: PinManager, onUnlocked: () -> Unit) {
    val ctx = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var shakeTick by remember { mutableIntStateOf(0) }
    val shake = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(shakeTick) {
        if (shakeTick > 0) {
            repeat(3) {
                shake.animateTo(16f, androidx.compose.animation.core.tween(40))
                shake.animateTo(-16f, androidx.compose.animation.core.tween(40))
            }
            shake.animateTo(0f, androidx.compose.animation.core.tween(40))
        }
    }
    val scope = rememberCoroutineScope()
    val setup = !pm.hasPin
    val canBio = remember { androidx.biometric.BiometricManager.from(ctx).canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS }
    val showBio = !setup && pm.biometric && canBio
    val title = when { !setup -> "Masukkan PIN"; first == null -> "Buat PIN baru (4 digit)"; else -> "Ulangi PIN" }
    val hint = when {
        !setup -> "Buka brankas pribadi Anda dengan aman"
        first == null -> "Pilih PIN 4 digit untuk melindungi file"
        else -> "Masukkan kembali PIN yang baru dibuat"
    }

    fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey("privatevault_bio_key", null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            "privatevault_bio_key",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
            .setUserAuthenticationRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun createCipher(): Cipher {
        val cipher = Cipher.getInstance(
            "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_CBC}/${KeyProperties.ENCRYPTION_PADDING_PKCS7}"
        )
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        return cipher
    }

    fun bio() {
        val a = ctx as? FragmentActivity ?: return
        val cipher = try { createCipher() } catch (_: Exception) { return }
        val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                val authCipher = r.cryptoObject?.cipher ?: return
                try {
                    authCipher.doFinal("unlock".toByteArray())
                    onUnlocked()
                } catch (_: Exception) {
                    // Do not unlock when cryptographic proof fails.
                }
            }
        })
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka Dhika App")
            .setNegativeButtonText("Gunakan PIN")
            .build()
        p.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }
    LaunchedEffect(Unit) { if (!setup && pm.biometric && canBio) bio() }

    fun press(k: String) {
        if (checking) return
        error = ""
        if (k == "⌫") pin = pin.dropLast(1) else if (pin.length < 4) pin += k
        if (pin.length == 4) {
            val entered = pin
            when {
                !setup -> {
                    checking = true
                    scope.launch {
                        val (valid, wait) = withContext(Dispatchers.IO) { val ok = pm.verify(entered); ok to pm.lockRemainingMs() }
                        checking = false
                        if (valid) onUnlocked() else {
                            vibrateError(ctx); shakeTick++
                            error = if (wait > 0) "Terlalu banyak percobaan. Coba lagi dalam ${(wait + 999) / 1000} detik" else "PIN salah, coba lagi"
                            pin = ""
                        }
                    }
                }
                first == null -> { first = entered; pin = "" }
                first == entered -> {
                    checking = true
                    scope.launch {
                        withContext(Dispatchers.IO) { pm.set(entered) }
                        checking = false
                        onUnlocked()
                    }
                }
                else -> { vibrateError(ctx); shakeTick++; error = "PIN tidak sama"; first = null; pin = "" }
            }
        }
    }
    val ink = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.fillMaxSize().skyBackdrop().safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (nightMode) PeekingSanta() else Spacer(Modifier.height(54.dp))
        Column(Modifier.widthIn(max = 380.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(36.dp))
            .background(Card).padding(horizontal = 12.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.vault_mark), "Dhika Vault", Modifier.size(54.dp))
                    Spacer(Modifier.height(14.dp))
                    androidx.compose.animation.AnimatedContent(
                        targetState = title,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(tween(180)) +
                                androidx.compose.animation.slideInVertically(tween(180)) { it / 4 }) togetherWith
                                (androidx.compose.animation.fadeOut(tween(120)) +
                                    androidx.compose.animation.slideOutVertically(tween(120)) { -it / 4 })
                        },
                        label = "pin-title"
                    ) { currentTitle ->
                        Text(currentTitle, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    }
                    Text(
                        if (checking) "Memeriksa PIN…" else hint,
                        Modifier.padding(top = 6.dp),
                        fontSize = 13.sp,
                        color = Muted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    Row(
                        Modifier.offset { androidx.compose.ui.unit.IntOffset(shake.value.toInt(), 0) },
                        horizontalArrangement = Arrangement.spacedBy(17.dp)
                    ) {
                        repeat(4) { i ->
                            val filled = i < pin.length
                            val dotScale by animateFloatAsState(
                                targetValue = if (filled) 1.22f else 1f,
                                animationSpec = spring(dampingRatio = 0.52f, stiffness = 520f),
                                label = "pin-dot-$i"
                            )
                            val ringColor by androidx.compose.animation.animateColorAsState(
                                targetValue = if (error.isNotEmpty()) Color(0xFFFF6B73) else if (filled) Color(0xFF0878AD) else Color(0xFF7186A5),
                                animationSpec = tween(180),
                                label = "pin-dot-color-$i"
                            )
                            Box(
                                Modifier.size(19.dp).graphicsLayer { scaleX = dotScale; scaleY = dotScale }
                                    .clip(CircleShape)
                                    .background(if (filled) Color(0xFF0878AD) else Color(0xFFE0EFF8))
                                    .border(1.5.dp, ringColor, CircleShape)
                            )
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = error.isNotEmpty(),
                        enter = androidx.compose.animation.fadeIn(tween(140)) + androidx.compose.animation.expandVertically(tween(160)),
                        exit = androidx.compose.animation.fadeOut(tween(100)) + androidx.compose.animation.shrinkVertically(tween(120))
                    ) {
                        Text(error, color = Color(0xFFAB244A), fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 12.dp)) {
                listOf("123", "456", "789", " 0⌫").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 14.dp)) {
                        row.forEach { ch ->
                            when (ch) {
                                ' ' -> if (showBio) PinKey(onClick = ::bio) { Icon(Icons.Default.Fingerprint, "Biometrik", Modifier.size(30.dp), tint = ink) }
                                       else Spacer(Modifier.size(62.dp))
                                '⌫' -> PinKey(onClick = { press("⌫") }) { Icon(Icons.Default.Backspace, "Hapus digit", Modifier.size(26.dp), tint = ink) }
                                else -> PinKey(onClick = { press(ch.toString()) }) { Text(ch.toString(), fontSize = 28.sp, fontWeight = FontWeight.Light, color = ink) }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Suppress("DEPRECATION")
private fun vibrateError(ctx: android.content.Context) {
    runCatching {
        val vibrator: android.os.Vibrator? = if (android.os.Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
        } else {
            ctx.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }
        vibrator?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 70, 60, 150), -1))
    }
}

/* Batasi decode/dekripsi thumbnail paralel agar scroll panjang tidak membanjiri CPU dan storage. */
private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(2)

/* ---------- THUMBNAIL (didekripsi dari thumbnail terenkripsi) ---------- */
/** Mengingat tab terakhir yang dibuka per folder, supaya tidak kembali ke "Foto" setelah menutup viewer. */
private object TabMemory {
    private val map = mutableMapOf<String, MediaType?>()
    fun get(key: String): MediaType? = if (map.containsKey(key)) map[key] else MediaType.PHOTO
    fun set(key: String, type: MediaType?) { map[key] = type }
}

/** Posisi scroll tiap folder/tab dipertahankan saat pengguna berpindah menu. */
private object GridScrollMemory {
    private val positions = mutableMapOf<String, Pair<Int, Int>>()
    fun get(key: String): Pair<Int, Int> = positions[key] ?: (0 to 0)
    fun set(key: String, index: Int, offset: Int) { positions[key] = index.coerceAtLeast(0) to offset.coerceAtLeast(0) }
}

/** Urutan kelompok ekstensi; WebP dan GIF sengaja ditempatkan paling atas. */
private fun fileTypeSortRank(file: VaultFile): Int = when (file.file.extension.lowercase()) {
    "webp" -> 0
    "gif" -> 1
    "png" -> 2
    "jpg" -> 3
    "jpeg" -> 4
    "cbz" -> 5
    else -> 6
}

/** Klik dengan efek "membal": item mengecil sedikit saat ditekan lalu kembali dengan pegas. */
private fun Modifier.bouncyClick(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, pressedScale: Float = 0.95f): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) pressedScale else 1f, spring(dampingRatio = 0.55f, stiffness = 450f))
    this.graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(interactionSource = source, indication = null, onClick = onClick, onLongClick = onLongClick)
}

@Composable
private fun PinKey(onClick: () -> Unit, content: @Composable () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        Modifier.size(62.dp).shadow(3.dp, CircleShape).clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Card, Card2)))
            .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x1AFFFFFF))), CircleShape)
            .bouncyClick(onClick = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }, pressedScale = 0.9f),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** true saat pengguna menggulir ke atas (atau di posisi awal): dipakai untuk melipat tombol Tambah. */
@Composable
private fun LazyGridState.isScrollingUp(): Boolean {
    var expanded by remember(this) { mutableStateOf(true) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.roundToPx() }
    LaunchedEffect(this, threshold) {
        var anchor = firstVisibleItemScrollOffset
        var row = firstVisibleItemIndex
        snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }.collect { (index, offset) ->
            when {
                index == 0 && offset == 0 -> expanded = true
                index != row -> expanded = index < row
                offset - anchor > threshold -> expanded = false
                anchor - offset > threshold -> expanded = true
                else -> return@collect
            }
            anchor = offset
            row = index
        }
    }
    return expanded
}

@Composable
private fun androidx.compose.foundation.lazy.LazyListState.isScrollingUp(): Boolean {
    var prevIndex by remember(this) { mutableIntStateOf(firstVisibleItemIndex) }
    var prevOffset by remember(this) { mutableIntStateOf(firstVisibleItemScrollOffset) }
    return remember(this) {
        derivedStateOf {
            val up = if (prevIndex != firstVisibleItemIndex) prevIndex > firstVisibleItemIndex else prevOffset >= firstVisibleItemScrollOffset
            prevIndex = firstVisibleItemIndex; prevOffset = firstVisibleItemScrollOffset
            up
        }
    }.value
}

private fun greetingNow(): String = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

/** Pemilih jenis media (Foto / Video / Komik) berbentuk pil, lengkap dengan jumlah file. */
@Composable
private fun MediaTabs(selected: MediaType?, onSelect: (MediaType?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            .glassSurface(RoundedCornerShape(20.dp)).padding(7.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        listOf(
            Triple("Semua", null as MediaType?, Icons.Default.GridView),
            Triple("Foto", MediaType.PHOTO, Icons.Default.Image),
            Triple("Video", MediaType.VIDEO, Icons.Default.PlayCircle),
            Triple("Komik", MediaType.COMIC, Icons.Default.MenuBook)
        ).forEach { (label, type, icon) ->
            val active = selected == type
            val bg by androidx.compose.animation.animateColorAsState(if (active) Accent else Color.Transparent)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(bg)
                    .clickable { onSelect(type) }.padding(vertical = 10.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(icon, null, tint = if (active) Color.White else Muted, modifier = Modifier.size(21.dp))
                Text(label, color = if (active) Color.White else Muted, fontSize = 11.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EmptyState(type: MediaType?, hint: String) {
    val (icon, label) = when (type) {
        null -> Icons.Default.GridView to "file"
        MediaType.PHOTO -> Icons.Default.Image to "foto"
        MediaType.VIDEO -> Icons.Default.PlayCircle to "video"
        MediaType.COMIC -> Icons.Default.MenuBook to "komik"
    }
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(Card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Belum ada $label", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(hint, color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun FolderCover(repo: VaultRepository, file: VaultFile) {
    val bmp by produceState<android.graphics.Bitmap?>(null, file.file.absolutePath, repo.thumbRevision(file)) { value = withContext(thumbnailDispatcher) { repo.thumb(file) } }
    val image = remember(bmp) { bmp?.asImageBitmap() }
    if (image != null) Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(38.dp))
}

@Composable
fun Thumb(repo: VaultRepository, f: VaultFile, modifier: Modifier = Modifier, selected: Boolean? = null, onToggle: () -> Unit = {}, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    val result by produceState<Pair<Boolean, android.graphics.Bitmap?>>(false to null, f.file.absolutePath, repo.thumbRevision(f)) {
        value = true to withContext(thumbnailDispatcher) { repo.thumb(f) }
    }
    val bmp = result.second
    val image = remember(bmp) { bmp?.asImageBitmap() }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Item yang dipilih sedikit mengecil (efek pegas) supaya status pilihan terasa jelas.
    val shrink by animateFloatAsState(if (selected == true) 0.88f else 1f, spring(dampingRatio = 0.7f, stiffness = 400f))
    Box(modifier.aspectRatio(1f).graphicsLayer { scaleX = shrink; scaleY = shrink }.clip(RoundedCornerShape(14.dp)).background(Card2)
        .bouncyClick(onClick = onClick, onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLongClick() }),
        contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (result.first && bmp == null && f.type != MediaType.PHOTO) ThumbPlaceholder(f)
        if (f.type == MediaType.VIDEO) Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x77000000)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        if (f.type == MediaType.COMIC) Text("CBZ", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
        if (selected == true) Box(Modifier.fillMaxSize().background(Color(0x552F7BFF)))
        if (selected != null) Box(Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(CircleShape)
            .background(if (selected) Accent else Color(0x66000000)).border(2.dp, Color.White, CircleShape).clickable(onClick = onToggle),
            contentAlignment = Alignment.Center) { if (selected) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}
 
@Composable
private fun ThumbPlaceholder(f: VaultFile) {
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF28457F), Color(0xFF16264A)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
            Icon(if (f.type == MediaType.VIDEO) Icons.Default.Videocam else Icons.Default.MenuBook, null,
                tint = Color(0xFFB8CBFF), modifier = Modifier.size(30.dp))
            Text(f.name.substringBeforeLast('.'), color = Color(0xCCFFFFFF), fontSize = 10.sp, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** Beri tahu pengguna hasil impor (berapa file masuk, berapa dilewati). */
private fun toastImport(ctx: android.content.Context, r: VaultRepository.ImportResult) {
    val parts = mutableListOf("${r.imported} file diamankan")
    if (r.originalsDeleted > 0) parts += "${r.originalsDeleted} file asli dihapus dari perangkat"
    if (r.skipped > 0) parts += "${r.skipped} dilewati (format tidak didukung atau gagal dibaca)"
    if (r.cancelled) parts += "impor dibatalkan; file yang belum diproses tetap di perangkat"
    android.widget.Toast.makeText(ctx, parts.joinToString(", "), android.widget.Toast.LENGTH_LONG).show()
}

private data class ImportProgress(val done: Int, val total: Int, val name: String)

internal class VaultCatalog {
    internal var home: HomeData? = null
    internal val lists = mutableMapOf<String, List<VaultFile>>()
}

internal class HomeData(val media: List<VaultFile>, val folders: List<File>, val counts: Map<File, Int>, val covers: Map<File, VaultFile?>, val byType: Map<MediaType?, List<VaultFile>>)

@Composable
private fun FileInfoDialog(file: VaultFile, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    VaultDialog(onDismissRequest = onDismiss, title = { Text("Informasi File") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Nama: ${file.name}")
            Text("Jenis: ${file.file.extension.uppercase()}")
            Text("Ukuran: ${android.text.format.Formatter.formatShortFileSize(ctx, file.file.length())}")
            Text("Folder: ${file.file.parentFile?.name ?: "-"}")
            Text("Diubah: ${Date(file.file.lastModified())}")
        } },
        confirmButton = { ConfirmButton("Tutup") { onDismiss() } })
}

@Composable
private fun FolderInfoDialog(folder: File, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val files = remember(folder) { folder.listFiles()?.filter { it.isFile } ?: emptyList() }
    val total = remember(files) { files.sumOf { it.length() } }
    VaultDialog(onDismissRequest = onDismiss, title = { Text("Informasi Folder") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Nama: ${folder.name}")
            Text("Jumlah file: ${files.size}")
            Text("Ukuran total: ${android.text.format.Formatter.formatShortFileSize(ctx, total)}")
            Text("Dibuat/diubah: ${Date(folder.lastModified())}")
        } },
        confirmButton = { ConfirmButton("Tutup") { onDismiss() } })
}



/* ---------- HOME ---------- */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(repo: VaultRepository, version: Int, onFolder: (File) -> Unit, onFile: (VaultFile, List<VaultFile>) -> Unit, onFav: () -> Unit, onSettings: () -> Unit, onTrash: () -> Unit, onRootFiles: () -> Unit, onChanged: () -> Unit, showBottomNav: Boolean = true, onOpenSearch: () -> Unit = {}, requestImport: Boolean = false, onImportHandled: () -> Unit = {}, catalog: VaultCatalog, listState: androidx.compose.foundation.lazy.LazyListState) {
    // Baca daftar file di thread IO (bukan di main thread); data lama tetap tampil selama memuat ulang.
    var home by remember { mutableStateOf(catalog.home) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshId by remember { mutableIntStateOf(0) }
    val refreshContext = LocalContext.current
    val dashboardPrefs = remember { refreshContext.getSharedPreferences("appearance", 0) }
    var dashboardBackground by remember { mutableStateOf(dashboardPrefs.readCardBackground()) }
    var pendingCrop by remember { mutableStateOf<CardBackground?>(null) }
    var cardAspect by remember { mutableFloatStateOf(1.8f) }
    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        ExternalFlow.active = false
        if (uri != null) {
            pendingCrop = dashboardBackground?.takeIf { it.uri == uri.toString() } ?: CardBackground(uri.toString())
        }
    }
    pendingCrop?.let { initial ->
        CardCropDialog(initial, cardAspect, cancel = { pendingCrop = null }) { crop ->
            try {
                refreshContext.contentResolver.takePersistableUriPermission(
                    Uri.parse(crop.uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                crop.save(dashboardPrefs)
                dashboardBackground = crop
                pendingCrop = null
            } catch (_: SecurityException) {
                android.widget.Toast.makeText(refreshContext, "Akses foto gagal. Pilih foto lain.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    LaunchedEffect(catalog, refreshId) {
        try {
            val snapshot = catalog.home?.takeUnless { refreshing } ?: withContext(Dispatchers.IO) {
            val fs = repo.folders(); val everything = repo.allFiles(fs)
            val byFolder = everything.groupBy { it.file.parentFile }
            HomeData(everything, fs,
                fs.associateWith { d -> byFolder[d]?.size ?: 0 },
                fs.associateWith { d -> byFolder[d]?.firstOrNull { it.type != MediaType.COMIC } ?: byFolder[d]?.firstOrNull() },
                everything.groupBy { it.type })
            }
            catalog.home = snapshot
            home = snapshot
            if (refreshing) {
                catalog.lists.clear()
                kotlinx.coroutines.delay(350)
            }
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.widget.Toast.makeText(refreshContext, "Gagal memuat brankas. Tarik untuk mencoba lagi.", android.widget.Toast.LENGTH_LONG).show()
        } finally {
            refreshing = false
        }
    }
    val all = home?.media ?: emptyList()
    val folders = home?.folders ?: emptyList()
    var filterName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val visibleMedia = if (filterName == null) all else home?.byType?.get(MediaType.valueOf(filterName!!)).orEmpty()
    val cols = (LocalConfiguration.current.screenWidthDp / 115).coerceIn(3, 8)
    val shown = remember(visibleMedia, cols) { visibleMedia.take(cols * 4).chunked(cols) }
    var chooseDest by remember { mutableStateOf(false) }
    var newDialog by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val removeOriginals = rememberOriginalsRemover()
    val backup = rememberBackupUi(repo, onChanged)
    val exportFiles = rememberExportUi(repo, onChanged)
    var target by remember { mutableStateOf<File?>(null) }
    val selectedFiles = remember { mutableStateListOf<VaultFile>() }
    androidx.activity.compose.BackHandler(enabled = selectedFiles.isNotEmpty()) { selectedFiles.clear() }
    var actionFile by remember { mutableStateOf<VaultFile?>(null) }
    var infoFile by remember { mutableStateOf<VaultFile?>(null) }
    var deleteFile by remember { mutableStateOf<VaultFile?>(null) }
    var actionFolder by remember { mutableStateOf<File?>(null) }
    var renameFolderTarget by remember { mutableStateOf<File?>(null) }
    var infoFolder by remember { mutableStateOf<File?>(null) }
    var deleteFolder by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importHidden by remember { mutableStateOf(false) }
    var cancelImport by remember { mutableStateOf(false) }
    val importCancelSignal = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val progress = remember { kotlinx.coroutines.flow.MutableStateFlow(ImportProgress(0, 0, "")) }
    val (importDone, importTotal, importName) = progress.collectAsState().value
    val picker = rememberLauncherForActivityResult(PickDocsForMove()) { uris: List<Uri> ->
        val f = target ?: repo.folders().firstOrNull() ?: repo.rootFolder()
        if (uris.isNotEmpty()) scope.launch {
            progress.value = ImportProgress(0, uris.size, "")
            importCancelSignal.set(false); cancelImport = false; importHidden = false; importing = true
            try {
                val r = withContext(Dispatchers.IO) {
                    repo.import(f, uris, repo.moveOriginals, shouldContinue = { !importCancelSignal.get() }) { done, total, name ->
                        progress.value = ImportProgress(done, total, name)
                    }
                }
                toastImport(ctx, r)
                if (r.undeleted.isNotEmpty()) removeOriginals(r.undeleted)
                onChanged()
            } finally { importing = false; importHidden = false; cancelImport = false; importCancelSignal.set(false) }
        }
    }
    fun launchPicker(dest: File) { target = dest; ExternalFlow.active = true; picker.launch(arrayOf("*/*")) }
    fun addFiles() {
            when (folders.size) {
                0 -> { android.widget.Toast.makeText(ctx, "Buat folder dulu untuk menyimpan file", android.widget.Toast.LENGTH_SHORT).show(); newDialog = true }
                1 -> launchPicker(folders[0])
                else -> chooseDest = true
            }
    }
    LaunchedEffect(requestImport, home != null) {
        if (requestImport && home != null) {
            onImportHandled()
            addFiles()
        }
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { if (selectedFiles.isEmpty()) HomeGreeting(onTrash) else TopAppBar(title = { Text("${selectedFiles.size} dipilih") },
            navigationIcon = { IconButton(onClick = { selectedFiles.clear() }) { Icon(Icons.Default.Close, "Batal pilih") } },
            actions = {
                IconButton(onClick = { val chosen = selectedFiles.toList(); selectedFiles.clear(); exportFiles(chosen) }) { Icon(Icons.Default.FileDownload, "Keluarkan file") }
                IconButton(onClick = { selectedFiles.forEach { repo.setFav(it, true) }; selectedFiles.clear(); onChanged() }) { Icon(Icons.Default.Favorite, "Favorit") }
                IconButton(onClick = { val chosen = selectedFiles.toList(); selectedFiles.clear(); scope.launch { withContext(Dispatchers.IO) { chosen.forEach(repo::delete) }; onChanged() } }) { Icon(Icons.Default.Delete, "Pindahkan ke Sampah") }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) },
        floatingActionButton = { if (showBottomNav) ExtendedFloatingActionButton(onClick = {
            addFiles()
        }, expanded = listState.isScrollingUp(), containerColor = Accent, contentColor = Color.White,
            icon = { Icon(Icons.Default.Add, null) }, text = { Text("Tambah") }) },
        bottomBar = { if (showBottomNav) NavigationBar(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp))
                .border(1.dp, Color(0x66708D7D), RoundedCornerShape(26.dp)),
            containerColor = Color(0xFF0D1527)
        ) {
                NavigationBarItem(true, {}, { Icon(Icons.Default.Home, null) }, label = { Text("Beranda") })
                NavigationBarItem(false, onRootFiles, { Icon(Icons.Default.Folder, null) }, label = { Text("File") })
                NavigationBarItem(false, onFav, { Icon(Icons.Default.FavoriteBorder, null) }, label = { Text("Favorit") })
                NavigationBarItem(false, onSettings, { Icon(Icons.Default.Settings, null) }, label = { Text("Pengaturan") })
            }
        }) { pad ->
        val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        PullToRefreshBox(state = pull, indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = Card, color = Accent
            )
        }, isRefreshing = refreshing, onRefresh = {
            if (!refreshing) { refreshing = true; refreshId++ }
        }, modifier = Modifier.fillMaxSize().padding(pad)) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "cover", contentType = "cover") {
                VaultDashboardHeader(all.size, folders.size, home != null, onOpenSearch, onFav,
                    dashboardBackground, { cardAspect = it }) {
                    ExternalFlow.active = true
                    backgroundPicker.launch(arrayOf("image/*"))
                }
            }
            item(key = "folders-heading", contentType = "heading") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Folder saya", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (folders.isNotEmpty()) TextButton(onClick = { newDialog = true }) { Icon(Icons.Default.Add, null); Text("Buat folder") }
                }
            }
            if (home != null && folders.isEmpty()) item(key = "first-folder") {
                Box(Modifier.fillMaxWidth()) {
                    Column(Modifier.width(152.dp).glassSurface(RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp)).clickable { newDialog = true },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(104.dp).background(Accent.copy(.12f)), Alignment.Center) {
                            Icon(Icons.Default.Add, null, Modifier.size(40.dp), tint = Accent)
                        }
                        Text("Buat folder", Modifier.padding(vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (folders.isNotEmpty()) item(key = "folder-strip", contentType = "folder-strip") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(folders, key = { it.absolutePath }, contentType = { "folder" }) { f ->
                        val cover = home?.covers?.get(f)
                        Column(Modifier.width(152.dp).glassSurface(RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                            .bouncyClick(onClick = { onFolder(f) }, onLongClick = { actionFolder = f })) {
                            Box(Modifier.fillMaxWidth().height(104.dp).background(Brush.linearGradient(listOf(Color(0xFFB3DCF1), Color(0xFFE5F4FC)))), contentAlignment = Alignment.Center) {
                                if (cover != null) FolderCover(repo, cover) else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(38.dp))
                                Text("${home?.counts?.get(f) ?: 0}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
                            }
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(f.name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                
                            }
                        }
                    }
                }
            }
            item(key = "recent-heading", contentType = "heading") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Media terbaru", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
            }
            item(key = "filters", contentType = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "Semua", MediaType.PHOTO to "Foto", MediaType.VIDEO to "Video", MediaType.COMIC to "Komik").forEach { (type, label) ->
                        FilterChip(selected = filterName == type?.name, onClick = { filterName = type?.name },
                            label = { Text(label) }, shape = CircleShape)
                    }
                }
            }
            if (home != null && all.isNotEmpty() && shown.isEmpty()) item { Text("Belum ada file dalam kategori ini.", color = Muted) }
            if (home != null && all.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.vault_mark), null, Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Brankas masih kosong.\nTekan + untuk menambah foto, video, atau komik.",
                        color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(onClick = backup.startRestore, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Restore, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Pulihkan dari backup")
                    }
                }
            }
            items(shown, key = { it.first().file.absolutePath }, contentType = { "media-row" }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { file -> Thumb(repo, file, Modifier.weight(1f), selected = if (selectedFiles.isNotEmpty()) selectedFiles.contains(file) else null, onToggle = { if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file) }, onLongClick = { if (file !in selectedFiles) selectedFiles.add(file) }) { if (selectedFiles.isNotEmpty()) { if (selectedFiles.contains(file)) selectedFiles.remove(file) else selectedFiles.add(file) } else onFile(file, visibleMedia) } }; repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } }
            }
            item { Spacer(Modifier.height(dockClearance)) }
        }
        }
    }
    if (importing && !importHidden) VaultDialog(onDismissRequest = { importHidden = true }, icon = { VaultMark(importDone) }, title = { Text("Mengimpor file") },
        text = { Column { LinearProgressIndicator(progress = { if (importTotal == 0) 0f else importDone.toFloat() / importTotal }, Modifier.fillMaxWidth()); Text("$importDone dari $importTotal file\n$importName", color = Muted) } },
        confirmButton = { ConfirmButton("Sembunyikan") { importHidden = true } },
        dismissButton = { CancelButton(if (cancelImport) "Membatalkan…" else "Batal", enabled = !cancelImport) { importCancelSignal.set(true); cancelImport = true } })
    if (importing && importHidden) ProgressChip(
        "Impor berjalan · $importDone dari $importTotal · Tampilkan",
        if (importTotal == 0) null else importDone.toFloat() / importTotal
    ) { importHidden = false }
    if (chooseDest) VaultDialog(onDismissRequest = { chooseDest = false }, title = { Text("Simpan ke folder") }, confirmButton = {},
        dismissButton = { CancelButton("Batal") { chooseDest = false } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                folders.forEach { d ->
                    val cover = home?.covers?.get(d)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                            .bouncyClick(onClick = { chooseDest = false; launchPicker(d) })
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(58.dp).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
                            if (cover != null) FolderCover(repo, cover)
                            else Icon(Icons.Default.Folder, null, tint = Accent, modifier = Modifier.size(30.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${home?.counts?.get(d) ?: 0} file", color = Muted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                    }
                }
                OutlinedButton(onClick = { chooseDest = false; newDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text("Buat folder baru")
                }
            }
        })
    if (newDialog) NameDialog("Folder Baru", "") { n -> newDialog = false; if (n != null) { if (repo.createFolder(n)) onChanged() else android.widget.Toast.makeText(ctx, "Nama folder tidak valid atau sudah ada", android.widget.Toast.LENGTH_SHORT).show() } }
    actionFile?.let { file ->
        VaultDialog(
            onDismissRequest = { actionFile = null },
            icon = { Icon(Icons.Default.Description, null, tint = Accent) },
            title = { Text(file.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(file.file.extension.uppercase(), color = Muted, style = MaterialTheme.typography.labelMedium)
                    ActionRow(Icons.Default.CheckCircle, "Pilih beberapa") { actionFile = null; selectedFiles.add(file) }
                    ActionRow(Icons.Default.Info, "Informasi") { actionFile = null; infoFile = file }
                    ActionRow(Icons.Default.Delete, "Pindahkan ke Sampah", destructive = true) { actionFile = null; deleteFile = file }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton("Tutup") { actionFile = null } }
        )
    }
    infoFile?.let { FileInfoDialog(it) { infoFile = null } }
    deleteFile?.let { file -> VaultDialog(onDismissRequest = { deleteFile = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text("Hapus file?") }, text = { Text("File akan dipindahkan ke Sampah selama 30 hari.") }, confirmButton = { ConfirmButton("Ya, hapus", destructive = true) { deleteFile = null; scope.launch { withContext(Dispatchers.IO) { repo.delete(file) }; onChanged() } } }, dismissButton = { CancelButton("Tidak") { deleteFile = null } }) }
    actionFolder?.let { folder ->
        VaultDialog(
            onDismissRequest = { actionFolder = null },
            icon = { Icon(Icons.Default.Folder, null, tint = Accent) },
            title = { Text(folder.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("${home?.counts?.get(folder) ?: 0} file", color = Muted)
                    ActionRow(Icons.Default.FolderOpen, "Buka folder") { actionFolder = null; onFolder(folder) }
                    ActionRow(Icons.Default.Edit, "Ganti Nama") { actionFolder = null; renameFolderTarget = folder }
                    ActionRow(Icons.Default.Info, "Informasi") { actionFolder = null; infoFolder = folder }
                    ActionRow(Icons.Default.Delete, "Hapus Folder", destructive = true) { actionFolder = null; deleteFolder = folder }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton("Tutup") { actionFolder = null } }
        )
    }
    renameFolderTarget?.let { folder -> NameDialog("Ganti Nama Folder", folder.name) { name ->
        renameFolderTarget = null
        if (name != null) {
            if (repo.renameFolder(folder, name)) onChanged()
            else android.widget.Toast.makeText(ctx, "Nama folder tidak valid atau sudah digunakan", android.widget.Toast.LENGTH_SHORT).show()
        }
    } }
    infoFolder?.let { FolderInfoDialog(it) { infoFolder = null } }
    deleteFolder?.let { folder -> VaultDialog(onDismissRequest = { deleteFolder = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text("Hapus folder?") }, text = { Text("Isi folder akan dipindahkan ke Sampah selama 30 hari.") }, confirmButton = { ConfirmButton("Ya, hapus", destructive = true) { deleteFolder = null; scope.launch { withContext(Dispatchers.IO) { repo.deleteFolder(folder) }; onChanged() } } }, dismissButton = { CancelButton("Tidak") { deleteFolder = null } }) }
}
private val Color0d get() = if (nightMode) Card else androidx.compose.ui.graphics.Color(0xFFF1F9FF)

private fun Modifier.glassSurface(shape: RoundedCornerShape = RoundedCornerShape(20.dp)): Modifier =
    this.clip(shape)
        .background(Brush.linearGradient(listOf(Card, Card2, Bg)))
        .border(1.dp, Brush.linearGradient(listOf(Color(0x99B9D2FF), Color(0x224F83D8), Color(0x667A91B8))), shape)

@Composable
fun NameDialog(title: String, init: String, done: (String?) -> Unit) {
    var t by remember { mutableStateOf(init) }
    VaultDialog(onDismissRequest = { done(null) }, title = { Text(title) },
        text = { OutlinedTextField(t, { t = it }, singleLine = true, placeholder = { Text("Nama folder") }) },
        confirmButton = { ConfirmButton("Simpan") { done(t.ifBlank { null }) } },
        dismissButton = { CancelButton("Batal") { done(null) } })
}

/* ---------- FOLDER / FAVORIT ---------- */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderScreen(repo: VaultRepository, folder: File?, version: Int, onBack: () -> Unit, onFile: (VaultFile, List<VaultFile>, Int, Int) -> Unit, onChanged: () -> Unit, initialScrollIndex: Int = 0, initialScrollOffset: Int = 0, rootFiles: Boolean = false, onHome: () -> Unit = onBack, onRootFiles: () -> Unit = onBack, onFav: () -> Unit = onBack, onSettings: () -> Unit = onBack, clipboard: List<VaultFile> = emptyList(), onClipboardChange: (List<VaultFile>) -> Unit = {}, showBottomNav: Boolean = true, catalog: VaultCatalog, requestImport: Boolean = false, onImportHandled: () -> Unit = {}) {
    val tabKey = if (rootFiles) "root" else folder?.absolutePath ?: "fav"
    var tab by remember { mutableStateOf(TabMemory.get(tabKey)) }
    val sel = remember { mutableStateListOf<VaultFile>() }
    androidx.activity.compose.BackHandler(enabled = sel.isNotEmpty()) { sel.clear() }
    var menu by remember { mutableStateOf(false) }; var rename by remember { mutableStateOf(false) }; var moveDlg by remember { mutableStateOf(false) }
    var sortSheet by remember { mutableStateOf(false) }
    var folderSearchOpen by remember(tabKey) { mutableStateOf(false) }
    var folderSearch by remember(tabKey) { mutableStateOf("") }
    var selMenu by remember { mutableStateOf(false) }
    var sortSpec by remember(tabKey) { mutableStateOf(SortSpec.decode(repo.sortSpecFor(tabKey))) }
    // Menu "Gambar" kini menampilkan semua jenis media (foto, video, komik) lewat tab, bukan hanya foto.
    val loaded by produceState<List<VaultFile>?>(catalog.lists[tabKey], catalog, tabKey) {
        value = catalog.lists[tabKey] ?: withContext(Dispatchers.IO) {
            if (rootFiles) repo.rootFiles() else if (folder == null) repo.favorites() else repo.files(folder)
        }.also { if (rootFiles || folder == null) catalog.lists[tabKey] = it }
    }
    val source = loaded.orEmpty()
    val tabCounts = remember(source) { source.groupingBy { it.type }.eachCount() + (null to source.size) }
    val sorted by produceState<List<VaultFile>?>(null, source, tab, sortSpec, folderSearch) {
        val type = tab
        val query = folderSearch
        val order = sortSpec
        val files = source
        value = withContext(Dispatchers.IO) {
            sortFiles(files.filter { (type == null || it.type == type) &&
                (query.isBlank() || it.name.contains(query, ignoreCase = true)) }, order, ::fileTypeSortRank)
        }
    }
    val items = sorted.orEmpty()
    // Bila tab aktif kosong tetapi tab lain berisi, pindah otomatis supaya file yang baru diunggah langsung terlihat.
    LaunchedEffect(source) {
        if ((tabCounts[tab] ?: 0) == 0) {
            listOf(MediaType.PHOTO, MediaType.VIDEO, MediaType.COMIC).firstOrNull { (tabCounts[it] ?: 0) > 0 }?.let { tab = it; TabMemory.set(tabKey, it) }
        }
    }
    val savedGridPosition = GridScrollMemory.get(tabKey)
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = if (savedGridPosition.first > 0 || savedGridPosition.second > 0) savedGridPosition.first else initialScrollIndex,
        initialFirstVisibleItemScrollOffset = if (savedGridPosition.first > 0 || savedGridPosition.second > 0) savedGridPosition.second else initialScrollOffset
    )
    LaunchedEffect(gridState, tabKey) {
        androidx.compose.runtime.snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> GridScrollMemory.set(tabKey, index, offset) }
    }
    val ctx = LocalContext.current
    val removeOriginals = rememberOriginalsRemover()
    val exportFiles = rememberExportUi(repo, onChanged)
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var importHidden by remember { mutableStateOf(false) }
    var cancelImport by remember { mutableStateOf(false) }
    val importCancelSignal = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val progress = remember { kotlinx.coroutines.flow.MutableStateFlow(ImportProgress(0, 0, "")) }
    val (importDone, importTotal, importName) = progress.collectAsState().value
    var confirmDelete by remember { mutableStateOf(false) }
    var actionFile by remember { mutableStateOf<VaultFile?>(null) }
    var coverTarget by remember { mutableStateOf<VaultFile?>(null) }
    var infoFile by remember { mutableStateOf<VaultFile?>(null) }
    var deleteFile by remember { mutableStateOf<VaultFile?>(null) }
    var actionFolder by remember { mutableStateOf(false) }
    var infoFolder by remember { mutableStateOf(false) }
    var deleteFolder by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickDocsForMove()) { uris ->
        val destination = folder ?: if (rootFiles) repo.rootFolder() else null
        if (uris.isNotEmpty()) destination?.let { f -> scope.launch {
            progress.value = ImportProgress(0, uris.size, "")
            importCancelSignal.set(false); cancelImport = false; importHidden = false; importing = true
            try {
                val r = withContext(Dispatchers.IO) {
                    repo.import(f, uris, repo.moveOriginals, shouldContinue = { !importCancelSignal.get() }) { done, total, name ->
                        progress.value = ImportProgress(done, total, name)
                    }
                }
                toastImport(ctx, r)
                if (r.undeleted.isNotEmpty()) removeOriginals(r.undeleted)
                onChanged()
            } finally { importing = false; importHidden = false; cancelImport = false; importCancelSignal.set(false) }
        } }
    }
    LaunchedEffect(requestImport) {
        if (rootFiles && requestImport) {
            onImportHandled()
            if (!importing) {
                ExternalFlow.active = true
                picker.launch(arrayOf("*/*"))
            }
        }
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = { TopAppBar(title = { Text(if (sel.isNotEmpty()) "${sel.size} dipilih" else if (rootFiles) "Di Luar Folder" else folder?.name ?: "Favorit") },
            navigationIcon = { if (sel.isNotEmpty()) IconButton({ sel.clear() }) { Icon(Icons.Default.Close, "Batal pilih") } else if (!rootFiles && folder != null) IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Kembali") } },
            actions = {
                if (sel.isEmpty()) {
                    IconButton(onClick = { folderSearchOpen = !folderSearchOpen; if (!folderSearchOpen) folderSearch = "" }) { Icon(Icons.Default.Search, "Cari file di sini") }
                    if (folder != null) Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Tindakan folder") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Ubah Nama") }, onClick = { menu = false; rename = true })
                            DropdownMenuItem(text = { Text("Informasi Folder") }, onClick = { menu = false; infoFolder = true })
                            DropdownMenuItem(text = { Text("Hapus Folder") }, onClick = { menu = false; deleteFolder = true })
                        }
                    }
                } else {
                    val inFav = folder == null && !rootFiles
                    IconButton(onClick = { sel.clear(); sel.addAll(items) }) { Icon(Icons.Default.SelectAll, "Pilih semua") }
                    IconButton(onClick = { sel.forEach { repo.setFav(it, !inFav) }; sel.clear(); onChanged() }) {
                        Icon(if (inFav) Icons.Default.FavoriteBorder else Icons.Default.Favorite, if (inFav) "Hapus dari favorit" else "Favorit")
                    }
                    Box {
                        IconButton(onClick = { selMenu = true }) { Icon(Icons.Default.MoreVert, "Tindakan lain") }
                        DropdownMenu(selMenu, { selMenu = false }) {
                            DropdownMenuItem(text = { Text("Pindahkan ke folder") }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
                                onClick = { selMenu = false; moveDlg = true })
                            if (folder != null) DropdownMenuItem(text = { Text("Salin") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                                onClick = { selMenu = false; onClipboardChange(sel.toList()); sel.clear() })
                            DropdownMenuItem(text = { Text("Keluarkan file") }, leadingIcon = { Icon(Icons.Default.FileDownload, null) },
                                onClick = { selMenu = false; val chosen = sel.toList(); sel.clear(); exportFiles(chosen) })
                            DropdownMenuItem(text = { Text("Pindahkan ke Sampah", color = Color(0xFFFF6B73)) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = Color(0xFFFF6B73)) },
                                onClick = { selMenu = false; confirmDelete = true })
                        }
                    }
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) },
        floatingActionButton = { if (folder != null || (rootFiles && showBottomNav)) FloatingActionButton(
            onClick = { ExternalFlow.active = true; picker.launch(arrayOf("*/*")) },
            containerColor = Accent, contentColor = Color.White
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Add, "Tambah file")
                androidx.compose.animation.AnimatedVisibility(
                    visible = gridState.isScrollingUp() || items.size < 12,
                    enter = androidx.compose.animation.expandHorizontally(tween(230), expandFrom = Alignment.Start) +
                        androidx.compose.animation.fadeIn(tween(160)),
                    exit = androidx.compose.animation.shrinkHorizontally(tween(230), shrinkTowards = Alignment.Start) +
                        androidx.compose.animation.fadeOut(tween(120))
                ) { Text("Tambah", Modifier.padding(start = 8.dp)) }
            }
        } },
        bottomBar = {
            if (showBottomNav && (folder == null || rootFiles)) NavigationBar(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0x66708D7D), RoundedCornerShape(26.dp)),
                containerColor = Color0d
            ) {
                NavigationBarItem(false, onHome, { Icon(Icons.Default.Home, null) }, label = { Text("Beranda") })
                NavigationBarItem(rootFiles, onRootFiles, { Icon(Icons.Default.Image, null) }, label = { Text("Gambar") })
                NavigationBarItem(!rootFiles, onFav, { Icon(Icons.Default.FavoriteBorder, null) }, label = { Text("Favorit") })
                NavigationBarItem(false, onSettings, { Icon(Icons.Default.Settings, null) }, label = { Text("Pengaturan") })
            } else if (folder != null && sel.isEmpty() && clipboard.isNotEmpty()) BottomAppBar(containerColor = Color0d) {
                TextButton(onClick = {
                    val pending = clipboard.toList()
                    scope.launch {
                        withContext(Dispatchers.IO) { pending.forEach { repo.copy(it, folder) } }
                        onClipboardChange(emptyList())
                        onChanged()
                    }
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentPaste, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tempel " + clipboard.size + " file")
                }
                IconButton(onClick = { onClipboardChange(emptyList()) }) { Icon(Icons.Default.Close, "Batalkan salin") }
            }
        }) { pad ->
        Column(Modifier.padding(pad)) {
            MediaTabs(tab) { tab = it; TabMemory.set(tabKey, it); sel.clear() }
            if (folderSearchOpen) {
                OutlinedTextField(
                    value = folderSearch,
                    onValueChange = { folderSearch = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    placeholder = { Text("Cari file dalam folder…") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { IconButton(onClick = { folderSearch = ""; folderSearchOpen = false }) { Icon(Icons.Default.Close, "Tutup pencarian") } },
                    singleLine = true
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${items.size} file", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                AssistChip(
                    onClick = { sortSheet = true },
                    label = { Text(sortSpec.summary()) },
                    leadingIcon = { Icon(Icons.Default.Sort, null, Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(12.dp)
                )
            }
            if (loaded == null || sorted == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (items.isEmpty() && !importing) EmptyState(tab, if (folder == null && !rootFiles) "Tandai file dengan ikon hati supaya muncul di sini." else "Tekan Tambah untuk menyimpan file ke sini.")
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(state = gridState, columns = GridCells.Adaptive(minSize = 104.dp), contentPadding = PaddingValues(start = 10.dp, top = 4.dp, end = 10.dp, bottom = if (folder == null) dockClearance else 88.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items, key = { it.file.absolutePath }) { f ->
                        Thumb(repo, f,
                            selected = if (sel.isNotEmpty()) sel.contains(f) else null,
                            onToggle = { if (sel.contains(f)) sel.remove(f) else sel.add(f) },
                            onLongClick = { if (f !in sel) sel.add(f) }
                        ) {
                            if (sel.isNotEmpty()) {
                                if (sel.contains(f)) sel.remove(f) else sel.add(f)
                            } else onFile(f, items, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset)
                        }
                    }
                }
                FastScrollbar(gridState, items.size, Modifier.align(Alignment.CenterEnd).padding(top = 8.dp, bottom = if (folder == null) dockClearance else 92.dp))
            }
        }
    }
    if (importing && !importHidden) VaultDialog(onDismissRequest = { importHidden = true }, icon = { VaultMark(importDone) }, title = { Text("Mengimpor file") },
        text = { Column { LinearProgressIndicator(progress = { if (importTotal == 0) 0f else importDone.toFloat() / importTotal }, Modifier.fillMaxWidth()); Text("$importDone dari $importTotal file\n$importName", color = Muted) } },
        confirmButton = { ConfirmButton("Sembunyikan") { importHidden = true } },
        dismissButton = { CancelButton(if (cancelImport) "Membatalkan…" else "Batal", enabled = !cancelImport) { importCancelSignal.set(true); cancelImport = true } })
    if (importing && importHidden) ProgressChip(
        "Impor berjalan · $importDone dari $importTotal · Tampilkan",
        if (importTotal == 0) null else importDone.toFloat() / importTotal
    ) { importHidden = false }
    if (confirmDelete) VaultDialog(onDismissRequest = { confirmDelete = false }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text("Konfirmasi Hapus") }, text = { Text("${sel.size} file akan dipindahkan ke Sampah selama 30 hari.") }, confirmButton = { ConfirmButton("Ya, hapus", destructive = true) { val selected = sel.toList(); sel.clear(); confirmDelete = false; scope.launch { withContext(Dispatchers.IO) { selected.forEach(repo::delete) }; onChanged() } } }, dismissButton = { CancelButton("Tidak") { confirmDelete = false } })
    if (rename && folder != null) NameDialog("Ubah Nama", folder.name) { n -> rename = false; if (n != null) { if (repo.renameFolder(folder, n)) { onChanged(); onBack() } else android.widget.Toast.makeText(ctx, "Nama folder tidak valid atau sudah ada", android.widget.Toast.LENGTH_SHORT).show() } }
    if (moveDlg) VaultDialog({ moveDlg = false }, title = { Text("Pindahkan ke") }, confirmButton = {},
        text = { Column { repo.folders().filter { it != folder }.forEach { d -> Button({
            val selected = sel.toList()
            moveDlg = false
            scope.launch { withContext(Dispatchers.IO) { selected.forEach { repo.move(it, d) } }; sel.clear(); onChanged() }
        }, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) { Text(d.name) } } } })
    actionFile?.let { file ->
        VaultDialog(
            onDismissRequest = { actionFile = null },
            icon = { Icon(Icons.Default.Description, null, tint = Accent) },
            title = { Text(file.name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(file.file.extension.uppercase(), color = Muted, style = MaterialTheme.typography.labelMedium)
                    ActionRow(Icons.Default.CheckCircle, "Pilih beberapa") { actionFile = null; sel.add(file) }
                    ActionRow(Icons.Default.Info, "Informasi") { actionFile = null; infoFile = file }
                    ActionRow(Icons.Default.Delete, "Pindahkan ke Sampah", destructive = true) { actionFile = null; deleteFile = file }
                }
            },
            confirmButton = {},
            dismissButton = { CancelButton("Tutup") { actionFile = null } }
        )
    }
    infoFile?.let { FileInfoDialog(it) { infoFile = null } }
    deleteFile?.let { file -> VaultDialog(onDismissRequest = { deleteFile = null }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text("Hapus file?") }, text = { Text("File akan dipindahkan ke Sampah selama 30 hari.") }, confirmButton = { ConfirmButton("Ya, hapus", destructive = true) { deleteFile = null; scope.launch { withContext(Dispatchers.IO) { repo.delete(file) }; onChanged() } } }, dismissButton = { CancelButton("Tidak") { deleteFile = null } }) }

    if (infoFolder && folder != null) FolderInfoDialog(folder) { infoFolder = false }
    if (deleteFolder && folder != null) VaultDialog(onDismissRequest = { deleteFolder = false }, icon = { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) }, title = { Text("Hapus folder?") }, text = { Text("Isi folder akan dipindahkan ke Sampah selama 30 hari.") }, confirmButton = { ConfirmButton("Ya, hapus", destructive = true) { deleteFolder = false; scope.launch { withContext(Dispatchers.IO) { repo.deleteFolder(folder) }; onChanged(); onBack() } } }, dismissButton = { CancelButton("Tidak") { deleteFolder = false } })
    if (sortSheet) SortSheet(
        current = sortSpec,
        onChange = { new ->
            sortSpec = new
            repo.saveSortSpec(tabKey, new.encode())
            if (new.field == SortField.TYPE) { tab = null; TabMemory.set(tabKey, null) }
        },
        onDismiss = { sortSheet = false }
    )
}

/* ---------- PENGATURAN ---------- */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(pm: PinManager, repo: VaultRepository, onChanged: () -> Unit, onBack: () -> Unit, onCheckUpdates: () -> Unit, checkingUpdates: Boolean) {
    var bio by remember { mutableStateOf(pm.biometric) }
    var auto by remember { mutableStateOf(pm.autoLockMs) }
    var pinDlg by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmThumbs by remember { mutableStateOf(false) }
    val backup = rememberBackupUi(repo, onChanged)
    var moveOrig by remember { mutableStateOf(repo.moveOriginals) }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { TopAppBar(title = { Text("Pengaturan") }, navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, null) } }, colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = dockClearance).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Tema gelap", Modifier.weight(1f))
                Switch(nightMode, onCheckedChange = {
                    nightMode = it
                    ctx.getSharedPreferences("appearance", 0).edit().putBoolean("dark", it).apply()
                })
            }
            NearbySharePanel(repo, onChanged)
            Text("Keamanan", color = Muted, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { pinDlg = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, null, tint = Accent); Spacer(Modifier.width(12.dp)); Text("Ubah PIN", Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                .clickable { bio = !bio; pm.biometric = bio }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Fingerprint, null, tint = Accent); Spacer(Modifier.width(12.dp))
                Text("Aktifkan Biometrik", Modifier.weight(1f)); Switch(bio, { bio = it; pm.biometric = it })
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).padding(16.dp)) {
                Text("Kunci Otomatis"); Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Langsung" to 0L, "1 menit" to 60_000L, "5 menit" to 300_000L).forEach { (l, v) ->
                        FilterChip(auto == v, { auto = v; pm.autoLockMs = v }, { Text(l) }) }
                }
            }
            Text("File", color = Muted, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                .clickable { moveOrig = !moveOrig; repo.moveOriginals = moveOrig }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DriveFileMove, null, tint = Accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Pindahkan file asli")
                    Text("Hapus file asli setelah berhasil diimpor.", color = Muted, fontSize = 12.sp)
                }
                Switch(moveOrig, { moveOrig = it; repo.moveOriginals = it })
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { confirmThumbs = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Refresh, null, tint = Accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Perbarui thumbnail")
                    Text("Segarkan pratinjau video dan komik. Sampul pilihan tetap tersimpan.", color = Muted, fontSize = 12.sp)
                }
            }
            if (confirmThumbs) VaultDialog(
                onDismissRequest = { confirmThumbs = false },
                title = { Text("Perbarui thumbnail?") },
                text = { Text("Thumbnail video dan komik akan dibuat ulang saat terlihat. Proses berjalan di latar belakang.") },
                confirmButton = { ConfirmButton("Perbarui") {
                    confirmThumbs = false
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { repo.rebuildThumbnails(video = true, comic = true, onlyDark = false) }
                        android.widget.Toast.makeText(ctx, "$n thumbnail akan dibuat ulang", android.widget.Toast.LENGTH_SHORT).show()
                        onChanged()
                    }
                } },
                dismissButton = { CancelButton("Batal") { confirmThumbs = false } }
            )
            Text("Semua file & thumbnail dienkripsi AES-256 di penyimpanan privat aplikasi.", color = Muted, fontSize = 13.sp)
            Text("Cadangan", color = Muted, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { backup.startBackup() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Backup, null, tint = Accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("Buat Backup"); Text("Simpan semua isi brankas ke satu file", color = Muted, fontSize = 12.sp) }
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card).clickable { backup.startRestore() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Restore, null, tint = Accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text("Pulihkan Backup"); Text("Pulihkan isi brankas dari cadangan.", color = Muted, fontSize = 12.sp) }
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
            Text("Cadangan .dhikabak dilindungi password dan tidak menyertakan PIN. Cadangkan sebelum menghapus aplikasi.", color = Muted, fontSize = 12.sp)
            Text("Tentang", color = Muted, fontWeight = FontWeight.SemiBold)
            val versionName = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "-"
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)
                    .clickable(enabled = !checkingUpdates) { onCheckUpdates() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.SystemUpdate, null, tint = Accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Periksa Pembaruan")
                    Text("Versi terpasang $versionName", color = Muted, fontSize = 12.sp)
                }
                if (checkingUpdates) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
            SupportLinks()
        }
    }
    if (pinDlg) {
        var old by remember { mutableStateOf("") }; var new by remember { mutableStateOf("") }
        val kb = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword)
        val hide = androidx.compose.ui.text.input.PasswordVisualTransformation()
        VaultDialog({ pinDlg = false }, title = { Text("Ubah PIN") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(old, { if (it.length <= 4) old = it }, label = { Text("PIN lama") }, singleLine = true, keyboardOptions = kb, visualTransformation = hide)
                OutlinedTextField(new, { if (it.length <= 4) new = it }, label = { Text("PIN baru (4 digit)") }, singleLine = true, keyboardOptions = kb, visualTransformation = hide) } },
            confirmButton = { ConfirmButton("Simpan") {
                val ok = pm.changePin(old, new)
                android.widget.Toast.makeText(ctx, if (ok) "PIN diubah" else "PIN lama salah / PIN baru tidak valid", android.widget.Toast.LENGTH_SHORT).show()
                if (ok) pinDlg = false
            } },
            dismissButton = { CancelButton("Batal") { pinDlg = false } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(repo: VaultRepository, onBack: () -> Unit, onChanged: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<List<VaultRepository.TrashedFile>>(emptyList()) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    androidx.activity.compose.BackHandler(enabled = deleting) {}
    val selected = remember { mutableStateListOf<String>() }
    val items by produceState(emptyList<VaultRepository.TrashedFile>(), version) {
        value = withContext(Dispatchers.IO) { repo.trashedFiles() }
    }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = { TopAppBar(title = { Text("Sampah") }, navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, null) } },
        actions = {
            if (deleting) {
                CircularProgressIndicator(Modifier.size(24.dp))
            } else if (selected.isEmpty() && items.isNotEmpty()) {
                TextButton(onClick = { pending = items }) { Text("Hapus semua", color = MaterialTheme.colorScheme.error) }
            } else if (selected.isNotEmpty()) {
                TextButton(onClick = {
                    val paths = selected.toSet()
                    items.filter { it.file.absolutePath in paths }.forEach { repo.restore(it) }
                    selected.clear(); version++; onChanged()
                }) { Text("Pulihkan (${selected.size})") }
                TextButton(onClick = { pending = items.filter { it.file.absolutePath in selected } }) { Text("Hapus (${selected.size})", color = Color(0xFFFF6B73)) }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)) }) { pad ->
        if (items.isEmpty()) Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { Text("Sampah kosong", color = Muted) }
        else LazyColumn(Modifier.padding(pad)) { items(items, key = { it.file.absolutePath }) { item ->
            val bitmap by produceState<android.graphics.Bitmap?>(null, item.file.absolutePath) {
                value = withContext(Dispatchers.IO) { repo.trashThumb(item) }
            }
            val isSelected = selected.contains(item.file.absolutePath)
            Row(
                Modifier.fillMaxWidth()
                    .background(if (isSelected) Color(0x332F7BFF) else Color.Transparent)
                    .clickable(enabled = !deleting) { if (isSelected) selected.remove(item.file.absolutePath) else selected.add(item.file.absolutePath) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
                    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        ?: Icon(Icons.Default.Image, null, tint = Muted)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(item.originalName, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("Dihapus: " + java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(item.deletedAt)), color = Muted, fontSize = 12.sp)
                }
                if (isSelected) Icon(Icons.Default.CheckCircle, null, tint = Accent)
                else IconButton(enabled = !deleting, onClick = { if (repo.restore(item)) { selected.remove(item.file.absolutePath); version++; onChanged() } }) {
                    Icon(Icons.Default.Restore, "Pulihkan", tint = Accent)
                }
            }
        } }
    }
    if (pending.isNotEmpty()) VaultDialog(
        onDismissRequest = { pending = emptyList() },
        title = { Text(if (pending.size == items.size) "Kosongkan sampah?" else "Hapus file terpilih?") },
        text = { Text("${pending.size} file akan dihapus permanen dan tidak dapat dipulihkan.") },
        confirmButton = {
            ConfirmButton("Hapus permanen", destructive = true) {
                val targets = pending
                pending = emptyList()
                deleting = true
                scope.launch {
                    try {
                        val failed = withContext(Dispatchers.IO) {
                            targets.count { item -> !runCatching { repo.permanentlyDelete(item) }.getOrDefault(false) }
                        }
                        if (failed > 0) android.widget.Toast.makeText(context,
                            "$failed file gagal dihapus.", android.widget.Toast.LENGTH_LONG).show()
                    } finally {
                        selected.clear()
                        version++
                        deleting = false
                    }
                }
            }
        },
        dismissButton = { CancelButton("Batal") { pending = emptyList() } }
    )
}

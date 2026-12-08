package com.example.privatevault.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.core.content.edit
import androidx.exifinterface.media.ExifInterface
import androidx.security.crypto.EncryptedFile
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipFile
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class MediaType { PHOTO, VIDEO, COMIC }

data class VaultFile(val file: File) {
    val name: String get() = file.name
    val type: MediaType? get() = when (file.extension.lowercase()) {
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif" -> MediaType.PHOTO
        "mp4", "m4v", "mov", "webm", "mkv", "3gp" -> MediaType.VIDEO
        "cbz" -> MediaType.COMIC
        else -> null
    }
}

/**
 * Semua file & thumbnail dienkripsi (AES-256-GCM via Jetpack Security, kunci di Android Keystore)
 * dan disimpan di filesDir/vault. Untuk dilihat, file didekripsi sementara ke cacheDir lalu dihapus.
 * Catatan: nama file (bukan isinya) tetap terbaca di dalam penyimpanan privat aplikasi.
 */
class VaultRepository(private val ctx: Context) {
    private val root = File(ctx.filesDir, "vault").apply { mkdirs(); File(this, ".nomedia").createNewFile() }
    private val cache = File(ctx.cacheDir, "view").apply { mkdirs() }
    private val trashDir = File(root, ".trash").apply { mkdirs() }
    private val trashPrefs = ctx.getSharedPreferences("vault_trash", Context.MODE_PRIVATE)
    private val prefs = ctx.getSharedPreferences("vault_meta", Context.MODE_PRIVATE)
    private val master by lazy { MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build() }
    private val thumbMem = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private fun enc(f: File) = EncryptedFile.Builder(ctx, f, master, EncryptedFile.FileEncryptionScheme.AES256_GCM_HKDF_4KB).build()
    private fun encryptFrom(plain: File, dest: File): Long =
        enc(dest).openFileOutput().use { output ->
            plain.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
        }
    private fun decryptTo(src: File, dest: File) { enc(src).openFileInput().use { i -> dest.outputStream().use { i.copyTo(it) } } }
    private fun thumbFile(f: File) = File(File(f.parentFile, ".thumbs").apply { mkdirs() }, f.name + ".jpg")
    private fun noneMarker(f: File) = File(File(f.parentFile, ".thumbs").apply { mkdirs() }, f.name + ".none")
    private fun coverKey(f: File) = "cover:" + (f.parentFile?.name ?: "") + "/" + f.name
    /** Halaman CBZ yang dipilih pengguna sebagai sampul, atau null bila memakai sampul otomatis. */
    fun coverOf(f: VaultFile): String? = prefs.getString(coverKey(f.file), null)
    fun setCoverEntry(file: File, entry: String?) {
        prefs.edit { if (entry == null) remove(coverKey(file)) else putString(coverKey(file), entry) }
    }
    fun sortSpecFor(key: String): String? = prefs.getString("sort:$key", null)
    fun saveSortSpec(key: String, encoded: String) { prefs.edit { putString("sort:$key", encoded) } }

    /** Jika aktif, file asli di perangkat dihapus setelah berhasil diamankan ke brankas (benar-benar "pindah", bukan salin). */
    var moveOriginals: Boolean
        get() = prefs.getBoolean("move_originals", true)
        set(v) = prefs.edit { putBoolean("move_originals", v) }

    /* ---- folder ---- */
    fun rootFolder(): File = root
    fun rootFiles(): List<VaultFile> = listMedia(root)
    fun folders(): List<File> = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()
    private fun safeFolderName(name: String): String? {
        val cleaned = name.trim().replace(Regex("[/\\\\]"), "_")
        return cleaned.replace('|', '_').takeIf { it.isNotBlank() && it != "." && it != ".." && !it.startsWith(".") }
    }
    fun createFolder(name: String): Boolean {
        val safe = safeFolderName(name) ?: return false
        return File(root, safe).mkdirs()
    }
    fun renameFolder(f: File, name: String): Boolean {
        val safe = safeFolderName(name) ?: return false
        if (f.parentFile != root || !f.isDirectory || safe == f.name) return false
        val target = File(root, safe)
        if (target.exists()) return false
        val oldPrefix = f.absolutePath + File.separator
        if (!f.renameTo(target)) return false
        // Favorit disimpan berdasarkan path, jadi harus ikut diperbarui ke nama folder baru.
        val favs = prefs.getStringSet("fav", emptySet())!!
        if (favs.any { it.startsWith(oldPrefix) }) {
            val updated = favs.map { if (it.startsWith(oldPrefix)) target.absolutePath + File.separator + it.removePrefix(oldPrefix) else it }.toSet()
            prefs.edit { putStringSet("fav", updated) }
        }
        thumbMem.evictAll()
        return true
    }
    fun deleteFolder(f: File): Boolean {
        if (f.parentFile != root || !f.isDirectory || f.name == ".trash") return false
        files(f).forEach(::delete)
        return f.deleteRecursively()
    }

    /* ---- file ---- */
    fun files(folder: File): List<VaultFile> = listMedia(folder)
    fun allFiles(): List<VaultFile> = allFiles(folders())

    internal fun allFiles(folders: List<File>): List<VaultFile> =
        (sequenceOf(root) + folders.asSequence())
            .flatMap { mediaIn(it).asSequence() }
            .map { it to it.file.lastModified() }
            .sortedByDescending { it.second }
            .map { it.first }.toList()

    private fun mediaIn(dir: File): List<VaultFile> =
        dir.listFiles { file -> file.isFile }.orEmpty().map(::VaultFile).filter { it.type != null }

    private fun listMedia(dir: File): List<VaultFile> =
        mediaIn(dir).map { it to it.file.lastModified() }.sortedByDescending { it.second }.map { it.first }


    /** Simpan byte file asli terenkripsi; thumbnail terkompresi disimpan terpisah sebagai preview. */
    private fun store(plain: File, folder: File, name: String, coverEntry: String? = null): File {
        val dest = unique(folder, name)
        try {
            val encryptedBytes = encryptFrom(plain, dest)
            if (encryptedBytes != plain.length()) throw IOException("Tidak semua byte file asli tersimpan")
            if (coverEntry != null) setCoverEntry(dest, coverEntry)
            runCatching {
                val bitmap = makeThumb(plain, coverEntry) ?: return@runCatching
                val thumbnail = File(cache, "t_${System.nanoTime()}.jpg")
                try {
                    thumbnail.outputStream().use { output ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output)) {
                            throw IOException("Gagal membuat thumbnail")
                        }
                    }
                    encryptFrom(thumbnail, thumbFile(dest))
                } finally {
                    thumbnail.delete()
                }
            }.onFailure { thumbFile(dest).delete() }
            return dest
        } catch (error: Exception) {
            dest.delete()
            thumbFile(dest).delete()
            setCoverEntry(dest, null)
            throw error
        }
    }

    data class ImportResult(
        val imported: Int, val skipped: Int,
        val originalsDeleted: Int = 0,
        /** File asli yang gagal dihapus otomatis (provider tidak mengizinkan). */
        val undeleted: List<Uri> = emptyList(),
        val cancelled: Boolean = false
    )

    /** Hapus file asli yang dipilih lewat picker. Hanya dipanggil setelah salinan terenkripsi terverifikasi ada. */
    private fun deleteOriginal(uri: Uri): Boolean = try {
        if (DocumentsContract.isDocumentUri(ctx, uri)) DocumentsContract.deleteDocument(ctx.contentResolver, uri)
        else ctx.contentResolver.delete(uri, null, null) > 0
    } catch (_: Exception) { false }

    fun import(folder: File, uris: List<Uri>, deleteOriginals: Boolean = false, shouldContinue: () -> Boolean = { true }, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ImportResult {
        var n = 0; var skipped = 0; var deleted = 0
        val undeleted = mutableListOf<Uri>()
        uris.forEachIndexed { index, uri ->
            if (!shouldContinue()) return@forEachIndexed
            onProgress(index, uris.size, "Menyiapkan file ${index + 1} dari ${uris.size}")
            val name = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val column = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (column >= 0) c.getString(column) else null
                    } else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.contains('.') }
                ?: "file_${System.currentTimeMillis()}"
            if (VaultFile(File(name)).type == null) { skipped++; return@forEachIndexed }
            val tmp = File(cache, "imp_${System.nanoTime()}.${name.substringAfterLast('.')}")
            try {
                val input = ctx.contentResolver.openInputStream(uri)
                if (input == null) { skipped++; return@forEachIndexed }
                // Salin stream asli apa adanya; kompresi hanya diterapkan ke sidecar thumbnail di store().
                input.use { source -> tmp.outputStream().use { target -> source.copyTo(target, 64 * 1024) } }
                val dest = store(tmp, folder, name); n++
                // store() selesai hanya setelah seluruh byte sumber terenkripsi; jangan hapus sumber lebih awal.
                if (deleteOriginals && dest.isFile && dest.length() > 0) {
                    if (deleteOriginal(uri)) deleted++ else undeleted += uri
                }
            } catch (_: Exception) {
                skipped++ // Lewati file yang gagal dibaca; lanjutkan impor berikutnya.
            } finally { tmp.delete() }
            onProgress(index + 1, uris.size, "Memproses $name")
        }
        return ImportResult(n, skipped, deleted, undeleted, !shouldContinue())
    }
    fun move(f: VaultFile, to: File): Boolean {
        if (!to.isDirectory || to == f.file.parentFile) return false
        val plain = runCatching { open(f) }.getOrNull() ?: return false
        return try {
            val dest = runCatching { store(plain, to, f.name, coverOf(f)) }.getOrNull() ?: return false
            if (!f.file.delete()) { dest.delete(); return false }
            thumbFile(f.file).delete()
            setCoverEntry(f.file, null)
            noneMarker(f.file).delete()
            val favs = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
            if (favs.remove(f.file.absolutePath)) { favs.add(dest.absolutePath); prefs.edit { putStringSet("fav", favs) } }
            thumbMem.remove(f.file.absolutePath)
            true
        } finally { plain.delete() }
    }
    fun copy(f: VaultFile, destination: File = f.file.parentFile!!): Boolean {
        if (!destination.isDirectory || !destination.canonicalPath.startsWith(root.canonicalPath)) return false
        val plain = runCatching { open(f) }.getOrNull() ?: return false
        return try { runCatching { store(plain, destination, f.name, coverOf(f)) }.isSuccess }
        finally { plain.delete() }
    }
    private fun reencryptFile(source: File, destination: File): Boolean {
        val temp = File(cache, "move_${System.nanoTime()}.tmp")
        return try {
            decryptTo(source, temp)
            encryptFrom(temp, destination)
            true
        } catch (_: Exception) {
            destination.delete()
            false
        } finally { temp.delete() }
    }

    fun delete(f: VaultFile) {
        val dest = unique(trashDir, "${System.currentTimeMillis()}_${f.name}")
        val originalFolder = if (f.file.parentFile == root) "__ROOT__" else f.file.parentFile?.name.orEmpty()
        if (runCatching { f.file.renameTo(dest) }.getOrDefault(false)) {
            val thumb = thumbFile(f.file)
            val trashThumb = File(trashDir, dest.name + ".thumb")
            if (thumb.isFile && reencryptFile(thumb, trashThumb)) thumb.delete()
            val deletedAt = System.currentTimeMillis()
            val encodedFolder = Base64.encodeToString(originalFolder.toByteArray(), Base64.NO_WRAP)
            val encodedName = Base64.encodeToString(f.name.toByteArray(), Base64.NO_WRAP)
            trashPrefs.edit { putString(dest.name, "v2|${encodedFolder}|${encodedName}|${deletedAt}") }
        }
        setFav(f, false)
        thumbMem.remove(f.file.absolutePath)
    }

    data class TrashedFile(val file: File, val originalName: String, val deletedAt: Long)

    fun trashThumb(item: TrashedFile): Bitmap? {
        val thumbnail = File(trashDir, item.file.name + ".thumb")
        val fromSavedThumb = runCatching {
            if (!thumbnail.isFile) null else {
                decodeThumb(enc(thumbnail).openFileInput().use { it.readBytes() })
            }
        }.getOrNull()
        if (fromSavedThumb != null) return fromSavedThumb
        // Fallback untuk item lama atau thumbnail yang gagal dipindahkan: buat ulang dari file terenkripsi.
        val temp = File(cache, "trash_thumb_${System.nanoTime()}_${item.originalName}")
        return try {
            decryptTo(item.file, temp)
            makeThumb(temp)
        } catch (_: Exception) { null }
        finally { temp.delete() }
    }

    fun trashedFiles(): List<TrashedFile> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<TrashedFile>()
        trashDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".thumb") }?.forEach { file ->
            val meta = trashPrefs.getString(file.name, null)
            if (meta == null) {
                // Metadata hilang? Pertahankan file agar tidak terhapus otomatis.
                result += TrashedFile(file, file.name, file.lastModified())
            } else {
                val p = meta.split("|", limit = 4)
                val isV2 = p.firstOrNull() == "v2"
                val originalName = if (isV2) runCatching { String(Base64.decode(p[2], Base64.NO_WRAP)) }.getOrDefault(file.name) else p.getOrNull(1) ?: file.name
                val deletedAt = (if (isV2) p.getOrNull(3) else p.getOrNull(2))?.toLongOrNull() ?: file.lastModified()
                if (now - deletedAt >= 30L * 24 * 60 * 60 * 1000) {
                    file.delete(); File(trashDir, file.name + ".thumb").delete()
                    trashPrefs.edit { remove(file.name) }
                } else result += TrashedFile(file, originalName, deletedAt)
            }
        }
        return result.sortedByDescending { it.deletedAt }
    }

    fun restore(item: TrashedFile): Boolean {
        val meta = trashPrefs.getString(item.file.name, null) ?: return false
        val p = meta.split("|", limit = 4)
        val isV2 = p.firstOrNull() == "v2"
        val folderName = if (isV2) runCatching { String(Base64.decode(p[1], Base64.NO_WRAP)) }.getOrDefault("") else p.firstOrNull().orEmpty()
        val originalName = if (isV2) runCatching { String(Base64.decode(p[2], Base64.NO_WRAP)) }.getOrDefault(item.originalName) else item.originalName
        if (folderName.isBlank() || (folderName != "__ROOT__" && (folderName == "." || folderName == ".." || folderName.contains("/") || folderName.contains("\\")))) return false
        val folder = if (folderName == "__ROOT__") root else File(root, folderName)
        if (!folder.exists() && !folder.mkdirs()) return false
        if (folder != root && folder.parentFile != root) return false
        if (!folder.isDirectory) return false
        val dest = unique(folder, originalName)
        if (!item.file.renameTo(dest)) return false
        val oldThumb = File(trashDir, item.file.name + ".thumb")
        if (oldThumb.isFile && reencryptFile(oldThumb, thumbFile(dest))) oldThumb.delete()
        trashPrefs.edit { remove(item.file.name) }
        return true
    }

    fun permanentlyDelete(item: TrashedFile) {
        item.file.delete(); File(trashDir, item.file.name + ".thumb").delete()
        trashPrefs.edit { remove(item.file.name) }
    }

    data class ExportResult(val exported: Int, val failed: Int, val cancelled: Boolean = false)

    /**
     * Memindahkan file terpilih ke Downloads/Dhika App.
     * Sumber di brankas hanya dihapus setelah salinan tujuan selesai ditulis dan dipublikasikan.
     * Jika ekspor gagal, file terenkripsi di brankas tetap dipertahankan.
     */
    fun exportToDownloads(files: List<VaultFile>, shouldContinue: () -> Boolean = { true }, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ExportResult {
        var exported = 0
        var failed = 0
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/Dhika App/"
        val legacyDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Dhika App")
        files.forEachIndexed { index, item ->
            if (!shouldContinue()) return@forEachIndexed
            onProgress(index, files.size, item.name)
            var mediaUri: Uri? = null
            var legacyTemp: File? = null
            var legacyTarget: File? = null
            try {
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "application/octet-stream"
                if (Build.VERSION.SDK_INT >= 29) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                        put(MediaStore.MediaColumns.MIME_TYPE, mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    mediaUri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("Tidak dapat membuat file di Downloads")
                    val output = ctx.contentResolver.openOutputStream(mediaUri!!, "w")
                        ?: throw IOException("Tidak dapat menulis file tujuan")
                    val copied = output.use { out ->
                        enc(item.file).openFileInput().use { input -> input.copyTo(out, 64 * 1024) }
                    }
                    if (copied <= 0L) throw IOException("File kosong atau gagal dibaca")
                    val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    if (ctx.contentResolver.update(mediaUri!!, publish, null, null) <= 0)
                        throw IOException("Tidak dapat menyelesaikan file tujuan")
                    if (!item.file.delete()) throw IOException("File berhasil diekspor, tetapi sumber belum dapat dihapus")
                } else {
                    if (!legacyDir.exists() && !legacyDir.mkdirs()) throw IOException("Tidak dapat membuat folder Downloads/Dhika App")
                    legacyTarget = unique(legacyDir, item.name)
                    legacyTemp = File(legacyDir, ".${legacyTarget.name}.${System.nanoTime()}.pending")
                    val copied = legacyTemp!!.outputStream().use { out ->
                        enc(item.file).openFileInput().use { input -> input.copyTo(out, 64 * 1024) }
                    }
                    if (copied <= 0L || !legacyTemp!!.renameTo(legacyTarget!!))
                        throw IOException("Gagal menyelesaikan file tujuan")
                    if (!item.file.delete()) throw IOException("File berhasil diekspor, tetapi sumber belum dapat dihapus")
                }
                // Hapus juga salinan dekripsi sementara yang mungkin tersisa setelah file pernah dibuka.
                cache.listFiles()?.filter { it.isFile && it.name.endsWith("_${item.name}") }?.forEach { it.delete() }
                thumbFile(item.file).delete()
                thumbMem.remove(item.file.absolutePath)
                val favs = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
                if (favs.remove(item.file.absolutePath)) prefs.edit { putStringSet("fav", favs) }
                exported++
            } catch (_: Exception) {
                // Jika sumber masih ada, hapus salinan parsial/duplikat agar sumber tetap menjadi satu-satunya salinan.
                if (item.file.exists()) {
                    mediaUri?.let { runCatching { ctx.contentResolver.delete(it, null, null) } }
                    legacyTemp?.delete()
                    legacyTarget?.delete()
                }
                failed++
            }
            onProgress(index + 1, files.size, item.name)
        }
        return ExportResult(exported, failed, !shouldContinue())
    }

    /**
     * Ekspor file terpilih ke folder pilihan pengguna.
     * File didekripsi langsung ke output stream; salinan di brankas tidak diubah.
     */
    fun exportToFolder(treeUri: Uri, files: List<VaultFile>, onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }): ExportResult {
        var exported = 0
        var failed = 0
        val rootDocument = DocumentsContract.buildDocumentUriUsingTree(
            treeUri, DocumentsContract.getTreeDocumentId(treeUri)
        )
        files.forEachIndexed { index, item ->
            onProgress(index, files.size, item.name)
            try {
                val mime = android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(item.file.extension.lowercase()) ?: "application/octet-stream"
                val target = DocumentsContract.createDocument(ctx.contentResolver, rootDocument, mime, item.name)
                    ?: throw IOException("Tidak bisa membuat file tujuan")
                val output = ctx.contentResolver.openOutputStream(target, "w")
                    ?: throw IOException("Tidak bisa membuka file tujuan")
                output.use { out -> enc(item.file).openFileInput().use { input -> input.copyTo(out, 64 * 1024) } }
                exported++
            } catch (_: Exception) {
                failed++
            }
            onProgress(index + 1, files.size, item.name)
        }
        return ExportResult(exported, failed)
    }

    /** Dekripsi sementara untuk dilihat/diputar. Hapus file hasilnya setelah selesai. */
    /** EncryptedFile binds ciphertext to its filename. Stage under the final basename. */
    @Synchronized
    fun savePhotoEdit(item: VaultFile, bitmap: Bitmap, replace: Boolean) {
        val source = item.file
        require(source.isFile && source.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp"))
        val parent = requireNotNull(source.parentFile)
        val target = if (replace) source else unique(parent, source.nameWithoutExtension + "-edit." + source.extension)
        val staging = java.nio.file.Files.createTempDirectory(cache.toPath(), "edit-").toFile()
        val staged = File(staging, target.name)
        try {
            @Suppress("DEPRECATION")
            val format = when (target.extension.lowercase()) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> if (android.os.Build.VERSION.SDK_INT >= 30) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else Bitmap.CompressFormat.WEBP
                else -> Bitmap.CompressFormat.JPEG
            }
            val quality = if (target.extension.equals("webp", true)) 100 else 96
            enc(staged).openFileOutput().use { require(bitmap.compress(format, quality, it)) }
            enc(staged).openFileInput().use { input ->
                val buffer = ByteArray(32768)
                while (input.read(buffer) != -1) { /* authenticate every encrypted segment */ }
            }
            if (replace) {
                require(source.exists())
                android.system.Os.rename(staged.absolutePath, target.absolutePath)
            } else {
                java.nio.file.Files.move(staged.toPath(), target.toPath())
            }
            thumbMem.remove(target.absolutePath)
            thumbFile(target).delete()
            noneMarker(target).delete()
        } finally { staging.deleteRecursively() }
    }

    fun open(f: VaultFile): File {
        val out = File(cache, "${System.nanoTime()}_${f.name}"); decryptTo(f.file, out); return out
    }
    fun clearCache() { cache.listFiles()?.forEach { it.delete() }; thumbMem.evictAll() }

    /** Mengganti thumbnail CBZ dengan halaman yang dipilih pengguna dari dalam arsip. */
    fun setComicCover(f: VaultFile, entryName: String): Boolean {
        if (f.type != MediaType.COMIC || entryName.contains("..") || entryName.startsWith("/")) return false
        val plain = runCatching { open(f) }.getOrNull() ?: return false
        val thumb = try {
            ZipFile(plain).use { zip ->
                val entry = zip.getEntry(entryName) ?: return false
                if (entry.isDirectory) return false
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
                var sample = 1
                val longest = maxOf(bounds.outWidth, bounds.outHeight)
                while (longest / (sample * 2) >= 512) sample *= 2
                zip.getInputStream(entry).use { input ->
                    BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.RGB_565
                    })
                }
            }
        } catch (_: Exception) { null } finally { plain.delete() } ?: return false
        val temp = File(cache, "cbz_cover_${System.nanoTime()}.jpg")
        val target = thumbFile(f.file)
        val staged = File(target.parentFile, ".${target.name}.${System.nanoTime()}.new")
        val backup = File(target.parentFile, ".${target.name}.${System.nanoTime()}.bak")
        return try {
            temp.outputStream().use { out ->
                if (!thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)) throw IOException("Gagal membuat thumbnail")
            }
            // EncryptedFile tidak dapat menimpa file yang sudah ada. Tulis ke file baru,
            // lalu tukar secara atomik agar thumbnail lama tetap aman jika proses gagal.
            encryptFrom(temp, staged)
            // Verifikasi hasil enkripsi/dekripsi sebelum mengganti thumbnail aktif.
            val verified = enc(staged).openFileInput().use { input ->
                BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })
            } ?: throw IOException("Thumbnail hasil enkripsi tidak dapat dibaca")
            verified.recycle()
            if (target.exists() && !target.renameTo(backup)) throw IOException("Tidak dapat mencadangkan thumbnail lama")
            if (!staged.renameTo(target)) {
                if (backup.exists()) backup.renameTo(target)
                throw IOException("Tidak dapat memasang thumbnail baru")
            }
            backup.delete()
            target.setLastModified(System.currentTimeMillis())
            thumbMem.remove(f.file.absolutePath)
            setCoverEntry(f.file, entryName)
            noneMarker(f.file).delete()
            true
        } catch (_: Exception) {
            if (!target.exists() && backup.exists()) backup.renameTo(target)
            false
        } finally { temp.delete(); staged.delete(); backup.delete(); thumb.recycle() }
    }

    fun thumbRevision(f: VaultFile): Long = thumbFile(f.file).lastModified()

    fun thumb(f: VaultFile): Bitmap? {
        val key = f.file.absolutePath
        thumbMem.get(key)?.let { return it }
        val tf = thumbFile(f.file)
        val existing = if (tf.isFile) runCatching {
            decodeThumb(enc(tf).openFileInput().use { it.readBytes() })
        }.getOrNull() else null
        if (existing != null) {
            thumbMem.put(key, existing)
            return existing
        }

        // Thumbnail lama yang hilang/rusak dibuat ulang dari file terenkripsi.
        // Ini juga memperbaiki CBZ/video yang sebelumnya hanya menampilkan ikon.
        if (noneMarker(f.file).isFile) return null
        val plain = File(cache, "thumb_src_${System.nanoTime()}_${f.name}")
        var bitmap: Bitmap? = null
        try {
            decryptTo(f.file, plain)
            bitmap = makeThumb(plain, coverOf(f))
            if (bitmap == null) runCatching { noneMarker(f.file).writeText("x") }
            if (bitmap != null) {
                val encoded = File(cache, "thumb_out_${System.nanoTime()}.jpg")
                val staged = File(tf.parentFile, ".${tf.name}.${System.nanoTime()}.new")
                try {
                    encoded.outputStream().use { out ->
                        if (!bitmap!!.compress(Bitmap.CompressFormat.JPEG, 80, out)) throw IOException("Gagal membuat thumbnail")
                    }
                    encryptFrom(encoded, staged)
                    if (tf.exists()) tf.delete()
                    if (!staged.renameTo(tf)) throw IOException("Gagal menyimpan thumbnail")
                    tf.setLastModified(System.currentTimeMillis())
                    thumbMem.put(key, bitmap!!)
                } finally { encoded.delete(); staged.delete() }
            }
        } catch (_: Exception) {
            // File tetap dapat dibuka walau format sumber tidak menyediakan frame thumbnail.
        } finally { plain.delete() }
        return bitmap
    }

    private fun decodeThumb(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })

    private fun scaleDown(src: Bitmap, max: Int = 512): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= max) return src
        val r = max.toFloat() / longest
        val out = Bitmap.createScaledBitmap(src, (src.width * r).toInt().coerceAtLeast(1), (src.height * r).toInt().coerceAtLeast(1), true)
        if (out !== src) src.recycle()
        return out
    }

    /** Putar thumbnail sesuai orientasi EXIF supaya foto portrait tidak miring. */
    private fun applyExif(bmp: Bitmap, path: String): Bitmap {
        val orientation = runCatching {
            ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val m = android.graphics.Matrix()
        when (orientation) {
            2 -> m.postScale(-1f, 1f)
            3 -> m.postRotate(180f)
            4 -> m.postScale(1f, -1f)
            5 -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.postRotate(90f)
            7 -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            8 -> m.postRotate(270f)
            else -> return bmp
        }
        return runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true) }.getOrDefault(bmp)
    }

    private fun sampled(open: () -> InputStream?): Bitmap? {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, b) }
        var sample = 1
        val longest = maxOf(b.outWidth, b.outHeight)
        while (longest / (sample * 2) >= 512) sample *= 2
        return open()?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        }
    }
    private fun makeThumb(plain: File, coverEntry: String? = null): Bitmap? = when (VaultFile(plain).type) {
        MediaType.PHOTO -> sampled { plain.inputStream() }?.let { applyExif(it, plain.path) }
        MediaType.VIDEO -> videoThumb(plain.path)
        MediaType.COMIC -> ZipFile(plain).use { z -> comicThumb(z, coverEntry) }
        null -> null
    }

    /** Pilih frame video yang paling "hidup": coba banyak titik waktu, utamakan terang & kontras. */
    private fun videoThumb(path: String): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            val durationUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1_000L
            val fractions = listOf(0.10, 0.25, 0.40, 0.55, 0.70, 0.85, 0.02)
            val times = (if (durationUs > 0L) fractions.map { (durationUs * it).toLong() } else listOf(1_000_000L, 3_000_000L, 0L)).distinct()
            var best: Bitmap? = null
            var bestScore = -1f
            for (t in times) {
                val frame = frameAt(r, t) ?: continue
                val (mean, sd) = lumaStats(frame)
                if (mean >= 20f && sd >= 10f) {
                    best?.recycle()
                    return scaleDown(frame)
                }
                val score = mean + sd * 2f
                if (score > bestScore) { best?.recycle(); best = frame; bestScore = score } else frame.recycle()
            }
            best?.let { scaleDown(it) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun frameAt(r: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        val sync = runCatching {
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 512)
            else r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
        if (sync != null) return sync
        return runCatching { r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()
    }

    /** Sampul CBZ: pilihan pengguna dulu; jika tidak ada, kandidat otomatis pertama yang bukan halaman kosong. */
    private fun comicThumb(z: ZipFile, coverEntry: String?): Bitmap? {
        if (coverEntry != null) {
            val chosen = z.getEntry(coverEntry)?.let { e -> sampled { z.getInputStream(e) } }
            if (chosen != null) return chosen
        }
        var fallback: Bitmap? = null
        for (name in ComicPages.coverCandidates(ComicPages.pages(z))) {
            val entry = z.getEntry(name) ?: continue
            val bmp = sampled { z.getInputStream(entry) } ?: continue
            if (bmp.width >= 120 && bmp.height >= 120 && !looksBlank(bmp)) {
                fallback?.recycle()
                return bmp
            }
            if (fallback == null) fallback = bmp else bmp.recycle()
        }
        return fallback
    }

    /** Rata-rata & sebaran kecerahan dari grid 12×12 piksel. */
    private fun lumaStats(b: Bitmap): Pair<Float, Float> {
        val stepX = (b.width / 12).coerceAtLeast(1)
        val stepY = (b.height / 12).coerceAtLeast(1)
        var n = 0
        var sum = 0.0
        var sumSq = 0.0
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val c = b.getPixel(x, y)
                val l = android.graphics.Color.red(c) * 0.299 + android.graphics.Color.green(c) * 0.587 + android.graphics.Color.blue(c) * 0.114
                sum += l
                sumSq += l * l
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return 0f to 0f
        val mean = sum / n
        val variance = (sumSq / n - mean * mean).coerceAtLeast(0.0)
        return mean.toFloat() to Math.sqrt(variance).toFloat()
    }

    private fun looksBlank(b: Bitmap): Boolean = lumaStats(b).second < 6f

    /** Hapus thumbnail video/komik agar dibuat ulang otomatis saat terlihat. */
    fun rebuildThumbnails(video: Boolean, comic: Boolean, onlyDark: Boolean): Int {
        var removed = 0
        (rootFiles() + folders().flatMap { files(it) }).forEach { vf ->
            val wanted = (video && vf.type == MediaType.VIDEO) || (comic && vf.type == MediaType.COMIC && coverOf(vf) == null)
            if (!wanted) return@forEach
            noneMarker(vf.file).delete()
            val tf = thumbFile(vf.file)
            if (!tf.isFile) return@forEach
            val dark = !onlyDark || runCatching {
                decodeThumb(enc(tf).openFileInput().use { it.readBytes() })?.let { b ->
                    val (mean, sd) = lumaStats(b)
                    b.recycle()
                    mean < 14f && sd < 10f
                }
            }.getOrNull() == true
            if (dark && tf.delete()) removed++
        }
        thumbMem.evictAll()
        return removed
    }

    /** Sekali per skema: perbaiki thumbnail video yang hampir hitam (otomatis, di latar belakang). */
    fun migrateThumbnails() {
        if (prefs.getInt("thumb_schema", 0) >= 2) return
        rebuildThumbnails(video = true, comic = false, onlyDark = true)
        prefs.edit { putInt("thumb_schema", 2) }
    }

    /* ---- favorit ---- */
    fun isFav(f: VaultFile) = prefs.getStringSet("fav", emptySet())!!.contains(f.file.absolutePath)
    fun setFav(f: VaultFile, on: Boolean) = prefs.edit {
        val s = prefs.getStringSet("fav", emptySet())!!.toMutableSet()
        if (on) s.add(f.file.absolutePath) else s.remove(f.file.absolutePath); putStringSet("fav", s)
    }
    fun favorites(): List<VaultFile> {
        val favs = prefs.getStringSet("fav", emptySet())!!
        return allFiles().filter { it.file.absolutePath in favs }
    }

    /* ---- backup & restore ---- */
    data class RestoreResult(val restored: Int, val skipped: Int)

    /**
     * Tulis seluruh brankas (folder, file, favorit, tanggal) ke satu file backup terenkripsi password.
     * Sampah tidak ikut. [check] dipanggil rutin agar proses bisa dibatalkan.
     */
    fun backupTo(out: OutputStream, password: CharArray, report: (Float, String) -> Unit, check: () -> Unit): Int {
        val folderList = folders()
        val all = rootFiles() + folderList.flatMap { files(it) }
        val totalBytes = all.sumOf { it.file.length() }.coerceAtLeast(1L)
        val favs = prefs.getStringSet("fav", emptySet())!!
        val writer = BackupCrypto.Writer(out, password)
        val data = DataOutputStream(writer)
        data.writeUTF("DHIKA-BACKUP"); data.writeInt(2); data.writeLong(System.currentTimeMillis())
        data.writeInt(folderList.size); folderList.forEach { data.writeUTF(it.name) }
        data.writeInt(all.size)
        var doneBytes = 0L
        val buf = ByteArray(BackupCrypto.CHUNK)
        all.forEachIndexed { i, vf ->
            check()
            report(doneBytes.toFloat() / totalBytes, "${i + 1} / ${all.size} • ${vf.name}")
            data.writeUTF(if (vf.file.parentFile == root) "" else vf.file.parentFile?.name.orEmpty())
            data.writeUTF(vf.name)
            data.writeBoolean(vf.file.absolutePath in favs)
            data.writeLong(vf.file.lastModified())
            data.writeUTF(coverOf(vf) ?: "")
            enc(vf.file).openFileInput().use { input ->
                while (true) {
                    val r = input.read(buf)
                    if (r < 0) break
                    data.writeInt(r); data.write(buf, 0, r)
                    doneBytes += r
                    check()
                }
            }
            data.writeInt(0) // akhir blok data file ini
        }
        data.writeUTF("END")
        data.flush()
        writer.finish()
        return all.size
    }

    /** Pulihkan file backup: tiap file dienkripsi ulang dengan kunci perangkat ini. File yang sudah ada dilewati. */
    fun restoreFrom(input: InputStream, password: CharArray, report: (Float, String) -> Unit, check: () -> Unit): RestoreResult {
        val data = DataInputStream(BackupCrypto.Reader(input, password))
        if (data.readUTF() != "DHIKA-BACKUP") throw IOException("Bukan file backup Dhika App")
        val version = data.readInt(); if (version !in 1..2) throw IOException("Versi backup tidak didukung. Perbarui aplikasi.")
        data.readLong()
        repeat(data.readInt().coerceIn(0, 100_000)) { safeFolderName(data.readUTF())?.let { File(root, it).mkdirs() } }
        val total = data.readInt().coerceAtLeast(0)
        var restored = 0; var skipped = 0
        val newFavs = mutableSetOf<String>()
        val buf = ByteArray(BackupCrypto.CHUNK)
        for (i in 0 until total) {
            check()
            val folderName = data.readUTF(); val name = data.readUTF()
            val fav = data.readBoolean(); val modified = data.readLong()
            val cover = if (version >= 2) data.readUTF() else ""
            report(i.toFloat() / total.coerceAtLeast(1), "${i + 1} / $total • $name")
            // Nama dari file backup tidak dipercaya: cegah path traversal dan jenis file tak dikenal.
            val folder: File? = if (folderName.isEmpty()) root else safeFolderName(folderName)?.let { File(root, it) }
            val validName = name.isNotBlank() && File(name).name == name && VaultFile(File(name)).type != null
            val wanted = folder != null && validName && !File(folder, name).exists()
            val tmp = if (wanted) File(cache, "rst_${System.nanoTime()}.${name.substringAfterLast('.')}") else null
            try {
                val sink = tmp?.outputStream()
                try {
                    while (true) {
                        val len = data.readInt()
                        if (len == 0) break
                        if (len < 0 || len > buf.size) throw IOException("File backup rusak")
                        data.readFully(buf, 0, len)
                        sink?.write(buf, 0, len)
                    }
                } finally { sink?.close() }
                if (tmp != null && folder != null) {
                    folder.mkdirs()
                    val ok = runCatching {
                        val dest = store(tmp, folder, name, cover.ifEmpty { null })
                        if (modified > 0) dest.setLastModified(modified)
                        if (fav) newFavs.add(dest.absolutePath)
                        Unit
                    }.isSuccess
                    if (ok) restored++ else skipped++
                } else skipped++
            } finally { tmp?.delete() }
        }
        if (data.readUTF() != "END") throw IOException("Backup tidak lengkap")
        if (newFavs.isNotEmpty()) prefs.edit { putStringSet("fav", prefs.getStringSet("fav", emptySet())!! + newFavs) }
        return RestoreResult(restored, skipped)
    }

    private fun unique(dir: File, name: String): File {
        var f = File(dir, name); var i = 1
        while (f.exists()) { f = File(dir, "${name.substringBeforeLast('.')}_${i++}.${name.substringAfterLast('.')}") }
        return f
    }
}

/** PIN disimpan sebagai hash PBKDF2 + salt di EncryptedSharedPreferences. */
class PinManager(ctx: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        ctx, "vault_secure", MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

    val hasPin get() = prefs.contains("hash")
    /** Sisa waktu (ms) PIN masih dikunci akibat terlalu banyak percobaan salah. */
    fun lockRemainingMs(): Long = (prefs.getLong("pin_lock_until", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
    var biometric: Boolean
        get() = prefs.getBoolean("bio", true)
        set(v) = prefs.edit { putBoolean("bio", v) }
    /** Jeda sebelum terkunci setelah aplikasi ke background (ms). 0 = langsung. */
    var autoLockMs: Long
        get() = prefs.getLong("autolock", 60_000L)
        set(v) = prefs.edit { putLong("autolock", v) }

    fun set(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit { putString("salt", Base64.encodeToString(salt, 0)); putString("hash", hash(pin, salt)) }
    }
    fun changePin(old: String, new: String): Boolean {
        if (new.length != 4 || !new.all { it.isDigit() } || !verify(old)) return false
        set(new); return true
    }
    fun verify(pin: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < prefs.getLong("pin_lock_until", 0L)) return false
        val salt = Base64.decode(prefs.getString("salt", "") ?: return false, 0)
        val valid = MessageDigest.isEqual(hash(pin, salt).toByteArray(), (prefs.getString("hash", "") ?: "").toByteArray())
        if (valid) {
            prefs.edit { remove("pin_failures"); remove("pin_lock_until"); remove("pin_rounds") }
        } else {
            val failures = prefs.getInt("pin_failures", 0) + 1
            prefs.edit {
                if (failures >= 5) {
                    // Jeda makin lama tiap putaran gagal: 30 dtk, 1 mnt, 2 mnt, ... maksimal 1 jam.
                    val rounds = prefs.getInt("pin_rounds", 0) + 1
                    val wait = (30_000L shl (rounds - 1).coerceAtMost(7)).coerceAtMost(3_600_000L)
                    putLong("pin_lock_until", now + wait)
                    putInt("pin_rounds", rounds)
                    putInt("pin_failures", 0)
                } else putInt("pin_failures", failures)
            }
        }
        return valid
    }
    private fun hash(pin: String, salt: ByteArray) = Base64.encodeToString(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded, 0)
}

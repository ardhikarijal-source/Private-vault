package com.example.privatevault

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class AppUpdate(
    val versionName: String,
    val code: Long
) {
    val downloadPage: String get() =
        "https://github.com/ardhikarijal-source/Private-vault/releases/download/v$versionName/PrivateVault-v$versionName-code$code.apk"
}

object AppUpdater {
    const val RELEASE_PAGE = "https://github.com/ardhikarijal-source/Private-vault/releases/latest"
    private const val RELEASE_API =
        "https://api.github.com/repos/ardhikarijal-source/Private-vault/releases/latest"

    suspend fun check(context: Context): AppUpdate? = withContext(Dispatchers.IO) {
        val (versionName, versionCode) = try {
            readReleaseFromApi()
        } catch (apiError: Exception) {
            try {
                readReleaseFromPage()
            } catch (pageError: Exception) {
                throw IOException(
                    "Tidak dapat mengambil informasi rilis dari GitHub. Periksa koneksi internet lalu coba lagi.",
                    pageError
                )
            }
        }

        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val installedCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
        if (versionCode > installedCode) AppUpdate(versionName, versionCode) else null
    }

    private fun readReleaseFromApi(): Pair<String, Long> {
        val json = JSONObject(fetchText(RELEASE_API, "application/vnd.github+json"))
        val tag = json.optString("tag_name")
        val versionName = tag.removePrefix("v")
        if (!Regex("""v?\d+\.\d+\.\d+""").matches(tag)) {
            throw IOException("Format tag rilis GitHub tidak valid.")
        }

        val body = json.optString("body")
        var versionCode = Regex("""(?im)^\s*version\s*code\s*:\s*(\d+)\s*$""")
            .find(body)?.groupValues?.get(1)?.toLongOrNull()

        // Release lama mungkin tidak memiliki deskripsi Version Code.
        if (versionCode == null) {
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (index in 0 until assets.length()) {
                    val name = assets.optJSONObject(index)?.optString("name").orEmpty()
                    val match = Regex("""(?i)-code(\d+)\.apk$""").find(name)
                    if (match != null) {
                        versionCode = match.groupValues[1].toLongOrNull()
                        break
                    }
                }
            }
        }
        return versionName to (versionCode ?: throw IOException("Version Code tidak ditemukan pada rilis."))
    }

    private fun readReleaseFromPage(): Pair<String, Long> {
        val html = fetchText(RELEASE_PAGE, "text/html")
        val match = Regex(
            """releases/download/v(\d+\.\d+\.\d+)/[^"\s<>]*-code(\d+)\.apk""",
            RegexOption.IGNORE_CASE
        ).find(html) ?: throw IOException("Informasi versi tidak ditemukan pada halaman rilis.")
        return match.groupValues[1] to match.groupValues[2].toLong()
    }

    private fun fetchText(address: String, accept: String): String {
        val connection = (URL(address).openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = true
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 20000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "DhikaApp-Android")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException("GitHub mengembalikan HTTP $status.")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

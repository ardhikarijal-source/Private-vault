package com.example.privatevault

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdate(
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String
)

object AppUpdater {
    private const val RELEASE_API =
        "https://api.github.com/repos/ardhikarijal-source/Private-vault/releases/latest"

    suspend fun check(context: Context): AppUpdate? = withContext(Dispatchers.IO) {
        val connection = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 10000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            if (connection.responseCode !in 200..299) return@withContext null
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val versionName = tag.removePrefix("v").substringBefore("+")
            val body = json.optString("body")
            val versionCode = Regex("(?im)^\\s*version\\s*code\\s*:\\s*(\\d+)\\s*$")
                .find(body)?.groupValues?.get(1)?.toLongOrNull() ?: return@withContext null
            val apk = json.optJSONArray("assets") ?: return@withContext null
            val apkUrl = (0 until apk.length()).asSequence()
                .map { apk.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                ?.optString("browser_download_url")
                ?.takeIf { it.startsWith("https://") } ?: return@withContext null
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val installedCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            if (versionCode > installedCode) AppUpdate(versionName, versionCode, apkUrl) else null
        } finally {
            connection.disconnect()
        }
    }

    fun enqueueDownload(context: Context, apkUrl: String): Long {
        require(Uri.parse(apkUrl).host == "github.com") { "Sumber pembaruan tidak tepercaya" }
        val request = DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle("Pembaruan Dhika App")
            .setDescription("Unduhan APK pembaruan aplikasi")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(
                context, Environment.DIRECTORY_DOWNLOADS, "dhika-app-update.apk"
            )
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    fun isDownloadSuccessful(context: Context, downloadId: Long): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        manager.query(query).use { cursor ->
            if (!cursor.moveToFirst()) return false
            return cursor.getInt(
                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            ) == DownloadManager.STATUS_SUCCESSFUL
        }
    }
}

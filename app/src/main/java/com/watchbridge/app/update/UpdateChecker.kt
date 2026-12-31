package com.watchbridge.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val apkName: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val notes: String
)

/**
 * Lightweight on-demand GitHub Releases updater using only platform APIs (zero extra deps).
 * Connects to GitHub only when the user manually taps "Check for Updates".
 */
object UpdateChecker {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/hanlap091019-sketch/WatchBridge/releases/latest"

    fun checkLatestRelease(): ReleaseInfo? {
        val connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "WatchBridge-Android")
        }

        return try {
            val code = connection.responseCode
            if (code !in 200..299) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            if (tagName.isBlank()) return null

            val assets = json.optJSONArray("assets") ?: return null
            var apkName = ""
            var apkUrl = ""
            var sizeBytes = 0L

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                val url = asset.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apkName = name
                    apkUrl = url
                    sizeBytes = asset.optLong("size", 0L)
                    break
                }
            }
            if (apkUrl.isBlank()) return null

            val versionName = tagName.removePrefix("v").removePrefix("V").trim()
            val notes = json.optString("body").trim()
            ReleaseInfo(
                tagName = tagName,
                versionName = versionName,
                apkName = apkName,
                apkUrl = apkUrl,
                sizeBytes = sizeBytes,
                notes = notes
            )
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Compares dotted numeric version strings (e.g. "1.0.28" vs "1.0.27").
     */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(remoteVersion)
        val currentParts = parseNumericParts(currentVersion)
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseNumericParts(version: String): List<Int> {
        return version
            .removePrefix("v")
            .removePrefix("V")
            .split(".")
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    }

    fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File {
        val updatesDir = File(context.cacheDir, "updates").apply {
            if (exists()) {
                listFiles()?.forEach { it.delete() }
            } else {
                mkdirs()
            }
        }
        val safeName = release.apkName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outFile = File(updatesDir, safeName)

        var urlStr = release.apkUrl
        var redirects = 0
        var connection: HttpURLConnection

        while (true) {
            connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "WatchBridge-Android")
            }
            val code = connection.responseCode
            if (code in 300..399 && redirects < 5) {
                val loc = connection.getHeaderField("Location")
                connection.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                urlStr = loc
                redirects++
                continue
            }
            if (code !in 200..299) {
                connection.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            break
        }

        try {
            val total = if (connection.contentLengthLong > 0) {
                connection.contentLengthLong
            } else {
                release.sizeBytes
            }
            var downloaded = 0L
            var lastPercent = -1

            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPercent) {
                                lastPercent = pct
                                onProgress(pct, downloaded, total)
                            }
                        }
                    }
                    output.flush()
                }
            }
            onProgress(100, downloaded, if (total > 0) total else downloaded)
            return outFile
        } finally {
            connection.disconnect()
        }
    }

    fun canRequestInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

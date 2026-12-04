package com.hatifpro.companion.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * In-app updates from the fixed GitHub release "android" (a pre-release, never "latest",
 * so the desktop updater never sees it). The build publishes there HatifPro-Companion.apk
 * and version.json {versionCode, versionName, size, sha256}.
 */
object Updater {
    private const val BASE = "https://github.com/benabdallah1981-creator/hatifpro-updates/releases/download/android/"
    const val DOWNLOAD_URL = BASE + "HatifPro-Companion.apk"
    private const val EVERY_MS = 6 * 3600 * 1000L

    class Info(val code: Long, val name: String, val size: Long, val sha256: String)

    /** Newer version found, or null. */
    var available by mutableStateOf<Info?>(null)
        private set
    /** 0..1 while downloading, null otherwise. */
    var progress by mutableStateOf<Float?>(null)
        private set

    fun installedCode(ctx: Context): Long = try {
        PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0))
    } catch (_: Exception) { 0 }

    /**
     * Reads version.json (at most every 6 hours unless [force]). Returns the newer version or null.
     * Throws on network errors only when [force] (manual check).
     */
    suspend fun check(ctx: Context, force: Boolean): Info? {
        val prefs = ctx.getSharedPreferences("hp_update", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("last", 0) < EVERY_MS) return available
        val info = try {
            val o = JSONObject(get(BASE + "version.json?t=$now"))
            Info(o.getLong("versionCode"), o.getString("versionName"), o.optLong("size"), o.optString("sha256"))
        } catch (e: Exception) {
            if (force) throw e
            return available
        }
        prefs.edit().putLong("last", now).apply()
        available = info.takeIf { it.code > installedCode(ctx) }
        return available
    }

    /** Android asks once to allow this app to install updates. */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (_: Exception) {}
    }

    /** Downloads (with progress), checks the SHA-256, then opens Android's installer. */
    suspend fun downloadAndInstall(ctx: Context, info: Info) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        val file = File(dir, "HatifPro-Companion.apk")
        if (!(file.exists() && sha256(file).equals(info.sha256, true))) {
            progress = 0f
            try {
                withContext(Dispatchers.IO) {
                    val c = URL(DOWNLOAD_URL + "?v=${info.code}").openConnection() as HttpURLConnection
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    try {
                        if (c.responseCode !in 200..299) throw ApiException(c.responseCode, "NETWORK")
                        val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
                        c.inputStream.use { input ->
                            file.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                var done = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    if (total > 0) progress = (done.toFloat() / total).coerceIn(0f, 1f)
                                }
                            }
                        }
                    } finally { c.disconnect() }
                }
            } catch (e: Exception) {
                file.delete()
                throw if (e is ApiException) e else ApiException(0, "NETWORK")
            } finally {
                progress = null
            }
            if (info.sha256.isNotBlank() && !sha256(file).equals(info.sha256, true)) {
                file.delete()
                throw ApiException(0, "UPDATE_CORRUPT")
            }
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        try {
            if (c.responseCode !in 200..299) throw ApiException(c.responseCode, "HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

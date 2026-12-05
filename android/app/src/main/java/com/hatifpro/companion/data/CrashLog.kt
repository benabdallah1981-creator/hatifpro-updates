package com.hatifpro.companion.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Crashes are written to a file on this phone only (nothing is sent anywhere).
 * The owner can share the file from Settings.
 */
object CrashLog {
    private const val MAX = 60_000
    private var file: File? = null
    private var version = ""

    fun install(ctx: Context) {
        file = File(ctx.filesDir, "crash.log")
        version = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { record(t.name, e) }
            previous?.uncaughtException(t, e)
        }
    }

    private fun record(thread: String, e: Throwable) {
        val f = file ?: return
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val entry = "=== " + ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME) +
            " | v$version | Android ${Build.VERSION.RELEASE} (${Build.MANUFACTURER} ${Build.MODEL}) | $thread\n" +
            sw.toString().take(12_000) + "\n"
        // Newest first, file kept small.
        val old = if (f.exists()) f.readText() else ""
        f.writeText((entry + old).take(MAX))
    }

    fun text(): String = file?.takeIf { it.exists() }?.readText().orEmpty()

    fun count(): Int = Regex("^=== ", RegexOption.MULTILINE).findAll(text()).count()

    fun clear() { file?.delete() }
}

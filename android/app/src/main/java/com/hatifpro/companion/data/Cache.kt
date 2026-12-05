package com.hatifpro.companion.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Connection state, shown as a banner: set by every request to the server. */
object Net {
    var offline by mutableStateOf(false)
        private set
    /** Time of the last successful answer from the server (epoch ms), kept across restarts. */
    var lastOnline by mutableLongStateOf(0L)
        private set
    private var prefs: android.content.SharedPreferences? = null

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("hp_net", Context.MODE_PRIVATE)
        lastOnline = prefs?.getLong("last", 0L) ?: 0L
    }

    fun ok() {
        offline = false
        val now = System.currentTimeMillis()
        // Saved at most once a minute.
        if (now - lastOnline > 60_000) prefs?.edit()?.putLong("last", now)?.apply()
        lastOnline = now
    }

    fun failed() { offline = true }
}

/**
 * Last answer of each read, kept on the phone so screens open at once and still show
 * something without internet. Never used for the checks that protect against double
 * recording: those always ask the server.
 */
object Cache {
    private var dir: File? = null
    private val mem = HashMap<String, List<JSONObject>>()

    fun init(ctx: Context) { dir = File(ctx.filesDir, "cache_v1").apply { mkdirs() } }

    private fun file(key: String): File? {
        val h = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return dir?.let { File(it, "$h.json") }
    }

    /** Cached rows for [key], from memory or disk; null if never saved. */
    fun peek(key: String): List<JSONObject>? = synchronized(mem) {
        mem[key] ?: runCatching {
            val f = file(key)?.takeIf { it.exists() } ?: return null
            val a = JSONArray(f.readText())
            List(a.length()) { a.getJSONObject(it) }
        }.getOrNull()?.also { mem[key] = it }
    }

    suspend fun put(key: String, rows: List<JSONObject>) {
        synchronized(mem) { mem[key] = rows }
        withContext(Dispatchers.IO) { runCatching { file(key)?.writeText(JSONArray(rows).toString()) } }
    }

    suspend fun putText(key: String, text: String) = put(key, listOf(JSONObject().put("v", text)))
    fun peekText(key: String): String? = peek(key)?.firstOrNull()?.optString("v")

    /** On sign-out or a change of shop: another account must not see this data. */
    fun clear() {
        synchronized(mem) { mem.clear() }
        dir?.listFiles()?.forEach { it.delete() }
    }
}

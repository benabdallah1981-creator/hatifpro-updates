package com.hatifpro.companion.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(val status: Int, message: String) : Exception(message)

/**
 * Minimal Supabase client (GoTrue auth + PostgREST + RPC) talking to the same
 * project the Hatif Pro desktop app uses in cloud mode. No third-party SDK:
 * plain HttpURLConnection + org.json keeps the APK small.
 */
class Supabase(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("hp_cloud", Context.MODE_PRIVATE)
    private val refreshLock = Mutex()

    val baseUrl: String get() = normalizeUrl(prefs.getString("url", "") ?: "")
    val apiKey: String get() = prefs.getString("key", "") ?: ""
    val email: String get() = prefs.getString("email", "") ?: ""
    val userId: String get() = prefs.getString("uid", "") ?: ""
    val isConfigured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank()
    val isSignedIn: Boolean get() = !secret("refresh").isNullOrBlank()

    init { migratePlainTokens() }

    // Session tokens are stored encrypted (SecureBox); "s_" keys hold the sealed values.
    private fun secret(name: String): String? = prefs.getString("s_$name", null)?.let { SecureBox.open(it) }

    /** Older versions kept the tokens in plain text: seal them once, then drop the plain copies. */
    private fun migratePlainTokens() {
        val access = prefs.getString("access", null)
        val refresh = prefs.getString("refresh", null)
        if (access == null && refresh == null) return
        val e = prefs.edit().remove("access").remove("refresh")
        val sa = access?.let { SecureBox.seal(it) }
        val sr = refresh?.let { SecureBox.seal(it) }
        if (sr != null) {
            sa?.let { e.putString("s_access", it) }
            e.putString("s_refresh", sr)
        } else {
            // Cannot encrypt on this phone: sign in again rather than keep tokens in clear.
            e.remove("exp").remove("uid")
        }
        e.commit()
    }

    fun configure(url: String, key: String) {
        val clean = normalizeUrl(url)
        prefs.edit().putString("url", clean).putString("key", key.trim()).apply()
    }

    fun forgetProject() {
        prefs.edit().clear().apply()
    }

    suspend fun signIn(email: String, password: String) {
        val body = JSONObject().put("email", email.trim()).put("password", password)
        val res = raw("POST", "$baseUrl/auth/v1/token?grant_type=password", body.toString(), token = null)
        saveSession(JSONObject(res), email.trim())
    }

    fun signOut() {
        Cache.clear()
        prefs.edit().remove("access").remove("refresh").remove("s_access").remove("s_refresh")
            .remove("exp").remove("uid").apply()
    }

    private fun saveSession(o: JSONObject, mail: String? = null) {
        val expiresIn = o.optLong("expires_in", 3600)
        val sa = SecureBox.seal(o.getString("access_token"))
        val sr = SecureBox.seal(o.getString("refresh_token"))
        if (sa == null || sr == null) throw ApiException(0, "SECURE_STORAGE")
        val e = prefs.edit()
            .putString("s_access", sa)
            .putString("s_refresh", sr)
            .putLong("exp", System.currentTimeMillis() / 1000 + expiresIn)
        o.optJSONObject("user")?.optString("id")?.let { e.putString("uid", it) }
        if (mail != null) e.putString("email", mail)
        e.apply()
    }

    private suspend fun accessToken(force: Boolean = false): String {
        refreshLock.withLock {
            val now = System.currentTimeMillis() / 1000
            val exp = prefs.getLong("exp", 0)
            val current = secret("access")
            if (!force && current != null && exp - 60 > now) return current
            val refresh = secret("refresh")
                ?: throw ApiException(401, "SESSION_EXPIRED")
            try {
                val res = raw(
                    "POST", "$baseUrl/auth/v1/token?grant_type=refresh_token",
                    JSONObject().put("refresh_token", refresh).toString(), token = null
                )
                saveSession(JSONObject(res))
            } catch (e: ApiException) {
                if (e.status in 400..499) {
                    signOut()
                    throw ApiException(401, "SESSION_EXPIRED")
                }
                throw e
            }
            return secret("access") ?: throw ApiException(401, "SESSION_EXPIRED")
        }
    }

    /** Authenticated request; refreshes the token once on 401. */
    private suspend fun authed(method: String, path: String, body: String? = null, prefer: String? = null): String {
        val url = "$baseUrl$path"
        return try {
            raw(method, url, body, accessToken(), prefer)
        } catch (e: ApiException) {
            if (e.status == 401) raw(method, url, body, accessToken(force = true), prefer) else throw e
        }
    }

    private suspend fun raw(
        method: String, url: String, body: String?, token: String?, prefer: String? = null
    ): String = withContext(Dispatchers.IO) {
        val c = (URL(url).openConnection() as HttpURLConnection)
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", apiKey)
            c.setRequestProperty("Authorization", "Bearer ${token ?: apiKey}")
            c.setRequestProperty("Accept", "application/json")
            if (prefer != null) c.setRequestProperty("Prefer", prefer)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            Net.ok()
            if (code !in 200..299) throw ApiException(code, errorMessage(text, code))
            text
        } catch (e: IOException) {
            Net.failed()
            throw ApiException(0, "NETWORK")
        } finally {
            c.disconnect()
        }
    }

    private fun errorMessage(text: String, code: Int): String = try {
        val o = JSONObject(text)
        listOf("error_description", "msg", "message", "error")
            .firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() } } ?: "HTTP $code"
    } catch (_: Exception) {
        if (text.isNotBlank()) text.take(200) else "HTTP $code"
    }

    // ---------- PostgREST helpers ----------

    /** GET /rest/v1/{table}?{query}, paging through results in blocks of 1000 like the desktop app. */
    suspend fun select(table: String, query: String = "select=*", max: Int = Int.MAX_VALUE): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        val page = 1000
        var offset = 0
        while (true) {
            val lim = minOf(page, max - out.size)
            val arr = JSONArray(authed("GET", "/rest/v1/$table?$query&limit=$lim&offset=$offset"))
            for (i in 0 until arr.length()) out.add(arr.getJSONObject(i))
            if (arr.length() < lim || out.size >= max) break
            offset += lim
        }
        return out
    }

    /**
     * Like [select], and the answer is kept on the phone. Without a connection the last kept
     * answer is returned instead (if there is one). For screens only, never for safety checks.
     */
    suspend fun selectCached(table: String, query: String = "select=*", max: Int = Int.MAX_VALUE): List<JSONObject> {
        val key = cacheKey(table, query, max)
        return try {
            select(table, query, max).also { Cache.put(key, it) }
        } catch (e: ApiException) {
            if (e.status == 0) Cache.peek(key) ?: throw e else throw e
        }
    }

    fun cached(table: String, query: String = "select=*", max: Int = Int.MAX_VALUE): List<JSONObject>? =
        Cache.peek(cacheKey(table, query, max))

    private fun cacheKey(table: String, query: String, max: Int) = "$baseUrl|$userId|$table?$query#$max"

    suspend fun single(table: String, query: String): JSONObject? = select(table, query, max = 1).firstOrNull()

    suspend fun update(table: String, id: String, patch: JSONObject) {
        authed("PATCH", "/rest/v1/$table?id=eq.${enc(id)}", patch.toString(), prefer = "return=minimal")
    }

    /** PATCH only if [filter] still matches (e.g. "status=eq.ready"); returns how many rows changed. */
    suspend fun updateIf(table: String, id: String, filter: String, patch: JSONObject): Int {
        val res = authed("PATCH", "/rest/v1/$table?id=eq.${enc(id)}&$filter", patch.toString(), prefer = "return=representation")
        return try { org.json.JSONArray(res).length() } catch (_: Exception) { 0 }
    }

    /** POST and return the saved row (with its id), like the desktop's insert().select().single(). */
    suspend fun insertReturning(table: String, row: JSONObject): JSONObject {
        val res = authed("POST", "/rest/v1/$table", row.toString(), prefer = "return=representation")
        return org.json.JSONArray(res).getJSONObject(0)
    }

    suspend fun insert(table: String, row: JSONObject) {
        authed("POST", "/rest/v1/$table", row.toString(), prefer = "return=minimal")
    }

    suspend fun delete(table: String, id: String) {
        authed("DELETE", "/rest/v1/$table?id=eq.${enc(id)}", prefer = "return=minimal")
    }

    suspend fun rpc(fn: String, args: JSONObject): String = authed("POST", "/rest/v1/rpc/$fn", args.toString())

    companion object {
        /**
         * Keep only scheme + host: users often paste ".../rest/v1/" or a dashboard link,
         * which makes Supabase answer "Invalid path specified in request URL".
         */
        fun normalizeUrl(input: String): String {
            val t = input.trim()
            if (t.isEmpty()) return ""
            Regex("supabase\\.com/dashboard/project/([a-z0-9]+)").find(t)?.let {
                return "https://${it.groupValues[1]}.supabase.co"
            }
            val withScheme = if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
            return try {
                val u = java.net.URL(withScheme)
                val port = if (u.port != -1) ":${u.port}" else ""
                if (u.host.isNullOrBlank()) "" else "${u.protocol}://${u.host}$port"
            } catch (_: Exception) {
                t.trimEnd('/')
            }
        }

        fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
    }
}

package com.hatifpro.companion.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/** One line of a sale waiting to be sent. */
data class QLine(val productId: String, val name: String, val qty: Double, val unitPrice: Double)

/**
 * A sale made without a connection. [since]/[known] are the duplicate-protection snapshot:
 * once set, the sender first checks whether the server already has this sale.
 */
data class QueuedSale(
    val id: String, val project: String, val at: Long,
    val customerId: String?, val customerName: String?,
    val discount: Double, val paid: Double, val total: Double, val method: String,
    val lines: List<QLine>,
    val since: Instant? = null, val known: Set<String>? = null,
    val error: String? = null,
) {
    val items: Map<String, Double> get() = lines.groupBy { it.productId }.mapValues { e -> e.value.sumOf { it.qty } }
}

/**
 * Sales waiting for the connection, kept on the phone (committed at once so a closed app
 * loses nothing). They are sent in order with the same create_sale call and checks as a
 * normal sale; the invoice gets its number when it reaches the server.
 */
object SaleQueue {
    val items = mutableStateListOf<QueuedSale>()
    var sending by mutableStateOf(false)
        private set
    private var prefs: SharedPreferences? = null
    private val lock = Mutex()

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("hp_queue", Context.MODE_PRIVATE)
        items.clear()
        runCatching {
            val a = JSONArray(prefs?.getString("items", "[]") ?: "[]")
            for (i in 0 until a.length()) items.add(fromJson(a.getJSONObject(i)))
        }
    }

    /** Items of the shop this phone is signed in to (a queue never goes to another shop). */
    fun of(project: String) = items.filter { it.project == project }

    fun add(q: QueuedSale) { items.add(q); save() }
    fun remove(id: String) { items.removeAll { it.id == id }; save() }
    private fun update(q: QueuedSale) {
        val i = items.indexOfFirst { it.id == q.id }
        if (i >= 0) { items[i] = q; save() }
    }

    fun newId() = UUID.randomUUID().toString()

    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(toJson(it)) }
        prefs?.edit()?.putString("items", a.toString())?.commit()
    }

    /**
     * Sends what is waiting, oldest first. Stops at the first connection problem; a sale the
     * server refuses (e.g. not enough stock) keeps its error and stays for the owner to decide.
     * Returns how many were sent.
     */
    suspend fun flush(repo: Repo): Int {
        if (!lock.tryLock()) return 0
        sending = true
        var sent = 0
        try {
            for (q0 in of(repo.sb.baseUrl).toList()) {
                if (q0.error != null) continue
                var q = q0
                try {
                    // 1) A previous attempt may already be on the server.
                    if (q.since != null && q.known != null) {
                        val found = repo.findSavedSale(q.since!!, q.known!!, q.customerId, q.total, q.items)
                        if (found != null) { remove(q.id); sent++; continue }
                    }
                    // 2) Note what exists, keep it with the sale, then send.
                    val since = Instant.now().minusSeconds(600)
                    val known = repo.saleIdsSince(since)
                    q = q.copy(since = since, known = known); update(q)
                    try {
                        repo.createSale(q.customerId, q.discount, q.paid, q.method, q.lines.map {
                            CartLine(Product(it.productId, it.name, "", "", "", "", "", "", 0.0, 0.0, 0.0, it.unitPrice, 0.0, false), it.qty, it.unitPrice)
                        })
                    } catch (e: ApiException) {
                        if (!isConnectionError(e)) throw e
                        // Lost again: was it saved anyway?
                        if (repo.findSavedSale(since, known, q.customerId, q.total, q.items) == null) throw e
                    }
                    remove(q.id); sent++
                } catch (e: ApiException) {
                    if (e.status == 0 || isConnectionError(e) || e.message == "SESSION_EXPIRED") break
                    update(q.copy(error = e.message ?: "?"))
                }
            }
        } catch (_: Exception) {
            // Network trouble while checking: try again later.
        } finally {
            sending = false
            lock.unlock()
        }
        return sent
    }

    /** Lets the owner send a refused sale again (after the stock was fixed on the desktop). */
    fun retry(id: String) { items.firstOrNull { it.id == id }?.let { update(it.copy(error = null)) } }

    private fun toJson(q: QueuedSale): JSONObject = JSONObject()
        .put("id", q.id).put("project", q.project).put("at", q.at)
        .put("customerId", q.customerId ?: "").put("customerName", q.customerName ?: "")
        .put("discount", q.discount).put("paid", q.paid).put("total", q.total).put("method", q.method)
        .put("lines", JSONArray().apply {
            q.lines.forEach { put(JSONObject().put("p", it.productId).put("n", it.name).put("q", it.qty).put("u", it.unitPrice)) }
        })
        .put("since", q.since?.toString() ?: "")
        .put("known", JSONArray(q.known?.toList() ?: emptyList<String>()))
        .put("hasKnown", q.known != null)
        .put("error", q.error ?: "")

    private fun fromJson(o: JSONObject): QueuedSale {
        val l = o.getJSONArray("lines")
        val k = o.optJSONArray("known")
        return QueuedSale(
            o.getString("id"), o.optString("project"), o.optLong("at"),
            o.optString("customerId").ifBlank { null }, o.optString("customerName").ifBlank { null },
            o.optDouble("discount", 0.0), o.optDouble("paid", 0.0), o.optDouble("total", 0.0), o.optString("method", "cash"),
            List(l.length()) { i -> l.getJSONObject(i).let { QLine(it.getString("p"), it.optString("n"), it.getDouble("q"), it.getDouble("u")) } },
            o.optString("since").ifBlank { null }?.let { Instant.parse(it) },
            if (o.optBoolean("hasKnown")) List(k?.length() ?: 0) { k!!.getString(it) }.toSet() else null,
            o.optString("error").ifBlank { null },
        )
    }
}

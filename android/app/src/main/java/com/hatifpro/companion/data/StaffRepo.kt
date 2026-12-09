package com.hatifpro.companion.data

import com.hatifpro.companion.ui.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * Cash box and workers on the server: the same tables and functions as the desktop v1.16.5
 * (cash_counts, cash_moves, rpc cash_count / cash_move; workers, worker_days, worker_pays).
 */

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
private fun JSONObject.sn(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
private fun JSONObject.d(k: String): Double = if (isNull(k)) 0.0 else optString(k).toDoubleOrNull() ?: 0.0
private fun JSONObject.dn(k: String): Double? = if (isNull(k) || !has(k)) null else optString(k).toDoubleOrNull()

private fun iso(i: Instant) = DateTimeFormatter.ISO_INSTANT.format(i)
private fun enc(v: String) = Supabase.enc(v)

/** Tables or functions missing on the server: the shop's desktop app is older than 1.16.5. */
private suspend fun <T> needsDesktop(block: suspend () -> T): T = try {
    block()
} catch (e: ApiException) {
    if (e.status == 404 || e.message.orEmpty().let { it.contains("Could not find", true) || it.contains("does not exist", true) })
        throw ApiException(0, "NEEDS_DESKTOP_UPDATE")
    throw e
}

private fun JSONObject.toCount() = CashCount(
    s("id"), s("created_at"), d("counted"), dn("expected"), dn("diff"), s("note"), s("created_by"),
)

private fun JSONObject.toMove() = CashMove(
    s("id"), s("created_at"), s("kind"), sn("ref_id"), d("amount"), s("note"), s("created_by"),
)

private fun JSONObject.toWorker() = Worker(
    s("id"), s("name"), s("phone"), s("job"), s("pay_type").ifBlank { "monthly" }, d("salary"),
    runCatching { LocalDate.parse(s("start_date").take(10)) }.getOrNull(),
    if (isNull("off_day") || s("off_day").isBlank()) null else s("off_day").toDoubleOrNull()?.toInt(),
    if (isNull("active")) true else optBoolean("active", true), s("notes"),
)

private fun JSONObject.toDay() = WorkerDay(s("id"), s("worker_id"), LocalDate.parse(s("day").take(10)), s("status"))

private fun JSONObject.toPay() = WorkerPay(
    s("id"), s("worker_id"), s("period"), s("kind"), d("amount"), s("method"), s("note"), s("created_at"),
)

class CashData(val counts: List<CashCount>, val moves: List<CashMove>, val names: Map<String, String>)

/** Result of a count: expected null = first count (starting point). */
data class CountResult(val expected: Double?, val counted: Double, val diff: Double?)

/** Snapshot kept between retries of one cash operation, so a retry never records it twice. */
class OnceGuard {
    var since: Instant? = null
    var known: Set<String>? = null
    var tried = false
}

// ---------------- Cash box ----------------

private fun cashCountsQ() = "select=*&order=created_at.asc"
private fun cashMovesQ() = "select=*&order=created_at.asc"

fun Repo.cachedCash(): CashData? {
    val c = sb.cached("cash_counts", cashCountsQ()) ?: return null
    val m = sb.cached("cash_moves", cashMovesQ()) ?: return null
    return CashData(c.map { it.toCount() }, m.map { it.toMove() }, emptyMap())
}

suspend fun Repo.cash(): CashData = needsDesktop {
    coroutineScope {
        val c = async { sb.selectCached("cash_counts", cashCountsQ()) }
        val m = async { sb.selectCached("cash_moves", cashMovesQ()) }
        // Who counted (the desktop shows the name next to each count); optional.
        val n = async {
            runCatching { sb.select("profiles", "select=*").associate { it.s("id") to it.s("full_name").ifBlank { it.s("email") } } }
                .getOrDefault(emptyMap())
        }
        CashData(c.await().map { it.toCount() }, m.await().map { it.toMove() }, n.await())
    }
}

/**
 * Runs [send] once: after a lost connection it looks for the row in [table] (created since
 * the snapshot and matching [same]) before reporting a failure.
 */
private suspend fun Repo.once(table: String, guard: OnceGuard, same: (JSONObject) -> Boolean, send: suspend () -> Unit): Boolean {
    val since = guard.since ?: Instant.now().minusSeconds(600).also { guard.since = it }
    val known = guard.known ?: sb.select(table, "select=id&created_at=gte.${enc(iso(since))}").map { it.s("id") }.toSet().also { guard.known = it }
    suspend fun found() = sb.select(table, "select=*&created_at=gte.${enc(iso(since))}").any { it.s("id") !in known && same(it) }
    if (guard.tried && savedAfterError { found() }) return false
    guard.tried = true
    try {
        send()
        return true
    } catch (e: ApiException) {
        if (!isConnectionError(e)) throw e
        if (savedAfterError { found() }) return false
        throw ApiException(0, "NOT_SAVED")
    }
}

private fun near(a: Double, b: Double) = Math.abs(a - b) < 0.005

/** Desktop rpc cash_count(p_counted, p_note). */
suspend fun Repo.cashCount(counted: Double, note: String, guard: OnceGuard): CountResult = needsDesktop {
    var res: CountResult? = null
    val fresh = once("cash_counts", guard, { near(it.d("counted"), counted) && it.s("note") == note }) {
        val txt = sb.rpc("cash_count", JSONObject().put("p_counted", counted).put("p_note", note.ifBlank { null } ?: JSONObject.NULL)).trim()
        val o = if (txt.startsWith("[")) org.json.JSONArray(txt).optJSONObject(0) ?: JSONObject() else if (txt.startsWith("{")) JSONObject(txt) else JSONObject()
        res = CountResult(o.dn("expected"), o.d("counted").takeIf { o.has("counted") } ?: counted, o.dn("diff"))
    }
    if (!fresh) {
        // Saved before the connection dropped: read it back.
        val row = sb.select("cash_counts", "select=*&order=created_at.desc", max = 1).firstOrNull()
        res = CountResult(row?.dn("expected"), row?.d("counted") ?: counted, row?.dn("diff"))
    }
    res!!
}

/** Desktop rpc cash_move(p_amount, p_note): positive = money added, negative = money taken. */
suspend fun Repo.cashMove(amount: Double, note: String, guard: OnceGuard) {
    needsDesktop {
        once("cash_moves", guard, { it.s("kind").startsWith("manual") && near(it.d("amount"), amount) && it.s("note") == note }) {
            sb.rpc("cash_move", JSONObject().put("p_amount", amount).put("p_note", note))
        }
    }
}

private suspend fun Repo.byIds(table: String, ids: Collection<String?>): Map<String, JSONObject> {
    val list = ids.filterNotNull().filter { it.isNotBlank() }.distinct()
    if (list.isEmpty()) return emptyMap()
    return runCatching {
        list.chunked(100).flatMap { sb.select(table, "select=*&id=in.(" + it.joinToString(",") + ")") }.associateBy { it.s("id") }
    }.getOrDefault(emptyMap())
}

/** Readable line for each move (by id), like the desktop: invoice number, customer name… */
/** Readable line of a cash move, and the invoice it belongs to (when it still exists). */
data class MoveDesc(val text: String, val saleId: String?)

/** Invoice of each move (by move id), for opening it from the cash box. */
private fun saleOf(m: CashMove, sales: Map<String, JSONObject>, pays: Map<String, JSONObject>): String? = when (m.kind) {
    "sales" -> m.refId?.takeIf { it in sales }
    "pay_customer" -> pays[m.refId]?.takeIf { it.s("ref_type") == "sale" }?.s("ref_id")?.takeIf { it in sales }
    else -> null
}

suspend fun Repo.describeMoves(moves: List<CashMove>): Map<String, MoveDesc> = coroutineScope {
    fun refs(vararg k: String) = moves.filter { it.kind in k }.map { it.refId }
    val sales0 = async { byIds("sales", refs("sales")) }
    val pays = async { byIds("payments", refs("pay_customer", "pay_supplier")) }
    val purch0 = async { byIds("purchases", refs("purchases")) }
    val exps = async { byIds("expenses", refs("expenses")) }
    val wpays = async { byIds("worker_pays", refs("worker_pays")) }
    val used = async { byIds("used_phones", refs("used_phones")) }
    val p = pays.await()
    val cust = async { byIds("customers", p.values.filter { it.s("party_type") == "customer" }.map { it.s("party_id") }) }
    val supp = async { byIds("suppliers", p.values.filter { it.s("party_type") == "supplier" }.map { it.s("party_id") }) }
    val sales = sales0.await() + byIds("sales", p.values.filter { it.s("ref_type") == "sale" }.map { it.s("ref_id") })
    val purch = purch0.await() + byIds("purchases", p.values.filter { it.s("ref_type") == "purchase" }.map { it.s("ref_id") })
    val wp = wpays.await()
    val workers = byIds("workers", wp.values.map { it.s("worker_id") })
    val c = cust.await(); val s = supp.await(); val e = exps.await(); val u = used.await()
    fun gone(t: String) = t + " (" + tr("محذوفة") + ")"
    fun no(o: JSONObject?) = o?.let { " N° " + it.s("number") } ?: ""
    moves.associate { m ->
        m.id to MoveDesc(when (m.kind) {
            "manual_in", "manual_out" ->
                tr(if (m.kind == "manual_in") "إدخال يدوي" else "إخراج يدوي") + (if (m.note.isNotBlank()) ": " + m.note else "")
            "sales" -> {
                val sale = sales[m.refId]
                val t = tr("فاتورة بيع") + no(sale)
                if (sale == null) gone(t) else if (m.amount < 0) "$t (" + tr("تعديل أو إرجاع") + ")" else t
            }
            "pay_customer", "pay_supplier" -> {
                val isC = m.kind == "pay_customer"
                val pay = p[m.refId]
                if (pay == null) gone(tr(if (isC) "دفعة من زبون" else "دفعة لمورد")) else {
                    val who = (if (isC) c else s)[pay.s("party_id")]?.let { " — " + it.s("name") } ?: ""
                    when (pay.s("ref_type")) {
                        "refund" -> tr(if (isC) "رد مال لزبون" else "استرجاع مال من مورد") + who
                        "sale" -> tr("فاتورة بيع") + no(sales[pay.s("ref_id")]) + who +
                            (if (if (isC) m.amount < 0 else m.amount > 0) " (" + tr("تعديل أو إرجاع") + ")" else "")
                        "repair" -> tr("صيانة") + who
                        "purchase" -> tr("شراء") + no(purch[pay.s("ref_id")]) + who
                        else -> tr(if (isC) "دفعة من زبون" else "دفعة لمورد") + who
                    }
                }
            }
            "purchases" -> purch[m.refId]?.let { tr("شراء") + no(it) } ?: gone(tr("شراء"))
            "expenses" -> e[m.refId]?.let { tr("مصروف") + ": " + it.s("category") + (if (it.s("notes").isNotBlank()) " — " + it.s("notes") else "") }
                ?: gone(tr("مصروف"))
            "worker_pays" -> wp[m.refId]?.let {
                tr(when (it.s("kind")) { "advance" -> "تسبيق"; "share" -> "دفع حصة الصيانة"; else -> "دفع الأجر" }) +
                    (workers[it.s("worker_id")]?.let { w -> ": " + w.s("name") } ?: "")
            } ?: gone(tr("أجور العمال"))
            "used_phones" -> {
                val ph = u[m.refId]
                tr("هاتف مستعمل") + (ph?.let { ": " + listOf(it.s("brand"), it.s("model")).filter { x -> x.isNotBlank() }.joinToString(" ") } ?: "") +
                    (if (m.amount > 0) " — " + tr("بيع") else "")
            }
            else -> tr("أخرى")
        }, saleOf(m, sales, p))
    }
}

// ---------------- Workers ----------------

class StaffData(
    val workers: List<Worker>, val days: List<WorkerDay>, val pays: List<WorkerPay>,
    val repairs: List<TechRepair>, val parts: Map<String, List<PartCost>>,
)

private fun JSONObject.toTechRepair() = TechRepair(
    s("id"), if (isNull("number")) null else optLong("number"), s("device"), sn("worker_id"), s("status"),
    dn("final_cost"), d("estimated_cost"), s("split").ifBlank { "half" }, dn("shop_share"), dn("tech_share"),
    sn("ready_at") ?: sn("delivered_at") ?: s("created_at"),
)

suspend fun Repo.staff(): StaffData = needsDesktop {
    coroutineScope {
        val w = async { sb.selectCached("workers", "select=*&order=name.asc") }
        val d = async { sb.selectCached("worker_days", "select=*&order=day.asc") }
        val p = async { sb.selectCached("worker_pays", "select=*&order=created_at.asc") }
        val r = async {
            runCatching { sb.selectCached("repairs", "select=*&worker_id=not.is.null&status=in.(ready,delivered)") }.getOrDefault(emptyList())
        }
        val reps = r.await().map { it.toTechRepair() }
        val parts = runCatching {
            reps.map { it.id }.chunked(100).flatMap { sb.selectCached("repair_parts", "select=*&repair_id=in.(" + it.joinToString(",") + ")") }
                .groupBy({ it.s("repair_id") }, { PartCost(it.d("qty"), it.d("unit_cost"), it.d("unit_price")) })
        }.getOrDefault(emptyMap())
        StaffData(w.await().map { it.toWorker() }, d.await().map { it.toDay() }, p.await().map { it.toPay() }, reps, parts)
    }
}

fun Repo.cachedStaff(): StaffData? {
    val w = sb.cached("workers", "select=*&order=name.asc") ?: return null
    val d = sb.cached("worker_days", "select=*&order=day.asc") ?: return null
    val p = sb.cached("worker_pays", "select=*&order=created_at.asc") ?: return null
    val r = sb.cached("repairs", "select=*&worker_id=not.is.null&status=in.(ready,delivered)").orEmpty().map { it.toTechRepair() }
    return StaffData(w.map { it.toWorker() }, d.map { it.toDay() }, p.map { it.toPay() }, r, emptyMap())
}

/** Active workers for the repair form (desktop rpc worker_names); empty when not available. */
suspend fun Repo.workerNames(): List<Pair<String, String>> = runCatching {
    org.json.JSONArray(sb.rpc("worker_names", JSONObject())).let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { it.s("id") to it.s("name") }.filter { it.first.isNotBlank() }
    }
}.getOrDefault(emptyList())

/** New worker or edit of [id] (desktop form fields). */
suspend fun Repo.saveWorker(id: String?, row: JSONObject) {
    needsDesktop {
        if (id != null) return@needsDesktop sb.update("workers", id, row)
        try {
            sb.insert("workers", row)
        } catch (e: ApiException) {
            if (!isConnectionError(e)) throw e
            val found = savedAfterError {
                sb.select("workers", "select=id&name=eq.${enc(row.optString("name"))}", max = 1).isNotEmpty()
            }
            if (!found) throw ApiException(0, "NOT_SAVED")
        }
    }
}

/** Deletes the worker; the server removes their attendance and payments with them. */
suspend fun Repo.deleteWorker(id: String) = needsDesktop { sb.delete("workers", id) }

/**
 * One tap on a calendar day: reads the day as it is now on the server, then stores the next
 * status (or none). Returns the days of this worker after the change.
 */
suspend fun Repo.toggleDay(w: Worker, day: LocalDate): List<WorkerDay> = needsDesktop {
    val q = "select=*&worker_id=eq.${enc(w.id)}&day=eq.$day"
    val rows = sb.select("worker_days", q).map { it.toDay() }
    val next = nextDayStatus(rows.firstOrNull()?.status, w.offDay != null && jsDay(day) == w.offDay)
    rows.forEach { sb.delete("worker_days", it.id) }
    if (next != null) {
        try {
            sb.insert("worker_days", JSONObject().put("worker_id", w.id).put("day", day.toString()).put("status", next))
        } catch (e: ApiException) {
            if (!isConnectionError(e)) throw e
            if (!savedAfterError { sb.select("worker_days", q).isNotEmpty() }) throw ApiException(0, "NOT_SAVED")
        }
    }
    sb.select("worker_days", "select=*&worker_id=eq.${enc(w.id)}&order=day.asc").map { it.toDay() }
}

/** Advance, salary or repair-share payment; method "cash" = from the drawer (shows in the cash box). */
suspend fun Repo.payWorker(w: Worker, period: String, kind: String, amount: Double, method: String, note: String, guard: OnceGuard) {
    needsDesktop {
        once("worker_pays", guard, {
            it.s("worker_id") == w.id && it.s("period") == period && it.s("kind") == kind && near(it.d("amount"), amount)
        }) {
            sb.insert(
                "worker_pays",
                JSONObject().put("worker_id", w.id).put("period", period).put("kind", kind).put("amount", amount)
                    .put("method", method).put("note", note.ifBlank { null } ?: JSONObject.NULL),
            )
        }
    }
}

suspend fun Repo.deleteWorkerPay(id: String) = needsDesktop { sb.delete("worker_pays", id) }

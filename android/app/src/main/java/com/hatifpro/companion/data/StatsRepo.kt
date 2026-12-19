package com.hatifpro.companion.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * Statistics on the server: the same tables as the desktop statistics page v1.16.5.
 * Every answer is kept on the phone, so the page also opens without a connection.
 */

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
private fun JSONObject.sn(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
private fun JSONObject.d(k: String): Double = if (isNull(k)) 0.0 else optString(k).toDoubleOrNull() ?: 0.0
private fun JSONObject.dn(k: String): Double? = if (isNull(k) || !has(k)) null else optString(k).toDoubleOrNull()
private fun JSONObject.at(k: String): Instant? = sn(k)?.let { runCatching { Instant.parse(normalizeIso(it)) }.getOrNull() }
private fun iso(i: Instant) = Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(i))

class StatsView(
    val report: StatsReport, val admin: Boolean, val from: LocalDate, val to: LocalDate,
    val products: Map<String, Product>, val customers: Map<String, Customer>,
)

/** The queries of one period (the same text each time, so the kept copy is found again). */
private class StatsQ(from: LocalDate, to: LocalDate, zone: ZoneId) {
    val fromI: Instant = from.atStartOfDay(zone).toInstant()
    val toI: Instant = to.plusDays(1).atStartOfDay(zone).toInstant()
    val prevI: Instant = fromI.minus(java.time.Duration.between(fromI, toI))
    val itemsFrom: Instant = minOf(prevI, LocalDate.now(zone).minusDays(60).atStartOfDay(zone).toInstant())
    val sales = "select=id,customer_id,total,discount,created_at&created_at=gte.${iso(prevI)}&created_at=lt.${iso(toI)}&order=created_at.asc"
    val items = "select=sale_id,product_id,name,qty,unit_price,unit_cost,created_at&created_at=gte.${iso(itemsFrom)}"
    val expenses = "select=amount,created_at&created_at=gte.${iso(fromI)}&created_at=lt.${iso(toI)}"
}

private const val PRODUCTS_Q = "select=*&order=name.asc"
private const val CUST_SALES_Q = "select=customer_id,total,created_at&customer_id=not.is.null"
private const val REPAIRS_Q = "select=*"
private const val PAYS_Q = "select=party_id,amount,created_at,ref_type,ref_id&party_type=eq.customer"
private const val USED_Q = "select=status,sold_at,sold_price,buy_price&status=eq.sold"
private const val PARTS_Q = "select=repair_id,qty,unit_cost,unit_price"

private fun JSONObject.toStSale() = StSale(s("id"), sn("customer_id"), d("total"), d("discount"), at("created_at") ?: Instant.EPOCH)
private fun JSONObject.toStItem() = StItem(
    s("sale_id"), sn("product_id"), s("name"), d("qty"), d("unit_price"), d("unit_cost"), at("created_at") ?: Instant.EPOCH,
)
private fun JSONObject.toStProduct() = StProduct(
    s("id"), s("name"), s("sku"), s("category"), d("qty"), d("cost_price"), optBoolean("is_service", false), at("created_at"),
)
private fun JSONObject.toStRepair() = StRepair(
    TechRepair(
        s("id"), if (isNull("number")) null else optLong("number"), s("device"), sn("worker_id"), s("status"),
        dn("final_cost"), d("estimated_cost"), s("split").ifBlank { "half" }, dn("shop_share"), dn("tech_share"),
        s("ready_at").ifBlank { s("delivered_at").ifBlank { s("created_at") } },
    ),
    sn("customer_id"), s("technician"), at("created_at") ?: Instant.EPOCH, at("ready_at"), at("delivered_at"),
)
private fun JSONObject.toStPay() = StPay(s("party_id"), d("amount"), at("created_at") ?: Instant.EPOCH, s("ref_type"), sn("ref_id"))

/**
 * Builds the page from one way of reading a table: [get] returns null when a table cannot be
 * read (kept copy missing). Optional tables (older desktop) count as empty.
 */
private suspend fun Repo.buildStats(
    from: LocalDate, to: LocalDate, admin: Boolean,
    customers: Map<String, Customer>,
    get: suspend (table: String, query: String, optional: Boolean) -> List<JSONObject>?,
): StatsView? = coroutineScope {
    val zone = ZoneId.systemDefault()
    val q = StatsQ(from, to, zone)
    val sales = async { get("sales", q.sales, false) }
    val items = async { get("sale_items", q.items, false) }
    val prods = async { get("products", PRODUCTS_Q, false) }
    val custSales = async { if (admin) get("sales", CUST_SALES_Q, false) else emptyList() }
    val repairs = async { if (admin) get("repairs", REPAIRS_Q, false) else emptyList() }
    val pays = async { if (admin) get("payments", PAYS_Q, false) else emptyList() }
    val exp = async { if (admin) get("expenses", q.expenses, true) else emptyList() }
    val used = async { if (admin) get("used_phones", USED_Q, true) else emptyList() }
    val parts = async { if (admin) get("repair_parts", PARTS_Q, true) else emptyList() }
    val prodRows = prods.await() ?: return@coroutineScope null
    val live = prodRows.filter { !it.optBoolean("archived", false) }
    val inp = StatsInput(
        sales.await()?.map { it.toStSale() } ?: return@coroutineScope null,
        items.await()?.map { it.toStItem() } ?: return@coroutineScope null,
        live.map { it.toStProduct() },
        custSales.await()?.map { it.toStSale() } ?: return@coroutineScope null,
        repairs.await()?.map { it.toStRepair() } ?: return@coroutineScope null,
        pays.await()?.map { it.toStPay() } ?: return@coroutineScope null,
        parts.await().orEmpty().groupBy({ it.s("repair_id") }, { PartCost(it.d("qty"), it.d("unit_cost"), it.d("unit_price")) }),
        exp.await().orEmpty().sumOf { it.d("amount") },
        used.await().orEmpty().map { StUsed(it.s("status"), it.at("sold_at"), it.d("sold_price"), it.d("buy_price")) },
    )
    StatsView(
        computeStats(inp, q.fromI, q.toI, Instant.now(), zone), admin, from, to,
        prodRows.map { it.toProduct() }.associateBy { it.id }, customers,
    )
}

/** The page as last read, shown at once (null when it was never opened for this period). */
fun Repo.cachedStats(from: LocalDate, to: LocalDate): StatsView? {
    val admin = cachedRole() == "admin"
    val customers = cachedCustomers() ?: return null
    return kotlinx.coroutines.runBlocking {
        buildStats(from, to, admin, customers) { t, q, optional -> sb.cached(t, q) ?: (if (optional) emptyList() else null) }
    }
}

suspend fun Repo.stats(from: LocalDate, to: LocalDate): StatsView {
    val admin = role() == "admin"
    val customers = customers()
    return buildStats(from, to, admin, customers) { t, q, optional ->
        if (optional) runCatching { sb.selectCached(t, q) }.getOrElse { e ->
            if (e.message == "SESSION_EXPIRED") throw e
            sb.cached(t, q) ?: emptyList()
        } else sb.selectCached(t, q)
    }!!
}

package com.hatifpro.companion.data

import com.hatifpro.companion.ui.bidi
import com.hatifpro.companion.ui.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- Models (columns as used by the Hatif Pro desktop app) ----------

data class Shop(
    val id: String, val name: String, val phone: String, val currency: String,
    /** Desktop settings that let a seller (not only the admin) edit / delete invoices. */
    val sellerCanEditSales: Boolean = false, val sellerCanDeleteSales: Boolean = false,
)

data class Customer(
    val id: String, val name: String, val phone: String,
    val creditLimit: Double = 0.0, val archived: Boolean = false,
)

/** One line of the phone cart; same shape the desktop POS sends to create_sale. */
data class CartLine(val product: Product, val qty: Double, val unitPrice: Double)

/** Snapshot kept between retries of one payment, so a retry never records it twice. */
class PayGuard {
    var state: Pair<Instant, Set<String>>? = null
    var tried = false
}

/** Connection lost, or a gateway error after which the server may still have saved the request. */
fun isConnectionError(e: ApiException) = e.status == 0 || e.status in 502..504

data class SaleResult(val id: String?, val number: Long?)

/** One statement line, built exactly like the desktop's customer "كشف الحساب". */
data class StmtRow(
    val date: String, val k: Int, val label: String,
    val debit: Double, val credit: Double, val saleId: String?, val running: Double,
)

data class SaleItem(val name: String, val qty: Double, val unitPrice: Double)

/** Items and discount of one sale, for printing under its statement line. */
data class SaleLines(val items: List<SaleItem>, val discount: Double)
data class SaleDetail(
    val number: Long, val date: String, val subtotal: Double, val discount: Double,
    val total: Double, val paid: Double, val method: String, val items: List<SaleItem>,
)

/** One invoice of the sales history. */
data class SaleRow(
    val id: String, val number: Long, val createdAt: String, val customerId: String?,
    val subtotal: Double, val discount: Double, val total: Double, val paid: Double, val method: String,
)

/** One stored line of an invoice, with what update_sale needs to send it back. */
data class SaleLine(
    val productId: String?, val name: String, val qty: Double, val unitPrice: Double, val unitCost: Double?,
)

data class SalesPage(
    val sales: List<SaleRow>, val lines: Map<String, List<SaleLine>>, val customers: Map<String, Customer>,
)

/** A sale with its lines, as read just before editing (also used to detect changes made elsewhere). */
data class SaleFull(val sale: SaleRow, val lines: List<SaleLine>)

val METHOD_LABEL get() = mapOf("cash" to tr("نقدًا"), "ccp" to tr("CCP / بريدي موب"), "card" to tr("بطاقة"), "transfer" to tr("تحويل بنكي"))

data class Product(
    val id: String, val name: String, val category: String, val brand: String, val model: String,
    val barcode: String, val sku: String, val location: String,
    val qty: Double, val minQty: Double, val cost: Double, val price: Double, val price2: Double,
    val isService: Boolean,
    val compat: String = "", val notes: String = "",
) {
    val low: Boolean get() = !isService && qty <= minQty
}

data class Repair(
    val id: String, val number: Long, val customerId: String?, val device: String, val imei: String,
    val issue: String, val condition: String, val accessories: String, val passcode: String,
    val technician: String, val notes: String, val status: String,
    val estimatedCost: Double, val finalCost: Double, val warrantyDays: Int,
    val createdAt: String, val readyAt: String?, val deliveredAt: String?,
    /** Desktop 1.16.5: the device could not be repaired (status now, or kept after delivery). */
    val unrepaired: Boolean = false,
)

data class RepairPart(val name: String, val qty: Double, val unitPrice: Double)

data class CustomerInfo(
    val id: String, val name: String, val phone: String, val address: String, val notes: String, val creditLimit: Double,
)

/** repairOnly: a customer with only repairs and nothing owed (hidden from the debts list unless searched). */
data class Balance(val id: String, val name: String, val phone: String, val balance: Double, val repairOnly: Boolean = false)

data class DaySales(val day: LocalDate, val total: Double)

data class Dashboard(
    val salesTotal: Double, val cashToday: Double, val salesCount: Int, val salesProfit: Double,
    val repairsProfit: Double, val deliveredCount: Int, val usedProfit: Double, val expenses: Double,
    val openRepairs: Int, val readyRepairs: Int, val lowStock: Int, val customersDebt: Double,
    val week: List<DaySales>,
    /** Details behind the total profit (shown when the card is tapped). */
    val repairLines: List<ProfitLine> = emptyList(),
    val usedLines: List<ProfitLine> = emptyList(),
    val expenseLines: List<ProfitLine> = emptyList(),
) {
    /** Desktop statistics "الربح الصافي": sales + repairs (shop share) + used phones − expenses. */
    val totalProfit: Double get() = salesProfit + repairsProfit + usedProfit - expenses
}

data class ProfitLine(val label: String, val amount: Double)

val REPAIR_STATUSES = listOf("received", "diagnosing", "waiting_parts", "in_repair", "ready", "unrepairable", "delivered", "cancelled")

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
private fun JSONObject.sn(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
private fun JSONObject.d(k: String): Double = if (isNull(k)) 0.0 else optString(k).toDoubleOrNull() ?: 0.0

internal fun JSONObject.toProduct() = Product(
    id = s("id"), name = s("name"), category = s("category"), brand = s("brand"), model = s("model"),
    barcode = s("barcode"), sku = s("sku"), location = s("location"),
    qty = d("qty"), minQty = d("min_qty"), cost = d("cost_price"), price = d("sell_price"),
    price2 = d("sell_price2"), isService = optBoolean("is_service", false),
    compat = s("compat"), notes = s("notes"),
)

private fun JSONObject.toSaleRow() = SaleRow(
    id = s("id"), number = optLong("number", 0), createdAt = s("created_at"), customerId = sn("customer_id"),
    subtotal = d("subtotal"), discount = d("discount"), total = d("total"), paid = d("paid"), method = s("method"),
)

private fun JSONObject.toSaleLine() = SaleLine(
    productId = sn("product_id"), name = s("name"), qty = d("qty"), unitPrice = d("unit_price"),
    unitCost = if (isNull("unit_cost")) null else d("unit_cost"),
)

private fun JSONObject.toRepair() = Repair(
    id = s("id"), number = optLong("number", 0), customerId = sn("customer_id"), device = s("device"),
    imei = s("imei"), issue = s("issue"), condition = s("condition"), accessories = s("accessories"),
    passcode = s("passcode"), technician = s("technician"), notes = s("notes"), status = s("status"),
    estimatedCost = d("estimated_cost"), finalCost = d("final_cost"), warrantyDays = optInt("warranty_days", 0),
    createdAt = s("created_at"), readyAt = sn("ready_at"), deliveredAt = sn("delivered_at"),
    unrepaired = s("status") == "unrepairable" || optBoolean("unrepaired", false),
)

/** Domain queries; mirrors what the desktop app reads/writes so both stay consistent. */
class Repo(val sb: Supabase) {
    private val zone: ZoneId = ZoneId.systemDefault()

    private fun startOf(day: LocalDate): String =
        DateTimeFormatter.ISO_INSTANT.format(day.atStartOfDay(zone).toInstant())

    fun dayOf(iso: String): LocalDate? = try {
        OffsetDateTime.parse(normalizeIso(iso)).atZoneSameInstant(zone).toLocalDate()
    } catch (_: Exception) { null }

    suspend fun shop(): Shop? = sb.selectCached("shops", "select=*", 1).firstOrNull()?.toShop()

    // ---------- Copies kept on the phone, shown at once while the fresh data loads ----------
    fun cachedShop(): Shop? = sb.cached("shops", "select=*", 1)?.firstOrNull()?.toShop()
    fun cachedProducts(): List<Product>? =
        sb.cached("products", "select=*&order=name.asc")?.filter { !it.optBoolean("archived", false) }?.map { it.toProduct() }
    fun cachedCustomers(): Map<String, Customer>? = sb.cached("customers", "select=*&order=name.asc")?.let { toCustomers(it) }
    fun cachedRepairs(filter: String): List<Repair>? = sb.cached("repairs", repairsQuery(filter), repairsMax(filter))?.map { it.toRepair() }
    fun cachedBalances(kind: String): List<Balance>? {
        val (view, table) = balanceTables(kind)
        val bal = sb.cached(view, balanceQuery(kind)) ?: return null
        val people = sb.cached(table, "select=*") ?: return null
        val kinds = if (kind == "supplier") null else
            sb.cached("repairs", REPAIR_CUST_Q)?.let { rep -> sb.cached("sales", SALE_CUST_Q)?.let { idsOf(rep) to idsOf(it) } }
        return toBalances(kind, bal, people, kinds)
    }
    fun cachedDashboard(): Dashboard? = Cache.peekText("dashboard|${sb.baseUrl}|${sb.userId}")?.let { runCatching { dashboardFromJson(JSONObject(it)) }.getOrNull() }

    private fun JSONObject.toShop() = Shop(
        s("id"), s("name"), s("phone"), s("currency").ifBlank { "دج" },
        sellerCanEditSales = optBoolean("seller_can_edit_sales", false),
        sellerCanDeleteSales = optBoolean("seller_can_delete_sales", false),
    )

    /** Small request to learn whether the server can be reached (updates the offline banner). */
    suspend fun ping() { sb.select("shops", "select=id", 1) }

    fun cachedRole(): String? = sb.cached("profiles", "select=*&id=eq.${Supabase.enc(sb.userId)}", 1)?.firstOrNull()?.s("role")?.ifBlank { null }

    /** "admin" or "seller" (desktop roles). */
    suspend fun role(): String =
        sb.selectCached("profiles", "select=*&id=eq.${Supabase.enc(sb.userId)}", 1).firstOrNull()?.s("role")?.ifBlank { null } ?: "seller"

    /** Current customer balances (positive = owes us), for the credit-limit check. */
    suspend fun customerBalances(): Map<String, Double> =
        sb.selectCached("customer_balances", "select=*").associate { it.s("id") to it.d("balance") }

    /**
     * Same call as the desktop POS: rpc create_sale(p) — the server checks stock, decrements it,
     * writes sale_items with cost, and records the customer payment.
     */
    // ---------- Protection against double recording ----------
    // When the connection drops after the server saved something but before the answer
    // reached the phone, the phone must not send it again. Before sending we note which
    // matching rows already exist; after a connection error we look for a new one.

    /** Ids of sales created since [since] (taken just before sending a sale). */
    suspend fun saleIdsSince(since: Instant): Set<String> =
        sb.select("sales", "select=id&created_at=gte.${Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(since))}")
            .map { it.s("id") }.toSet()

    /**
     * A sale created after the snapshot [known] with the same customer, total and items, or null.
     * Items are compared as product → quantity.
     */
    suspend fun findSavedSale(
        since: Instant, known: Set<String>, customerId: String?, total: Double, items: Map<String, Double>,
    ): SaleResult? {
        val q = "select=*&created_at=gte.${Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(since))}" +
            (if (customerId != null) "&customer_id=eq.${Supabase.enc(customerId)}" else "&customer_id=is.null")
        val cands = sb.select("sales", q).filter { it.s("id") !in known && Math.abs(it.d("total") - total) < 0.01 }
        for (c in cands) {
            val its = sb.select("sale_items", "select=*&sale_id=eq.${Supabase.enc(c.s("id"))}")
            val got = its.groupBy { it.s("product_id") }.mapValues { e -> e.value.sumOf { it.d("qty") } }
            if (sameItems(got, items)) {
                return SaleResult(c.s("id"), if (c.isNull("number")) null else c.optLong("number"))
            }
        }
        return null
    }

    /** Ids of this customer's payments created since [since]. */
    suspend fun paymentIdsSince(customerId: String, since: Instant): Set<String> =
        sb.select(
            "payments",
            "select=id&party_type=eq.customer&party_id=eq.${Supabase.enc(customerId)}" +
                "&created_at=gte.${Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(since))}",
        ).map { it.s("id") }.toSet()

    /** True if a payment of [amount] for this customer appeared after the snapshot [known]. */
    suspend fun paymentSaved(customerId: String, amount: Double, since: Instant, known: Set<String>): Boolean =
        sb.select(
            "payments",
            "select=*&party_type=eq.customer&party_id=eq.${Supabase.enc(customerId)}" +
                "&created_at=gte.${Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(since))}",
        ).any { it.s("id") !in known && Math.abs(it.d("amount") - amount) < 0.01 }

    /**
     * Inserts a payment once: on a connection error it checks whether the server saved it
     * before reporting a failure. [guard] keeps the snapshot between retries of the same dialog.
     */
    suspend fun paymentOnce(customerId: String, amount: Double, guard: PayGuard, insert: suspend () -> Unit) {
        val g = guard.state ?: run {
            val since = Instant.now().minusSeconds(600)
            (since to paymentIdsSince(customerId, since)).also { guard.state = it }
        }
        if (guard.tried && paymentSaved(customerId, amount, g.first, g.second)) return
        guard.tried = true
        try {
            insert()
        } catch (e: ApiException) {
            if (!isConnectionError(e)) throw e
            if (savedAfterError { paymentSaved(customerId, amount, g.first, g.second) }) return
            throw ApiException(0, "NOT_SAVED")
        }
    }

    /** After a connection error: true if found, false if surely not saved, throws CHECK_FAILED if unknown. */
    suspend fun savedAfterError(check: suspend () -> Boolean): Boolean =
        try { check() } catch (_: Exception) { throw ApiException(0, "CHECK_FAILED") }

    suspend fun createSale(
        customerId: String?, discount: Double, paid: Double, method: String, lines: List<CartLine>,
    ): SaleResult {
        val items = JSONArray()
        lines.forEach {
            items.put(JSONObject().put("product_id", it.product.id).put("qty", it.qty).put("unit_price", it.unitPrice))
        }
        val p = JSONObject()
            .put("customer_id", customerId ?: JSONObject.NULL)
            .put("discount", discount)
            .put("paid", paid)
            .put("method", method)
            .put("note", JSONObject.NULL)
            .put("items", items)
        val res = sb.rpc("create_sale", JSONObject().put("p", p)).trim()
        return try {
            val o = if (res.startsWith("[")) JSONArray(res).getJSONObject(0) else JSONObject(res)
            SaleResult(o.sn("id"), if (o.has("number") && !o.isNull("number")) o.optLong("number") else null)
        } catch (_: Exception) {
            SaleResult(res.trim('"').takeIf { it.length in 30..40 }, null)
        }
    }

    /** Desktop behaviour: money paid above the sale total goes to the customer's old debt. */
    suspend fun extraPayment(customerId: String, amount: Double, method: String, sale: SaleResult) =
        paymentOnce(customerId, amount, PayGuard()) { extraPaymentRaw(customerId, amount, method, sale) }

    private suspend fun extraPaymentRaw(customerId: String, amount: Double, method: String, sale: SaleResult) {
        val row = JSONObject()
            .put("party_type", "customer").put("party_id", customerId)
            .put("amount", amount).put("method", method).put("ref_type", "manual")
            .put("note", "دفعة من الدين السابق" + (sale.number?.let { " — N° $it" } ?: ""))
        sale.id?.let { row.put("ref_id", it) }
        sb.insert("payments", row)
    }

    /**
     * Customer payment exactly as the desktop "إضافة دفعة (Versement)" saves it.
     * amount > 0: the customer paid (debt goes down); amount < 0: added to the debt.
     */
    suspend fun customerPayment(customerId: String, amount: Double, method: String, note: String?, guard: PayGuard = PayGuard()) =
        paymentOnce(customerId, amount, guard) { customerPaymentRaw(customerId, amount, method, note) }

    private suspend fun customerPaymentRaw(customerId: String, amount: Double, method: String, note: String?) {
        val row = JSONObject()
            .put("party_type", "customer").put("party_id", customerId)
            .put("amount", amount).put("method", method).put("ref_type", "manual")
            .put("note", note?.trim()?.ifBlank { null } ?: JSONObject.NULL)
        sb.insert("payments", row)
    }

    /**
     * Desktop formula: sales (debit total) + delivered repairs (debit final_cost, at delivered_at)
     * + customer payments (positive = credit, negative = debit), sorted by date (debits first on ties),
     * with a running balance.
     */
    suspend fun customerStatement(customerId: String): List<StmtRow> = coroutineScope {
        val id = Supabase.enc(customerId)
        val sales = async { sb.selectCached("sales", "select=*&customer_id=eq.$id&order=created_at.asc") }
        val repairs = async { sb.selectCached("repairs", "select=*&customer_id=eq.$id&status=eq.delivered") }
        val pays = async { sb.selectCached("payments", "select=*&party_id=eq.$id&party_type=eq.customer&order=created_at.asc") }
        data class Raw(val date: String, val k: Int, val label: String, val debit: Double, val credit: Double, val saleId: String?)
        val raw = ArrayList<Raw>()
        sales.await().forEach {
            raw.add(Raw(it.s("created_at"), 0, tr("فاتورة بيع N° {0}", it.optLong("number")), it.d("total"), 0.0, it.s("id")))
        }
        repairs.await().forEach {
            val date = it.sn("delivered_at") ?: it.s("created_at")
            raw.add(Raw(date, 0, tr("صيانة N° {0} — {1}", it.optLong("number"), it.s("device")), it.d("final_cost"), 0.0, null))
        }
        pays.await().forEach {
            val a = it.d("amount")
            val m = METHOD_LABEL[it.s("method")] ?: it.s("method")
            val note = it.s("note").let { n -> if (n.isNotBlank()) " — ${bidi(n)}" else "" }
            val label = (if (a < 0) tr("دفعة بالسالب (إضافة للدين)") else tr("دفعة مستلمة")) + " ($m)$note"
            raw.add(Raw(it.s("created_at"), 1, label, if (a < 0) -a else 0.0, if (a > 0) a else 0.0, null))
        }
        val sorted = raw.sortedWith(compareBy<Raw>({ epoch(it.date) }, { it.k }))
        var run = 0.0
        sorted.map { r ->
            run += r.debit - r.credit
            StmtRow(r.date, r.k, r.label, r.debit, r.credit, r.saleId, run)
        }
    }

    fun epoch(iso: String): Long = try {
        OffsetDateTime.parse(normalizeIso(iso)).toInstant().toEpochMilli()
    } catch (_: Exception) { 0L }

    /** Items (and discount) of many sales at once, chunked to keep URLs short. */
    suspend fun saleLinesFor(saleIds: List<String>): Map<String, SaleLines> {
        if (saleIds.isEmpty()) return emptyMap()
        val items = HashMap<String, MutableList<SaleItem>>()
        val discounts = HashMap<String, Double>()
        saleIds.distinct().chunked(80).forEach { chunk ->
            val inList = chunk.joinToString(",")
            sb.select("sale_items", "select=*&sale_id=in.($inList)").forEach {
                items.getOrPut(it.s("sale_id")) { ArrayList() }.add(SaleItem(it.s("name"), it.d("qty"), it.d("unit_price")))
            }
            sb.select("sales", "select=*&id=in.($inList)").forEach { discounts[it.s("id")] = it.d("discount") }
        }
        return saleIds.associateWith { SaleLines(items[it].orEmpty(), discounts[it] ?: 0.0) }
    }

    suspend fun saleDetail(saleId: String): SaleDetail? = coroutineScope {
        val id = Supabase.enc(saleId)
        val sale = async { sb.single("sales", "select=*&id=eq.$id") }
        val items = async { sb.select("sale_items", "select=*&sale_id=eq.$id") }
        sale.await()?.let { s ->
            SaleDetail(
                s.optLong("number"), s.s("created_at"), s.d("subtotal"), s.d("discount"), s.d("total"), s.d("paid"),
                METHOD_LABEL[s.s("method")] ?: s.s("method"),
                items.await().map { SaleItem(it.s("name"), it.d("qty"), it.d("unit_price")) },
            )
        }
    }

    suspend fun profileName(): String? =
        sb.selectCached("profiles", "select=*&id=eq.${Supabase.enc(sb.userId)}", 1).firstOrNull()?.s("full_name")

    /**
     * New customer, same fields as the desktop form (name required; credit limit only when > 0).
     * After a lost connection it looks the customer up instead of adding a second one.
     */
    suspend fun addCustomer(name: String, phone: String, address: String, notes: String, creditLimit: Double?): Customer {
        val row = JSONObject()
            .put("name", name.trim())
            .put("phone", phone.trim())
            .put("address", address.trim())
            .put("notes", notes.trim())
            .put("credit_limit", creditLimit?.takeIf { it > 0 } ?: JSONObject.NULL)
        val o = try {
            sb.insertReturning("customers", row)
        } catch (e: ApiException) {
            if (!isConnectionError(e)) throw e
            val found = savedAfterError2 {
                sb.select(
                    "customers",
                    "select=*&name=eq.${Supabase.enc(name.trim())}&phone=eq.${Supabase.enc(phone.trim())}",
                    max = 1,
                ).firstOrNull()
            }
            found ?: throw ApiException(0, "NOT_SAVED")
        }
        return Customer(o.s("id"), o.s("name"), o.s("phone"), creditLimit = o.d("credit_limit"))
    }

    private suspend fun <T> savedAfterError2(check: suspend () -> T): T =
        try { check() } catch (_: Exception) { throw ApiException(0, "CHECK_FAILED") }

    // ---------- Sales history (same RPCs as the desktop "المبيعات" page) ----------

    /** Sales created from [from] (inclusive) to [to] (exclusive), newest first (lines are loaded apart). */
    suspend fun salesBetween(from: LocalDate, to: LocalDate): SalesPage = coroutineScope {
        val range = "created_at=gte.${Supabase.enc(startOf(from))}&created_at=lt.${Supabase.enc(startOf(to))}"
        val sales = async { sb.selectCached("sales", "select=*&$range&order=created_at.desc").map { it.toSaleRow() } }
        val cust = async { customers() }
        SalesPage(sales.await(), emptyMap(), cust.await())
    }

    /** Lines of many invoices, for product search and profit in the sales history. */
    suspend fun linesOf(saleIds: List<String>): Map<String, List<SaleLine>> =
        saleIds.filter { it.isNotBlank() }.chunked(80).flatMap { chunk ->
            sb.selectCached("sale_items", "select=*&sale_id=in.(" + chunk.joinToString(",") + ")")
        }.groupBy({ it.s("sale_id") }, { it.toSaleLine() })

    suspend fun saleFull(id: String): SaleFull? = coroutineScope {
        val e = Supabase.enc(id)
        val sale = async { sb.single("sales", "select=*&id=eq.$e") }
        val items = async { sb.select("sale_items", "select=*&sale_id=eq.$e") }
        sale.await()?.let { SaleFull(it.toSaleRow(), items.await().map { l -> l.toSaleLine() }) }
    }

    /**
     * Desktop rpc update_sale(p_id, p): the server puts the old lines back in stock, takes the
     * new ones out and fixes the customer's payment; number and date stay the same.
     * Refused with SALE_CHANGED if the invoice no longer matches [before] (edited elsewhere meanwhile).
     */
    suspend fun updateSale(before: SaleFull, customerId: String?, discount: Double, paid: Double, method: String, lines: List<SaleLine>) {
        val now = saleFull(before.sale.id) ?: throw ApiException(0, "SALE_GONE")
        if (!sameSale(before, now)) throw ApiException(0, "SALE_CHANGED")
        val items = JSONArray()
        lines.forEach { l ->
            val o = JSONObject()
                .put("product_id", l.productId ?: JSONObject.NULL)
                .put("name", l.name).put("qty", l.qty).put("unit_price", l.unitPrice)
            l.unitCost?.let { o.put("unit_cost", it) }
            items.put(o)
        }
        val p = JSONObject()
            .put("customer_id", customerId ?: JSONObject.NULL)
            .put("discount", discount).put("paid", paid).put("method", method)
            .put("items", items)
        sb.rpc("update_sale", JSONObject().put("p_id", before.sale.id).put("p", p))
    }

    /** Desktop rpc delete_sale(p_id, p_restock): removes the invoice and its payment. */
    suspend fun deleteSale(before: SaleFull, restock: Boolean) {
        val now = saleFull(before.sale.id) ?: return // already deleted elsewhere
        if (!sameSale(before, now)) throw ApiException(0, "SALE_CHANGED")
        sb.rpc("delete_sale", JSONObject().put("p_id", before.sale.id).put("p_restock", restock))
    }

    // ---------- Products (same fields and checks as the desktop product form) ----------

    fun nextSku(all: List<Product>): String = com.hatifpro.companion.data.nextSku(all.map { it.sku })

    /** All products, archived included, for the duplicate check (the desktop checks them all). */
    suspend fun allProducts(): List<Product> = sb.select("products", "select=*").map { it.toProduct() }

    /**
     * New product, or edit of [before]. On edit the quantity is not sent (as on the desktop:
     * stock changes go through sales, purchases and stock-taking), and the save is refused with
     * PRODUCT_CHANGED if someone changed the product since it was opened.
     */
    suspend fun saveProduct(before: Product?, row: JSONObject): Product {
        if (before == null) {
            val o = try {
                sb.insertReturning("products", row)
            } catch (e: ApiException) {
                if (!isConnectionError(e)) throw e
                savedAfterError2 {
                    sb.select("products", "select=*&name=eq.${Supabase.enc(row.optString("name"))}", max = 1).firstOrNull()
                } ?: throw ApiException(0, "NOT_SAVED")
            }
            return o.toProduct()
        }
        val now = sb.single("products", "select=*&id=eq.${Supabase.enc(before.id)}")?.toProduct()
            ?: throw ApiException(0, "PRODUCT_GONE")
        if (productChanged(before, now)) throw ApiException(0, "PRODUCT_CHANGED")
        row.remove("qty")
        sb.update("products", before.id, row)
        return (sb.single("products", "select=*&id=eq.${Supabase.enc(before.id)}") ?: throw ApiException(0, "PRODUCT_GONE")).toProduct()
    }

    suspend fun customer(id: String): Customer? =
        sb.single("customers", "select=*&id=eq.${Supabase.enc(id)}")?.let {
            Customer(it.s("id"), it.s("name"), it.s("phone"), creditLimit = it.d("credit_limit"), archived = it.optBoolean("archived", false))
        }

    /** Every field of one customer, for the details and edit form. */
    suspend fun customerInfo(id: String): CustomerInfo? =
        sb.selectCached("customers", "select=*&id=eq.${Supabase.enc(id)}", 1).firstOrNull()?.let {
            CustomerInfo(it.s("id"), it.s("name"), it.s("phone"), it.s("address"), it.s("notes"), it.d("credit_limit"))
        }

    /**
     * Same fields as the desktop customer form. The credit limit is sent only by the admin
     * (null leaves it as it is). Writing the same values twice is harmless, so a retry is safe.
     */
    suspend fun updateCustomer(id: String, name: String, phone: String, address: String, notes: String, creditLimit: Double?, setLimit: Boolean): CustomerInfo {
        val row = JSONObject()
            .put("name", name.trim()).put("phone", phone.trim())
            .put("address", address.trim()).put("notes", notes.trim())
        if (setLimit) row.put("credit_limit", creditLimit?.takeIf { it > 0 } ?: JSONObject.NULL)
        sb.update("customers", id, row)
        return customerInfo(id) ?: throw ApiException(0, "NOT_SAVED")
    }

    suspend fun customers(): Map<String, Customer> = toCustomers(sb.selectCached("customers", "select=*&order=name.asc"))

    private fun toCustomers(rows: List<JSONObject>): Map<String, Customer> = rows.associate {
        it.s("id") to Customer(
            it.s("id"), it.s("name"), it.s("phone"),
            creditLimit = it.d("credit_limit"), archived = it.optBoolean("archived", false),
        )
    }

    suspend fun products(): List<Product> =
        sb.selectCached("products", "select=*&order=name.asc").filter { !it.optBoolean("archived", false) }.map { it.toProduct() }

    /** Current state of the given products (archived ones included, so they can be reported). */
    suspend fun productsByIds(ids: List<String>): Map<String, Pair<Product, Boolean>> =
        ids.filter { it.isNotBlank() }.distinct().chunked(100).flatMap { chunk ->
            sb.select("products", "select=*&id=in.(" + chunk.joinToString(",") + ")")
        }.associate { it.s("id") to (it.toProduct() to it.optBoolean("archived", false)) }

    /** Fresh figures; without a connection, the last ones kept on the phone. */
    suspend fun dashboard(): Dashboard {
        val key = "dashboard|${sb.baseUrl}|${sb.userId}"
        return try {
            dashboardLive().also { Cache.putText(key, dashboardToJson(it).toString()) }
        } catch (e: ApiException) {
            if (e.status == 0) cachedDashboard() ?: throw e else throw e
        }
    }

    private fun dashboardToJson(d: Dashboard): JSONObject = JSONObject()
        .put("salesTotal", d.salesTotal).put("cashToday", d.cashToday).put("salesCount", d.salesCount)
        .put("salesProfit", d.salesProfit).put("repairsProfit", d.repairsProfit).put("deliveredCount", d.deliveredCount)
        .put("usedProfit", d.usedProfit).put("expenses", d.expenses).put("openRepairs", d.openRepairs)
        .put("readyRepairs", d.readyRepairs).put("lowStock", d.lowStock).put("customersDebt", d.customersDebt)
        .put("week", JSONArray().apply { d.week.forEach { put(JSONObject().put("day", it.day.toString()).put("total", it.total)) } })
        .put("repairLines", linesJson(d.repairLines)).put("usedLines", linesJson(d.usedLines)).put("expenseLines", linesJson(d.expenseLines))

    private fun linesJson(l: List<ProfitLine>) = JSONArray().apply { l.forEach { put(JSONObject().put("l", it.label).put("a", it.amount)) } }
    private fun linesOf(a: JSONArray?): List<ProfitLine> =
        if (a == null) emptyList() else List(a.length()) { a.getJSONObject(it).let { o -> ProfitLine(o.optString("l"), o.optDouble("a", 0.0)) } }

    private fun dashboardFromJson(o: JSONObject): Dashboard {
        val w = o.getJSONArray("week")
        return Dashboard(
            o.getDouble("salesTotal"), o.getDouble("cashToday"), o.getInt("salesCount"), o.getDouble("salesProfit"),
            o.getDouble("repairsProfit"), o.getInt("deliveredCount"), o.getDouble("usedProfit"), o.getDouble("expenses"),
            o.getInt("openRepairs"), o.getInt("readyRepairs"), o.getInt("lowStock"), o.getDouble("customersDebt"),
            List(w.length()) { DaySales(LocalDate.parse(w.getJSONObject(it).getString("day")), w.getJSONObject(it).getDouble("total")) },
            linesOf(o.optJSONArray("repairLines")), linesOf(o.optJSONArray("usedLines")), linesOf(o.optJSONArray("expenseLines")),
        )
    }

    private suspend fun dashboardLive(): Dashboard = coroutineScope {
        val today = LocalDate.now(zone)
        val from = Supabase.enc(startOf(today))
        val weekFrom = today.minusDays(6)
        val sales = async { sb.select("sales", "select=*&created_at=gte.${Supabase.enc(startOf(weekFrom))}") }
        val delivered = async { sb.select("repairs", "select=*&status=eq.delivered&delivered_at=gte.$from") }
        val expenses = async { sb.select("expenses", "select=*&created_at=gte.$from") }
        val open = async { sb.select("repairs", "select=*&status=not.in.(delivered,cancelled)") }
        val prods = async { sb.select("products", "select=*") }
        val debts = async { sb.select("customer_balances", "select=*&balance=gt.0") }
        val pays = async { sb.select("payments", "select=*&party_type=eq.customer&created_at=gte.$from") }
        // Optional tables (the desktop also ignores them when missing).
        val used = async {
            runCatching { sb.select("used_phones", "select=*&status=eq.sold&sold_at=gte.$from") }.getOrDefault(emptyList())
        }

        val allSales = sales.await()
        val todaySales = allSales.filter { dayOf(it.s("created_at")) == today }
        val ids = todaySales.map { it.s("id") }.filter { it.isNotBlank() }
        val items = ids.chunked(100).flatMap { chunk ->
            sb.select("sale_items", "select=*&sale_id=in.(" + chunk.joinToString(",") + ")")
        }
        val itemProfit = items.sumOf { it.d("qty") * (it.d("unit_price") - it.d("unit_cost")) }
        val byDay = allSales.groupBy { dayOf(it.s("created_at")) }
        val openList = open.await()
        val todayPays = pays.await()
        val repairs = paidRepairsToday(today, delivered.await(), todayPays)
        val usedList = used.await()
        val expList = expenses.await()

        Dashboard(
            salesTotal = todaySales.sumOf { it.d("total") },
            // Desktop "cash today": walk-in sales paid + every customer payment of the day (negative ones subtract).
            cashToday = todaySales.filter { it.s("customer_id").isBlank() }.sumOf { it.d("paid") } +
                todayPays.sumOf { it.d("amount") },
            salesCount = todaySales.size,
            salesProfit = itemProfit - todaySales.sumOf { it.d("discount") },
            // Desktop 1.16.5: the shop's share (after the technician's) of repairs delivered and paid today.
            repairsProfit = repairs.sumOf { it.amount },
            deliveredCount = repairs.size,
            usedProfit = usedList.sumOf { it.d("sold_price") - it.d("buy_price") },
            expenses = expList.sumOf { it.d("amount") },
            openRepairs = openList.size,
            readyRepairs = openList.count { it.s("status") == "ready" },
            lowStock = prods.await().count {
                !it.optBoolean("is_service", false) && !it.optBoolean("archived", false) && it.d("qty") <= it.d("min_qty")
            },
            customersDebt = debts.await().sumOf { it.d("balance") },
            week = (0..6).map { i ->
                val d = weekFrom.plusDays(i.toLong())
                DaySales(d, byDay[d].orEmpty().sumOf { it.d("total") })
            },
            repairLines = repairs,
            usedLines = usedList.map {
                ProfitLine(listOf(it.s("brand"), it.s("model")).filter { x -> x.isNotBlank() }.joinToString(" ").ifBlank { "—" }, it.d("sold_price") - it.d("buy_price"))
            },
            expenseLines = expList.map {
                ProfitLine(it.s("category").ifBlank { "—" } + (if (it.s("notes").isNotBlank()) " — " + it.s("notes") else ""), it.d("amount"))
            },
        )
    }

    private fun instant(iso: String): Instant? = runCatching { Instant.parse(normalizeIso(iso)) }.getOrNull()

    private suspend fun inIds(table: String, select: String, col: String, ids: List<String>, extra: String = ""): List<JSONObject> =
        ids.filter { it.isNotBlank() }.distinct().chunked(100).flatMap { sb.select(table, "select=$select&$col=in.(" + it.joinToString(",") + ")$extra") }

    /**
     * Desktop statistics: delivered repairs whose payment was completed today, each with the
     * shop's share. Candidates: delivered today, or belonging to a customer who paid today.
     */
    private suspend fun paidRepairsToday(today: LocalDate, deliveredToday: List<JSONObject>, todayPays: List<JSONObject>): List<ProfitLine> {
        val payers = todayPays.map { it.s("party_id") }
        val older = runCatching { inIds("repairs", "*", "customer_id", payers, "&status=eq.delivered") }.getOrDefault(emptyList())
        val cands = (deliveredToday + older).distinctBy { it.s("id") }
        if (cands.isEmpty()) return emptyList()
        val ids = cands.map { it.s("id") }
        val custs = cands.map { it.s("customer_id") }
        val repPays = inIds("payments", "*", "ref_id", ids, "&ref_type=eq.repair").groupBy { it.s("ref_id") }
        val parts = runCatching { inIds("repair_parts", "*", "repair_id", ids) }.getOrDefault(emptyList())
            .groupBy({ it.s("repair_id") }, { PartCost(it.d("qty"), it.d("unit_cost"), it.d("unit_price")) })
        // Each customer's whole account: sales and delivered repairs (+), payments (−).
        val ledger = HashMap<String, MutableList<LedgerEv>>()
        fun add(c: String, at: String, v: Double) { instant(at)?.let { ledger.getOrPut(c) { ArrayList() }.add(LedgerEv(it, v)) } }
        inIds("sales", "customer_id,total,created_at", "customer_id", custs).forEach { add(it.s("customer_id"), it.s("created_at"), it.d("total")) }
        inIds("repairs", "customer_id,final_cost,delivered_at,created_at", "customer_id", custs, "&status=eq.delivered")
            .forEach { add(it.s("customer_id"), it.sn("delivered_at") ?: it.s("created_at"), it.d("final_cost")) }
        inIds("payments", "party_id,amount,created_at", "party_id", custs, "&party_type=eq.customer")
            .forEach { add(it.s("party_id"), it.s("created_at"), -it.d("amount")) }
        return cands.mapNotNull { r ->
            val id = r.s("id")
            val delivered = instant(r.sn("delivered_at") ?: r.s("created_at")) ?: return@mapNotNull null
            val own = repPays[id].orEmpty().mapNotNull { p -> instant(p.s("created_at"))?.let { LedgerEv(it, p.d("amount")) } }
            val at = repairSettledAt(r.d("final_cost"), delivered, own, ledger[r.s("customer_id")].orEmpty()) ?: return@mapNotNull null
            if (at.atZone(zone).toLocalDate() != today) return@mapNotNull null
            val t = TechRepair(
                id, if (r.isNull("number")) null else r.optLong("number"), r.s("device"), r.sn("worker_id"), "delivered",
                if (r.isNull("final_cost")) null else r.d("final_cost"), r.d("estimated_cost"), r.s("split").ifBlank { "half" },
                if (r.isNull("shop_share") || !r.has("shop_share")) null else r.d("shop_share"),
                if (r.isNull("tech_share") || !r.has("tech_share")) null else r.d("tech_share"), "",
            )
            ProfitLine((t.number?.let { "N° $it — " } ?: "") + t.device, repairShopShare(t, parts[id].orEmpty()))
        }
    }

    /** filter: "open" | "ready" | "all" */
    suspend fun repairs(filter: String): List<Repair> =
        sb.selectCached("repairs", repairsQuery(filter), repairsMax(filter)).map { it.toRepair() }

    private fun repairsQuery(filter: String) = "select=*&order=created_at.desc" + when (filter) {
        "open" -> "&status=not.in.(delivered,cancelled)"
        "ready" -> "&status=eq.ready"
        "unrep" -> "&status=eq.unrepairable"
        else -> ""
    }
    private fun repairsMax(filter: String) = if (filter == "all") 500 else Int.MAX_VALUE

    /** Technician names already used, for suggestions in the intake form. */
    suspend fun technicians(): List<String> =
        sb.selectCached("repairs", "select=technician&order=created_at.desc", max = 500)
            .map { it.s("technician").trim() }.filter { it.isNotEmpty() }.distinct()

    /**
     * New repair exactly as the desktop "استلام جهاز" saves it: the repair with status "received",
     * then the deposit as a customer payment linked to it, then the customer is un-archived.
     * After a lost connection it looks for the repair instead of adding it twice.
     */
    suspend fun addRepair(row: JSONObject, deposit: Double, customer: Customer): Pair<Repair, Exception?> {
        val since = Instant.now().minusSeconds(600)
        val sinceQ = "created_at=gte.${Supabase.enc(DateTimeFormatter.ISO_INSTANT.format(since))}"
        val custQ = "customer_id=eq.${Supabase.enc(customer.id)}"
        val known = sb.select("repairs", "select=id&$sinceQ&$custQ").map { it.s("id") }.toSet()
        row.put("customer_id", customer.id).put("status", "received")
        val saved = try {
            sb.insertReturning("repairs", row)
        } catch (e: ApiException) {
            if (!isConnectionError(e)) throw e
            savedAfterError2 {
                sb.select("repairs", "select=*&$sinceQ&$custQ").firstOrNull {
                    it.s("id") !in known && it.s("device") == row.optString("device") && it.s("issue") == row.optString("issue")
                }
            } ?: throw ApiException(0, "NOT_SAVED")
        }
        val r = saved.toRepair()
        // The repair is saved at this point: a deposit problem is reported, not thrown.
        var depositError: Exception? = null
        if (deposit > 0) try {
            val guard = PayGuard()
            paymentOnce(customer.id, deposit, guard) {
                sb.insert(
                    "payments",
                    JSONObject().put("party_type", "customer").put("party_id", customer.id)
                        .put("amount", deposit).put("method", "cash")
                        .put("ref_type", "repair").put("ref_id", r.id).put("note", "عربون"),
                )
            }
        } catch (e: Exception) { depositError = e }
        if (customer.archived) runCatching { sb.update("customers", customer.id, JSONObject().put("archived", false)) }
        return r to depositError
    }

    suspend fun repair(id: String): Repair? =
        sb.selectCached("repairs", "select=*&id=eq.${Supabase.enc(id)}", 1).firstOrNull()?.toRepair()

    suspend fun repairParts(id: String): List<RepairPart> =
        sb.selectCached("repair_parts", "select=*&repair_id=eq.${Supabase.enc(id)}").map {
            RepairPart(it.s("name"), it.d("qty"), it.d("unit_price"))
        }

    suspend fun repairDeposits(id: String): Double =
        sb.selectCached("payments", "select=*&ref_type=eq.repair&ref_id=eq.${Supabase.enc(id)}").sumOf { it.d("amount") }

    /** Same patch the desktop sends: status (+ ready_at the first time it becomes ready). */
    /**
     * Changes the status only if it is still the one this phone showed. Returns null when saved,
     * or the status found in the database when it was changed elsewhere in the meantime.
     */
    suspend fun setRepairStatus(r: Repair, status: String): String? {
        val p = JSONObject().put("status", status)
        if (status == "ready" && r.readyAt == null) p.put("ready_at", DateTimeFormatter.ISO_INSTANT.format(Instant.now()))
        val n = try {
            sb.updateIf("repairs", r.id, "status=eq.${Supabase.enc(r.status)}", p)
        } catch (e: ApiException) {
            // A desktop older than 1.16.5 does not know «لا يمكن إصلاحه» (status check of the table).
            if (status == "unrepairable" && e.message.orEmpty().let { it.contains("status_check") || it.contains("check constraint") })
                throw ApiException(0, "NEEDS_DESKTOP_UPDATE")
            throw e
        }
        if (n > 0) return null
        return sb.single("repairs", "select=*&id=eq.${Supabase.enc(r.id)}")?.s("status") ?: ""
    }

    suspend fun deliverRepair(id: String, finalCost: Double, paid: Double, method: String) {
        sb.rpc(
            "deliver_repair",
            JSONObject().put("p_repair", id).put("p_final", finalCost).put("p_paid", paid).put("p_method", method)
        )
        // As the desktop after a delivery; the delivery itself is already saved, so a failure here is ignored.
        runCatching {
            sb.single("repairs", "select=customer_id&id=eq.${Supabase.enc(id)}")?.sn("customer_id")?.let { autoArchiveCustomer(it) }
        }
    }

    /**
     * Desktop App.autoArchiveCustomer: hides a repair customer once nothing is owed either way,
     * no device of theirs is still in the shop, and they never bought anything.
     * Taking in a new device shows them again (addRepair).
     */
    private suspend fun autoArchiveCustomer(id: String) = coroutineScope {
        val e = Supabase.enc(id)
        val bal = async { sb.select("customer_balances", "select=*&id=eq.$e", 1).firstOrNull()?.d("balance") ?: 0.0 }
        val open = async { sb.select("repairs", "select=id&customer_id=eq.$e&status=not.in.(delivered,cancelled)", 1) }
        val sales = async { sb.select("sales", "select=id&customer_id=eq.$e", 1) }
        if (Math.abs(bal.await()) <= 0.009 && open.await().isEmpty() && sales.await().isEmpty())
            sb.update("customers", id, JSONObject().put("archived", true))
    }

    /** kind: "customer" | "supplier"; positive balance = they owe / we owe. */
    suspend fun balances(kind: String): List<Balance> = coroutineScope {
        val (view, table) = balanceTables(kind)
        val bal = async { sb.selectCached(view, balanceQuery(kind)) }
        val people = async { sb.selectCached(table, "select=*") }
        // Who came for repairs and who bought: only the customer ids. Without them nobody is hidden.
        val kinds = if (kind == "supplier") null else async {
            runCatching {
                coroutineScope {
                    val rep = async { sb.selectCached("repairs", REPAIR_CUST_Q) }
                    val sal = async { sb.selectCached("sales", SALE_CUST_Q) }
                    idsOf(rep.await()) to idsOf(sal.await())
                }
            }.getOrNull()
        }
        toBalances(kind, bal.await(), people.await(), kinds?.await())
    }

    private fun idsOf(rows: List<JSONObject>): Set<String> = rows.mapNotNull { it.sn("customer_id") }.toSet()

    private fun balanceTables(kind: String) =
        if (kind == "supplier") "supplier_balances" to "suppliers" else "customer_balances" to "customers"

    /** Customers: every balance (all customers are listed). Suppliers: only those we owe. */
    private fun balanceQuery(kind: String) = if (kind == "supplier") "select=*&balance=gt.0" else "select=*"

    private fun toBalances(
        kind: String, bal: List<JSONObject>, people: List<JSONObject>, kinds: Pair<Set<String>, Set<String>>? = null,
    ): List<Balance> {
        if (kind != "supplier") {
            // Every customer that is not archived, even with nothing owed; biggest debts first.
            val b = bal.associate { it.s("id") to it.d("balance") }
            return people.filter { !it.optBoolean("archived", false) }
                .map {
                    val id = it.s("id")
                    val v = b[id] ?: 0.0
                    val repairOnly = kinds != null && Math.abs(v) <= 0.009 && id in kinds.first && id !in kinds.second
                    Balance(id, it.s("name").ifBlank { "—" }, it.s("phone"), v, repairOnly)
                }
                .sortedWith(compareByDescending<Balance> { it.balance }.thenBy { it.name.lowercase() })
        }
        val p = people.associateBy { it.s("id") }
        return bal.map {
            val who = p[it.s("id")]
            Balance(it.s("id"), who?.s("name") ?: "—", who?.s("phone") ?: "", it.d("balance"))
        }.filter { it.balance > 0.009 }.sortedByDescending { it.balance }
    }

    companion object {
        private const val REPAIR_CUST_Q = "select=customer_id&customer_id=not.is.null"
        private const val SALE_CUST_Q = "select=customer_id&customer_id=not.is.null"
        fun normalizeIso(s: String): String = com.hatifpro.companion.data.normalizeIso(s)
    }
}

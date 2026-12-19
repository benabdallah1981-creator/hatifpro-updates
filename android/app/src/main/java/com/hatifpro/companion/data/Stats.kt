package com.hatifpro.companion.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * Statistics (الإحصائيات): the same calculations as the desktop app v1.16.5 (views/stats.js),
 * with no Android dependency so the unit tests check them.
 */

data class StSale(val id: String, val customerId: String?, val total: Double, val discount: Double, val at: Instant)
data class StItem(
    val saleId: String, val productId: String?, val name: String, val qty: Double,
    val unitPrice: Double, val unitCost: Double, val at: Instant,
)
data class StProduct(
    val id: String, val name: String, val sku: String, val category: String, val qty: Double,
    val cost: Double, val isService: Boolean, val createdAt: Instant?,
)
data class StRepair(
    val t: TechRepair, val customerId: String?, val technician: String,
    val createdAt: Instant, val readyAt: Instant?, val deliveredAt: Instant?,
)
data class StPay(val partyId: String, val amount: Double, val at: Instant, val refType: String, val refId: String?)
data class StUsed(val status: String, val soldAt: Instant?, val soldPrice: Double, val buyPrice: Double)

/** Everything read from the server. Lists the user may not see are simply empty. */
class StatsInput(
    val sales: List<StSale>,          // the period and the previous one
    val items: List<StItem>,          // since min(previous start, 60 days ago)
    val products: List<StProduct>,
    val customerSales: List<StSale>,  // all sales with a customer (debt trend), admin
    val repairs: List<StRepair>,      // admin
    val pays: List<StPay>,            // customer payments, admin
    val parts: Map<String, List<PartCost>>, // admin
    val expenses: Double,             // in the period, admin
    val used: List<StUsed>,           // admin
)

data class Bucket(val key: String, val short: String, val label: String, var sales: Double = 0.0, var profit: Double = 0.0, var count: Int = 0)
data class ProdStat(val id: String?, val name: String, val cat: String, var qty: Double = 0.0, var rev: Double = 0.0, var prof: Double = 0.0)
data class CatStat(val cat: String, val qty: Double, val rev: Double, val prof: Double)
data class Forecast(val p: StProduct, val rate: Double, val days: Double)
data class Stagnant(val p: StProduct, val value: Double)
data class TopCustomer(val id: String, val rev: Double, val n: Int)
data class PendingRepair(val r: StRepair, val shop: Double, val parts: Double, val due: Double)
data class TechStat(val name: String, val n: Int, val share: Double)

class StatsReport(
    val revenue: Double, val prevRevenue: Double,
    val count: Int, val prevCount: Int,
    val profit: Double, val prevProfit: Double,
    val avgTicket: Double, val prevAvgTicket: Double,
    val itemsQty: Double,
    val zeroCost: Int,
    val buckets: List<Bucket>, val bucketKind: String, // "hour" | "day" | "month"
    val best: Bucket?,
    val byWeekday: List<Double>, // 0 = Sunday … 6 = Saturday
    val byHour: List<Double>,    // 24 values
    val hourFrom: Int, val hourTo: Int,
    val products: List<ProdStat>,
    val topQty: List<ProdStat>, val topProfit: List<ProdStat>,
    val categories: List<CatStat>,
    val services: List<ProdStat>, val servicesRev: Double, val servicesProfit: Double,
    val stagnant: List<Stagnant>, val stagnantValue: Double,
    val forecast: List<Forecast>,
    val topCustomers: List<TopCustomer>, val walkIn: Double,
    val debtStart: Double, val debtEnd: Double,
    val repairProfit: Double, val repairsDone: List<Pair<StRepair, Double>>,
    val pendingOpen: List<PendingRepair>, val pendingUnpaid: List<PendingRepair>,
    val techs: List<TechStat>,
    val usedProfit: Double, val usedCount: Int,
    val expenses: Double,
) {
    val netProfit: Double get() = profit + repairProfit + usedProfit - expenses
    val margin: Int? get() = if (revenue > 0) Math.round(profit / revenue * 100).toInt() else null
}

/** Desktop: round((a − b) / |b| × 100), null when there is nothing to compare with. */
fun pctChange(a: Double, b: Double): Int? = if (b == 0.0) null else Math.round((a - b) / Math.abs(b) * 100).toInt()

private val OPEN_STATUSES = listOf("received", "diagnosing", "waiting_parts", "in_repair", "ready")

/** Sales profit: Σ (price − cost) × qty − Σ discount. */
fun salesProfit(items: List<StItem>, sales: List<StSale>): Double =
    items.sumOf { (it.unitPrice - it.unitCost) * it.qty } - sales.sumOf { it.discount }

/**
 * [from] inclusive, [to] exclusive. A seller's input simply has no repairs, payments or expenses.
 */
fun computeStats(inp: StatsInput, from: Instant, to: Instant, now: Instant, zone: ZoneId): StatsReport {
    val span = Duration.between(from, to)
    val prevFrom = from.minus(span)
    fun inP(i: Instant?) = i != null && !i.isBefore(from) && i.isBefore(to)
    fun inPrev(i: Instant) = !i.isBefore(prevFrom) && i.isBefore(from)

    val sales = inp.sales.filter { inP(it.at) }.sortedBy { it.at }
    val prevSales = inp.sales.filter { inPrev(it.at) }
    val items = inp.items.filter { inP(it.at) }
    val prevItems = inp.items.filter { inPrev(it.at) }

    val revenue = sales.sumOf { it.total }
    val prevRevenue = prevSales.sumOf { it.total }
    val profit = salesProfit(items, sales)
    val prevProfit = salesProfit(prevItems, prevSales)
    val avg = if (sales.isNotEmpty()) Math.round(revenue / sales.size).toDouble() else 0.0
    val prevAvg = if (prevSales.isNotEmpty()) Math.round(prevRevenue / prevSales.size).toDouble() else 0.0
    val prodById = inp.products.associateBy { it.id }
    val serviceIds = inp.products.filter { it.isService }.map { it.id }.toSet()
    val zeroCost = items.filter { it.unitCost == 0.0 && it.productId !in serviceIds }.map { it.productId ?: it.name }.toSet().size

    // ---- Chart buckets ----
    val hourly = span <= Duration.ofDays(1)
    val monthly = span > Duration.ofDays(62)
    val buckets = ArrayList<Bucket>()
    fun keyOf(i: Instant): String {
        val z = i.atZone(zone)
        return when {
            hourly -> "h" + z.hour
            monthly -> "${z.year}-${z.monthValue}"
            else -> z.toLocalDate().toString()
        }
    }
    if (hourly) {
        val hours = sales.map { it.at.atZone(zone).hour }
        val a = minOf(8, hours.minOrNull() ?: 8)
        val b = maxOf(20, hours.maxOrNull() ?: 20)
        for (h in a..b) buckets.add(Bucket("h$h", "$h", String.format(java.util.Locale.US, "%02d:00 – %02d:00", h, h + 1)))
    } else {
        var d = from.atZone(zone).toLocalDate()
        val last = to.minusNanos(1).atZone(zone).toLocalDate()
        if (monthly) {
            d = d.withDayOfMonth(1)
            while (!d.isAfter(last)) {
                buckets.add(Bucket("${d.year}-${d.monthValue}", String.format(java.util.Locale.US, "%02d/%02d", d.monthValue, d.year % 100), "${d.monthValue}/${d.year}"))
                d = d.plusMonths(1)
            }
        } else {
            while (!d.isAfter(last)) {
                buckets.add(Bucket(d.toString(), d.dayOfMonth.toString(), d.toString()))
                d = d.plusDays(1)
            }
        }
    }
    val byKey = buckets.associateBy { it.key }
    val saleBucket = HashMap<String, Bucket>()
    sales.forEach { s ->
        val b = byKey[keyOf(s.at)] ?: return@forEach
        b.sales += s.total; b.profit -= s.discount; b.count++
        saleBucket[s.id] = b
    }
    items.forEach { it2 -> saleBucket[it2.saleId]?.let { it.profit += (it2.unitPrice - it2.unitCost) * it2.qty } }
    val best = buckets.filter { it.sales > 0 }.maxByOrNull { it.sales }

    val byWeekday = DoubleArray(7)
    val byHour = DoubleArray(24)
    sales.forEach {
        val z = it.at.atZone(zone)
        byWeekday[z.dayOfWeek.value % 7] += it.total
        byHour[z.hour] += it.total
    }
    val hourFrom = minOf(8, (0..23).firstOrNull { byHour[it] != 0.0 } ?: 99)
    val hourTo = maxOf(20, (23 downTo 0).firstOrNull { byHour[it] != 0.0 } ?: -1)

    // ---- Products ----
    val prods = LinkedHashMap<String, ProdStat>()
    items.forEach {
        val p = prods.getOrPut(it.productId ?: it.name) {
            ProdStat(it.productId, it.name, prodById[it.productId]?.category?.ifBlank { null } ?: "—")
        }
        p.qty += it.qty; p.rev += it.qty * it.unitPrice; p.prof += (it.unitPrice - it.unitCost) * it.qty
    }
    val products = prods.values.toList()
    val topQty = products.sortedByDescending { it.qty }.take(10)
    val topProfit = products.sortedByDescending { it.prof }.take(10)
    val categories = products.groupBy { it.cat }.map { (k, v) -> CatStat(k, v.sumOf { it.qty }, v.sumOf { it.rev }, v.sumOf { it.prof }) }
    val services = products.filter { it.id != null && it.id in serviceIds }.map {
        it.copy(name = prodById[it.id]?.name ?: it.name)
    }.sortedByDescending { it.rev }

    // ---- Stagnant stock and stock-out forecast ----
    val day = Duration.ofDays(1)
    val since60 = now.minus(day.multipliedBy(60))
    val since30 = now.minus(day.multipliedBy(30))
    val sold60 = HashSet<String>()
    val sold30 = HashMap<String, Double>()
    inp.items.forEach {
        val id = it.productId ?: return@forEach
        if (!it.at.isBefore(since60)) sold60.add(id)
        if (!it.at.isBefore(since30)) sold30[id] = (sold30[id] ?: 0.0) + it.qty
    }
    val stagnant = inp.products.filter {
        !it.isService && it.qty > 0 && it.id !in sold60 && (it.createdAt == null || it.createdAt.isBefore(since60))
    }.map { Stagnant(it, it.qty * it.cost) }.sortedByDescending { it.value }
    val forecast = inp.products.filter { !it.isService && it.qty > 0 && (sold30[it.id] ?: 0.0) > 0 }
        .map { val rate = sold30.getValue(it.id) / 30; Forecast(it, rate, it.qty / rate) }
        .filter { it.days <= 14 }.sortedBy { it.days }

    // ---- Customers ----
    val custAgg = LinkedHashMap<String, TopCustomer>()
    sales.forEach { s ->
        val c = s.customerId ?: return@forEach
        val o = custAgg[c]
        custAgg[c] = TopCustomer(c, (o?.rev ?: 0.0) + s.total, (o?.n ?: 0) + 1)
    }
    val topCustomers = custAgg.values.sortedByDescending { it.rev }.take(10)
    val walkIn = sales.filter { it.customerId == null }.sumOf { it.total }

    val delivered = inp.repairs.filter { it.t.status == "delivered" }
    fun debtAt(at: Instant): Double {
        val m = HashMap<String, Double>()
        inp.customerSales.forEach { s -> if (s.customerId != null && s.at.isBefore(at)) m[s.customerId] = (m[s.customerId] ?: 0.0) + s.total }
        delivered.forEach { r ->
            val c = r.customerId ?: return@forEach
            if ((r.deliveredAt ?: r.createdAt).isBefore(at)) m[c] = (m[c] ?: 0.0) + (r.t.finalCost ?: 0.0)
        }
        inp.pays.forEach { p -> if (p.at.isBefore(at)) m[p.partyId] = (m[p.partyId] ?: 0.0) - p.amount }
        return m.values.filter { it > 0 }.sum()
    }
    val hasLedger = inp.customerSales.isNotEmpty() || inp.repairs.isNotEmpty() || inp.pays.isNotEmpty()
    val debtStart = if (hasLedger) debtAt(from) else 0.0
    val debtEnd = if (hasLedger) debtAt(minOf(to, now.plusSeconds(1))) else 0.0

    // ---- Repairs ----
    val paysBy = inp.pays.groupBy { it.partyId }
    val salesBy = inp.customerSales.groupBy { it.customerId }
    val deliveredBy = delivered.groupBy { it.customerId }
    val ledgers = HashMap<String, List<LedgerEv>>()
    fun ledgerOf(c: String): List<LedgerEv> = ledgers.getOrPut(c) {
        salesBy[c].orEmpty().map { LedgerEv(it.at, it.total) } +
            deliveredBy[c].orEmpty().map { LedgerEv(it.deliveredAt ?: it.createdAt, it.t.finalCost ?: 0.0) } +
            paysBy[c].orEmpty().map { LedgerEv(it.at, -it.amount) }
    }
    fun repairPays(r: StRepair) = paysBy[r.customerId].orEmpty().filter { it.refType == "repair" && it.refId == r.t.id }
    val done = ArrayList<Pair<StRepair, Double>>()
    val unpaid = ArrayList<PendingRepair>()
    delivered.forEach { r ->
        val parts = inp.parts[r.t.id].orEmpty()
        val own = repairPays(r)
        val at = repairSettledAt(
            r.t.finalCost ?: 0.0, r.deliveredAt ?: r.createdAt,
            own.map { LedgerEv(it.at, it.amount) }, r.customerId?.let { ledgerOf(it) }.orEmpty(),
        )
        val shop = repairShopShare(r.t, parts)
        if (at == null) {
            unpaid.add(PendingRepair(r, shop, parts.sumOf { it.qty * it.unitCost }, maxOf(0.0, (r.t.finalCost ?: 0.0) - own.sumOf { it.amount })))
        } else if (inP(at)) done.add(r to shop)
    }
    val open = inp.repairs.filter { it.t.status in OPEN_STATUSES }.map { r ->
        val parts = inp.parts[r.t.id].orEmpty()
        PendingRepair(r, repairSplit(r.t.estimatedCost, parts, r.t.split).first, parts.sumOf { it.qty * it.unitCost }, 0.0)
    }.filter { it.parts > 0 || it.r.t.estimatedCost > 0 }

    val techMap = LinkedHashMap<String, TechStat>()
    inp.repairs.filter { (it.t.status == "ready" || it.t.status == "delivered") && inP(it.readyAt ?: it.deliveredAt ?: it.createdAt) }
        .forEach { r ->
            val share = repairTechShare(r.t, inp.parts[r.t.id].orEmpty())
            val k = r.t.workerId ?: ("n:" + r.technician.trim().lowercase())
            val o = techMap[k]
            techMap[k] = TechStat(o?.name ?: r.technician, (o?.n ?: 0) + 1, (o?.share ?: 0.0) + share)
        }

    val usedSold = inp.used.filter { it.status == "sold" && inP(it.soldAt) }

    return StatsReport(
        revenue, prevRevenue, sales.size, prevSales.size, profit, prevProfit, avg, prevAvg,
        items.sumOf { it.qty }, zeroCost,
        buckets, if (hourly) "hour" else if (monthly) "month" else "day", best,
        byWeekday.toList(), byHour.toList(), hourFrom, hourTo,
        products, topQty, topProfit,
        categories.sortedByDescending { it.prof },
        services, services.sumOf { it.rev }, services.sumOf { it.prof },
        stagnant, stagnant.sumOf { it.value }, forecast,
        topCustomers, walkIn, debtStart, debtEnd,
        done.sumOf { it.second }, done.sortedByDescending { it.second },
        open.sortedByDescending { it.shop }, unpaid.sortedByDescending { it.due },
        techMap.values.sortedByDescending { it.share },
        usedSold.sumOf { it.soldPrice - it.buyPrice }, usedSold.size,
        inp.expenses,
    )
}

/** Periods of the statistics page: first day and last day (both included). */
fun statsRange(period: String, today: LocalDate, customFrom: LocalDate?, customTo: LocalDate?): Pair<LocalDate, LocalDate> = when (period) {
    "yesterday" -> today.minusDays(1) to today.minusDays(1)
    "week" -> today.minusDays(6) to today
    "month" -> today.withDayOfMonth(1) to today
    "last_month" -> today.minusMonths(1).withDayOfMonth(1).let { it to it.withDayOfMonth(it.lengthOfMonth()) }
    "custom" -> (customFrom ?: today.minusDays(29)) to (customTo ?: today)
    else -> today to today
}

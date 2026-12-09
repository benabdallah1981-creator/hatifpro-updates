package com.hatifpro.companion.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * Cash box (الصندوق) and workers (العمال): the same calculations as the desktop app v1.16.5
 * (views/cash.js and views/workers.js), with no Android dependency so the unit tests check them.
 */

private fun r2(v: Double) = Math.round(v * 100) / 100.0

// ---------------- Cash box ----------------

/** One drawer count (table cash_counts). diff null = the first count (starting point). */
data class CashCount(
    val id: String, val createdAt: String, val counted: Double,
    val expected: Double?, val diff: Double?, val note: String, val createdBy: String,
)

/** One cash movement (table cash_moves), positive = in, negative = out. */
data class CashMove(
    val id: String, val createdAt: String, val kind: String, val refId: String?,
    val amount: Double, val note: String, val createdBy: String,
)

/** One day of the drawer: start = end of the previous day, then cash in and out. */
data class CashDay(
    val day: LocalDate, val start: Double?, val inn: Double, val out: Double, val end: Double?,
    val counts: List<CashCount>, val moves: List<CashMove>,
)

class CashBook(val days: Map<LocalDate, CashDay>, val balance: Double?) {
    /** Today's figures; a day without movements starts and ends with the current balance. */
    fun day(d: LocalDate): CashDay = days[d] ?: CashDay(d, balance, 0.0, 0.0, balance, emptyList(), emptyList())

    /** Days to list (newest first, at most 60), as on the desktop. */
    fun history(): List<CashDay> =
        days.values.filter { it.start != null || it.counts.isNotEmpty() }.sortedByDescending { it.day }.take(60)
}

private fun instantOf(iso: String): Instant = try { Instant.parse(normalizeIso(iso)) } catch (_: Exception) { Instant.EPOCH }

/**
 * Desktop cash.js: counts and moves in time order. Each count resets the balance to what was
 * counted; moves before the first count are ignored. Moves of one day with the same kind and
 * reference are merged (e.g. a sale and its later edit), zero results are dropped.
 */
fun cashBook(counts: List<CashCount>, moves: List<CashMove>, zone: ZoneId): CashBook {
    class Ev(val at: Instant, val c: CashCount?, val m: CashMove?)
    val evs = counts.map { Ev(instantOf(it.createdAt), it, null) } + moves.map { Ev(instantOf(it.createdAt), null, it) }
    val sorted = evs.sortedWith(compareBy<Ev> { it.at }.thenBy { if (it.c != null) 0 else 1 })
    class Acc(val day: LocalDate, val start: Double?) {
        var startV = start
        var end: Double? = start
        val counts = ArrayList<CashCount>()
        val moves = ArrayList<CashMove>()
    }
    var bal: Double? = null
    val acc = LinkedHashMap<LocalDate, Acc>()
    for (e in sorted) {
        val d = e.at.atZone(zone).toLocalDate()
        val a = acc.getOrPut(d) { Acc(d, bal) }
        if (e.c != null) {
            a.counts.add(e.c)
            if (a.startV == null && a.moves.isEmpty()) a.startV = e.c.counted
            bal = e.c.counted
        } else if (bal != null) {
            bal = r2(bal + e.m!!.amount)
            a.moves.add(e.m)
        }
        a.end = bal
    }
    val days = acc.mapValues { (_, a) ->
        val merged = LinkedHashMap<String, CashMove>()
        a.moves.forEach { m ->
            val k = m.kind + ":" + (m.refId ?: m.id)
            val prev = merged[k]
            merged[k] = if (prev == null) m else prev.copy(amount = r2(prev.amount + m.amount), createdAt = m.createdAt)
        }
        val ms = merged.values.filter { it.amount != 0.0 }.sortedBy { instantOf(it.createdAt) }
        CashDay(
            a.day, a.startV, r2(ms.filter { it.amount > 0 }.sumOf { it.amount }),
            r2(-ms.filter { it.amount < 0 }.sumOf { it.amount }), a.end, a.counts.toList(), ms,
        )
    }
    return CashBook(days, bal)
}

/** Banknotes and coins of the count form (DZD). */
val CASH_NOTES = listOf(2000, 1000, 500, 200, 100, 50, 20, 10, 5)

// ---------------- Workers ----------------

data class Worker(
    val id: String, val name: String, val phone: String, val job: String,
    /** "monthly", "daily" or "share" (repair share only, no salary). */
    val payType: String, val salary: Double, val startDate: LocalDate?,
    /** Weekly day off as in JavaScript: 0 = Sunday … 6 = Saturday; null = none. */
    val offDay: Int?, val active: Boolean, val notes: String,
)

data class WorkerDay(val id: String, val workerId: String, val day: LocalDate, val status: String)

data class WorkerPay(
    val id: String, val workerId: String, val period: String, val kind: String,
    val amount: Double, val method: String, val note: String, val createdAt: String,
)

data class Cycle(val start: LocalDate, val end: LocalDate, val due: LocalDate)

data class WorkerMonth(
    val period: String, val cycle: Cycle, val base: Double, val absent: Int, val half: Int, val extra: Int,
    val worked: Double, val deduct: Double, val extraAmt: Double, val due: Double,
    val advances: Double, val salaries: Double, val paid: Double, val rest: Double,
    val started: Boolean, val isDue: Boolean, val daysLeft: Long, val shareOnly: Boolean,
)

/** "2026-12" → shifted by [n] months. */
fun addPeriod(period: String, n: Int): String {
    val (y, m) = period.split("-").map { it.toInt() }
    val d = LocalDate.of(y, m, 1).plusMonths(n.toLong())
    return String.format(java.util.Locale.US, "%04d-%02d", d.year, d.monthValue)
}

fun periodOf(d: LocalDate) = String.format(java.util.Locale.US, "%04d-%02d", d.year, d.monthValue)

private fun startOf(w: Worker) = w.startDate ?: LocalDate.of(2000, 1, 1)

/** Same day of the month as the start date (or the month's last day). */
private fun cycleStart(w: Worker, period: String): LocalDate {
    val (y, m) = period.split("-").map { it.toInt() }
    val first = LocalDate.of(y, m, 1)
    return first.withDayOfMonth(minOf(startOf(w).dayOfMonth, first.lengthOfMonth()))
}

/** A pay period runs from the start-date day of one month to the day before the next; pay is due then. */
fun workerCycle(w: Worker, period: String): Cycle {
    val start = cycleStart(w, period)
    val due = cycleStart(w, addPeriod(period, 1))
    return Cycle(start, due.minusDays(1), due)
}

/** The period that contains [today]. */
fun currentPeriod(w: Worker, today: LocalDate): String {
    val p = periodOf(today)
    return if (!cycleStart(w, p).isAfter(today)) p else addPeriod(p, -1)
}

/** JavaScript getDay(): 0 = Sunday … 6 = Saturday. */
fun jsDay(d: LocalDate) = d.dayOfWeek.value % 7

/** Desktop App.workerMonth: what is due for one period, minus advances and salary already paid. */
fun workerMonth(w: Worker, period: String, days: List<WorkerDay>, pays: List<WorkerPay>, today: LocalDate): WorkerMonth {
    val cy = workerCycle(w, period)
    val mine = pays.filter { it.workerId == w.id && it.period == period }
    val advances = r2(mine.filter { it.kind == "advance" }.sumOf { it.amount })
    val salaries = r2(mine.filter { it.kind == "salary" }.sumOf { it.amount })
    val paid = r2(advances + salaries)
    val isDue = !today.isBefore(cy.due)
    val daysLeft = maxOf(0L, ChronoUnit.DAYS.between(today, cy.due))
    val started = !cy.start.isBefore(startOf(w)) && !cy.start.isAfter(today)
    fun empty(shareOnly: Boolean) = WorkerMonth(
        period, cy, 0.0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0, advances, salaries, paid, r2(-paid),
        false, isDue, daysLeft, shareOnly,
    )
    if (w.payType == "share") return empty(true)
    if (!started) return empty(false)
    val last = if (cy.end.isBefore(today)) cy.end else today
    val st = days.filter { it.workerId == w.id }.associate { it.day to it.status }
    var counted = 0; var absent = 0; var half = 0; var extra = 0
    var d = cy.start
    while (!d.isAfter(last)) {
        val s = st[d]
        if (w.offDay != null && jsDay(d) == w.offDay) {
            if (s == "present") extra++
        } else {
            counted++
            if (s == "absent") absent++ else if (s == "half") half++
        }
        d = d.plusDays(1)
    }
    val sal = w.salary
    val worked: Double; val base: Double; val deduct: Double; var extraAmt = 0.0; val due: Double
    if (w.payType == "daily") {
        worked = counted - absent - half * 0.5 + extra
        base = Math.round(sal * (counted + extra)).toDouble()
        deduct = Math.round(sal * (absent + half * 0.5)).toDouble()
        due = Math.round(sal * worked).toDouble()
    } else {
        worked = 0.0
        base = Math.round(sal).toDouble()
        deduct = Math.round((absent + half * 0.5) * sal / 30).toDouble()
        extraAmt = Math.round(extra * sal / 30).toDouble()
        due = maxOf(0.0, base - deduct + extraAmt)
    }
    return WorkerMonth(
        period, cy, base, absent, half, extra, worked, deduct, extraAmt, due,
        advances, salaries, paid, r2(due - paid), true, isDue, daysLeft, false,
    )
}

/** Desktop calendar tap: present → absent → half → present; on the day off: off ↔ extra (stored as "present"). */
fun nextDayStatus(current: String?, offDay: Boolean): String? =
    if (offDay) { if (current == "present") null else "present" }
    else when (current) { null -> "absent"; "absent" -> "half"; else -> null }

/** Periods the pay form offers: this one and the two before (not before the start date). */
fun payPeriods(w: Worker, today: LocalDate): List<String> {
    val cur = currentPeriod(w, today)
    return listOf(cur, addPeriod(cur, -1), addPeriod(cur, -2)).filter { !workerCycle(w, it).start.isBefore(startOf(w)) }
}

/** Past periods for the history (at most 24, not before the start date). */
fun historyPeriods(w: Worker, today: LocalDate): List<String> {
    val out = ArrayList<String>()
    var p = currentPeriod(w, today)
    while (out.size < 24 && !workerCycle(w, p).start.isBefore(startOf(w))) { out.add(p); p = addPeriod(p, -1) }
    return out
}

// ---------------- Repair share of the technician ----------------

data class PartCost(val qty: Double, val unitCost: Double, val unitPrice: Double)

/** A repair as needed for the technician's share. */
data class TechRepair(
    val id: String, val number: Long?, val device: String, val workerId: String?, val status: String,
    val finalCost: Double?, val estimatedCost: Double, val split: String,
    val shopShare: Double?, val techShare: Double?, val date: String,
)

/**
 * Desktop App.repairSplit: labour = price − parts at their selling price. "half": the shop
 * keeps half; "third": the shop keeps a third rounded up to 100. The technician gets the rest.
 * Returns (shop, technician); the shop also keeps the profit on the parts.
 */
fun repairSplit(price: Double, parts: List<PartCost>, split: String): Pair<Double, Double> {
    val cost = parts.sumOf { it.qty * it.unitCost }
    val sell = parts.sumOf { it.qty * (if (it.unitPrice > 0) it.unitPrice else it.unitCost) }
    val labor = r2(price - sell)
    if (labor <= 0) return (price - cost) to 0.0
    val shopLabor = if (split == "third") minOf(labor, Math.ceil(labor / 3 / 100 - 1e-9) * 100) else Math.round(labor * 50) / 100.0
    return (sell - cost + shopLabor) to r2(labor - shopLabor)
}

fun repairTechPart(price: Double, parts: List<PartCost>, split: String): Double = repairSplit(price, parts, split).second

/** Desktop App.repairShares(...).shop: what the shop earns on a delivered repair (stored shares first). */
fun repairShopShare(r: TechRepair, parts: List<PartCost>): Double =
    if (r.shopShare != null && r.techShare != null) r.shopShare
    else repairSplit(r.finalCost ?: 0.0, parts, r.split).first

/** One event of a customer's account: + sale or delivered repair, − payment. */
data class LedgerEv(val at: Instant, val v: Double)

/**
 * Desktop statistics: a delivered repair counts as profit on the day it is fully paid —
 * either its own payments reach the final price, or the customer's whole account comes back
 * to zero after the delivery. Null = still owed (not counted yet).
 */
fun repairSettledAt(finalCost: Double, delivered: Instant, repairPays: List<LedgerEv>, ledger: List<LedgerEv>): Instant? {
    if (finalCost <= 0) return delivered
    val found = ArrayList<Instant>()
    var paid = 0.0
    for (p in repairPays.sortedBy { it.at }) {
        paid += p.v
        if (paid >= finalCost - 0.005) { found.add(if (p.at.isAfter(delivered)) p.at else delivered); break }
    }
    var run = 0.0
    for (e in ledger.sortedWith(compareBy<LedgerEv> { it.at }.thenByDescending { it.v })) {
        run += e.v
        if (!e.at.isBefore(delivered) && run <= 0.005) { found.add(e.at); break }
    }
    return found.minOrNull()
}

/** Desktop App.repairTechShare: stored shares once delivered, an estimate while ready, else 0. */
fun repairTechShare(r: TechRepair, parts: List<PartCost>): Double = when (r.status) {
    "delivered" -> if (r.shopShare != null && r.techShare != null) r.techShare
        else repairTechPart(r.finalCost ?: 0.0, parts, r.split)
    "ready" -> repairTechPart(r.finalCost ?: r.estimatedCost, parts, r.split)
    else -> 0.0
}

data class ShareLine(val repair: TechRepair, val tech: Double)
data class ShareSum(val earned: Double, val paid: Double, val rest: Double, val n: Int, val list: List<ShareLine>)

/** Repair share earned by each worker (ready and delivered repairs), minus the share already paid. */
fun workerShares(
    workers: List<Worker>, repairs: List<TechRepair>, parts: Map<String, List<PartCost>>, pays: List<WorkerPay>,
): Map<String, ShareSum> = workers.associate { w ->
    val list = repairs.filter { it.workerId == w.id && it.status in setOf("ready", "delivered") }
        .map { ShareLine(it, repairTechShare(it, parts[it.id].orEmpty())) }
        .sortedByDescending { instantOf(it.repair.date) }
    val earned = r2(list.sumOf { it.tech })
    val paid = r2(pays.filter { it.workerId == w.id && it.kind == "share" }.sumOf { it.amount })
    w.id to ShareSum(earned, paid, r2(earned - paid), list.size, list)
}

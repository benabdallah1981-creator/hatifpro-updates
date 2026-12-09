package com.hatifpro.companion

import com.hatifpro.companion.data.CashCount
import com.hatifpro.companion.data.CashMove
import com.hatifpro.companion.data.PartCost
import com.hatifpro.companion.data.TechRepair
import com.hatifpro.companion.data.Worker
import com.hatifpro.companion.data.WorkerDay
import com.hatifpro.companion.data.WorkerPay
import com.hatifpro.companion.data.addPeriod
import com.hatifpro.companion.data.cashBook
import com.hatifpro.companion.data.currentPeriod
import com.hatifpro.companion.data.historyPeriods
import com.hatifpro.companion.data.jsDay
import com.hatifpro.companion.data.nextDayStatus
import com.hatifpro.companion.data.payPeriods
import com.hatifpro.companion.data.repairTechPart
import com.hatifpro.companion.data.repairTechShare
import com.hatifpro.companion.data.LedgerEv
import com.hatifpro.companion.data.repairSettledAt
import com.hatifpro.companion.data.repairShopShare
import java.time.Instant
import com.hatifpro.companion.data.workerCycle
import com.hatifpro.companion.data.workerMonth
import com.hatifpro.companion.data.workerShares
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Same figures as the desktop v1.16.5 (views/cash.js, views/workers.js, App.repairSplit). */
class StaffTest {
    private fun d(s: String): LocalDate = LocalDate.parse(s)

    private fun count(at: String, v: Double, diff: Double? = null) = CashCount(at, at, v, null, diff, "", "")
    private fun move(id: String, at: String, kind: String, ref: String?, v: Double) = CashMove(id, at, kind, ref, v, "", "")

    @Test fun cashDayByDay() {
        val counts = listOf(count("2026-12-01T10:00:00Z", 10000.0), count("2026-12-02T18:00:00Z", 12000.0, -200.0))
        val moves = listOf(
            move("m0", "2026-12-01T09:00:00Z", "sales", "s0", 999.0), // before the first count: ignored
            move("m1", "2026-12-01T11:00:00Z", "sales", "s1", 2000.0),
            move("m2", "2026-12-01T12:00:00Z", "manual_out", null, -500.0),
            move("m3", "2026-12-01T13:00:00Z", "sales", "s1", -300.0), // edit of the same sale: merged
            move("m4", "2026-12-02T09:00:00Z", "pay_customer", "p1", 1000.0),
            move("m5", "2026-12-02T19:00:00Z", "sales", "s2", 1500.0),
        )
        val book = cashBook(counts, moves, ZoneOffset.UTC)
        val d1 = book.day(d("2026-12-01"))
        assertEquals(10000.0, d1.start!!, 0.001)
        assertEquals(1700.0, d1.inn, 0.001)
        assertEquals(500.0, d1.out, 0.001)
        assertEquals(11200.0, d1.end!!, 0.001)
        assertEquals(2, d1.moves.size)
        val d2 = book.day(d("2026-12-02"))
        assertEquals(11200.0, d2.start!!, 0.001)
        // The evening count resets the balance to what was counted.
        assertEquals(13500.0, d2.end!!, 0.001)
        assertEquals(13500.0, book.balance!!, 0.001)
        // A day without movements starts and ends with the balance.
        val d3 = book.day(d("2026-12-03"))
        assertEquals(13500.0, d3.start!!, 0.001)
        assertEquals(listOf(d("2026-12-02"), d("2026-12-01")), book.history().map { it.day })
    }

    @Test fun cashWithoutCount() {
        val book = cashBook(emptyList(), listOf(move("m", "2026-12-01T09:00:00Z", "sales", "s", 100.0)), ZoneOffset.UTC)
        assertNull(book.balance)
        assertTrue(book.history().isEmpty())
    }

    private fun worker(pay: String = "monthly", salary: Double = 30000.0, start: String = "2026-11-15", off: Int? = 5) =
        Worker("w1", "Ali", "", "", pay, salary, d(start), off, true, "")

    private fun day(s: String, st: String) = WorkerDay(s, "w1", d(s), st)
    private fun pay(per: String, kind: String, v: Double) = WorkerPay("p$per$kind$v", "w1", per, kind, v, "cash", "", "2026-12-01T10:00:00Z")

    @Test fun cycles() {
        val w = worker()
        val c = workerCycle(w, "2026-11")
        assertEquals(d("2026-11-15"), c.start)
        assertEquals(d("2026-12-14"), c.end)
        assertEquals(d("2026-12-15"), c.due)
        assertEquals("2026-11", currentPeriod(w, d("2026-12-10")))
        assertEquals("2026-12", currentPeriod(w, d("2026-12-20")))
        // Started on the 31st: February ends on the 28th.
        val w31 = worker(start = "2026-01-31")
        assertEquals(d("2026-02-28"), workerCycle(w31, "2026-02").start)
        assertEquals(d("2026-03-31"), workerCycle(w31, "2026-02").due)
        assertEquals("2026-01", addPeriod("2026-12", -11))
        assertEquals("2027-01", addPeriod("2026-12", 1))
        assertEquals(listOf("2026-12", "2026-11"), payPeriods(w, d("2026-12-20")))
        assertEquals(listOf("2026-12", "2026-11"), historyPeriods(w, d("2026-12-20")))
        assertEquals(5, jsDay(d("2026-11-20"))) // Friday
        assertEquals(0, jsDay(d("2026-11-15"))) // Sunday
    }

    @Test fun monthlySalary() {
        val days = listOf(day("2026-11-16", "absent"), day("2026-12-01", "absent"), day("2026-11-18", "half"), day("2026-11-20", "present"))
        val pays = listOf(pay("2026-11", "advance", 5000.0), pay("2026-11", "salary", 10000.0), pay("2026-12", "advance", 999.0))
        val m = workerMonth(worker(), "2026-11", days, pays, d("2026-12-20"))
        assertTrue(m.started)
        assertTrue(m.isDue)
        assertEquals(2, m.absent); assertEquals(1, m.half); assertEquals(1, m.extra)
        assertEquals(30000.0, m.base, 0.001)
        assertEquals(2500.0, m.deduct, 0.001)
        assertEquals(1000.0, m.extraAmt, 0.001)
        assertEquals(28500.0, m.due, 0.001)
        assertEquals(15000.0, m.paid, 0.001)
        assertEquals(13500.0, m.rest, 0.001)
    }

    @Test fun dailySalaryUntilToday() {
        val days = listOf(day("2026-11-16", "absent"), day("2026-11-18", "half"), day("2026-11-20", "present"))
        val m = workerMonth(worker("daily", 1000.0), "2026-11", days, emptyList(), d("2026-11-21"))
        assertEquals(5.5, m.worked, 0.001)
        assertEquals(7000.0, m.base, 0.001)
        assertEquals(1500.0, m.deduct, 0.001)
        assertEquals(5500.0, m.due, 0.001)
        assertFalse(m.isDue)
        assertEquals(24L, m.daysLeft)
    }

    @Test fun notStartedAndShareOnly() {
        val late = workerMonth(worker(start = "2026-12-10"), "2026-11", emptyList(), listOf(pay("2026-11", "advance", 300.0)), d("2026-12-20"))
        assertFalse(late.started)
        assertEquals(-300.0, late.rest, 0.001)
        val share = workerMonth(worker("share", 0.0), "2026-11", emptyList(), emptyList(), d("2026-12-20"))
        assertTrue(share.shareOnly)
        assertEquals(0.0, share.due, 0.001)
    }

    @Test fun calendarTaps() {
        assertEquals("absent", nextDayStatus(null, false))
        assertEquals("half", nextDayStatus("absent", false))
        assertNull(nextDayStatus("half", false))
        assertEquals("present", nextDayStatus(null, true))
        assertNull(nextDayStatus("present", true))
    }

    @Test fun technicianShare() {
        val parts = listOf(PartCost(1.0, 600.0, 1000.0))
        assertEquals(2000.0, repairTechPart(5000.0, parts, "half"), 0.001)
        // Third: the shop keeps a third of 4000 rounded up to 100 (1400).
        assertEquals(2600.0, repairTechPart(5000.0, parts, "third"), 0.001)
        assertEquals(0.0, repairTechPart(800.0, parts, "half"), 0.001)
        // Part without a selling price counts at its cost.
        assertEquals(2200.0, repairTechPart(5000.0, listOf(PartCost(1.0, 600.0, 0.0)), "half"), 0.001)

        fun rep(id: String, st: String, fin: Double?, est: Double, shop: Double? = null, tech: Double? = null) =
            TechRepair(id, 1, "A12", "w1", st, fin, est, "half", shop, tech, "2026-12-01T10:00:00Z")
        assertEquals(2000.0, repairTechShare(rep("r1", "ready", null, 5000.0), parts), 0.001)
        assertEquals(1234.0, repairTechShare(rep("r2", "delivered", 5000.0, 0.0, 3766.0, 1234.0), parts), 0.001)
        assertEquals(0.0, repairTechShare(rep("r3", "in_repair", 5000.0, 5000.0), parts), 0.001)

        val sums = workerShares(
            listOf(worker()),
            listOf(rep("r1", "ready", null, 5000.0), rep("r2", "delivered", 5000.0, 0.0, 3766.0, 1234.0)),
            mapOf("r1" to parts), listOf(pay("2026-12", "share", 1000.0)),
        )["w1"]!!
        assertEquals(3234.0, sums.earned, 0.001)
        assertEquals(1000.0, sums.paid, 0.001)
        assertEquals(2234.0, sums.rest, 0.001)
        assertEquals(2, sums.n)
    }

    @Test fun repairShopShareAndPaidDay() {
        val parts = listOf(PartCost(1.0, 600.0, 1000.0))
        fun rep(split: String, shop: Double? = null, tech: Double? = null) =
            TechRepair("r", 1, "A12", "w1", "delivered", 5000.0, 0.0, split, shop, tech, "")
        // Parts profit 400 + half of the labour 4000.
        assertEquals(2400.0, repairShopShare(rep("half"), parts), 0.001)
        assertEquals(1800.0, repairShopShare(rep("third"), parts), 0.001)
        assertEquals(3766.0, repairShopShare(rep("half", 3766.0, 1234.0), parts), 0.001)

        fun t(s: String) = Instant.parse(s)
        val delivered = t("2026-12-08T10:00:00Z")
        // Paid in two parts: counts on the day the second payment completes it.
        assertEquals(t("2026-12-09T09:00:00Z"), repairSettledAt(
            3000.0, delivered,
            listOf(LedgerEv(t("2026-12-05T10:00:00Z"), 1000.0), LedgerEv(t("2026-12-09T09:00:00Z"), 2000.0)), emptyList(),
        ))
        // Deposit covers it before delivery: counts on the delivery day.
        assertEquals(delivered, repairSettledAt(3000.0, delivered, listOf(LedgerEv(t("2026-12-05T10:00:00Z"), 3000.0)), emptyList()))
        // Still owed: not counted.
        assertNull(repairSettledAt(3000.0, delivered, listOf(LedgerEv(t("2026-12-05T10:00:00Z"), 1000.0)), emptyList()))
        // Account back to zero with a general payment.
        val ledger = listOf(LedgerEv(delivered, 3000.0), LedgerEv(t("2026-12-09T11:00:00Z"), -3000.0))
        assertEquals(t("2026-12-09T11:00:00Z"), repairSettledAt(3000.0, delivered, emptyList(), ledger))
    }
}

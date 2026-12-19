package com.hatifpro.companion

import com.hatifpro.companion.data.StItem
import com.hatifpro.companion.data.StPay
import com.hatifpro.companion.data.StProduct
import com.hatifpro.companion.data.StRepair
import com.hatifpro.companion.data.StSale
import com.hatifpro.companion.data.StUsed
import com.hatifpro.companion.data.StatsInput
import com.hatifpro.companion.data.TechRepair
import com.hatifpro.companion.data.computeStats
import com.hatifpro.companion.data.pctChange
import com.hatifpro.companion.data.statsRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class StatsTest {
    private val zone: ZoneId = ZoneOffset.ofHours(1)
    private fun at(s: String) = Instant.parse(s)
    private fun day(d: String) = LocalDate.parse(d).atStartOfDay(zone).toInstant()

    private fun repair(
        id: String, status: String, cust: String?, final: Double?, est: Double = 0.0,
        created: String = "2026-12-01T09:00:00Z", ready: String? = null, delivered: String? = null,
        worker: String? = null, tech: String = "Karim",
    ) = StRepair(
        TechRepair(id, 1, "Phone $id", worker, status, final, est, "half", null, null, ""),
        cust, tech, at(created), ready?.let { at(it) }, delivered?.let { at(it) },
    )

    private fun input(
        sales: List<StSale> = emptyList(), items: List<StItem> = emptyList(), products: List<StProduct> = emptyList(),
        custSales: List<StSale> = emptyList(), repairs: List<StRepair> = emptyList(), pays: List<StPay> = emptyList(),
        expenses: Double = 0.0, used: List<StUsed> = emptyList(),
    ) = StatsInput(sales, items, products, custSales, repairs, pays, emptyMap(), expenses, used)

    @Test fun pct() {
        assertEquals(50, pctChange(150.0, 100.0))
        assertEquals(-25, pctChange(75.0, 100.0))
        assertEquals(200, pctChange(100.0, -100.0))
        assertNull(pctChange(10.0, 0.0))
    }

    @Test fun ranges() {
        val t = LocalDate.of(2026, 12, 19)
        assertEquals(t to t, statsRange("today", t, null, null))
        assertEquals(t.minusDays(1) to t.minusDays(1), statsRange("yesterday", t, null, null))
        assertEquals(LocalDate.of(2026, 12, 13) to t, statsRange("week", t, null, null))
        assertEquals(LocalDate.of(2026, 12, 1) to t, statsRange("month", t, null, null))
        assertEquals(LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 11, 30), statsRange("last_month", t, null, null))
        assertEquals(LocalDate.of(2026, 12, 2) to LocalDate.of(2026, 12, 5),
            statsRange("custom", t, LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 5)))
    }

    @Test fun salesProfitComparisonAndBuckets() {
        val from = day("2026-12-10"); val to = day("2026-12-12") // two days → daily buckets
        val sales = listOf(
            StSale("a", null, 1000.0, 0.0, at("2026-12-10T10:00:00Z")),
            StSale("b", "c1", 2000.0, 100.0, at("2026-12-11T15:00:00Z")),
            StSale("old", null, 1500.0, 0.0, at("2026-12-09T10:00:00Z")), // previous period
        )
        val items = listOf(
            StItem("a", "p1", "Cable", 2.0, 500.0, 300.0, at("2026-12-10T10:00:00Z")),
            StItem("b", "p2", "Screen", 1.0, 2000.0, 1500.0, at("2026-12-11T15:00:00Z")),
            StItem("old", "p1", "Cable", 3.0, 500.0, 300.0, at("2026-12-09T10:00:00Z")),
        )
        val r = computeStats(input(sales, items), from, to, at("2026-12-12T12:00:00Z"), zone)
        assertEquals(3000.0, r.revenue, 0.001)
        assertEquals(1500.0, r.prevRevenue, 0.001)
        assertEquals(2, r.count)
        // (500−300)×2 + (2000−1500) − 100 discount
        assertEquals(800.0, r.profit, 0.001)
        assertEquals(600.0, r.prevProfit, 0.001)
        assertEquals(1500.0, r.avgTicket, 0.001)
        assertEquals("day", r.bucketKind)
        assertEquals(2, r.buckets.size)
        assertEquals(1000.0, r.buckets[0].sales, 0.001)
        assertEquals(400.0, r.buckets[0].profit, 0.001)
        assertEquals(400.0, r.buckets[1].profit, 0.001)
        assertEquals(2000.0, r.best!!.sales, 0.001)
        assertEquals(1000.0, r.walkIn, 0.001)
        assertEquals("c1", r.topCustomers.single().id)
        assertEquals(800.0, r.netProfit, 0.001)
        // 11 Dec 2026 (Friday, JS day 5) at 16:00 local time
        assertEquals(2000.0, r.byWeekday[5], 0.001)
        assertEquals(2000.0, r.byHour[16], 0.001)
    }

    @Test fun hourlyAndMonthlyBuckets() {
        val one = computeStats(input(), day("2026-12-10"), day("2026-12-11"), at("2026-12-10T12:00:00Z"), zone)
        assertEquals("hour", one.bucketKind)
        assertEquals(13, one.buckets.size) // 8 … 20
        val long = computeStats(input(), day("2026-09-01"), day("2026-12-01"), at("2026-12-10T12:00:00Z"), zone)
        assertEquals("month", long.bucketKind)
        assertEquals(3, long.buckets.size)
    }

    @Test fun productsStagnantForecastAndZeroCost() {
        val now = at("2026-12-19T12:00:00Z")
        val products = listOf(
            StProduct("p1", "Cable", "C1", "Accessories", 4.0, 300.0, false, at("2026-01-01T00:00:00Z")),
            StProduct("p2", "Old case", "K9", "Cases", 10.0, 200.0, false, at("2026-01-01T00:00:00Z")),
            StProduct("p3", "New case", "K10", "Cases", 5.0, 200.0, false, at("2026-12-01T00:00:00Z")),
            StProduct("s1", "Flashing", "", "Services", 0.0, 0.0, true, null),
        )
        val items = listOf(
            StItem("x", "p1", "Cable", 15.0, 500.0, 0.0, at("2026-12-18T10:00:00Z")),
            StItem("x", "s1", "Flashing", 1.0, 1000.0, 0.0, at("2026-12-18T10:00:00Z")),
        )
        val r = computeStats(input(items = items, products = products), day("2026-12-18"), day("2026-12-19"), now, zone)
        assertEquals(1, r.zeroCost) // the service does not count
        assertEquals("p1", r.topQty.first().id)
        // 15 sold in 30 days → 0.5 a day, 4 left → 8 days
        assertEquals(8.0, r.forecast.single().days, 0.001)
        // p2 is old and unsold; p3 is too new
        assertEquals("p2", r.stagnant.single().p.id)
        assertEquals(2000.0, r.stagnantValue, 0.001)
        assertEquals(1000.0, r.servicesRev, 0.001)
        assertTrue(r.categories.any { it.cat == "Accessories" })
    }

    @Test fun repairsSettledPendingAndTechs() {
        val from = day("2026-12-10"); val to = day("2026-12-11")
        val repairs = listOf(
            // Delivered on the 10th and paid in full on the 10th → counted.
            repair("r1", "delivered", "c1", 3000.0, delivered = "2026-12-10T10:00:00Z", ready = "2026-12-10T09:00:00Z"),
            // Delivered, not paid → pending.
            repair("r2", "delivered", "c2", 2000.0, delivered = "2026-12-10T11:00:00Z"),
            // Open with an estimate → pending.
            repair("r3", "in_repair", "c3", null, est = 1000.0),
            // Open without an estimate → not listed.
            repair("r4", "received", "c3", null),
        )
        val pays = listOf(
            StPay("c1", 3000.0, at("2026-12-10T10:05:00Z"), "repair", "r1"),
            StPay("c2", 500.0, at("2026-12-10T11:00:00Z"), "repair", "r2"),
        )
        val r = computeStats(input(repairs = repairs, pays = pays, expenses = 200.0), from, to, at("2026-12-10T20:00:00Z"), zone)
        assertEquals(listOf("r1"), r.repairsDone.map { it.first.t.id })
        assertEquals(1500.0, r.repairProfit, 0.001) // half of 3000
        assertEquals(listOf("r2"), r.pendingUnpaid.map { it.r.t.id })
        assertEquals(1500.0, r.pendingUnpaid.single().due, 0.001)
        assertEquals(listOf("r3"), r.pendingOpen.map { it.r.t.id })
        assertEquals(500.0, r.pendingOpen.single().shop, 0.001)
        // Technician: r1 (ready in the period) and r2 (delivered in the period).
        assertEquals(1, r.techs.size)
        assertEquals(2, r.techs.single().n)
        assertEquals(2500.0, r.techs.single().share, 0.001)
        assertEquals(1300.0, r.netProfit, 0.001)
        // Debt: c2 owes 1500 at the end, nothing at the start.
        assertEquals(0.0, r.debtStart, 0.001)
        assertEquals(1500.0, r.debtEnd, 0.001)
    }

    @Test fun usedPhones() {
        val used = listOf(
            StUsed("sold", at("2026-12-10T10:00:00Z"), 20000.0, 15000.0),
            StUsed("sold", at("2026-11-10T10:00:00Z"), 20000.0, 15000.0),
        )
        val r = computeStats(input(used = used), day("2026-12-10"), day("2026-12-11"), at("2026-12-10T20:00:00Z"), zone)
        assertEquals(5000.0, r.usedProfit, 0.001)
        assertEquals(1, r.usedCount)
    }
}

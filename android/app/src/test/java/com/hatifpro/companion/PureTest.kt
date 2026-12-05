package com.hatifpro.companion

import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.SaleFull
import com.hatifpro.companion.data.SaleLine
import com.hatifpro.companion.data.SaleRow
import com.hatifpro.companion.data.nextSku
import com.hatifpro.companion.data.normalizeIso
import com.hatifpro.companion.data.phoneKey
import com.hatifpro.companion.data.productChanged
import com.hatifpro.companion.data.sameItems
import com.hatifpro.companion.data.sameSale
import com.hatifpro.companion.data.waPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class PureTest {
    @Test fun whatsappNumbers() {
        assertEquals("213661234567", waPhone("0661 23 45 67"))
        assertEquals("213661234567", waPhone("+213 661234567"))
        assertEquals("213661234567", waPhone("00213661234567"))
        assertEquals("213661234567", waPhone("661234567"))
        assertEquals("213661234567", waPhone("0661234567 / 0770000000"))
        assertEquals("", waPhone("12345"))
        assertEquals("", waPhone(""))
    }

    @Test fun samePhoneWhateverTheFormat() {
        assertEquals(phoneKey("0661234567"), phoneKey("+213 661 23 45 67"))
        assertEquals(phoneKey("0661234567"), phoneKey("213661234567"))
        assertTrue(phoneKey("0661234567") != phoneKey("0771234567"))
    }

    @Test fun automaticProductCode() {
        assertEquals("P0001", nextSku(emptyList()))
        assertEquals("P0001", nextSku(listOf("", "ABC", "P12X")))
        assertEquals("P0013", nextSku(listOf("P0003", "p0012", "X0099")))
        assertEquals("P10000", nextSku(listOf("P9999")))
    }

    @Test fun databaseDatesParse() {
        listOf(
            "2026-12-03T10:00:00.123456+00:00", "2026-12-03 10:00:00+00", "2026-12-03T10:00:00",
            "2026-12-03T10:00:00Z", "2026-12-03T11:00:00+01:00",
        ).forEach { assertEquals(it, Instant.parse("2026-12-03T10:00:00Z").epochSecond, java.time.OffsetDateTime.parse(normalizeIso(it)).toInstant().epochSecond) }
    }

    @Test fun duplicateSaleMatching() {
        val want = mapOf("a" to 2.0, "b" to 1.0)
        assertTrue(sameItems(mapOf("b" to 1.0, "a" to 2.0), want))
        assertFalse(sameItems(mapOf("a" to 2.0), want))
        assertFalse(sameItems(mapOf("a" to 3.0, "b" to 1.0), want))
        assertFalse(sameItems(mapOf("a" to 2.0, "b" to 1.0, "c" to 1.0), want))
    }

    private fun sale(paid: Double = 1000.0, lines: List<SaleLine> = listOf(SaleLine("p1", "Cable", 2.0, 500.0, 300.0))) =
        SaleFull(SaleRow("s1", 7, "2026-12-03T10:00:00Z", "c1", 1000.0, 0.0, 1000.0, paid, "cash"), lines)

    @Test fun saleConflictCheck() {
        assertTrue(sameSale(sale(), sale()))
        // Line order does not matter.
        val two = listOf(SaleLine("p1", "Cable", 1.0, 500.0, null), SaleLine("p2", "Coque", 1.0, 500.0, null))
        assertTrue(sameSale(sale(lines = two), sale(lines = two.reversed())))
        assertFalse(sameSale(sale(), sale(paid = 500.0)))
        assertFalse(sameSale(sale(), sale(lines = listOf(SaleLine("p1", "Cable", 3.0, 500.0, 300.0)))))
        assertFalse(sameSale(sale(), sale(lines = listOf(SaleLine("p1", "Cable", 2.0, 450.0, 300.0)))))
    }

    @Test fun productConflictIgnoresStock() {
        val p = Product("1", "Cable", "", "", "", "123", "P0001", "", 5.0, 1.0, 300.0, 500.0, 0.0, false)
        assertFalse(productChanged(p, p.copy(qty = 2.0)))
        assertTrue(productChanged(p, p.copy(price = 600.0)))
        assertTrue(productChanged(p, p.copy(barcode = "999")))
    }
}

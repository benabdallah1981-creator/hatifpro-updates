package com.hatifpro.companion.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- Models (columns as used by the Hatif Pro desktop app) ----------

data class Shop(val id: String, val name: String, val phone: String, val currency: String)

data class Customer(val id: String, val name: String, val phone: String)

data class Product(
    val id: String, val name: String, val category: String, val brand: String, val model: String,
    val barcode: String, val sku: String, val location: String,
    val qty: Double, val minQty: Double, val cost: Double, val price: Double, val price2: Double,
    val isService: Boolean,
) {
    val low: Boolean get() = !isService && qty <= minQty
}

data class Repair(
    val id: String, val number: Long, val customerId: String?, val device: String, val imei: String,
    val issue: String, val condition: String, val accessories: String, val passcode: String,
    val technician: String, val notes: String, val status: String,
    val estimatedCost: Double, val finalCost: Double, val warrantyDays: Int,
    val createdAt: String, val readyAt: String?, val deliveredAt: String?,
)

data class RepairPart(val name: String, val qty: Double, val unitPrice: Double)

data class Balance(val id: String, val name: String, val phone: String, val balance: Double)

data class DaySales(val day: LocalDate, val total: Double)

data class Dashboard(
    val salesTotal: Double, val salesPaid: Double, val salesCount: Int, val salesProfit: Double,
    val repairsIncome: Double, val expenses: Double,
    val openRepairs: Int, val readyRepairs: Int, val lowStock: Int, val customersDebt: Double,
    val week: List<DaySales>,
)

val REPAIR_STATUSES = listOf("received", "diagnosing", "waiting_parts", "in_repair", "ready", "delivered", "cancelled")

private fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
private fun JSONObject.sn(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
private fun JSONObject.d(k: String): Double = if (isNull(k)) 0.0 else optString(k).toDoubleOrNull() ?: 0.0

private fun JSONObject.toProduct() = Product(
    id = s("id"), name = s("name"), category = s("category"), brand = s("brand"), model = s("model"),
    barcode = s("barcode"), sku = s("sku"), location = s("location"),
    qty = d("qty"), minQty = d("min_qty"), cost = d("cost_price"), price = d("sell_price"),
    price2 = d("sell_price2"), isService = optBoolean("is_service", false),
)

private fun JSONObject.toRepair() = Repair(
    id = s("id"), number = optLong("number", 0), customerId = sn("customer_id"), device = s("device"),
    imei = s("imei"), issue = s("issue"), condition = s("condition"), accessories = s("accessories"),
    passcode = s("passcode"), technician = s("technician"), notes = s("notes"), status = s("status"),
    estimatedCost = d("estimated_cost"), finalCost = d("final_cost"), warrantyDays = optInt("warranty_days", 0),
    createdAt = s("created_at"), readyAt = sn("ready_at"), deliveredAt = sn("delivered_at"),
)

/** Domain queries; mirrors what the desktop app reads/writes so both stay consistent. */
class Repo(val sb: Supabase) {
    private val zone: ZoneId = ZoneId.systemDefault()

    private fun startOf(day: LocalDate): String =
        DateTimeFormatter.ISO_INSTANT.format(day.atStartOfDay(zone).toInstant())

    fun dayOf(iso: String): LocalDate? = try {
        OffsetDateTime.parse(normalizeIso(iso)).atZoneSameInstant(zone).toLocalDate()
    } catch (_: Exception) { null }

    suspend fun shop(): Shop? = sb.single("shops", "select=*")?.let {
        Shop(it.s("id"), it.s("name"), it.s("phone"), it.s("currency").ifBlank { "دج" })
    }

    suspend fun profileName(): String? =
        sb.single("profiles", "select=full_name,role&id=eq.${Supabase.enc(sb.userId)}")?.s("full_name")

    suspend fun customers(): Map<String, Customer> =
        sb.select("customers", "select=id,name,phone&order=name.asc").associate {
            it.s("id") to Customer(it.s("id"), it.s("name"), it.s("phone"))
        }

    suspend fun products(): List<Product> =
        sb.select("products", "select=*&order=name.asc").filter { !it.optBoolean("archived", false) }.map { it.toProduct() }

    suspend fun dashboard(): Dashboard = coroutineScope {
        val today = LocalDate.now(zone)
        val from = Supabase.enc(startOf(today))
        val weekFrom = today.minusDays(6)
        val sales = async { sb.select("sales", "select=total,paid,discount,created_at&created_at=gte.${Supabase.enc(startOf(weekFrom))}") }
        val items = async { sb.select("sale_items", "select=qty,unit_price,unit_cost&created_at=gte.$from") }
        val delivered = async { sb.select("repairs", "select=final_cost&status=eq.delivered&delivered_at=gte.$from") }
        val expenses = async { sb.select("expenses", "select=amount&created_at=gte.$from") }
        val open = async { sb.select("repairs", "select=status&status=not.in.(delivered,cancelled)") }
        val prods = async { sb.select("products", "select=qty,min_qty,is_service,archived") }
        val debts = async { sb.select("customer_balances", "select=balance&balance=gt.0") }

        val allSales = sales.await()
        val todaySales = allSales.filter { dayOf(it.s("created_at")) == today }
        val itemProfit = items.await().sumOf { it.d("qty") * (it.d("unit_price") - it.d("unit_cost")) }
        val byDay = allSales.groupBy { dayOf(it.s("created_at")) }
        val openList = open.await()

        Dashboard(
            salesTotal = todaySales.sumOf { it.d("total") },
            salesPaid = todaySales.sumOf { it.d("paid") },
            salesCount = todaySales.size,
            salesProfit = itemProfit - todaySales.sumOf { it.d("discount") },
            repairsIncome = delivered.await().sumOf { it.d("final_cost") },
            expenses = expenses.await().sumOf { it.d("amount") },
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
        )
    }

    /** filter: "open" | "ready" | "all" */
    suspend fun repairs(filter: String): List<Repair> {
        val q = when (filter) {
            "open" -> "&status=not.in.(delivered,cancelled)"
            "ready" -> "&status=eq.ready"
            else -> ""
        }
        val max = if (filter == "all") 500 else Int.MAX_VALUE
        return sb.select("repairs", "select=*&order=created_at.desc$q", max).map { it.toRepair() }
    }

    suspend fun repair(id: String): Repair? =
        sb.single("repairs", "select=*&id=eq.${Supabase.enc(id)}")?.toRepair()

    suspend fun repairParts(id: String): List<RepairPart> =
        sb.select("repair_parts", "select=name,qty,unit_price&repair_id=eq.${Supabase.enc(id)}").map {
            RepairPart(it.s("name"), it.d("qty"), it.d("unit_price"))
        }

    suspend fun repairDeposits(id: String): Double =
        sb.select("payments", "select=amount&ref_type=eq.repair&ref_id=eq.${Supabase.enc(id)}").sumOf { it.d("amount") }

    /** Same patch the desktop sends: status (+ ready_at the first time it becomes ready). */
    suspend fun setRepairStatus(r: Repair, status: String) {
        val p = JSONObject().put("status", status)
        if (status == "ready" && r.readyAt == null) p.put("ready_at", DateTimeFormatter.ISO_INSTANT.format(Instant.now()))
        sb.update("repairs", r.id, p)
    }

    suspend fun deliverRepair(id: String, finalCost: Double, paid: Double, method: String) {
        sb.rpc(
            "deliver_repair",
            JSONObject().put("p_repair", id).put("p_final", finalCost).put("p_paid", paid).put("p_method", method)
        )
    }

    /** kind: "customer" | "supplier"; positive balance = they owe / we owe. */
    suspend fun balances(kind: String): List<Balance> = coroutineScope {
        val view = if (kind == "supplier") "supplier_balances" else "customer_balances"
        val table = if (kind == "supplier") "suppliers" else "customers"
        val bal = async { sb.select(view, "select=id,balance&balance=gt.0") }
        val people = async {
            sb.select(table, "select=id,name,phone").associateBy { it.s("id") }
        }
        val p = people.await()
        bal.await().map {
            val who = p[it.s("id")]
            Balance(it.s("id"), who?.s("name") ?: "—", who?.s("phone") ?: "", it.d("balance"))
        }.filter { it.balance > 0.009 }.sortedByDescending { it.balance }
    }

    companion object {
        /** PostgREST returns e.g. 2026-12-03T10:00:00.123456+00:00 — make it Instant-parseable. */
        fun normalizeIso(s: String): String {
            var t = s.trim().replace(' ', 'T')
            if (Regex("[+-]\\d\\d$").containsMatchIn(t)) t += ":00"
            if (!t.endsWith("Z") && !Regex("[+-]\\d\\d:\\d\\d$").containsMatchIn(t)) t += "Z"
            return t
        }
    }
}

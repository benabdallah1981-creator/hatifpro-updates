package com.hatifpro.companion.ui

import androidx.compose.material.icons.filled.CloudUpload

import com.hatifpro.companion.data.Net

import com.hatifpro.companion.data.sameItems

import com.hatifpro.companion.data.QLine

import com.hatifpro.companion.data.QueuedSale

import com.hatifpro.companion.data.SaleQueue

import androidx.compose.material3.OutlinedButton

import androidx.compose.material.icons.automirrored.filled.ReceiptLong

import android.content.SharedPreferences
import java.time.Instant
import com.hatifpro.companion.data.ApiException
import com.hatifpro.companion.data.SaleResult
import com.hatifpro.companion.data.isConnectionError
import org.json.JSONArray
import org.json.JSONObject

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.CartLine
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.BoxRow
import com.hatifpro.companion.data.boxTake
import com.hatifpro.companion.data.boxes
import com.hatifpro.companion.data.cachedBoxes
import com.hatifpro.companion.data.Shop
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Cart kept above the tab switch, so changing tabs does not lose the sale in progress. */
class PosState(private val store: SharedPreferences? = null) {
    val lines = mutableStateListOf<CartLine>()
    var wholesale by mutableStateOf(false)

    init { restore() }

    /** A sale sent but not confirmed (connection lost): checked before any new attempt. */
    class Pending(val since: Instant, val known: Set<String>, val customerId: String?, val total: Double, val items: Map<String, Double>)

    var pending: Pending?
        get() {
            val raw = store?.getString("pending", null) ?: return null
            return runCatching {
                val o = JSONObject(raw)
                val it = o.getJSONObject("items")
                Pending(
                    Instant.parse(o.getString("since")),
                    o.getJSONArray("known").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() },
                    o.optString("customer").ifBlank { null },
                    o.getDouble("total"),
                    it.keys().asSequence().associateWith { k -> it.getDouble(k) },
                )
            }.getOrNull()
        }
        set(v) {
            val st = store ?: return
            if (v == null) { st.edit().remove("pending").commit(); return }
            val o = JSONObject()
                .put("since", v.since.toString())
                .put("known", JSONArray(v.known.toList()))
                .put("customer", v.customerId ?: "")
                .put("total", v.total)
                .put("items", JSONObject(v.items as Map<*, *>))
            st.edit().putString("pending", o.toString()).commit()
        }

    /** Saved on the phone so the cart survives leaving the app (Android may close it in the background). */
    fun save() {
        val st = store ?: return
        val arr = JSONArray()
        lines.forEach { l ->
            val p = l.product
            arr.put(JSONObject()
                .put("id", p.id).put("name", p.name).put("category", p.category).put("brand", p.brand)
                .put("model", p.model).put("barcode", p.barcode).put("sku", p.sku).put("location", p.location)
                .put("qty", p.qty).put("minQty", p.minQty).put("cost", p.cost).put("price", p.price)
                .put("price2", p.price2).put("isService", p.isService)
                .put("lineQty", l.qty).put("unitPrice", l.unitPrice))
        }
        st.edit().putString("lines", arr.toString()).putBoolean("wholesale", wholesale).apply()
    }

    private fun restore() {
        val st = store ?: return
        wholesale = st.getBoolean("wholesale", false)
        val arr = runCatching { JSONArray(st.getString("lines", "[]")) }.getOrNull() ?: return
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val p = Product(
                o.getString("id"), o.optString("name"), o.optString("category"), o.optString("brand"),
                o.optString("model"), o.optString("barcode"), o.optString("sku"), o.optString("location"),
                o.optDouble("qty", 0.0), o.optDouble("minQty", 0.0), o.optDouble("cost", 0.0),
                o.optDouble("price", 0.0), o.optDouble("price2", 0.0), o.optBoolean("isService", false),
            )
            lines.add(CartLine(p, o.optDouble("lineQty", 1.0), o.optDouble("unitPrice", p.price)))
        }
    }

    fun priceOf(p: Product) = if (wholesale && p.price2 > 0) p.price2 else p.price
    val subtotal: Double get() = lines.sumOf { it.qty * it.unitPrice }

    /** Returns an error message, or null when added. */
    fun add(p: Product): String? {
        val i = lines.indexOfFirst { it.product.id == p.id }
        val newQty = (if (i >= 0) lines[i].qty else 0.0) + 1
        if (!p.isService && newQty > p.qty) return tr("الكمية المتوفرة من «{0}»: {1}", p.name, qty(p.qty))
        if (i >= 0) lines[i] = lines[i].copy(qty = newQty) else lines.add(CartLine(p, 1.0, priceOf(p)))
        return null
    }

    fun setQty(i: Int, q: Double): String? {
        val l = lines[i]
        if (q <= 0) { lines.removeAt(i); return null }
        if (!l.product.isService && q > l.product.qty) return tr("الكمية المتوفرة: {0}", qty(l.product.qty))
        lines[i] = l.copy(qty = q)
        return null
    }

    fun toggleWholesale(on: Boolean) {
        wholesale = on
        for (i in lines.indices) lines[i] = lines[i].copy(unitPrice = priceOf(lines[i].product))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PosScreen(repo: Repo, shop: Shop, pos: PosState, onAuthLost: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val cur = shop.currency
    var q by remember { mutableStateOf("") }
    var editIndex by remember { mutableStateOf<Int?>(null) }
    var checkout by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var lastSale by remember { mutableStateOf<SaleResult?>(null) }
    var showSale by remember { mutableStateOf<String?>(null) }
    var unknownCode by remember { mutableStateOf<String?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    var newProduct by remember { mutableStateOf<String?>(null) } // barcode to prefill
    val l = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedProducts() }) { repo.products() }
    // Boxes (desktop 1.16.5): tells the seller which box to take each piece from.
    val boxL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedBoxes() }) { repo.boxes() }
    val boxes = (boxL.state as? Load.Ok)?.value.orEmpty()
    val products = (l.state as? Load.Ok)?.value.orEmpty()
    val roleL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedRole() }) { repo.role() }
    val role = (roleL.state as? Load.Ok)?.value

    fun addAndReport(p: Product) {
        pos.add(p)?.let { toast(ctx, it) }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { res ->
        val code = res.contents ?: return@rememberLauncherForActivityResult
        val hit = products.firstOrNull { it.barcode == code || it.sku == code }
        if (hit != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            addAndReport(hit)
        } else if (role != null && role != "technician") unknownCode = code
        else toast(ctx, tr("لا يوجد منتج بهذا الباركود"))
    }

    if (history) {
        SalesHistoryScreen(repo, shop, onAuthLost) { changed ->
            history = false
            if (changed) l.reload()
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, textStyle = freeText,
            placeholder = { Text(tr("ابحث عن منتج لإضافته")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                Row {
                    if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Clear, tr("مسح")) }
                    IconButton(onClick = {
                        scanner.launch(ScanOptions().setPrompt(tr("امسح باركود المنتج")).setBeepEnabled(true).setOrientationLocked(true))
                    }) { Icon(Icons.Filled.QrCodeScanner, tr("مسح الباركود"), tint = HP.Primary) }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        )
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Segmented(
                listOf(
                    Triple("retail", tr("سعر التجزئة"), HP.Primary to HP.Primary50),
                    Triple("wholesale", tr("سعر الجملة"), HP.Primary to HP.Primary50),
                ),
                selected = if (pos.wholesale) "wholesale" else "retail",
                onSelect = { pos.toggleWholesale(it == "wholesale") },
            )
        }

        Box(Modifier.weight(1f)) {
            if (q.isNotBlank()) {
                LoadView(l) { all ->
                    val needle = q.trim().lowercase()
                    val hits = all.filter { p ->
                        listOf(p.name, p.brand, p.model, p.barcode, p.sku).any { it.lowercase().contains(needle) }
                    }.take(40)
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hits.isEmpty()) item { EmptyState(tr("لا توجد نتائج"), Icons.Filled.SearchOff) }
                        items(hits, key = { it.id }) { p ->
                            Card(Modifier.clickable { addAndReport(p); q = "" }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ProductBadge(p)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(bidi(p.name), fontWeight = FontWeight.SemiBold, maxLines = 2)
                                        Text(money(pos.priceOf(p), cur), color = HP.Primary, fontSize = 13.sp)
                                        PlaceLine(p, boxes[p.id])
                                    }
                                    when {
                                        p.isService -> Pill(tr("خدمة"), HP.Primary50, HP.Primary)
                                        p.qty <= 0 -> Pill(tr("نفد"), HP.Danger50, HP.Danger)
                                        else -> Pill(qty(p.qty), if (p.low) HP.Warning50 else HP.Success50, if (p.low) HP.Warning else HP.Success)
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (pos.lines.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    EmptyState(tr("السلة فارغة\nابحث عن منتج أو امسح الباركود"), Icons.Filled.ShoppingCart)
                    lastSale?.id?.let { id ->
                        OutlinedButton(onClick = { showSale = id }) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, null); Spacer(Modifier.width(6.dp))
                            Text(lastSale?.number?.let { tr("عرض آخر فاتورة N° {0}", it) } ?: tr("عرض آخر فاتورة"))
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(pos.lines, key = { _, it -> it.product.id }) { i, line ->
                        CartRow(line, boxes[line.product.id], cur,
                            onMinus = { pos.setQty(i, line.qty - 1)?.let { toast(ctx, it) } },
                            onPlus = { pos.setQty(i, line.qty + 1)?.let { toast(ctx, it) } },
                            onEdit = { editIndex = i },
                        )
                    }
                }
            }
        }

        // Sales made without a connection, waiting to be sent.
        val waiting = SaleQueue.of(repo.sb.baseUrl)
        if (waiting.isNotEmpty()) {
            val failed = waiting.count { it.error != null }
            Row(
                Modifier.fillMaxWidth().background(if (failed > 0) HP.Danger50 else HP.Warning50)
                    .clickable { showQueue = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (SaleQueue.sending) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Filled.CloudUpload, null, tint = if (failed > 0) HP.Danger else HP.Warning)
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("{0} بيعة بانتظار الإرسال", waiting.size) + if (failed > 0) "  •  " + tr("{0} مرفوضة", failed) else "",
                    color = if (failed > 0) HP.Danger else HP.Warning, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(tr("عرض"), color = HP.Primary, fontSize = 13.sp)
            }
        }

        // Totals bar: fixed at the bottom, tinted so the amount stands out.
        HorizontalDivider(color = HP.Border)
        Column(
            Modifier.fillMaxWidth().background(HP.Primary50).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("{0} منتج", pos.lines.size), color = HP.Muted, fontWeight = FontWeight.SemiBold)
                Text(money(pos.subtotal, cur), fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = HP.Primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pos.lines.isNotEmpty()) TextButton(onClick = { pos.lines.clear() }) { Text(tr("إفراغ"), color = HP.Danger) }
                else OutlinedButton(onClick = { history = true }, modifier = Modifier.height(50.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, null); Spacer(Modifier.width(6.dp)); Text(tr("سجل المبيعات"))
                }
                Button(
                    onClick = { checkout = true }, enabled = pos.lines.isNotEmpty(),
                    modifier = Modifier.weight(1f).height(50.dp),
                ) { Text(tr("إتمام البيع"), fontSize = 16.sp) }
            }
        }
    }

    editIndex?.let { i ->
        if (i < pos.lines.size) EditLineDialog(pos.lines[i], cur, onDismiss = { editIndex = null }) { newQty, newPrice ->
            val err = pos.setQty(i, newQty)
            if (err != null) toast(ctx, err) else {
                if (newQty > 0 && i < pos.lines.size) pos.lines[i] = pos.lines[i].copy(unitPrice = newPrice)
                editIndex = null
            }
        } else editIndex = null
    }

    if (checkout) CheckoutDialog(
        repo, shop, pos, onAuthLost, onDismiss = { checkout = false },
        onQueued = {
            checkout = false
            pos.lines.clear()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toast(ctx, tr("حُفظت البيعة ⏳ وستُرسل عند عودة الاتصال"))
        },
    ) { sale ->
        val number = sale.number
        lastSale = sale
        checkout = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        pos.lines.clear()
        toast(ctx, if (number != null) tr("تم البيع ✅ فاتورة رقم {0}", number) else tr("تم البيع ✅"))
        l.reload() // fresh stock
        boxL.reload()
    }

    if (showQueue) QueueDialog(repo, shop, pos, onDismiss = { showQueue = false })

    showSale?.let { id ->
        SaleViewDialog(repo, shop, id, onAuthLost, onClose = { showSale = null }) { l.reload() }
    }

    unknownCode?.let { code ->
        AlertDialog(
            onDismissRequest = { unknownCode = null },
            title = { Text(tr("لا يوجد منتج بهذا الباركود")) },
            text = { Text("\u2066$code\u2069", fontWeight = FontWeight.SemiBold) },
            confirmButton = { ActionButton(tr("إضافة كمنتج جديد"), HP.Primary) { unknownCode = null; newProduct = code } },
            dismissButton = { TextButton(onClick = { unknownCode = null }) { Text(tr("إلغاء")) } },
        )
    }

    newProduct?.let { code ->
        ProductFormDialog(
            repo, shop, null, role == "admin", onAuthLost, initialBarcode = code,
            onDismiss = { newProduct = null },
            // An existing product with that code or name: put it in the cart instead.
            onOpenExisting = { p -> newProduct = null; addAndReport(p) },
        ) { saved ->
            newProduct = null
            l.reload()
            addAndReport(saved)
        }
    }
}

@Composable
private fun CartRow(line: CartLine, rows: List<BoxRow>?, cur: String, onMinus: () -> Unit, onPlus: () -> Unit, onEdit: () -> Unit) {
    Card(Modifier.clickable(onClick = onEdit)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductBadge(line.product)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(bidi(line.product.name), fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text("${money(line.unitPrice, cur)} × ${qty(line.qty)}", color = HP.Muted, fontSize = 12.sp)
                Text(money(line.unitPrice * line.qty, cur), color = HP.Primary, fontWeight = FontWeight.Bold)
                val picks = if (line.product.isService) emptyList() else boxTake(rows, line.qty)
                if (picks.isNotEmpty()) picks.forEach { b ->
                    Text(
                        "📦 " + tr("خذ {0} من العلبة {1} (يبقى {2})", qty(b.qty), ltr(b.box), qty(b.rest)),
                        color = HP.Warning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                } else if (!line.product.isService) PlaceLine(line.product, null)
            }
            IconButton(onClick = onMinus) { Icon(if (line.qty <= 1) Icons.Filled.Delete else Icons.Filled.Remove, tr("إنقاص"), tint = HP.Danger) }
            Text(qty(line.qty), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            IconButton(onClick = onPlus) { Icon(Icons.Filled.Add, tr("زيادة"), tint = HP.Primary) }
        }
    }
}

@Composable
private fun EditLineDialog(line: CartLine, cur: String, onDismiss: () -> Unit, onSave: (Double, Double) -> Unit) {
    var q by remember { mutableStateOf(numInput(line.qty)) }
    var price by remember { mutableStateOf(numInput(line.unitPrice)) }
    val p = line.product
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(bidi(p.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    q, { q = it }, label = { Text(tr("الكمية")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    price, { price = it }, label = { Text(tr("سعر الوحدة")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                KV(tr("سعر التجزئة"), money(p.price, cur))
                if (p.price2 > 0) KV(tr("سعر الجملة"), money(p.price2, cur))
                if (!p.isService) KV(tr("المتوفر"), qty(p.qty))
                val pr = price.toNum()
                if (pr != null && pr < p.cost) Text(tr("⚠️ السعر أقل من سعر الشراء"), color = HP.Danger, fontSize = 12.sp)
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), HP.Primary) {
                val nq = q.toNum(); val np = price.toNum()
                if (nq == null || np == null || np < 0) return@ActionButton
                onSave(nq, np)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(0.0, line.unitPrice) }) { Text(tr("حذف"), color = HP.Danger) }
                TextButton(onClick = onDismiss) { Text(tr("إلغاء")) }
            }
        },
    )
}

private fun String.toNum(): Double? = trim().replace(',', '.').toDoubleOrNull()

private class CheckoutData(val customers: List<Customer>, val balances: Map<String, Double>, val role: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheckoutDialog(
    repo: Repo, shop: Shop, pos: PosState, onAuthLost: () -> Unit,
    onDismiss: () -> Unit, onQueued: () -> Unit = {}, onDone: (SaleResult) -> Unit,
) {
    val ctx = LocalContext.current
    val cur = shop.currency
    val scope = rememberCoroutineScope()
    val data = rememberLoad(onAuthLost = onAuthLost) {
        coroutineScope {
            val c = async { repo.customers().values.filter { !it.archived }.sortedBy { it.name } }
            val b = async { repo.customerBalances() }
            val r = async { repo.role() }
            CheckoutData(c.await(), b.await(), r.await())
        }
    }
    var customer by remember { mutableStateOf<Customer?>(null) }
    var cq by remember { mutableStateOf("") }
    var discount by remember { mutableStateOf("") }
    var paidText by remember { mutableStateOf<String?>(null) } // null = pay full total
    var method by remember { mutableStateOf("cash") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var limitAck by remember { mutableStateOf(false) }
    // Shown after a connection problem: keep the sale on the phone and send it later.
    var canQueue by remember { mutableStateOf(false) }

    val subtotal = pos.subtotal
    val disc = discount.toNum()?.coerceAtLeast(0.0) ?: 0.0
    val total = (subtotal - disc).coerceAtLeast(0.0)
    val paid = paidText?.toNum()?.coerceAtLeast(0.0) ?: total
    val d = (data.state as? Load.Ok)?.value
    val balance = customer?.let { d?.balances?.get(it.id) } ?: 0.0
    val after = balance + total - paid
    val limit = customer?.creditLimit ?: 0.0
    val overLimit = customer != null && limit > 0 && after > limit && after > balance

    var changes by remember { mutableStateOf<List<CartChange>?>(null) }
    var addNew by remember { mutableStateOf(false) }
    if (addNew) NewCustomerDialog(repo, onAuthLost, initialName = cq, onDismiss = { addNew = false }) { c ->
        addNew = false
        customer = c; cq = ""; limitAck = false
    }

    /** Sends the sale as the cart is now (called after the check, or when the user keeps the cart prices). */
    suspend fun submit() {
        busy = true
        val c = customer
        val lines = pos.lines.toList()
        val items = lines.groupBy { it.product.id }.mapValues { e -> e.value.sumOf { it.qty } }
        try {
            // 1) An earlier attempt may have been saved although the phone got no answer.
            pos.pending?.let { pd ->
                val found = try {
                    repo.findSavedSale(pd.since, pd.known, pd.customerId, pd.total, pd.items)
                } catch (_: Exception) { throw ApiException(0, "CHECK_FAILED") }
                pos.pending = null
                if (found != null) {
                    toast(ctx, tr("البيعة السابقة سُجّلت فعلًا، لم تُرسل مرة ثانية."))
                    onDone(found)
                    busy = false
                    return
                }
            }
            // 2) Note what exists now, then send.
            val since = Instant.now().minusSeconds(600)
            val known = repo.saleIdsSince(since)
            pos.pending = PosState.Pending(since, known, c?.id, total, items)
            val res: SaleResult = try {
                repo.createSale(c?.id, disc, minOf(paid, total), method, lines)
            } catch (e: ApiException) {
                if (!isConnectionError(e)) { pos.pending = null; throw e }
                // 3) Connection lost: look for the sale before reporting anything.
                val found = try {
                    repo.findSavedSale(since, known, c?.id, total, items)
                } catch (_: Exception) { throw ApiException(0, "CHECK_FAILED") }
                pos.pending = null
                found ?: throw ApiException(0, "NOT_SAVED")
            }
            pos.pending = null
            val extra = if (c != null) (paid - total).coerceAtLeast(0.0) else 0.0
            if (c != null && extra > 0.009) {
                try { repo.extraPayment(c.id, extra, method, res) } catch (e: Exception) {
                    toast(ctx, tr("تم البيع، لكن لم تُسجَّل دفعة الدين السابق: {0}", errorText(e)))
                }
            }
            onDone(res)
        } catch (e: Exception) {
            err = errorText(e)
            canQueue = e is ApiException && isConnectionError(e)
        }
        busy = false
    }

    /** Puts the sale in the waiting queue (sent automatically when the connection is back). */
    fun queueIt() {
        val c = customer
        val lines = pos.lines.toList()
        val items = lines.groupBy { it.product.id }.mapValues { e -> e.value.sumOf { it.qty } }
        // An unconfirmed attempt of this same cart: keep its snapshot so the sender checks it first.
        val pd = pos.pending?.takeIf { it.customerId == c?.id && Math.abs(it.total - total) < 0.01 && sameItems(it.items, items) }
        SaleQueue.add(
            QueuedSale(
                SaleQueue.newId(), repo.sb.baseUrl, System.currentTimeMillis(), c?.id, c?.name,
                disc, minOf(paid, total), total, method,
                lines.map { QLine(it.product.id, it.product.name, it.qty, it.unitPrice) },
                since = pd?.since, known = pd?.known,
            )
        )
        if (pd != null) pos.pending = null
        onQueued()
    }

    changes?.let { list ->
        AlertDialog(
            onDismissRequest = { changes = null },
            title = { Text(tr("تغيّرت بعض المنتجات")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("تم تعديلها من جهاز آخر منذ وضعها في السلة:"), color = HP.Muted, fontSize = 13.sp)
                    list.forEach { ch -> Text("• " + ch.message(cur), fontSize = 14.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = { applyChanges(pos, list); changes = null }) { Text(tr("تحديث السلة"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { changes = null; scope.launch { submit() } }) { Text(tr("البيع بأسعار السلة")) }
            },
        )
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("إتمام البيع")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KV(tr("المجموع"), money(subtotal, cur))
                OutlinedTextField(
                    discount, { discount = it }, label = { Text(tr("التخفيض")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("الإجمالي"), fontWeight = FontWeight.Bold)
                    Text(money(total, cur), fontWeight = FontWeight.ExtraBold, color = HP.Primary, fontSize = 24.sp)
                }
                HorizontalDivider()

                // Customer
                Text(tr("الزبون"), fontWeight = FontWeight.SemiBold)
                if (customer != null) {
                    Row(
                        Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(10.dp)).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(bidi(customer!!.name), fontWeight = FontWeight.SemiBold)
                            if (balance > 0.009) Text(tr("دين سابق: {0}", money(balance, cur)), color = HP.Danger, fontSize = 12.sp)
                        }
                        IconButton(onClick = { customer = null; limitAck = false }) { Icon(Icons.Filled.Clear, tr("إزالة")) }
                    }
                } else {
                    Text(tr("زبون عابر (الدفع كامل)"), color = HP.Muted, fontSize = 13.sp)
                    OutlinedTextField(
                        cq, { cq = it }, singleLine = true, textStyle = freeText, placeholder = { Text(tr("ابحث عن زبون للبيع بالدين")) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { addNew = true }) {
                        Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(6.dp)); Text(tr("+ زبون جديد"))
                    }
                    if (cq.isNotBlank()) {
                        when (val s = data.state) {
                            is Load.Loading -> CircularProgressIndicator(Modifier.size(22.dp))
                            is Load.Err -> Text(errorText(s.error), color = HP.Danger, fontSize = 12.sp)
                            is Load.Ok -> {
                                val n = cq.trim().lowercase()
                                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                                    s.value.customers.filter { it.name.lowercase().contains(n) || it.phone.contains(n) }.take(8).forEach { c ->
                                        Text(
                                            bidi(c.name) + if (c.phone.isNotBlank()) "  •  ⁦${c.phone}⁩" else "",
                                            Modifier.fillMaxWidth().clickable { customer = c; cq = ""; limitAck = false }.padding(vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()

                AmountField(paidText ?: numInput(total), { paidText = it; limitAck = false }, tr("المدفوع"), cur, color = HP.Success)
                when {
                    paid > total && customer == null -> KV(tr("الباقي للزبون"), money(paid - total, cur))
                    paid > total -> Text(tr("الزائد {0} يُخصم من دينه السابق", money(paid - total, cur)), color = HP.Success, fontSize = 12.sp)
                    paid < total && customer != null -> Text(tr("يُسجَّل {0} دينًا على الزبون", money(total - paid, cur)), color = HP.Warning, fontSize = 12.sp)
                }
                MethodPicker(method) { method = it }
                if (overLimit) Text(
                    tr("⚠️ {0} سيتجاوز سقف الدين ({1}). الرصيد بعد البيع: {2}", customer!!.name, money(limit, cur), money(after, cur)) +
                        if (d?.role != "admin") tr("\nفقط المدير يمكنه تجاوز السقف.") else "",
                    color = HP.Danger, fontSize = 12.sp,
                )
                err?.let { Text(it, color = HP.Danger) }
                if (canQueue && !busy) {
                    OutlinedButton(onClick = { queueIt() }, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("حفظ للإرسال عند عودة الاتصال"))
                    }
                    Text(
                        tr("تُحفظ البيعة على الهاتف وتُرسل تلقائيًا بنفس الحماية من التكرار. رقم الفاتورة يُعطى عند الإرسال.") +
                            if (customer != null && paid > total + 0.009) "\n" + tr("الزائد عن الفاتورة لا يُسجَّل الآن؛ سجّله دفعةً عند عودة الاتصال.") else "",
                        color = HP.Muted, fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            ActionButton(
                if (limitAck) tr("متابعة رغم السقف") else tr("تأكيد البيع"),
                if (limitAck) HP.Danger else HP.Success,
                enabled = d != null, busy = busy,
                onClick = {
                    err = null
                    if (customer == null && paid < total) { err = tr("الزبون العابر يجب أن يدفع المبلغ كاملاً. اختر زبونًا للبيع بالدين."); return@ActionButton }
                    if (overLimit) {
                        if (d?.role != "admin") { err = tr("تم تجاوز سقف الدين."); return@ActionButton }
                        if (!limitAck) { limitAck = true; err = tr("اضغط مرة أخرى للمتابعة رغم تجاوز السقف."); return@ActionButton }
                    }
                    busy = true
                    scope.launch {
                        // Check the cart against the current prices/stock (they may have changed on the desktop).
                        val found = try {
                            checkCart(repo, pos)
                        } catch (e: Exception) {
                            err = errorText(e); canQueue = e is ApiException && isConnectionError(e)
                            busy = false; return@launch
                        }
                        if (found.isNotEmpty()) { changes = found; busy = false; return@launch }
                        submit()
                    }
                },
            )
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

/** One difference between the cart and the product as it is now in the database. */
private class CartChange(val line: CartLine, val now: Product?, val removed: Boolean) {
    fun message(cur: String): String {
        val name = line.product.name
        val n = now
        return when {
            removed || n == null -> tr("«{0}» لم يعد موجودًا في المخزون", name)
            n.price != line.product.price || n.price2 != line.product.price2 -> {
                val old = if (n.price != line.product.price) line.product.price else line.product.price2
                val new = if (n.price != line.product.price) n.price else n.price2
                tr("سعر «{0}» تغيّر من {1} إلى {2}", name, money(old, cur), money(new, cur))
            }
            else -> tr("«{0}»: المتوفر الآن {1} فقط", name, qty(n.qty))
        }
    }
}

private suspend fun checkCart(repo: Repo, pos: PosState): List<CartChange> {
    val lines = pos.lines.toList()
    val now = repo.productsByIds(lines.map { it.product.id })
    return lines.mapNotNull { l ->
        val cur = now[l.product.id]
        val p = cur?.first
        when {
            cur == null || cur.second -> CartChange(l, p, removed = true)
            p!!.price != l.product.price || p.price2 != l.product.price2 -> CartChange(l, p, removed = false)
            !p.isService && p.qty < l.qty -> CartChange(l, p, removed = false)
            else -> null
        }
    }
}

/**
 * Brings the cart up to date: new product data, and the new price unless the seller had typed
 * a price by hand. Removed products are taken out; quantities are left for the seller to adjust.
 */
private fun applyChanges(pos: PosState, list: List<CartChange>) {
    list.forEach { ch ->
        val i = pos.lines.indexOfFirst { it.product.id == ch.line.product.id }
        if (i < 0) return@forEach
        val l = pos.lines[i]
        val n = ch.now
        if (ch.removed || n == null) { pos.lines.removeAt(i); return@forEach }
        val typedByHand = l.unitPrice != pos.priceOf(l.product)
        pos.lines[i] = l.copy(product = n, unitPrice = if (typedByHand) l.unitPrice else pos.priceOf(n))
    }
}

/** On app start: settle a sale left unconfirmed (app closed or connection lost while selling). */
suspend fun settlePendingSale(repo: Repo, pos: PosState, ctx: android.content.Context) {
    val pd = pos.pending ?: return
    val found = try {
        repo.findSavedSale(pd.since, pd.known, pd.customerId, pd.total, pd.items)
    } catch (_: Exception) { return } // still offline: try again next time
    pos.pending = null
    if (found != null) {
        pos.lines.clear()
        toast(ctx, if (found.number != null) tr("آخر بيعة سُجّلت فعلًا ✅ فاتورة رقم {0}", found.number) else tr("آخر بيعة سُجّلت فعلًا ✅"))
    }
}

/** Sales waiting for the connection: send now, or deal with one the server refused. */
@Composable
private fun QueueDialog(repo: Repo, shop: Shop, pos: PosState, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = shop.currency
    val list = SaleQueue.of(repo.sb.baseUrl)
    var confirmDelete by remember { mutableStateOf<QueuedSale?>(null) }
    val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("بانتظار الإرسال")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (list.isEmpty()) Text(tr("كل البيعات أُرسلت ✅"), color = HP.Success)
                list.forEach { q ->
                    Card {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(bidi(q.customerName ?: tr("زبون عابر")), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(money(q.total, cur), color = HP.Primary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                ltr(java.time.Instant.ofEpochMilli(q.at).atZone(java.time.ZoneId.systemDefault()).format(fmt)) +
                                    "  •  " + q.lines.joinToString("، ") { bidi(it.name) + " ×" + qty(it.qty) },
                                color = HP.Muted, fontSize = 12.sp, maxLines = 2,
                            )
                            if (q.error != null) {
                                Text(tr("رفضها الخادم: {0}", errorText(Exception(q.error))), color = HP.Danger, fontSize = 12.sp)
                                Row {
                                    TextButton(onClick = { SaleQueue.retry(q.id) }) { Text(tr("إعادة المحاولة")) }
                                    TextButton(onClick = {
                                        // Back to the cart to fix it (cart lines are kept).
                                        val prods = repo.cachedProducts().orEmpty().associateBy { it.id }
                                        q.lines.forEach { l ->
                                            val p = prods[l.productId] ?: Product(l.productId, l.name, "", "", "", "", "", "", l.qty, 0.0, 0.0, l.unitPrice, 0.0, false)
                                            pos.lines.add(CartLine(p, l.qty, l.unitPrice))
                                        }
                                        SaleQueue.remove(q.id)
                                        onDismiss()
                                    }) { Text(tr("إعادة للسلة")) }
                                    TextButton(onClick = { confirmDelete = q }) { Text(tr("حذف"), color = HP.Danger) }
                                }
                            } else Text(tr("بانتظار الاتصال…"), color = HP.Warning, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            ActionButton(tr("إرسال الآن"), HP.Primary, enabled = list.any { it.error == null }, busy = SaleQueue.sending) {
                scope.launch {
                    val n = SaleQueue.flush(repo)
                    toast(ctx, if (n > 0) tr("أُرسلت {0} بيعة ✅", n) else if (Net.offline) tr("لا يوجد اتصال بعد.") else tr("لم تُرسل أي بيعة."))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
    )
    confirmDelete?.let { q ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr("حذف البيعة المنتظرة؟")) },
            text = { Text(tr("لن تُسجَّل هذه البيعة ({0}) في الحاسوب.", money(q.total, cur))) },
            confirmButton = { ActionButton(tr("حذف"), HP.Danger) { SaleQueue.remove(q.id); confirmDelete = null } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("إلغاء")) } },
        )
    }
}

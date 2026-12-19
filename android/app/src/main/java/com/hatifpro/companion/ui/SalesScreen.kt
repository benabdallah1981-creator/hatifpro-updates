package com.hatifpro.companion.ui

import com.hatifpro.companion.data.waPhone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.METHOD_LABEL
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.SaleFull
import com.hatifpro.companion.data.SaleLine
import com.hatifpro.companion.data.SaleRow
import com.hatifpro.companion.data.Shop
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.floor

private val dtFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Local date and time of a database timestamp. */
fun dateTime(iso: String): String = try {
    OffsetDateTime.parse(Repo.normalizeIso(iso)).atZoneSameInstant(ZoneId.systemDefault()).format(dtFmt)
} catch (_: Exception) { iso.take(16).replace('T', ' ') }

/** Who may edit / delete invoices: the admin, or a seller when the desktop settings allow it. */
class SalePerms(val isAdmin: Boolean, val canEdit: Boolean, val canDelete: Boolean)

fun salePerms(role: String?, shop: Shop): SalePerms {
    val admin = role == "admin"
    return SalePerms(
        admin,
        admin || (role == "seller" && shop.sellerCanEditSales),
        admin || (role == "seller" && shop.sellerCanDeleteSales),
    )
}

private val SALE_PERIODS get() = listOf(
    "today" to tr("اليوم"), "yesterday" to tr("أمس"), "week" to tr("7 أيام"), "month" to tr("هذا الشهر"), "3m" to tr("3 أشهر"),
)

private fun shortDay(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM", java.util.Locale.US))

/** From/to dates in one calendar; future days cannot be chosen. Both days count in full. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RangeDialog(from: Long?, to: Long?, onDismiss: () -> Unit, onPick: (Long, Long) -> Unit) {
    val todayMs = (LocalDate.now().toEpochDay() + 1) * 86_400_000L
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = from?.let { it * 86_400_000L },
        initialSelectedEndDateMillis = to?.let { it * 86_400_000L },
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis < todayMs
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    state.selectedStartDateMillis?.let { ms ->
                        val a = Math.floorDiv(ms, 86_400_000L)
                        val b = state.selectedEndDateMillis?.let { Math.floorDiv(it, 86_400_000L) } ?: a
                        onPick(minOf(a, b), maxOf(a, b))
                    }
                },
            ) { Text(tr("اختيار")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } },
    ) {
        DateRangePicker(
            state = state, modifier = Modifier.weight(1f),
            title = { Text(tr("فترة محددة"), Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
        )
    }
}

/** Paid / partly paid / on credit, with its colours. */
@Composable
private fun SaleStatus(s: SaleRow) {
    val rest = s.total - s.paid
    when {
        rest <= 0.009 -> Pill(tr("مدفوعة"), HP.Success50, HP.Success)
        s.paid > 0.009 -> Pill(tr("جزئية"), HP.Warning50, HP.Warning)
        else -> Pill(tr("دين"), HP.Danger50, HP.Danger)
    }
}

/** Desktop "المبيعات" page: invoices of a period, searchable by number, customer or product. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesHistoryScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit, onClose: (changed: Boolean) -> Unit) {
    val cur = shop.currency
    var period by rememberSaveable { mutableStateOf("today") }
    // Chosen range (epoch days, both included) for «فترة محددة».
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customTo by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickRange by remember { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    var changed by remember { mutableStateOf(false) }
    BackHandler { onClose(changed) }
    if (pickRange) RangeDialog(customFrom, customTo, onDismiss = { pickRange = false }) { a, b ->
        customFrom = a; customTo = b; period = "custom"; pickRange = false
    }

    val l = rememberLoad(period, customFrom, customTo, onAuthLost = onAuthLost) {
        val today = LocalDate.now()
        val cf = customFrom; val ct = customTo
        if (period == "custom" && cf != null && ct != null)
            return@rememberLoad repo.salesBetween(LocalDate.ofEpochDay(cf), LocalDate.ofEpochDay(ct).plusDays(1))
        if (period == "yesterday") return@rememberLoad repo.salesBetween(today.minusDays(1), today)
        val from = when (period) {
            "week" -> today.minusDays(6)
            "month" -> today.withDayOfMonth(1)
            "3m" -> today.minusMonths(3)
            else -> today
        }
        repo.salesBetween(from, today.plusDays(1))
    }
    val roleL = rememberLoad(onAuthLost = onAuthLost) { repo.role() }
    val perms = salePerms((roleL.state as? Load.Ok)?.value, shop)
    // Items come after the list, so the invoices show at once.
    val ids = (l.state as? Load.Ok)?.value?.sales?.map { it.id }
    val linesL = rememberLoad(ids, onAuthLost = onAuthLost) { if (ids == null) emptyMap() else repo.linesOf(ids) }
    val allLines = (linesL.state as? Load.Ok)?.value.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = { onClose(changed) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Text(tr("سجل المبيعات"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SALE_PERIODS.forEach { (k, t) -> FilterChip(selected = period == k, onClick = { period = k }, label = { Text(t) }) }
            val cf = customFrom; val ct = customTo
            FilterChip(
                selected = period == "custom", onClick = { pickRange = true },
                label = {
                    Text(
                        if (cf != null && ct != null) "📅 " + ltr(shortDay(cf) + " – " + shortDay(ct))
                        else "📅 " + tr("فترة محددة")
                    )
                },
            )
        }
        OutlinedTextField(
            q, { q = it }, singleLine = true, textStyle = freeText,
            placeholder = { Text(tr("رقم الفاتورة، الزبون أو المنتج")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Clear, tr("مسح")) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        )
        LoadView(l) { page ->
            val n = q.trim().lowercase()
            fun custName(s: SaleRow) = s.customerId?.let { page.customers[it]?.name } ?: tr("زبون عابر")
            val shown = page.sales.filter { s ->
                n.isEmpty() || listOf(
                    s.number.toString(), custName(s), allLines[s.id].orEmpty().joinToString(" ") { it.name },
                ).joinToString(" ").lowercase().contains(n)
            }
            val total = shown.sumOf { it.total }
            val rest = shown.sumOf { (it.total - it.paid).coerceAtLeast(0.0) }
            val profit = shown.sumOf { s ->
                allLines[s.id].orEmpty().sumOf { (it.unitPrice - (it.unitCost ?: 0.0)) * it.qty } - s.discount
            }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(12.dp)).padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(tr("{0} فاتورة", shown.size), color = HP.Muted, fontSize = 12.sp)
                                Text(money(total, cur), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = HP.Primary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (perms.isAdmin && linesL.state is Load.Ok) Text(tr("الربح: {0}", money(profit, cur)), color = HP.Success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                if (rest > 0.009) Text(tr("غير مدفوع: {0}", money(rest, cur)), color = HP.Danger, fontSize = 13.sp)
                            }
                        }
                    }
                    if (shown.isEmpty()) item { EmptyState(tr("لا توجد فواتير في هذه الفترة"), Icons.AutoMirrored.Filled.ReceiptLong) }
                    items(shown, key = { it.id }) { s ->
                        Card(Modifier.clickable { open = s.id }) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("N° ${s.number}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    SaleStatus(s)
                                }
                                Text(bidi(custName(s)), fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    allLines[s.id].orEmpty().joinToString("، ") { bidi(it.name) },
                                    color = HP.Muted, fontSize = 12.sp, maxLines = 1,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(ltr(dateTime(s.createdAt)), color = HP.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(money(s.total, cur), color = HP.Primary, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    open?.let { id ->
        SaleViewDialog(repo, shop, id, onAuthLost, onClose = { open = null }) {
            changed = true
            l.reload()
        }
    }
}

private class SaleView(val full: SaleFull?, val customer: Customer?, val role: String)

/**
 * One invoice: lines, totals, WhatsApp; edit and delete for whoever the desktop allows.
 * [onChanged] is called after an edit or a delete.
 */
@Composable
fun SaleViewDialog(repo: Repo, shop: Shop, saleId: String, onAuthLost: () -> Unit, onClose: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val cur = shop.currency
    var reload by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<SaleFull?>(null) }
    var deleting by remember { mutableStateOf<SaleFull?>(null) }
    val l = rememberLoad(saleId, reload, onAuthLost = onAuthLost) {
        coroutineScope {
            val f = async { repo.saleFull(saleId) }
            val r = async { repo.role() }
            val full = f.await()
            SaleView(full, full?.sale?.customerId?.let { repo.customer(it) }, r.await())
        }
    }
    val v = (l.state as? Load.Ok)?.value
    val perms = salePerms(v?.role, shop)

    AlertDialog(
        onDismissRequest = onClose,
        title = {
            val n = v?.full?.sale?.number
            Text(if (n != null) tr("فاتورة بيع N° {0}", n) else tr("فاتورة بيع"))
        },
        text = {
            when (val st = l.state) {
                is Load.Loading -> CircularProgressIndicator()
                is Load.Err -> Text(errorText(st.error), color = HP.Danger)
                is Load.Ok -> {
                    val f = st.value.full
                    if (f == null) Text(tr("الفاتورة غير موجودة (ربما حُذفت)."), color = HP.Muted)
                    else Column(Modifier.verticalScroll(rememberScrollState())) {
                        val s = f.sale
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bidi(st.value.customer?.name ?: tr("زبون عابر")), fontWeight = FontWeight.SemiBold)
                            Text(ltr(dateTime(s.createdAt)), color = HP.Muted, fontSize = 12.sp)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        f.lines.forEach {
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(bidi(it.name), fontSize = 13.sp)
                                    if (perms.isAdmin && it.unitCost != null) Text(
                                        tr("التكلفة: {0}", money(it.unitCost, cur)), fontSize = 11.sp, color = HP.Muted,
                                    )
                                }
                                Text("${qty(it.qty)} × ${money(it.unitPrice, cur)}", fontSize = 13.sp, color = HP.Muted)
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        KV(tr("المجموع"), money(s.subtotal, cur))
                        if (s.discount > 0) KV(tr("التخفيض"), money(s.discount, cur))
                        KV(tr("الإجمالي"), money(s.total, cur))
                        KV(tr("المدفوع"), money(s.paid, cur))
                        if (s.total - s.paid > 0.009) KV(tr("الباقي (دين)"), money(s.total - s.paid, cur))
                        KV(tr("طريقة الدفع"), METHOD_LABEL[s.method] ?: s.method)
                        if (perms.isAdmin) KV(
                            tr("الربح"),
                            money(f.lines.sumOf { (it.unitPrice - (it.unitCost ?: 0.0)) * it.qty } - s.discount, cur),
                        )
                        Spacer(Modifier.size(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val c = st.value.customer
                            if (c != null && waPhone(c.phone).isNotEmpty()) OutlinedButton(
                                onClick = { openWhatsApp(ctx, c.phone, saleMessage(f, c, shop)) }, modifier = Modifier.weight(1f),
                            ) { Icon(Icons.AutoMirrored.Filled.Chat, null, tint = HP.Success); Spacer(Modifier.width(4.dp)); Text(tr("واتساب")) }
                            if (perms.canEdit) OutlinedButton(onClick = { editing = f }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(4.dp)); Text(tr("تعديل"))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("إغلاق")) } },
        dismissButton = if (v?.full != null && perms.canDelete) {
            { TextButton(onClick = { deleting = v.full }) { Text(tr("حذف الفاتورة"), color = HP.Danger) } }
        } else null,
    )

    editing?.let { f ->
        SaleEditDialog(repo, shop, f, v?.customer, perms.isAdmin, onAuthLost, onDismiss = { editing = null }) {
            editing = null
            toast(ctx, tr("تم تعديل الفاتورة ✅"))
            reload++
            onChanged()
        }
    }
    deleting?.let { f -> DeleteSaleDialog(repo, f, onAuthLost, onDismiss = { deleting = null }) {
        deleting = null
        toast(ctx, tr("تم حذف الفاتورة"))
        onChanged()
        onClose()
    } }
}

/** WhatsApp text of an invoice (kept in Arabic, like the other messages to customers). */
private fun saleMessage(f: SaleFull, c: Customer, shop: Shop): String {
    val cur = shop.currency
    val s = f.sale
    val lines = f.lines.joinToString("\n") { "• ${it.name} × ${qty(it.qty)} = ${money(it.qty * it.unitPrice, cur)}" }
    val rest = s.total - s.paid
    return "السلام عليكم ${c.name}،\nفاتورة رقم N° ${s.number} لدى ${shop.name}\n${dateTime(s.createdAt)}\n$lines\n———\n" +
        (if (s.discount > 0) "التخفيض: ${money(s.discount, cur)}\n" else "") +
        "الإجمالي: ${money(s.total, cur)}\nالمدفوع: ${money(s.paid, cur)}" +
        (if (rest > 0.009) "\nالباقي: ${money(rest, cur)}" else "") +
        (if (shop.phone.isNotBlank()) "\n${shop.phone}" else "")
}

@Composable
private fun DeleteSaleDialog(repo: Repo, f: SaleFull, onAuthLost: () -> Unit, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var restock by remember { mutableStateOf(true) }
    var sure by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("حذف الفاتورة") + " N° ${f.sale.number}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("ستُحذف هذه الفاتورة نهائيًا، ومعها الدفعة المسجّلة لها."),
                    color = HP.Danger,
                    modifier = Modifier.background(HP.Danger50, RoundedCornerShape(8.dp)).padding(10.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { restock = !restock }) {
                    Checkbox(restock, { restock = it })
                    Text(tr("إرجاع قطع هذه الفاتورة إلى المخزون"), fontSize = 14.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { sure = !sure }) {
                    Checkbox(sure, { sure = it })
                    Text(tr("نعم، أريد حذف هذه الفاتورة"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = {
            ActionButton(tr("حذف الفاتورة"), HP.Danger, enabled = sure, busy = busy) {
                busy = true; err = null
                scope.launch {
                    try {
                        repo.deleteSale(f, restock)
                        onDone()
                    } catch (e: Exception) {
                        if (e.message == "SESSION_EXPIRED") onAuthLost()
                        err = errorText(e)
                    }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

private fun String.num(): Double? = trim().replace(',', '.').toDoubleOrNull()

/**
 * Desktop "تعديل الفاتورة": customer, lines (quantity, price, add, remove), discount,
 * paid amount and method. Sent with update_sale; the server moves the stock.
 */
@Composable
private fun SaleEditDialog(
    repo: Repo, shop: Shop, f: SaleFull, customer: Customer?, isAdmin: Boolean,
    onAuthLost: () -> Unit, onDismiss: () -> Unit, onSaved: () -> Unit,
) {
    val cur = shop.currency
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<SaleLine>().apply { addAll(f.lines) } }
    var cust by remember { mutableStateOf(customer?.let { it.id to it.name }) }
    var discount by remember { mutableStateOf(numInput(f.sale.discount)) }
    var paid by remember { mutableStateOf(numInput(f.sale.paid)) }
    var method by remember { mutableStateOf(f.sale.method.ifBlank { "cash" }) }
    var picker by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var lineEdit by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val prods = rememberLoad(onAuthLost = onAuthLost) { repo.products() }
    val products = (prods.state as? Load.Ok)?.value.orEmpty()
    // Stock available for this invoice = current stock + what this invoice already took.
    val inSale = remember { f.lines.filter { it.productId != null }.groupBy { it.productId!! }.mapValues { e -> e.value.sumOf { it.qty } } }
    fun available(p: Product) = if (p.isService) Double.MAX_VALUE else p.qty + (inSale[p.id] ?: 0.0)

    val subtotal = lines.sumOf { it.qty * it.unitPrice }
    val total = (subtotal - (discount.num() ?: 0.0)).coerceAtLeast(0.0)
    val paidV = paid.num() ?: 0.0
    val over = paidV - total

    fun save() {
        err = null
        if (lines.isEmpty()) { err = tr("السلة فارغة."); return }
        if (prods.state !is Load.Ok) { err = tr("انتظر تحميل قائمة المنتجات…"); return }
        val byProduct = lines.filter { it.productId != null }.groupBy { it.productId!! }
        for ((pid, ls) in byProduct) {
            val p = products.firstOrNull { it.id == pid } ?: continue
            if (ls.sumOf { it.qty } > available(p)) { err = tr("الكمية غير كافية في المخزون") + " : " + p.name; return }
        }
        if (cust == null && paidV < total - 0.009) { err = tr("الزبون العابر يجب أن يدفع كامل المبلغ. اختر زبونًا مسجّلًا لتسجيل دين."); return }
        busy = true
        scope.launch {
            try {
                repo.updateSale(
                    f, cust?.first, discount.num() ?: 0.0,
                    if (cust != null) paidV else minOf(paidV, total), method, lines.toList(),
                )
                onSaved()
            } catch (e: Exception) {
                if (e.message == "SESSION_EXPIRED") onAuthLost()
                err = errorText(e)
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("تعديل الفاتورة") + " N° ${f.sale.number}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("القطع القديمة تعود للمخزون وتُخصم القطع الجديدة. رقم الفاتورة وتاريخها لا يتغيّران."),
                    fontSize = 12.sp, color = HP.Primary,
                    modifier = Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(8.dp)).padding(10.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("الزبون"), color = HP.Muted, fontSize = 12.sp)
                        Text(bidi(cust?.second ?: tr("زبون عابر")), fontWeight = FontWeight.SemiBold)
                    }
                    if (cust != null) TextButton(onClick = { cust = null }) { Text(tr("زبون عابر")) }
                    TextButton(onClick = { picker = true }) { Text(tr("تغيير")) }
                }
                HorizontalDivider()
                lines.forEachIndexed { i, ln ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { lineEdit = i }) {
                        Column(Modifier.weight(1f)) {
                            Text(bidi(ln.name), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                            Text(
                                (if (ln.productId == null) tr("يدوي") + " • " else "") + money(ln.unitPrice, cur),
                                fontSize = 12.sp, color = HP.Muted,
                            )
                        }
                        IconButton(onClick = {
                            if (ln.qty <= 1) lines.removeAt(i) else lines[i] = ln.copy(qty = ln.qty - 1)
                        }) { Icon(if (ln.qty <= 1) Icons.Filled.Delete else Icons.Filled.Remove, tr("إنقاص"), tint = HP.Danger) }
                        Text(qty(ln.qty), fontWeight = FontWeight.Bold)
                        IconButton(onClick = { lines[i] = ln.copy(qty = ln.qty + 1) }) { Icon(Icons.Filled.Add, tr("زيادة"), tint = HP.Primary) }
                    }
                }
                OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text(tr("إضافة منتج"))
                }
                HorizontalDivider()
                OutlinedTextField(
                    discount, { discount = it }, label = { Text(tr("التخفيض")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                KV(tr("الإجمالي"), money(total, cur))
                AmountField(paid, { paid = it }, tr("المدفوع"), cur)
                if (over > 0.009) Text(
                    if (cust != null) tr("الزائد {0} يُضاف لصالح الزبون في حسابه (ينقص دينه أو يصبح له رصيداً)", money(over, cur))
                    else tr("أرجِع للزبون {0}", money(over, cur)),
                    color = HP.Warning, fontSize = 13.sp,
                )
                else if (total - paidV > 0.009) Text(tr("الباقي (دين): {0}", money(total - paidV, cur)), color = HP.Danger, fontSize = 13.sp)
                MethodPicker(method) { method = it }
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = { ActionButton(tr("حفظ"), HP.Success, busy = busy) { save() } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    if (picker) CustomerPicker(repo, shop, onAuthLost, onDismiss = { picker = false }) { b ->
        picker = false
        cust = b.id to b.name
    }

    lineEdit?.let { i ->
        if (i >= lines.size) { lineEdit = null; return@let }
        val ln = lines[i]
        var q by remember(i) { mutableStateOf(numInput(ln.qty)) }
        var pr by remember(i) { mutableStateOf(numInput(ln.unitPrice)) }
        AlertDialog(
            onDismissRequest = { lineEdit = null },
            title = { Text(bidi(ln.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        q, { q = it }, label = { Text(tr("الكمية")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        pr, { pr = it }, label = { Text(tr("سعر الوحدة")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    val cost = ln.unitCost ?: products.firstOrNull { it.id == ln.productId }?.cost
                    if (isAdmin && cost != null && (pr.num() ?: 0.0) < cost) Text(tr("⚠️ السعر أقل من سعر الشراء"), color = HP.Danger, fontSize = 12.sp)
                }
            },
            confirmButton = {
                ActionButton(tr("حفظ"), HP.Primary) {
                    // Desktop: whole quantities, at least 1; price not negative.
                    val nq = q.num()?.let { floor(it) }; val np = pr.num()
                    if (nq == null || np == null || np < 0) return@ActionButton
                    if (nq < 1) lines.removeAt(i) else lines[i] = ln.copy(qty = nq, unitPrice = np)
                    lineEdit = null
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { lines.removeAt(i); lineEdit = null }) { Text(tr("حذف"), color = HP.Danger) }
                    TextButton(onClick = { lineEdit = null }) { Text(tr("إلغاء")) }
                }
            },
        )
    }

    if (adding) ProductPickDialog(products, cur, ::available, onDismiss = { adding = false }) { p ->
        adding = false
        val i = lines.indexOfFirst { it.productId == p.id }
        if (i >= 0) lines[i] = lines[i].copy(qty = lines[i].qty + 1)
        else lines.add(SaleLine(p.id, p.name, 1.0, p.price, null))
    }
}

@Composable
private fun ProductPickDialog(
    products: List<Product>, cur: String, available: (Product) -> Double, onDismiss: () -> Unit, onPick: (Product) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("إضافة منتج")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    q, { q = it }, singleLine = true, textStyle = freeText, placeholder = { Text(tr("بحث بالاسم، الموديل أو الباركود")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth(),
                )
                val n = q.trim().lowercase()
                val shown = products.filter { p ->
                    n.isEmpty() || listOf(p.name, p.brand, p.model, p.barcode, p.sku, p.compat).any { it.lowercase().contains(n) }
                }.take(40)
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (shown.isEmpty()) Text(tr("لا توجد نتائج"), color = HP.Muted)
                    shown.forEach { p ->
                        val av = available(p)
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = av >= 1) { onPick(p) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProductBadge(p, 32)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(bidi(p.name), maxLines = 2, color = if (av >= 1) HP.Text else HP.Muted)
                                Text(money(p.price, cur), fontSize = 12.sp, color = HP.Primary)
                            }
                            Box {
                                when {
                                    p.isService -> Pill(tr("خدمة"), HP.Primary50, HP.Primary)
                                    av < 1 -> Pill(tr("نفد"), HP.Danger50, HP.Danger)
                                    else -> Pill(qty(av), HP.Success50, HP.Success)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
    )
}

package com.hatifpro.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Balance
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.hatifpro.companion.data.StmtRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val PERIODS get() = listOf(
    "all" to tr("الكل"), "zero" to tr("من آخر تصفير"), "month" to tr("هذا الشهر"), "3m" to tr("آخر 3 أشهر"),
    "year" to tr("هذه السنة"), "custom" to tr("فترة مخصّصة"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementScreen(repo: Repo, shop: Shop, who: Balance, onAuthLost: () -> Unit, onClose: (changed: Boolean) -> Unit) {
    val ctx = LocalContext.current
    val cur = shop.currency
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf("all") }
    var changed by remember { mutableStateOf(false) }
    var pay by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SavedPayment?>(null) }
    var saleOpen by remember { mutableStateOf<String?>(null) }
    var pdfBusy by remember { mutableStateOf(false) }
    // custom period, stored as epoch days so it survives rotation
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customTo by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // "from" | "to"
    BackHandler { onClose(changed) }

    val l = rememberLoad(who.id, onAuthLost = onAuthLost) { repo.customerStatement(who.id) }
    val zone = ZoneId.systemDefault()
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    fun dateOf(iso: String): String = repo.dayOf(iso)?.format(dateFmt) ?: iso.take(10)

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = { onClose(changed) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Column(Modifier.weight(1f)) {
                Text(tr("كشف الحساب"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(bidi(who.name), color = HP.Muted, fontSize = 13.sp)
            }
            if (who.phone.isNotBlank()) IconButton(onClick = { dial(ctx, who.phone) }) {
                Icon(Icons.Filled.Call, tr("اتصال"), tint = HP.Primary)
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PERIODS.forEach { (k, t) -> FilterChip(selected = period == k, onClick = { period = k }, label = { Text(t) }) }
        }
        if (period == "custom") Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DateBox(tr("من"), customFrom?.let { LocalDate.ofEpochDay(it).format(dateFmt) }, Modifier.weight(1f),
                onPick = { picking = "from" }, onClear = { customFrom = null })
            DateBox(tr("إلى"), customTo?.let { LocalDate.ofEpochDay(it).format(dateFmt) }, Modifier.weight(1f),
                onPick = { picking = "to" }, onClear = { customTo = null })
        }

        LoadView(l) { all ->
            val today = LocalDate.now(zone)
            val from: LocalDate? = when (period) {
                "month" -> today.withDayOfMonth(1)
                "3m" -> today.minusMonths(3)
                "year" -> today.withDayOfYear(1)
                "custom" -> customFrom?.let { LocalDate.ofEpochDay(it) }
                else -> null
            }
            val to: LocalDate? = if (period == "custom") customTo?.let { LocalDate.ofEpochDay(it) } else null
            val balance = all.lastOrNull()?.running ?: 0.0

            var opening: Double? = null
            var note: String? = null
            val rows = ArrayList<StmtRow>()
            var periodLabel = PERIODS.first { it.first == period }.second
            if (period == "zero") {
                // Last operation after which the customer owed nothing (zero or in credit).
                val i = all.indexOfLast { it.running <= 0.009 }
                when {
                    i == -1 -> {
                        rows.addAll(all)
                        note = tr("لم يُصفَّر هذا الحساب من قبل، يظهر الكشف كاملاً.")
                    }
                    i == all.lastIndex -> {
                        note = tr("الحساب مسوّى حاليًا، لا توجد عمليات بعد آخر تصفير.")
                        periodLabel += " (${dateOf(all[i].date)})"
                    }
                    else -> {
                        opening = all[i].running
                        rows.addAll(all.subList(i + 1, all.size))
                        note = tr("آخر تصفير: {0}", dateOf(all[i].date))
                        periodLabel += " (${dateOf(all[i].date)})"
                    }
                }
            } else {
                // Desktop rule: rows before "from" give the opening balance; both ends inclusive.
                var open = 0.0
                all.forEach { r ->
                    val d = repo.dayOf(r.date)
                    when {
                        from != null && d != null && d < from -> open = r.running
                        to != null && d != null && d > to -> {}
                        else -> rows.add(r)
                    }
                }
                if (from != null) opening = open
                if (period == "custom") periodLabel = when {
                    from != null && to != null -> tr("من {0} إلى {1}", from.format(dateFmt), to.format(dateFmt))
                    from != null -> tr("من {0}", from.format(dateFmt))
                    to != null -> tr("حتى {0}", to.format(dateFmt))
                    else -> tr("الكل")
                } else if (from != null) periodLabel += tr(" (من {0})", from.format(dateFmt))
            }
            // Balance at the end of the chosen period, shown only when the period stops before today.
            val endBalance: Double? = if (to != null) (rows.lastOrNull()?.running ?: opening ?: 0.0) else null
            val view = StatementView(who.name, who.phone, periodLabel, opening, rows, balance, endBalance)

            Column(Modifier.fillMaxSize()) {
                PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.weight(1f)) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item { BalanceHeader(balance, cur) }
                        note?.let { n -> item { Text(n, color = HP.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp)) } }
                        opening?.let { opening -> item {
                            Row(
                                Modifier.fillMaxWidth().background(HP.Bg, RoundedCornerShape(10.dp)).padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(tr("الرصيد السابق"), fontWeight = FontWeight.SemiBold)
                                Text(money(opening, cur), fontWeight = FontWeight.Bold)
                            }
                        } }
                        if (rows.isEmpty() && note == null) item { EmptyState(tr("لا توجد عمليات في هذه الفترة"), Icons.Filled.EventBusy) }
                        items(rows.asReversed()) { r ->
                            StmtCard(r, cur, ::dateOf) { r.saleId?.let { saleOpen = it } }
                        }
                        item {
                            Card {
                                Column {
                                    KV(tr("مجموع المدين"), money(rows.sumOf { it.debit }, cur))
                                    KV(tr("مجموع الدائن"), money(rows.sumOf { it.credit }, cur))
                                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                    if (endBalance != null) KV(tr("الرصيد في نهاية الفترة"), money(endBalance, cur))
                                    KV(tr("الرصيد الحالي"), money(balance, cur))
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier.fillMaxWidth().background(HP.Surface).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { pay = true }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = HP.Success),
                    ) { Icon(Icons.Filled.Payments, null); Spacer(Modifier.width(8.dp)); Text(tr("تسلّم دفعة")) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !pdfBusy,
                            onClick = {
                                pdfBusy = true
                                scope.launch {
                                    try {
                                        val lines = repo.saleLinesFor(view.rows.mapNotNull { it.saleId })
                                        val full = view.copy(saleLines = lines)
                                        val f = withContext(Dispatchers.Default) { StatementPdf.build(ctx, shop, full, ::dateOf) }
                                        StatementPdf.shareFile(ctx, f, who.name)
                                    } catch (e: Exception) {
                                        toast(ctx, tr("تعذّر إنشاء ملف PDF: {0}", e.message ?: ""))
                                    }
                                    pdfBusy = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            if (pdfBusy) CircularProgressIndicator(Modifier.width(18.dp), strokeWidth = 2.dp)
                            else { Icon(Icons.Filled.PictureAsPdf, null, tint = HP.Danger); Spacer(Modifier.width(6.dp)); Text("PDF") }
                        }
                        OutlinedButton(
                            onClick = { openWhatsApp(ctx, who.phone, statementMessage(view, shop, ::dateOf)) },
                            enabled = waPhone(who.phone).isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) { Icon(Icons.AutoMirrored.Filled.Chat, null, tint = HP.Success); Spacer(Modifier.width(6.dp)); Text(tr("واتساب")) }
                    }
                }
            }

            if (pay) PaymentDialog(shop, who.copy(balance = balance), repo, onDismiss = { pay = false }) { signed, newBal ->
                pay = false
                changed = true
                l.reload()
                saved = SavedPayment(who.copy(balance = balance), signed, newBal)
            }
        }
    }

    picking?.let { which ->
        val initial = (if (which == "from") customFrom else customTo) ?: LocalDate.now(zone).toEpochDay()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val day = Math.floorDiv(ms, 86_400_000L)
                        if (which == "from") customFrom = day else customTo = day
                        // keep the range in order
                        val f = customFrom; val t = customTo
                        if (f != null && t != null && f > t) { customFrom = t; customTo = f }
                    }
                    picking = null
                }) { Text(tr("اختيار")) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(tr("إلغاء")) } },
        ) { DatePicker(state = state) }
    }

    saved?.let { PaymentReceiptDialog(shop, it) { saved = null } }
    saleOpen?.let { id -> SaleDetailDialog(repo, shop, id, onAuthLost) { saleOpen = null } }
}

@Composable
private fun DateBox(label: String, value: String?, modifier: Modifier, onPick: () -> Unit, onClear: () -> Unit) {
    Row(
        modifier.background(HP.Surface, RoundedCornerShape(10.dp)).clickable(onClick = onPick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = HP.Muted, fontSize = 12.sp)
            Text(value?.let { "\u2066$it\u2069" } ?: tr("اختر التاريخ"), fontWeight = FontWeight.SemiBold,
                color = if (value == null) HP.Muted else HP.Text)
        }
        if (value != null) IconButton(onClick = onClear) { Icon(Icons.Filled.Clear, tr("مسح"), tint = HP.Muted) }
        else Icon(Icons.Filled.CalendarMonth, null, tint = HP.Primary)
    }
}

@Composable
private fun BalanceHeader(balance: Double, cur: String) {
    val (bg, fg, label) = when {
        balance > 0.009 -> Triple(HP.Danger50, HP.Danger, tr("عليه دين"))
        balance < -0.009 -> Triple(HP.Success50, HP.Success, tr("له رصيد"))
        else -> Triple(HP.Bg, HP.Muted, tr("الحساب مسوّى"))
    }
    Row(
        Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(tr("الرصيد الحالي"), color = HP.Muted, fontSize = 13.sp)
            Text(label, color = fg, fontWeight = FontWeight.SemiBold)
        }
        Text(money(kotlin.math.abs(balance), cur), color = fg, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    }
}

@Composable
private fun StmtCard(r: StmtRow, cur: String, dateOf: (String) -> String, onClick: () -> Unit) {
    Card(if (r.saleId != null) Modifier.clickable(onClick = onClick) else Modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("⁦${dateOf(r.date)}⁩", color = HP.Muted, fontSize = 12.sp)
                if (r.saleId != null) Text(tr("عرض الفاتورة ‹"), color = HP.Primary, fontSize = 12.sp)
            }
            Text(r.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (r.debit > 0) Text("+ ${money(r.debit, cur)}", color = HP.Danger, fontWeight = FontWeight.Bold)
                else Text("− ${money(r.credit, cur)}", color = HP.Success, fontWeight = FontWeight.Bold)
                Text(tr("الرصيد: {0}", money(r.running, cur)), color = HP.Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SaleDetailDialog(repo: Repo, shop: Shop, saleId: String, onAuthLost: () -> Unit, onClose: () -> Unit) {
    val cur = shop.currency
    val l = rememberLoad(saleId, onAuthLost = onAuthLost) { repo.saleDetail(saleId) }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            val n = (l.state as? Load.Ok)?.value?.number
            Text(if (n != null) tr("فاتورة بيع N° {0}", n) else tr("فاتورة بيع"))
        },
        text = {
            when (val s = l.state) {
                is Load.Loading -> CircularProgressIndicator()
                is Load.Err -> Text(errorText(s.error), color = HP.Danger)
                is Load.Ok -> {
                    val d = s.value
                    if (d == null) Text(tr("الفاتورة غير موجودة (ربما حُذفت)."), color = HP.Muted)
                    else Column(Modifier.verticalScroll(rememberScrollState())) {
                        d.items.forEach {
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(bidi(it.name), Modifier.weight(1f), fontSize = 13.sp)
                                Text("${qty(it.qty)} × ${money(it.unitPrice, cur)}", fontSize = 13.sp, color = HP.Muted)
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        KV(tr("المجموع"), money(d.subtotal, cur))
                        if (d.discount > 0) KV(tr("التخفيض"), money(d.discount, cur))
                        KV(tr("الإجمالي"), money(d.total, cur))
                        KV(tr("المدفوع"), money(d.paid, cur))
                        if (d.total - d.paid > 0.009) KV(tr("الباقي (دين)"), money(d.total - d.paid, cur))
                        KV(tr("طريقة الدفع"), d.method)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("إغلاق")) } },
    )
}

/** Desktop template "waTpl_statement": last 15 operations then the balance. */
private fun statementMessage(v: StatementView, shop: Shop, dateOf: (String) -> String): String {
    val cur = shop.currency
    val lines = v.rows.takeLast(15).joinToString("\n") { r ->
        val a = if (r.debit > 0) "+${money(r.debit, cur)}" else "-${money(r.credit, cur)}"
        "${dateOf(r.date)} — ${r.label}: $a"
    }
    val opening = v.opening?.let { "الرصيد السابق: ${money(it, cur)}\n" } ?: ""
    val end = v.endBalance?.let { "الرصيد في نهاية الفترة: ${money(it, cur)}\n" } ?: ""
    return "السلام عليكم ${v.customerName}،\nكشف حسابكم لدى ${shop.name}\nالفترة: ${v.periodLabel}\n" +
        "$opening$lines\n———\n${end}الرصيد الحالي: ${money(v.balance, cur)}"
}

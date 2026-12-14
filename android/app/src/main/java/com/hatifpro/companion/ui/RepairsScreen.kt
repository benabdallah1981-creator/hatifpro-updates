package com.hatifpro.companion.ui

import com.hatifpro.companion.data.waPhone
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExtendedFloatingActionButton

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.REPAIR_STATUSES
import com.hatifpro.companion.data.Repair
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class RepairsData(val list: List<Repair>, val customers: Map<String, Customer>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepairsScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("open") }
    var q by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var intake by remember { mutableStateOf(false) }
    val l = rememberLoad(filter, onAuthLost = onAuthLost, initial = {
        repo.cachedRepairs(filter)?.let { r -> repo.cachedCustomers()?.let { c -> RepairsData(r, c) } }
    }) {
        coroutineScope {
            val r = async { repo.repairs(filter) }
            val c = async { repo.customers() }
            RepairsData(r.await(), c.await())
        }
    }

    openId?.let { id ->
        val data = (l.state as? Load.Ok)?.value
        RepairDetail(repo, shop, id, data?.customers.orEmpty(), onAuthLost, onClose = { changed ->
            openId = null
            if (changed) l.reload()
        })
        return
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, textStyle = freeText,
            placeholder = { Text(tr("بحث: رقم الوصل، الزبون، الجهاز، IMEI")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        )
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Segmented(
                listOf(
                    Triple("open", tr("غير المسلّمة"), HP.Primary to HP.Primary50),
                    Triple("ready", tr("جاهزة"), HP.Success to HP.Success50),
                    Triple("unrep", tr("لا يُصلَح"), HP.Danger to HP.Danger50),
                    Triple("all", tr("الكل"), HP.Muted to HP.Bg),
                ),
                selected = filter, onSelect = { filter = it },
            )
        }
        Box(Modifier.weight(1f)) {
        LoadView(l) { data ->
            val needle = q.trim().lowercase()
            val shown = if (needle.isEmpty()) data.list else data.list.filter { r ->
                val c = r.customerId?.let { data.customers[it] }
                listOf(r.number.toString(), r.device, r.imei, r.issue, c?.name.orEmpty(), c?.phone.orEmpty())
                    .any { it.lowercase().contains(needle) }
            }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (shown.isEmpty()) item {
                        if (needle.isEmpty()) EmptyState(tr("لا توجد صيانات"), Icons.Filled.Build)
                        else EmptyState(tr("لا توجد نتائج"), Icons.Filled.SearchOff)
                    }
                    items(shown, key = { it.id }) { r ->
                        RepairRow(r, r.customerId?.let { data.customers[it] }, shop.currency) { openId = r.id }
                    }
                    item { Spacer(Modifier.height(72.dp)) } // room for the button below
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { intake = true },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text(tr("استلام جهاز")) },
            containerColor = HP.Primary,
            contentColor = if (UiPrefs.dark) androidx.compose.ui.graphics.Color(0xFF0B1220) else androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
        }
    }

    if (intake) RepairIntakeDialog(repo, shop, onAuthLost, onDismiss = { intake = false }) {
        intake = false
        if (filter == "ready") filter = "open" else l.reload()
    }
}

@Composable
private fun RepairRow(r: Repair, c: Customer?, cur: String, onClick: () -> Unit) {
    val (bg, fg) = statusColors(r.status)
    val shape = RoundedCornerShape(12.dp)
    // Coloured strip on the side = status, readable from a distance.
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(shape)
            .background(HP.Surface).border(1.dp, HP.Border, shape).clickable(onClick = onClick),
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(fg))
        Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("#${r.number}  ${bidi(r.device)}", fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                Pill(STATUS_LABEL[r.status] ?: r.status, bg, fg)
                if (r.status == "delivered" && r.unrepaired) { Spacer(Modifier.width(4.dp)); Pill(tr("لم يُصلَح"), HP.Danger50, HP.Danger) }
            }
            Text(bidi(r.issue), color = HP.Muted, fontSize = 13.sp, maxLines = 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(c?.name?.let { bidi(it) } ?: "—", fontSize = 13.sp)
                val cost = if (r.status == "delivered" || r.unrepaired) r.finalCost else r.estimatedCost
                if (cost > 0) Text(money(cost, cur), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private data class DetailData(val r: Repair, val parts: Double, val partsList: List<com.hatifpro.companion.data.RepairPart>, val deposits: Double)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun RepairDetail(
    repo: Repo, shop: Shop, id: String, customers: Map<String, Customer>,
    onAuthLost: () -> Unit, onClose: (changed: Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var changed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var deliver by remember { mutableStateOf(false) }
    BackHandler { onClose(changed) }

    val l = rememberLoad(id, onAuthLost = onAuthLost) {
        coroutineScope {
            val r = async { repo.repair(id) ?: throw IllegalStateException(tr("الصيانة غير موجودة")) }
            val p = async { repo.repairParts(id) }
            val d = async { repo.repairDeposits(id) }
            val parts = p.await()
            DetailData(r.await(), parts.sumOf { it.qty * it.unitPrice }, parts, d.await())
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = { onClose(changed) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Text(tr("تفاصيل الصيانة"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        LoadView(l) { data ->
            val r = data.r
            val c = r.customerId?.let { customers[it] }
            // Desktop: an unrepairable device is handed back for 0 unless a fee is typed.
            val amount = if (r.status == "unrepairable") 0.0 else maxOf(r.estimatedCost, data.parts)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card {
                    Column {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(tr("وصل رقم #{0}", r.number), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            val (bg, fg) = statusColors(r.status)
                            Row {
                                Pill(STATUS_LABEL[r.status] ?: r.status, bg, fg)
                                if (r.status == "delivered" && r.unrepaired) { Spacer(Modifier.width(4.dp)); Pill(tr("لم يُصلَح"), HP.Danger50, HP.Danger) }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        KV(tr("الجهاز"), r.device)
                        KV(tr("IMEI / الرقم التسلسلي"), r.imei, ltr = true)
                        KV(tr("العطل المُبلَّغ"), r.issue)
                        KV(tr("حالة الجهاز"), r.condition)
                        KV(tr("الملحقات"), r.accessories)
                        KV(tr("رمز القفل"), r.passcode, ltr = true)
                        KV(tr("الفني"), r.technician)
                        KV(tr("ملاحظات"), r.notes)
                        KV(tr("تاريخ الاستلام"), r.createdAt.take(10), ltr = true)
                        if (r.warrantyDays > 0) KV(tr("الضمان"), tr("{0} يوم", r.warrantyDays))
                    }
                }
                Card {
                    Column {
                        KV(tr("التكلفة التقديرية"), money(r.estimatedCost, shop.currency))
                        if (data.parts > 0) KV(tr("القطع المستعملة"), money(data.parts, shop.currency))
                        data.partsList.forEach { KV("• ${it.name}", "${qty(it.qty)} × ${money(it.unitPrice, shop.currency)}") }
                        KV(tr("العربون المدفوع"), money(data.deposits, shop.currency))
                        if (r.status == "delivered") KV(tr("التكلفة النهائية"), money(r.finalCost, shop.currency))
                    }
                }
                if (c != null) Card {
                    Column {
                        KV(tr("الزبون"), c.name)
                        KV(tr("الهاتف"), c.phone, ltr = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedButton(onClick = { dial(ctx, c.phone) }) {
                                Icon(Icons.Filled.Call, null); Spacer(Modifier.width(6.dp)); Text(tr("اتصال"))
                            }
                            Button(
                                onClick = { openWhatsApp(ctx, c.phone, if (r.unrepaired) unrepMessage(r, c, shop) else readyMessage(r, c, shop)) },
                                colors = ButtonDefaults.buttonColors(containerColor = HP.Success),
                            ) { Text(if (r.unrepaired) tr("واتساب: لا يمكن إصلاحه") else tr("واتساب: الجهاز جاهز")) }
                        }
                    }
                }

                val closed = r.status == "delivered" || r.status == "cancelled"
                if (!closed) {
                    Text(tr("تغيير الحالة"), fontWeight = FontWeight.Bold, color = HP.Muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        REPAIR_STATUSES.filter { it != "delivered" }.forEach { st ->
                            FilterChip(
                                selected = r.status == st, enabled = !busy,
                                onClick = {
                                    if (st == r.status) return@FilterChip
                                    busy = true
                                    scope.launch {
                                        try {
                                            val other = repo.setRepairStatus(r, st)
                                            changed = true
                                            l.reload()
                                            if (other != null) {
                                                // Changed on another device: show the new state, do not overwrite it.
                                                toast(ctx, tr("تغيّرت حالة هذا الجهاز من جهاز آخر إلى «{0}». لم يُحفظ تغييرك.", STATUS_LABEL[other] ?: other))
                                                busy = false
                                                return@launch
                                            }
                                            toast(ctx, tr("تم: {0}", STATUS_LABEL[st]))
                                            if (st == "ready" && c != null && waPhone(c.phone).isNotEmpty()) {
                                                openWhatsApp(ctx, c.phone, readyMessage(r, c, shop))
                                            }
                                            if (st == "unrepairable" && c != null && waPhone(c.phone).isNotEmpty()) {
                                                openWhatsApp(ctx, c.phone, unrepMessage(r, c, shop))
                                            }
                                        } catch (e: Exception) {
                                            toast(ctx, errorText(e))
                                        }
                                        busy = false
                                    }
                                },
                                label = { Text(STATUS_LABEL[st] ?: st) },
                            )
                        }
                    }
                    Button(
                        onClick = { deliver = true }, enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) { Text(tr("تسليم الجهاز للزبون")) }
                }
                Spacer(Modifier.height(20.dp))
            }

            if (deliver) DeliverDialog(
                initialFinal = amount, deposits = data.deposits, cur = shop.currency,
                onDismiss = { deliver = false },
            ) { final, paid, method ->
                deliver = false
                busy = true
                scope.launch {
                    try {
                        repo.deliverRepair(r.id, final, paid, method)
                        changed = true
                        toast(ctx, tr("تم تسليم الجهاز"))
                        l.reload()
                    } catch (e: Exception) {
                        toast(ctx, errorText(e))
                    }
                    busy = false
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeliverDialog(
    initialFinal: Double, deposits: Double, cur: String,
    onDismiss: () -> Unit, onConfirm: (Double, Double, String) -> Unit,
) {
    var final by remember { mutableStateOf(numInput(initialFinal)) }
    val due = ((final.replace(',', '.').toDoubleOrNull() ?: 0.0) - deposits).coerceAtLeast(0.0)
    var paid by remember { mutableStateOf(numInput(due)) }
    var method by remember { mutableStateOf("cash") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("تسليم الجهاز")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmountField(
                    final, { final = it; paid = numInput(((it.replace(',', '.').toDoubleOrNull() ?: 0.0) - deposits).coerceAtLeast(0.0)) },
                    tr("التكلفة النهائية"), cur,
                )
                KV(tr("العربون المدفوع"), money(deposits, cur))
                KV(tr("المبلغ المستحق"), money(due, cur))
                AmountField(paid, { paid = it }, tr("المدفوع الآن"), cur, color = HP.Success)
                MethodPicker(method) { method = it }
                Text(tr("الباقي غير المدفوع يُسجَّل دَينًا على الزبون."), fontSize = 12.sp, color = HP.Muted)
            }
        },
        confirmButton = {
            ActionButton(tr("تأكيد التسليم"), HP.Success) {
                onConfirm(
                    final.replace(',', '.').toDoubleOrNull() ?: 0.0,
                    paid.replace(',', '.').toDoubleOrNull() ?: 0.0,
                    method,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("إلغاء")) } },
    )
}

/** Desktop template "pl_unrep". */
private fun unrepMessage(r: Repair, c: Customer, shop: Shop): String =
    "السلام عليكم ${c.name}،\nللأسف جهازك ${r.device} (وصل رقم ${r.number}) لا يمكن إصلاحه.\nتفضل لاستلامه.\n${shop.name} — ${shop.phone}"

/** Desktop default template "waTpl_ready". */
private fun readyMessage(r: Repair, c: Customer, shop: Shop): String {
    val amount = if (r.finalCost > 0) r.finalCost else r.estimatedCost
    return "السلام عليكم ${c.name}،\nجهازك ${r.device} (وصل رقم ${r.number}) جاهز للاستلام ✅\n" +
        "المبلغ: ${money(amount, shop.currency)}\n${shop.name} — ${shop.phone}"
}

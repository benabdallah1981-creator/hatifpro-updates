package com.hatifpro.companion.ui

import com.hatifpro.companion.data.waPhone

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Balance
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.CustomerInfo
import androidx.compose.material.icons.filled.Edit
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What was just saved, for the WhatsApp receipt. */
internal data class SavedPayment(val who: Balance, val amount: Double, val newBalance: Double)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtsScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf("customer") }
    val l = rememberLoad(kind, onAuthLost = onAuthLost, initial = { repo.cachedBalances(kind) }) { repo.balances(kind) }
    val ctx = LocalContext.current
    var payFor by remember { mutableStateOf<Balance?>(null) }
    var picker by remember { mutableStateOf<String?>(null) } // "pay" | "stmt"
    var addNew by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SavedPayment?>(null) }
    var stmtFor by remember { mutableStateOf<Balance?>(null) }
    var q by rememberSaveable { mutableStateOf("") }
    var infoFor by remember { mutableStateOf<Balance?>(null) }

    stmtFor?.let { who ->
        StatementScreen(repo, shop, who, onAuthLost) { changed ->
            stmtFor = null
            if (changed) l.reload()
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Segmented(
                listOf(
                    Triple("customer", tr("ديون الزبائن (لنا)"), HP.Primary to HP.Primary50),
                    Triple("supplier", tr("ديون الموردين (علينا)"), HP.Primary to HP.Primary50),
                ),
                selected = kind, onSelect = { kind = it },
            )
        }
        OutlinedTextField(
            q, { q = it }, singleLine = true, textStyle = freeText,
            placeholder = { Text(tr("بحث بالاسم أو الهاتف")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Clear, tr("مسح")) } },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        LoadView(l) { all ->
            val needle = q.trim().lowercase()
            val needleDigits = needle.filter { it.isDigit() }
            // Repair-only customers with nothing owed stay out of the list; a search still finds them.
            val visible = all.filter { !it.repairOnly }
            val list = if (needle.isEmpty()) visible else all.filter { b ->
                b.name.lowercase().contains(needle) ||
                    (needleDigits.isNotEmpty() && b.phone.filter { it.isDigit() }.contains(needleDigits))
            }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (kind == "customer") item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { picker = "pay" }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Payments, null); Spacer(Modifier.width(6.dp)); Text(tr("دفعة"), maxLines = 1)
                            }
                            OutlinedButton(onClick = { picker = "stmt" }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Filled.ReceiptLong, null); Spacer(Modifier.width(6.dp)); Text(tr("كشف حساب"), maxLines = 1)
                            }
                            OutlinedButton(onClick = { addNew = true }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(6.dp)); Text(tr("زبون"), maxLines = 1)
                            }
                        }
                    }
                    item {
                        Card {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (needle.isEmpty()) tr("المجموع ({0})", visible.size) else tr("المجموع ({0} من {1})", list.size, visible.size),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    money(list.sumOf { it.balance.coerceAtLeast(0.0) }, shop.currency),
                                    fontWeight = FontWeight.Bold, color = HP.Danger,
                                )
                            }
                        }
                    }
                    if (list.isEmpty()) item {
                        if (needle.isEmpty()) EmptyState(tr("لا توجد ديون 👌"), Icons.Filled.TaskAlt)
                        else EmptyState(tr("لا توجد نتائج"), Icons.Filled.SearchOff)
                    }
                    items(list, key = { it.id }) { b ->
                        val isCustomer = kind == "customer"
                        DebtRow(
                            b, shop.currency,
                            onCall = { dial(ctx, b.phone) },
                            onWa = if (isCustomer) { { openWhatsApp(ctx, b.phone, debtMessage(b, shop)) } } else null,
                            onPay = if (isCustomer) { { payFor = b } } else null,
                            onStatement = if (isCustomer) { { stmtFor = b } } else null,
                            onOpen = if (isCustomer) { { infoFor = b } } else null,
                        )
                    }
                }
            }
        }
    }

    infoFor?.let { b ->
        CustomerInfoDialog(repo, b, shop.currency, onAuthLost,
            onPay = { infoFor = null; payFor = b }, onStatement = { infoFor = null; stmtFor = b },
            onChanged = { l.reload() }, onDismiss = { infoFor = null })
    }

    if (addNew) NewCustomerDialog(repo, onAuthLost, onDismiss = { addNew = false }) { addNew = false }

    picker?.let { mode ->
        CustomerPicker(repo, shop, onAuthLost, onDismiss = { picker = null }) {
            picker = null
            if (mode == "stmt") stmtFor = it else payFor = it
        }
    }

    payFor?.let { who ->
        PaymentDialog(shop, who, repo, onDismiss = { payFor = null }) { signed, newBal ->
            payFor = null
            l.reload()
            saved = SavedPayment(who, signed, newBal)
        }
    }

    saved?.let { PaymentReceiptDialog(shop, it) { saved = null } }
}

@Composable
internal fun PaymentReceiptDialog(shop: Shop, s: SavedPayment, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cur = shop.currency
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Text(tr("تم حفظ العملية ✅")) },
        text = {
            Column {
                KV(tr("الزبون"), s.who.name)
                KV(if (s.amount >= 0) tr("المبلغ المستلم") else tr("أُضيف إلى الدين"), money(kotlin.math.abs(s.amount), cur))
                KV(tr("الرصيد الحالي"), money(s.newBalance, cur))
            }
        },
        confirmButton = {
            if (waPhone(s.who.phone).isNotEmpty()) TextButton(onClick = {
                openWhatsApp(ctx, s.who.phone, receiptMessage(s, shop))
                onClose()
            }) { Text(tr("إرسال وصل عبر واتساب"), color = HP.Success) }
        },
        dismissButton = { TextButton(onClick = { onClose() }) { Text(tr("إغلاق")) } },
    )
}

@Composable
private fun DebtRow(
    b: Balance, cur: String, onCall: () -> Unit, onWa: (() -> Unit)?, onPay: (() -> Unit)?,
    onStatement: (() -> Unit)? = null, onOpen: (() -> Unit)? = null,
) {
    Card(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier) {
        Column {
            // Big debts in red, smaller ones in orange (10 000 and more counts as big).
            val (fg, bg) = when {
                b.balance >= 10_000 -> HP.Danger to HP.Danger50
                b.balance > 0.009 -> HP.Warning to HP.Warning50
                else -> HP.Success to HP.Success50 // nothing owed (or credit in the customer's favour)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(b.name, fg, bg)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(bidi(b.name), fontWeight = FontWeight.SemiBold)
                    if (b.repairOnly) Text(tr("زبون صيانة"), color = HP.Muted, fontSize = 11.sp)
                    if (b.phone.isNotBlank()) Text("⁦${b.phone}⁩", color = HP.Muted, fontSize = 12.sp)
                    Text(money(b.balance, cur), color = fg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                if (b.phone.isNotBlank()) {
                    IconButton(onClick = onCall) { Icon(Icons.Filled.Call, tr("اتصال"), tint = HP.Primary) }
                    if (onWa != null) IconButton(onClick = onWa) {
                        Icon(Icons.AutoMirrored.Filled.Chat, tr("واتساب"), tint = HP.Success)
                    }
                }
            }
            if (onPay != null || onStatement != null) Row(
                Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onStatement != null) OutlinedButton(onClick = onStatement, modifier = Modifier.weight(1f)) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, null); Spacer(Modifier.width(6.dp)); Text(tr("كشف الحساب"))
                }
                if (onPay != null) Button(
                    onClick = onPay, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = HP.Success),
                ) {
                    Icon(Icons.Filled.Payments, null); Spacer(Modifier.width(6.dp)); Text(tr("تسلّم دفعة"))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaymentDialog(
    shop: Shop, who: Balance, repo: Repo,
    onDismiss: () -> Unit, onSaved: (signedAmount: Double, newBalance: Double) -> Unit,
) {
    val ctx = LocalContext.current
    val cur = shop.currency
    val scope = rememberCoroutineScope()
    var negative by remember { mutableStateOf(false) }
    // Kept across retries of this dialog so a lost connection never records the payment twice.
    val guard = remember { com.hatifpro.companion.data.PayGuard() }
    var amountText by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmNeg by remember { mutableStateOf(false) }

    val amount = amountText.trim().replace(',', '.').toDoubleOrNull()?.let { kotlin.math.abs(it) } ?: 0.0
    val signed = if (negative) -amount else amount
    val newBal = who.balance - signed
    val accent: Color = if (negative) HP.Danger else HP.Success

    fun save() {
        busy = true; err = null
        scope.launch {
            try {
                repo.customerPayment(who.id, signed, method, note, guard)
                onSaved(signed, newBal)
            } catch (e: Exception) {
                err = errorText(e)
                toast(ctx, errorText(e))
            }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (negative) tr("دفعة بالسالب (إضافة للدين)") else tr("تسلّم دفعة"), color = accent) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(bidi(who.name), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                KV(tr("الرصيد الحالي"), money(who.balance, cur))

                Segmented(
                    listOf(
                        Triple("pos", tr("دفعة +"), HP.Success to HP.Success50),
                        Triple("neg", tr("دفعة −"), HP.Danger to HP.Danger50),
                    ),
                    selected = if (negative) "neg" else "pos",
                    onSelect = { negative = it == "neg" },
                )
                Text(
                    if (negative) tr("سالب: يُضاف المبلغ إلى دينه (دين سابق، أو مبلغ أرجعته له).")
                    else tr("موجب: الزبون دفع لك مبلغًا فينقص دينه."),
                    color = HP.Muted, fontSize = 12.sp,
                )

                AmountField(amountText, { amountText = it.replace("-", "") }, tr("المبلغ"), cur, color = accent)
                if (!negative && who.balance > 0.009) TextButton(onClick = { amountText = numInput(who.balance) }) {
                    Text(tr("كامل الدين: {0}", money(who.balance, cur)))
                }
                MethodPicker(method) { method = it }
                OutlinedTextField(
                    note, { note = it }, textStyle = freeText, label = { Text(tr("ملاحظة (اختياري)")) }, maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().background(if (negative) HP.Danger50 else HP.Success50, RoundedCornerShape(10.dp)).padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(tr("الرصيد بعد العملية"), fontWeight = FontWeight.SemiBold)
                    Text(money(newBal, cur), fontWeight = FontWeight.Bold, color = if (newBal > 0.009) HP.Danger else HP.Success)
                }
                if (newBal < -0.009) Text(
                    tr("الزائد {0} يصبح رصيدًا لصالح الزبون.", money(-newBal, cur)),
                    color = HP.Success, fontSize = 12.sp,
                )
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), accent, busy = busy) {
                if (amount <= 0) { err = tr("أدخل المبلغ"); return@ActionButton }
                if (negative) confirmNeg = true else save()
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    // Safety step for negative entries: easy to tap by mistake on a phone.
    if (confirmNeg) AlertDialog(
        onDismissRequest = { confirmNeg = false },
        title = { Text(tr("تأكيد الإضافة إلى الدين"), color = HP.Danger) },
        text = {
            Text(
                tr("سيُضاف {0} إلى دين {1}.\nالرصيد بعد العملية: {2}.\nتأكيد؟", money(amount, cur), who.name, money(newBal, cur)),
            )
        },
        confirmButton = {
            ActionButton(tr("تأكيد"), HP.Danger) { confirmNeg = false; save() }
        },
        dismissButton = { TextButton(onClick = { confirmNeg = false }) { Text(tr("إلغاء")) } },
    )
}

private class PickerData(val customers: List<Customer>, val balances: Map<String, Double>)

@Composable
internal fun CustomerPicker(
    repo: Repo, shop: Shop, onAuthLost: () -> Unit, onDismiss: () -> Unit, onPick: (Balance) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    var addNew by remember { mutableStateOf(false) }
    val data = rememberLoad(onAuthLost = onAuthLost) {
        coroutineScope {
            val c = async { repo.customers().values.filter { !it.archived }.sortedBy { it.name } }
            val b = async { repo.customerBalances() }
            PickerData(c.await(), b.await())
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("اختر الزبون")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    q, { q = it }, singleLine = true, textStyle = freeText, placeholder = { Text(tr("الاسم أو الهاتف")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth(),
                )
                when (val s = data.state) {
                    is Load.Loading -> CircularProgressIndicator(Modifier.size(24.dp))
                    is Load.Err -> Text(errorText(s.error), color = HP.Danger)
                    is Load.Ok -> {
                        val n = q.trim().lowercase()
                        val shown = s.value.customers.filter { n.isEmpty() || it.name.lowercase().contains(n) || it.phone.contains(n) }.take(50)
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            if (shown.isEmpty()) Text(tr("لا توجد نتائج"), color = HP.Muted)
                            shown.forEach { c ->
                                val bal = s.value.balances[c.id] ?: 0.0
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { onPick(Balance(c.id, c.name, c.phone, bal)) }
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(bidi(c.name), modifier = Modifier.weight(1f))
                                    if (kotlin.math.abs(bal) > 0.009) Text(
                                        money(bal, shop.currency), fontSize = 12.sp,
                                        color = if (bal > 0) HP.Danger else HP.Success,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
        dismissButton = {
            TextButton(onClick = { addNew = true }) {
                Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(6.dp)); Text(tr("+ زبون جديد"))
            }
        },
    )
    if (addNew) NewCustomerDialog(repo, onAuthLost, initialName = q, onDismiss = { addNew = false }) { c ->
        addNew = false
        val bal = (data.state as? Load.Ok)?.value?.balances?.get(c.id) ?: 0.0
        onPick(Balance(c.id, c.name, c.phone, bal))
    }
}

/** Desktop default template "waTpl_debt". */
/** Says plainly who owes whom: "رصيدكم" alone could read as money the shop owes the customer. */
internal fun owedLine(balance: Double, shop: Shop): String = when {
    balance > 0.009 -> "المبلغ المتبقي عليكم لصالح ${shop.name} هو: ${money(balance, shop.currency)}"
    balance < -0.009 -> "لكم مبلغ لدى ${shop.name}: ${money(-balance, shop.currency)}"
    else -> "حسابكم لدى ${shop.name} مسدَّد بالكامل، لا يوجد أي مبلغ متبقٍّ عليكم."
}

private fun debtMessage(b: Balance, shop: Shop) =
    "السلام عليكم ${b.name}،\n" + (if (b.balance > 0.009) "نذكّركم بأن " else "") + owedLine(b.balance, shop) +
        "\nشكراً لكم.\n${shop.phone}"

internal fun receiptMessage(s: SavedPayment, shop: Shop): String {
    val cur = shop.currency
    val line = if (s.amount >= 0) "استلمنا منكم ${money(s.amount, cur)}" else "أُضيف إلى حسابكم ${money(-s.amount, cur)}"
    return "السلام عليكم ${s.who.name}،\n$line\n" + owedLine(s.newBalance, shop) + "\nشكراً لكم.\n${shop.phone}"
}

/** Customer details from the debts list, with «تعديل» for everyone but the technician (as for products). */
@Composable
private fun CustomerInfoDialog(
    repo: Repo, b: Balance, cur: String, onAuthLost: () -> Unit,
    onPay: () -> Unit, onStatement: () -> Unit, onChanged: () -> Unit, onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<CustomerInfo?>(null) }
    val l = rememberLoad(b.id, onAuthLost = onAuthLost) { repo.customerInfo(b.id) to repo.role() }
    val loaded = (l.state as? Load.Ok)?.value
    val info = loaded?.first
    val role = loaded?.second ?: repo.cachedRole()
    val canEdit = role != null && role != "technician"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(bidi(info?.name ?: b.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KV(tr("الرصيد"), money(b.balance, cur))
                val st = l.state
                when {
                    info != null -> {
                        KV(tr("الهاتف"), info.phone, ltr = true)
                        KV(tr("العنوان"), info.address)
                        if (role == "admin") KV(tr("سقف الدين"), if (info.creditLimit > 0) money(info.creditLimit, cur) else tr("بلا سقف"))
                        KV(tr("ملاحظات"), info.notes)
                    }
                    st is Load.Err -> Text(errorText(st.error), color = HP.Danger, fontSize = 13.sp)
                    st is Load.Loading -> CircularProgressIndicator(Modifier.padding(8.dp))
                    else -> {}
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onStatement, modifier = Modifier.weight(1f)) { Text(tr("كشف الحساب"), maxLines = 1) }
                    OutlinedButton(onClick = onPay, modifier = Modifier.weight(1f)) { Text(tr("تسلّم دفعة"), maxLines = 1) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
        dismissButton = if (canEdit && info != null) { {
            TextButton(onClick = { editing = info }) {
                Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(4.dp)); Text(tr("تعديل"))
            }
        } } else null,
    )
    editing?.let { c ->
        NewCustomerDialog(repo, onAuthLost, edit = c, onDismiss = { editing = null }) {
            editing = null
            l.reload()
            onChanged()
        }
    }
}

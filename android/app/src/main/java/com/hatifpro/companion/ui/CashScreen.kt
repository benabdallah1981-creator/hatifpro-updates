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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.CASH_NOTES
import com.hatifpro.companion.data.CashBook
import com.hatifpro.companion.data.CashCount
import com.hatifpro.companion.data.CashDay
import com.hatifpro.companion.data.CashMove
import com.hatifpro.companion.data.CountResult
import com.hatifpro.companion.data.OnceGuard
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.hatifpro.companion.data.cachedCash
import com.hatifpro.companion.data.cash
import com.hatifpro.companion.data.cashBook
import com.hatifpro.companion.data.cashCount
import com.hatifpro.companion.data.cashMove
import com.hatifpro.companion.data.describeMoves
import com.hatifpro.companion.data.MoveDesc
import com.hatifpro.companion.data.normalizeIso
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val zone get() = ZoneId.systemDefault()

fun dayTitle(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale(UiPrefs.lang)))

fun timeOf(iso: String): String = try {
    ltr(Instant.parse(normalizeIso(iso)).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")))
} catch (_: Exception) { "" }

fun signed(v: Double, cur: String) = signedMoney(v, cur)

/** ✓ مطابق / عجز / زيادة (or "starting point" for the first count), like the desktop badge. */
@Composable
fun DiffBadge(diff: Double?, cur: String) {
    when {
        diff == null -> Pill(tr("نقطة البداية"), HP.Bg, HP.Muted)
        Math.abs(diff) < 0.005 -> Pill(tr("✓ مطابق"), HP.Success50, HP.Success)
        diff < 0 -> Pill(tr("عجز") + " " + money(-diff, cur), HP.Danger50, HP.Danger)
        else -> Pill(tr("زيادة") + " " + money(diff, cur), HP.Warning50, HP.Warning)
    }
}

/** Desktop "الصندوق": the drawer computed day by day from the counts and the cash movements. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit, onClose: () -> Unit) {
    val cur = shop.currency
    BackHandler { onClose() }
    val roleL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedRole() }) { repo.role() }
    val role = (roleL.state as? Load.Ok)?.value
    val isAdmin = role == "admin"
    val l = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedCash() }) { repo.cash() }
    var counting by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(0) } // +1 add, −1 take
    var openDay by remember { mutableStateOf<CashDay?>(null) }
    var openSale by remember { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Text(tr("الصندوق"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        }
        LoadView(l) { data ->
            val book = remember(data) { cashBook(data.counts, data.moves, zone) }
            val today = LocalDate.now(zone)
            val day = book.day(today)
            val last = data.counts.lastOrNull()
            val started = last != null
            val mineToday = data.moves.filter { it.kind.startsWith("manual") && repo.dayOf(it.createdAt) == today }
            val shownMoves = if (isAdmin) day.moves.filter {
                filter == "all" || (filter == "in" && it.amount > 0) || (filter == "out" && it.amount < 0)
            } else mineToday
            // Newest first (the desktop lists them oldest first).
            val shownNewest = shownMoves.reversed()
            val descL = rememberLoad(shownMoves.map { it.id }, onAuthLost = onAuthLost) { repo.describeMoves(shownMoves) }
            val desc = (descL.state as? Load.Ok)?.value.orEmpty()

            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!started) {
                        item {
                            Card {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(tr("ابدأ بعدّ الدرج مرة واحدة"), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(tr("عُدّ النقود الموجودة في الدرج الآن واكتب المبلغ. هذه نقطة البداية، وبعدها يحسب البرنامج كل شيء تلقائياً يوماً بيوم، دون فتح ولا إغلاق."), color = HP.Muted, fontSize = 14.sp)
                                    Button(onClick = { counting = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("عُدّ الدرج لأول مرة")) }
                                }
                            }
                        }
                        return@LazyColumn
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { counting = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(6.dp)); Text(tr("عدّ الدرج"), fontWeight = FontWeight.Bold)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { moving = -1 }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.Remove, null, tint = HP.Danger); Spacer(Modifier.width(4.dp)); Text(tr("أخذت مالاً"))
                                }
                                OutlinedButton(onClick = { moving = 1 }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.Add, null, tint = HP.Success); Spacer(Modifier.width(4.dp)); Text(tr("أضفت مالاً"))
                                }
                            }
                            last?.let { c ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(tr("آخر عدّ") + ": " + dateTime(c.createdAt), color = HP.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    if (isAdmin) DiffBadge(c.diff, cur)
                                }
                            }
                        }
                    }
                    if (isAdmin) {
                        item { TodayCard(day, book.balance, cur) { filter = it } }
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("تفاصيل اليوم"), fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(4.dp))
                                listOf("all" to tr("الكل"), "in" to tr("دخل نقداً"), "out" to tr("خرج")).forEach { (k, t) ->
                                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(t) })
                                }
                            }
                        }
                    } else {
                        item { Text(tr("الإدخال والإخراج اليدوي"), fontWeight = FontWeight.Bold) }
                    }
                    if (shownMoves.isEmpty()) item { Text(tr("لا توجد حركات بعد"), color = HP.Muted, modifier = Modifier.padding(8.dp)) }
                    items(shownNewest, key = { it.id }) { m -> MoveRow(m, desc[m.id], cur) { openSale = it } }
                    if (!isAdmin) item {
                        Text(tr("«عدّ الدرج»: عُدّ النقود واكتب المبلغ. «أخذت مالاً» أو «أضفت مالاً»: مع كتابة السبب."), color = HP.Muted, fontSize = 13.sp)
                    }
                    if (isAdmin) {
                        val hist = book.history()
                        if (hist.isNotEmpty()) item { Text(tr("الأيام"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
                        items(hist, key = { "d" + it.day }) { d -> DayRow(d, cur) { openDay = d } }
                    }
                }
            }
            openDay?.let { d -> DayDialog(repo, d, data.names, cur, onAuthLost, onSale = { openSale = it }) { openDay = null } }
        }
    }

    if (counting) {
        val first = (l.state as? Load.Ok)?.value?.counts?.isEmpty() ?: true
        CountDialog(repo, cur, first, isAdmin, onDismiss = { counting = false }) { counting = false; l.reload() }
    }
    // Tap on an invoice line: the same invoice view as the sales history.
    openSale?.let { id -> SaleViewDialog(repo, shop, id, onAuthLost, onClose = { openSale = null }) { l.reload() } }
    if (moving != 0) MoveDialog(repo, moving, cur, onDismiss = { moving = 0 }) { moving = 0; l.reload() }
}

@Composable
private fun TodayCard(day: CashDay, balance: Double?, cur: String, onFilter: (String) -> Unit) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(dayTitle(day.day), color = HP.Muted, fontWeight = FontWeight.SemiBold)
            SumRow(tr("في بداية اليوم"), day.start?.let { money(it, cur) } ?: "—", HP.Text)
            SumRow("+ " + tr("دخل نقداً"), money(day.inn, cur), HP.Success) { onFilter("in") }
            SumRow("− " + tr("خرج"), money(day.out, cur), HP.Danger) { onFilter("out") }
            Row(
                Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(10.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("= " + tr("يجب أن يكون في الدرج الآن"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(balance?.let { money(it, cur) } ?: "—", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = HP.Primary)
            }
            Text(tr("بداية كل يوم = نهاية اليوم السابق تلقائياً. اضغط «عدّ الدرج» متى شئت للتأكد؛ المبلغ المعدود يصبح الأساس."), color = HP.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SumRow(label: String, value: String, color: Color, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, color = color, fontSize = 16.sp)
    }
}

@Composable
private fun MoveRow(m: CashMove, desc: MoveDesc?, cur: String, onSale: (String) -> Unit) {
    val sale = desc?.saleId
    Row(
        Modifier.fillMaxWidth().background(HP.Surface, RoundedCornerShape(10.dp))
            .let { if (sale != null) it.clickable { onSale(sale) } else it }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(timeOf(m.createdAt), color = HP.Muted, fontSize = 12.sp)
        Spacer(Modifier.width(10.dp))
        Text(bidi(desc?.text ?: "…"), fontSize = 14.sp, color = if (sale != null) HP.Primary else HP.Text, modifier = Modifier.weight(1f))
        Text(signed(m.amount, cur), fontWeight = FontWeight.Bold, color = if (m.amount > 0) HP.Success else HP.Danger)
    }
}

@Composable
private fun DayRow(d: CashDay, cur: String, onClick: () -> Unit) {
    Card(Modifier.clickable(onClick = onClick)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(dayTitle(d.day), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(d.end?.let { money(it, cur) } ?: "—", fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("في بداية اليوم") + " " + (d.start?.let { money(it, cur) } ?: "—"), color = HP.Muted, fontSize = 12.sp)
                if (d.inn > 0) Text(signedMoney(d.inn, cur, "+"), color = HP.Success, fontSize = 12.sp)
                if (d.out > 0) Text(signedMoney(d.out, cur, "−"), color = HP.Danger, fontSize = 12.sp)
            }
            d.counts.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(timeOf(c.createdAt) + " · " + money(c.counted, cur), fontSize = 12.sp)
                    DiffBadge(c.diff, cur)
                }
            }
        }
    }
}

@Composable
private fun DayDialog(
    repo: Repo, d: CashDay, names: Map<String, String>, cur: String, onAuthLost: () -> Unit,
    onSale: (String) -> Unit, onDismiss: () -> Unit,
) {
    val descL = rememberLoad(d.day, onAuthLost = onAuthLost) { repo.describeMoves(d.moves) }
    val desc = (descL.state as? Load.Ok)?.value.orEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dayTitle(d.day)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KV(tr("في بداية اليوم"), d.start?.let { money(it, cur) } ?: "—")
                KV(tr("دخل نقداً"), signedMoney(d.inn, cur, "+"))
                KV(tr("خرج"), signedMoney(d.out, cur, "−"))
                KV(tr("نهاية اليوم"), d.end?.let { money(it, cur) } ?: "—")
                d.counts.forEach { c ->
                    Column(Modifier.fillMaxWidth().background(HP.Bg, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr("عدّ الدرج") + " " + timeOf(c.createdAt) + ": " + money(c.counted, cur), fontSize = 13.sp)
                            DiffBadge(c.diff, cur)
                        }
                        names[c.createdBy]?.takeIf { it.isNotBlank() }?.let { Text(bidi(it), color = HP.Muted, fontSize = 12.sp) }
                        if (c.note.isNotBlank()) Text(bidi(c.note), color = HP.Muted, fontSize = 12.sp)
                    }
                }
                if (d.moves.isEmpty()) Text(tr("لا توجد حركات بعد"), color = HP.Muted)
                d.moves.asReversed().forEach { m -> MoveRow(m, desc[m.id], cur, onSale) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
    )
}

private fun parseNum(s: String) = s.trim().replace(',', '.').toDoubleOrNull()

@Composable
private fun CountDialog(repo: Repo, cur: String, first: Boolean, isAdmin: Boolean, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes = remember { mutableStateListOf(*Array(CASH_NOTES.size) { "" }) }
    var counted by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<CountResult?>(null) }
    val guard = remember { OnceGuard() }

    result?.let { r ->
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text(tr("عدّ الدرج")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        r.expected == null -> Text(tr("✓ سُجّلت نقطة البداية: {a}. من الآن يُحسب الصندوق تلقائياً.").replace("{a}", money(r.counted, cur)))
                        isAdmin -> {
                            KV(tr("المتوقع"), money(r.expected, cur))
                            KV(tr("المعدود"), money(r.counted, cur))
                            DiffBadge(r.diff, cur)
                        }
                        else -> Text(tr("✓ تم العدّ وأُرسل للمدير."))
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDone) { Text(tr("إغلاق")) } },
        )
        return
    }

    fun fromNotes() {
        val sum = CASH_NOTES.indices.sumOf { i -> CASH_NOTES[i] * (notes[i].trim().toLongOrNull()?.coerceAtLeast(0) ?: 0L) }
        counted = if (sum > 0) sum.toString() else ""
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(if (first) "عُدّ الدرج لأول مرة" else "عدّ الدرج")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr(if (first) "اكتب عدد كل ورقة أو قطعة، أو المبلغ مباشرة. هذا المبلغ يصبح نقطة البداية." else "اكتب عدد كل ورقة أو قطعة، أو اكتب المبلغ المعدود مباشرة."),
                    color = HP.Muted, fontSize = 13.sp,
                )
                CASH_NOTES.indices.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { i ->
                            OutlinedTextField(
                                notes[i], { v -> notes[i] = v.filter { it.isDigit() }.take(5); fromNotes() },
                                label = { Text(ltr("${CASH_NOTES[i]} ×"), fontSize = 12.sp) }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                AmountField(counted, { counted = it }, tr("المعدود"), cur)
                OutlinedTextField(note, { note = it.take(300) }, label = { Text(tr("ملاحظات")) }, textStyle = freeText, maxLines = 3, modifier = Modifier.fillMaxWidth())
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), HP.Primary, busy = busy) {
                val v = parseNum(counted)
                if (counted.isBlank() || v == null || v < 0) { err = tr("المعدود") + " : " + tr("مطلوب"); return@ActionButton }
                busy = true; err = null
                scope.launch {
                    try {
                        result = repo.cashCount(v, note.trim(), guard)
                    } catch (e: Exception) {
                        err = errorText(e); toast(ctx, errorText(e))
                    }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

@Composable
private fun MoveDialog(repo: Repo, sign: Int, cur: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val guard = remember { OnceGuard() }
    val color = if (sign > 0) HP.Success else HP.Danger
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(if (sign > 0) "أضفت مالاً" else "أخذت مالاً"), color = color) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AmountField(amount, { amount = it.replace("-", "") }, tr("المبلغ"), cur, color = color)
                OutlinedTextField(
                    reason, { reason = it.take(200) }, label = { Text(tr("السبب")) }, textStyle = freeText, singleLine = true,
                    placeholder = { Text(tr(if (sign > 0) "مثال: صرف (فكة)" else "مثال: أخذها المالك، شراء ماء للمحل"), fontSize = 13.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )
                err?.let { Text(it, color = HP.Danger, textAlign = TextAlign.Start) }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), color, busy = busy) {
                val v = parseNum(amount) ?: 0.0
                if (v <= 0) { err = tr("المبلغ") + " : " + tr("مطلوب"); return@ActionButton }
                if (reason.isBlank()) { err = tr("السبب") + " : " + tr("مطلوب"); return@ActionButton }
                busy = true; err = null
                scope.launch {
                    try {
                        repo.cashMove(sign * v, reason.trim(), guard)
                        toast(ctx, tr("تم الحفظ"))
                        onDone()
                    } catch (e: Exception) {
                        err = errorText(e); toast(ctx, errorText(e))
                    }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

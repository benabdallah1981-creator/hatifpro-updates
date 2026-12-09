package com.hatifpro.companion.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.OnceGuard
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.ShareSum
import com.hatifpro.companion.data.Shop
import com.hatifpro.companion.data.StaffData
import com.hatifpro.companion.data.Worker
import com.hatifpro.companion.data.WorkerDay
import com.hatifpro.companion.data.WorkerMonth
import com.hatifpro.companion.data.WorkerPay
import com.hatifpro.companion.data.addPeriod
import com.hatifpro.companion.data.cachedStaff
import com.hatifpro.companion.data.currentPeriod
import com.hatifpro.companion.data.deleteWorker
import com.hatifpro.companion.data.deleteWorkerPay
import com.hatifpro.companion.data.historyPeriods
import com.hatifpro.companion.data.jsDay
import com.hatifpro.companion.data.payPeriods
import com.hatifpro.companion.data.payWorker
import com.hatifpro.companion.data.periodOf
import com.hatifpro.companion.data.saveWorker
import com.hatifpro.companion.data.staff
import com.hatifpro.companion.data.toggleDay
import com.hatifpro.companion.data.waPhone
import com.hatifpro.companion.data.workerCycle
import com.hatifpro.companion.data.workerMonth
import com.hatifpro.companion.data.workerShares
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun today() = LocalDate.now(ZoneId.systemDefault())
private fun loc() = Locale(UiPrefs.lang)
private fun dmy(d: LocalDate) = ltr(d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
private fun dayMonth(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("d MMMM", loc()))

/** "15 نوفمبر – 14 ديسمبر 2026", like the desktop period label. */
fun cycleLabel(w: Worker, period: String): String {
    val c = workerCycle(w, period)
    return dayMonth(c.start) + " – " + dayMonth(c.end) + " " + c.end.year
}

/** Weekday name for a JavaScript day number (0 = Sunday). */
private fun weekdayName(js: Int, short: Boolean = false): String =
    LocalDate.of(2023, 1, 1).plusDays(js.toLong()).format(DateTimeFormatter.ofPattern(if (short) "EEE" else "EEEE", loc()))

private fun payKindLabel(kind: String) = tr(when (kind) { "advance" -> "تسبيق"; "share" -> "دفع حصة الصيانة"; else -> "دفع الأجر" })

/** WhatsApp to the worker when the number is usable, otherwise the phone's share sheet. */
private fun sendText(ctx: Context, phone: String, text: String) {
    if (waPhone(phone).isNotEmpty()) return openWhatsApp(ctx, phone, text)
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try { ctx.startActivity(Intent.createChooser(i, null)) } catch (_: Exception) { toast(ctx, tr("لا يوجد تطبيق لفتح الرابط")) }
}

private fun salarySlip(shop: Shop, w: Worker, m: WorkerMonth, pay: WorkerPay?): String {
    val cur = shop.currency
    fun mo(v: Double) = money(v, cur)
    return buildString {
        appendLine("*${shop.name}*")
        appendLine(tr("وصل أجر"))
        appendLine(tr("العامل") + ": " + w.name)
        appendLine(tr("الفترة") + ": " + cycleLabel(w, m.period))
        appendLine(tr("يُستحق يوم") + ": " + dmy(m.cycle.due))
        appendLine(tr(if (w.payType == "daily") "أيام العمل × أجر اليوم" else "الأجر الشهري") + ": " + mo(m.base))
        if (m.deduct > 0) appendLine(tr("خصم الغياب") + ": " + signedMoney(m.deduct, cur, "−"))
        if (m.extraAmt > 0) appendLine(tr("عمل إضافي") + ": " + signedMoney(m.extraAmt, cur, "+"))
        appendLine(tr("المستحق") + ": " + mo(m.due))
        if (m.advances > 0) appendLine(tr("التسبيقات") + ": " + signedMoney(m.advances, cur, "−"))
        if (m.salaries > 0) appendLine(tr("الأجر المدفوع") + ": " + signedMoney(m.salaries, cur, "−"))
        pay?.let { appendLine(payKindLabel(it.kind) + ": " + mo(it.amount)) }
        append(tr("الباقي له") + ": " + mo(m.rest))
    }
}

private fun shareSlip(shop: Shop, w: Worker, s: ShareSum, amount: Double): String {
    val cur = shop.currency
    return buildString {
        appendLine("*${shop.name}*")
        appendLine(tr("وصل حصة الصيانة"))
        appendLine(tr("العامل") + ": " + w.name)
        appendLine(tr("حصة الفني") + " (" + s.n + " " + tr("جهاز") + "): " + money(s.earned, cur))
        appendLine(tr("دفع حصة الصيانة") + ": " + money(amount, cur))
        append(tr("الباقي له") + ": " + money(s.rest, cur))
    }
}

private class Row3(val w: Worker, val per: String, val c: WorkerMonth)

/** Desktop "العمال" (admin only): pay periods, attendance, advances, salaries and repair shares. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkersScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit, onClose: () -> Unit) {
    val cur = shop.currency
    BackHandler { onClose() }
    val l = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedStaff() }) { repo.staff() }
    var offset by rememberSaveable { mutableStateOf(0) }
    var showOff by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Worker?>(null) }
    var adding by remember { mutableStateOf(false) }
    var attend by remember { mutableStateOf<Pair<Worker, String>?>(null) }
    var paying by remember { mutableStateOf<Triple<Worker, String, String>?>(null) } // worker, kind, period
    var sharing by remember { mutableStateOf<Worker?>(null) }
    var history by remember { mutableStateOf<Worker?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Text(tr("العمال"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { adding = true }) {
                Icon(Icons.Filled.PersonAdd, null); Spacer(Modifier.width(4.dp)); Text(tr("عامل جديد"))
            }
        }
        LoadView(l) { data ->
            val td = today()
            val shares = remember(data) { workerShares(data.workers, data.repairs, data.parts, data.pays) }
            val rows = data.workers.filter { showOff || it.active }.map { w ->
                val per = addPeriod(currentPeriod(w, td), offset)
                Row3(w, per, workerMonth(w, per, data.days, data.pays, td))
            }.filter { it.c.started || it.c.paid > 0 || it.w.payType == "share" }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("الشهر السابق")) }
                            Text(
                                when (offset) { 0 -> tr("الفترة الحالية"); -1 -> tr("الفترة السابقة"); else -> tr("قبل {n} فترات").replace("{n}", (-offset).toString()) },
                                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { if (offset < 0) offset++ }, enabled = offset < 0) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("الشهر التالي"))
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { showOff = !showOff }) {
                            Checkbox(showOff, { showOff = it })
                            Text(tr("إظهار المتوقفين"))
                        }
                    }
                    item {
                        Text(
                            tr("الأجور لا تدخل في المصاريف ولا في الأرباح. ما تدفعه نقداً من الدرج يخرج فقط من حساب الصندوق."),
                            color = HP.Primary, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(10.dp)).padding(10.dp),
                        )
                    }
                    if (rows.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Total(tr("المستحق"), money(rows.sumOf { it.c.due }, cur), HP.Text, Modifier.weight(1f))
                            Total(tr("المأخوذ"), money(rows.sumOf { it.c.paid }, cur), HP.Primary, Modifier.weight(1f))
                            Total(tr("الباقي له"), money(rows.sumOf { it.c.rest }, cur), HP.Danger, Modifier.weight(1f))
                        }
                    }
                    if (data.workers.isEmpty()) item { EmptyState(tr("لا يوجد عمال بعد. أضف عاملاً بزر «عامل جديد».")) }
                    items(rows, key = { it.w.id }) { r ->
                        WorkerCard(
                            r.w, r.c, shares[r.w.id], cur,
                            onAttend = { attend = r.w to r.per },
                            onAdvance = { paying = Triple(r.w, "advance", r.per) },
                            onPay = { paying = Triple(r.w, "salary", r.per) },
                            onShare = { sharing = r.w },
                            onHistory = { history = r.w },
                            onEdit = { editing = r.w },
                        )
                    }
                }
            }
            attend?.let { (w, per) ->
                AttendanceDialog(repo, w, per, data.days.filter { it.workerId == w.id }, data.pays, cur) { changed -> attend = null; if (changed) l.reload() }
            }
            paying?.let { (w, kind, per) ->
                PayDialog(repo, shop, w, kind, per, data, onDismiss = { paying = null }) { paying = null; l.reload() }
            }
            sharing?.let { w ->
                shares[w.id]?.let { s -> ShareDialog(repo, shop, w, s, onDismiss = { sharing = null }) { sharing = null; l.reload() } }
            }
            history?.let { w -> HistoryDialog(repo, shop, w, data, shares[w.id], onDismiss = { history = null }) { l.reload() } }
        }
    }
    if (adding || editing != null) WorkerForm(repo, editing, onDismiss = { adding = false; editing = null }) {
        adding = false; editing = null; l.reload()
    }
}

@Composable
private fun Total(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.background(HP.Surface, RoundedCornerShape(10.dp)).border(1.dp, HP.Border, RoundedCornerShape(10.dp)).padding(8.dp)) {
        Text(label, color = HP.Muted, fontSize = 12.sp)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkerCard(
    w: Worker, c: WorkerMonth, share: ShareSum?, cur: String,
    onAttend: () -> Unit, onAdvance: () -> Unit, onPay: () -> Unit, onShare: () -> Unit, onHistory: () -> Unit, onEdit: () -> Unit,
) {
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(w.name, HP.Primary, HP.Primary50, 38)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(bidi(w.name) + if (w.job.isNotBlank()) " — " + bidi(w.job) else "", fontWeight = FontWeight.Bold)
                    if (w.phone.isNotBlank()) Text(ltr(w.phone), color = HP.Muted, fontSize = 12.sp)
                }
                if (!w.active) Pill(tr("متوقف"), HP.Bg, HP.Muted)
            }
            Text(
                if (w.payType == "share") tr("بالحصة فقط (بدون أجر)")
                else money(w.salary, cur) + " / " + tr(if (w.payType == "daily") "يوم" else "شهر"),
                color = HP.Muted, fontSize = 13.sp,
            )
            if (c.started) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("يُستحق يوم") + " " + dmy(c.cycle.due), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (c.isDue) tr("حان موعده") else tr("بعد {n} يوماً").replace("{n}", c.daysLeft.toString()),
                        color = if (c.isDue) HP.Danger else HP.Muted, fontSize = 12.sp,
                    )
                }
                if (c.absent + c.half + c.extra > 0) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (c.absent > 0) Pill("${c.absent} " + tr("غياب"), HP.Danger50, HP.Danger)
                    if (c.half > 0) Pill("${c.half} " + tr("نصف يوم"), HP.Warning50, HP.Warning)
                    if (c.extra > 0) Pill("+${c.extra} " + tr("عمل إضافي"), HP.Success50, HP.Success)
                }
            }
            if (w.payType != "share") {
                KV(tr("المستحق"), money(c.due, cur))
                KV(tr("المأخوذ"), money(c.paid, cur))
                Row(Modifier.fillMaxWidth()) {
                    Text(tr("الباقي له"), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(money(c.rest, cur), fontWeight = FontWeight.Bold, color = if (c.rest > 0) HP.Danger else if (c.rest < 0) HP.Warning else HP.Success)
                }
                if (c.rest < 0) Text(tr("أخذ أكثر من مستحقه"), color = HP.Warning, fontSize = 12.sp)
            }
            if (share != null && (share.n > 0 || share.paid > 0)) {
                KV(tr("حصة الفني") + " (${share.n} " + tr("جهاز") + ")", tr("الباقي له") + ": " + money(share.rest, cur))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (w.payType != "share" && c.started) {
                    OutlinedButton(onClick = onAttend) { Text(tr("الحضور والغياب")) }
                    OutlinedButton(onClick = onAdvance) { Text(tr("تسبيق")) }
                    OutlinedButton(onClick = onPay) { Text(tr("دفع الأجر"), color = HP.Success) }
                }
                if (share != null && (share.n > 0 || share.paid > 0 || w.payType == "share")) OutlinedButton(onClick = onShare) { Text(tr("دفع حصة الصيانة")) }
                TextButton(onClick = onHistory) { Text(tr("سجل العامل")) }
                TextButton(onClick = onEdit) { Text(tr("تعديل")) }
            }
        }
    }
}

// ---------------- Attendance calendar ----------------

@Composable
private fun AttendanceDialog(
    repo: Repo, w: Worker, startPer: String, days0: List<WorkerDay>, pays: List<WorkerPay>, cur: String, onClose: (changed: Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var per by remember { mutableStateOf(startPer) }
    var days by remember { mutableStateOf(days0) }
    var changed by remember { mutableStateOf(false) }
    var busyDay by remember { mutableStateOf<LocalDate?>(null) }
    val td = today()
    val cy = workerCycle(w, per)
    val m = workerMonth(w, per, days, pays, td)
    val st = days.associate { it.day to it.status }
    val start = w.startDate
    val curPer = currentPeriod(w, td)
    val canPrev = start == null || !workerCycle(w, addPeriod(per, -1)).end.isBefore(start)

    AlertDialog(
        onDismissRequest = { onClose(changed) },
        title = { Text(tr("الحضور والغياب") + " — " + w.name, fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { per = addPeriod(per, -1) }, enabled = canPrev) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tr("الشهر السابق"))
                    }
                    Text(cycleLabel(w, per), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { per = addPeriod(per, 1) }, enabled = per < curPer) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr("الشهر التالي"))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    (0..6).forEach { Text(weekdayName(it, short = true), Modifier.weight(1f), fontSize = 11.sp, color = HP.Muted, textAlign = TextAlign.Center, maxLines = 1) }
                }
                val cells = ArrayList<LocalDate?>()
                repeat(jsDay(cy.start)) { cells.add(null) }
                var d = cy.start
                while (!d.isAfter(cy.end)) { cells.add(d); d = d.plusDays(1) }
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        (0 until 7).forEach { i ->
                            val day = week.getOrNull(i)
                            Box(Modifier.weight(1f).aspectRatio(0.8f)) {
                                if (day != null) {
                                    val off = w.offDay != null && jsDay(day) == w.offDay
                                    val disabled = day.isAfter(td) || (start != null && day.isBefore(start))
                                    val s = st[day]
                                    val (bg, fg, label) = when {
                                        disabled -> Triple(HP.Bg, HP.Muted, "")
                                        off && s == "present" -> Triple(HP.Primary50, HP.Primary, tr("عمل إضافي"))
                                        off -> Triple(HP.Bg, HP.Muted, tr("عطلة"))
                                        s == "absent" -> Triple(HP.Danger50, HP.Danger, tr("غائب"))
                                        s == "half" -> Triple(HP.Warning50, HP.Warning, tr("نصف يوم"))
                                        else -> Triple(HP.Success50, HP.Success, tr("حاضر"))
                                    }
                                    Column(
                                        Modifier.fillMaxSize().background(bg, RoundedCornerShape(6.dp))
                                            .let { if (!disabled && busyDay == null) it.clickable {
                                                busyDay = day
                                                scope.launch {
                                                    try { days = repo.toggleDay(w, day); changed = true } catch (e: Exception) { toast(ctx, errorText(e)) }
                                                    busyDay = null
                                                }
                                            } else it }.padding(2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(day.dayOfMonth.toString(), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (disabled) HP.Muted else HP.Text)
                                        Text(if (busyDay == day) "…" else label, fontSize = 8.sp, color = fg, maxLines = 1, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                }
                Text(tr("اضغط على اليوم لتغيير حالته: حاضر ← غائب ← نصف يوم. في يوم العطلة: عطلة ← عمل إضافي."), color = HP.Muted, fontSize = 12.sp)
                KV(tr("الغياب"), m.absent.toString())
                KV(tr("نصف يوم"), m.half.toString())
                KV(tr("عمل إضافي"), m.extra.toString())
                KV(tr("المستحق"), money(m.due, cur))
            }
        },
        confirmButton = { TextButton(onClick = { onClose(changed) }) { Text(tr("إغلاق")) } },
    )
}

// ---------------- Payments ----------------

@Composable
private fun FromDrawer(method: String, onChange: (String) -> Unit) {
    Text(tr("من أين دُفع؟"), fontWeight = FontWeight.SemiBold)
    Segmented(
        listOf(
            Triple("cash", tr("من الدرج"), HP.Primary to HP.Primary50),
            Triple("other", tr("خارج الدرج"), HP.Muted to HP.Bg),
        ),
        selected = method, onSelect = onChange,
    )
    Text(
        tr(if (method == "cash") "نقداً من الدرج (يخرج من حساب الصندوق)" else "من خارج الدرج (لا يمس الصندوق)"),
        color = HP.Muted, fontSize = 12.sp,
    )
}

@Composable
private fun CalcRow(label: String, value: String, color: Color = HP.Text, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, fontSize = if (bold) 16.sp else 13.sp)
    }
}

@Composable
private fun MonthCalc(w: Worker, m: WorkerMonth, cur: String) {
    Column(Modifier.fillMaxWidth().background(HP.Bg, RoundedCornerShape(10.dp)).padding(10.dp)) {
        CalcRow(tr("يُستحق يوم"), dmy(m.cycle.due) + if (m.isDue) "" else " (" + tr("بعد {n} يوماً").replace("{n}", m.daysLeft.toString()) + ")", HP.Muted)
        CalcRow(tr(if (w.payType == "daily") "أيام العمل × أجر اليوم" else "الأجر الشهري"), money(m.base, cur))
        if (m.deduct > 0) CalcRow(
            tr("خصم الغياب") + " (${m.absent} " + tr("غياب") + (if (m.half > 0) " + ${m.half} " + tr("نصف يوم") else "") + ")",
            signedMoney(m.deduct, cur, "−"), HP.Danger,
        )
        if (m.extra > 0 && w.payType != "daily") CalcRow(tr("عمل إضافي") + " (${m.extra})", signedMoney(m.extraAmt, cur, "+"), HP.Success)
        if (m.advances > 0) CalcRow(tr("التسبيقات"), signedMoney(m.advances, cur, "−"), HP.Danger)
        if (m.salaries > 0) CalcRow(tr("مدفوع سابقاً"), signedMoney(m.salaries, cur, "−"), HP.Danger)
        CalcRow(tr("الباقي له"), money(m.rest, cur), HP.Primary, bold = true)
    }
}

private fun parseAmount(s: String) = s.trim().replace(',', '.').toDoubleOrNull() ?: 0.0

@Composable
private fun PayDialog(repo: Repo, shop: Shop, w: Worker, kind: String, per0: String, data: StaffData, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = shop.currency
    val td = today()
    val periods = remember { payPeriods(w, td).let { if (per0 in it) it else it + per0 } }
    var per by remember { mutableStateOf(per0) }
    val m = workerMonth(w, per, data.days, data.pays, td)
    var amount by remember(per) { mutableStateOf(if (kind == "salary" && m.rest > 0) numInput(m.rest) else "") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<WorkerPay?>(null) }
    val guard = remember(per) { OnceGuard() }

    done?.let { p ->
        val after = workerMonth(w, per, data.days, data.pays + p, td)
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text(tr("تم الحفظ")) },
            text = {
                Column {
                    KV(payKindLabel(kind), money(p.amount, cur))
                    KV(tr("الباقي له"), money(after.rest, cur))
                }
            },
            confirmButton = { TextButton(onClick = { sendText(ctx, w.phone, salarySlip(shop, w, after, p)) }) { Text(tr("إرسال الوصل")) } },
            dismissButton = { TextButton(onClick = onDone) { Text(tr("إغلاق")) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr(if (kind == "advance") "تسبيق" else "دفع الأجر") + " — " + w.name, fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("الفترة"), fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    periods.forEach { p -> FilterChip(selected = per == p, onClick = { per = p }, label = { Text(cycleLabel(w, p), fontSize = 12.sp) }) }
                }
                MonthCalc(w, m, cur)
                AmountField(amount, { amount = it.replace("-", "") }, tr("المبلغ"), cur)
                FromDrawer(method) { method = it }
                OutlinedTextField(note, { note = it.take(200) }, label = { Text(tr("ملاحظات")) }, textStyle = freeText, singleLine = true, modifier = Modifier.fillMaxWidth())
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), HP.Success, busy = busy) {
                val v = parseAmount(amount)
                if (v <= 0) { err = tr("المبلغ") + " : " + tr("مطلوب"); return@ActionButton }
                busy = true; err = null
                scope.launch {
                    try {
                        repo.payWorker(w, per, kind, v, method, note.trim(), guard)
                        done = WorkerPay("", w.id, per, kind, v, method, note.trim(), "")
                    } catch (e: Exception) { err = errorText(e); toast(ctx, errorText(e)) }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

@Composable
private fun ShareDialog(repo: Repo, shop: Shop, w: Worker, s: ShareSum, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = shop.currency
    var amount by remember { mutableStateOf(if (s.rest > 0) numInput(s.rest) else "") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var paid by remember { mutableStateOf<Double?>(null) }
    val guard = remember { OnceGuard() }

    paid?.let { v ->
        val after = s.copy(paid = s.paid + v, rest = Math.round((s.rest - v) * 100) / 100.0)
        AlertDialog(
            onDismissRequest = onDone,
            title = { Text(tr("تم الحفظ")) },
            text = { Column { KV(tr("دفع حصة الصيانة"), money(v, cur)); KV(tr("الباقي له"), money(after.rest, cur)) } },
            confirmButton = { TextButton(onClick = { sendText(ctx, w.phone, shareSlip(shop, w, after, v)) }) { Text(tr("إرسال الوصل")) } },
            dismissButton = { TextButton(onClick = onDone) { Text(tr("إغلاق")) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("دفع حصة الصيانة") + " — " + w.name, fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.fillMaxWidth().background(HP.Bg, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    CalcRow(tr("حصة الفني") + " (${s.n} " + tr("جهاز") + ")", money(s.earned, cur))
                    if (s.paid > 0) CalcRow(tr("مدفوع سابقاً"), signedMoney(s.paid, cur, "−"), HP.Danger)
                    CalcRow(tr("الباقي له"), money(s.rest, cur), HP.Primary, bold = true)
                }
                AmountField(amount, { amount = it.replace("-", "") }, tr("المبلغ"), cur)
                FromDrawer(method) { method = it }
                OutlinedTextField(note, { note = it.take(200) }, label = { Text(tr("ملاحظات")) }, textStyle = freeText, singleLine = true, modifier = Modifier.fillMaxWidth())
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), HP.Success, busy = busy) {
                val v = parseAmount(amount)
                if (v <= 0) { err = tr("المبلغ") + " : " + tr("مطلوب"); return@ActionButton }
                busy = true; err = null
                scope.launch {
                    try {
                        // Desktop: a share payment is filed under the current calendar month.
                        repo.payWorker(w, periodOf(today()), "share", v, method, note.trim(), guard)
                        paid = v
                    } catch (e: Exception) { err = errorText(e); toast(ctx, errorText(e)) }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )
}

// ---------------- History ----------------

@Composable
private fun HistoryDialog(repo: Repo, shop: Shop, w: Worker, data: StaffData, share: ShareSum?, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cur = shop.currency
    val td = today()
    var pays by remember(data) { mutableStateOf(data.pays) }
    var delPay by remember { mutableStateOf<WorkerPay?>(null) }
    val mine = pays.filter { it.workerId == w.id }.sortedByDescending { it.createdAt }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("سجل العامل") + " — " + w.name, fontSize = 17.sp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (w.payType != "share") historyPeriods(w, td).forEach { p ->
                    val m = workerMonth(w, p, data.days, pays, td)
                    Column(Modifier.fillMaxWidth().background(HP.Bg, RoundedCornerShape(10.dp)).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(cycleLabel(w, p), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(tr("يُستحق يوم") + ": " + dmy(m.cycle.due), color = HP.Muted, fontSize = 11.sp)
                            }
                            TextButton(onClick = { sendText(ctx, w.phone, salarySlip(shop, w, m, null)) }) { Text(tr("الوصل"), fontSize = 12.sp) }
                        }
                        CalcRow(tr("الغياب"), ltr((m.absent + m.half * 0.5).let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() }))
                        CalcRow(tr("المستحق"), money(m.due, cur))
                        if (m.advances > 0) CalcRow(tr("التسبيقات"), money(m.advances, cur))
                        if (m.salaries > 0) CalcRow(tr("الأجر المدفوع"), money(m.salaries, cur))
                        CalcRow(tr("الباقي له"), money(m.rest, cur), if (m.rest > 0) HP.Danger else if (m.rest < 0) HP.Warning else HP.Success, bold = true)
                    }
                }
                if (share != null && share.list.isNotEmpty()) {
                    Text(tr("حصة الفني") + " — ${share.n} " + tr("جهاز") + " · " + tr("الباقي له") + ": " + money(share.rest, cur), fontWeight = FontWeight.Bold)
                    share.list.forEach { sl ->
                        val r = sl.repair
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text((r.number?.let { "N° $it — " } ?: "") + bidi(r.device), fontSize = 13.sp)
                                Text(
                                    (STATUS_LABEL[r.status] ?: r.status) + " · " + tr(if (r.split == "third") "ثلث للمحل / ثلثان للفني" else "نصف للمحل / نصف للفني"),
                                    color = HP.Muted, fontSize = 11.sp,
                                )
                            }
                            Text(money(sl.tech, cur), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
                Text(tr("الدفعات"), fontWeight = FontWeight.Bold)
                if (mine.isEmpty()) Text(tr("لا توجد دفعات"), color = HP.Muted)
                mine.forEach { p ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(payKindLabel(p.kind) + " · " + money(p.amount, cur), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(
                                dateTime(p.createdAt) + " · " + tr(if (p.method == "cash") "من الدرج" else "خارج الدرج") +
                                    (if (p.note.isNotBlank()) " · " + bidi(p.note) else ""),
                                color = HP.Muted, fontSize = 11.sp,
                            )
                        }
                        IconButton(onClick = { delPay = p }) { Icon(Icons.Filled.Delete, tr("حذف"), tint = HP.Danger) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
    )

    delPay?.let { p ->
        AlertDialog(
            onDismissRequest = { delPay = null },
            text = { Text(tr("حذف هذه الدفعة ({a})؟").replace("{a}", money(p.amount, cur))) },
            confirmButton = {
                TextButton(onClick = {
                    delPay = null
                    scope.launch {
                        try { repo.deleteWorkerPay(p.id); pays = pays - p; onChanged() } catch (e: Exception) { toast(ctx, errorText(e)) }
                    }
                }) { Text(tr("حذف"), color = HP.Danger) }
            },
            dismissButton = { TextButton(onClick = { delPay = null }) { Text(tr("إلغاء")) } },
        )
    }
}

// ---------------- Worker form ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkerForm(repo: Repo, w: Worker?, onDismiss: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = w == null
    var name by remember { mutableStateOf(w?.name.orEmpty()) }
    var phone by remember { mutableStateOf(w?.phone.orEmpty()) }
    var job by remember { mutableStateOf(w?.job.orEmpty()) }
    var start by remember { mutableStateOf((w?.startDate ?: today()).toString()) }
    var payType by remember { mutableStateOf(w?.payType ?: "monthly") }
    var salary by remember { mutableStateOf(w?.salary?.takeIf { it > 0 }?.let { numInput(it) }.orEmpty()) }
    var offDay by remember { mutableStateOf(if (isNew) 5 else w?.offDay) }
    var active by remember { mutableStateOf(w?.active ?: true) }
    var notes by remember { mutableStateOf(w?.notes.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var askDelete by remember { mutableStateOf(false) }
    val full = Modifier.fillMaxWidth()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (isNew) tr("عامل جديد") else w!!.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text(tr("الاسم") + " *") }, singleLine = true, textStyle = freeText, modifier = full)
                OutlinedTextField(
                    phone, { phone = it.take(30) }, label = { Text(tr("الهاتف")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = full,
                )
                OutlinedTextField(job, { job = it.take(60) }, label = { Text(tr("العمل")) }, placeholder = { Text(tr("بائع، مصلّح…")) }, singleLine = true, textStyle = freeText, modifier = full)
                OutlinedTextField(
                    start, { start = it.take(10) }, label = { Text(tr("تاريخ البداية")) }, singleLine = true,
                    placeholder = { Text("2026-12-01") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = full,
                )
                Text(tr("نوع الأجر"), fontWeight = FontWeight.SemiBold)
                Segmented(
                    listOf(
                        Triple("monthly", tr("شهري"), HP.Primary to HP.Primary50),
                        Triple("daily", tr("يومي"), HP.Primary to HP.Primary50),
                        Triple("share", tr("بالحصة فقط"), HP.Primary to HP.Primary50),
                    ),
                    selected = payType, onSelect = { payType = it },
                )
                if (payType != "share") {
                    AmountField(salary, { salary = it.replace("-", "") }, tr(if (payType == "daily") "أجر اليوم" else "الأجر الشهري"), "")
                    Text(tr("يوم العطلة الأسبوعية"), fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = offDay == null, onClick = { offDay = null }, label = { Text(tr("بدون عطلة")) })
                        (0..6).forEach { i -> FilterChip(selected = offDay == i, onClick = { offDay = i }, label = { Text(weekdayName(i)) }) }
                    }
                } else Text(tr("بالحصة فقط (بدون أجر)"), color = HP.Muted, fontSize = 12.sp)
                if (!isNew) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("يعمل حالياً"), modifier = Modifier.weight(1f))
                    Switch(active, { active = it })
                }
                OutlinedTextField(notes, { notes = it }, label = { Text(tr("ملاحظات")) }, maxLines = 3, textStyle = freeText, modifier = full)
                err?.let { Text(it, color = HP.Danger) }
                if (!isNew) TextButton(onClick = { askDelete = true }) {
                    Icon(Icons.Filled.Delete, null, tint = HP.Danger); Spacer(Modifier.width(4.dp)); Text(tr("حذف"), color = HP.Danger)
                }
            }
        },
        confirmButton = {
            ActionButton(tr("حفظ"), HP.Primary, busy = busy) {
                if (name.isBlank()) { err = tr("الاسم") + " : " + tr("مطلوب"); return@ActionButton }
                val sd = if (start.isBlank()) today() else runCatching { LocalDate.parse(start.trim()) }.getOrNull()
                if (sd == null) { err = tr("تاريخ البداية") + ": 2026-12-01"; return@ActionButton }
                val row = JSONObject()
                    .put("name", name.trim())
                    .put("phone", phone.trim().ifBlank { null } ?: JSONObject.NULL)
                    .put("job", job.trim().ifBlank { null } ?: JSONObject.NULL)
                    .put("pay_type", payType)
                    .put("salary", if (payType == "share") 0.0 else parseAmount(salary))
                    .put("start_date", sd.toString())
                    .put("off_day", offDay ?: JSONObject.NULL)
                    .put("notes", notes.trim().ifBlank { null } ?: JSONObject.NULL)
                if (!isNew) row.put("active", active)
                busy = true; err = null
                scope.launch {
                    try { repo.saveWorker(w?.id, row); toast(ctx, tr("تم الحفظ")); onDone() } catch (e: Exception) { err = errorText(e) }
                    busy = false
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    if (askDelete && w != null) AlertDialog(
        onDismissRequest = { askDelete = false },
        text = { Text(tr("حذف العامل {n} مع كل حضوره ودفعاته؟ للاحتفاظ بالسجل، اجعله «متوقفاً» بدل الحذف.").replace("{n}", w.name)) },
        confirmButton = {
            TextButton(onClick = {
                askDelete = false
                scope.launch {
                    try { repo.deleteWorker(w.id); onDone() } catch (e: Exception) { toast(ctx, errorText(e)) }
                }
            }) { Text(tr("حذف"), color = HP.Danger) }
        },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(tr("إلغاء")) } },
    )
}

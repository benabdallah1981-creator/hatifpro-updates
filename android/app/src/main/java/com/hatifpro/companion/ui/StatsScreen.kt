package com.hatifpro.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Balance
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.PendingRepair
import com.hatifpro.companion.data.ProdStat
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.hatifpro.companion.data.StatsView
import com.hatifpro.companion.data.cachedStats
import com.hatifpro.companion.data.pctChange
import com.hatifpro.companion.data.stats
import com.hatifpro.companion.data.statsRange
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val STATS_PERIODS get() = listOf(
    "today" to tr("اليوم"), "yesterday" to tr("أمس"), "week" to tr("7 أيام"),
    "month" to tr("هذا الشهر"), "last_month" to tr("الشهر الماضي"),
)

private fun dm(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US))

/** Desktop statistics page: the admin sees everything, a seller sees sales and quantities only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit, onClose: () -> Unit) {
    val cur = shop.currency
    BackHandler { onClose() }
    var period by rememberSaveable { mutableStateOf("today") }
    var customFrom by rememberSaveable { mutableStateOf<Long?>(null) }
    var customTo by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickRange by remember { mutableStateOf(false) }
    var openProduct by remember { mutableStateOf<Pair<Product?, ProdStat?>?>(null) }
    var stmtFor by remember { mutableStateOf<Balance?>(null) }

    stmtFor?.let { who ->
        StatementScreen(repo, shop, who, onAuthLost) { stmtFor = null }
        return
    }

    val today = LocalDate.now()
    val (fromD, toD) = statsRange(period, today, customFrom?.let { LocalDate.ofEpochDay(it) }, customTo?.let { LocalDate.ofEpochDay(it) })
    val l = rememberLoad(fromD, toD, onAuthLost = onAuthLost, initial = { repo.cachedStats(fromD, toD) }) { repo.stats(fromD, toD) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع")) }
            Text(tr("الإحصائيات"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            STATS_PERIODS.forEach { (k, t) -> FilterChip(selected = period == k, onClick = { period = k }, label = { Text(t) }) }
            FilterChip(
                selected = period == "custom", onClick = { pickRange = true },
                label = { Text("📅 " + if (period == "custom") ltr(dm(fromD).take(5) + " – " + dm(toD).take(5)) else tr("فترة محددة")) },
            )
        }
        LoadView(l) { v ->
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                StatsBody(v, cur,
                    onProduct = { id, ps -> openProduct = Pair(id?.let { v.products[it] }, ps) },
                    onCustomer = { c -> stmtFor = Balance(c.id, c.name, c.phone, 0.0) },
                )
            }
        }
    }

    if (pickRange) RangeDialog(customFrom, customTo, onDismiss = { pickRange = false }) { a, b ->
        customFrom = a; customTo = b; period = "custom"; pickRange = false
    }
    openProduct?.let { (p, ps) ->
        val admin = (l.state as? Load.Ok)?.value?.admin == true
        AlertDialog(
            onDismissRequest = { openProduct = null },
            title = { Text(bidi(p?.name ?: ps?.name ?: "")) },
            text = {
                Column {
                    if (ps != null) {
                        KV(tr("المباع في الفترة"), qty(ps.qty))
                        KV(tr("الإيرادات"), money(ps.rev, cur))
                        if (admin) KV(tr("الربح"), money(ps.prof, cur))
                    }
                    if (p != null) {
                        KV(tr("الكمية"), if (p.isService) tr("خدمة (بدون مخزون)") else qty(p.qty))
                        KV(tr("سعر البيع"), money(p.price, cur))
                        if (admin) KV(tr("سعر الشراء"), money(p.cost, cur))
                        KV(tr("الصنف"), p.category)
                        KV(tr("المرجع"), p.sku, ltr = true)
                        KV(tr("مكان التخزين"), p.location)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { openProduct = null }) { Text(tr("إغلاق")) } },
        )
    }
}

@Composable
private fun StatsBody(v: StatsView, cur: String, onProduct: (String?, ProdStat?) -> Unit, onCustomer: (Customer) -> Unit) {
    val r = v.report
    val admin = v.admin
    var netOpen by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            (if (v.from == v.to) ltr(dm(v.from)) else ltr(dm(v.from) + " → " + dm(v.to))) + " · " + tr("مقارنة بالفترة السابقة"),
            color = HP.Muted, fontSize = 12.sp,
        )

        if (admin) {
            val net = r.netProfit
            val fg = if (net >= 0) HP.Success else HP.Danger
            Row(
                Modifier.fillMaxWidth().background(if (net >= 0) HP.Success50 else HP.Danger50, RoundedCornerShape(12.dp))
                    .clickable { netOpen = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.TrendingUp, null, tint = fg, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("الربح الصافي"), fontWeight = FontWeight.Bold)
                    Text(tr("اضغط لرؤية التفاصيل"), color = HP.Muted, fontSize = 11.sp)
                }
                Text(signedMoney(net, cur, if (net < 0) "−" else ""), color = fg, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            if (r.zeroCost > 0) Row(
                Modifier.fillMaxWidth().background(HP.Warning50, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Warning, null, tint = HP.Warning, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("{0} منتج بيع بدون سعر شراء: الربح المحسوب أكبر من الحقيقي", r.zeroCost), color = HP.Warning, fontSize = 13.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Kpi(tr("المبيعات"), money(r.revenue, cur), pctChange(r.revenue, r.prevRevenue), Modifier.weight(1f))
            Kpi(tr("عدد الفواتير"), r.count.toString(), pctChange(r.count.toDouble(), r.prevCount.toDouble()), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Kpi(tr("متوسط الفاتورة"), money(r.avgTicket, cur), pctChange(r.avgTicket, r.prevAvgTicket), Modifier.weight(1f))
            if (admin) Kpi(
                tr("ربح المبيعات"), money(r.profit, cur), pctChange(r.profit, r.prevProfit), Modifier.weight(1f),
                sub = r.margin?.let { tr("هامش {0}%", it) },
            ) else Kpi(tr("القطع المباعة"), qty(r.itemsQty), null, Modifier.weight(1f))
        }

        // ---- Sales over time ----
        Card {
            Column {
                Text(
                    when (r.bucketKind) { "hour" -> tr("المبيعات حسب الساعة"); "month" -> tr("المبيعات حسب الشهر"); else -> tr("المبيعات حسب اليوم") },
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                var sel by remember(r) { mutableStateOf<Int?>(null) }
                Bars(
                    r.buckets.map { it.sales }, if (admin) r.buckets.map { it.profit } else null,
                    r.buckets.map { it.short }, sel,
                ) { sel = it }
                val b = sel?.let { r.buckets.getOrNull(it) } ?: r.best
                if (b != null) Text(
                    (if (sel == null) tr("الأفضل") + ": " else "") + ltr(b.label) + " — " + money(b.sales, cur) +
                        " · " + tr("{0} فاتورة", b.count) + (if (admin) " · " + tr("ربح") + " " + money(b.profit, cur) else ""),
                    color = HP.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                )
                if (admin) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Legend(HP.Primary, tr("المبيعات")); Spacer(Modifier.width(14.dp)); Legend(HP.Success, tr("الربح"))
                }
            }
        }
        if (r.bucketKind != "hour") Card {
            Column {
                Text(tr("حسب أيام الأسبوع"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val loc = Locale(UiPrefs.lang)
                // Saturday first, as in the shop's week.
                val order = listOf(6, 0, 1, 2, 3, 4, 5)
                var sel by remember(r) { mutableStateOf<Int?>(null) }
                Bars(order.map { r.byWeekday[it] }, null, order.map { wd(it, loc) }, sel) { sel = it }
                sel?.let { Text(wd(order[it], loc) + " — " + money(r.byWeekday[order[it]], cur), color = HP.Muted, fontSize = 12.sp) }
            }
        }
        Card {
            Column {
                Text(tr("حسب ساعات اليوم"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val hours = (r.hourFrom..r.hourTo).toList()
                var sel by remember(r) { mutableStateOf<Int?>(null) }
                Bars(hours.map { r.byHour[it] }, null, hours.map { "$it" }, sel) { sel = it }
                sel?.let { Text(ltr(String.format(Locale.US, "%02d:00", hours[it])) + " — " + money(r.byHour[hours[it]], cur), color = HP.Muted, fontSize = 12.sp) }
            }
        }

        // ---- Products ----
        Section(tr("الأكثر مبيعاً (بالكمية)")) {
            if (r.topQty.isEmpty()) Empty()
            r.topQty.forEachIndexed { i, p ->
                Line("${i + 1}. " + bidi(p.name), bidi(p.cat) + " · " + money(p.rev, cur), qty(p.qty), HP.Primary) { onProduct(p.id, p) }
            }
        }
        if (admin) Section(tr("الأكثر ربحاً")) {
            if (r.topProfit.isEmpty()) Empty()
            r.topProfit.forEachIndexed { i, p ->
                Line("${i + 1}. " + bidi(p.name), tr("{0} قطعة", qty(p.qty)) + " · " + money(p.rev, cur), money(p.prof, cur), if (p.prof < 0) HP.Danger else HP.Success) { onProduct(p.id, p) }
            }
        }
        Section(if (admin) tr("الأصناف حسب الربح") else tr("الأصناف حسب المبيعات")) {
            val cats = if (admin) r.categories else r.categories.sortedByDescending { it.rev }
            if (cats.isEmpty()) Empty()
            val total = cats.sumOf { if (admin) maxOf(0.0, it.prof) else it.rev }.coerceAtLeast(1.0)
            cats.forEach { c ->
                val v = if (admin) c.prof else c.rev
                ShareBar(bidi(c.cat), money(v, cur) + if (admin) " · " + tr("إيرادات") + " " + money(c.rev, cur) else "", maxOf(0.0, v) / total, if (admin) HP.Success else HP.Primary)
            }
        }
        Section(tr("قد ينفد خلال 14 يوماً"), tr("حسب مبيعات آخر 30 يوماً")) {
            if (r.forecast.isEmpty()) Empty()
            r.forecast.take(15).forEach { f ->
                Line(bidi(f.p.name), tr("المخزون {0} · يباع {1} يومياً", qty(f.p.qty), qty(Math.round(f.rate * 10) / 10.0)),
                    tr("~{0} يوم", Math.ceil(f.days).toInt()), if (f.days <= 3) HP.Danger else HP.Warning) { onProduct(f.p.id, null) }
            }
        }
        Section(tr("مخزون راكد"), tr("لم يُبع منذ 60 يوماً") + if (admin) " · " + tr("القيمة") + " " + money(r.stagnantValue, cur) else "") {
            if (r.stagnant.isEmpty()) Empty()
            r.stagnant.take(15).forEach { s ->
                Line(bidi(s.p.name), ltr(s.p.sku), if (admin) money(s.value, cur) else qty(s.p.qty), HP.Muted, sub2 = if (admin) tr("الكمية {0}", qty(s.p.qty)) else null) { onProduct(s.p.id, null) }
            }
        }
        if (r.services.isNotEmpty()) Section(tr("الخدمات"), tr("{0} خدمة", qty(r.services.sumOf { it.qty })) + " · " + money(r.servicesRev, cur)) {
            r.services.take(10).forEach { p ->
                Line(bidi(p.name), tr("{0} مرة", qty(p.qty)), money(p.rev, cur), HP.Primary) { onProduct(p.id, p) }
            }
        }

        // ---- Customers ----
        Section(tr("أفضل الزبائن")) {
            val top = r.topCustomers.mapNotNull { t -> v.customers[t.id]?.let { it to t } }
            if (top.isEmpty() && r.walkIn == 0.0) Empty()
            top.forEachIndexed { i, (c, t) ->
                Line("${i + 1}. " + bidi(c.name), tr("{0} فاتورة", t.n), money(t.rev, cur), HP.Primary) { onCustomer(c) }
            }
            if (r.walkIn > 0) Line(tr("زبون عابر"), tr("بدون اسم"), money(r.walkIn, cur), HP.Muted, onClick = null)
        }
        if (admin) Section(tr("ديون الزبائن")) {
            KV(tr("في بداية الفترة"), money(r.debtStart, cur))
            KV(tr("في نهاية الفترة"), money(r.debtEnd, cur))
            val ch = r.debtEnd - r.debtStart
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr("التغير"), color = HP.Muted, fontSize = 13.sp)
                Text(
                    signedMoney(ch, cur) + (pctChange(r.debtEnd, r.debtStart)?.let { "  " + ltr((if (it > 0) "▲" else if (it < 0) "▼" else "") + Math.abs(it) + "%") } ?: ""),
                    fontWeight = FontWeight.Bold, color = if (ch > 0) HP.Danger else HP.Success,
                )
            }
            Text(if (ch > 0) tr("الديون زادت: الزبائن أخذوا أكثر مما دفعوا") else tr("الديون نقصت أو بقيت كما هي"), color = HP.Muted, fontSize = 11.sp)
        }

        // ---- Repairs ----
        if (admin) {
            Section(tr("الصيانة المسلَّمة والمدفوعة"), tr("حصة المحل") + " " + money(r.repairProfit, cur)) {
                if (r.repairsDone.isEmpty()) Empty()
                r.repairsDone.take(15).forEach { (rep, shopShare) ->
                    Line(repLabel(rep.t.number, rep.t.device), bidi(rep.technician), money(shopShare, cur), HP.Success, onClick = null)
                }
            }
            Section(tr("أرباح منتظرة")) {
                PendingGroup(tr("قيد الإصلاح"), r.pendingOpen.filter { it.r.t.status != "ready" }, cur, due = false)
                PendingGroup(tr("جاهزة للتسليم"), r.pendingOpen.filter { it.r.t.status == "ready" }, cur, due = false)
                PendingGroup(tr("مسلَّمة غير مدفوعة"), r.pendingUnpaid, cur, due = true)
            }
            if (r.techs.isNotEmpty()) Section(tr("حصص الفنيين"), money(r.techs.sumOf { it.share }, cur)) {
                r.techs.forEach { t -> Line(bidi(t.name.ifBlank { tr("بدون فني") }), tr("{0} جهاز", t.n), money(t.share, cur), HP.Primary, onClick = null) }
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (netOpen) AlertDialog(
        onDismissRequest = { netOpen = false },
        title = { Text(tr("الربح الصافي")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NetLine(tr("ربح المبيعات"), r.profit, cur)
                NetLine(tr("ربح الصيانة"), r.repairProfit, cur, tr("{0} مسلَّم ومدفوع", r.repairsDone.size))
                if (r.usedCount > 0 || r.usedProfit != 0.0) NetLine(tr("ربح الهواتف المستعملة"), r.usedProfit, cur, tr("{0} مُباع", r.usedCount))
                NetLine(tr("المصاريف"), -r.expenses, cur)
                NetLine("= " + tr("الربح الصافي"), r.netProfit, cur)
                Text(
                    tr("ربح الصيانة = حصة المحل بعد حصة الفني، ويُحسب يوم اكتمال الدفع، مثل إحصائيات الحاسوب. الأجور لا تدخل في الربح."),
                    color = HP.Muted, fontSize = 11.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = { netOpen = false }) { Text(tr("إغلاق")) } },
    )
}

private fun wd(jsDay: Int, loc: Locale): String =
    java.time.DayOfWeek.of(if (jsDay == 0) 7 else jsDay).getDisplayName(TextStyle.SHORT, loc)

private fun repLabel(n: Long?, device: String) = (n?.let { "N° $it — " } ?: "") + bidi(device)

@Composable
private fun PendingGroup(title: String, list: List<PendingRepair>, cur: String, due: Boolean) {
    if (list.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title + " (" + list.size + ")", fontWeight = FontWeight.SemiBold)
            if (due) Text(tr("المتبقي على الزبائن") + " " + money(list.sumOf { it.due }, cur), color = HP.Muted, fontSize = 11.sp)
        }
        Text(money(list.sumOf { it.shop }, cur), fontWeight = FontWeight.Bold, color = HP.Warning)
        Text(if (open) " ▴" else " ▾", color = HP.Muted)
    }
    if (open) list.take(20).forEach { p ->
        Line(
            repLabel(p.r.t.number, p.r.t.device),
            if (due) tr("باقي {0}", money(p.due, cur)) else bidi(p.r.technician),
            money(p.shop, cur), HP.Warning, onClick = null,
        )
    }
}

@Composable
private fun NetLine(title: String, v: Double, cur: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, color = HP.Muted, fontSize = 11.sp)
        }
        Text(signedMoney(v, cur), fontWeight = FontWeight.Bold, color = if (v < 0) HP.Danger else HP.Success)
    }
}

@Composable
private fun Kpi(title: String, value: String, pct: Int?, modifier: Modifier, sub: String? = null) {
    Card(modifier) {
        Column {
            Text(title, color = HP.Muted, fontSize = 13.sp, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pct != null) Text(
                    ltr((if (pct > 0) "▲ " else if (pct < 0) "▼ " else "") + Math.abs(pct) + "%"),
                    color = if (pct > 0) HP.Success else if (pct < 0) HP.Danger else HP.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                ) else Text("—", color = HP.Muted, fontSize = 12.sp)
                if (sub != null) Text("  · $sub", color = HP.Muted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Legend(c: Color, t: String) {
    Box(Modifier.size(10.dp).background(c, RoundedCornerShape(3.dp)))
    Spacer(Modifier.width(4.dp))
    Text(t, fontSize = 11.sp, color = HP.Muted)
}

/** Bars side by side (from the right in Arabic); tap one to read its figures. */
@Composable
private fun Bars(values: List<Double>, second: List<Double>?, labels: List<String>, selected: Int?, onSelect: (Int?) -> Unit) {
    if (values.isEmpty()) return
    val max = maxOf(values.maxOrNull() ?: 0.0, second?.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val step = maxOf(1, Math.ceil(values.size / 10.0).toInt())
    Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Row(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(if (selected == i) null else i) }.padding(horizontal = 1.dp),
                verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center,
            ) {
                val a = if (selected == null || selected == i) 1f else 0.35f
                Box(
                    Modifier.weight(1f).fillMaxHeight((v / max).toFloat().coerceIn(0.02f, 1f))
                        .background(HP.Primary.copy(alpha = a), RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                )
                if (second != null) Box(
                    Modifier.weight(1f).fillMaxHeight((maxOf(0.0, second[i]) / max).toFloat().coerceIn(0.02f, 1f))
                        .background(HP.Success.copy(alpha = a), RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { i, t ->
            Text(
                if (i % step == 0) t else "", Modifier.weight(1f), fontSize = 9.sp, color = HP.Muted,
                textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
            )
        }
    }
}

@Composable
private fun Section(title: String, sub: String? = null, content: @Composable () -> Unit) {
    Card {
        Column {
            Text(title, fontWeight = FontWeight.Bold)
            if (sub != null) Text(sub, color = HP.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            content()
        }
    }
}

@Composable
private fun Empty() = Text(tr("لا توجد بيانات"), color = HP.Muted, fontSize = 13.sp)

@Composable
private fun Line(title: String, sub: String, value: String, color: Color, sub2: String? = null, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2)
            if (sub.isNotBlank()) Text(sub, color = HP.Muted, fontSize = 11.sp, maxLines = 1)
            if (sub2 != null) Text(sub2, color = HP.Muted, fontSize = 11.sp, maxLines = 1)
        }
        Text(value, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun ShareBar(title: String, sub: String, frac: Double, color: Color) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text(ltr(Math.round(frac * 100).toString() + "%"), color = HP.Muted, fontSize = 12.sp)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(HP.Border, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(frac.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(color, RoundedCornerShape(4.dp)))
        }
        Text(sub, color = HP.Muted, fontSize = 11.sp)
    }
}

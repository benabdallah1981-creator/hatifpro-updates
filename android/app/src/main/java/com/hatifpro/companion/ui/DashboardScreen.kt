package com.hatifpro.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Payments
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Dashboard
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit, goTab: (Int) -> Unit) {
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    when (page) {
        "cash" -> { CashScreen(repo, shop, onAuthLost) { page = null }; return }
        "workers" -> { WorkersScreen(repo, shop, onAuthLost) { page = null }; return }
    }
    val l = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedDashboard() }) { repo.dashboard() }
    val roleL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedRole() }) { repo.role() }
    val role = (roleL.state as? Load.Ok)?.value
    LoadView(l) { d ->
        PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
            DashboardBody(d, shop.currency, goTab) {
                // Desktop menu: the cash box for the admin and sellers, the workers for the admin only.
                if (role == "admin" || role == "seller") Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Shortcut(tr("الصندوق"), Icons.Filled.Payments, HP.Success, HP.Success50, Modifier.weight(1f)) { page = "cash" }
                    if (role == "admin") Shortcut(tr("العمال"), Icons.Filled.Groups, HP.Primary, HP.Primary50, Modifier.weight(1f)) { page = "workers" }
                    else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Shortcut(title: String, icon: ImageVector, fg: Color, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.background(bg, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, color = fg, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DashboardBody(d: Dashboard, cur: String, goTab: (Int) -> Unit, top: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        top()
        Text(tr("اليوم"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = HP.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr("المبيعات"), money(d.salesTotal, cur), tr("{0} فاتورة", d.salesCount), HP.Primary, Modifier.weight(1f), Icons.Filled.PointOfSale)
            Stat(tr("ربح المبيعات"), money(d.salesProfit, cur), tr("الصندوق اليوم {0}", money(d.cashToday, cur)), HP.Success, Modifier.weight(1f), Icons.Filled.TrendingUp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr("ربح الصيانة"), money(d.repairsProfit, cur), tr("{0} جهاز مُسلَّم اليوم", d.deliveredCount), HP.Primary, Modifier.weight(1f), Icons.Filled.Build)
            // Same "net profit" as the desktop statistics: sales + repairs + used phones − expenses.
            val net = d.salesProfit + d.repairsProfit + d.usedProfit - d.expenses
            Stat(tr("المصاريف"), money(d.expenses, cur), tr("الربح الصافي {0}", money(net, cur)), HP.Danger, Modifier.weight(1f), Icons.Filled.ReceiptLong)
        }

        Card {
            Column {
                Text(tr("مبيعات آخر 7 أيام"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                WeekChart(d, cur)
            }
        }

        Text(tr("يحتاج انتباهك"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = HP.Muted)
        Alert(tr("أجهزة جاهزة للتسليم"), d.readyRepairs.toString(), HP.Success, HP.Success50, Icons.Filled.CheckCircle) { goTab(2) }
        Alert(tr("صيانات مفتوحة"), d.openRepairs.toString(), HP.Primary, HP.Primary50, Icons.Filled.Build) { goTab(2) }
        Alert(tr("منتجات تحت الحد الأدنى"), d.lowStock.toString(), HP.Warning, HP.Warning50, Icons.Filled.Inventory2) { goTab(3) }
        Alert(tr("ديون الزبائن"), money(d.customersDebt, cur), HP.Danger, HP.Danger50, Icons.Filled.AccountBalanceWallet) { goTab(4) }
    }
}

@Composable
private fun Stat(title: String, value: String, sub: String, accent: Color, modifier: Modifier, icon: ImageVector) {
    Card(modifier) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).background(accent.copy(alpha = 0.14f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(title, color = HP.Muted, fontSize = 13.sp, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Text(value, color = accent, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1)
            Text(sub, color = HP.Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun Alert(title: String, value: String, fg: Color, bg: Color, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, color = HP.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(value, color = fg, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun WeekChart(d: Dashboard, cur: String) {
    val max = (d.week.maxOfOrNull { it.total } ?: 0.0).coerceAtLeast(1.0)
    val locale = Locale(UiPrefs.lang)
    val rtl = UiPrefs.rtl
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        val n = d.week.size
        val slot = size.width / n
        val barW = slot * 0.55f
        d.week.forEachIndexed { i, day ->
            // Same order as the day labels below: from the right in Arabic, from the left otherwise.
            val x = (if (rtl) size.width - (i + 1) * slot else i * slot) + (slot - barW) / 2
            val h = (day.total / max * size.height).toFloat().coerceAtLeast(3f)
            drawRoundRect(
                color = if (i == n - 1) HP.Primary else HP.Primary.copy(alpha = 0.35f),
                topLeft = Offset(x, size.height - h), size = Size(barW, h),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        d.week.forEach { day ->
            Text(
                day.day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
                Modifier.weight(1f), fontSize = 10.sp, color = HP.Muted, textAlign = TextAlign.Center, maxLines = 1,
            )
        }
    }
    Text(tr("أعلى يوم: {0}", money(d.week.maxOf { it.total }, cur)), fontSize = 12.sp, color = HP.Muted)
}

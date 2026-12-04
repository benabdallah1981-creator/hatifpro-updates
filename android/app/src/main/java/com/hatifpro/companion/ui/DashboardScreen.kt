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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
    val l = rememberLoad(onAuthLost = onAuthLost) { repo.dashboard() }
    LoadView(l) { d ->
        PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
            DashboardBody(d, shop.currency, goTab)
        }
    }
}

@Composable
private fun DashboardBody(d: Dashboard, cur: String, goTab: (Int) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(tr("اليوم"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = HP.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr("المبيعات"), money(d.salesTotal, cur), tr("{0} فاتورة", d.salesCount), HP.Primary, Modifier.weight(1f))
            Stat(tr("ربح المبيعات"), money(d.salesProfit, cur), tr("الصندوق اليوم {0}", money(d.cashToday, cur)), HP.Success, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr("ربح الصيانة"), money(d.repairsProfit, cur), tr("{0} جهاز مُسلَّم اليوم", d.deliveredCount), HP.Primary, Modifier.weight(1f))
            // Same "net profit" as the desktop statistics: sales + repairs + used phones − expenses.
            val net = d.salesProfit + d.repairsProfit + d.usedProfit - d.expenses
            Stat(tr("المصاريف"), money(d.expenses, cur), tr("الربح الصافي {0}", money(net, cur)), HP.Danger, Modifier.weight(1f))
        }

        Card {
            Column {
                Text(tr("مبيعات آخر 7 أيام"), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                WeekChart(d, cur)
            }
        }

        Text(tr("يحتاج انتباهك"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = HP.Muted)
        Alert(tr("أجهزة جاهزة للتسليم"), d.readyRepairs.toString(), HP.Success, HP.Success50) { goTab(2) }
        Alert(tr("صيانات مفتوحة"), d.openRepairs.toString(), HP.Primary, HP.Primary50) { goTab(2) }
        Alert(tr("منتجات تحت الحد الأدنى"), d.lowStock.toString(), HP.Warning, HP.Warning50) { goTab(3) }
        Alert(tr("ديون الزبائن"), money(d.customersDebt, cur), HP.Danger, HP.Danger50) { goTab(4) }
    }
}

@Composable
private fun Stat(title: String, value: String, sub: String, accent: Color, modifier: Modifier) {
    Card(modifier) {
        Column {
            Text(title, color = HP.Muted, fontSize = 13.sp)
            Text(value, color = accent, fontWeight = FontWeight.Bold, fontSize = 19.sp, maxLines = 1)
            Text(sub, color = HP.Muted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun Alert(title: String, value: String, fg: Color, bg: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, color = HP.Text, fontWeight = FontWeight.SemiBold)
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

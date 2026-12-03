package com.hatifpro.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtsScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf("customer") }
    val l = rememberLoad(kind, onAuthLost = onAuthLost) { repo.balances(kind) }
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = kind == "customer", onClick = { kind = "customer" }, label = { Text("ديون الزبائن (لنا)") })
            FilterChip(selected = kind == "supplier", onClick = { kind = "supplier" }, label = { Text("ديون الموردين (علينا)") })
        }
        LoadView(l) { list ->
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Card {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("المجموع (${list.size})", fontWeight = FontWeight.Bold)
                                Text(
                                    money(list.sumOf { it.balance }, shop.currency),
                                    fontWeight = FontWeight.Bold, color = HP.Danger,
                                )
                            }
                        }
                    }
                    if (list.isEmpty()) item { EmptyState("لا توجد ديون 👌") }
                    items(list, key = { it.id }) { b ->
                        DebtRow(b, shop.currency, onCall = { dial(ctx, b.phone) }, onWa = if (kind == "customer") {
                            { openWhatsApp(ctx, b.phone, debtMessage(b, shop)) }
                        } else null)
                    }
                }
            }
        }
    }
}

@Composable
private fun DebtRow(b: Balance, cur: String, onCall: () -> Unit, onWa: (() -> Unit)?) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.name, fontWeight = FontWeight.SemiBold)
                if (b.phone.isNotBlank()) Text("⁦${b.phone}⁩", color = HP.Muted, fontSize = 12.sp)
                Text(money(b.balance, cur), color = HP.Danger, fontWeight = FontWeight.Bold)
            }
            if (b.phone.isNotBlank()) {
                IconButton(onClick = onCall) { Icon(Icons.Filled.Call, "اتصال", tint = HP.Primary) }
                if (onWa != null) IconButton(onClick = onWa) {
                    Icon(Icons.AutoMirrored.Filled.Chat, "واتساب", tint = HP.Success)
                }
            }
        }
    }
}

/** Desktop default template "waTpl_debt". */
private fun debtMessage(b: Balance, shop: Shop) =
    "السلام عليكم ${b.name}،\nنذكّركم بأن رصيدكم لدى ${shop.name} هو: ${money(b.balance, shop.currency)}\nشكراً لكم.\n${shop.phone}"

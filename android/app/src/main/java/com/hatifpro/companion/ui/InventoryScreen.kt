package com.hatifpro.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.activity.compose.rememberLauncherForActivityResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(repo: Repo, shop: Shop, onAuthLost: () -> Unit) {
    val ctx = LocalContext.current
    var q by rememberSaveable { mutableStateOf("") }
    var lowOnly by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Product?>(null) }
    val l = rememberLoad(onAuthLost = onAuthLost) { repo.products() }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { res ->
        val code = res.contents ?: return@rememberLauncherForActivityResult
        q = code
        val list = (l.state as? Load.Ok)?.value.orEmpty()
        val hit = list.firstOrNull { it.barcode == code || it.sku == code }
        if (hit != null) selected = hit else toast(ctx, tr("لا يوجد منتج بهذا الباركود"))
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            q, { q = it }, singleLine = true, textStyle = freeText,
            placeholder = { Text(tr("بحث بالاسم، الموديل أو الباركود")) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                Row {
                    if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Clear, tr("مسح")) }
                    IconButton(onClick = {
                        scanner.launch(
                            ScanOptions().setPrompt(tr("وجّه الكاميرا نحو الباركود")).setBeepEnabled(true).setOrientationLocked(true)
                        )
                    }) { Icon(Icons.Filled.QrCodeScanner, tr("مسح الباركود"), tint = HP.Primary) }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        )
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Segmented(
                listOf(
                    Triple("all", tr("كل المنتجات"), HP.Primary to HP.Primary50),
                    Triple("low", tr("تحت الحد الأدنى"), HP.Warning to HP.Warning50),
                ),
                selected = if (lowOnly) "low" else "all",
                onSelect = { lowOnly = it == "low" },
            )
        }
        LoadView(l) { all ->
            val needle = q.trim().lowercase()
            val shown = all.filter { p ->
                (!lowOnly || p.low) && (needle.isEmpty() ||
                    listOf(p.name, p.brand, p.model, p.category, p.barcode, p.sku).any { it.lowercase().contains(needle) })
            }
            val value = all.filter { !it.isService }.sumOf { it.qty.coerceAtLeast(0.0) * it.cost }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = l.reload, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            tr("{0} منتج  •  قيمة المخزون (بسعر الشراء): {1}", shown.size, money(value, shop.currency)),
                            color = HP.Muted, fontSize = 12.sp,
                        )
                    }
                    if (shown.isEmpty()) item { EmptyState(tr("لا توجد نتائج"), Icons.Filled.SearchOff) }
                    items(shown, key = { it.id }) { p -> ProductRow(p, shop.currency) { selected = p } }
                }
            }
        }
    }

    selected?.let { p ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(bidi(p.name)) },
            text = {
                Column {
                    KV(tr("الكمية"), if (p.isService) tr("خدمة (بدون مخزون)") else qty(p.qty))
                    if (!p.isService) KV(tr("الحد الأدنى"), qty(p.minQty))
                    KV(tr("سعر البيع"), money(p.price, shop.currency))
                    if (p.price2 > 0) KV(tr("سعر الجملة"), money(p.price2, shop.currency))
                    KV(tr("سعر الشراء"), money(p.cost, shop.currency))
                    KV(tr("الربح للقطعة"), money(p.price - p.cost, shop.currency))
                    KV(tr("الصنف"), p.category)
                    KV(tr("العلامة"), p.brand)
                    KV(tr("الموديل"), p.model)
                    KV(tr("الباركود"), p.barcode, ltr = true)
                    KV(tr("المرجع"), p.sku, ltr = true)
                    KV(tr("مكان التخزين"), p.location)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(tr("إغلاق")) } },
        )
    }
}

@Composable
private fun ProductRow(p: Product, cur: String, onClick: () -> Unit) {
    Card(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductBadge(p)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(bidi(p.name), fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(
                    listOf(p.brand, p.model).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { p.category },
                    color = HP.Muted, fontSize = 12.sp, maxLines = 1,
                )
                Text(money(p.price, cur), fontSize = 13.sp, color = HP.Primary, fontWeight = FontWeight.SemiBold)
            }
            when {
                p.isService -> Pill(tr("خدمة"), HP.Primary50, HP.Primary)
                p.qty <= 0 -> Pill(tr("نفد"), HP.Danger50, HP.Danger)
                p.low -> Pill(tr("{0} متبقٍ", qty(p.qty)), HP.Warning50, HP.Warning)
                else -> Pill(qty(p.qty), HP.Success50, HP.Success)
            }
        }
    }
}

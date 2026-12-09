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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.heightIn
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
import com.hatifpro.companion.data.BoxContent
import com.hatifpro.companion.data.BoxRow
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.boxContents
import com.hatifpro.companion.data.boxes
import com.hatifpro.companion.data.boxesWithStock
import com.hatifpro.companion.data.cachedBoxes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.OutlinedButton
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
    // Product form: (product to edit or null for a new one, barcode to prefill), with a key to reopen it fresh.
    var form by remember { mutableStateOf<Pair<Product?, String>?>(null) }
    var formKey by remember { mutableStateOf(0) }
    var unknownCode by remember { mutableStateOf<String?>(null) }
    val l = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedProducts() }) { repo.products() }
    // Boxes of the desktop 1.16.5; none with an older desktop (the location is shown then).
    val boxL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedBoxes() }) { repo.boxes() }
    val boxes = (boxL.state as? Load.Ok)?.value.orEmpty()
    var showBoxes by rememberSaveable { mutableStateOf(false) }
    val roleL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedRole() }) { repo.role() }
    val role = (roleL.state as? Load.Ok)?.value
    val isAdmin = role == "admin"
    // Desktop: everyone except the technician can add and edit products.
    val canEdit = role != null && role != "technician"
    fun openForm(p: Product?, code: String = "") { formKey++; form = p to code }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { res ->
        val code = res.contents ?: return@rememberLauncherForActivityResult
        q = code
        val list = (l.state as? Load.Ok)?.value.orEmpty()
        val hit = list.firstOrNull { it.barcode == code || it.sku == code }
        if (hit != null) selected = hit
        else if (canEdit) unknownCode = code
        else toast(ctx, tr("لا يوجد منتج بهذا الباركود"))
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
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f)) { Segmented(
                listOf(
                    Triple("all", tr("كل المنتجات"), HP.Primary to HP.Primary50),
                    Triple("low", tr("تحت الحد الأدنى"), HP.Warning to HP.Warning50),
                ),
                selected = if (lowOnly) "low" else "all",
                onSelect = { lowOnly = it == "low" },
            ) }
            if (boxes.isNotEmpty()) OutlinedButton(
                onClick = { showBoxes = true }, modifier = Modifier.heightIn(min = 46.dp),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) { Icon(Icons.Filled.Inventory2, null); Spacer(Modifier.width(4.dp)); Text(tr("العلب")) }
            if (canEdit) FilledTonalButton(onClick = { openForm(null) }, modifier = Modifier.heightIn(min = 46.dp)) {
                Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text(tr("منتج"))
            }
        }
        LoadView(l) { all ->
            val needle = q.trim().lowercase()
            val shown = all.filter { p ->
                (!lowOnly || p.low) && (needle.isEmpty() ||
                    listOf(p.name, p.brand, p.model, p.category, p.barcode, p.sku).any { it.lowercase().contains(needle) } ||
                    boxes[p.id].orEmpty().any { it.qty > 0 && it.box.lowercase() == needle })
            }
            val value = all.filter { !it.isService }.sumOf { it.qty.coerceAtLeast(0.0) * it.cost }
            PullToRefreshBox(isRefreshing = l.refreshing, onRefresh = { l.reload(); boxL.reload() }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            if (isAdmin) tr("{0} منتج  •  قيمة المخزون (بسعر الشراء): {1}", shown.size, money(value, shop.currency))
                            else tr("{0} منتج", shown.size),
                            color = HP.Muted, fontSize = 12.sp,
                        )
                    }
                    if (shown.isEmpty()) item { EmptyState(tr("لا توجد نتائج"), Icons.Filled.SearchOff) }
                    items(shown, key = { it.id }) { p -> ProductRow(p, boxes[p.id], shop.currency) { selected = p } }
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
                    if (isAdmin) {
                        KV(tr("سعر الشراء"), money(p.cost, shop.currency))
                        KV(tr("الربح للقطعة"), money(p.price - p.cost, shop.currency))
                    }
                    KV(tr("الصنف"), p.category)
                    KV(tr("العلامة"), p.brand)
                    KV(tr("الموديل"), p.model)
                    KV(tr("الباركود"), p.barcode, ltr = true)
                    KV(tr("المرجع"), p.sku, ltr = true)
                    val inBoxes = boxesWithStock(boxes[p.id])
                    if (inBoxes.isNotEmpty()) {
                        Text(tr("العلب"), color = HP.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        inBoxes.forEach { b -> KV(tr("العلبة {0}", ltr(b.box)), qty(b.qty)) }
                    } else KV(tr("مكان التخزين"), p.location)
                    KV(tr("يصلح أيضاً لـ"), p.compat, ltr = true)
                    KV(tr("ملاحظات"), p.notes)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(tr("إغلاق")) } },
            dismissButton = if (canEdit) { {
                TextButton(onClick = { selected = null; openForm(p) }) {
                    Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(4.dp)); Text(tr("تعديل"))
                }
            } } else null,
        )
    }

    if (showBoxes) {
        val list = (l.state as? Load.Ok)?.value.orEmpty()
        BoxesDialog(boxContents(boxes), list.associateBy { it.id }, onProduct = { selected = it }) { showBoxes = false }
    }

    unknownCode?.let { code ->
        AlertDialog(
            onDismissRequest = { unknownCode = null },
            title = { Text(tr("لا يوجد منتج بهذا الباركود")) },
            text = { Text("⁦$code⁩", fontWeight = FontWeight.SemiBold) },
            confirmButton = { ActionButton(tr("إضافة كمنتج جديد"), HP.Primary) { unknownCode = null; openForm(null, code) } },
            dismissButton = { TextButton(onClick = { unknownCode = null }) { Text(tr("إلغاء")) } },
        )
    }

    form?.let { (p, code) ->
        androidx.compose.runtime.key(formKey) {
            ProductFormDialog(
                repo, shop, p, isAdmin, onAuthLost, initialBarcode = code,
                onDismiss = { form = null },
                onOpenExisting = { openForm(it) },
            ) { saved ->
                form = null
                l.reload()
                selected = saved
                q = ""
            }
        }
    }
}

@Composable
private fun ProductRow(p: Product, rows: List<BoxRow>?, cur: String, onClick: () -> Unit) {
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
                PlaceLine(p, rows)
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

/** Where the piece is: its boxes («علبة 12: 3 · علبة 34: 2») or else the location text. */
@Composable
fun PlaceLine(p: Product, rows: List<BoxRow>?) {
    val inBoxes = boxesWithStock(rows)
    val text = if (inBoxes.isNotEmpty()) inBoxes.joinToString(" · ") { tr("علبة {0}: {1}", ltr(it.box), qty(it.qty)) }
    else p.location.takeIf { it.isNotBlank() }?.let { bidi(it) } ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Inventory2, null, tint = HP.Muted, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, color = HP.Muted, fontSize = 12.sp, maxLines = 2)
    }
}

/** The boxes: chips with their number of products, a search by box number, and what each box holds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxesDialog(
    contents: List<BoxContent>, products: Map<String, Product>,
    onProduct: (Product) -> Unit, onDismiss: () -> Unit,
) {
    var find by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val needle = find.trim().lowercase()
    val shown = if (needle.isEmpty()) contents else contents.filter { it.box.lowercase().contains(needle) }
    // An exact number opens that box directly.
    val current = open?.let { o -> contents.firstOrNull { it.box == o } }
        ?: contents.firstOrNull { needle.isNotEmpty() && it.box.lowercase() == needle }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("العلب")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    find, { find = it; open = null }, singleLine = true, textStyle = freeText,
                    placeholder = { Text(tr("رقم العلبة")) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { if (find.isNotEmpty()) IconButton(onClick = { find = ""; open = null }) { Icon(Icons.Filled.Clear, tr("مسح")) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (shown.isEmpty()) Text(tr("العلبة {0} فارغة أو غير موجودة", ltr(find.trim())), color = HP.Muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEach { b ->
                        FilterChip(
                            selected = current?.box == b.box,
                            onClick = { open = if (current?.box == b.box) null else b.box },
                            label = { Text(ltr(b.box) + "  (" + b.items.size + ")") },
                        )
                    }
                }
                current?.let { b ->
                    Text(
                        tr("العلبة {0}", ltr(b.box)) + " — " + tr("{0} منتج · {1} قطعة", b.items.size, qty(b.pieces)),
                        fontWeight = FontWeight.SemiBold,
                    )
                    b.items.mapNotNull { (id, n) -> products[id]?.let { it to n } }
                        .sortedBy { it.first.name.lowercase() }
                        .forEach { (p, n) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onProduct(p) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(bidi(p.name), Modifier.weight(1f), color = HP.Primary, maxLines = 2)
                                Pill(qty(n), HP.Primary50, HP.Primary)
                            }
                        }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("إغلاق")) } },
    )
}

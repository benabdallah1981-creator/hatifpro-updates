package com.hatifpro.companion.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Product
import com.hatifpro.companion.data.boxes
import com.hatifpro.companion.data.boxesWithStock
import com.hatifpro.companion.data.cachedBoxes
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.floor
import kotlin.math.roundToInt

/** Desktop comparison for duplicates: spaces collapsed, case ignored. */
private fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim().lowercase()

private fun String.num(): Double = trim().replace(',', '.').toDoubleOrNull() ?: 0.0

/**
 * Product form with the desktop fields and rules:
 * name required; barcode, code and name must not belong to another product; quantity is
 * set only when the product is created; a service has no stock; the purchase price is
 * shown when creating, and to the admin only when editing.
 */
@Composable
fun ProductFormDialog(
    repo: Repo, shop: Shop, product: Product?, isAdmin: Boolean, onAuthLost: () -> Unit,
    initialBarcode: String = "",
    onDismiss: () -> Unit, onOpenExisting: (Product) -> Unit, onSaved: (Product) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = product == null
    val p = product
    var name by remember { mutableStateOf(p?.name ?: "") }
    var service by remember { mutableStateOf(p?.isService ?: false) }
    var sku by remember { mutableStateOf(p?.sku ?: "") }
    var barcode by remember { mutableStateOf(p?.barcode ?: initialBarcode) }
    var category by remember { mutableStateOf(p?.category ?: "") }
    var brand by remember { mutableStateOf(p?.brand ?: "") }
    var model by remember { mutableStateOf(p?.model ?: "") }
    var compat by remember { mutableStateOf(p?.compat ?: "") }
    var location by remember { mutableStateOf(p?.location ?: "") }
    var cost by remember { mutableStateOf(p?.let { numInput(it.cost) } ?: "") }
    var price by remember { mutableStateOf(p?.let { numInput(it.price) } ?: "") }
    var price2 by remember { mutableStateOf(p?.let { if (it.price2 > 0) numInput(it.price2) else "" } ?: "") }
    var qtyText by remember { mutableStateOf("0") }
    var minQty by remember { mutableStateOf(p?.let { numInput(it.minQty) } ?: "1") }
    var notes by remember { mutableStateOf(p?.notes ?: "") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var dup by remember { mutableStateOf<Pair<String, Product>?>(null) }
    val showCost = isNew || isAdmin

    val all = rememberLoad(onAuthLost = onAuthLost) { repo.allProducts() }
    // Pieces placed in boxes on the desktop: shown read-only (they are moved on the desktop).
    val boxL = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedBoxes() }) { repo.boxes() }
    val inBoxes = p?.let { boxesWithStock((boxL.state as? Load.Ok)?.value?.get(it.id)) }.orEmpty()
    val list = (all.state as? Load.Ok)?.value.orEmpty()
    // Automatic code for a new product, as on the desktop.
    LaunchedEffect(list.size) { if (isNew && sku.isEmpty() && list.isNotEmpty()) sku = repo.nextSku(list) }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { res ->
        res.contents?.let { barcode = it.trim() }
    }

    fun save() {
        err = null
        if (name.isBlank()) { err = tr("أدخل اسم المنتج"); return }
        if (all.state !is Load.Ok) { err = tr("انتظر تحميل قائمة المنتجات…"); return }
        val q = floor(qtyText.num())
        if (service && !isNew && (p?.qty ?: 0.0) > 0) {
            err = tr("لا يمكن تحويل منتج فيه {0} قطعة إلى خدمة. اجعل الكمية 0 أولاً.", qty(p!!.qty)); return
        }
        for ((field, value) in listOf("barcode" to barcode, "sku" to sku, "name" to name)) {
            val v = norm(value)
            if (v.isEmpty()) continue
            val other = list.firstOrNull { o ->
                o.id != p?.id && norm(when (field) { "barcode" -> o.barcode; "sku" -> o.sku; else -> o.name }) == v
            }
            if (other != null) { dup = field to other; return }
        }
        val row = JSONObject()
            .put("name", name.trim()).put("category", category.trim()).put("brand", brand.trim())
            .put("model", model.trim()).put("barcode", barcode.trim()).put("sku", sku.trim())
            .put("location", location.trim()).put("compat", compat.trim()).put("notes", notes.trim())
            .put("sell_price", price.num()).put("sell_price2", price2.num())
            .put("is_service", service)
            .put("min_qty", if (service) 0.0 else floor(minQty.num()))
        if (showCost) row.put("cost_price", cost.num())
        if (isNew) row.put("qty", if (service) 0.0 else q)
        busy = true
        scope.launch {
            try {
                val saved = repo.saveProduct(p, row)
                toast(ctx, if (isNew) tr("تمت إضافة المنتج ✅") else tr("تم حفظ التعديلات ✅"))
                onSaved(saved)
            } catch (e: Exception) {
                if (e.message == "SESSION_EXPIRED") onAuthLost()
                err = errorText(e)
            }
            busy = false
        }
    }

    val ltr = TextStyle(textDirection = TextDirection.Ltr, fontSize = 16.sp)
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val full = Modifier.fillMaxWidth()

    @Composable
    fun Suggest(value: String, values: List<String>, onPick: (String) -> Unit) {
        val n = norm(value)
        val hits = values.filter { it.isNotBlank() && norm(it) != n && (n.isEmpty() || norm(it).contains(n)) }.distinct().sorted().take(8)
        if (hits.isEmpty()) return
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            hits.forEach { h -> AssistChip(onClick = { onPick(h) }, label = { Text(bidi(h), fontSize = 12.sp) }) }
        }
    }

    @Composable
    fun Margin(sell: String) {
        val s = sell.num()
        if (!showCost || s <= 0) return
        val c = cost.num()
        val m = s - c
        val pct = if (c > 0) (m / c * 100).roundToInt() else 0
        Text(
            tr("الهامش: {0} ({1}%)", money(m, shop.currency), pct) + if (m < 0) "  " + tr("⚠️ السعر أقل من سعر الشراء") else "",
            color = if (m < 0) HP.Danger else if (m > 0) HP.Success else HP.Muted, fontSize = 12.sp,
        )
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (isNew) tr("منتج جديد") else tr("تعديل منتج")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("الاسم") + " *") }, singleLine = true, textStyle = freeText, modifier = full)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("خدمة (بدون مخزون)"), Modifier.weight(1f), fontSize = 14.sp)
                    Switch(service, { service = it })
                }
                OutlinedTextField(
                    barcode, { barcode = it }, label = { Text(tr("الباركود")) }, singleLine = true, textStyle = ltr, modifier = full,
                    trailingIcon = {
                        IconButton(onClick = {
                            scanner.launch(ScanOptions().setPrompt(tr("امسح باركود المنتج")).setBeepEnabled(true).setOrientationLocked(true))
                        }) { Icon(Icons.Filled.QrCodeScanner, tr("مسح الباركود"), tint = HP.Primary) }
                    },
                )
                OutlinedTextField(sku, { sku = it }, label = { Text(tr("المرجع")) }, singleLine = true, textStyle = ltr, modifier = full)
                OutlinedTextField(category, { category = it }, label = { Text(tr("الصنف")) }, singleLine = true, textStyle = freeText, modifier = full)
                Suggest(category, list.map { it.category }) { category = it }
                OutlinedTextField(brand, { brand = it }, label = { Text(tr("العلامة")) }, singleLine = true, textStyle = freeText, modifier = full)
                Suggest(brand, list.map { it.brand }) { brand = it }
                OutlinedTextField(model, { model = it }, label = { Text(tr("الموديل")) }, singleLine = true, textStyle = freeText, modifier = full)
                OutlinedTextField(
                    compat, { compat = it }, label = { Text(tr("يصلح أيضاً لـ (موديلات، مفصولة بفاصلة)")) }, singleLine = true,
                    placeholder = { Text("A10s, M10, A10e") }, textStyle = ltr, modifier = full,
                )
                if (inBoxes.isNotEmpty()) Column(full.background(HP.Bg, RoundedCornerShape(8.dp)).padding(10.dp)) {
                    Text(tr("العلب"), color = HP.Muted, fontSize = 12.sp)
                    Text(inBoxes.joinToString(" · ") { tr("علبة {0}: {1}", ltr(it.box), qty(it.qty)) }, fontWeight = FontWeight.SemiBold)
                    Text(tr("تُنقل القطع بين العلب من الحاسوب"), color = HP.Muted, fontSize = 11.sp)
                } else OutlinedTextField(location, { location = it }, label = { Text(tr("مكان التخزين")) }, singleLine = true, textStyle = freeText, modifier = full)
                if (showCost) OutlinedTextField(cost, { cost = it }, label = { Text(tr("سعر الشراء")) }, singleLine = true, textStyle = ltr, keyboardOptions = dec, modifier = full)
                OutlinedTextField(price, { price = it }, label = { Text(tr("سعر البيع")) }, singleLine = true, textStyle = ltr, keyboardOptions = dec, modifier = full)
                Margin(price)
                OutlinedTextField(price2, { price2 = it }, label = { Text(tr("سعر الجملة")) }, singleLine = true, textStyle = ltr, keyboardOptions = dec, modifier = full)
                Margin(price2)
                if (!service) {
                    if (isNew) OutlinedTextField(
                        qtyText, { qtyText = it }, label = { Text(tr("الكمية")) }, singleLine = true, textStyle = ltr,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = full,
                    ) else Text(
                        tr("الكمية الحالية: {0} — تتغيّر بالبيع والشراء والجرد من الحاسوب.", qty(p!!.qty)),
                        color = HP.Muted, fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        minQty, { minQty = it }, label = { Text(tr("الحد الأدنى")) }, singleLine = true, textStyle = ltr,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = full,
                    )
                }
                OutlinedTextField(notes, { notes = it }, label = { Text(tr("ملاحظات")) }, maxLines = 3, textStyle = freeText, modifier = full)
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = { ActionButton(tr("حفظ"), HP.Primary, busy = busy) { save() } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    dup?.let { (field, other) ->
        AlertDialog(
            onDismissRequest = { dup = null },
            title = { Text(tr("منتج موجود مسبقاً")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        when (field) {
                            "barcode" -> tr("هذا الباركود مسجّل لمنتج آخر")
                            "sku" -> tr("هذا الرمز مسجّل لمنتج آخر")
                            else -> tr("يوجد منتج بنفس الاسم، لا يمكن إدخاله مرة أخرى")
                        },
                        color = HP.Danger,
                    )
                    Text(bidi(other.name), fontWeight = FontWeight.Bold)
                    if (other.barcode.isNotBlank()) KV(tr("الباركود"), other.barcode, ltr = true)
                    if (!other.isService) KV(tr("الكمية"), qty(other.qty))
                }
            },
            confirmButton = { ActionButton(tr("فتح المنتج الموجود"), HP.Primary) { dup = null; onOpenExisting(other) } },
            dismissButton = { TextButton(onClick = { dup = null }) { Text(tr("إلغاء")) } },
        )
    }
}

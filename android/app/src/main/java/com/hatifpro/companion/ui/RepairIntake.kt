package com.hatifpro.companion.ui

import com.hatifpro.companion.data.waPhone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import com.hatifpro.companion.data.workerNames
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.Repair
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.floor

private class IntakeData(
    val role: String, val myName: String?, val technicians: List<String>,
    /** Active workers (desktop 1.16.5): the technician is chosen from them. Empty on older desktops. */
    val workers: List<Pair<String, String>>,
)

/**
 * Desktop "استلام جهاز": customer, device and issue required; IMEI, passcode, accessories,
 * condition, technician, estimated cost, warranty days, notes and a cash deposit.
 */
@Composable
fun RepairIntakeDialog(repo: Repo, shop: Shop, onAuthLost: () -> Unit, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var customer by remember { mutableStateOf<Customer?>(null) }
    var device by remember { mutableStateOf("") }
    var imei by remember { mutableStateOf("") }
    var passcode by remember { mutableStateOf("") }
    var issue by remember { mutableStateOf("") }
    var accessories by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf("") }
    var technician by remember { mutableStateOf("") }
    var workerId by remember { mutableStateOf<String?>(null) }
    var split by remember { mutableStateOf("half") }
    var estimate by remember { mutableStateOf("") }
    var deposit by remember { mutableStateOf("") }
    var warranty by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<Pair<Repair, Double>?>(null) }

    val data = rememberLoad(onAuthLost = onAuthLost) {
        coroutineScope {
            val r = async { repo.role() }
            val n = async { runCatching { repo.profileName() }.getOrNull() }
            val t = async { runCatching { repo.technicians() }.getOrDefault(emptyList()) }
            val w = async { repo.workerNames() }
            IntakeData(r.await(), n.await(), t.await(), w.await())
        }
    }
    val d = (data.state as? Load.Ok)?.value
    // Desktop: a technician taking a device in is put as its technician.
    LaunchedEffect(d) {
        if (d == null || d.role != "technician") return@LaunchedEffect
        if (d.workers.isNotEmpty()) {
            if (workerId == null) workerId = d.workers.firstOrNull { it.second.trim().equals(d.myName.orEmpty().trim(), true) }?.first
        } else if (technician.isEmpty()) technician = d.myName.orEmpty()
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { res -> res.contents?.let { imei = it.trim() } }

    fun num(s: String) = s.trim().replace(',', '.').toDoubleOrNull() ?: 0.0

    fun save() {
        err = null
        val c = customer ?: run { err = tr("اختر الزبون"); return }
        if (device.isBlank()) { err = tr("أدخل الجهاز"); return }
        if (issue.isBlank()) { err = tr("أدخل العطل"); return }
        val dep = num(deposit)
        val row = JSONObject()
            .put("device", device.trim()).put("imei", imei.trim()).put("passcode", passcode.trim())
            .put("issue", issue.trim()).put("accessories", accessories.trim()).put("condition", condition.trim())
            .put("notes", notes.trim())
            .put("estimated_cost", num(estimate)).put("warranty_days", floor(num(warranty)).toInt())
        val workers = d?.workers.orEmpty()
        if (workers.isNotEmpty()) {
            // Desktop 1.16.5: the worker is stored with the repair (for the technician's share).
            row.put("worker_id", workerId ?: JSONObject.NULL)
                .put("technician", workers.firstOrNull { it.first == workerId }?.second ?: JSONObject.NULL)
                .put("split", if (split == "third") "third" else "half")
        } else row.put("technician", technician.trim())
        busy = true
        scope.launch {
            try {
                val (r, depErr) = repo.addRepair(row, dep, c)
                if (depErr != null) toast(ctx, tr("تم استلام الجهاز، لكن لم يُسجَّل العربون: {0}", errorText(depErr)))
                done = r to (if (depErr == null) dep else 0.0)
            } catch (e: Exception) {
                if (e.message == "SESSION_EXPIRED") onAuthLost()
                err = errorText(e)
            }
            busy = false
        }
    }

    val ltr = TextStyle(textDirection = TextDirection.Ltr, fontSize = 16.sp)
    val full = Modifier.fillMaxWidth()
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    if (done == null) AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("استلام جهاز")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().background(HP.Primary50, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("الزبون") + " *", color = HP.Muted, fontSize = 12.sp)
                        Text(customer?.name?.let { bidi(it) } ?: "—", fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { picker = true }) { Text(if (customer == null) tr("اختيار") else tr("تغيير")) }
                }
                OutlinedTextField(device, { device = it }, label = { Text(tr("الجهاز (العلامة والموديل)") + " *") }, singleLine = true, textStyle = freeText, modifier = full)
                OutlinedTextField(issue, { issue = it }, label = { Text(tr("العطل المُبلَّغ") + " *") }, minLines = 2, maxLines = 4, textStyle = freeText, modifier = full)
                OutlinedTextField(
                    imei, { imei = it }, label = { Text(tr("IMEI / الرقم التسلسلي")) }, singleLine = true, textStyle = ltr, modifier = full,
                    trailingIcon = {
                        IconButton(onClick = {
                            scanner.launch(ScanOptions().setPrompt(tr("امسح الباركود")).setBeepEnabled(true).setOrientationLocked(true))
                        }) { Icon(Icons.Filled.QrCodeScanner, tr("مسح الباركود"), tint = HP.Primary) }
                    },
                )
                OutlinedTextField(passcode, { passcode = it }, label = { Text(tr("رمز القفل")) }, singleLine = true, textStyle = ltr, modifier = full)
                OutlinedTextField(accessories, { accessories = it }, label = { Text(tr("الملحقات المستلمة")) }, singleLine = true, textStyle = freeText, modifier = full)
                OutlinedTextField(condition, { condition = it }, label = { Text(tr("حالة الجهاز عند الاستلام")) }, singleLine = true, textStyle = freeText, modifier = full)
                val workers = d?.workers.orEmpty()
                if (workers.isNotEmpty()) {
                    Text(tr("الفني"), color = HP.Muted, fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = workerId == null, onClick = { workerId = null }, label = { Text(tr("بدون فني")) })
                        workers.forEach { (id, n) -> FilterChip(selected = workerId == id, onClick = { workerId = id }, label = { Text(bidi(n)) }) }
                    }
                    Text(tr("التقسيم"), color = HP.Muted, fontSize = 12.sp)
                    Segmented(
                        listOf(
                            Triple("half", tr("نصف للمحل / نصف للفني"), HP.Primary to HP.Primary50),
                            Triple("third", tr("ثلث للمحل / ثلثان للفني"), HP.Primary to HP.Primary50),
                        ),
                        selected = split, onSelect = { split = it },
                    )
                } else {
                    OutlinedTextField(technician, { technician = it }, label = { Text(tr("الفني")) }, singleLine = true, textStyle = freeText, modifier = full)
                    val hits = d?.technicians.orEmpty().filter { it != technician.trim() && it.lowercase().contains(technician.trim().lowercase()) }.take(6)
                    if (hits.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        hits.forEach { h -> AssistChip(onClick = { technician = h }, label = { Text(bidi(h), fontSize = 12.sp) }) }
                    }
                }
                OutlinedTextField(estimate, { estimate = it }, label = { Text(tr("التكلفة التقديرية")) }, singleLine = true, textStyle = ltr, keyboardOptions = dec, modifier = full)
                AmountField(deposit, { deposit = it }, tr("عربون"), shop.currency)
                OutlinedTextField(
                    warranty, { warranty = it }, label = { Text(tr("الضمان (أيام)")) }, singleLine = true, textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = full,
                )
                OutlinedTextField(notes, { notes = it }, label = { Text(tr("ملاحظات")) }, maxLines = 3, textStyle = freeText, modifier = full)
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = { ActionButton(tr("حفظ"), HP.Primary, busy = busy) { save() } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    if (picker) CustomerPicker(repo, shop, onAuthLost, onDismiss = { picker = false }) { b ->
        picker = false
        customer = Customer(b.id, b.name, b.phone)
    }

    done?.let { (r, dep) ->
        val c = customer
        AlertDialog(
            onDismissRequest = onSaved,
            title = { Text(tr("تم استلام الجهاز ✅")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("رقم الوصل"), color = HP.Muted, fontSize = 13.sp)
                    Text("#${r.number}", fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, color = HP.Primary)
                    KV(tr("الجهاز"), r.device)
                    KV(tr("الزبون"), c?.name.orEmpty())
                    if (r.estimatedCost > 0) KV(tr("التكلفة التقديرية"), money(r.estimatedCost, shop.currency))
                    if (dep > 0) KV(tr("عربون"), money(dep, shop.currency))
                    Spacer(Modifier.width(4.dp))
                    if (c != null && waPhone(c.phone).isNotEmpty()) OutlinedButton(
                        onClick = { openWhatsApp(ctx, c.phone, intakeMessage(r, c, dep, shop)) }, modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, null, tint = HP.Success); Spacer(Modifier.width(6.dp))
                        Text(tr("إرسال الوصل عبر واتساب"))
                    }
                }
            },
            confirmButton = { TextButton(onClick = onSaved) { Text(tr("تم")) } },
        )
    }
}

/** WhatsApp receipt of a device taken in (Arabic, like the other customer messages). */
private fun intakeMessage(r: Repair, c: Customer, deposit: Double, shop: Shop): String {
    val cur = shop.currency
    return "السلام عليكم ${c.name}،\nاستلمنا جهازك ${r.device} للصيانة ✅\nرقم الوصل: ${r.number}\nالعطل: ${r.issue}" +
        (if (r.estimatedCost > 0) "\nالتكلفة التقديرية: ${money(r.estimatedCost, cur)}" else "") +
        (if (deposit > 0) "\nالعربون المدفوع: ${money(deposit, cur)}" else "") +
        "\n${shop.name}" + (if (shop.phone.isNotBlank()) " — ${shop.phone}" else "")
}

package com.hatifpro.companion.ui

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hatifpro.companion.data.Customer
import com.hatifpro.companion.data.CustomerInfo
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.phoneKey
import kotlinx.coroutines.launch


/**
 * "New customer" form with the desktop fields (name, phone, address, credit limit for the
 * admin, notes). The phone's contact list can fill name and number. Warns about a customer
 * with the same phone or name before adding.
 */
@Composable
fun NewCustomerDialog(
    repo: Repo, onAuthLost: () -> Unit, initialName: String = "",
    edit: CustomerInfo? = null,
    onDismiss: () -> Unit, onSaved: (Customer) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(edit?.name ?: initialName.trim()) }
    var phone by remember { mutableStateOf(edit?.phone ?: "") }
    var address by remember { mutableStateOf(edit?.address ?: "") }
    var limit by remember { mutableStateOf(edit?.creditLimit?.takeIf { it > 0 }?.let { numInput(it) } ?: "") }
    var notes by remember { mutableStateOf(edit?.notes ?: "") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var dup by remember { mutableStateOf<Customer?>(null) }
    val data = rememberLoad(onAuthLost = onAuthLost) { repo.customers().values.toList() to repo.role() }
    val isAdmin = (data.state as? Load.Ok)?.value?.second == "admin"

    // Android hands over only the contact the user picks: no contacts permission is needed.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { if (it.isNotBlank()) name = it.trim() }
                    c.getString(1)?.let { if (it.isNotBlank()) phone = it.trim() }
                }
            }
        }.onFailure { toast(ctx, tr("تعذّرت قراءة جهة الاتصال")) }
    }

    fun save(force: Boolean) {
        err = null
        if (name.isBlank()) { err = tr("أدخل اسم الزبون"); return }
        // The customer being edited is not a duplicate of itself.
        val all = (data.state as? Load.Ok)?.value?.first.orEmpty().filter { it.id != edit?.id && !it.archived }
        if (!force) {
            val pk = phoneKey(phone)
            val same = all.firstOrNull { pk.length >= 8 && phoneKey(it.phone) == pk }
                ?: all.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }
            if (same != null) { dup = same; return }
        }
        busy = true
        scope.launch {
            try {
                val lim = if (isAdmin) limit.replace(',', '.').toDoubleOrNull() else null
                if (edit != null) {
                    val c = repo.updateCustomer(edit.id, name, phone, address, notes, lim, setLimit = isAdmin)
                    toast(ctx, tr("تم حفظ التعديل ✅"))
                    onSaved(Customer(c.id, c.name, c.phone, creditLimit = c.creditLimit))
                } else {
                    val c = repo.addCustomer(name, phone, address, notes, lim)
                    toast(ctx, tr("تمت إضافة الزبون ✅"))
                    onSaved(c)
                }
            } catch (e: Exception) {
                err = errorText(e)
            }
            busy = false
        }
    }

    val ltr = TextStyle(textDirection = TextDirection.Ltr, fontSize = 16.sp)
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (edit != null) tr("تعديل الزبون") else tr("زبون جديد")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val i = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        runCatching { pick.launch(i) }.onFailure { toast(ctx, tr("لا يوجد تطبيق لفتح الرابط")) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Contacts, null); Spacer(Modifier.width(8.dp)); Text(tr("من جهات الاتصال"))
                }
                OutlinedTextField(
                    name, { name = it }, label = { Text(tr("الاسم") + " *") }, singleLine = true,
                    textStyle = freeText, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    phone, { phone = it }, label = { Text(tr("الهاتف")) }, singleLine = true, textStyle = ltr,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    address, { address = it }, label = { Text(tr("العنوان")) }, singleLine = true,
                    textStyle = freeText, modifier = Modifier.fillMaxWidth(),
                )
                if (isAdmin) OutlinedTextField(
                    limit, { limit = it }, label = { Text(tr("سقف الدين (اختياري)")) }, singleLine = true, textStyle = ltr,
                    supportingText = { Text(tr("فارغ = بلا سقف")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    notes, { notes = it }, label = { Text(tr("ملاحظات")) }, maxLines = 3,
                    textStyle = freeText, modifier = Modifier.fillMaxWidth(),
                )
                err?.let { Text(it, color = HP.Danger) }
            }
        },
        confirmButton = { ActionButton(tr("حفظ"), HP.Primary, busy = busy) { save(force = false) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("إلغاء")) } },
    )

    dup?.let { c ->
        AlertDialog(
            onDismissRequest = { dup = null },
            title = { Text(tr("زبون مشابه موجود")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (phoneKey(phone).length >= 8 && phoneKey(c.phone) == phoneKey(phone)) tr("يوجد زبون بنفس رقم الهاتف:")
                        else tr("يوجد زبون بنفس الاسم:"),
                    )
                    Text(bidi(c.name), fontWeight = FontWeight.Bold)
                    if (c.phone.isNotBlank()) Text("⁦${c.phone}⁩", color = HP.Muted)
                }
            },
            confirmButton = {
                if (edit != null) ActionButton(tr("حفظ رغم ذلك"), HP.Primary) { dup = null; save(force = true) }
                else ActionButton(tr("استعمال الزبون الموجود"), HP.Primary) { dup = null; onSaved(c) }
            },
            dismissButton = {
                if (edit != null) TextButton(onClick = { dup = null }) { Text(tr("إلغاء")) }
                else TextButton(onClick = { dup = null; save(force = true) }) { Text(tr("إضافة رغم ذلك")) }
            },
        )
    }
}

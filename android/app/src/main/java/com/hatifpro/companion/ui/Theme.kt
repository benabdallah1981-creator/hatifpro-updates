package com.hatifpro.companion.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

// Palette copied from the desktop app's styles.css so both feel like one product.
object HP {
    val Bg = Color(0xFFF1F5F9)
    val Surface = Color(0xFFFFFFFF)
    val Border = Color(0xFFD5DDE8)
    val Text = Color(0xFF0F172A)
    val Muted = Color(0xFF475569)
    val Primary = Color(0xFF2563EB)
    val Primary50 = Color(0xFFEFF6FF)
    val Success = Color(0xFF16A34A)
    val Success50 = Color(0xFFF0FDF4)
    val Warning = Color(0xFFD97706)
    val Warning50 = Color(0xFFFFFBEB)
    val Danger = Color(0xFFDC2626)
    val Danger50 = Color(0xFFFEF2F2)
    val Side = Color(0xFF0F172A)
}

@Composable
fun HatifTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = HP.Primary,
            onPrimary = Color.White,
            primaryContainer = HP.Primary50,
            onPrimaryContainer = HP.Primary,
            secondaryContainer = HP.Primary50,
            onSecondaryContainer = HP.Primary,
            background = HP.Bg,
            surface = HP.Surface,
            onSurface = HP.Text,
            onSurfaceVariant = HP.Muted,
            outline = HP.Border,
            error = HP.Danger,
        ),
        content = content,
    )
}

private val moneyFmt = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US).apply { groupingSeparator = ' ' })

// Wrapped in Unicode LTR isolates: in the RTL layout, "46 550 DZD" would otherwise be
// split at the group spaces and shown reversed as "DZD 550 46".
private fun ltr(s: String) = "\u2066$s\u2069"

fun money(v: Double, currency: String) = ltr("${moneyFmt.format(v)} $currency")
/** Plain number for editable fields (no grouping, no direction marks). */
fun numInput(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(java.util.Locale.US, v)

fun qty(v: Double): String = ltr(if (v == Math.floor(v)) v.toLong().toString() else moneyFmt.format(v))

val STATUS_LABEL = mapOf(
    "received" to "مستلم",
    "diagnosing" to "قيد الفحص",
    "waiting_parts" to "بانتظار قطعة",
    "in_repair" to "قيد الإصلاح",
    "ready" to "جاهز",
    "delivered" to "مُسلَّم",
    "cancelled" to "ملغى",
)

fun statusColors(s: String): Pair<Color, Color> = when (s) {
    "ready" -> HP.Success50 to HP.Success
    "delivered" -> HP.Bg to HP.Muted
    "cancelled" -> HP.Danger50 to HP.Danger
    "waiting_parts" -> HP.Warning50 to HP.Warning
    else -> HP.Primary50 to HP.Primary
}

/** Same normalisation as the desktop's App.waPhone (Algerian numbers → 213…). */
fun waPhone(raw: String): String {
    var d = raw.split(Regex("[/,;|]")).first().filter { it.isDigit() }
    if (d.startsWith("00")) d = d.drop(2)
    return when {
        d.startsWith("213") -> if (d.length >= 11) d else ""
        d.length == 10 && d.startsWith("0") -> "213" + d.drop(1)
        d.length == 9 && d.first() in "567" -> "213$d"
        d.length >= 10 -> d
        else -> ""
    }
}

fun openWhatsApp(ctx: Context, phone: String, text: String) {
    val p = waPhone(phone)
    if (p.isEmpty()) return toast(ctx, "لا يوجد رقم هاتف صالح")
    open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$p?text=" + Uri.encode(text))))
}

fun dial(ctx: Context, phone: String) {
    val p = phone.split(Regex("[/,;|]")).first().filter { it.isDigit() || it == '+' }
    if (p.isEmpty()) return toast(ctx, "لا يوجد رقم هاتف")
    open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$p")))
}

private fun open(ctx: Context, i: Intent) {
    try { ctx.startActivity(i) } catch (_: Exception) { toast(ctx, "لا يوجد تطبيق لفتح الرابط") }
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Human Arabic message for API errors. */
fun errorText(e: Throwable): String {
    val m = e.message ?: ""
    return when {
        m == "NETWORK" -> "تعذّر الاتصال بالخادم. تحقق من الإنترنت."
        m == "SESSION_EXPIRED" -> "انتهت الجلسة، أعد تسجيل الدخول."
        m.contains("Invalid login", true) -> "البريد الإلكتروني أو كلمة المرور غير صحيحة."
        m.contains("Email not confirmed", true) -> "لم يتم تأكيد البريد الإلكتروني بعد."
        m.contains("Invalid API key", true) || m.contains("No API key", true) -> "مفتاح Supabase غير صحيح."
        m.contains("ALREADY_DELIVERED") -> "هذا الجهاز مُسلَّم مسبقًا."
        m.contains("INSUFFICIENT_STOCK") -> "الكمية غير كافية في المخزون" + (m.substringAfter(":", "").let { if (it.isNotBlank()) ": $it" else "" })
        m.contains("WALKIN_MUST_PAY") -> "الزبون العابر يجب أن يدفع المبلغ كاملاً."
        m.contains("EMPTY_CART") -> "السلة فارغة."
        m.contains("PRODUCT_NOT_FOUND") -> "منتج في السلة لم يعد موجودًا. حدّث القائمة."
        m.contains("BAD_QTY") -> "كمية غير صحيحة."
        m.contains("permission denied", true) || m.contains("row-level security", true) -> "ليست لديك صلاحية لهذه العملية."
        else -> m.ifBlank { "حدث خطأ غير متوقع" }
    }
}

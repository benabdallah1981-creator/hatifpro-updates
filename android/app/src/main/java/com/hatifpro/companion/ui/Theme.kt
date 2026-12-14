package com.hatifpro.companion.ui

import com.hatifpro.companion.data.waPhone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

// Palette copied from the desktop app's styles.css so both feel like one product,
// plus a dark variant. Getters read UiPrefs (Compose state), so a switch repaints at once.
private fun c(light: Long, dark: Long) = Color(if (UiPrefs.dark) dark else light)

object HP {
    val Bg get() = c(0xFFF1F5F9, 0xFF0B1220)
    val Surface get() = c(0xFFFFFFFF, 0xFF162032)
    val Border get() = c(0xFFD5DDE8, 0xFF2C3A50)
    val Text get() = c(0xFF0F172A, 0xFFE2E8F0)
    val Muted get() = c(0xFF475569, 0xFF94A3B8)
    val Primary get() = c(0xFF2563EB, 0xFF60A5FA)
    val Primary50 get() = c(0xFFEFF6FF, 0xFF172B4D)
    val Success get() = c(0xFF16A34A, 0xFF4ADE80)
    val Success50 get() = c(0xFFF0FDF4, 0xFF0F2A1C)
    val Warning get() = c(0xFFD97706, 0xFFFBBF24)
    val Warning50 get() = c(0xFFFFFBEB, 0xFF33260A)
    val Danger get() = c(0xFFDC2626, 0xFFF87171)
    val Danger50 get() = c(0xFFFEF2F2, 0xFF371616)
    val Side get() = c(0xFF0F172A, 0xFF050A14)
}

@Composable
fun HatifTheme(content: @Composable () -> Unit) {
    val scheme = if (UiPrefs.dark) darkColorScheme(
        primary = HP.Primary,
        onPrimary = Color(0xFF0B1220),
        primaryContainer = HP.Primary50,
        onPrimaryContainer = HP.Primary,
        secondaryContainer = HP.Primary50,
        onSecondaryContainer = HP.Primary,
        background = HP.Bg,
        onBackground = HP.Text,
        surface = HP.Surface,
        onSurface = HP.Text,
        surfaceVariant = HP.Border,
        surfaceTint = Color.Transparent,
        onSurfaceVariant = HP.Muted,
        surfaceContainerLowest = HP.Bg,
        surfaceContainerLow = HP.Surface,
        surfaceContainer = HP.Surface,
        surfaceContainerHigh = Color(0xFF1C2940),
        surfaceContainerHighest = Color(0xFF22314A),
        outline = HP.Border,
        outlineVariant = HP.Border,
        error = HP.Danger,
    ) else lightColorScheme(
        primary = HP.Primary,
        onPrimary = Color.White,
        primaryContainer = HP.Primary50,
        onPrimaryContainer = HP.Primary,
        secondaryContainer = HP.Primary50,
        onSecondaryContainer = HP.Primary,
        background = HP.Bg,
        onBackground = HP.Text,
        surface = HP.Surface,
        onSurface = HP.Text,
        onSurfaceVariant = HP.Muted,
        // Dialogs, menus and pickers: plain white like the desktop, not Material's lilac tint.
        surfaceVariant = HP.Bg,
        surfaceTint = Color.Transparent,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color.White,
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = HP.Bg,
        outline = HP.Border,
        outlineVariant = HP.Border,
        error = HP.Danger,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Style for free-text input: direction follows the first letter typed (Latin → left-to-right). */
val freeText: TextStyle
    @Composable get() = LocalTextStyle.current.copy(textDirection = TextDirection.Content)

private val moneyFmt = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US).apply { groupingSeparator = ' ' })

// Wrapped in Unicode LTR isolates: in the RTL layout, "46 550 DZD" would otherwise be
// split at the group spaces and shown reversed as "DZD 550 46".
fun ltr(s: String) = "\u2066$s\u2069"

fun money(v: Double, currency: String) = ltr("${moneyFmt.format(v)} $currency")
/** "+100 DZD" / "−100 DZD": the sign stays before the number in Arabic too. */
fun signedMoney(v: Double, currency: String, sign: String = if (v > 0) "+" else if (v < 0) "−" else "") =
    ltr("$sign${moneyFmt.format(Math.abs(v))} $currency")
/** Plain number for editable fields (no grouping, no direction marks). */
fun numInput(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(java.util.Locale.US, v)

fun qty(v: Double): String = ltr(if (v == Math.floor(v)) v.toLong().toString() else moneyFmt.format(v))

val STATUS_LABEL get() = mapOf(
    "received" to tr("مستلم"),
    "diagnosing" to tr("قيد الفحص"),
    "waiting_parts" to tr("بانتظار قطعة"),
    "in_repair" to tr("قيد الإصلاح"),
    "ready" to tr("جاهز"),
    "unrepairable" to tr("لا يمكن إصلاحه"),
    "delivered" to tr("مُسلَّم"),
    "cancelled" to tr("ملغى"),
)

fun statusColors(s: String): Pair<Color, Color> = when (s) {
    "ready" -> HP.Success50 to HP.Success
    "delivered" -> HP.Bg to HP.Muted
    "cancelled" -> HP.Danger50 to HP.Danger
    "unrepairable" -> HP.Danger50 to HP.Danger
    "waiting_parts" -> HP.Warning50 to HP.Warning
    else -> HP.Primary50 to HP.Primary
}

fun openWhatsApp(ctx: Context, phone: String, text: String) {
    val p = waPhone(phone)
    if (p.isEmpty()) return toast(ctx, tr("لا يوجد رقم هاتف صالح"))
    open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$p?text=" + Uri.encode(text))))
}

fun dial(ctx: Context, phone: String) {
    val p = phone.split(Regex("[/,;|]")).first().filter { it.isDigit() || it == '+' }
    if (p.isEmpty()) return toast(ctx, tr("لا يوجد رقم هاتف"))
    open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$p")))
}

private fun open(ctx: Context, i: Intent) {
    try { ctx.startActivity(i) } catch (_: Exception) { toast(ctx, tr("لا يوجد تطبيق لفتح الرابط")) }
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, if (msg.length > 60) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

/** Human Arabic message for API errors. */
fun errorText(e: Throwable): String {
    val m = e.message ?: ""
    return when {
        m == "NETWORK" -> tr("تعذّر الاتصال بالخادم. تحقق من الإنترنت.")
        m == "SESSION_EXPIRED" -> tr("انتهت الجلسة، أعد تسجيل الدخول.")
        m == "UPDATE_CORRUPT" -> tr("ملف التحديث غير سليم، أعد المحاولة.")
        m == "NOT_SAVED" -> tr("انقطع الاتصال ولم تُسجَّل العملية. يمكنك إعادة المحاولة بأمان.")
        m == "CHECK_FAILED" -> tr("انقطع الاتصال. لم نتأكد بعد هل سُجّلت العملية؛ عند إعادة المحاولة يتحقق التطبيق أولًا فلا تتكرر.")
        m == "SALE_CHANGED" -> tr("عُدّلت هذه الفاتورة من جهاز آخر الآن. لم يُحفظ شيء؛ أعد فتحها لترى آخر نسخة.")
        m == "SALE_GONE" -> tr("الفاتورة غير موجودة (ربما حُذفت).")
        m == "PRODUCT_CHANGED" -> tr("عُدّل هذا المنتج من جهاز آخر الآن. لم يُحفظ شيء؛ أعد فتحه لترى آخر نسخة.")
        m == "PRODUCT_GONE" -> tr("المنتج غير موجود (ربما حُذف).")
        m == "NEEDS_DESKTOP_UPDATE" -> tr("هذه الخاصية تحتاج برنامج الحاسوب 1.16.5 أو أحدث. حدّث برنامج الحاسوب ثم أعد المحاولة.")
        m == "SECURE_STORAGE" -> tr("تعذّر حفظ بيانات الدخول بأمان على هذا الهاتف.")
        m.contains("Invalid login", true) -> tr("البريد الإلكتروني أو كلمة المرور غير صحيحة.")
        m.contains("Email not confirmed", true) -> tr("لم يتم تأكيد البريد الإلكتروني بعد.")
        m.contains("Invalid API key", true) || m.contains("No API key", true) -> tr("مفتاح Supabase غير صحيح.")
        m.contains("ALREADY_DELIVERED") -> tr("هذا الجهاز مُسلَّم مسبقًا.")
        m.contains("INSUFFICIENT_STOCK") -> tr("الكمية غير كافية في المخزون") + (m.substringAfter(":", "").let { if (it.isNotBlank()) ": $it" else "" })
        m.contains("WALKIN_MUST_PAY") -> tr("الزبون العابر يجب أن يدفع المبلغ كاملاً.")
        m.contains("EMPTY_CART") -> tr("السلة فارغة.")
        m.contains("PRODUCT_NOT_FOUND") -> tr("منتج في السلة لم يعد موجودًا. حدّث القائمة.")
        m.contains("BAD_QTY") -> tr("كمية غير صحيحة.")
        m.contains("permission denied", true) || m.contains("row-level security", true) -> tr("ليست لديك صلاحية لهذه العملية.")
        else -> m.ifBlank { tr("حدث خطأ غير متوقع") }
    }
}

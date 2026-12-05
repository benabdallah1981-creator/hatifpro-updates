package com.hatifpro.companion.ui

import android.content.Intent
import com.hatifpro.companion.data.CrashLog

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.hatifpro.companion.R
import com.hatifpro.companion.data.AppLock
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.hatifpro.companion.data.Updater
import kotlinx.coroutines.delay

// ---------- Fingerprint (Android BiometricPrompt) ----------

private const val AUTHENTICATORS = BIOMETRIC_STRONG or BIOMETRIC_WEAK

fun biometricAvailable(ctx: Context): Boolean =
    BiometricManager.from(ctx).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

private fun Context.fragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is FragmentActivity) return c
        c = c.baseContext
    }
    return null
}

fun askBiometric(ctx: Context, title: String, onSuccess: () -> Unit) {
    val act = ctx.fragmentActivity() ?: return
    val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        override fun onAuthenticationError(code: Int, msg: CharSequence) {
            // Closing the prompt or choosing "use PIN" is not an error worth showing.
            if (code != BiometricPrompt.ERROR_NEGATIVE_BUTTON && code != BiometricPrompt.ERROR_USER_CANCELED &&
                code != BiometricPrompt.ERROR_CANCELED) toast(act, tr("البصمة: {0}", msg))
        }
    })
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle("Hatif Pro")
        .setNegativeButtonText(tr("استعمال الرمز"))
        .setAllowedAuthenticators(AUTHENTICATORS)
        .build()
    prompt.authenticate(info)
}

// ---------- PIN pad ----------

@Composable
private fun PinDots(count: Int, filled: Int, error: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(count) { i ->
            Box(
                Modifier.size(16.dp).clip(CircleShape)
                    .background(if (i < filled) (if (error) HP.Danger else HP.Primary) else Color.Transparent)
                    .border(2.dp, if (error) HP.Danger else HP.Primary, CircleShape)
            )
        }
    }
}

/** Number pad; laid out left-to-right like every phone keypad, even in the Arabic UI. */
@Composable
private fun PinPad(onDigit: (Char) -> Unit, onBack: () -> Unit, onBio: (() -> Unit)?, enabled: Boolean) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            listOf("123", "456", "789").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { d -> Key(enabled, { onDigit(d) }) { Text(d.toString(), fontSize = 26.sp, fontWeight = FontWeight.SemiBold) } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (onBio != null) Key(enabled, onBio) { Icon(Icons.Filled.Fingerprint, tr("البصمة"), tint = HP.Primary, modifier = Modifier.size(32.dp)) }
                else Spacer(Modifier.size(72.dp))
                Key(enabled, { onDigit('0') }) { Text("0", fontSize = 26.sp, fontWeight = FontWeight.SemiBold) }
                Key(enabled, onBack) { Icon(Icons.AutoMirrored.Filled.Backspace, tr("مسح"), tint = HP.Muted) }
            }
        }
    }
}

@Composable
private fun Key(enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(72.dp).clip(CircleShape).background(HP.Surface)
            .border(1.dp, HP.Border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Full-screen opaque window above everything (including any dialog that was open),
 * swallowing every touch. [onBack] null = the back key does nothing.
 */
@Composable
private fun Cover(onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = { onBack?.invoke() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = onBack != null,
            dismissOnClickOutside = false,
        ),
    ) {
    Box(
        Modifier.fillMaxSize().background(HP.Bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
    }
}

@Composable
private fun Logo(shopName: String) {
    Image(painterResource(R.drawable.app_logo), null, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
    Text(shopName, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

// ---------- Unlock ----------

@Composable
fun LockOverlay(lock: AppLock, shopName: String, onForgot: () -> Unit) {
    val ctx = LocalContext.current
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var waitMs by remember { mutableLongStateOf(lock.waitRemainingMs()) }
    var askForgot by remember { mutableStateOf(false) }
    val len = lock.pinLength.coerceIn(4, 6)
    val bioOn = lock.biometric && biometricAvailable(ctx)

    LaunchedEffect(Unit) { if (bioOn && lock.waitRemainingMs() == 0L) askBiometric(ctx, tr("فتح التطبيق")) { lock.unlockedByBiometric() } }
    LaunchedEffect(waitMs > 0) {
        while (lock.waitRemainingMs() > 0) { waitMs = lock.waitRemainingMs(); delay(500) }
        waitMs = 0
    }

    Cover {
        Logo(shopName)
        Text(if (waitMs > 0) tr("محاولات خاطئة كثيرة") else tr("أدخل رمز القفل"), color = HP.Muted)
        PinDots(len, entered.length, error)
        Text(
            when {
                waitMs > 0 -> tr("أعد المحاولة بعد {0} ثانية", (waitMs + 999) / 1000)
                error -> tr("رمز خاطئ") + if (lock.failures in 1..4) tr(" — بقيت {0} محاولات", 5 - lock.failures) else ""
                else -> " "
            },
            color = HP.Danger, fontSize = 13.sp,
        )
        PinPad(
            enabled = waitMs == 0L,
            onDigit = { d ->
                if (entered.length < len) {
                    error = false
                    entered += d
                    if (entered.length == len) {
                        if (!lock.check(entered)) {
                            error = true
                            waitMs = lock.waitRemainingMs()
                        }
                        entered = ""
                    }
                }
            },
            onBack = { entered = entered.dropLast(1); error = false },
            onBio = if (bioOn) { { askBiometric(ctx, tr("فتح التطبيق")) { lock.unlockedByBiometric() } } } else null,
        )
        TextButton(onClick = { askForgot = true }) { Text(tr("نسيت الرمز؟")) }
    }

    if (askForgot) AlertDialog(
        onDismissRequest = { askForgot = false },
        title = { Text(tr("نسيت الرمز؟")) },
        text = { Text(tr("سيتم الخروج من الحساب. سجّل الدخول من جديد بالبريد وكلمة المرور، ثم أنشئ رمزًا جديدًا.")) },
        confirmButton = { TextButton(onClick = { askForgot = false; onForgot() }) { Text(tr("خروج"), color = HP.Danger) } },
        dismissButton = { TextButton(onClick = { askForgot = false }) { Text(tr("إلغاء")) } },
    )
}

// ---------- Create / change PIN ----------

/**
 * Two steps: type a 4–6 digit PIN, then type it again. [mandatory] hides the cancel button
 * (first-time setup cannot be skipped).
 */
@Composable
fun PinSetup(lock: AppLock, shopName: String, mandatory: Boolean, onDone: () -> Unit, onCancel: () -> Unit = {}) {
    val ctx = LocalContext.current
    var first by remember { mutableStateOf<String?>(null) }
    var entered by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var askBio by remember { mutableStateOf(false) }

    if (askBio) {
        Cover {
            Logo(shopName)
            Icon(Icons.Filled.Fingerprint, null, tint = HP.Primary, modifier = Modifier.size(56.dp))
            Text(tr("الفتح ببصمة الإصبع"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(tr("تم حفظ الرمز. هل تريد فتح التطبيق ببصمة الإصبع أيضًا؟ يبقى الرمز متاحًا دائمًا."),
                color = HP.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { lock.biometric = false; askBio = false; onDone() }) { Text(tr("لاحقًا")) }
                TextButton(onClick = {
                    askBiometric(ctx, tr("تأكيد البصمة")) { lock.biometric = true; askBio = false; toast(ctx, tr("تم تفعيل البصمة")); onDone() }
                }) { Text(tr("تفعيل"), fontWeight = FontWeight.Bold) }
            }
        }
        return
    }

    Cover(onBack = if (mandatory) null else onCancel) {
        Logo(shopName)
        Text(if (first == null) tr("أنشئ رمز القفل") else tr("أعد كتابة الرمز للتأكيد"), fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(tr("من 4 إلى 6 أرقام. يُطلب عند فتح التطبيق على هذا الهاتف."), color = HP.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        PinDots(first?.length ?: 6, entered.length, msg != null)
        Text(msg ?: " ", color = HP.Danger, fontSize = 13.sp)
        PinPad(
            enabled = true,
            onDigit = { d ->
                val max = first?.length ?: 6
                if (entered.length < max) { entered += d; msg = null }
                val f = first
                if (f != null && entered.length == f.length) {
                    if (entered == f) {
                        lock.setPin(f)
                        if (biometricAvailable(ctx)) askBio = true else onDone()
                    } else {
                        msg = tr("الرمزان غير متطابقين، أعد المحاولة")
                        first = null
                    }
                    entered = ""
                }
            },
            onBack = { entered = entered.dropLast(1) },
            onBio = null,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!mandatory) TextButton(onClick = onCancel) { Text(tr("إلغاء")) }
            if (first == null) TextButton(
                enabled = entered.length >= 4,
                onClick = { first = entered; entered = "" },
            ) { Text(tr("التالي"), fontWeight = FontWeight.Bold) }
        }
    }

}

// ---------- Settings ----------

private fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
} catch (_: Exception) { "?" }

private val TIMEOUTS get() = listOf(0 to tr("فورًا"), 60 to tr("دقيقة"), 300 to tr("5 دقائق"), 900 to tr("15 دقيقة"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecuritySettings(lock: AppLock, shopName: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var bio by remember { mutableStateOf(lock.biometric) }
    var timeout by remember { mutableStateOf(lock.timeoutSec) }
    var step by remember { mutableStateOf("menu") } // menu | verify | newpin
    var checking by remember { mutableStateOf(false) }
    var crashes by remember { mutableStateOf(CrashLog.count()) }
    val scope = rememberCoroutineScope()
    var entered by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }

    when (step) {
        "verify" -> Cover(onBack = { step = "menu"; entered = "" }) {
            Logo(shopName)
            Text(tr("أدخل الرمز الحالي"), fontWeight = FontWeight.Bold)
            PinDots(lock.pinLength.coerceIn(4, 6), entered.length, err)
            Text(if (lock.waitRemainingMs() > 0) tr("انتظر قليلًا ثم أعد المحاولة") else if (err) tr("رمز خاطئ") else " ", color = HP.Danger, fontSize = 13.sp)
            PinPad(
                enabled = lock.waitRemainingMs() == 0L,
                onDigit = { d ->
                    err = false
                    entered += d
                    if (entered.length == lock.pinLength) {
                        if (lock.check(entered)) step = "newpin" else err = true
                        entered = ""
                    }
                },
                onBack = { entered = entered.dropLast(1) },
                onBio = null,
            )
            TextButton(onClick = { step = "menu"; entered = "" }) { Text(tr("إلغاء")) }
        }
        "newpin" -> PinSetup(lock, shopName, mandatory = false, onDone = {
            bio = lock.biometric
            step = "menu"
            toast(ctx, tr("تم تغيير الرمز"))
        }, onCancel = { step = "menu" })
        else -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text(tr("الإعدادات")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr("المظهر"), fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to tr("تلقائي"), "light" to tr("فاتح"), "dark" to tr("داكن")).forEach { (v, label) ->
                            FilterChip(selected = UiPrefs.theme == v, onClick = { UiPrefs.setAppearance(v) }, label = { Text(label) })
                        }
                    }
                    HorizontalDivider()
                    Text(tr("اللغة"), fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Each language is written in itself so it can be found whatever the current one.
                        listOf("ar" to "العربية", "fr" to "Français", "en" to "English").forEach { (v, label) ->
                            FilterChip(selected = UiPrefs.lang == v, onClick = { UiPrefs.setLanguage(v) }, label = { Text(label) })
                        }
                    }
                    HorizontalDivider()
                    Text(tr("الأمان"), fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { step = "verify" }) { Text(tr("تغيير رمز القفل")) }
                    HorizontalDivider()
                    if (biometricAvailable(ctx)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("الفتح ببصمة الإصبع"), Modifier.weight(1f))
                            Switch(checked = bio, onCheckedChange = { on ->
                                if (on) askBiometric(ctx, tr("تأكيد البصمة")) { lock.biometric = true; bio = true }
                                else { lock.biometric = false; bio = false }
                            })
                        }
                    } else {
                        Text(tr("بصمة الإصبع غير متاحة على هذا الهاتف (أو لم تُسجَّل بصمة في إعداداته)."), color = HP.Muted, fontSize = 12.sp)
                    }
                    HorizontalDivider()
                    Text(tr("القفل بعد الخروج من التطبيق"), fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TIMEOUTS.forEach { (sec, label) ->
                            FilterChip(
                                selected = timeout == sec,
                                onClick = { lock.timeoutSec = sec; timeout = sec },
                                label = { Text(label) },
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(tr("سجل الأعطال"), fontWeight = FontWeight.SemiBold)
                    if (crashes == 0) Text(tr("لا توجد أعطال مسجّلة ✅"), color = HP.Muted, fontSize = 12.sp)
                    else {
                        Text(tr("توقف التطبيق فجأة {0} مرة. السجل محفوظ على هذا الهاتف فقط؛ أرسله لمن يصلح التطبيق.", crashes), fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                val i = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "HatifPro Companion — crash log")
                                    .putExtra(Intent.EXTRA_TEXT, CrashLog.text())
                                runCatching { ctx.startActivity(Intent.createChooser(i, tr("مشاركة"))) }
                            }) { Text(tr("مشاركة")) }
                            TextButton(onClick = { CrashLog.clear(); crashes = 0 }) { Text(tr("مسح"), color = HP.Danger) }
                        }
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("الإصدار {0}", appVersion(ctx)), color = HP.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(enabled = !checking, onClick = {
                            checking = true
                            scope.launch {
                                try {
                                    val n = Updater.check(ctx, force = true)
                                    toast(ctx, if (n != null) tr("نسخة جديدة {0} متوفرة", n.name) + " — " + tr("ستجد زر «تحديث» في الرئيسية.") else tr("لديك آخر نسخة ✅"))
                                } catch (e: Exception) {
                                    toast(ctx, errorText(e))
                                }
                                checking = false
                            }
                        }) { Text(tr("التحقق من التحديثات"), fontSize = 13.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text(tr("إغلاق")) } },
        )
    }
}

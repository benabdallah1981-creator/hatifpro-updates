package com.hatifpro.companion.ui

import androidx.compose.foundation.clickable

import androidx.compose.material.icons.filled.CloudOff

import kotlinx.coroutines.delay

import androidx.compose.runtime.DisposableEffect

import android.net.Network

import android.net.ConnectivityManager

import com.hatifpro.companion.data.SaleQueue

import com.hatifpro.companion.data.Net

import android.content.Context
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.animation.Crossfade
import com.hatifpro.companion.data.Updater
import androidx.compose.animation.core.tween
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import com.hatifpro.companion.R
import com.hatifpro.companion.data.AppLock
import com.hatifpro.companion.data.Repo
import com.hatifpro.companion.data.Shop
import kotlinx.coroutines.launch

private enum class Stage { Setup, Login, Main }

@Composable
fun HatifApp(repo: Repo, lock: AppLock) {
    val appCtx = LocalContext.current
    var stage by remember {
        mutableStateOf(
            when {
                !repo.sb.isConfigured -> Stage.Setup
                !repo.sb.isSignedIn -> Stage.Login
                else -> Stage.Main
            }
        )
    }
    when (stage) {
        Stage.Setup -> SetupScreen(repo) { stage = Stage.Login }
        Stage.Login -> LoginScreen(repo, onBack = { repo.sb.forgetProject(); stage = Stage.Setup }) { stage = Stage.Main }
        Stage.Main -> Box(Modifier.fillMaxSize()) { MainScreen(
            repo, lock,
            // Session expired: log in again, keep this phone's PIN.
            onAuthLost = { repo.sb.signOut(); stage = Stage.Login },
            // Explicit sign-out or "forgot PIN": also forget the PIN on this phone.
            onSignOut = { lock.clear(); appCtx.getSharedPreferences("hp_cart", Context.MODE_PRIVATE).edit().clear().apply(); repo.sb.signOut(); stage = Stage.Login },
        ) }
    }
}

private val ltrField = TextStyle(textDirection = TextDirection.Ltr, fontSize = 15.sp)

@Composable
private fun AuthFrame(title: String, subtitle: String, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(32.dp))
            Image(
                painterResource(R.drawable.app_logo), null,
                Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)),
            )
            Text("Hatif Pro", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = HP.Muted, textAlign = TextAlign.Center, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SetupScreen(repo: Repo, onDone: () -> Unit) {
    var url by rememberSaveable { mutableStateOf(repo.sb.baseUrl) }
    var key by rememberSaveable { mutableStateOf(repo.sb.apiKey) }
    var err by remember { mutableStateOf<String?>(null) }
    AuthFrame(tr("ربط التطبيق بمحلّك"), tr("أدخل نفس رابط ومفتاح Supabase المستعملين في برنامج الحاسوب (الإعدادات ← الوضع السحابي).")) {
        OutlinedTextField(
            url, { url = it }, label = { Text(tr("رابط Supabase")) }, singleLine = true, textStyle = ltrField,
            placeholder = { Text("https://xxxx.supabase.co") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            key, { key = it }, label = { Text(tr("المفتاح العام (anon / publishable)")) }, textStyle = ltrField,
            maxLines = 3, modifier = Modifier.fillMaxWidth(),
        )
        err?.let { Text(it, color = HP.Danger) }
        Button(
            onClick = {
                val u = com.hatifpro.companion.data.Supabase.normalizeUrl(url)
                err = when {
                    !u.startsWith("https://") || !u.contains('.') -> tr("الرابط غير صحيح. مثال: https://xxxx.supabase.co")
                    key.isBlank() -> tr("أدخل المفتاح")
                    else -> null
                }
                if (err == null) { repo.sb.configure(u, key); onDone() }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) { Text(tr("متابعة")) }
        Text(
            tr("ملاحظة: التطبيق يعمل مع الوضع السحابي فقط. النسخة المحلية تبقى بياناتها على الحاسوب."),
            color = HP.Muted, fontSize = 12.sp, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LoginScreen(repo: Repo, onBack: () -> Unit, onDone: () -> Unit) {
    var email by rememberSaveable { mutableStateOf(repo.sb.email) }
    var pass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AuthFrame(tr("تسجيل الدخول"), tr("استعمل نفس حساب برنامج Hatif Pro")) {
        OutlinedTextField(
            email, { email = it }, label = { Text(tr("البريد الإلكتروني")) }, singleLine = true, textStyle = ltrField,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            pass, { pass = it }, label = { Text(tr("كلمة المرور")) }, singleLine = true, textStyle = ltrField,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
        )
        err?.let { Text(it, color = HP.Danger, textAlign = TextAlign.Center) }
        Button(
            enabled = !busy && email.isNotBlank() && pass.isNotEmpty(),
            onClick = {
                busy = true; err = null
                scope.launch {
                    try {
                        repo.sb.signIn(email, pass)
                        if (repo.shop() == null) {
                            repo.sb.signOut()
                            err = tr("هذا الحساب غير مرتبط بأي محل.")
                        } else onDone()
                    } catch (e: Exception) {
                        err = errorText(e)
                    }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(tr("دخول"))
        }
        TextButton(onClick = onBack) { Text(tr("تغيير مشروع Supabase")) }
    }
}

private data class Tab(val title: String, val icon: ImageVector)

private val TABS get() = listOf(
    Tab(tr("الرئيسية"), Icons.Filled.SpaceDashboard),
    Tab(tr("البيع"), Icons.Filled.PointOfSale),
    Tab(tr("الصيانة"), Icons.Filled.Build),
    Tab(tr("المخزون"), Icons.Filled.Inventory2),
    Tab(tr("الديون"), Icons.Filled.AccountBalanceWallet),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(repo: Repo, lock: AppLock, onAuthLost: () -> Unit, onSignOut: () -> Unit) {
    var security by remember { mutableStateOf(false) }
    // Stays true until the first-time setup finishes (incl. the fingerprint question after the PIN is saved).
    var firstSetup by remember { mutableStateOf(!lock.hasPin) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var askLogout by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val pos = remember { PosState(ctx.getSharedPreferences("hp_cart", Context.MODE_PRIVATE)) }
    // Look for a newer version of this app (at most every 6 hours).
    LaunchedEffect(Unit) { runCatching { Updater.check(ctx, force = false) } }
    // A sale left unconfirmed last time is checked once the app is open.
    LaunchedEffect(pos) { settlePendingSale(repo, pos, ctx) }
    // Save the cart whenever it changes.
    LaunchedEffect(pos) {
        snapshotFlow { pos.lines.toList() to pos.wholesale }.collect { pos.save() }
    }
    // Sales kept on the phone without a connection: sent every 30 s, and as soon as the network returns.
    val netScope = rememberCoroutineScope()
    suspend fun sendWaiting() {
        val n = SaleQueue.flush(repo)
        if (n > 0) toast(ctx, tr("أُرسلت {0} بيعة كانت بانتظار الاتصال ✅", n))
    }
    LaunchedEffect(Unit) {
        while (true) {
            if (SaleQueue.of(repo.sb.baseUrl).any { it.error == null }) sendWaiting()
            delay(30_000)
        }
    }
    DisposableEffect(Unit) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                netScope.launch {
                    delay(1500)
                    runCatching { repo.ping() }
                    sendWaiting()
                }
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(cb) } }
    }
    val shop = rememberLoad(onAuthLost = onAuthLost, initial = { repo.cachedShop() }) { repo.shop() }
    val s: Shop = (shop.state as? Load.Ok)?.value ?: Shop("", "Hatif Pro", "", "دج")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White, maxLines = 1)
                        Text(TABS[tab].title, fontSize = 12.sp, color = Color(0xFF93C5FD), fontWeight = FontWeight.SemiBold)
                    }
                },
                actions = {
                    IconButton(onClick = { security = true }) {
                        Icon(Icons.Filled.Settings, tr("الإعدادات"), tint = Color.White)
                    }
                    IconButton(onClick = { askLogout = true }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, tr("خروج"), tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HP.Side, titleContentColor = Color.White),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = HP.Surface) {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(t.icon, null) }, label = { Text(t.title) },
                    )
                }
            }
        },
        containerColor = HP.Bg,
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
        OfflineBanner { netScope.launch { runCatching { repo.ping() }; sendWaiting() } }
        if (tab == 0) UpdateBanner()
        // Soft cross-fade between tabs.
        Crossfade(targetState = tab, animationSpec = tween(220), modifier = Modifier.weight(1f).fillMaxWidth(), label = "tab") { shown ->
            when (shown) {
                0 -> DashboardScreen(repo, s, onAuthLost) { tab = it }
                1 -> PosScreen(repo, s, pos, onAuthLost)
                2 -> RepairsScreen(repo, s, onAuthLost)
                3 -> InventoryScreen(repo, s, onAuthLost)
                4 -> DebtsScreen(repo, s, onAuthLost)
            }
        }
        }
    }

    if (askLogout) AlertDialog(
        onDismissRequest = { askLogout = false },
        title = { Text(tr("تسجيل الخروج")) },
        text = {
            val waiting = SaleQueue.of(repo.sb.baseUrl).size
            Text(
                tr("هل تريد الخروج من الحساب {0}؟", repo.sb.email) +
                    if (waiting > 0) "\n\n" + tr("⚠️ {0} بيعة لم تُرسل بعد. تبقى على الهاتف وتُرسل بعد تسجيل الدخول من جديد.", waiting) else "",
            )
        },
        confirmButton = { TextButton(onClick = { askLogout = false; onSignOut() }) { Text(tr("خروج"), color = HP.Danger) } },
        dismissButton = { TextButton(onClick = { askLogout = false }) { Text(tr("إلغاء")) } },
    )

    if (security) SecuritySettings(lock, s.name) { security = false }

    // Lock layers sit on top of everything, so a sale in progress or an open scanner result is kept.
    when {
        firstSetup || !lock.hasPin -> PinSetup(lock, s.name, mandatory = true, onDone = { firstSetup = false })
        lock.locked -> LockOverlay(lock, s.name, onForgot = onSignOut)
    }
}

/** Orange strip while the server cannot be reached: what is shown is the copy kept on the phone. */
@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    if (!Net.offline) return
    val last = Net.lastOnline
    val whenText = if (last <= 0) "—" else {
        val t = java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
        val sameDay = t.toLocalDate() == java.time.LocalDate.now()
        ltr(t.format(java.time.format.DateTimeFormatter.ofPattern(if (sameDay) "HH:mm" else "dd/MM HH:mm")))
    }
    Row(
        Modifier.fillMaxWidth().background(HP.Warning50).clickable(onClick = onRetry).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CloudOff, null, tint = HP.Warning)
        Spacer(Modifier.width(8.dp))
        Text(tr("دون اتصال — آخر تحديث {0}", whenText), color = HP.Warning, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(tr("إعادة المحاولة"), color = HP.Primary, fontSize = 12.sp)
    }
}

/** "New version available" strip with download progress. */
@Composable
private fun UpdateBanner() {
    val info = Updater.available ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prog = Updater.progress
    Column(Modifier.fillMaxWidth().background(HP.Primary50).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SystemUpdate, null, tint = HP.Primary)
            Spacer(Modifier.width(10.dp))
            Text(tr("نسخة جديدة {0} متوفرة", info.name), color = HP.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (prog == null) ActionButton(tr("تحديث"), HP.Primary) {
                if (!Updater.canInstall(ctx)) {
                    toast(ctx, tr("اسمح لـ Hatif Pro بتثبيت التطبيقات، ثم ارجع واضغط «تحديث» مرة أخرى."))
                    Updater.openInstallPermission(ctx)
                    return@ActionButton
                }
                scope.launch {
                    try { Updater.downloadAndInstall(ctx, info) } catch (e: Exception) { toast(ctx, errorText(e)) }
                }
            }
        }
        if (prog != null) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth(), color = HP.Primary)
            Text(tr("جارٍ التحميل… {0}%", (prog * 100).toInt()), color = HP.Muted, fontSize = 12.sp)
        }
    }
}

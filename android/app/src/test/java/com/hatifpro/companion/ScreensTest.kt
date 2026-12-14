package com.hatifpro.companion

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import android.graphics.Canvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hatifpro.companion.data.Balance
import com.hatifpro.companion.ui.AppTopBar
import com.hatifpro.companion.ui.Card
import com.hatifpro.companion.ui.DebtRow
import com.hatifpro.companion.ui.HP
import com.hatifpro.companion.ui.HatifTheme
import com.hatifpro.companion.ui.LocalPageBar
import com.hatifpro.companion.ui.PageBar
import com.hatifpro.companion.ui.Segmented
import com.hatifpro.companion.ui.SubPageBar
import com.hatifpro.companion.ui.UiPrefs
import com.hatifpro.companion.ui.money
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Pictures of screens drawn with made-up sample data, to look at a design change without a
 * phone. Runs only with -Pscreens (see app/build.gradle.kts); the PNGs go to build/screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val shop = "MY SHOP"
    private val cur = "DZD"
    private val people = listOf(
        Balance("1", "KARIM BENALI", "0550 11 22 33", 46550.0),
        Balance("2", "SAMIR HADDAD", "", 41550.0),
        Balance("3", "YOUCEF MANSOURI", "0661 44 55 66", 21050.0),
        Balance("4", "NADIA CHERIF", "0770 12 34 56", 9800.0),
        Balance("5", "ريان بوزيد", "0698 76 54 32", 5200.0),
        Balance("6", "AMINE LARBI", "0555 98 76 54", 2500.0),
        Balance("7", "FARID SAIDI", "0662 00 11 22", 1200.0),
        Balance("8", "SOFIANE MEZIANE", "0771 33 44 55", 0.0),
        Balance("9", "LINA AMRANI", "0559 66 77 88", -1500.0),
    )

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        UiPrefs.systemDark = dark
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { HatifTheme { content() } }
        }
        rule.waitForIdle()
        val dir = File(System.getProperty("screens.dir") ?: "build/screens").apply { mkdirs() }
        // Drawn straight from the window's view (PixelCopy never answers under Robolectric).
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun Frame(title: String, tab: Int, sub: String? = null, content: @Composable () -> Unit) {
        val bar = remember { PageBar() }
        CompositionLocalProvider(LocalPageBar provides bar) {
            Scaffold(
                topBar = { AppTopBar(bar, title, shop, {}, {}) },
                bottomBar = {
                    NavigationBar(containerColor = HP.Surface) {
                        listOf(
                            "الرئيسية" to Icons.Filled.SpaceDashboard, "البيع" to Icons.Filled.PointOfSale,
                            "الصيانة" to Icons.Filled.Build, "المخزون" to Icons.Filled.Inventory2,
                            "الديون" to Icons.Filled.AccountBalanceWallet,
                        ).forEachIndexed { i, (t, ic) ->
                            NavigationBarItem(selected = i == tab, onClick = {}, icon = { Icon(ic, null) }, label = { Text(t) })
                        }
                    }
                },
                containerColor = HP.Bg,
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    if (sub != null) SubPageBar(sub, onBack = {})
                    content()
                }
            }
        }
    }

    @Composable
    private fun Debts() = Frame("الديون", 4) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Segmented(
                    listOf(
                        Triple("customer", "ديون الزبائن (لنا)", HP.Primary to HP.Primary50),
                        Triple("supplier", "ديون الموردين (علينا)", HP.Primary to HP.Primary50),
                    ),
                    selected = "customer", onSelect = {},
                )
            }
            OutlinedTextField(
                "", {}, singleLine = true, placeholder = { Text("بحث بالاسم أو الهاتف") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
            LazyColumn(
                Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("دفعة" to Icons.Filled.Payments, "كشف حساب" to Icons.AutoMirrored.Filled.ReceiptLong, "زبون" to Icons.Filled.PersonAdd)
                            .forEach { (t, ic) ->
                                OutlinedButton(onClick = {}, modifier = Modifier.weight(1f)) {
                                    Icon(ic, null); Spacer(Modifier.width(6.dp)); Text(t, maxLines = 1)
                                }
                            }
                    }
                }
                item {
                    Card {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المجموع (${people.size})", fontWeight = FontWeight.Bold)
                            Text(money(people.sumOf { it.balance.coerceAtLeast(0.0) }, cur), fontWeight = FontWeight.Bold, color = HP.Danger)
                        }
                    }
                }
                items(people) { b -> DebtRow(b, cur, onCall = {}, onWa = {}, onOpen = {}) }
            }
        }
    }

    @Test fun debts() = shot("1-debts") { Debts() }

    @Test fun debtsDark() = shot("2-debts-dark", dark = true) { Debts() }

    @Test fun innerPage() = shot("3-inner-page") {
        Frame("البيع", 1, sub = "سجل المبيعات") {
            Column(Modifier.padding(12.dp)) { Text("…", color = HP.Muted) }
        }
    }
}

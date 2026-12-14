package com.hatifpro.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * The single top bar of the app. A page opened inside a tab (sales history, workers, a
 * statement…) puts its title and back arrow here with [SubPageBar] instead of drawing a
 * second bar of its own.
 */
class PageBar {
    internal var owner by mutableStateOf<Any?>(null)
    internal var title by mutableStateOf("")
    internal var subtitle by mutableStateOf<String?>(null)
    internal var onBack by mutableStateOf<(() -> Unit)?>(null)
    internal var actions by mutableStateOf<(@Composable RowScope.() -> Unit)?>(null)
}

val LocalPageBar = staticCompositionLocalOf { PageBar() }

/** Shows [title] and a back arrow in the top bar while this page is on screen. */
@Composable
fun SubPageBar(
    title: String, subtitle: String? = null, onBack: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val bar = LocalPageBar.current
    val token = remember { Any() }
    // The callers pass new lambdas on every recomposition: hand the bar stable wrappers that
    // read the latest ones, or writing them into the bar would recompose the page forever.
    val back by rememberUpdatedState(onBack)
    val acts by rememberUpdatedState(actions)
    val stableBack = remember { { back() } }
    val stableActs = remember { val f: @Composable RowScope.() -> Unit = { acts?.invoke(this) }; f }
    val hasActs = actions != null
    SideEffect {
        bar.owner = token
        bar.title = title
        bar.subtitle = subtitle
        bar.onBack = stableBack
        bar.actions = if (hasActs) stableActs else null
    }
    DisposableEffect(bar) {
        onDispose {
            if (bar.owner === token) {
                bar.owner = null; bar.onBack = null; bar.actions = null; bar.subtitle = null
            }
        }
    }
}

private val SubColor = Color(0xFF93C5FD)

/** Main pages: page name, with the shop name small under it. Inner pages: back arrow and their title. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(bar: PageBar, pageTitle: String, shopName: String, onSettings: () -> Unit, onLogout: () -> Unit) {
    val back = bar.onBack
    TopAppBar(
        navigationIcon = {
            if (back != null) IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("رجوع"), tint = Color.White)
            }
        },
        title = {
            Column {
                Text(
                    if (back != null) bar.title else pageTitle,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val sub = if (back != null) bar.subtitle ?: shopName else shopName
                if (sub.isNotBlank()) Text(
                    sub, fontSize = 11.sp, color = SubColor, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            val extra = bar.actions
            if (back != null) { extra?.invoke(this) } else {
                IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, tr("الإعدادات"), tint = Color.White) }
                IconButton(onClick = onLogout) { Icon(Icons.AutoMirrored.Filled.Logout, tr("خروج"), tint = Color.White) }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = HP.Side, titleContentColor = Color.White),
    )
}

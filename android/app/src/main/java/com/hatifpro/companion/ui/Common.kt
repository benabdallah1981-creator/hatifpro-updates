package com.hatifpro.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.filled.Watch
import com.hatifpro.companion.data.Product
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException

/** Result of a one-shot load, with a reload counter. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val error: Throwable) : Load<Nothing>
}

class Loader<T>(val state: Load<T>, val reload: () -> Unit, val refreshing: Boolean)

/**
 * Loads [block] on first composition and whenever [keys] change or reload() is called.
 * [initial] (the copy kept on the phone) is shown at once while the fresh data loads.
 */
@Composable
fun <T> rememberLoad(vararg keys: Any?, onAuthLost: () -> Unit = {}, initial: (() -> T?)? = null, block: suspend () -> T): Loader<T> {
    var tick by remember { mutableIntStateOf(0) }
    var state by remember(*keys) {
        mutableStateOf<Load<T>>(runCatching { initial?.invoke() }.getOrNull()?.let { Load.Ok(it) } ?: Load.Loading)
    }
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(tick, *keys) {
        refreshing = true
        state = try {
            Load.Ok(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.message == "SESSION_EXPIRED") onAuthLost()
            if (state is Load.Ok) state else Load.Err(e)
        }
        refreshing = false
    }
    return Loader(state, { tick++ }, refreshing)
}

@Composable
fun <T> LoadView(l: Loader<T>, content: @Composable (T) -> Unit) {
    when (val s = l.state) {
        is Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is Load.Err -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(errorText(s.error), color = HP.Danger, textAlign = TextAlign.Center)
            Button(onClick = l.reload, modifier = Modifier.padding(top = 12.dp)) { Text(tr("إعادة المحاولة")) }
        }
        is Load.Ok -> content(s.value)
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color) {
    Text(
        text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .background(HP.Surface, RoundedCornerShape(12.dp))
            .border(1.dp, HP.Border, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) { content() }
}

@Composable
fun KV(label: String, value: String, ltr: Boolean = false) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = HP.Muted, fontSize = 13.sp)
        Text(
            if (ltr) "⁦$value⁩" else bidi(value),
            fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.padding(start = 12.dp), textAlign = TextAlign.End,
        )
    }
}

/** Empty list placeholder: a soft round icon above the message. */
@Composable
fun EmptyState(text: String, icon: ImageVector = Icons.Outlined.Inbox) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(76.dp).background(HP.Primary50, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = HP.Primary, modifier = Modifier.size(38.dp))
        }
        Text(text, color = HP.Muted, textAlign = TextAlign.Center, fontSize = 15.sp)
    }
}

/** Round badge with the first letter of a name. */
@Composable
fun Avatar(name: String, fg: Color, bg: Color, size: Int = 40) {
    val letter = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(Modifier.size(size.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        Text(letter, color = fg, fontWeight = FontWeight.Bold, fontSize = (size * 0.42).sp)
    }
}

/** One selectable box of a [Segmented] row or [MethodPicker] grid. */
@Composable
private fun Choice(text: String, selected: Boolean, fg: Color, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .heightIn(min = 46.dp)
            .clip(shape)
            .background(if (selected) bg else HP.Surface)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) fg else HP.Border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (selected) fg else HP.Text, textAlign = TextAlign.Center, maxLines = 2,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp,
        )
    }
}

/** Equal-width options on one line; each option has its own colour when selected. */
@Composable
fun Segmented(options: List<Triple<String, String, Pair<Color, Color>>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label, colors) ->
            Choice(label, selected == key, colors.first, colors.second, Modifier.weight(1f)) { onSelect(key) }
        }
    }
}

/** Payment methods as an even 2 × 2 grid (same keys as the desktop). */
@Composable
fun MethodPicker(method: String, onChange: (String) -> Unit) {
    val all = listOf("cash" to tr("نقدًا"), "ccp" to tr("CCP / بريدي موب"), "card" to tr("بطاقة"), "transfer" to tr("تحويل بنكي"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (k, t) -> Choice(t, method == k, HP.Primary, HP.Primary50, Modifier.weight(1f)) { onChange(k) } }
            }
        }
    }
}

/** Large centred amount input, like a payment terminal, with the currency beside the number. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: String, currency: String, modifier: Modifier = Modifier, color: Color = HP.Text) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) }, singleLine = true,
        textStyle = LocalTextStyle.current.copy(
            fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            textDirection = TextDirection.Ltr, color = color,
        ),
        suffix = { Text(currency, color = HP.Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Filled main action of a dialog (Save / Confirm), coloured by meaning. */
@Composable
fun ActionButton(text: String, color: Color, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    // Dark mode uses light accents, so the label is dark there.
    val onColor = if (UiPrefs.dark) Color(0xFF0B1220) else Color.White
    Button(
        onClick = onClick, enabled = enabled && !busy,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = onColor),
        shape = RoundedCornerShape(10.dp),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = onColor, strokeWidth = 2.dp)
        else Text(text, fontWeight = FontWeight.Bold)
    }
}

/** Symbol for a product, guessed from its category / name (Arabic, French or English words). */
fun productIcon(p: Product): ImageVector {
    if (p.isService) return Icons.Filled.Build
    val t = (p.category + " " + p.name).lowercase()
    fun has(vararg w: String) = w.any { t.contains(it) }
    return when {
        has("بطاري", "battery", "batterie") -> Icons.Filled.BatteryChargingFull
        has("شاحن", "charger", "chargeur", "adaptateur") -> Icons.Filled.Power
        has("كابل", "cable", "câble", "usb", "type-c", "lightning") -> Icons.Filled.Cable
        has("سماع", "كيتمان", "écouteur", "ecouteur", "casque", "headphone", "earphone", "airpods", "buds") -> Icons.Filled.Headphones
        has("ذاكر", "carte mémoire", "memory", "sd ", "flash", "clé usb", "cle usb") -> Icons.Filled.SdCard
        has("ساع", "montre", "watch") -> Icons.Filled.Watch
        has("شاش", "écran", "ecran", "screen", "lcd", "afficheur", "vitre", "verre", "glass", "زجاج") -> Icons.Filled.StayCurrentPortrait
        has("غلاف", "كوك", "coque", "housse", "case", "cover", "étui", "etui") -> Icons.Filled.Shield
        has("مكبر", "speaker", "enceinte", "haut-parleur") -> Icons.Filled.Speaker
        else -> Icons.Filled.Smartphone
    }
}

/** Product symbol in a soft round badge, for lists. */
@Composable
fun ProductBadge(p: Product, size: Int = 40) {
    Box(Modifier.size(size.dp).background(HP.Primary50, CircleShape), contentAlignment = Alignment.Center) {
        Icon(productIcon(p), null, tint = HP.Primary, modifier = Modifier.size((size * 0.55).dp))
    }
}

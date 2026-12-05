package com.hatifpro.companion.data

/*
 * Logic with no Android dependency, kept here so the unit tests (app/src/test) can check it
 * on every build.
 */

/** Same normalisation as the desktop's App.waPhone (Algerian numbers → 213…); "" when unusable. */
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

/** Last 9 digits of a phone number, so 0661…, +213661… and 213661… compare equal. */
fun phoneKey(p: String): String = p.filter { it.isDigit() }.takeLast(9)

/** Next free automatic product code "P0001", like the desktop's nextCodes(). */
fun nextSku(skus: List<String>): String {
    val max = skus.mapNotNull { Regex("^P(\\d+)$", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.toLongOrNull() }.maxOrNull() ?: 0
    return "P" + (max + 1).toString().padStart(4, '0')
}

/** PostgREST returns e.g. 2026-12-03T10:00:00.123456+00:00 — make it Instant-parseable. */
fun normalizeIso(s: String): String {
    var t = s.trim().replace(' ', 'T')
    if (Regex("[+-]\\d\\d$").containsMatchIn(t)) t += ":00"
    if (!t.endsWith("Z") && !Regex("[+-]\\d\\d:\\d\\d$").containsMatchIn(t)) t += "Z"
    return t
}

/** Same products with the same quantities (duplicate-sale detection). */
fun sameItems(got: Map<String, Double>, want: Map<String, Double>): Boolean =
    got.keys == want.keys && got.all { (k, v) -> Math.abs(v - (want[k] ?: 0.0)) < 0.001 }

/** True if the invoice is unchanged between the two readings (edit/delete conflict check). */
fun sameSale(a: SaleFull, b: SaleFull): Boolean {
    fun close(x: Double, y: Double) = Math.abs(x - y) < 0.005
    val sa = a.sale; val sb = b.sale
    if (sa.customerId != sb.customerId || sa.method != sb.method) return false
    if (!close(sa.total, sb.total) || !close(sa.paid, sb.paid) || !close(sa.discount, sb.discount)) return false
    fun key(l: List<SaleLine>) = l.map { "${it.productId}|${it.name}|${it.qty}|${"%.2f".format(java.util.Locale.US, it.unitPrice)}" }.sorted()
    return key(a.lines) == key(b.lines)
}

/** True if someone changed the product since it was opened (stock changes alone do not count). */
fun productChanged(before: Product, now: Product): Boolean = now.copy(qty = 0.0) != before.copy(qty = 0.0)

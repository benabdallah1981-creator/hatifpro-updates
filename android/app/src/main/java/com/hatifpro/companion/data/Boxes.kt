package com.hatifpro.companion.data

import org.json.JSONObject

/*
 * Storage boxes of the desktop v1.16.5 (table product_boxes: product_id, box, qty, pos).
 * Read only on the phone: the desktop places and moves the pieces, and the server takes
 * the sold pieces out of the boxes in pos order.
 */

data class BoxRow(val box: String, val qty: Double, val pos: Double)

/** Pieces to take from one box for a sale, and what stays in it. */
data class BoxPick(val box: String, val qty: Double, val rest: Double)

/** One box and what is in it, for the boxes browser. */
data class BoxContent(val box: String, val items: List<Pair<String, Double>>) {
    val pieces: Double get() = items.sumOf { it.second }
}

/** Natural order of box names, as the desktop: 2 before 10, letters after. */
val boxNameOrder: Comparator<String> = Comparator { a, b ->
    val ra = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
    val rb = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(ra.size, rb.size)) {
        val x = ra[i]; val y = rb[i]
        val nx = x.toBigIntegerOrNull(); val ny = y.toBigIntegerOrNull()
        val c = if (nx != null && ny != null) nx.compareTo(ny) else x.compareTo(y)
        if (c != 0) return@Comparator c
    }
    ra.size - rb.size
}

/** The boxes that hold pieces, in the order they are emptied. */
fun boxesWithStock(rows: List<BoxRow>?): List<BoxRow> = rows.orEmpty().filter { it.qty > 0 }.sortedBy { it.pos }

/** Same as App.boxTake on the desktop: n pieces taken from the boxes in pos order. */
fun boxTake(rows: List<BoxRow>?, n: Double): List<BoxPick> {
    var left = Math.floor(n).coerceAtLeast(0.0)
    val out = mutableListOf<BoxPick>()
    for (r in rows.orEmpty().sortedBy { it.pos }) {
        if (left <= 0) break
        val take = minOf(r.qty, left)
        if (take <= 0) continue
        out += BoxPick(r.box, take, r.qty - take)
        left -= take
    }
    return out
}

/** Boxes with their products (product id → qty), boxes in natural order, empty ones left out. */
fun boxContents(all: Map<String, List<BoxRow>>): List<BoxContent> {
    val byBox = mutableMapOf<String, MutableList<Pair<String, Double>>>()
    all.forEach { (pid, rows) -> rows.filter { it.qty > 0 }.forEach { byBox.getOrPut(it.box) { mutableListOf() } += pid to it.qty } }
    return byBox.entries.sortedWith(compareBy(boxNameOrder) { it.key }).map { BoxContent(it.key, it.value) }
}

private fun JSONObject.toBox() = BoxRow(
    if (isNull("box")) "" else optString("box", "").trim(),
    if (isNull("qty")) 0.0 else optString("qty").toDoubleOrNull() ?: 0.0,
    if (isNull("pos")) 0.0 else optString("pos").toDoubleOrNull() ?: 0.0,
)

private fun group(rows: List<JSONObject>): Map<String, List<BoxRow>> =
    rows.filter { !it.isNull("product_id") && it.optString("box").isNotBlank() }
        .groupBy { it.optString("product_id") }
        .mapValues { e -> e.value.map { it.toBox() }.sortedBy { it.pos } }

private const val BOXES_Q = "select=product_id,box,qty,pos"

fun Repo.cachedBoxes(): Map<String, List<BoxRow>> = sb.cached("product_boxes", BOXES_Q)?.let { group(it) } ?: emptyMap()

/** Boxes of every product; an older desktop without boxes (or any error) gives none, so the screens show the location. */
suspend fun Repo.boxes(): Map<String, List<BoxRow>> =
    try { group(sb.selectCached("product_boxes", BOXES_Q)) } catch (e: ApiException) {
        if (e.message == "SESSION_EXPIRED") throw e
        cachedBoxes()
    }

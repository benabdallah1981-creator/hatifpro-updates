package com.hatifpro.companion.ui

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristic
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.hatifpro.companion.data.SaleLines
import com.hatifpro.companion.data.Shop
import com.hatifpro.companion.data.StmtRow
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the statement screen is showing, so the PDF matches it exactly. */
data class StatementView(
    val customerName: String,
    val customerPhone: String,
    val periodLabel: String,
    val opening: Double?,          // null when the period is "all"
    val rows: List<StmtRow>,
    val balance: Double,
    val endBalance: Double? = null, // set when the period ends before today
    val saleLines: Map<String, SaleLines> = emptyMap(), // filled just before building the PDF
)

/**
 * A4 statement drawn with android.graphics.pdf (no library). Text goes through StaticLayout so
 * Arabic is shaped and laid out right-to-left; amounts are drawn as left-to-right runs.
 */
object StatementPdf {
    private const val W = 595
    private const val H = 842
    private const val M = 36f

    private val num = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US).apply { groupingSeparator = ' ' })
    private fun amt(v: Double) = num.format(v)

    // Table columns, from the right edge (RTL): date, label, debit, credit, balance.
    private val colW = floatArrayOf(64f, 223f, 70f, 70f, 96f)
    private val headers = listOf("التاريخ", "البيان", "مدين", "دائن", "الرصيد")

    fun shareFile(ctx: Context, file: File, customerName: String) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف حساب $customerName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "مشاركة كشف الحساب"))
    }

    fun build(ctx: Context, shop: Shop, v: StatementView, dateOf: (String) -> String): File {
        val doc = PdfDocument()
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f; color = 0xFF0F172A.toInt() }
        val bold = TextPaint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val muted = TextPaint(text).apply { color = 0xFF475569.toInt(); textSize = 8.5f }
        val line = Paint().apply { color = 0xFFD5DDE8.toInt(); strokeWidth = 0.6f }
        val headBg = Paint().apply { color = 0xFFEFF6FF.toInt() }
        val zebra = Paint().apply { color = 0xFFF8FAFC.toInt() }
        val pageNum = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF475569.toInt(); textSize = 8.5f; textAlign = Paint.Align.CENTER }

        var pageNo = 0
        lateinit var page: PdfDocument.Page
        lateinit var c: Canvas
        var y = 0f

        fun drawText(s: String, x: Float, top: Float, width: Float, p: TextPaint, align: Layout.Alignment,
                     dir: TextDirectionHeuristic = TextDirectionHeuristics.RTL, maxLines: Int = 3): Float {
            val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width.toInt().coerceAtLeast(1))
                .setAlignment(align).setTextDirection(dir).setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            c.save(); c.translate(x, top); l.draw(c); c.restore()
            return l.height.toFloat()
        }

        fun tableHeader() {
            val h = 20f
            c.drawRect(M, y, W - M, y + h, headBg)
            var right = W - M
            headers.forEachIndexed { i, t ->
                drawText(t, right - colW[i] + 3, y + 5, colW[i] - 6, bold, Layout.Alignment.ALIGN_NORMAL)
                right -= colW[i]
            }
            y += h
            c.drawLine(M, y, W - M, y, line)
        }

        fun newPage() {
            if (pageNo > 0) doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            c = page.canvas
            y = M
            if (pageNo == 1) {
                val big = TextPaint(bold).apply { textSize = 16f }
                y += drawText(shop.name, M, y, W - 2 * M, big, Layout.Alignment.ALIGN_NORMAL)
                if (shop.phone.isNotBlank()) y += drawText(shop.phone, M, y + 2, W - 2 * M, muted, Layout.Alignment.ALIGN_NORMAL, TextDirectionHeuristics.RTL)
                y += 10
                val title = TextPaint(bold).apply { textSize = 14f; color = 0xFF2563EB.toInt() }
                y += drawText("كشف الحساب", M, y, W - 2 * M, title, Layout.Alignment.ALIGN_CENTER)
                y += 8
                val info = buildString {
                    append("الزبون: ").append(v.customerName)
                    if (v.customerPhone.isNotBlank()) append("   •   الهاتف: ⁦").append(v.customerPhone).append("⁩")
                    append("\nالفترة: ").append(v.periodLabel)
                    append("   •   المبالغ بـ ").append(shop.currency)
                    append("\nتاريخ الإصدار: \u2066").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))).append("\u2069")
                }
                y += drawText(info, M, y, W - 2 * M, text, Layout.Alignment.ALIGN_NORMAL, maxLines = 4)
                y += 12
            } else {
                y += drawText("كشف حساب ${v.customerName} (تابع)", M, y, W - 2 * M, muted, Layout.Alignment.ALIGN_NORMAL)
                y += 6
            }
            tableHeader()
        }

        fun row(date: String, label: String, debit: String, credit: String, bal: String, shade: Boolean, emphasis: Boolean = false) {
            val p = if (emphasis) bold else text
            // measure the label height first
            val labelLayout = StaticLayout.Builder.obtain(label, 0, label.length, p, (colW[1] - 6).toInt())
                .setTextDirection(TextDirectionHeuristics.RTL).setMaxLines(3)
                .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            val h = maxOf(18f, labelLayout.height + 8f)
            if (y + h > H - M - 20) {
                c.drawText("صفحة $pageNo", W / 2f, H - M / 2, pageNum)
                newPage()
            }
            if (shade) c.drawRect(M, y, W - M, y + h, zebra)
            var right = W - M
            val cells = listOf(date, label, debit, credit, bal)
            cells.forEachIndexed { i, s ->
                val isNum = i >= 2 || i == 0
                drawText(
                    s, right - colW[i] + 3, y + 4, colW[i] - 6, p,
                    if (isNum) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL,
                    if (isNum) TextDirectionHeuristics.LTR else TextDirectionHeuristics.RTL,
                )
                right -= colW[i]
            }
            y += h
            c.drawLine(M, y, W - M, y, line)
        }

        val small = TextPaint(muted).apply { textSize = 8f }

        /** Indented grey line under a sale, inside the label column. */
        fun subRow(s: String) {
            val w = (colW[1] - 14).toInt()
            val lay = StaticLayout.Builder.obtain(s, 0, s.length, small, w)
                .setTextDirection(TextDirectionHeuristics.RTL).setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            val h = lay.height + 3f
            if (y + h > H - M - 20) {
                c.drawText("صفحة $pageNo", W / 2f, H - M / 2, pageNum)
                newPage()
            }
            val x = W - M - colW[0] - colW[1] + 3
            c.save(); c.translate(x, y + 1); lay.draw(c); c.restore()
            y += h
        }

        newPage()
        if (v.opening != null) row("", "الرصيد السابق", "", "", amt(v.opening), shade = false, emphasis = true)
        v.rows.forEachIndexed { i, r ->
            row(
                dateOf(r.date), r.label,
                if (r.debit > 0) amt(r.debit) else "",
                if (r.credit > 0) amt(r.credit) else "",
                amt(r.running), shade = i % 2 == 1,
            )
            r.saleId?.let { v.saleLines[it] }?.let { sl ->
                sl.items.forEach { it2 ->
                    subRow("• ${it2.name}   \u2066${amt(it2.qty)} × ${amt(it2.unitPrice)} = ${amt(it2.qty * it2.unitPrice)}\u2069")
                }
                if (sl.discount > 0.009) subRow("• تخفيض: \u2066−${amt(sl.discount)}\u2069")
                if (sl.items.isNotEmpty() || sl.discount > 0.009) {
                    y += 2
                    c.drawLine(M, y, W - M, y, line)
                }
            }
        }
        val totalDebit = v.rows.sumOf { it.debit }
        val totalCredit = v.rows.sumOf { it.credit }
        row("", "المجموع", amt(totalDebit), amt(totalCredit), "", shade = false, emphasis = true)
        y += 10
        if (y + 60 > H - M - 20) newPage()
        if (v.endBalance != null) {
            y += drawText("الرصيد في نهاية الفترة: \u2066${amt(v.endBalance)} ${shop.currency}\u2069", M, y, W - 2 * M, bold, Layout.Alignment.ALIGN_NORMAL)
            y += 6
        }
        val balPaint = TextPaint(bold).apply { textSize = 13f; color = if (v.balance > 0.009) 0xFFDC2626.toInt() else 0xFF16A34A.toInt() }
        val balText = when {
            v.balance > 0.009 -> "الرصيد: ⁦${amt(v.balance)} ${shop.currency}⁩ (مدين لنا)"
            v.balance < -0.009 -> "الرصيد: ⁦${amt(-v.balance)} ${shop.currency}⁩ (رصيد لصالح الزبون)"
            else -> "الرصيد: 0 — الحساب مسوّى"
        }
        drawText(balText, M, y, W - 2 * M, balPaint, Layout.Alignment.ALIGN_NORMAL)
        c.drawText("صفحة $pageNo", W / 2f, H - M / 2, pageNum)
        doc.finishPage(page)

        val dir = File(ctx.cacheDir, "statements").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // keep only the latest
        val safe = v.customerName.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').ifBlank { "client" }
        val file = File(dir, "kachf_${safe}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }
}

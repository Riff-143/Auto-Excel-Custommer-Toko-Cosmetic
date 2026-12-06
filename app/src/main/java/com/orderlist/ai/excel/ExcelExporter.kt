package com.orderlist.ai.excel

import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.FlatItem
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.flatItems
import org.dhatim.fastexcel.BorderSide
import org.dhatim.fastexcel.BorderStyle
import org.dhatim.fastexcel.PaperSize
import org.dhatim.fastexcel.Workbook
import org.dhatim.fastexcel.Worksheet
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Optional information printed in the header of the workbook. */
data class ExcelMeta(
    val generatedAt: Long = System.currentTimeMillis(),
    val appVersion: String = "1.0.0",
    val timeZone: TimeZone = TimeZone.getDefault(),
)

/**
 * Builds the customer shopping-list workbook.
 *
 * The layout copies the shop's own recap file (`Rekap_Belanja_Okta_Cideng_Rapi.xlsx`):
 *
 * ```
 * A1:D1  CUSTOMER HELNI MAJALENGKA          (navy band)
 * A2     DAFTAR KEBUTUHAN BELANJA            (navy text, centred)
 * A3     Tanggal 05 Des 2025 · 3 model ...   (small grey)
 * A4:D4  TOTAL KESELURUHAN: 11 Pasang        (soft green band)
 * A6:D6  SANDAL CROSS 7 CM                   (navy band)
 * A7:C7  WARNA: BLUE          |  D7 Total: 2 (rose band)
 * A8:D8  No | Size | Qty | Keterangan        (blue header)
 * A9:D9  1  | 36-37 | 1  |                   (light row)
 * ...
 *        RINGKASAN TOTAL PER MODEL           (navy band)
 *        No | Model | Total Qty | Unit       (blue header)
 *        TOTAL KESELURUHAN | 11 | Pasang     (green band)
 * ```
 * plus a "PERLU DIPERIKSA" sheet when some line still needs a human decision.
 */
class ExcelExporter {

    fun exportToStream(analysis: OrderAnalysis, out: OutputStream, meta: ExcelMeta = ExcelMeta()) {
        val workbook = Workbook(out, "ORDERLIST AI", "1.0")
        try {
            writeOrderSheet(workbook, analysis, meta)
            val reviewRows = buildReviewRows(analysis)
            if (reviewRows.isNotEmpty()) writeReviewSheet(workbook, analysis, reviewRows, meta)
            workbook.finish()
        } finally {
            workbook.close()
        }
    }

    fun exportToBytes(analysis: OrderAnalysis, meta: ExcelMeta = ExcelMeta()): ByteArray {
        val buffer = ByteArrayOutputStream()
        exportToStream(analysis, buffer, meta)
        return buffer.toByteArray()
    }

    // ---------------------------------------------------------------- main sheet

    private fun writeOrderSheet(workbook: Workbook, analysis: OrderAnalysis, meta: ExcelMeta) {
        val ws = workbook.newWorksheet(SHEET_NAME)
        ws.hideGridLines()
        ws.width(0, 9.0)
        ws.width(1, 26.0)
        ws.width(2, 12.0)
        ws.width(3, 30.0)

        var row = 0

        // 1. customer band
        val customer = analysis.customerName.ifBlank { "TANPA NAMA CUSTOMER" }
        ws.value(row, 0, "CUSTOMER $customer")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.TITLE_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.NAVY)
            .horizontalAlignment("center").verticalAlignment("center").wrapText(true).set()
        ws.rowHeight(row, 30.0)
        row++

        // 2. shopping list title
        ws.value(row, 0, "DAFTAR KEBUTUHAN BELANJA")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BAND_SIZE)
            .fontColor(ExcelTheme.NAVY)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 24.0)
        row++

        // 3. compact meta line
        ws.value(row, 0, metaLine(analysis, meta))
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED)
            .horizontalAlignment("center").verticalAlignment("center").wrapText(true).set()
        ws.rowHeight(row, 18.0)
        row++

        // 4. grand total right at the top, exactly like the shop recap
        ws.value(row, 0, "TOTAL KESELURUHAN: ${analysis.totalQty} $UNIT")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(13)
            .fontColor(ExcelTheme.TOTAL_TEXT).fillColor(ExcelTheme.TOTAL_BG)
            .horizontalAlignment("center").verticalAlignment("center")
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.TOTAL_TEXT).set()
        ws.rowHeight(row, 27.0)
        row++

        // 5. warning when the numbers are not final yet
        analysis.totalsWarning?.let { warning ->
            ws.value(row, 0, "PERHATIAN: $warning")
            ws.range(row, 0, row, 3).merge()
            ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                .bold().fontColor(ExcelTheme.WARNING_TEXT).fillColor(ExcelTheme.WARNING)
                .horizontalAlignment("left").verticalAlignment("center").wrapText(true).set()
            ws.rowHeight(row, 32.0)
            row++
        }

        row++ // spacer

        // 6. one block per model: model band, then a table per colour
        analysis.models.forEach { model ->
            val placeholderModel = model.name == "TANPA MODEL"
            ws.value(row, 0, model.name)
            ws.range(row, 0, row, 3).merge()
            ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BAND_SIZE)
                .fontColor(if (placeholderModel) ExcelTheme.WARNING_TEXT else ExcelTheme.WHITE)
                .fillColor(if (placeholderModel) ExcelTheme.WARNING else ExcelTheme.NAVY)
                .horizontalAlignment("left").verticalAlignment("center").wrapText(true).set()
            ws.rowHeight(row, if (model.name.length > 30) 32.0 else 24.0)
            row++

            model.colors.forEach { color ->
                row = writeColorBlock(ws, row, color)
                row++ // blank line between colour blocks
            }
        }

        // 7. summary section, at the bottom like the reference file
        row++
        ws.value(row, 0, "RINGKASAN TOTAL PER MODEL")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BAND_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.NAVY)
            .horizontalAlignment("left").verticalAlignment("center").set()
        ws.rowHeight(row, 24.0)
        row++

        listOf("No", "Model", "Total Qty", "Unit").forEachIndexed { column, title ->
            tableHeader(ws, row, column, title)
        }
        row++

        analysis.models.forEachIndexed { index, model ->
            ws.value(row, 0, index + 1)
            ws.value(row, 1, model.name)
            ws.value(row, 2, model.totalQty)
            ws.value(row, 3, UNIT)
            (0..3).forEach { column -> dataCell(ws, row, column, alignLeft = column == 1) }
            row++
        }

        // total of the summary block (numeric, so it stays correct in every viewer)
        ws.value(row, 0, "")
        ws.value(row, 1, "TOTAL KESELURUHAN")
        ws.value(row, 2, analysis.totalQty)
        ws.value(row, 3, UNIT)
        (0..3).forEach { column -> totalCell(ws, row, column, alignLeft = column == 1) }
        ws.rowHeight(row, 22.0)
        row++

        // 8. footer
        row++
        ws.value(row, 0, "Dibuat dengan ORDERLIST AI v${meta.appVersion} · ${formatTimestamp(meta)}")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).horizontalAlignment("right").set()

        // 9. print setup: A4 portrait, one page wide, title block repeated
        ws.paperSize(PaperSize.A4_PAPER)
        ws.pageOrientation("portrait")
        ws.setFitToPage(true)
        ws.fitToWidth(1.toShort())
        ws.fitToHeight(0.toShort())
        ws.topMargin(0.6f)
        ws.bottomMargin(0.6f)
        ws.leftMargin(0.4f)
        ws.rightMargin(0.4f)
        ws.headerMargin(0.3f)
        ws.footerMargin(0.3f)
        ws.printInColor()
        ws.repeatRows(0, 3)
        ws.freezePane(0, 4)
    }

    /** Writes one colour block (`WARNA: …`, table header, items) and returns the next free row. */
    private fun writeColorBlock(ws: Worksheet, startRow: Int, color: ColorGroup): Int {
        var row = startRow
        val placeholder = color.name == "TANPA WARNA"
        val bandFill = if (placeholder) ExcelTheme.WARNING else ExcelTheme.COLOUR_BAND
        val bandText = if (placeholder) ExcelTheme.WARNING_TEXT else ExcelTheme.TEXT_DARK

        ws.value(row, 0, "WARNA: ${color.name}")
        ws.range(row, 0, row, 2).merge()
        ws.value(row, 3, "Total: ${color.totalQty}")
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
            .fontColor(bandText).fillColor(bandFill)
            .horizontalAlignment("left").verticalAlignment("center").set()
        ws.style(row, 3).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
            .fontColor(bandText).fillColor(bandFill)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 20.0)
        row++

        listOf("No", "Size", "Qty", "Keterangan").forEachIndexed { column, title ->
            tableHeader(ws, row, column, title)
        }
        row++

        color.items.forEachIndexed { index, item ->
            ws.value(row, 0, index + 1)
            writeSize(ws, row, item)
            if (item.qty != null) ws.value(row, 2, item.qty) else ws.value(row, 2, "-")
            buildItemNote(item).takeIf { it.isNotBlank() }?.let { note -> ws.value(row, 3, note) }
            (0..3).forEach { column -> dataCell(ws, row, column, review = item.needsReview) }
            row++
        }
        return row
    }

    /** `37` is written as a number (like the reference recap), `36-37` stays text. */
    private fun writeSize(ws: Worksheet, row: Int, item: OrderItem) {
        val size = item.size.trim()
        val numeric = size.isNotEmpty() && size.length <= 3 && size.all { it.isDigit() }
        if (numeric) {
            ws.value(row, 1, size.toInt())
        } else {
            ws.value(row, 1, size.ifBlank { "-" })
        }
    }

    // ---------------------------------------------------------------- review sheet

    private data class ReviewRow(
        val source: String,
        val reason: String,
        val model: String,
        val color: String,
        val size: String,
        val qty: String,
    )

    private fun buildReviewRows(analysis: OrderAnalysis): List<ReviewRow> {
        val rows = mutableListOf<ReviewRow>()
        analysis.activePending.forEach { pending ->
            rows += ReviewRow(
                source = pending.originalText,
                reason = pending.reason,
                model = pending.contextModel.orEmpty(),
                color = pending.contextColor.orEmpty(),
                size = pending.suggestedSize.orEmpty(),
                qty = pending.suggestedQty?.toString().orEmpty(),
            )
        }
        analysis.flatItems().forEach { flat ->
            if (flat.item.needsReview) {
                rows += ReviewRow(
                    source = flat.item.sourceLine.ifBlank { "${flat.item.size} = ${flat.item.qty ?: "?"}" },
                    reason = reviewReason(flat),
                    model = flat.model.name,
                    color = flat.color.name,
                    size = flat.item.size,
                    qty = flat.item.qty?.toString().orEmpty(),
                )
            }
        }
        return rows
    }

    private fun reviewReason(flat: FlatItem): String {
        val reasons = buildList {
            if (flat.item.qty == null || ItemFlag.QTY_UNKNOWN in flat.item.flags) add("Qty belum terbaca")
            if (flat.item.size.isBlank() || ItemFlag.SIZE_UNKNOWN in flat.item.flags) add("Ukuran belum terbaca")
            if (ItemFlag.CONFLICT in flat.item.flags) add("AI dan parser lokal berbeda")
            if (ItemFlag.TYPO_SUSPECTED in flat.item.flags) add("Kemungkinan typo warna")
            if (ItemFlag.NEW_MODEL in flat.item.flags) add("Model baru")
            if (ItemFlag.NEW_COLOR in flat.item.flags) add("Warna baru")
        }
        return reasons.ifEmpty { listOf("Perlu konfirmasi") }.joinToString(", ")
    }

    private fun writeReviewSheet(
        workbook: Workbook,
        analysis: OrderAnalysis,
        rows: List<ReviewRow>,
        meta: ExcelMeta,
    ) {
        val ws = workbook.newWorksheet(REVIEW_SHEET_NAME)
        ws.hideGridLines()
        ws.width(0, 6.0)
        ws.width(1, 46.0)
        ws.width(2, 32.0)
        ws.width(3, 28.0)
        ws.width(4, 18.0)

        var row = 0
        ws.value(row, 0, "DATA YANG PERLU DIPERIKSA")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.TITLE_SIZE)
            .fontColor(ExcelTheme.WARNING_TEXT).fillColor(ExcelTheme.WARNING)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 30.0)
        row++

        ws.value(
            row,
            0,
            "Baris di bawah berasal dari teks asli WhatsApp dan belum dipahami sepenuhnya. " +
                "Total pada sheet \"$SHEET_NAME\" dapat berubah setelah data ini dilengkapi.",
        )
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).wrapText(true).horizontalAlignment("left").set()
        ws.rowHeight(row, 32.0)
        row += 2

        val headerRow = row
        listOf("No", "Teks Asli", "Alasan", "Model", "Warna").forEachIndexed { column, title ->
            tableHeader(ws, row, column, title)
        }
        row++

        rows.forEachIndexed { index, item ->
            ws.value(row, 0, index + 1)
            ws.value(row, 1, item.source)
            ws.value(row, 2, item.reason)
            ws.value(row, 3, item.model)
            ws.value(row, 4, item.color)
            (0..4).forEach { column ->
                ws.style(row, column).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                    .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.ROW_TINT)
                    .horizontalAlignment(if (column == 0) "center" else "left")
                    .verticalAlignment("center").wrapText(column != 0)
                    .borderStyle(BorderSide.BOTTOM, BorderStyle.THIN)
                    .borderColor(BorderSide.BOTTOM, ExcelTheme.BORDER).set()
            }
            row++
        }

        row++
        ws.value(row, 0, "Dibuat dengan ORDERLIST AI v${meta.appVersion} · ${formatTimestamp(meta)}")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).horizontalAlignment("right").set()

        ws.paperSize(PaperSize.A4_PAPER)
        ws.pageOrientation("portrait")
        ws.setFitToPage(true)
        ws.fitToWidth(1.toShort())
        ws.fitToHeight(0.toShort())
        ws.topMargin(0.6f)
        ws.bottomMargin(0.6f)
        ws.leftMargin(0.4f)
        ws.rightMargin(0.4f)
        ws.printInColor()
        ws.repeatRows(headerRow, headerRow)
    }

    // ---------------------------------------------------------------- cell styles

    private fun tableHeader(ws: Worksheet, row: Int, column: Int, title: String) {
        ws.value(row, column, title)
        ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.TABLE_BLUE)
            .horizontalAlignment("center").verticalAlignment("center")
            .borderStyle(BorderSide.BOTTOM, BorderStyle.MEDIUM)
            .borderColor(BorderSide.BOTTOM, ExcelTheme.NAVY).set()
    }

    private fun dataCell(ws: Worksheet, row: Int, column: Int, alignLeft: Boolean = false, review: Boolean = false) {
        ws.style(row, column).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TEXT_DARK)
            .fillColor(if (review) ExcelTheme.REVIEW else ExcelTheme.ROW_TINT)
            .horizontalAlignment(if (alignLeft) "left" else "center")
            .verticalAlignment("center").wrapText(alignLeft)
            .borderStyle(BorderSide.BOTTOM, BorderStyle.THIN)
            .borderColor(BorderSide.BOTTOM, ExcelTheme.BORDER).set()
    }

    private fun totalCell(ws: Worksheet, row: Int, column: Int, alignLeft: Boolean = false) {
        ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TOTAL_TEXT).fillColor(ExcelTheme.TOTAL_BG)
            .horizontalAlignment(if (alignLeft) "left" else "center")
            .verticalAlignment("center")
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.TOTAL_TEXT).set()
    }

    // ---------------------------------------------------------------- helpers

    private fun metaLine(analysis: OrderAnalysis, meta: ExcelMeta): String = buildString {
        append("Tanggal ${formatDate(meta)}")
        append("  ·  ${analysis.engineName.ifBlank { "Parser lokal" }}")
        append("  ·  ${analysis.models.size} model")
        append("  ·  ${analysis.totalColors} warna")
        append("  ·  ${analysis.totalSizes} baris ukuran")
    }

    private fun buildItemNote(item: OrderItem): String {
        val notes = mutableListOf<String>()
        if (item.note.isNotBlank()) notes += item.note
        if (item.needsReview) notes += "[PERIKSA]"
        if (ItemFlag.NEW_MODEL in item.flags) notes += "model baru"
        if (ItemFlag.NEW_COLOR in item.flags) notes += "warna baru"
        return notes.distinct().joinToString(" · ")
    }

    private fun formatDate(meta: ExcelMeta): String = format(meta, "dd MMM yyyy")

    private fun formatTimestamp(meta: ExcelMeta): String = format(meta, "dd MMM yyyy HH:mm")

    private fun format(meta: ExcelMeta, pattern: String): String {
        val format = SimpleDateFormat(pattern, Locale.forLanguageTag("id-ID"))
        format.timeZone = meta.timeZone
        return format.format(Date(meta.generatedAt))
    }

    companion object {
        const val SHEET_NAME = "Rekap Belanja"
        const val REVIEW_SHEET_NAME = "Perlu Diperiksa"
        private const val UNIT = "Pasang"

        /** File name used in the share sheet / Downloads folder. */
        fun fileName(analysis: OrderAnalysis, meta: ExcelMeta = ExcelMeta()): String {
            val customer = analysis.customerName.ifBlank { "Tanpa Nama" }
                .replace(Regex("""[^A-Za-z0-9 _-]"""), "")
                .trim()
                .replace(Regex("""\s+"""), "-")
                .take(28)
                .ifBlank { "Customer" }
            val format = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
            format.timeZone = meta.timeZone
            return "Rekap-Belanja-${customer}-${format.format(Date(meta.generatedAt))}.xlsx"
        }
    }
}

package com.orderlist.ai.excel

import com.orderlist.ai.domain.model.FlatItem
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.flatItems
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
 * Layout (sheet "DAFTAR PESANAN"):
 * ```
 * ┌──────────────────────────────────────────┐
 * │ DAftar Kebutuhan Belanja (title band)    │
 * │ CUSTOMER | BUDI                          │
 * │ TANGGAL  | 05 Des 2025 · 12 pasang       │
 * ├──────────────────────────────────────────┤
 * │ MODEL  •  SANDAL CROSS 7 CM              │  <- model band
 * │ WARNA: BLUE                              │  <- colour band
 * │ No | Ukuran | Qty | Keterangan           │
 * │ 1  | 36-37  | 1   |                      │
 * │ Subtotal BLUE                    1       │
 * │ TOTAL MODEL — SANDAL CROSS 7 CM  9       │
 * └──────────────────────────────────────────┘
 * ```
 * plus a "RINGKASAN" sheet and, when needed, a "PERLU DIPERIKSA" sheet.
 */
class ExcelExporter {

    fun exportToStream(analysis: OrderAnalysis, out: OutputStream, meta: ExcelMeta = ExcelMeta()) {
        val workbook = Workbook(out, "ORDERLIST AI", "1.0")
        try {
            writeOrderSheet(workbook, analysis, meta)
            writeSummarySheet(workbook, analysis, meta)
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

    // ---------------------------------------------------------------- sheet 1

    private fun writeOrderSheet(workbook: Workbook, analysis: OrderAnalysis, meta: ExcelMeta) {
        val ws = workbook.newWorksheet("DAFTAR PESANAN")
        ws.width(0, 6.5)
        ws.width(1, 17.0)
        ws.width(2, 9.5)
        ws.width(3, 34.0)
        ws.hideGridLines()

        var row = 0

        // title
        ws.value(row, 0, "DAFTAR KEBUTUHAN BELANJA")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.TITLE_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 30.0)
        row++

        // customer + date block
        val customer = analysis.customerName.ifBlank { "Tanpa nama customer" }
        ws.value(row, 0, "CUSTOMER")
        ws.value(row, 1, customer)
        ws.range(row, 1, row, 3).merge()
        styleLabel(ws, row, 0)
        ws.range(row, 1, row, 3).style().bold().fontName(ExcelTheme.FONT)
            .fontSize(ExcelTheme.SUB_BAND_SIZE).fontColor(ExcelTheme.TEXT_DARK)
            .verticalAlignment("center").borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
        ws.rowHeight(row, 21.0)
        row++

        ws.value(row, 0, "TANGGAL")
        ws.value(row, 1, "${formatDate(meta)}  ·  ${analysis.totalModels_} model  ·  ${analysis.totalColors} warna")
        ws.range(row, 1, row, 3).merge()
        styleLabel(ws, row, 0)
        ws.range(row, 1, row, 3).style().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TEXT_DARK).verticalAlignment("center")
            .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
        ws.rowHeight(row, 19.0)
        row++

        ws.value(row, 0, "Sumber")
        val engineLine = buildString {
            append(analysis.engineName)
            if (analysis.totalQty > 0) append("  ·  ${analysis.totalQty} pasang")
            append("  ·  ${analysis.totalSizes} baris ukuran")
        }
        ws.value(row, 1, engineLine)
        ws.range(row, 1, row, 3).merge()
        styleLabel(ws, row, 0)
        ws.range(row, 1, row, 3).style().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).verticalAlignment("center")
            .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
        ws.rowHeight(row, 18.0)
        row++

        // warning banner when the data is not final
        analysis.totalsWarning?.let { warning ->
            ws.value(row, 0, "PERHATIAN: $warning")
            ws.range(row, 0, row, 3).merge()
            ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                .bold().fontColor("7A4E00").fillColor(ExcelTheme.WARNING)
                .horizontalAlignment("left").verticalAlignment("center")
                .wrapText(true)
                .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.WARNING_BORDER).set()
            ws.rowHeight(row, 30.0)
            row++
        }

        row++ // spacer

        analysis.models.forEachIndexed { modelIndex, model ->
            val placeholderModel = model.name == "TANPA MODEL"
            val bandFill = if (placeholderModel) ExcelTheme.WARNING else ExcelTheme.PRIMARY_LIGHT
            val bandText = if (placeholderModel) "7A4E00" else ExcelTheme.WHITE
            ws.value(row, 0, "MODEL ${modelIndex + 1}  •  ${model.name}")
            ws.value(row, 3, "${model.totalQty} pasang")
            ws.range(row, 0, row, 2).merge()
            ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BAND_SIZE)
                .fontColor(bandText).fillColor(bandFill)
                .horizontalAlignment("left").verticalAlignment("center").wrapText(true).set()
            ws.style(row, 3).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                .fontColor(bandText).fillColor(bandFill)
                .horizontalAlignment("right").verticalAlignment("center").set()
            ws.rowHeight(row, if (model.name.length > 30) 32.0 else 24.0)
            row++

            model.colors.forEach { color ->
                val placeholderColor = color.name == "TANPA WARNA"
                val colorFill = if (placeholderColor) ExcelTheme.REVIEW else ExcelTheme.SURFACE
                ws.value(row, 0, "    WARNA: ${color.name}")
                ws.value(row, 3, "${color.items.size} ukuran  ·  ${color.totalQty} pasang")
                ws.range(row, 0, row, 2).merge()
                ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
                    .fontColor(if (placeholderColor) "7A4E00" else ExcelTheme.TEXT_DARK)
                    .fillColor(colorFill)
                    .horizontalAlignment("left").verticalAlignment("center").set()
                ws.style(row, 3).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
                    .fontColor(ExcelTheme.TEXT_MUTED).fillColor(colorFill)
                    .horizontalAlignment("right").verticalAlignment("center").set()
                ws.rowHeight(row, 20.0)
                row++

                // table header
                listOf("No", "Ukuran", "Qty", "Keterangan").forEachIndexed { column, title ->
                    ws.value(row, column, title)
                    ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                        .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.TABLE_HEADER)
                        .horizontalAlignment(if (column == 3) "left" else "center")
                        .verticalAlignment("center")
                        .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                }
                ws.rowHeight(row, 20.0)
                row++

                color.items.forEachIndexed { index, item ->
                    val zebra = index % 2 == 1
                    val fill = when {
                        item.needsReview -> ExcelTheme.REVIEW
                        zebra -> ExcelTheme.SURFACE_ALT
                        else -> null
                    }
                    val note = buildItemNote(item)
                    ws.value(row, 0, index + 1)
                    ws.value(row, 1, item.size.ifBlank { "-" })
                    if (item.qty != null) ws.value(row, 2, item.qty) else ws.value(row, 2, "-")
                    ws.value(row, 3, note)
                    styleBodyCell(ws, row, 0, fill, align = "center")
                    styleBodyCell(ws, row, 1, fill, align = "center", bold = true)
                    styleBodyCell(ws, row, 2, fill, align = "center", bold = true)
                    styleBodyCell(ws, row, 3, fill, align = "left", wrap = true)
                    row++
                }

                // subtotal per colour
                ws.value(row, 0, "Subtotal ${color.name}")
                ws.range(row, 0, row, 1).merge()
                ws.value(row, 2, color.totalQty)
                ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                    .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.SURFACE_ALT)
                    .horizontalAlignment("right").verticalAlignment("center")
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                ws.style(row, 1).fillColor(ExcelTheme.SURFACE_ALT)
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                ws.style(row, 2).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                    .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.SURFACE_ALT)
                    .horizontalAlignment("center").verticalAlignment("center")
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                ws.style(row, 3).fillColor(ExcelTheme.SURFACE_ALT)
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                row++
            }

            // model total
            ws.value(row, 0, "TOTAL MODEL — ${model.name}")
            ws.range(row, 0, row, 1).merge()
            ws.value(row, 2, model.totalQty)
            ws.value(row, 3, "${model.sizes} baris ukuran")
            ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
                .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.ACCENT)
                .horizontalAlignment("right").verticalAlignment("center")
                .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
            ws.style(row, 1).fillColor(ExcelTheme.ACCENT)
                .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
            ws.style(row, 2).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
                .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.ACCENT)
                .horizontalAlignment("center").verticalAlignment("center")
                .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
            ws.style(row, 3).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
                .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.ACCENT)
                .horizontalAlignment("right").verticalAlignment("center")
                .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
            ws.rowHeight(row, 22.0)
            row++
            row++ // spacer between models
        }

        // grand total
        ws.value(row, 0, "TOTAL KESELURUHAN")
        ws.range(row, 0, row, 1).merge()
        ws.value(row, 2, analysis.totalQty)
        ws.value(row, 3, "${analysis.totalModels_} model · ${analysis.totalColors} warna · ${analysis.totalSizes} baris")
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(13)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
            .horizontalAlignment("right").verticalAlignment("center")
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
        ws.style(row, 1).fillColor(ExcelTheme.PRIMARY)
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
        ws.style(row, 2).bold().fontName(ExcelTheme.FONT).fontSize(13)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
            .horizontalAlignment("center").verticalAlignment("center")
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
        ws.style(row, 3).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
            .horizontalAlignment("right").verticalAlignment("center")
            .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
        ws.rowHeight(row, 26.0)
        row += 2

        // footnote
        ws.value(row, 0, "Dibuat dengan ORDERLIST AI v${meta.appVersion} · ${formatTimestamp(meta)} · Total ${analysis.totalQty} pasang")
        ws.range(row, 0, row, 3).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).horizontalAlignment("right").set()


        // print setup: A4 portrait, fit to one page wide, header rows repeated
        ws.paperSize(PaperSize.A4_PAPER)
        ws.pageOrientation("portrait")
        ws.setFitToPage(true)
        ws.fitToWidth(1.toShort())
        ws.fitToHeight(0.toShort())
        ws.topMargin(0.6f)
        ws.bottomMargin(0.6f)
        ws.leftMargin(0.5f)
        ws.rightMargin(0.5f)
        ws.headerMargin(0.3f)
        ws.footerMargin(0.3f)
        ws.printInColor()
        ws.repeatRows(0, 3)
        ws.freezePane(0, 4)
    }

    // ---------------------------------------------------------------- sheet 2

    private fun writeSummarySheet(workbook: Workbook, analysis: OrderAnalysis, meta: ExcelMeta) {
        val ws = workbook.newWorksheet("RINGKASAN")
        ws.width(0, 6.5)
        ws.width(1, 40.0)
        ws.width(2, 26.0)
        ws.width(3, 14.0)
        ws.width(4, 10.0)
        ws.hideGridLines()

        var row = 0
        ws.value(row, 0, "RINGKASAN PESANAN")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.TITLE_SIZE)
            .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 28.0)
        row++

        ws.value(row, 0, "Customer: ${analysis.customerName.ifBlank { "Tanpa nama customer" }}  ·  ${formatDate(meta)}")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TEXT_DARK).horizontalAlignment("center").set()
        row++

        row++

        val headerRow = row
        listOf("No", "Model", "Warna", "Jumlah Size", "Qty").forEachIndexed { column, title ->
            ws.value(row, column, title)
            ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.TABLE_HEADER)
                .horizontalAlignment(if (column == 1 || column == 2) "left" else "center")
                .verticalAlignment("center")
                .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
        }
        ws.rowHeight(row, 22.0)
        row++

        var index = 0
        analysis.models.forEach { model ->
            model.colors.forEach { color ->
                index++
                ws.value(row, 0, index)
                ws.value(row, 1, model.name)
                ws.value(row, 2, color.name)
                ws.value(row, 3, color.items.size)
                ws.value(row, 4, color.totalQty)
                listOf(0, 1, 2, 3, 4).forEach { column ->
                    ws.style(row, column).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                        .fontColor(ExcelTheme.TEXT_DARK)
                        .horizontalAlignment(if (column == 1 || column == 2) "left" else "center")
                        .verticalAlignment("center")
                        .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
                }
                row++
            }
            ws.value(row, 0, "")
            ws.value(row, 1, "Subtotal ${model.name}")
            ws.range(row, 1, row, 2).merge()
            ws.value(row, 3, model.sizes)
            ws.value(row, 4, model.totalQty)
            listOf(0, 1, 2, 3, 4).forEach { column ->
                ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                    .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.SURFACE)
                    .horizontalAlignment(if (column == 1) "right" else "center")
                    .verticalAlignment("center")
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
            }
            row++
        }

        ws.value(row, 0, "")
        ws.value(row, 1, "TOTAL KESELURUHAN")
        ws.range(row, 1, row, 2).merge()
        ws.value(row, 3, analysis.totalSizes)
        ws.value(row, 4, analysis.totalQty)
        listOf(0, 1, 2, 3, 4).forEach { column ->
            ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SUB_BAND_SIZE)
                .fontColor(ExcelTheme.WHITE).fillColor(ExcelTheme.PRIMARY)
                .horizontalAlignment(if (column == 1) "right" else "center")
                .verticalAlignment("center")
                .borderStyle(BorderStyle.MEDIUM).borderColor(ExcelTheme.PRIMARY).set()
        }
        row++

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
        ws.leftMargin(0.5f)
        ws.rightMargin(0.5f)
        ws.printInColor()
        ws.repeatRows(headerRow, headerRow)
    }

    // ---------------------------------------------------------------- sheet 3

    private data class ReviewRow(val source: String, val reason: String, val model: String, val color: String, val size: String, val qty: String)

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

    private fun writeReviewSheet(workbook: Workbook, analysis: OrderAnalysis, rows: List<ReviewRow>, meta: ExcelMeta) {
        val ws = workbook.newWorksheet("PERLU DIPERIKSA")
        ws.width(0, 6.0)
        ws.width(1, 46.0)
        ws.width(2, 32.0)
        ws.width(3, 30.0)
        ws.width(4, 20.0)
        ws.hideGridLines()

        var row = 0
        ws.value(row, 0, "DATA YANG PERLU DIPERIKSA")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.TITLE_SIZE)
            .fontColor("7A4E00").fillColor(ExcelTheme.WARNING)
            .horizontalAlignment("center").verticalAlignment("center").set()
        ws.rowHeight(row, 28.0)
        row++

        ws.value(row, 0, "Data di bawah berasal dari teks asli WhatsApp dan belum sepenuhnya dipahami. Total pada sheet lain dapat berubah setelah data ini dilengkapi.")
        ws.range(row, 0, row, 4).merge()
        ws.style(row, 0).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.SMALL_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).wrapText(true).horizontalAlignment("left").set()
        ws.rowHeight(row, 32.0)
        row++

        row++

        val headerRow = row
        listOf("No", "Teks Asli", "Alasan", "Model", "Warna").forEachIndexed { column, title ->
            ws.value(row, column, title)
            ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                .fontColor(ExcelTheme.TEXT_DARK).fillColor(ExcelTheme.TABLE_HEADER)
                .horizontalAlignment("center").verticalAlignment("center")
                .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
        }
        row++

        rows.forEachIndexed { index, item ->
            ws.value(row, 0, index + 1)
            ws.value(row, 1, item.source)
            ws.value(row, 2, item.reason)
            ws.value(row, 3, item.model)
            ws.value(row, 4, item.color)
            val rowFill = if (index % 2 == 1) ExcelTheme.SURFACE_ALT else null
            (0..4).forEach { column ->
                var style = ws.style(row, column).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
                    .fontColor(ExcelTheme.TEXT_DARK)
                    .horizontalAlignment(if (column == 0) "center" else "left")
                    .verticalAlignment("center").wrapText(column != 0)
                    .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER)
                if (rowFill != null) style = style.fillColor(rowFill)
                style.set()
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
        ws.repeatRows(headerRow, headerRow)
    }

    // ---------------------------------------------------------------- helpers

    private fun styleLabel(ws: Worksheet, row: Int, column: Int) {
        ws.style(row, column).bold().fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TEXT_MUTED).fillColor(ExcelTheme.SURFACE)
            .horizontalAlignment("left").verticalAlignment("center")
            .borderStyle(BorderStyle.THIN).borderColor(ExcelTheme.BORDER).set()
    }

    private fun styleBodyCell(
        ws: Worksheet,
        row: Int,
        column: Int,
        fill: String?,
        align: String,
        bold: Boolean = false,
        wrap: Boolean = false,
    ) {
        var style = ws.style(row, column).fontName(ExcelTheme.FONT).fontSize(ExcelTheme.BODY_SIZE)
            .fontColor(ExcelTheme.TEXT_DARK)
            .horizontalAlignment(align)
            .verticalAlignment("center")
            .wrapText(wrap)
            .borderStyle(BorderStyle.THIN)
            .borderColor(ExcelTheme.BORDER)
        if (bold) style = style.bold()
        if (fill != null) style = style.fillColor(fill)
        style.set()
    }

    private fun buildItemNote(item: com.orderlist.ai.domain.model.OrderItem): String {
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
            return "Daftar-Pesanan-${customer}-${format.format(Date(meta.generatedAt))}.xlsx"
        }
    }
}

/** Small alias so the sheet code reads naturally. */
private val OrderAnalysis.totalModels_: Int get() = models.size

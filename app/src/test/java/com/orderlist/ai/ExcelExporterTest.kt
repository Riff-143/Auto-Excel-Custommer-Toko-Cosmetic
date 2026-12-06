package com.orderlist.ai

import com.orderlist.ai.domain.analysis.AnalysisValidator
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.parser.OrderTextParser
import com.orderlist.ai.excel.ExcelExporter
import com.orderlist.ai.excel.ExcelMeta
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.TimeZone

/**
 * The generated workbook must be a real .xlsx: opened again here with Apache POI and, in CI,
 * with openpyxl (scripts/verify_xlsx.py). A sample file is written to `build/sample-output`
 * so it can be downloaded from the workflow artifacts as well.
 */
class ExcelExporterTest {

    private val sample = """
        ♥️SANDAL CROSS 7 CM
        ✨BLUE
        36 - 37 = 1
        ✨ Burgandy
        34 - 35 = 1
        36 - 37 = 2
        ✨ BEIGE
        36 - 37 = 1
        40 - 41 = 1
        ✨Nude / Khaki
        36 - 37 = 1
        ✨Putih
        38 - 39 = 1
        40 - 41 = 1
        ❤️SANDAL CROCS ANAK POLKA
        ✨TOSCA
        34-35 = 1
        ❤️SANDAL CROCS GESPER CEPER
        ✨PINK
        38 - 39 = 1
    """.trimIndent()

    private val exporter = ExcelExporter()
    private val meta = ExcelMeta(
        generatedAt = 1_733_356_800_000, // 2025-12-05 10:00 WIB
        appVersion = "1.0.0",
        timeZone = TimeZone.getTimeZone("Asia/Jakarta"),
    )

    private fun sampleAnalysis(): OrderAnalysis = AnalysisValidator.validate(
        OrderTextParser(clock = { 1_733_356_800_000 }).parse(sample, customerName = "HELNI MAJALENGKA"),
    )

    private fun sampleDir(): File = File("build/sample-output").also { it.mkdirs() }

    @Test
    fun `workbook is valid and contains the whole order`() {
        val analysis = sampleAnalysis()
        val bytes = exporter.exportToBytes(analysis, meta)
        File(sampleDir(), "Daftar_Pesanan_CONTOH.xlsx").writeBytes(bytes)
        assertTrue("xlsx must not be empty", bytes.size > 4000)

        WorkbookFactory.create(ByteArrayInputStream(bytes)).use { workbook ->
            assertEquals(ExcelExporter.SHEET_NAME, workbook.getSheetAt(0).sheetName)
            assertEquals("clean data must not create a review sheet", 1, workbook.numberOfSheets)

            val sheet = workbook.getSheetAt(0)

            // 1. customer band, then the shopping list title (like Rekap_Belanja_Okta_Cideng_Rapi.xlsx)
            assertEquals("CUSTOMER HELNI MAJALENGKA", sheet.getRow(0).getCell(0).stringCellValue)
            val titleFont = workbook.getFontAt(sheet.getRow(0).getCell(0).cellStyle.fontIndexAsInt)
            assertTrue("customer band must be bold", titleFont.bold)
            assertEquals(FillPatternType.SOLID_FOREGROUND, sheet.getRow(0).getCell(0).cellStyle.fillPattern)
            assertEquals("DAFTAR KEBUTUHAN BELANJA", sheet.getRow(1).getCell(0).stringCellValue)

            // 2. grand total sits at the top, before the model list
            val totalBand = sheet.getRow(3).getCell(0).stringCellValue
            assertTrue("total band must show the quantity: $totalBand", totalBand == "TOTAL KESELURUHAN: 11 Pasang")

            // 3. every model / colour / size is present
            val allText = (0..sheet.lastRowNum).mapNotNull { r ->
                val row = sheet.getRow(r) ?: return@mapNotNull null
                (0 until 4).mapNotNull { c -> row.getCell(c)?.toString() }.joinToString(" | ")
            }
            assertTrue(allText.any { it.contains("SANDAL CROSS 7 CM") })
            assertTrue(allText.any { it.contains("WARNA: BURGANDY") })
            assertTrue(allText.any { it.contains("WARNA: NUDE / KHAKI") })
            assertTrue(allText.contains("No | Size | Qty | Keterangan"))
            assertTrue(allText.any { it.contains("Total: 3") }) // BURGANDY: 34-35 = 1 and 36-37 = 2
            assertTrue(sheet.mergedRegions.size > 3)

            // 4. summary block closes the sheet with per-model rows and a numeric total
            assertTrue(allText.any { it.contains("RINGKASAN TOTAL PER MODEL") })
            val summaryHeader = (0..sheet.lastRowNum).first { r ->
                sheet.getRow(r)?.getCell(0)?.toString() == "No" &&
                    sheet.getRow(r)?.getCell(1)?.toString() == "Model"
            }
            val summaryRows = (summaryHeader + 1..sheet.lastRowNum).mapNotNull { r ->
                sheet.getRow(r)?.getCell(1)?.toString()
            }
            assertTrue(summaryRows.contains("SANDAL CROSS 7 CM"))
            assertTrue(summaryRows.contains("SANDAL CROCS GESPER CEPER"))
            val totalRow = (summaryHeader..sheet.lastRowNum).first { r ->
                sheet.getRow(r)?.getCell(1)?.toString() == "TOTAL KESELURUHAN"
            }
            assertEquals(11.0, sheet.getRow(totalRow).getCell(2).numericCellValue, 0.0001)
            assertEquals("Pasang", sheet.getRow(totalRow).getCell(3).stringCellValue)

            // 5. print setup ready for A4 portrait, one page wide
            assertEquals(9, sheet.printSetup.paperSize.toInt()) // A4
            assertEquals(1, sheet.printSetup.fitWidth.toInt())
            assertTrue(sheet.getRow(0).height > 0)
            assertFalse("grid lines must be hidden", sheet.isDisplayGridlines)
        }
    }

    @Test
    fun `rows that need review are exported on their own sheet`() {
        val raw = """
            ❤️SANDAL BARU
            ✨WARNA ANEH
            36-37 = 2
            tolong kirim besok ya kak
            40-41 =
        """.trimIndent()
        val analysis = AnalysisValidator.validate(OrderTextParser(clock = { 1 }).parse(raw, "Bu Ani"))
        assertTrue(analysis.needsReviewCount > 0)

        val bytes = exporter.exportToBytes(analysis, meta)
        File(sampleDir(), "Daftar_Pesanan_PERLU_DIPERIKSA.xlsx").writeBytes(bytes)

        WorkbookFactory.create(ByteArrayInputStream(bytes)).use { workbook ->
            assertEquals(2, workbook.numberOfSheets)
            val review = workbook.getSheet(ExcelExporter.REVIEW_SHEET_NAME)
            assertNotNull(review)
            val text = (0..review.lastRowNum).mapNotNull { r -> review.getRow(r)?.getCell(1)?.toString() }
            assertTrue(text.any { it.contains("tolong kirim besok") })
            assertTrue(text.any { it.contains("40-41") })
        }
    }

    @Test
    fun `totals are recomputed from the editable model`() {
        val analysis = sampleAnalysis()
        val edited = analysis.copy(
            models = analysis.models.map { model ->
                model.copy(colors = model.colors.map { color -> color.copy(items = color.items.take(1)) })
            },
        )
        // one row per colour: 1 + 1 + 1 + 1 + 1 (CROSS) + 1 (POLKA) + 1 (GESPER) = 7
        assertEquals(7, edited.totalQty)
        val bytes = exporter.exportToBytes(edited, meta)
        WorkbookFactory.create(ByteArrayInputStream(bytes)).use { workbook ->
            val sheet = workbook.getSheetAt(0)
            assertTrue(sheet.getRow(3).getCell(0).stringCellValue == "TOTAL KESELURUHAN: 7 Pasang")
            val totalRow = (0..sheet.lastRowNum).first { r ->
                sheet.getRow(r)?.getCell(1)?.toString() == "TOTAL KESELURUHAN"
            }
            assertEquals(7.0, sheet.getRow(totalRow).getCell(2).numericCellValue, 0.0001)
        }
    }

    @Test
    fun `file name is safe for sharing`() {
        val analysis = sampleAnalysis()
        val name = ExcelExporter.fileName(analysis, meta)
        assertTrue(name.startsWith("Rekap-Belanja-HELNI-MAJALENGKA-"))
        assertTrue(name.endsWith(".xlsx"))
        assertTrue(name.none { it == '/' || it == '\\' || it == ':' })
    }
}

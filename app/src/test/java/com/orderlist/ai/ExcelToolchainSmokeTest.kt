package com.orderlist.ai

import org.apache.poi.ss.usermodel.WorkbookFactory
import org.dhatim.fastexcel.BorderStyle
import org.dhatim.fastexcel.Workbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Verifies that FastExcel can produce a workbook on a plain JVM and that the result is a
 * valid .xlsx file readable by Apache POI. This guards the Excel export toolchain.
 */
class ExcelToolchainSmokeTest {

    @Test
    fun writesAndReadsBackWorkbook() {
        val bytes = ByteArrayOutputStream().use { out ->
            Workbook(out, "ORDERLIST AI", "1.0").use { wb ->
                val ws = wb.newWorksheet("Sheet1")
                ws.value(0, 0, "DAFTAR KEBUTUHAN BELANJA")
                ws.range(0, 0, 0, 3).merge()
                ws.style(0, 0).bold().fontSize(14).fillColor("1F7A5C").fontColor("FFFFFF")
                    .horizontalAlignment("center").set()
                ws.value(2, 0, "Model")
                ws.value(2, 1, "Size")
                ws.value(2, 2, "Qty")
                ws.range(2, 0, 2, 2).style().bold().borderStyle(BorderStyle.THIN).set()
                ws.value(3, 0, "SANDAL CROSS")
                ws.value(3, 1, "36-37")
                ws.value(3, 2, 2)
                wb.finish()
            }
            out
        }.toByteArray()

        assertTrue(bytes.isNotEmpty())
        WorkbookFactory.create(ByteArrayInputStream(bytes)).use { poi ->
            val sheet = poi.getSheetAt(0)
            assertEquals("DAFTAR KEBUTUHAN BELANJA", sheet.getRow(0).getCell(0).stringCellValue)
            assertEquals("36-37", sheet.getRow(3).getCell(1).stringCellValue)
            assertEquals(2.0, sheet.getRow(3).getCell(2).numericCellValue, 0.001)
            val titleCell = sheet.getRow(0).getCell(0)
            assertTrue(poi.getFontAt(titleCell.cellStyle.fontIndexAsInt).bold)
        }
    }
}

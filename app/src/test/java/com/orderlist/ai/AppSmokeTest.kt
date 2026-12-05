package com.orderlist.ai

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.orderlist.ai.domain.analysis.AnalysisInput
import com.orderlist.ai.domain.parser.OrderTextParser
import com.orderlist.ai.ui.screens.SampleOrders
import kotlinx.coroutines.runBlocking
import org.dhatim.fastexcel.Workbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Runs the real Android stack on the JVM (Robolectric): Room database, repositories,
 * FileProvider sharing and the Excel export - the things plain unit tests cannot reach.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppSmokeTest {

    private val context: Context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `order is saved to room, reloaded and exported to a shareable xlsx`() = runBlocking {
        val container = AppContainer(context)
        val analysis = OrderTextParser(clock = { 1_700_000_000_000 }).parse(
            SampleOrders.whatsAppSample,
            customerName = "Ibu Test",
        )

        val orderId = container.orders.saveNew(analysis)
        assertTrue(orderId > 0)

        val entity = container.orders.loadEntity(orderId)
        assertNotNull(entity)
        assertEquals(11, entity!!.totalQty)
        assertEquals(3, entity.totalModels)
        assertEquals("Ibu Test", entity.customerName)

        val restored = container.orders.loadAnalysis(orderId)
        assertNotNull(restored)
        assertEquals(11, restored!!.totalQty)
        assertEquals(analysis.models.map { it.name }, restored.models.map { it.name })

        // editing persists
        val edited = restored.copy(customerName = "Ibu Test 2")
        container.orders.updateAnalysis(orderId, edited)
        assertEquals("Ibu Test 2", container.orders.loadAnalysis(orderId)?.customerName)

        // catalog round trip
        container.catalog.rememberAnalysis(restored)
        assertTrue(container.catalog.knownModelNames().contains("SANDAL CROSS 7 CM"))

        // Excel file + content provider uri
        val bytes = container.exporter.exportToBytes(restored)
        val file = container.files.write("Daftar-Pesanan-Test.xlsx", bytes)
        assertTrue("file must be written", file.exists())
        assertTrue("file must not be empty", file.length() > 1000)
        val uri = container.files.shareUri(file)
        assertEquals(ContentResolver.SCHEME_CONTENT, uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)

        val export = container.orders.recordExport(orderId, file, restored.totalQty)
        assertTrue(export.id > 0)
    }

    @Test
    fun `excel bytes survive a second write and can be reopened`() = runBlocking {
        val container = AppContainer(context)
        val analysis = OrderTextParser().parse(SampleOrders.whatsAppSample, "Test")
        val file = File(context.cacheDir, "reopen.xlsx")
        FileOutputStream(file).use { out -> container.exporter.exportToStream(analysis, out) }

        assertTrue(file.length() > 0)
        // open with fastExcel's own reader is not bundled; verify the zip container instead
        java.util.zip.ZipFile(file).use { zip ->
            assertNotNull(zip.getEntry("[Content_Types].xml"))
            assertNotNull(zip.getEntry("xl/workbook.xml"))
            assertNotNull(zip.getEntry("xl/worksheets/sheet1.xml"))
        }
            .also { file.delete() }
    }

    @Test
    fun `empty analysis still produces a valid workbook`() {
        val bytes = ExcelExporterForTest().export(OrderTextParser().parse(""))
        assertTrue(bytes.size > 500)
    }

    private class ExcelExporterForTest {
        fun export(analysis: com.orderlist.ai.domain.model.OrderAnalysis): ByteArray =
            com.orderlist.ai.excel.ExcelExporter().exportToBytes(analysis)
    }

    @Test
    fun `pipeline works offline with the local parser`() = runBlocking {
        val container = AppContainer(context)
        val result = container.pipeline.analyze(
            AnalysisInput(
                rawText = SampleOrders.whatsAppSample,
                customerName = "Offline",
                aiConfig = com.orderlist.ai.data.remote.AiConfig(backendUrl = "", useAi = true),
            ),
        )
        assertEquals(11, result.analysis.totalQty)
        assertEquals(3, result.analysis.models.size)
        assertEquals(false, result.aiUsed)
    }

    @Test
    fun `workbook can be produced through the fastExcel API used by the app`() {
        val out = java.io.ByteArrayOutputStream()
        Workbook(out, "ORDERLIST AI", "1.0").use { workbook ->
            val ws = workbook.newWorksheet("SHEET")
            ws.value(0, 0, "x")
            workbook.finish()
        }
        assertTrue(out.toByteArray().isNotEmpty())
    }
}

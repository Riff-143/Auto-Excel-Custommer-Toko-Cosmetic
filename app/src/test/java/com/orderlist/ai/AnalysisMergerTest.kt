package com.orderlist.ai

import com.orderlist.ai.domain.analysis.AnalysisMerger
import com.orderlist.ai.domain.model.AnalysisSource
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisMergerTest {

    private fun item(size: String, qty: Int?, flags: Set<ItemFlag> = emptySet(), source: String = "") =
        OrderItem(id = "x", size = size, qty = qty, flags = flags, sourceLine = source)

    private fun model(name: String, vararg colors: ColorGroup) = ModelGroup(id = name, name = name, colors = colors.toList())

    private fun color(name: String, vararg items: OrderItem) = ColorGroup(id = name, name = name, items = items.toList())

    private fun local() = OrderAnalysis(
        models = listOf(
            model(
                "SANDAL CROSS 7 CM",
                color("BLUE", item("36-37", 1)),
                color("BEIGE", item("40-41", 1)),
            ),
            model("SANDAL CROCS", color("TOSCA", item("34-35", 1))),
        ),
        pending = listOf(PendingLine(id = "p1", originalText = "tolong dikirim cepat", reason = "Baris catatan")),
        source = AnalysisSource.LOCAL,
        sourceText = "raw",
    )

    private fun ai() = OrderAnalysis(
        models = listOf(
            ModelGroup(
                id = "m0",
                name = "SANDAL CROSS 7 CM",
                colors = listOf(ColorGroup(id = "c0", name = "BLUE", items = listOf(item("36-37", 1, source = "36 - 37 = 1")))),
            ),
            ModelGroup(id = "m1", name = "SANDAL CROCS", colors = listOf(ColorGroup(id = "c1", name = "TOSCA", items = listOf(item("34-35", 1))))),
        ),
        pending = emptyList(),
        source = AnalysisSource.AI,
        engineName = "gemini-2.0-flash",
        sourceText = "raw",
    )

    @Test
    fun `restores lines the AI dropped`() {
        val merged = AnalysisMerger.merge(local(), ai())
        val beige = merged.models.first { it.name == "SANDAL CROSS 7 CM" }.colors.first { it.name == "BEIGE" }
        assertEquals(1, beige.items.size)
        assertEquals(1, beige.items[0].qty)
        assertTrue(beige.items[0].flags.contains(ItemFlag.ADDED_FROM_LOCAL))
        assertEquals(3, merged.totalQty)
        assertTrue(merged.warnings.any { it.contains("dipulihkan", ignoreCase = true) })
    }

    @Test
    fun `keeps original order and unresolved raw lines`() {
        val merged = AnalysisMerger.merge(local(), ai())
        assertEquals(listOf("SANDAL CROSS 7 CM", "SANDAL CROCS"), merged.models.map { it.name })
        assertTrue(merged.pending.any { it.originalText.contains("tolong dikirim") })
        assertEquals(AnalysisSource.AI_PLUS_LOCAL, merged.source)
    }

    @Test
    fun `flags conflicting quantities instead of silently choosing`() {
        val aiWrong = ai().copy(
            models = listOf(
                ModelGroup(
                    id = "m0",
                    name = "SANDAL CROSS 7 CM",
                    colors = listOf(
                        ColorGroup(id = "c0", name = "BLUE", items = listOf(item("36-37", 3))),
                        ColorGroup(id = "c1", name = "BEIGE", items = listOf(item("40-41", 1))),
                    ),
                ),
                ModelGroup(id = "m1", name = "SANDAL CROCS", colors = listOf(ColorGroup(id = "c2", name = "TOSCA", items = listOf(item("34-35", 1))))),
            ),
        )
        val merged = AnalysisMerger.merge(local(), aiWrong)
        val blue = merged.models.first { it.name == "SANDAL CROSS 7 CM" }.colors.first { it.name == "BLUE" }
        val conflict = blue.items.first { it.size == "36-37" }
        assertTrue(conflict.flags.contains(ItemFlag.CONFLICT))
        assertTrue(conflict.note.contains("lokal"))
        assertEquals(3, conflict.qty) // AI value is preserved, user decides
        assertTrue(merged.warnings.any { it.contains("berbeda", ignoreCase = true) })
    }

    @Test
    fun `does not duplicate lines that the AI already parsed`() {
        val merged = AnalysisMerger.merge(local(), ai())
        val blue = merged.models.first { it.name == "SANDAL CROSS 7 CM" }.colors.first { it.name == "BLUE" }
        assertEquals(1, blue.items.size)
        assertEquals(3, merged.totalQty)
    }

    @Test
    fun `falls back to local result when AI returns nothing`() {
        val merged = AnalysisMerger.merge(local(), OrderAnalysis(source = AnalysisSource.AI))
        assertEquals(3, merged.totalQty)
        assertNotNull(merged.models.firstOrNull())
        assertTrue(merged.warnings.any { it.contains("parser lokal dipakai") })
    }
}

package com.orderlist.ai

import com.orderlist.ai.domain.analysis.AnalysisValidator
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisValidatorTest {

    private fun item(size: String, qty: Int?, id: String = "i", flags: Set<ItemFlag> = emptySet()) =
        OrderItem(id = id, size = size, qty = qty, flags = flags)

    private fun analysis(vararg models: ModelGroup) = OrderAnalysis(models = models.toList())

    private fun model(name: String, vararg colors: ColorGroup) =
        ModelGroup(id = name, name = name, colors = colors.toList())

    private fun color(name: String, vararg items: OrderItem) =
        ColorGroup(id = name, name = name, items = items.toList())

    @Test
    fun `zero and negative quantities are removed instead of counted`() {
        val result = AnalysisValidator.validate(
            analysis(model("SANDAL A", color("BLUE", item("36-37", 0), item("38-39", -2), item("40-41", 3)))),
        )
        val items = result.models[0].colors[0].items
        assertNull(items[0].qty)
        assertNull(items[1].qty)
        assertEquals(3, items[2].qty)
        assertEquals(3, result.totalQty)
        assertTrue(items[0].flags.contains(ItemFlag.NEEDS_REVIEW))
    }

    @Test
    fun `duplicate sizes with the same qty are merged`() {
        val result = AnalysisValidator.validate(
            analysis(model("SANDAL A", color("BLUE", item("36-37", 1), item("36-37", 1)))),
        )
        assertEquals(1, result.models[0].colors[0].items.size)
        assertEquals(1, result.totalQty)
    }

    @Test
    fun `duplicate colours inside one model are merged`() {
        val result = AnalysisValidator.validate(
            analysis(
                model(
                    "SANDAL A",
                    color("BLUE", item("36-37", 1)),
                    color("blue", item("38-39", 2)),
                ),
            ),
        )
        assertEquals(1, result.models[0].colors.size)
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `different models are never merged`() {
        val result = AnalysisValidator.validate(
            analysis(
                model("SANDAL CROSS 7 CM", color("BLUE", item("36-37", 1))),
                model("SANDAL CROCS", color("BLUE", item("36-37", 2))),
            ),
        )
        assertEquals(2, result.models.size)
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `normalises sizes but keeps their meaning`() {
        val result = AnalysisValidator.validate(
            analysis(model("SANDAL A", color("BLUE", item(" 36 / 37 ", 1), item("40 -41", 2)))),
        )
        assertEquals(listOf("36-37", "40-41"), result.models[0].colors[0].items.map { it.size })
    }

    @Test
    fun `model names are cleaned and uppercased`() {
        val result = AnalysisValidator.validate(
            analysis(model(" sandal cross 7 cm ", color("blue", item("36-37", 1)))),
        )
        assertEquals("SANDAL CROSS 7 CM", result.models[0].name)
        assertEquals("BLUE", result.models[0].colors[0].name)
    }

    @Test
    fun `marks unknown catalog values as new`() {
        val result = AnalysisValidator.validate(
            analysis(model("SANDAL BARU", color("WARNA ANEH", item("36-37", 1)))),
            knownModels = setOf("SANDAL LAMA"),
            knownColors = setOf("BLUE"),
        )
        assertTrue(result.models[0].isNewModel)
        assertTrue(result.models[0].colors[0].isNewColor)
    }

    @Test
    fun `sizes outside 15-50 are flagged not deleted`() {
        val result = AnalysisValidator.validate(
            analysis(model("SANDAL A", color("BLUE", item("99-100", 1)))),
        )
        val item = result.models[0].colors[0].items[0]
        assertEquals("99-100", item.size)
        assertTrue(item.flags.contains(ItemFlag.NEEDS_REVIEW))
    }
}

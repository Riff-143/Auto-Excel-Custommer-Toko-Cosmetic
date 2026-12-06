package com.orderlist.ai

import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.flatItems
import com.orderlist.ai.domain.parser.OrderTextParser
import com.orderlist.ai.ui.screens.SampleOrders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The official example from the specification.
 *
 * ```
 * ♥️SANDAL CROSS 7 CM
 * ✨BLUE
 * 36 - 37 = 1
 * ...
 * ```
 */
class OrderTextParserTest {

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

    private fun parse(text: String, knownModels: Set<String> = emptySet(), knownColors: Set<String> = emptySet()) =
        OrderTextParser(knownModels = knownModels, knownColors = knownColors, clock = { 1_700_000_000_000 }).parse(text)

    @Test
    fun `reads the official sample exactly`() {
        val result = parse(sample)

        assertEquals(3, result.models.size)
        assertEquals(
            listOf("SANDAL CROSS 7 CM", "SANDAL CROCS ANAK POLKA", "SANDAL CROCS GESPER CEPER"),
            result.models.map { it.name },
        )

        val cross = result.models[0]
        assertEquals(listOf("BLUE", "BURGANDY", "BEIGE", "NUDE / KHAKI", "PUTIH"), cross.colors.map { it.name })
        assertEquals(1, cross.colors[0].items.size)
        assertEquals("36-37", cross.colors[0].items[0].size)
        assertEquals(1, cross.colors[0].items[0].qty)
        assertEquals(listOf("34-35", "36-37"), cross.colors[1].items.map { it.size })
        assertEquals(listOf(1, 2), cross.colors[1].items.map { it.qty })
        assertEquals(9, cross.totalQty)

        assertEquals(listOf("TOSCA"), result.models[1].colors.map { it.name })
        assertEquals(1, result.models[1].totalQty)
        assertEquals(listOf("PINK"), result.models[2].colors.map { it.name })
        assertEquals(1, result.models[2].totalQty)

        assertEquals(11, result.totalQty)
        assertEquals(7, result.totalColors)
        assertEquals(10, result.totalSizes)
        assertTrue(result.pending.isEmpty())
        assertTrue("no review needed for a clean sample", result.needsReviewCount == 0)
    }

    @Test
    fun `flags burgandy as a probable typo but keeps the original word`() {
        val result = parse(sample)
        val burgandy = result.models[0].colors[1]
        assertEquals("BURGANDY", burgandy.name)
        val item = burgandy.items.first()
        assertTrue(ItemFlag.TYPO_SUSPECTED in item.flags)
        assertTrue(item.note.contains("BURGUNDY", ignoreCase = true))
    }

    @Test
    fun `tolerates messy spacing punctuation and case`() {
        val messy = """
            ♥  sandal   cross 7cm
            ✨  biru
            36-37=1
            38 -39   =   2
            * merk  :  x
            ✨ PINK
            40/41 : 3
        """.trimIndent()
        val result = parse(messy)
        assertEquals(1, result.models.size)
        assertEquals("SANDAL CROSS 7CM", result.models[0].name)
        assertEquals(listOf("BIRU", "PINK"), result.models[0].colors.map { it.name })
        assertEquals(listOf("36-37", "38-39"), result.models[0].colors[0].items.map { it.size })
        assertEquals(listOf(1, 2), result.models[0].colors[0].items.map { it.qty })
        assertEquals("40-41", result.models[0].colors[1].items[0].size)
        assertEquals(3, result.models[0].colors[1].items[0].qty)
        assertEquals(6, result.totalQty)
    }

    @Test
    fun `keeps unknown lines for manual review instead of dropping them`() {
        val text = """
            ❤️SANDAL X
            ✨BLUE
            36-37 = 1
            tolong dikirim cepat ya kak
            40-41 =
        """.trimIndent()
        val result = parse(text)
        assertTrue(result.pending.any { it.originalText.contains("tolong dikirim") })
        val incomplete = result.flatItems().firstOrNull { it.item.size == "40-41" }
        assertNotNull(incomplete)
        assertNull("quantity must not be invented", incomplete!!.item.qty)
        assertTrue(ItemFlag.NEEDS_REVIEW in incomplete.item.flags)
        assertTrue(ItemFlag.QTY_UNKNOWN in incomplete.item.flags)
        assertEquals(1, result.totalQty)
    }

    @Test
    fun `never invents a quantity when zero is written`() {
        val result = parse("❤️SANDAL Y\n✨MERAH\n36-37 = 0")
        val item = result.models[0].colors[0].items[0]
        assertNull(item.qty)
        assertTrue(ItemFlag.NEEDS_REVIEW in item.flags)
        assertEquals(0, result.totalQty)
    }

    @Test
    fun `handles several sizes on one line`() {
        val result = parse("❤️SANDAL Z\n✨HITAM\n36-37 = 1, 38-39 = 2")
        assertEquals(listOf("36-37", "38-39"), result.models[0].colors[0].items.map { it.size })
        assertEquals(listOf(1, 2), result.models[0].colors[0].items.map { it.qty })
    }

    @Test
    fun `strips whatsapp timestamps and sender names`() {
        val text = """
            [05/12/2025, 10:21] Bu Iin: ❤️SANDAL CROSS 7 CM
            [05/12/2025, 10:21] Bu Iin: ✨BLUE
            [05/12/2025, 10:22] Bu Iin: 36 - 37 = 2
            05/12/25 10.23 - Bu Iin: 38-39 = 1
        """.trimIndent()
        val result = parse(text)
        assertEquals(1, result.models.size)
        assertEquals("SANDAL CROSS 7 CM", result.models[0].name)
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `merges exact duplicate lines`() {
        val result = parse("❤️SANDAL A\n✨BLUE\n36-37 = 1\n36-37 = 1")
        assertEquals(1, result.models[0].colors[0].items.size)
        assertEquals(1, result.totalQty)
        assertTrue(result.warnings.any { it.contains("duplikat", ignoreCase = true) })
    }

    @Test
    fun `marks never seen models as new only when a catalog exists`() {
        val withoutCatalog = parse(sample)
        assertTrue(withoutCatalog.models.none { it.isNewModel })

        val withCatalog = parse(sample, knownModels = setOf("SANDAL CROSS 7 CM"))
        // only the model that exists in the catalog is "known"
        assertEquals(2, withCatalog.models.count { it.isNewModel })
        assertEquals(
            listOf("SANDAL CROCS ANAK POLKA", "SANDAL CROCS GESPER CEPER"),
            withCatalog.models.filter { it.isNewModel }.map { it.name },
        )
        assertTrue(withCatalog.models.first { it.name == "SANDAL CROSS 7 CM" }.isNewModel.not())
    }

    @Test
    fun `keeps the original order of the message`() {
        val result = parse(sample)
        val names = result.models.map { it.name }
        assertEquals(names.sortedBy { sample.indexOf(it.take(10)) }, names)
    }

    @Test
    fun `mixed indonesian quantity units`() {
        val result = parse("❤️SANDAL B\n✨CREAM\n36-37 = 2 pcs\n38-39 = 1 pasang\n40-41 (3)")
        val items = result.models[0].colors[0].items
        assertEquals(listOf(2, 1, 3), items.map { it.qty })
        assertEquals(listOf("36-37", "38-39", "40-41"), items.map { it.size })
    }

    @Test
    fun `item without model is kept and flagged`() {
        val result = parse("36-37 = 5\n❤️SANDAL C\n✨BLUE\n38-39 = 1")
        assertTrue(result.models.any { it.name == "TANPA MODEL" })
        val withoutModel = result.models.first { it.name == "TANPA MODEL" }
        assertEquals(5, withoutModel.totalQty)
        assertTrue(withoutModel.colors.first().items.first().flags.contains(ItemFlag.NEEDS_REVIEW))
        assertEquals(6, result.totalQty)
    }

    @Test
    fun `blank text produces an empty but valid analysis`() {
        val empty: OrderAnalysis = parse("   ")
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.totalQty)
    }

    @Test
    fun `model titles are whatever the note says`() {
        val text = """
            gesper tinggi
            black 37-38 = 2
            cream 39 = 1
            croc basic
            nude 36 = 1
        """.trimIndent()
        val result = parse(text)

        assertEquals(listOf("GESPER TINGGI", "CROC BASIC"), result.models.map { it.name })
        assertEquals(listOf("BLACK", "CREAM"), result.models[0].colors.map { it.name })
        assertEquals(listOf("NUDE"), result.models[1].colors.map { it.name })
        assertEquals(3, result.models[0].totalQty)
        assertEquals(1, result.models[1].totalQty)
        assertEquals(4, result.totalQty)
        assertTrue("nothing should need review", result.pending.isEmpty())
    }

    @Test
    fun `a model keyword with an inline size opens its own section`() {
        val text = """
            sandal jepit
            hitam
            38 = 2
            gesper tinggi 37-38 = 1
        """.trimIndent()
        val result = parse(text)

        assertEquals(listOf("SANDAL JEPIT", "GESPER TINGGI"), result.models.map { it.name })
        val second = result.models[1].colors.first()
        assertEquals("37-38", second.items.first().size)
        assertEquals(1, second.items.first().qty)
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `a title without key words opens a model when a colour line follows`() {
        val text = """
            sandal cross
            hitam
            38 = 1
            keset kamar
            hitam
            39 = 2
        """.trimIndent()
        val result = parse(text)

        assertEquals(listOf("SANDAL CROSS", "KESET KAMAR"), result.models.map { it.name })
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `an unknown colour stays a colour when the next line is a size`() {
        val text = """
            sandal cross
            hitam
            38 = 1
            dusty rose
            39 = 2
        """.trimIndent()
        val result = parse(text)

        assertEquals(1, result.models.size)
        assertEquals(listOf("HITAM", "DUSTY ROSE"), result.models[0].colors.map { it.name })
        assertEquals(3, result.totalQty)
    }

    @Test
    fun `the same free form title is merged instead of duplicated`() {
        val text = """
            Croc Basic
            hitam
            38 = 1
            CROC  BASIC
            cream
            39 = 1
        """.trimIndent()
        val result = parse(text)

        assertEquals(1, result.models.size)
        assertEquals("CROC BASIC", result.models[0].name)
        assertEquals(listOf("HITAM", "CREAM"), result.models[0].colors.map { it.name })
        assertEquals(2, result.totalQty)
    }

    @Test
    fun `the free form sample from the input screen is read exactly as written`() {
        val result = parse(SampleOrders.freeFormSample)

        assertEquals(
            listOf("GESPER TINGGI", "CROC BASIC", "SANDAL JEPIT"),
            result.models.map { it.name },
        )
        assertEquals(9, result.totalQty)
        assertTrue(result.pending.isEmpty())
    }
}

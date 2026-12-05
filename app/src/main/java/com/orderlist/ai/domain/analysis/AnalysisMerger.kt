package com.orderlist.ai.domain.analysis

import com.orderlist.ai.domain.model.AnalysisSource
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.domain.text.TextUtils

/**
 * Combines the AI answer with the deterministic local parser.
 *
 * The AI is good at messy language, the local parser is good at complete coverage.
 * The merger therefore starts from the AI result and:
 *  * re-adds every line the AI silently dropped (flagged `Dipulihkan parser lokal`),
 *  * keeps every unresolved raw line,
 *  * flags disagreements about the quantity instead of picking one,
 *  * never merges two different models.
 */
object AnalysisMerger {

    fun merge(local: OrderAnalysis, ai: OrderAnalysis): OrderAnalysis {
        if (ai.models.isEmpty()) {
            // AI produced nothing usable - keep the deterministic result, but say so.
            return local.copy(
                warnings = (local.warnings + "AI tidak mengembalikan data yang bisa dipakai, hasil parser lokal dipakai.").distinct(),
                source = AnalysisSource.AI_PLUS_LOCAL,
                engineName = "Parser lokal (AI kosong)",
            )
        }

        var result = ai
        val conflicts = mutableListOf<String>()
        val recovered = mutableListOf<String>()
        val additions = mutableListOf<Pair<String, Pair<String, OrderItem>>>() // modelKey -> colour -> item

        local.models.forEach { localModel ->
            val isPlaceholderModel = localModel.name == "TANPA MODEL"
            localModel.colors.forEach { localColor ->
                val isPlaceholderColor = localColor.name == "TANPA WARNA" || isPlaceholderModel
                localColor.items.forEach { localItem ->
                    if (localItem.size.isBlank()) return@forEach
                    val localQty = localItem.qty
                    val exact = findItem(
                        result,
                        modelKey = if (isPlaceholderModel) null else TextUtils.key(localModel.name),
                        colorKey = if (isPlaceholderColor) null else TextUtils.key(localColor.name),
                        sizeKey = TextUtils.key(localItem.size),
                        qty = localQty,
                        allowModelWildcard = isPlaceholderModel,
                        allowColorWildcard = isPlaceholderColor,
                    )
                    if (exact != null) return@forEach

                    // same size & colour, different quantity -> conflict, do not pick a winner
                    val conflicting = findItem(
                        result,
                        modelKey = if (isPlaceholderModel) null else TextUtils.key(localModel.name),
                        colorKey = if (isPlaceholderColor) null else TextUtils.key(localColor.name),
                        sizeKey = TextUtils.key(localItem.size),
                        qty = null,
                        allowModelWildcard = isPlaceholderModel,
                        allowColorWildcard = isPlaceholderColor,
                    )
                    if (conflicting != null) {
                        result = result.updateItem(conflicting.first, conflicting.second, conflicting.third) { item ->
                            item.copy(
                                flags = item.flags + ItemFlag.CONFLICT + ItemFlag.NEEDS_REVIEW,
                                note = listOf(item.note, "AI qty ${item.qty ?: "?"} vs lokal ${localQty ?: "?"}").filter { it.isNotBlank() }.joinToString(" · "),
                            )
                        }
                        conflicts += "${localModel.name} · ${localColor.name} · size ${localItem.size}: AI=${itemQty(result, conflicting.first, conflicting.second, conflicting.third)} lokal=${localQty ?: "?"}"
                        return@forEach
                    }

                    additions += TextUtils.key(localModel.name) to (
                        localColor.name to localItem.copy(
                            flags = localItem.flags + ItemFlag.ADDED_FROM_LOCAL + ItemFlag.NEEDS_REVIEW,
                            note = listOf(localItem.note, "Dipulihkan parser lokal").filter { it.isNotBlank() }.joinToString(" · "),
                            confidence = localItem.confidence * 0.9f,
                        )
                        )
                    recovered += "${localModel.name} · ${localColor.name} · ${localItem.size} = ${localQty ?: "?"}"
                }
            }
        }

        additions.forEach { (modelKey, pair) ->
            val (colorName, item) = pair
            result = addToResult(result, modelKey, colorName, item, local)
        }

        // keep every raw line that the AI did not resolve
        val aiSourceLines = result.models.flatMap { m -> m.colors.flatMap { c -> c.items } }
            .map { TextUtils.key(it.sourceLine) }
            .filter { it.isNotBlank() }
            .toSet()
        val keptPending = local.pending.filter { pending ->
            val key = TextUtils.key(pending.originalText)
            key.isNotBlank() && key !in aiSourceLines &&
                result.pending.none { TextUtils.key(it.originalText) == key }
        }
        val mergedPending = (result.pending + keptPending).distinctBy { TextUtils.key(it.originalText) to it.reason }

        val warnings = buildList {
            addAll(result.warnings)
            if (recovered.isNotEmpty()) {
                add("${recovered.size} baris yang tidak terbaca oleh AI dipulihkan dari parser lokal.")
            }
            if (conflicts.isNotEmpty()) {
                add("${conflicts.size} baris memiliki qty berbeda antara AI dan parser lokal - perlu diperiksa.")
            }
            if (mergedPending.isNotEmpty()) {
                add("${mergedPending.size} baris tetap disimpan di Data Perlu Diperiksa.")
            }
        }.distinct()

        result = result.copy(
            pending = mergedPending,
            warnings = warnings,
            source = AnalysisSource.AI_PLUS_LOCAL,
            engineName = "${ai.engineName} + parser lokal",
            customerName = local.customerName.ifBlank { ai.customerName },
            sourceText = local.sourceText,
        )

        // keep the original order of the WhatsApp message
        return reorderBy(result, local)
    }

    private fun itemQty(analysis: OrderAnalysis, m: Int, c: Int, i: Int): Int? =
        analysis.models.getOrNull(m)?.colors?.getOrNull(c)?.items?.getOrNull(i)?.qty

    private fun findItem(
        analysis: OrderAnalysis,
        modelKey: String?,
        colorKey: String?,
        sizeKey: String,
        qty: Int?,
        allowModelWildcard: Boolean,
        allowColorWildcard: Boolean,
    ): Triple<Int, Int, Int>? {
        analysis.models.forEachIndexed { mi, model ->
            val modelMatches = modelKey == null || TextUtils.key(model.name) == modelKey
            if (!modelMatches) return@forEachIndexed
            model.colors.forEachIndexed { ci, color ->
                val colorMatches = colorKey == null || TextUtils.key(color.name) == colorKey
                if (!colorMatches) return@forEachIndexed
                color.items.forEachIndexed { ii, item ->
                    if (TextUtils.key(item.size) != sizeKey) return@forEachIndexed
                    if (qty != null && item.qty != qty) return@forEachIndexed
                    return Triple(mi, ci, ii)
                }
            }
        }
        // wildcard search for placeholder groups (model/colour was missing in the raw text)
        if (allowModelWildcard || allowColorWildcard) {
            analysis.models.forEachIndexed { mi, model ->
                val modelMatches = modelKey == null || TextUtils.key(model.name) == modelKey
                if (!modelMatches) return@forEachIndexed
                model.colors.forEachIndexed { ci, color ->
                    color.items.forEachIndexed { ii, item ->
                        if (TextUtils.key(item.size) != sizeKey) return@forEachIndexed
                        if (qty != null && item.qty != qty) return@forEachIndexed
                        if (allowColorWildcard || allowModelWildcard) return Triple(mi, ci, ii)
                    }
                }
            }
        }
        return null
    }

    private fun addToResult(
        analysis: OrderAnalysis,
        modelKey: String,
        colorName: String,
        item: OrderItem,
        local: OrderAnalysis,
    ): OrderAnalysis {
        val localModel = local.models.firstOrNull { TextUtils.key(it.name) == modelKey }
        val modelIndex = analysis.models.indexOfFirst { TextUtils.key(it.name) == modelKey }

        if (modelIndex < 0) {
            val newModel = ModelGroup(
                id = "m-${modelKey.hashCode()}",
                name = localModel?.name ?: modelKey.uppercase(),
                isNewModel = localModel?.isNewModel ?: false,
                colors = listOf(ColorGroup(id = "c-$modelKey", name = colorName, items = listOf(item))),
                notes = listOf("Model ditambahkan dari parser lokal"),
            )
            return analysis.copy(models = analysis.models + newModel)
        }

        val model = analysis.models[modelIndex]
        val colorIndex = model.colors.indexOfFirst { TextUtils.key(it.name) == TextUtils.key(colorName) }
        val updatedModel = if (colorIndex < 0) {
            model.copy(colors = model.colors + ColorGroup(id = "c-${modelIndex}-${model.colors.size}", name = colorName, items = listOf(item)))
        } else {
            model.copy(
                colors = model.colors.mapIndexed { ci, color ->
                    if (ci != colorIndex) color else color.copy(items = color.items + item)
                },
            )
        }
        return analysis.copy(models = analysis.models.toMutableList().also { it[modelIndex] = updatedModel })
    }

    private fun reorderBy(result: OrderAnalysis, local: OrderAnalysis): OrderAnalysis {
        val byKey = result.models.associateBy { TextUtils.key(it.name) }
        val ordered = mutableListOf<ModelGroup>()
        local.models.forEach { localModel ->
            byKey[TextUtils.key(localModel.name)]?.let { if (ordered.none { m -> m.id == it.id }) ordered += it }
        }
        result.models.forEach { model -> if (ordered.none { it.id == model.id }) ordered += model }
        return result.copy(models = ordered)
    }
}

/** Convenience for callers that only have a nullable AI result. */
fun mergeWithAi(local: OrderAnalysis, ai: OrderAnalysis?): OrderAnalysis =
    if (ai == null) local else AnalysisMerger.merge(local, ai)

private fun PendingLine.withReason(reason: String): PendingLine = copy(reason = reason)

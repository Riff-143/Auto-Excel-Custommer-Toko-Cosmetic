package com.orderlist.ai.domain.analysis

import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.domain.parser.ParseSpec
import com.orderlist.ai.domain.text.ColorKnowledge
import com.orderlist.ai.domain.text.TextUtils

/**
 * Final safety net for any analysis, whether it came from the local parser or from the AI.
 *
 * Guarantees:
 * * no quantity is ever negative, zero, or invented,
 * * identical rows inside one colour are merged (with a note), never silently doubled,
 * * duplicate model/colour groups are merged by *exact* key only - two different models are
 *   never fused,
 * * unresolved rows stay in [OrderAnalysis.pending],
 * * everything is re-indexed so the editor has stable ids.
 */
object AnalysisValidator {

    fun validate(
        analysis: OrderAnalysis,
        knownModels: Set<String> = emptySet(),
        knownColors: Set<String> = emptySet(),
        catalogAvailable: Boolean = knownModels.isNotEmpty() || knownColors.isNotEmpty(),
    ): OrderAnalysis {
        val warnings = analysis.warnings.toMutableList()
        var mergedColors = 0
        var mergedModels = 0
        var droppedBlank = 0

        val normalizedModels = mutableListOf<ModelGroup>()
        val modelIndexByKey = mutableMapOf<String, Int>()

        analysis.models.forEach { rawModel ->
            val modelName = TextUtils.displayName(rawModel.name).ifBlank { "TANPA MODEL" }
            if (modelName == "TANPA MODEL") {
                warnings += "Ada pesanan tanpa nama model. Lengkapi nama model sebelum export."
            }
            val modelKey = TextUtils.key(modelName)
            val typoModel = suggestModel(modelName, knownModels)
            val isNewModel = rawModel.isNewModel || (catalogAvailable && knownModels.isNotEmpty() && knownModels.none { TextUtils.key(it) == modelKey })

            val colors = mutableListOf<ColorGroup>()
            rawModel.colors.forEach { rawColor ->
                val colorName = ColorKnowledge.normalize(rawColor.name).ifBlank { "TANPA WARNA" }
                val colorKey = TextUtils.key(colorName)
                val typoSuggestion = ColorKnowledge.typoSuggestion(colorName)
                val isNewColor = rawColor.isNewColor ||
                    (catalogAvailable && knownColors.isNotEmpty() && knownColors.none { TextUtils.key(it) == colorKey }) ||
                    (!ColorKnowledge.isKnown(colorName) && typoSuggestion == null && colorName != "TANPA WARNA")

                val items = mutableListOf<OrderItem>()
                val seen = mutableMapOf<String, Int>()
                rawColor.items.forEach { rawItem ->
                    val size = normalizeSize(rawItem.size)
                    val qty = rawItem.qty
                    val flags = rawItem.flags.toMutableSet()
                    val notes = mutableListOf<String>()

                    if (size.isBlank()) {
                        flags += ItemFlag.SIZE_UNKNOWN
                        flags += ItemFlag.NEEDS_REVIEW
                    }
                    when {
                        qty == null -> {
                            flags += ItemFlag.QTY_UNKNOWN
                            flags += ItemFlag.NEEDS_REVIEW
                        }
                        qty <= 0 -> {
                            flags += ItemFlag.QTY_UNKNOWN
                            flags += ItemFlag.NEEDS_REVIEW
                            notes += "Qty tertulis $qty"
                        }
                        qty > ParseSpec.QTY_RANGE.last -> {
                            flags += ItemFlag.NEEDS_REVIEW
                            notes += "Qty $qty tidak wajar, mohon diperiksa"
                        }
                    }
                    if (size.isNotBlank()) {
                        val numbers = Regex("""\d{1,2}""").findAll(size).mapNotNull { it.value.toIntOrNull() }.toList()
                        if (numbers.isNotEmpty() && numbers.any { it !in ParseSpec.SIZE_RANGE }) {
                            flags += ItemFlag.NEEDS_REVIEW
                            notes += "Ukuran $size di luar rentang umum 15-50"
                        }
                    }
                    if (!ColorKnowledge.isKnown(colorName) && typoSuggestion != null) {
                        flags += ItemFlag.TYPO_SUSPECTED
                    }
                    if (isNewColor) flags += ItemFlag.NEW_COLOR
                    if (isNewModel) flags += ItemFlag.NEW_MODEL

                    if (size.isBlank() && qty == null) {
                        droppedBlank += 1
                        return@forEach
                    }

                    val safeQty = qty?.takeIf { it in ParseSpec.QTY_RANGE }
                    val dedupeKey = "$size|${safeQty ?: "-"}"
                    val existing = seen[dedupeKey]
                    if (existing != null) {
                        val previous = items[existing]
                        items[existing] = previous.copy(
                            flags = previous.flags + (flags - ItemFlag.NEEDS_REVIEW),
                            note = listOf(previous.note, rawItem.note).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                        )
                        mergedColors += 1
                    } else {
                        seen[dedupeKey] = items.size
                        items += OrderItem(
                            id = rawItem.id,
                            size = size,
                            qty = safeQty,
                            note = (listOf(rawItem.note) + notes).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                            flags = flags,
                            sourceLine = rawItem.sourceLine,
                            lineNumber = rawItem.lineNumber,
                            confidence = rawItem.confidence,
                        )
                    }
                }

                if (items.isEmpty()) return@forEach

                val existingColorIndex = colors.indexOfFirst { TextUtils.key(it.name) == colorKey }
                if (existingColorIndex >= 0) {
                    val existing = colors[existingColorIndex]
                    colors[existingColorIndex] = existing.copy(items = existing.items + items)
                    mergedColors += 1
                } else {
                    colors += ColorGroup(
                        id = rawColor.id,
                        name = colorName,
                        isNewColor = isNewColor,
                        items = items,
                    )
                }
            }

            if (colors.isEmpty()) return@forEach

            val existingModelIndex = modelIndexByKey[modelKey]
            if (existingModelIndex != null) {
                val existing = normalizedModels[existingModelIndex]
                var mergedColorList = existing.colors
                colors.forEach { newColor ->
                    val idx = mergedColorList.indexOfFirst { TextUtils.key(it.name) == TextUtils.key(newColor.name) }
                    mergedColorList = if (idx >= 0) {
                        mergedColorList.mapIndexed { ci, color ->
                            if (ci != idx) color else color.copy(items = color.items + newColor.items)
                        }
                    } else {
                        mergedColorList + newColor
                    }
                }
                normalizedModels[existingModelIndex] = existing.copy(colors = mergedColorList)
                mergedModels += 1
            } else {
                modelIndexByKey[modelKey] = normalizedModels.size
                normalizedModels += ModelGroup(
                    id = rawModel.id,
                    name = modelName,
                    isNewModel = isNewModel,
                    originalName = rawModel.originalName,
                    colors = colors,
                    notes = (rawModel.notes + listOfNotNull(typoModel?.let { "Mungkin model: $it" })).distinct(),
                )
            }
        }

        if (mergedColors > 0) warnings += "$mergedColors baris/grup warna duplikat digabung."
        if (mergedModels > 0) warnings += "$mergedModels model duplikat digabung."
        if (droppedBlank > 0) warnings += "$droppedBlank baris kosong tanpa ukuran & qty diabaikan."

        val normalizedPending = analysis.pending.map { pending ->
            PendingLine(
                id = pending.id,
                originalText = pending.originalText.trim(),
                reason = pending.reason,
                lineNumber = pending.lineNumber,
                contextModel = pending.contextModel,
                contextColor = pending.contextColor,
                suggestedModel = pending.suggestedModel,
                suggestedColor = pending.suggestedColor,
                suggestedSize = pending.suggestedSize?.let { normalizeSize(it) }?.takeIf { it.isNotBlank() },
                suggestedQty = pending.suggestedQty?.takeIf { it > 0 },
                dismissed = pending.dismissed,
            )
        }.filter { it.originalText.isNotBlank() }

        // stable ids for the editor
        val reindexed = normalizedModels.mapIndexed { mi, model ->
            model.copy(
                id = "m$mi",
                colors = model.colors.mapIndexed { ci, color ->
                    color.copy(
                        id = "m${mi}c$ci",
                        items = color.items.mapIndexed { ii, item -> item.copy(id = "m${mi}c${ci}i$ii") },
                    )
                },
            )
        }

        return analysis.copy(
            models = reindexed,
            pending = normalizedPending,
            warnings = warnings.distinct(),
        )
    }

    fun normalizeSize(size: String): String {
        var value = TextUtils.collapseSpaces(TextUtils.normalizeRaw(size))
            .replace(Regex("""\s*[-–—/]\s*"""), "-")
            .replace(Regex("""\s*,\s*"""), ",")
            .trim(' ', '-', ',', ':', '=')
        value = value.uppercase()
        return value
    }

    private fun suggestModel(name: String, knownModels: Set<String>): String? {
        if (knownModels.isEmpty() || name.isBlank()) return null
        val key = TextUtils.key(name)
        if (knownModels.any { TextUtils.key(it) == key }) return null
        var best: String? = null
        var bestScore = 0.0
        knownModels.forEach { candidate ->
            val score = TextUtils.similarity(key, TextUtils.key(candidate))
            if (score in 0.85..0.999 && score > bestScore) {
                best = candidate
                bestScore = score
            }
        }
        return best
    }
}

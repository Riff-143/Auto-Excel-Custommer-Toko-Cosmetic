package com.orderlist.ai.data.remote

import com.orderlist.ai.domain.model.AnalysisSource
import com.orderlist.ai.domain.model.ColorGroup
import com.orderlist.ai.domain.model.ItemFlag
import com.orderlist.ai.domain.model.ModelGroup
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.model.OrderItem
import com.orderlist.ai.domain.model.PendingLine
import com.orderlist.ai.domain.text.ColorKnowledge
import com.orderlist.ai.domain.text.TextUtils

/** Converts the backend JSON contract into the domain model. */
object AiAnalysisMapper {

    fun toAnalysis(
        dto: AiAnalyzeResponse,
        rawText: String,
        customerName: String,
        clock: () -> Long = { System.currentTimeMillis() },
    ): OrderAnalysis {
        val models = dto.models.mapIndexed { mi, modelDto ->
            val name = TextUtils.displayName(modelDto.name).ifBlank { "TANPA MODEL" }
            val colors = modelDto.colors.mapIndexed { ci, colorDto ->
                val colorName = ColorKnowledge.normalize(colorDto.name).ifBlank { "TANPA WARNA" }
                val items = colorDto.items.mapIndexed { ii, itemDto ->
                    val flags = mutableSetOf<ItemFlag>()
                    if (modelDto.isNew || TextUtils.key(name) == TextUtils.key("TANPA MODEL")) flags += ItemFlag.NEW_MODEL
                    if (colorDto.isNew || TextUtils.key(colorName) == TextUtils.key("TANPA WARNA")) flags += ItemFlag.NEW_COLOR
                    if (itemDto.size.isBlank()) flags += ItemFlag.SIZE_UNKNOWN
                    if (itemDto.qty == null || itemDto.qty <= 0) flags += ItemFlag.QTY_UNKNOWN
                    if (ItemFlag.SIZE_UNKNOWN in flags || ItemFlag.QTY_UNKNOWN in flags) flags += ItemFlag.NEEDS_REVIEW
                    if (ColorKnowledge.typoSuggestion(colorName) != null) flags += ItemFlag.TYPO_SUSPECTED
                    OrderItem(
                        id = "m${mi}c${ci}i$ii",
                        size = itemDto.size.trim(),
                        qty = itemDto.qty?.takeIf { it > 0 },
                        note = itemDto.note.trim(),
                        flags = flags,
                        sourceLine = itemDto.sourceLine.trim(),
                        lineNumber = itemDto.lineNumber,
                        confidence = itemDto.confidence.coerceIn(0f, 1f),
                    )
                }
                ColorGroup(
                    id = "m${mi}c$ci",
                    name = colorName,
                    isNewColor = colorDto.isNew,
                    items = items,
                )
            }
            ModelGroup(
                id = "m$mi",
                name = name,
                isNewModel = modelDto.isNew,
                colors = colors,
                notes = listOf(modelDto.note).filter { it.isNotBlank() },
            )
        }

        val pending = dto.pending.mapIndexed { index, dtoPending ->
            PendingLine(
                id = "p${index + 1}",
                originalText = dtoPending.originalText.trim(),
                reason = dtoPending.reason.ifBlank { "Baris tidak dapat dipahami" },
                lineNumber = dtoPending.lineNumber,
            )
        }.filter { it.originalText.isNotBlank() }

        val engineName = listOfNotNull(dto.provider, dto.model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "AI" }

        return OrderAnalysis(
            customerName = dto.customerName?.trim().orEmpty().ifBlank { customerName },
            sourceText = rawText,
            models = models.filter { model -> model.colors.any { it.items.isNotEmpty() } },
            pending = pending,
            warnings = dto.warnings.filter { it.isNotBlank() },
            source = AnalysisSource.AI,
            engineName = engineName,
            createdAt = clock(),
        )
    }
}

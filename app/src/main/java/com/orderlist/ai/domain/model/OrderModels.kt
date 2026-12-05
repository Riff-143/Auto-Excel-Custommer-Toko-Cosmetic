package com.orderlist.ai.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where the final analysis came from. Shown to the user so nothing is hidden. */
@Serializable
enum class AnalysisSource {
    @SerialName("LOCAL")
    LOCAL,

    @SerialName("AI")
    AI,

    @SerialName("AI_PLUS_LOCAL")
    AI_PLUS_LOCAL,
    ;

    val label: String
        get() = when (this) {
            LOCAL -> "Parser lokal"
            AI -> "AI"
            AI_PLUS_LOCAL -> "AI + verifikasi lokal"
        }
}

/** Flags attached to a single order line. Multiple flags can be active at once. */
@Serializable
enum class ItemFlag {
    /** Line is incomplete / ambiguous and must be confirmed by the user. */
    NEEDS_REVIEW,

    /** Model was never seen before in the catalog. */
    NEW_MODEL,

    /** Colour was never seen before in the catalog. */
    NEW_COLOR,

    /** The colour or the model name looks like a typo of a known value. */
    TYPO_SUSPECTED,

    /** Quantity could not be read - it is NOT guessed. */
    QTY_UNKNOWN,

    /** Size could not be read - it is NOT guessed. */
    SIZE_UNKNOWN,

    /** Line was recovered by the local parser after the AI left it out. */
    ADDED_FROM_LOCAL,

    /** AI and local parser disagree about this line. */
    CONFLICT,
    ;

    val label: String
        get() = when (this) {
            NEEDS_REVIEW -> "Perlu diperiksa"
            NEW_MODEL -> "Model baru"
            NEW_COLOR -> "Warna baru"
            TYPO_SUSPECTED -> "Kemungkinan typo"
            QTY_UNKNOWN -> "Qty belum terbaca"
            SIZE_UNKNOWN -> "Ukuran belum terbaca"
            ADDED_FROM_LOCAL -> "Dipulihkan parser lokal"
            CONFLICT -> "AI vs lokal berbeda"
        }
}

/** One size/quantity line inside a colour. */
@Serializable
data class OrderItem(
    val id: String,
    val size: String = "",
    val qty: Int? = null,
    val note: String = "",
    val flags: Set<ItemFlag> = emptySet(),
    val sourceLine: String = "",
    val lineNumber: Int = 0,
    val confidence: Float = 1f,
) {
    val needsReview: Boolean get() = ItemFlag.NEEDS_REVIEW in flags
    val hasQty: Boolean get() = qty != null && qty > 0

    /** Only real, positive quantities are counted. Never a guessed number. */
    val countableQty: Int get() = qty?.takeIf { it > 0 } ?: 0

    val badges: List<ItemFlag>
        get() = flags.filter { it != ItemFlag.ADDED_FROM_LOCAL }.sortedBy { it.ordinal }
}

/** Several sizes sharing one colour of one model. */
@Serializable
data class ColorGroup(
    val id: String,
    val name: String,
    val isNewColor: Boolean = false,
    val items: List<OrderItem> = emptyList(),
) {
    val totalQty: Int get() = items.sumOf { it.countableQty }
    val sizes: Int get() = items.size
    val needsReview: Boolean get() = items.any { it.needsReview } || items.isEmpty()
}

/** One sandal model, with all colours ordered for it. */
@Serializable
data class ModelGroup(
    val id: String,
    val name: String,
    val isNewModel: Boolean = false,
    val originalName: String? = null,
    val colors: List<ColorGroup> = emptyList(),
    val notes: List<String> = emptyList(),
) {
    val totalQty: Int get() = colors.sumOf { it.totalQty }
    val sizes: Int get() = colors.sumOf { it.sizes }
    val needsReview: Boolean get() = colors.any { it.needsReview }
}

/** A raw line the app could not interpret - always preserved verbatim. */
@Serializable
data class PendingLine(
    val id: String,
    val originalText: String,
    val reason: String,
    val lineNumber: Int = 0,
    val contextModel: String? = null,
    val contextColor: String? = null,
    val suggestedModel: String? = null,
    val suggestedColor: String? = null,
    val suggestedSize: String? = null,
    val suggestedQty: Int? = null,
    val dismissed: Boolean = false,
)

/** The full, editable result of reading one WhatsApp order text. */
@Serializable
data class OrderAnalysis(
    val customerName: String = "",
    val sourceText: String = "",
    val models: List<ModelGroup> = emptyList(),
    val pending: List<PendingLine> = emptyList(),
    val warnings: List<String> = emptyList(),
    val source: AnalysisSource = AnalysisSource.LOCAL,
    val engineName: String = "Parser lokal",
    val createdAt: Long = 0L,
) {
    val totalQty: Int get() = models.sumOf { it.totalQty }

    val totalSizes: Int get() = models.sumOf { it.sizes }

    val totalColors: Int get() = models.sumOf { it.colors.size }

    val activePending: List<PendingLine> get() = pending.filterNot { it.dismissed }

    val needsReviewCount: Int
        get() = activePending.size + models.sumOf { model ->
            model.colors.sumOf { color -> color.items.count { it.needsReview } }
        }

    val newModelCount: Int get() = models.count { it.isNewModel }
    val newColorCount: Int get() = models.sumOf { m -> m.colors.count { it.isNewColor } }
    val unknownQtyCount: Int
        get() = models.sumOf { m -> m.colors.sumOf { c -> c.items.count { it.qty == null } } }

    val isEmpty: Boolean get() = models.isEmpty() && activePending.isEmpty()

    /** Warning text used in the UI and in the Excel export when totals are not final. */
    val totalsWarning: String?
        get() = when {
            needsReviewCount > 0 ->
                "$needsReviewCount data perlu diperiksa. Total di bawah dapat berubah setelah data dilengkapi."
            unknownQtyCount > 0 ->
                "$unknownQtyCount baris belum memiliki jumlah. Baris tersebut tidak dihitung dalam total."
            else -> null
        }
}

/** Flattened view used by tables, summaries and the Excel writer. */
data class FlatItem(
    val model: ModelGroup,
    val color: ColorGroup,
    val item: OrderItem,
    val modelIndex: Int,
    val colorIndex: Int,
    val itemIndex: Int,
)

fun OrderAnalysis.flatItems(): List<FlatItem> = buildList {
    models.forEachIndexed { mi, model ->
        model.colors.forEachIndexed { ci, color ->
            color.items.forEachIndexed { ii, item ->
                add(FlatItem(model, color, item, mi, ci, ii))
            }
        }
    }
}

fun OrderAnalysis.modelNames(): List<String> = models.map { it.name }

/** Deep copy helpers used by the editor so every change produces a fresh immutable state. */
fun OrderAnalysis.updateItem(
    modelIndex: Int,
    colorIndex: Int,
    itemIndex: Int,
    transform: (OrderItem) -> OrderItem,
): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        if (mi != modelIndex) model else model.copy(
            colors = model.colors.mapIndexed { ci, color ->
                if (ci != colorIndex) color else color.copy(
                    items = color.items.mapIndexed { ii, item ->
                        if (ii != itemIndex) item else transform(item)
                    },
                )
            },
        )
    },
)

fun OrderAnalysis.removeItem(modelIndex: Int, colorIndex: Int, itemIndex: Int): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        if (mi != modelIndex) model else model.copy(
            colors = model.colors.mapIndexed { ci, color ->
                if (ci != colorIndex) color else color.copy(
                    items = color.items.filterIndexed { ii, _ -> ii != itemIndex },
                )
            }.filterNot { it.items.isEmpty() },
        )
    },
)

fun OrderAnalysis.addItem(modelIndex: Int, colorIndex: Int, item: OrderItem): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        if (mi != modelIndex) model else model.copy(
            colors = model.colors.mapIndexed { ci, color ->
                if (ci != colorIndex) color else color.copy(items = color.items + item)
            },
        )
    },
)

fun OrderAnalysis.renameModel(modelIndex: Int, newName: String): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        if (mi != modelIndex) model else model.copy(name = newName.trim(), isNewModel = false)
    },
)

fun OrderAnalysis.renameColor(modelIndex: Int, colorIndex: Int, newName: String): OrderAnalysis = copy(
    models = models.mapIndexed { mi, model ->
        if (mi != modelIndex) model else model.copy(
            colors = model.colors.mapIndexed { ci, color ->
                if (ci != colorIndex) color else color.copy(name = newName.trim(), isNewColor = false)
            },
        )
    },
)

/** Moves an item into another model (and optionally another colour). */
fun OrderAnalysis.moveItem(
    modelIndex: Int,
    colorIndex: Int,
    itemIndex: Int,
    targetModelIndex: Int,
    targetColorIndex: Int,
): OrderAnalysis {
    val item = models.getOrNull(modelIndex)?.colors?.getOrNull(colorIndex)?.items?.getOrNull(itemIndex)
        ?: return this
    val targetColorName = models.getOrNull(targetModelIndex)?.colors?.getOrNull(targetColorIndex)?.name
        ?: models.getOrNull(modelIndex)?.colors?.getOrNull(colorIndex)?.name
        ?: "TANPA WARNA"

    val withoutItem = removeItem(modelIndex, colorIndex, itemIndex)
    val targetModel = withoutItem.models.getOrNull(targetModelIndex) ?: return withoutItem
    val existingColorIndex = targetModel.colors.indexOfFirst { it.name.equals(targetColorName, ignoreCase = true) }

    return if (existingColorIndex >= 0) {
        withoutItem.addItem(targetModelIndex, existingColorIndex, item)
    } else {
        withoutItem.copy(
            models = withoutItem.models.mapIndexed { mi, model ->
                if (mi != targetModelIndex) model else model.copy(
                    colors = model.colors + ColorGroup(
                        id = "c-${System.currentTimeMillis()}-${model.colors.size}",
                        name = targetColorName,
                        items = listOf(item),
                    ),
                )
            },
        )
    }
}

fun OrderAnalysis.dismissPending(pendingId: String): OrderAnalysis = copy(
    pending = pending.map { if (it.id == pendingId) it.copy(dismissed = true) else it },
)

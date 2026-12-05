package com.orderlist.ai.data.repo

import com.orderlist.ai.data.local.CatalogColorEntity
import com.orderlist.ai.data.local.CatalogDao
import com.orderlist.ai.data.local.CatalogModelEntity
import com.orderlist.ai.domain.model.OrderAnalysis
import com.orderlist.ai.domain.text.TextUtils
import kotlinx.coroutines.flow.Flow

/**
 * The shop's own catalog of models and colours.
 *
 * It is *not* a whitelist: unknown models are always kept in the order and simply marked
 * "MODEL BARU" until the user decides to remember them.
 */
class CatalogRepository(
    private val dao: CatalogDao,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    val models: Flow<List<CatalogModelEntity>> = dao.observeModels()
    val colors: Flow<List<CatalogColorEntity>> = dao.observeColors()

    suspend fun knownModelNames(): Set<String> = dao.modelNames().toSet()

    suspend fun knownColorNames(): Set<String> = dao.colorNames().toSet()

    suspend fun addModel(name: String, source: String = "MANUAL") {
        val display = TextUtils.displayName(name)
        if (display.isBlank()) return
        val key = TextUtils.key(display)
        dao.insertModel(
            CatalogModelEntity(
                name = display,
                nameKey = key,
                usageCount = 1,
                createdAt = clock(),
                lastUsedAt = clock(),
                source = source,
            ),
        )
    }

    suspend fun addColor(name: String, source: String = "MANUAL") {
        val display = TextUtils.displayName(name)
        if (display.isBlank()) return
        val key = TextUtils.key(display)
        dao.insertColor(
            CatalogColorEntity(
                name = display,
                nameKey = key,
                usageCount = 1,
                createdAt = clock(),
                lastUsedAt = clock(),
                source = source,
            ),
        )
    }

    /** Remembers every model/colour of an approved order (used by "Simpan ke katalog"). */
    suspend fun rememberAnalysis(analysis: OrderAnalysis) {
        val now = clock()
        analysis.models.forEach { model ->
            val key = TextUtils.key(model.name)
            if (key.isBlank()) return@forEach
            dao.insertModel(
                CatalogModelEntity(
                    name = model.name,
                    nameKey = key,
                    usageCount = 0,
                    createdAt = now,
                    lastUsedAt = now,
                    source = "ORDER",
                ),
            )
            dao.touchModel(key, model.name, now)
            model.colors.forEach { color ->
                val colorKey = TextUtils.key(color.name)
                if (colorKey.isBlank() || color.name == "TANPA WARNA") return@forEach
                dao.insertColor(
                    CatalogColorEntity(
                        name = color.name,
                        nameKey = colorKey,
                        usageCount = 0,
                        createdAt = now,
                        lastUsedAt = now,
                        source = "ORDER",
                    ),
                )
                dao.touchColor(colorKey, color.name, now)
            }
        }
    }

    suspend fun deleteModel(id: Long) = dao.deleteModel(id)

    suspend fun deleteColor(id: Long) = dao.deleteColor(id)

    suspend fun clearAll() {
        dao.clearModels()
        dao.clearColors()
    }
}

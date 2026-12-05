package com.orderlist.ai.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A saved order. The full editable analysis is stored as JSON so nothing is lost. */
@Entity(
    tableName = "orders",
    indices = [Index("customerName"), Index("createdAt")],
)
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerName: String,
    val rawText: String,
    val analysisJson: String,
    val totalQty: Int,
    val totalModels: Int,
    val totalColors: Int,
    val totalSizes: Int,
    val needsReview: Int,
    val engine: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A generated Excel file for an order. */
@Entity(
    tableName = "exports",
    foreignKeys = [
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("orderId"), Index("createdAt")],
)
data class ExportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val totalQty: Int,
    val createdAt: Long,
)

/** Model names the shop has accepted, used to detect "MODEL BARU". */
@Entity(
    tableName = "catalog_models",
    indices = [Index(value = ["nameKey"], unique = true)],
)
data class CatalogModelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val nameKey: String,
    val usageCount: Int = 0,
    val createdAt: Long,
    val lastUsedAt: Long,
    val source: String = "MANUAL",
)

/** Colour names the shop has accepted, used to detect "WARNA BARU". */
@Entity(
    tableName = "catalog_colors",
    indices = [Index(value = ["nameKey"], unique = true)],
)
data class CatalogColorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val nameKey: String,
    val usageCount: Int = 0,
    val createdAt: Long,
    val lastUsedAt: Long,
    val source: String = "MANUAL",
)

/** Aggregated numbers for the dashboard. */
data class OrderStats(
    val totalOrders: Int = 0,
    val totalQty: Int = 0,
    val totalModels: Int = 0,
    val lastOrderAt: Long? = null,
    val lastCustomer: String = "",
    val lastOrderQty: Int = 0,
)

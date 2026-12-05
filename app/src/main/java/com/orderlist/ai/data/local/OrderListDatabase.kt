package com.orderlist.ai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        OrderEntity::class,
        ExportEntity::class,
        CatalogModelEntity::class,
        CatalogColorEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class OrderListDatabase : RoomDatabase() {

    abstract fun orderDao(): OrderDao
    abstract fun exportDao(): ExportDao
    abstract fun catalogDao(): CatalogDao

    companion object {
        private const val NAME = "orderlist.db"

        fun create(context: Context): OrderListDatabase =
            Room.databaseBuilder(context, OrderListDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}

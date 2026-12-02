package com.cinevault.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.cinevault.app.data.local.dao.HistoryDao
import com.cinevault.app.data.local.dao.WatchlistDao
import com.cinevault.app.data.local.entity.HistoryEntity
import com.cinevault.app.data.local.entity.WatchlistEntity

@Database(
    entities = [WatchlistEntity::class, HistoryEntity::class],
    version = 1,
    exportSchema = true
)
abstract class MovieVaultDatabase : RoomDatabase() {
    abstract fun watchlistDao(): WatchlistDao
    abstract fun historyDao(): HistoryDao
}

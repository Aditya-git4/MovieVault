package com.cinevault.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watchlist")
data class WatchlistEntity(
    @PrimaryKey val movieId: String,
    val title: String,
    val posterUrl: String,
    val addedAt: Long = System.currentTimeMillis()
)

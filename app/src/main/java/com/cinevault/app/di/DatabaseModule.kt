package com.cinevault.app.di

import android.content.Context
import androidx.room.Room
import com.cinevault.app.data.local.MovieVaultDatabase
import com.cinevault.app.data.local.dao.HistoryDao
import com.cinevault.app.data.local.dao.WatchlistDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MovieVaultDatabase {
        return Room.databaseBuilder(
            context,
            MovieVaultDatabase::class.java,
            "movie_vault.db"
        ).build()
    }

    @Provides
    fun provideWatchlistDao(database: MovieVaultDatabase): WatchlistDao =
        database.watchlistDao()

    @Provides
    fun provideHistoryDao(database: MovieVaultDatabase): HistoryDao =
        database.historyDao()
}

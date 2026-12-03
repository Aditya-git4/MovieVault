package com.cinevault.app.di

import com.cinevault.app.nativebridge.NativeResolverClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NativeModule {

    @Provides
    @Singleton
    fun provideNativeResolverClient(): NativeResolverClient = NativeResolverClient()
}

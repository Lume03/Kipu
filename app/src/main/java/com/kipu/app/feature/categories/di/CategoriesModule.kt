package com.kipu.app.feature.categories.di

import com.kipu.app.feature.categories.data.OfflineFirstCategoriesRepository
import com.kipu.app.feature.categories.domain.CategoriesRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CategoriesModule {
    @Binds
    @Singleton
    abstract fun bindMerchantDiscoveryRepository(
        impl: com.kipu.app.feature.categories.data.MerchantDiscoveryRepositoryImpl,
    ): com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository


    @Binds
    @Singleton
    abstract fun bindCategoriesRepository(
        impl: OfflineFirstCategoriesRepository,
    ): CategoriesRepository

    @Binds
    @Singleton
    abstract fun bindCategorySyncScheduler(
        impl: com.kipu.app.feature.categories.data.sync.WorkManagerCategorySyncScheduler,
    ): com.kipu.app.feature.categories.data.sync.CategorySyncScheduler

    @Binds
    @Singleton
    abstract fun bindMerchantLogoPrefetcher(
        impl: com.kipu.app.feature.categories.data.sync.CoilMerchantLogoPrefetcher,
    ): com.kipu.app.feature.categories.data.sync.MerchantLogoPrefetcher

    @Binds
    @Singleton
    abstract fun bindMerchantPublishRetryScheduler(
        impl: com.kipu.app.feature.categories.data.sync.WorkManagerMerchantPublishRetryScheduler,
    ): com.kipu.app.feature.categories.data.sync.MerchantPublishRetryScheduler
}

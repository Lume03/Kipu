package com.kipu.app.feature.movements.di

import com.kipu.app.feature.movements.data.OfflineFirstMovementRepository
import com.kipu.app.feature.movements.domain.ExpenseConsumptionRepository
import com.kipu.app.feature.movements.domain.MovementMaintenanceRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MovementsBindingModule {
    @Binds
    abstract fun bindSpeechToText(
        implementation: com.kipu.app.feature.movements.data.AndroidSpeechToText,
    ): com.kipu.app.feature.movements.domain.SpeechToText

    @Binds
    @Singleton
    abstract fun bindMovementRepository(
        impl: OfflineFirstMovementRepository
    ): MovementRepository

    @Binds
    @Singleton
    abstract fun bindMovementRefundRepository(
        impl: OfflineFirstMovementRepository
    ): MovementRefundRepository

    @Binds
    @Singleton
    abstract fun bindMovementMaintenanceRepository(
        impl: OfflineFirstMovementRepository
    ): MovementMaintenanceRepository

    @Binds
    @Singleton
    abstract fun bindExpenseConsumptionRepository(
        impl: OfflineFirstMovementRepository
    ): ExpenseConsumptionRepository

    @Binds
    @Singleton
    abstract fun bindMovementHistoryQueryRepository(
        impl: OfflineFirstMovementRepository
    ): com.kipu.app.feature.movements.domain.MovementHistoryQueryRepository

    @Binds
    @Singleton
    abstract fun bindMovementHistoryAccessPolicy(
        impl: com.kipu.app.feature.movements.domain.DefaultMovementHistoryAccessPolicy
    ): com.kipu.app.feature.movements.domain.MovementHistoryAccessPolicy

    @Binds
    @Singleton
    abstract fun bindMovementEntitlementProvider(
        impl: com.kipu.app.feature.movements.data.PlansMovementEntitlementProvider
    ): com.kipu.app.feature.movements.domain.MovementEntitlementProvider
}

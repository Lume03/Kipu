package com.kipu.app.core.di

import android.content.Context
import androidx.room.Room
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.plans.data.local.PlanPreferencesDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.time.ZoneId
import javax.inject.Qualifier
import javax.inject.Singleton

import androidx.room.withTransaction

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class BusinessZone

val LIMA_BUSINESS_ZONE: ZoneId = ZoneId.of("America/Lima")

@Module @InstallIn(SingletonComponent::class)
object CoreModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context): KipuDatabase =
        Room.databaseBuilder(context, KipuDatabase::class.java, "kipu.db")
            .addCallback(com.kipu.app.core.database.MovementSchemaCallback())
            .addMigrations(
                com.kipu.app.core.database.MIGRATION_1_2,
                com.kipu.app.core.database.MIGRATION_2_3,
                com.kipu.app.core.database.MIGRATION_3_4,
                com.kipu.app.core.database.MIGRATION_4_5,
                com.kipu.app.core.database.MIGRATION_5_6,
                com.kipu.app.core.database.MIGRATION_6_7,
                com.kipu.app.core.database.MIGRATION_7_8,
                com.kipu.app.core.database.MIGRATION_8_9,
                com.kipu.app.core.database.MIGRATION_9_10,
                com.kipu.app.core.database.MIGRATION_10_11,
                com.kipu.app.core.database.MIGRATION_11_12,
                com.kipu.app.core.database.MIGRATION_12_13,
                com.kipu.app.core.database.MIGRATION_13_14,
                com.kipu.app.core.database.MIGRATION_14_15,
                com.kipu.app.core.database.MIGRATION_15_16,
                com.kipu.app.core.database.MIGRATION_16_17,
                com.kipu.app.core.database.MIGRATION_17_18,
                com.kipu.app.core.database.MIGRATION_18_19,
                com.kipu.app.core.database.MIGRATION_19_20,
                com.kipu.app.core.database.MIGRATION_20_21,
                com.kipu.app.core.database.MIGRATION_21_22,
                com.kipu.app.core.database.MIGRATION_22_23,
                com.kipu.app.core.database.MIGRATION_23_24,
                com.kipu.app.core.database.MIGRATION_24_25,
                com.kipu.app.core.database.MIGRATION_BUDGETS_25_26,
                com.kipu.app.core.database.MIGRATION_26_27,
                com.kipu.app.core.database.MIGRATION_27_28,
                com.kipu.app.core.database.MIGRATION_28_29,
                com.kipu.app.core.database.MIGRATION_29_30,
                com.kipu.app.core.database.MIGRATION_30_31,
                com.kipu.app.core.database.MIGRATION_31_32,
                com.kipu.app.core.database.MIGRATION_32_33,
                com.kipu.app.core.database.MIGRATION_33_34,
                com.kipu.app.core.database.MIGRATION_34_35,
                com.kipu.app.core.database.MIGRATION_35_36,
                com.kipu.app.core.database.MIGRATION_36_37,
                com.kipu.app.core.database.MIGRATION_37_38,
                com.kipu.app.core.database.MIGRATION_38_39,
                com.kipu.app.core.database.MIGRATION_39_40,
                com.kipu.app.core.database.MIGRATION_40_41,
                com.kipu.app.core.database.MIGRATION_41_42,
                com.kipu.app.core.database.MIGRATION_42_43,
                com.kipu.app.core.database.MIGRATION_43_44,
                com.kipu.app.core.database.MIGRATION_44_45,
                com.kipu.app.core.database.MIGRATION_45_46,
                com.kipu.app.core.database.MIGRATION_46_47,
                com.kipu.app.core.database.MIGRATION_47_48,
                com.kipu.app.core.database.MIGRATION_48_49,
            )
            .build()

    @Provides @Singleton fun transactionRunner(database: KipuDatabase): com.kipu.app.core.database.DatabaseTransactionRunner =
        object : com.kipu.app.core.database.DatabaseTransactionRunner {
            override suspend operator fun <R> invoke(block: suspend () -> R): R =
                database.withTransaction { block() }
        }

    @Provides fun dao(database: KipuDatabase): PlanPreferencesDao = database.planPreferencesDao()
    @Provides fun budgetDao(database: KipuDatabase): com.kipu.app.feature.budgets.data.local.BudgetDao = database.budgetDao()
    @Provides fun budgetAlertLedgerDao(database: KipuDatabase): com.kipu.app.feature.budgets.data.local.BudgetAlertLedgerDao = database.budgetAlertLedgerDao()
    @Provides fun planQuotaSelectionDao(database: KipuDatabase): com.kipu.app.feature.plans.data.local.PlanQuotaSelectionDao = database.planQuotaSelectionDao()
    @Provides fun featureAccessCacheDao(database: KipuDatabase): com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao = database.featureAccessCacheDao()
    @Provides fun profileDao(database: KipuDatabase): com.kipu.app.feature.settings.data.local.ProfilePreferencesDao = database.profilePreferencesDao()
    @Provides fun permissionConsentDao(database: KipuDatabase): com.kipu.app.feature.settings.data.local.PermissionConsentDao = database.permissionConsentDao()
    @Provides fun deviceAccountSettingsDao(database: KipuDatabase): com.kipu.app.feature.settings.data.local.DeviceAccountSettingsDao = database.deviceAccountSettingsDao()
    @Provides fun accountDao(database: KipuDatabase): com.kipu.app.feature.accounts.data.local.AccountDao = database.accountDao()
    @Provides fun cardDao(database: KipuDatabase): com.kipu.app.feature.accounts.data.local.CardDao = database.cardDao()
    @Provides fun financialMovementDao(database: KipuDatabase): com.kipu.app.feature.accounts.data.local.FinancialMovementDao = database.financialMovementDao()
    @Provides fun instrumentSyncDao(database: KipuDatabase): com.kipu.app.feature.accounts.data.local.InstrumentSyncDao = database.instrumentSyncDao()
    @Provides fun categoryDao(database: KipuDatabase): com.kipu.app.feature.categories.data.local.CategoryDao = database.categoryDao()
    @Provides fun merchantCatalogDao(database: KipuDatabase): com.kipu.app.feature.categories.data.local.MerchantCatalogDao = database.merchantCatalogDao()
    @Provides fun merchantRulesDao(database: KipuDatabase): com.kipu.app.feature.categories.data.local.MerchantRulesDao = database.merchantRulesDao()
    @Provides fun movementDao(database: KipuDatabase): com.kipu.app.feature.movements.data.local.MovementDao = database.movementDao()
    @Provides fun debtDao(database: KipuDatabase): com.kipu.app.feature.debts.data.local.DebtDao = database.debtDao()
    @Provides fun debtOutboxDao(database: KipuDatabase): com.kipu.app.feature.debts.data.local.DebtOutboxDao = database.debtOutboxDao()
    @Provides fun goalDao(database: KipuDatabase): com.kipu.app.feature.goals.data.local.GoalDao = database.goalDao()
    @Provides fun goalOutboxDao(database: KipuDatabase): com.kipu.app.feature.goals.data.local.GoalOutboxDao = database.goalOutboxDao()
    @Provides fun creditDao(database: KipuDatabase): com.kipu.app.feature.accounts.data.local.CreditDao = database.creditDao()
    @Provides fun appNotificationDao(database: KipuDatabase): com.kipu.app.feature.notifications.data.local.AppNotificationDao = database.appNotificationDao()
    @Provides fun reminderScheduleDao(database: KipuDatabase): com.kipu.app.feature.notifications.data.local.ReminderScheduleDao = database.reminderScheduleDao()
    @Provides fun localReminderEventDao(database: KipuDatabase): com.kipu.app.feature.notifications.data.local.LocalReminderEventDao = database.localReminderEventDao()
    @Provides fun notificationSyncOutboxDao(database: KipuDatabase): com.kipu.app.feature.notifications.data.local.NotificationSyncOutboxDao = database.notificationSyncOutboxDao()
    @Provides fun recurrenceDao(database: KipuDatabase): com.kipu.app.feature.recurrences.data.local.RecurrenceDao = database.recurrenceDao()
    @Provides fun recurrenceOutboxDao(database: KipuDatabase): com.kipu.app.feature.recurrences.data.local.RecurrenceOutboxDao = database.recurrenceOutboxDao()
    @Provides @BusinessZone fun businessZone(): ZoneId = LIMA_BUSINESS_ZONE
    @Provides fun clock(): Clock = Clock.systemUTC()
}

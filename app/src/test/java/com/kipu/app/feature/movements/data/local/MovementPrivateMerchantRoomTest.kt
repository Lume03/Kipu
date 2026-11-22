package com.kipu.app.feature.movements.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.categories.data.local.CategoryEntity
import com.kipu.app.feature.categories.data.local.MerchantCatalogEntity
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MovementPrivateMerchantRoomTest {
    @Test
    fun `registration accepts the owner's private merchant and rejects another owner's`() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KipuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            database.accountDao().insert(AccountEntity(
                id = "cash", userId = "owner", creationOperationId = "cash-op", alias = "Efectivo",
                type = "CASH", currency = "PEN", presetId = null, color = null, icon = null,
                initialBalanceMinorUnits = 0L, openedAt = 1L, createdAt = 1L, updatedAt = 1L,
            ))
            database.categoryDao().insertCategory(
                CategoryEntity("category", null, null, "SYSTEM", createdAt = 1L, updatedAt = 1L),
            )
            database.merchantCatalogDao().insertMerchants(listOf(
                MerchantCatalogEntity("private", "Private", "private", lastSyncedAt = 1L, userId = "owner"),
                MerchantCatalogEntity("foreign", "Foreign", "foreign", lastSyncedAt = 1L, userId = "other"),
            ))
            val dao = database.movementDao()
            val source = MovementLocalDataSource(database, dao, BalanceProjectionStore(dao))
            val command = RegisterTransactionCommand(
                idempotencyKey = "private-op", userId = "owner", type = MovementType.EXPENSE,
                amountMinor = 100L, currency = "PEN", sourceAccountId = "cash", categoryId = "category",
                merchantId = "private",
                ignoreSimilarityWarning = true,
            )
            val saved = source.commitTransactionAtomic(command, "private-hash") as RegisterTransactionResult.Success
            assertEquals("private", dao.getTransactionById("owner", saved.transaction.id)?.merchantId)

            val rejected = source.commitTransactionAtomic(
                command.copy(idempotencyKey = "foreign-op", merchantId = "foreign"), "foreign-hash",
            ) as RegisterTransactionResult.ValidationError
            assertEquals("merchant", rejected.field)
        } finally {
            database.close()
        }
    }
}

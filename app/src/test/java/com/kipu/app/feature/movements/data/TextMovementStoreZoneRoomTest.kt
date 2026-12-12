package com.kipu.app.feature.movements.data

import android.app.Application
import androidx.room.Room
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.Category
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.CategoryOrigin
import com.kipu.app.feature.categories.domain.model.CategoryPresentation
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.movements.data.local.TransactionEntity
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.model.MovementSource
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.movements.domain.model.Transaction
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class TextMovementStoreZoneRoomTest {

    @Test
    fun saveUsesLimaBusinessZoneForDuplicateWindowAndOccurredAt() = runBlocking {
        val previousZone = TimeZone.getDefault()
        val db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            KipuDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

            val owner = "61000000-0000-4000-8000-000000000010"
            val userId = UserId(owner)
            val accountId = "61000000-0000-4000-8000-000000000011"
            val categoryId = "61000000-0000-4000-8000-000000000012"
            val date = LocalDate.of(2026, 1, 15)

            db.accountDao().insert(
                AccountEntity(
                    id = accountId,
                    userId = owner,
                    creationOperationId = "op-1",
                    alias = "Efectivo",
                    type = "CASH",
                    currency = "PEN",
                    presetId = null,
                    color = null,
                    icon = null,
                    initialBalanceMinorUnits = 10_000L,
                    openedAt = 1L,
                    createdAt = 1L,
                    updatedAt = 1L,
                ),
            )
            // 22:00 Lima on Jan 15 is Jan 16 12:00 in Asia/Tokyo; only a Lima-zoned window detects this duplicate.
            val limaEveningMillis = date.atTime(22, 0).atZone(LIMA_BUSINESS_ZONE).toInstant().toEpochMilli()
            db.movementDao().insertTransaction(
                TransactionEntity(
                    id = "existing-tx",
                    userId = owner,
                    type = "EXPENSE",
                    amountMinor = 2_500L,
                    currencyCode = "PEN",
                    sourceAccountId = accountId,
                    categoryId = categoryId,
                    occurredAt = limaEveningMillis,
                    status = "CONFIRMED",
                    syncStatus = "SYNCED",
                ),
            )

            val instruments = mockk<ObserveInstruments>()
            every { instruments.observeAccounts(activeOnly = true) } returns flowOf(
                listOf(
                    Account(
                        id = AccountId(accountId),
                        userId = userId,
                        alias = "Efectivo",
                        type = AccountType.CASH,
                        currency = Currency.PEN,
                        initialBalance = Money(10_000L, Currency.PEN),
                        openedAt = Instant.ofEpochMilli(1L),
                    ),
                ),
            )
            every { instruments.observeCards(activeOnly = true) } returns flowOf(emptyList())

            val category = Category(
                id = CategoryId(categoryId),
                ownerId = null,
                parentId = null,
                origin = CategoryOrigin.SYSTEM,
                isActive = true,
                categoryType = CategoryType.EXPENSE,
            )
            val categoriesRepo = mockk<CategoriesRepository>()
            every { categoriesRepo.observePremiumVerified(userId) } returns flowOf(true)
            every { categoriesRepo.observeCategories(userId) } returns flowOf(listOf(category))
            every { categoriesRepo.observeCategoryPresentations(userId) } returns flowOf(
                listOf(CategoryPresentation(category.id, userId, "Comida", "food", "#ffffff")),
            )
            every { categoriesRepo.observeMerchantCatalog() } returns flowOf(emptyList())
            every { categoriesRepo.observeMerchantAliasRules(userId) } returns flowOf(emptyList())
            every { categoriesRepo.observeMerchantCategoryPreferences(userId) } returns flowOf(emptyList())

            val capturedCommand = slot<RegisterTransactionCommand>()
            val registerTransaction = mockk<RegisterTransaction>()
            coEvery { registerTransaction.invoke(capture(capturedCommand)) } answers {
                val cmd = capturedCommand.captured
                RegisterTransactionResult.Success(
                    Transaction(
                        id = "saved-tx",
                        userId = cmd.userId,
                        type = cmd.type,
                        amountMinor = cmd.amountMinor,
                        currency = cmd.currency,
                        sourceAccountId = cmd.sourceAccountId,
                        categoryId = cmd.categoryId,
                        occurredAt = cmd.occurredAt,
                    ),
                )
            }

            val store = TextMovementStore(
                instruments = instruments,
                observeCategories = ObserveCategories(categoriesRepo),
                categories = categoriesRepo,
                database = db,
                registerTransaction = registerTransaction,
                confirmCreditPurchase = mockk(),
                maintenance = mockk(),
                voidTransaction = mockk(),
                syncScheduler = mockk<MovementSyncScheduler>(relaxed = true),
                displayPreferences = mockk(relaxed = true),
            )

            val draft = MovementDraft(
                type = MovementType.EXPENSE,
                date = date,
                amountMinor = 2_500L,
                accountId = accountId,
                categoryId = categoryId,
                currency = Currency.PEN,
            )

            val duplicateFailure = runCatching {
                store.save(owner, listOf(draft), allowDuplicate = false, captureSource = MovementSource.TEXT)
            }.exceptionOrNull()
            assertTrue(
                "Expected DUPLICATE under Lima window, got $duplicateFailure",
                duplicateFailure is TextMovementWriteException && duplicateFailure.issue == TextMovementWriteIssue.DUPLICATE,
            )

            val ids = store.save(owner, listOf(draft), allowDuplicate = true, captureSource = MovementSource.TEXT)
            assertEquals(listOf("saved-tx"), ids)
            assertEquals(
                date,
                Instant.ofEpochMilli(capturedCommand.captured.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate(),
            )
        } finally {
            TimeZone.setDefault(previousZone)
            db.close()
        }
    }
}

package com.kipu.app.core.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.data.local.FinancialMovementEntity
import com.kipu.app.feature.movements.data.local.LedgerEntryEntity
import com.kipu.app.feature.movements.data.local.TransactionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The compensator is the single place that neutralizes a rejected/discarded local command; every
 * caller family (debts, goals, cards, recovery) passes its own reason and must leave no POSTED ghost
 * row in the account stream.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class LocalRejectionCompensatorTest {
    private lateinit var db: KipuDatabase
    private val owner = "owner"
    private val accountId = "account"

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        runBlocking {
            db.accountDao().insert(AccountEntity(accountId, owner, "op", "Efectivo", "CASH", "PEN",
                null, null, null, 0, 1, createdAt = 1, updatedAt = 1))
        }
    }

    @After fun tearDown() = db.close()

    private suspend fun seedPostedFact(id: String) {
        db.movementDao().insertTransaction(TransactionEntity(id, owner, "EXPENSE", 500, "PEN",
            sourceAccountId = accountId, occurredAt = 1, operationKind = "STANDARD"))
        db.movementDao().insertLedgerEntries(listOf(LedgerEntryEntity("entry-$id", owner, id, accountId, "SOURCE", -500, "PEN")))
        db.financialMovementDao().insertRaw(FinancialMovementEntity(id, "op-$id", 0, owner, "EXPENSE", -500, "PEN",
            accountId = accountId, effectiveAt = 1, createdAt = 1))
        assertEquals(1, db.financialMovementDao().observeByAccount(owner, accountId).first().size)
    }

    private fun neutralizeWith(reason: String) = runBlocking {
        seedPostedFact("tx")
        LocalRejectionCompensator(db).neutralize(owner, "tx", reason)
        assertEquals(emptyList<FinancialMovementEntity>(), db.financialMovementDao().observeByAccount(owner, accountId).first())
        assertEquals("VOIDED", db.financialMovementDao().getById(owner, "tx")?.status)
        assertEquals("VOIDED", db.movementDao().getTransactionById(owner, "tx")?.status)
        assertEquals(0L, db.movementDao().getBalanceProjection(owner, accountId)?.balanceMinor)
    }

    @Test fun debtRejectionLeavesNoPostedGhostRow() = neutralizeWith("DEBT_SYNC_FAILED")
    @Test fun goalRejectionLeavesNoPostedGhostRow() = neutralizeWith("GOAL_REJECTED")
    @Test fun cardRejectionLeavesNoPostedGhostRow() = neutralizeWith("CARD_SYNC_FAILED")
    @Test fun recoveryDiscardLeavesNoPostedGhostRow() = neutralizeWith("USER_DELETED_REJECTED_DEBT")

    @Test fun neutralizingTwiceIsIdempotent() = runBlocking {
        seedPostedFact("tx")
        repeat(2) { LocalRejectionCompensator(db).neutralize(owner, "tx", "DEBT_SYNC_FAILED") }
        assertEquals(0L, db.movementDao().getBalanceProjection(owner, accountId)?.balanceMinor)
    }
}

package com.kipu.app.feature.movements.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class MovementLocalDataSourceDebtVoidTest {
    private lateinit var db: KipuDatabase
    private lateinit var dao: MovementDao
    private lateinit var local: MovementLocalDataSource
    private val owner = UUID.randomUUID().toString()

    @Before fun setup() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), KipuDatabase::class.java)
            .allowMainThreadQueries().build()
        dao = db.movementDao()
        local = MovementLocalDataSource(db, dao, BalanceProjectionStore(dao))
        db.accountDao().insert(AccountEntity(
            id = "cash", userId = owner, creationOperationId = "open", alias = "Caja", type = "CASH",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 0,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        ))
    }

    @After fun close() = db.close()

    private suspend fun insertExpense(kind: String, amount: Long): LedgerEntryEntity {
        val id = UUID.randomUUID().toString()
        dao.insertTransaction(TransactionEntity(
            id = id, userId = owner, type = "EXPENSE", amountMinor = amount, currencyCode = "PEN",
            sourceAccountId = "cash", occurredAt = 1, status = "CONFIRMED", syncStatus = "SYNCED",
            operationKind = kind, revision = 1,
        ))
        return LedgerEntryEntity("ledger-$id", owner, id, "cash", "SOURCE", -amount, "PEN", 1)
            .also { dao.insertLedgerEntries(listOf(it)) }
    }

    @Test fun orphanSettlementCannotRefundAccountOrQueueVoid() = runTest {
        for (kind in listOf("DEBT_PAYMENT", "DEBT_AMORTIZATION")) {
            val ledger = insertExpense(kind, 1500)
            val id = ledger.transactionId
            val command = MovementRevisionCommand.Void(UUID.randomUUID().toString(), id, 1L)
            assertEquals(MovementMutationResult.Rejected("SETTLEMENT_EVENT_NOT_FOUND"), local.commitVoidAtomic(owner, command, "hash"))
            assertEquals(listOf(ledger), dao.getLedgerEntriesForTransaction(owner, id))
            val row = requireNotNull(dao.getTransactionById(owner, id))
            assertEquals("SETTLEMENT_EVENT_NOT_FOUND", local.getVoidBlockCode(owner, id))
            assertEquals(mapOf(id to "SETTLEMENT_EVENT_NOT_FOUND"), local.getVoidBlockCodes(owner, listOf(row)))
            assertEquals("CONFIRMED", row.status)
            assertEquals(emptyList<MovementOutboxEntity>(), dao.getAllOutboxForTransaction(owner, id))
        }
    }

    @Test fun voidingLinkedInterestReversesBothLegsAndReopensInstallmentOnlyOnce() = runTest {
        val principal = insertExpense("DEBT_PAYMENT", 1500).transactionId
        val interest = insertExpense("DEBT_AMORTIZATION", 200).transactionId
        val debtDao = db.debtDao()
        debtDao.insertDebt(DebtEntity("debt", owner, "PAYABLE", "Préstamo", 1500, "PEN", "2025-01-01", status = "SETTLED"))
        debtDao.upsertInstallment(DebtInstallmentEntity("quota", owner, "debt", 1, "2025-02-01", 1500, status = "PAID"))
        debtDao.insertEvent(DebtEventEntity(
            id = "payment", userId = owner, debtId = "debt", transactionId = principal, interestTransactionId = interest,
            installmentId = "quota", eventType = "PAYMENT", amountMinor = 1500, principalDeltaMinor = -1500, occurredAt = 1,
        ))
        assertEquals(emptyMap<String, String>(), local.getVoidBlockCodes(owner, listOf(
            requireNotNull(dao.getTransactionById(owner, principal)), requireNotNull(dao.getTransactionById(owner, interest)),
        )))
        assertEquals(-1700L, dao.calculateLedgerSumForAccount(owner, "cash"))
        val command = MovementRevisionCommand.Void(UUID.randomUUID().toString(), interest, 1L)
        assertFalse((local.commitVoidAtomic(owner, command, "hash") as MovementMutationResult.Success).isDuplicate)
        assertTrue((local.commitVoidAtomic(owner, command, "hash") as MovementMutationResult.Success).isDuplicate)
        assertEquals(0L, dao.calculateLedgerSumForAccount(owner, "cash"))
        assertEquals("VOIDED", dao.getTransactionById(owner, principal)?.status)
        assertEquals("VOIDED", dao.getTransactionById(owner, interest)?.status)
        assertEquals("ACTIVE", debtDao.getDebt(owner, "debt")?.status)
        assertEquals("PENDING", debtDao.getInstallment(owner, "debt", "quota")?.status)
        assertEquals(1, dao.getAllOutboxForTransaction(owner, interest).size)
    }

    @Test fun debtMovementMetadataAndLastUsedAccountResolveFromLocalTables() = runTest {
        val principal = insertExpense("DEBT_PAYMENT", 24228).transactionId
        val interest = insertExpense("DEBT_AMORTIZATION", 2616).transactionId
        val debtDao = db.debtDao()
        debtDao.insertDebt(DebtEntity("debt-meta", owner, "PAYABLE", "QA95_YAPECREDITO", 150000, "PEN", "2026-12-15", status = "ACTIVE"))
        debtDao.upsertInstallment(DebtInstallmentEntity("inst-2", owner, "debt-meta", 2, "2027-01-15", 24228, status = "PAID", plannedInterestMinor = 2616))
        debtDao.insertEvent(DebtEventEntity(
            id = "payment-2", userId = owner, debtId = "debt-meta", transactionId = principal, interestTransactionId = interest,
            installmentId = "inst-2", eventType = "PAYMENT", amountMinor = 24228, principalDeltaMinor = -24228, occurredAt = 100L,
        ))
        val rows = listOf(
            requireNotNull(dao.getTransactionById(owner, principal)),
            requireNotNull(dao.getTransactionById(owner, interest)),
        )
        val metadata = local.getDebtMovementMetadata(owner, rows)
        assertEquals("QA95_YAPECREDITO", metadata[principal]?.counterpartyName)
        assertEquals(2, metadata[principal]?.installmentNumber)
        assertFalse(requireNotNull(metadata[principal]).isInterest)
        assertEquals("QA95_YAPECREDITO", metadata[interest]?.counterpartyName)
        assertEquals(2, metadata[interest]?.installmentNumber)
        assertTrue(requireNotNull(metadata[interest]).isInterest)
        assertEquals("cash", dao.observeLastUsedDebtAccountId(owner, "debt-meta").first())
    }
}

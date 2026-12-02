package com.kipu.app.feature.statements

import androidx.room.withTransaction
import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.capture.domain.CaptureRegistrationReceipts
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.usecase.ResolvePreferredCategory
import com.kipu.app.feature.movements.data.local.TransactionEntity
import com.kipu.app.feature.statements.data.local.RoomStatementImportMatching
import com.kipu.app.feature.statements.data.local.RoomStatementImportStore
import com.kipu.app.feature.statements.domain.*
import com.kipu.app.testing.CreditDatabaseFixture
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HistoricalStatementImportTest {
    private lateinit var fixture: CreditDatabaseFixture
    private lateinit var store: RoomStatementImportStore
    private lateinit var confirm: ConfirmStatementImport
    private lateinit var matching: RoomStatementImportMatching
    private val opened = LocalDate.of(2026, 7, 10)
    private val purchaseDate = LocalDate.of(2026, 4, 18)
    private val source = AccountId("61000000-0000-4000-8000-000000000080")
    private val purchaseAmount = 60000L

    @Before fun setup() {
        fixture = CreditDatabaseFixture()
        val db = fixture.db
        db.openHelper.writableDatabase.execSQL("UPDATE cards SET created_at=? WHERE id=?",
            arrayOf<Any>(at(opened).toEpochMilli() * 1000L, fixture.cardId.value))
        matching = RoomStatementImportMatching(db.cardDao(), db.statementImportMatchingDao(),
            ObserveInstruments(fixture.repository), db.creditDao())
        store = RoomStatementImportStore(db, db.statementImportDao(),
            Clock.fixed(at(opened), ZoneOffset.UTC), matching)
        val categories = mockk<CategoriesRepository> {
            every { observePremiumVerified(UserId(fixture.owner)) } returns flowOf(false)
        }
        val prepare = PrepareStatementImportReview(store, categories, ResolvePreferredCategory(categories), mockk(), mockk())
        val transactions = object : DatabaseTransactionRunner {
            override suspend fun <R> invoke(block: suspend () -> R): R = db.withTransaction { block() }
        }
        confirm = ConfirmStatementImport(store, StatementImportAccess { true }, matching,
            ConfirmCreditPurchase(fixture.repository), PayCreditCard(fixture.repository), mockk(), mockk(),
            mockk(), CaptureRegistrationReceipts { _, _ -> null }, prepare, transactions, mockk())
    }

    @After fun close() = fixture.close()

    @Test fun `six cycles reconcile one historical purchase and keep its debt and ledger untouched`() = runBlocking {
        var purchase: String? = null
        for (number in 1..6) {
            val draft = createDraft("cycle-$number", number, listOf(installment(number)))
            val pending = store.observe(fixture.owner, draft.id).first()!!.lines.single()
            assertTrue(pending.historical)
            if (number > 1) assertEquals(purchase, pending.matchedMovement?.id)
            val result = confirm(fixture.owner, draft.id)
            assertTrue(result.failed.toString(), result.completed)
            assertEquals(1, result.summary?.installmentsMarked)
            val saved = store.observe(fixture.owner, draft.id).first()!!.lines.single()
            if (number == 1) {
                purchase = saved.registeredMovementId
                assertEquals(1, result.summary?.historicalCount)
                assertEquals(5, result.summary?.installmentsScheduled)
                val key = StatementResolutionKey.of(draft.statementFingerprint, pending.lineFingerprint)
                val command = fixture.db.instrumentSyncDao().getByOperationId(fixture.owner, key)
                assertEquals(3, command?.contractVersion)
                assertTrue(command!!.payloadJson.contains("\"statement_historical\":true"))
            } else {
                assertEquals(purchase, saved.registeredMovementId)
                assertEquals(1, result.summary?.linkedCount)
            }
            assertEquals(0L, result.summary?.kipuDebt?.get(Currency.PEN))
        }
        val id = requireNotNull(purchase)
        val dao = fixture.db.movementDao()
        assertTrue(dao.getLedgerEntriesForTransaction(fixture.owner, id).isEmpty())
        assertTrue(dao.getTransactionById(fixture.owner, id)!!.statementHistorical)
        val rows = fixture.db.creditDao().getInstallmentsForTransaction(fixture.owner, id)
        assertEquals(purchaseAmount, rows.sumOf { it.principalMinor })
        assertEquals(6, rows.count { it.statementAmountVerified })
        assertTrue(rows.all { it.teaBps == 9189 && it.interestMinor == 1234L })
        val expenses = fixture.db.analyticsDao().observeExpenses(fixture.owner, 0, Long.MAX_VALUE).first()
        assertEquals(1, expenses.count { it.merchantProvisionalText == "Tienda Prisma" })
    }

    @Test fun `mid plan entry schedules remaining bills and a historical payment leaves the origin unchanged`() = runBlocking {
        fixture.repository.createLiquidAccount(Account(source, UserId(fixture.owner), "Ahorro",
            AccountType.SAVINGS, Currency.PEN, initialBalance = Money(25000, Currency.PEN), openedAt = at(opened)),
            fixture.operation()).getOrThrow()
        val lines = listOf(installment(3), importLine("payment", kind = StatementLineKind.CARD_PAYMENT)
            .copy(occurredDate = purchaseDate, amountMinor = 1234))
        val draft = createDraft("partial", 3, lines)
        val payment = store.observe(fixture.owner, draft.id).first()!!.lines.last()
        store.editLine(fixture.owner, payment.id, StatementImportLineEdit(payment.description, payment.amountMinor,
            payment.occurredDate, null, payment.kind, sourceAccountId = source.value))
        val result = confirm(fixture.owner, draft.id)
        assertTrue(result.failed.toString(), result.completed)
        assertEquals(3, result.summary?.installmentsMarked)
        assertEquals(3, result.summary?.installmentsScheduled)
        assertEquals(1, result.summary?.skippedCount)
        assertEquals(25000L, fixture.db.financialMovementDao().getAccountBalance(fixture.owner, source.value))
        assertTrue(fixture.db.creditDao().getOutstandingInstallmentsForCard(fixture.owner, fixture.cardId.value).isEmpty())
        val upcoming = fixture.repository.observeUpcomingCardInstallments(fixture.owner).first()
        assertEquals(listOf(4, 5, 6), upcoming.map { it.installmentNumber })
    }

    @Test fun `matches manual merchant and existing payment but accepts different merchant at the same price`() = runBlocking {
        val owner = fixture.owner
        val date = opened.plusDays(1)
        val credit = ConfirmCreditPurchase(fixture.repository)
        val purchaseOp = fixture.operation()
        credit(fixture.cardId, Money(8000, Currency.PEN), "Cafe Nube", at(date), categoryId = fixture.categoryId,
            operationId = purchaseOp).getOrThrow()
        val purchase = fixture.db.movementDao().getReceipt(owner, purchaseOp.value)!!.transactionId
        fixture.repository.createLiquidAccount(Account(source, UserId(owner), "Ahorro",
            AccountType.SAVINGS, Currency.PEN, initialBalance = Money(25000, Currency.PEN), openedAt = at(opened)),
            fixture.operation()).getOrThrow()
        val payOp = fixture.operation()
        fixture.repository.payCreditCard(fixture.cardId, source, Money(3000, Currency.PEN), at(date), payOp).getOrThrow()
        val payment = fixture.db.movementDao().getReceipt(owner, payOp.value)!!.transactionId
        val same = importLine("same").copy(occurredDate = date, description = "IZI*CAFÉ NUBE 001", amountMinor = 8000)
        val different = same.copy(fingerprint = "different", description = "Cine Faro")
        val paid = importLine("paid", kind = StatementLineKind.CARD_PAYMENT)
            .copy(occurredDate = date, description = "PAGO APP", amountMinor = 3000)
        val draft = createDraft("manual", 4, listOf(same, different, paid))
        val lines = store.observe(owner, draft.id).first()!!.lines
        assertEquals(purchase, lines[0].matchedMovement?.id)
        assertFalse(lines[0].selected)
        assertNull(lines[1].matchedMovement)
        assertTrue(lines[1].selected)
        assertEquals(payment, lines[2].matchedMovement?.id)
        assertEquals(source.value, lines[2].suggestedSourceAccountId)
        assertEquals(source.value, matching.preferredPaymentAccount(owner, fixture.cardId.value, Currency.PEN))
        assertTrue(store.setDuplicateDecision(owner, lines[0].id, StatementDuplicateDecision.LINK))
        val result = confirm(owner, draft.id)
        assertTrue(result.failed.toString(), result.completed)
        assertEquals(2, result.summary?.linkedCount)
        assertEquals(1, result.summary?.newCount)
        assertEquals(13000L, result.summary?.kipuDebt?.get(Currency.PEN))
        assertEquals(22000L, fixture.db.financialMovementDao().getAccountBalance(owner, source.value))
    }

    @Test fun `identifies an imported savings debit only if its payment description identifies the card`() = runBlocking {
        val date = opened.plusDays(1)
        fixture.repository.createLiquidAccount(Account(source, UserId(fixture.owner), "Ahorro",
            AccountType.SAVINGS, Currency.PEN, initialBalance = Money(25000, Currency.PEN), openedAt = at(opened)),
            fixture.operation()).getOrThrow()
        fixture.db.movementDao().insertTransaction(TransactionEntity("savings-payment", fixture.owner, "EXPENSE",
            3000, "PEN", sourceAccountId = source.value, note = "PAGO TARJETA DE CRÉDITO 1234", occurredAt = at(date).toEpochMilli()))
        val paid = importLine("paid", kind = StatementLineKind.CARD_PAYMENT).copy(occurredDate = date, amountMinor = 3000)
        val draft = createDraft("savings", 4, listOf(paid))
        val line = store.observe(fixture.owner, draft.id).first()!!.lines.single()
        assertEquals("savings-payment", line.matchedMovement?.id)
        assertEquals(1, confirm(fixture.owner, draft.id).summary?.linkedCount)
    }

    @Test fun `a linked live plan keeps one principal posting and updates its terms from the quoted bill`() = runBlocking {
        val date = opened.plusDays(1)
        val operation = fixture.operation()
        ConfirmCreditPurchase(fixture.repository)(fixture.cardId, Money(purchaseAmount, Currency.PEN), "Tienda Prisma",
            at(date), 6, operation, fixture.categoryId).getOrThrow()
        val id = requireNotNull(fixture.db.movementDao().getReceipt(fixture.owner, operation.value)?.transactionId)
        val draft = createDraft("live-plan", 4, listOf(installment(1).copy(occurredDate = date, processDate = date)))
        val line = store.observe(fixture.owner, draft.id).first()!!.lines.single()
        assertEquals(id, line.matchedMovement?.id)
        assertTrue(store.setDuplicateDecision(fixture.owner, line.id, StatementDuplicateDecision.LINK))
        val result = confirm(fixture.owner, draft.id)
        assertTrue(result.failed.toString(), result.completed)
        assertEquals(1, result.summary?.linkedCount)
        assertEquals(-purchaseAmount, fixture.db.movementDao().getLedgerEntriesForTransaction(fixture.owner, id).single().signedAmountMinor)
        val installments = fixture.db.creditDao().getInstallmentsForTransaction(fixture.owner, id)
        assertEquals(1234L, installments.first().interestMinor)
        assertTrue(installments.drop(1).all { it.teaBps == 9189 && it.interestMinor > 0L })
        assertEquals(purchaseAmount, installments.sumOf { it.principalMinor })
        assertEquals(installments.sumOf { it.principalMinor + it.interestMinor }, result.summary?.kipuDebt?.get(Currency.PEN))
    }

    @Test fun `foreign currency remains available in historical analysis and the calendar`() = runBlocking {
        val draft = createDraft("historical-usd", 3, listOf(installment(3).copy(currency = Currency.USD)))
        val result = confirm(fixture.owner, draft.id)
        assertTrue(result.failed.toString(), result.completed)
        assertEquals(1, result.summary?.historicalCount)
        assertEquals(mapOf(Currency.PEN to 0L), result.summary?.kipuDebt)
        val expenses = fixture.db.analyticsDao().observeExpenses(fixture.owner, 0, Long.MAX_VALUE).first()
        assertEquals("USD", expenses.single().currency)
        val upcoming = fixture.repository.observeUpcomingCardInstallments(fixture.owner).first()
        assertEquals(3, upcoming.size)
        assertTrue(upcoming.all { it.total.currency == Currency.USD })
    }

    private fun installment(number: Int) = importLine("bill-$number", kind = StatementLineKind.INSTALLMENT_PURCHASE).copy(
        processDate = purchaseDate.plusDays(1), occurredDate = purchaseDate, description = "Tienda Prisma",
        amountMinor = purchaseAmount, installmentNumber = number, installmentCount = 6, installmentTotalMinor = purchaseAmount,
        installmentPrincipalMinor = 10000, installmentInterestMinor = 1234, installmentBilledMinor = 11234, installmentTeaBps = 9189,
    )

    private suspend fun createDraft(fingerprint: String, cycle: Int, lines: List<StatementLine>): StatementImport {
        val closing = purchaseDate.withDayOfMonth(26).plusMonths((cycle - 1).toLong())
        val parsed = parsedStatement(lines, fingerprint).copy(
            cycleEnd = closing, cycleStart = closing.minusMonths(1).plusDays(1), dueDate = closing.plusDays(24),
            totals = mapOf(Currency.PEN to StatementCurrencyTotals(null, null, 0, null, bankTotalMinor = 100000)),
        )
        val draft = store.create(fixture.owner, parsed, fixture.cardId.value, lines.map { StatementImportCandidate(it, true, false) }).statement
        for (line in store.observe(fixture.owner, draft.id).first()!!.lines) {
            if (line.kind in setOf(StatementLineKind.PURCHASE, StatementLineKind.INSTALLMENT_PURCHASE)) {
                store.editLine(fixture.owner, line.id, StatementImportLineEdit(line.description, line.amountMinor,
                    line.occurredDate, fixture.categoryId, line.kind))
            }
        }
        return draft
    }

    private fun at(date: LocalDate): Instant = date.atTime(12, 0).atZone(STATEMENT_ZONE).toInstant()
}


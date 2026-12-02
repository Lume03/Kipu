package com.kipu.app.feature.statements

import androidx.room.withTransaction
import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditLiabilityAccountIds
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.ObserveCardInstallments
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import com.kipu.app.feature.capture.domain.CaptureRegistrationReceipts
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.MerchantAliasRule
import com.kipu.app.feature.categories.domain.model.MerchantAliasRuleId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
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
    private lateinit var categories: CategoriesRepository
    private lateinit var prepare: PrepareStatementImportReview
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
            ObserveInstruments(fixture.repository), db.creditDao(), fixture.repository)
        store = RoomStatementImportStore(db, db.statementImportDao(),
            Clock.fixed(at(opened), ZoneOffset.UTC), matching)
        categories = mockk<CategoriesRepository> {
            every { observePremiumVerified(UserId(fixture.owner)) } returns flowOf(false)
            every { observeMerchantCatalog() } returns flowOf(emptyList())
            every { observeMerchantAliasRules(UserId(fixture.owner)) } returns flowOf(emptyList())
        }
        prepare = PrepareStatementImportReview(store, categories, ResolvePreferredCategory(categories), mockk(), mockk())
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

    @Test fun `mid plan twins create independent schedules and link independently next cycle`() = runBlocking {
        val owner = fixture.owner
        val fourth = installment(4)
        val draft = createDraft("twins-fourth", 4, listOf(fourth, fourth.copy(fingerprint = "twin-4")))
        val result = confirm(owner, draft.id)
        assertTrue(result.failed.toString(), result.completed)
        assertEquals(2, result.summary?.historicalCount)
        val ids = store.observe(owner, draft.id).first()!!.lines.map { requireNotNull(it.registeredMovementId) }.toSet()
        assertEquals(2, ids.size)
        for (id in ids) {
            val rows = fixture.db.creditDao().getInstallmentsForTransaction(owner, id)
            assertEquals((1..6).toList(), rows.map { it.installmentNumber })
            assertEquals(listOf(1, 2, 3, 4), rows.filter { it.statementBilledAt != null }.map { it.installmentNumber })
        }

        val fifth = installment(5)
        val next = createDraft("twins-fifth", 5, listOf(fifth, fifth.copy(fingerprint = "twin-5")))
        val continuation = confirm(owner, next.id)
        assertTrue(continuation.failed.toString(), continuation.completed)
        assertEquals(2, continuation.summary?.linkedCount)
        assertEquals(ids, store.observe(owner, next.id).first()!!.lines.map { it.registeredMovementId }.toSet())
    }

    @Test fun `card installment list and summary omit billed and past historical rows`() = runBlocking {
        val owner = fixture.owner
        val single = importLine("old-single").copy(occurredDate = purchaseDate, processDate = purchaseDate)
        val draft = createDraft("card-dues", 4, listOf(single, installment(4)))
        assertTrue(confirm(owner, draft.id).completed)
        val raw = fixture.db.creditDao().observeInstallmentBalancesForCard(owner, fixture.cardId.value).first()
        assertEquals(7, raw.count { it.statementHistorical })
        assertTrue(raw.any { it.statementHistorical && it.installment.installmentsCount == 1 && it.installment.statementBilledAt == null })
        val beforeDue = Clock.fixed(at(purchaseDate), ZoneOffset.UTC)
        val initial = ObserveCardInstallments(fixture.repository, beforeDue)(fixture.cardId).first()
        assertEquals(listOf(5, 6), initial.installments.map { it.installmentNumber })

        val liveDate = opened.plusDays(1)
        val liveOperation = fixture.operation()
        ConfirmCreditPurchase(fixture.repository)(fixture.cardId, Money(5000, Currency.PEN), "Compra activa",
            at(liveDate), operationId = liveOperation, categoryId = fixture.categoryId).getOrThrow()
        val liveId = fixture.db.movementDao().getReceipt(owner, liveOperation.value)!!.transactionId
        val today = LocalDate.of(2026, 9, 1)
        val summary = ObserveCardInstallments(fixture.repository, Clock.fixed(at(today), ZoneOffset.UTC))(fixture.cardId).first()
        assertEquals(listOf(5, 6), summary.installments.filter { it.historical }.map { it.installmentNumber })
        assertEquals(listOf(liveId), summary.overdue.map { it.purchaseId })
        assertEquals(5000L, summary.overdueTotal.minorUnits)
    }

    @Test fun `historical import assigns catalog and alias matches for analysis and preserves unmatched text`() = runBlocking {
        val owner = fixture.owner
        val pedidosYa = MerchantId("00000000-0000-0000-0001-000000000016")
        every { categories.observeMerchantCatalog() } returns flowOf(listOf(MerchantCatalogEntry(pedidosYa, "PedidosYa", "pedidosya")))
        every { categories.observeMerchantAliasRules(UserId(owner)) } returns flowOf(listOf(
            MerchantAliasRule(MerchantAliasRuleId("delivery-alias"), UserId(owner), "despacho web", pedidosYa),
        ))
        val purchase = importLine("catalog").copy(occurredDate = purchaseDate, processDate = purchaseDate, amountMinor = 2060,
            description = "DLC*PEDIDOSYA FOOD")
        val alias = purchase.copy(fingerprint = "alias", amountMinor = 2160, description = "DESPACHO WEB")
        val unknown = purchase.copy(fingerprint = "unknown", amountMinor = 2070, description = "TIENDA SIN CATALOGO")
        val reviewed = createDraft("merchant-review", 1, listOf(purchase))
        assertEquals(pedidosYa.value, prepare(owner, reviewed.id)!!.lines.single().merchantId)
        assertTrue(confirm(owner, reviewed.id).completed)
        val direct = createDraft("merchant-direct", 2, listOf(alias, unknown))
        val result = confirm(owner, direct.id)
        assertTrue(result.failed.toString(), result.completed)

        val expenses = fixture.db.analyticsDao().observeExpenses(owner, 0, Long.MAX_VALUE).first()
        val catalogExpenses = expenses.filter { it.merchantId == pedidosYa.value }
        assertEquals(4220L, catalogExpenses.sumOf { it.amountMinor })
        assertTrue(catalogExpenses.all { it.merchantProvisionalText == null })
        assertEquals(unknown.description, expenses.single { it.merchantId == null }.merchantProvisionalText)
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

    @Test fun `capitalized bank principal preserves verified bills and accepts the final amount`() = runBlocking {
        val first = createDraft("capitalized-first", 5, listOf(installment(5)))
        assertTrue(confirm(fixture.owner, first.id).completed)
        val purchase = store.observe(fixture.owner, first.id).first()!!.lines.single().registeredMovementId!!
        val finalBill = installment(6).copy(installmentPrincipalMinor = 55000,
            installmentInterestMinor = 542, installmentBilledMinor = 55542, installmentTeaBps = 9100)
        val last = createDraft("capitalized-last", 6, listOf(finalBill))
        val result = confirm(fixture.owner, last.id)
        assertTrue(result.failed.toString(), result.completed)
        val rows = fixture.db.creditDao().getInstallmentsForTransaction(fixture.owner, purchase)
        assertEquals(65000L, rows.sumOf { it.principalMinor })
        assertEquals(9189, rows[4].teaBps)
        assertEquals(55542L, rows.last().principalMinor + rows.last().interestMinor)
        assertTrue(rows.last().statementAmountVerified)
        assertEquals(0L, result.summary?.kipuDebt?.get(Currency.PEN))
        val conflict = createDraft("capitalized-conflict", 6, listOf(finalBill.copy(
            installmentPrincipalMinor = 55500, installmentBilledMinor = 56042,
        )))
        assertEquals(StatementLineFailureReason.InstallmentMismatch, confirm(fixture.owner, conflict.id).failed.single().reason)
        assertEquals(rows, fixture.db.creditDao().getInstallmentsForTransaction(fixture.owner, purchase))
    }

    @Test fun `identical continuation rows reserve separate purchases and unequal counts require a choice`() = runBlocking {
        val base = createDraft("identical-first", 1, listOf(installment(1), installment(1).copy(fingerprint = "other-1")))
        val initial = store.observe(fixture.owner, base.id).first()!!.lines
        assertTrue(store.setDuplicateDecision(fixture.owner, initial.last().id, StatementDuplicateDecision.IMPORT_ANYWAY))
        assertTrue(confirm(fixture.owner, base.id).completed)
        val ids = store.observe(fixture.owner, base.id).first()!!.lines.map { it.registeredMovementId!! }.sorted()

        val pair = createDraft("identical-second", 2, listOf(installment(2), installment(2).copy(fingerprint = "other-2")))
        repeat(2) {
            val lines = store.observe(fixture.owner, pair.id).first()!!.lines
            assertEquals(ids, lines.map { it.matchedMovement?.id })
            assertTrue(lines.all { it.duplicateDecision == StatementDuplicateDecision.LINK })
        }
        assertEquals(2, confirm(fixture.owner, pair.id).summary?.linkedCount)

        val remainder = createDraft("identical-third", 3, listOf(installment(3)))
        val line = store.observe(fixture.owner, remainder.id).first()!!.lines.single()
        assertTrue(line.matchedMovement!!.ambiguous)
        assertEquals(ids, line.duplicateCandidates.map { it.id })
        assertEquals(StatementLineFailureReason.DuplicateReviewRequired, confirm(fixture.owner, remainder.id).failed.single().reason)
        assertFalse(store.setDuplicateDecision(fixture.owner, line.id, StatementDuplicateDecision.LINK))
        assertFalse(store.setDuplicateTarget(fixture.owner, line.id, "absent"))
        assertTrue(store.setDuplicateTarget(fixture.owner, line.id, ids.last()))
        assertEquals(1, confirm(fixture.owner, remainder.id).summary?.linkedCount)
        assertEquals(ids.last(), store.observe(fixture.owner, remainder.id).first()!!.lines.single().registeredMovementId)
    }

    @Test fun `BCP opening debts reconcile per currency only after explicit adjustment to the latest statement`() = runBlocking {
        val owner = fixture.owner
        val pen = CreditCard(CardId.generate(), UserId(owner), "Visa prueba", "BCP", CardNetwork.VISA,
            "9876", Currency.PEN, 400_000, 26, 19, createdAt = at(opened), openingDebtMinor = 25_000)
        fixture.repository.registerCreditCardWithUsd(pen, 3_400, fixture.operation()).getOrThrow()
        val usdId = CreditLiabilityAccountIds.usdCompanionCardId(owner, pen.id.value)
        assertEquals(25_000L, matching.cardDebt(owner, pen.id.value))
        assertEquals(3_400L, matching.cardDebt(owner, usdId))
        val liabilities = fixture.db.cardDao().getActive(owner).filter { it.id in setOf(pen.id.value, usdId) }
        assertEquals(2, liabilities.map { it.accountId }.distinct().size)
        liabilities.forEach {
            val accountId = requireNotNull(it.accountId)
            assertEquals(at(opened).toEpochMilli() * 1000L, fixture.db.accountDao().getById(owner, accountId)?.openedAt)
            assertEquals(-matching.cardDebt(owner, it.id)!!, fixture.db.financialMovementDao().getAccountBalance(owner, accountId))
        }
        val totals = mapOf(Currency.PEN to 20_000L, Currency.USD to 4_400L)
        val earlier = createDraft("opening-earlier", 4, listOf(installment(4)), pen.id.value, totals)
        assertTrue(confirm(owner, earlier.id).completed)
        val latest = createDraft("opening-latest", 5, listOf(installment(5), installment(5).copy(
            fingerprint = "usd", currency = Currency.USD,
        )), pen.id.value, totals)
        val result = confirm(owner, latest.id)
        val before = requireNotNull(result.summary)
        assertTrue(result.failed.toString(), result.completed)
        assertTrue(before.canAdjustOpeningDebt)
        assertEquals(mapOf(Currency.PEN to 25_000L, Currency.USD to 3_400L), before.kipuDebt)
        assertFalse(confirm.summary(owner, earlier.id)!!.canAdjustOpeningDebt)
        assertTrue(confirm.adjustOpeningDebt(owner, earlier.id).isFailure)
        val after = confirm.adjustOpeningDebt(owner, latest.id).getOrThrow()
        assertEquals(totals, after.kipuDebt)
        assertFalse(after.canAdjustOpeningDebt)
        assertEquals(after, confirm.adjustOpeningDebt(owner, latest.id).getOrThrow())
        assertEquals(2, liabilities.count { row ->
            fixture.db.financialMovementDao().observeEffectiveOpeningMinor(owner, requireNotNull(row.accountId)).first() ==
                totals.getValue(Currency.valueOf(row.currency))
        })
        val usdLine = store.observe(owner, latest.id).first()!!.lines.last()
        val movement = fixture.db.movementDao().getTransactionById(owner, usdLine.registeredMovementId!!)!!
        assertEquals(usdId, movement.cardId)
        assertTrue(movement.statementHistorical)
    }

    private fun installment(number: Int) = importLine("bill-$number", kind = StatementLineKind.INSTALLMENT_PURCHASE).copy(
        processDate = purchaseDate.plusDays(1), occurredDate = purchaseDate, description = "Tienda Prisma",
        amountMinor = purchaseAmount, installmentNumber = number, installmentCount = 6, installmentTotalMinor = purchaseAmount,
        installmentPrincipalMinor = 10000, installmentInterestMinor = 1234, installmentBilledMinor = 11234, installmentTeaBps = 9189,
    )

    private suspend fun createDraft(fingerprint: String, cycle: Int, lines: List<StatementLine>,
        cardId: String = fixture.cardId.value, bankTotals: Map<Currency, Long> = mapOf(Currency.PEN to 100000L),
    ): StatementImport {
        val closing = purchaseDate.withDayOfMonth(26).plusMonths((cycle - 1).toLong())
        val parsed = parsedStatement(lines, fingerprint).copy(
            cycleEnd = closing, cycleStart = closing.minusMonths(1).plusDays(1), dueDate = closing.plusDays(24),
            totals = bankTotals.mapValues { (_, amount) -> StatementCurrencyTotals(null, null, 0, null, bankTotalMinor = amount) },
        )
        val draft = store.create(fixture.owner, parsed, cardId, lines.map { StatementImportCandidate(it, true, false) }).statement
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


package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.movements.domain.MovementHistoryQueryRepository
import com.kipu.app.feature.movements.domain.MovementRefundRepository
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.MovementEntitlementEvidence
import com.kipu.app.feature.movements.domain.MovementEntitlementProvider
import com.kipu.app.feature.movements.domain.MovementHistoryAccessPolicy
import com.kipu.app.feature.movements.domain.QueryMovementHistory
import com.kipu.app.feature.movements.domain.model.MovementFinancialState
import com.kipu.app.feature.movements.domain.model.MovementHistoryAccessDecision
import com.kipu.app.feature.movements.domain.model.MovementHistoryCursor
import com.kipu.app.feature.movements.domain.model.MovementHistoryPage
import com.kipu.app.feature.movements.domain.model.MovementHistoryQuery
import com.kipu.app.feature.movements.domain.model.MovementHistorySummary
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionItem
import com.kipu.app.feature.movements.domain.model.WalletPaymentChannel
import io.mockk.mockk
import io.mockk.coEvery
import io.mockk.coVerify
import java.math.BigInteger
import androidx.lifecycle.SavedStateHandle
import com.kipu.app.feature.plans.domain.model.BillingVerificationResult
import com.kipu.app.feature.plans.purchase.BillingPurchaseRepository
import com.kipu.app.feature.plans.data.entitlement.offlineEntitlementRefreshTicker
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MovementHistoryViewModelTest {
    private val mainDispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(mainDispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun staleRefundLookupIsCancelledAndDoesNotReopenOrReplaceForm() = runTest {
        val repository = FakeHistoryRepository()
        val purchaseA = TransactionItem(
            transaction = Transaction(
                id = "purchase-a",
                userId = "user",
                type = MovementType.EXPENSE,
                amountMinor = 1_000L,
                currency = "PEN",
                sourceAccountId = null,
                categoryId = "food",
                cardId = "card-1",
                operationKind = "CARD_PURCHASE",
                installmentCount = 1,
                occurredAt = 100L,
            ),
        )
        val purchaseB = TransactionItem(
            transaction = Transaction(
                id = "purchase-b",
                userId = "user",
                type = MovementType.EXPENSE,
                amountMinor = 500L,
                currency = "PEN",
                sourceAccountId = null,
                categoryId = "food",
                cardId = "card-1",
                operationKind = "CARD_PURCHASE",
                installmentCount = 1,
                occurredAt = 200L,
            ),
        )
        val lookupA1 = CompletableDeferred<Transaction?>()
        val lookupA2 = CompletableDeferred<Transaction?>()
        val lookupB = CompletableDeferred<Transaction?>()
        var aCalls = 0
        val refundRepo = mockk<MovementRefundRepository>()
        coEvery { refundRepo.getPurchaseTransaction("user", "purchase-a") } coAnswers {
            if (++aCalls == 1) lookupA1.await() else lookupA2.await()
        }
        coEvery { refundRepo.getPurchaseTransaction("user", "purchase-b") } coAnswers { lookupB.await() }
        coEvery { refundRepo.getRefundedAmount("user", "purchase-a") } returns 100L
        coEvery { refundRepo.getRefundedAmount("user", "purchase-b") } returns 200L

        val viewModel = MovementHistoryViewModel(
            movementRepository = mockk<MovementRepository>(relaxed = true),
            sessionCoordinator = TestSessionCoordinator(),
            queryMovementHistoryUseCase = QueryMovementHistory(repository),
            refundRepository = refundRepo,
        )
        advanceUntilIdle()

        // Closing the dialog before lookup finishes must not let the stale lookup reopen it.
        viewModel.onOpenRefund(purchaseA)
        runCurrent()
        viewModel.onCloseRefund()
        lookupA1.complete(purchaseA.transaction)
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.refundFlow.purchaseItem)

        // Switching to purchase B before purchase A completes must not let A replace B.
        viewModel.onOpenRefund(purchaseA)
        runCurrent()
        viewModel.onOpenRefund(purchaseB)
        runCurrent()
        lookupB.complete(purchaseB.transaction)
        lookupA2.complete(purchaseA.transaction)
        advanceUntilIdle()
        assertEquals("purchase-b", viewModel.uiState.value.refundFlow.purchaseItem?.transaction?.id)
        assertEquals(300L, viewModel.uiState.value.refundFlow.remainingMinor)
    }

    @Test fun debtHistoryCanOpenAnOwnedMovementOutsideTheLoadedPage() = runTest {
        val tx = item("debt-payment", 1_000)
        val repository = FakeHistoryRepository().apply { detailItem = tx }
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.allTransactions.isEmpty())
        viewModel.onOpenDetailById(tx.transaction.id)
        advanceUntilIdle()
        assertEquals(tx, viewModel.uiState.value.selectedDetail)
        assertEquals(1, repository.queries.size)
    }

    @Test fun debtHistoryNeverOpensAnotherOwnersMovement() = runTest {
        val tx = item("foreign", 1_000).let { it.copy(transaction = it.transaction.copy(userId = "other")) }
        val viewModel = viewModel(FakeHistoryRepository().apply { detailItem = tx })
        advanceUntilIdle()
        viewModel.onOpenDetailById(tx.transaction.id)
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.selectedDetail)
    }

    @Test
    fun initialLoadBuildsPagedQueryAndUsesRepositorySummary() = runTest {
        val repository = FakeHistoryRepository { query ->
            MovementHistoryPage(listOf(item("one", 20)), null, false, MovementHistoryAccessDecision.Allowed)
        }.apply { summary = MovementHistorySummary(99, mapOf("PEN" to BigInteger.TEN), "cash") }
        val viewModel = viewModel(repository)

        advanceUntilIdle()

        assertEquals(1, repository.queries.size)
        assertEquals(99L, viewModel.uiState.value.totalFilteredCount)
        assertEquals(BigInteger.TEN, viewModel.uiState.value.netByCurrency["PEN"])
        assertEquals("cash", viewModel.uiState.value.mostUsedAccountId)
    }

    @Test
    fun entitlementRefreshReevaluatesAccessWithoutReloadingHistoryOrDroppingCursor() = runTest {
        val refreshTicks = Channel<Unit>(Channel.UNLIMITED)
        mockkStatic(::offlineEntitlementRefreshTicker)
        every { offlineEntitlementRefreshTicker() } returns refreshTicks.receiveAsFlow()

        try {
            val cursor = MovementHistoryCursor(20, "first")
            val repository = FakeHistoryRepository { query ->
                if (query.cursor == null) {
                    MovementHistoryPage(listOf(item("first", 20)), cursor, true, MovementHistoryAccessDecision.Allowed)
                } else {
                    MovementHistoryPage(listOf(item("second", 10)), null, false, MovementHistoryAccessDecision.Allowed)
                }
            }
            var entitlementEvaluations = 0
            var currentDecision: MovementHistoryAccessDecision = MovementHistoryAccessDecision.Allowed
            val useCase = QueryMovementHistory(
                repository = repository,
                accessPolicy = object : MovementHistoryAccessPolicy {
                    override fun evaluate(
                        userId: String?,
                        query: MovementHistoryQuery,
                        evidence: MovementEntitlementEvidence?,
                        requiresAdvancedAccess: Boolean,
                    ) = currentDecision
                },
                entitlementProvider = object : MovementEntitlementProvider {
                    override suspend fun getEffectiveEntitlement(userId: String): MovementEntitlementEvidence {
                        entitlementEvaluations++
                        return MovementEntitlementEvidence(
                            verified = false,
                            verifiedServerTimeMillis = 0L,
                            entitlementExpiresAtMillis = null,
                        )
                    }
                },
            )
            val viewModel = viewModel(repository, useCase = useCase)

            advanceUntilIdle()
            viewModel.onToggleAdvancedFilterPanel(true)
            advanceUntilIdle()
            assertEquals(1, repository.queries.size)
            assertEquals(cursor, viewModel.uiState.value.currentCursor)

            val evaluationsBeforeTick = entitlementEvaluations
            currentDecision = MovementHistoryAccessDecision.RevalidationRequired(MovementHistoryQuery())
            refreshTicks.send(Unit)
            runCurrent()

            assertTrue(entitlementEvaluations > evaluationsBeforeTick)
            assertEquals(currentDecision, viewModel.uiState.value.accessStatus)
            assertEquals("A refresh tick must not reload the first history page", 1, repository.queries.size)
            assertEquals(cursor, viewModel.uiState.value.currentCursor)

            currentDecision = MovementHistoryAccessDecision.Allowed
            refreshTicks.send(Unit)
            runCurrent()
            assertEquals(MovementHistoryAccessDecision.Allowed, viewModel.uiState.value.accessStatus)
            assertEquals(1, repository.queries.size)

            viewModel.onLoadMore()
            advanceUntilIdle()
            assertEquals(2, repository.queries.size)
            assertEquals(cursor, repository.queries.last().cursor)
            assertEquals(listOf("first", "second"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        } finally {
            refreshTicks.close()
            unmockkStatic(::offlineEntitlementRefreshTicker)
        }
    }

    @Test
    fun nextPageAppendsInStableOrderWithoutDuplicates() = runTest {
        val cursor = MovementHistoryCursor(20, "one")
        val repository = FakeHistoryRepository { query ->
            if (query.cursor == null) MovementHistoryPage(
                listOf(item("one", 20), item("two", 10)), cursor, true, MovementHistoryAccessDecision.Allowed,
            ) else MovementHistoryPage(
                listOf(item("two", 10), item("three", 5)), null, false, MovementHistoryAccessDecision.Allowed,
            )
        }
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.onLoadMore()
        advanceUntilIdle()

        assertEquals(listOf("one", "two", "three"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        assertEquals(2, repository.queries.size)
        assertEquals(cursor, repository.queries.last().cursor)
    }

    @Test
    fun filterChangeDiscardsPreviouslyLoadedPages() = runTest {
        val cursor = MovementHistoryCursor(20, "old")
        val repository = FakeHistoryRepository { query ->
            val id = if (query.types.isEmpty()) "old" else "expense"
            MovementHistoryPage(listOf(item(id, 20)), cursor, true, MovementHistoryAccessDecision.Allowed)
        }
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        viewModel.onLoadMore()
        advanceUntilIdle()

        viewModel.onFilterTypeSelected(MovementType.EXPENSE)
        advanceUntilIdle()

        assertEquals(listOf("expense"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        assertTrue(repository.queries.last().types.contains(MovementType.EXPENSE))
    }

    @Test
    fun fallbackPagesContinueWithFallbackCursorAndQuery() = runTest {
        val cursor = MovementHistoryCursor(20, "one")
        val repository = FakeHistoryRepository { query ->
            if (query.cursor == null) MovementHistoryPage(listOf(item("one", 20)), cursor, true, MovementHistoryAccessDecision.Allowed)
            else MovementHistoryPage(listOf(item("two", 10)), null, false, MovementHistoryAccessDecision.Allowed)
        }
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        viewModel.onAccountFilterToggled("cash")
        advanceUntilIdle()
        viewModel.onLoadMore()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.fallbackUsed)
        assertEquals(listOf("one", "two"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        assertTrue(repository.queries.takeLast(2).all { it.advancedCriteria == null })
        assertEquals(cursor, repository.queries.last().cursor)
    }

    @Test
    fun summaryIsNotDerivedFromLoadedPageCount() = runTest {
        val repository = FakeHistoryRepository { MovementHistoryPage(listOf(item("one", 20)), null, false, MovementHistoryAccessDecision.Allowed) }
            .apply { summary = MovementHistorySummary(500L, emptyMap(), null) }
        val viewModel = viewModel(repository)
        advanceUntilIdle()

        assertEquals(1, viewModel.uiState.value.allTransactions.size)
        assertEquals(500L, viewModel.uiState.value.totalFilteredCount)
        assertFalse(viewModel.uiState.value.queryError)
    }

    @Test
    fun walletChannelFilterKeepsTheLinkedBankAsTheMovementAccount() = runTest {
        val yapeMovement = item("yape-movement", 20).copy(
            transaction = item("yape-movement", 20).transaction.copy(
                sourceAccountId = "bcp-account",
                paymentChannel = "YAPE",
            ),
            sourceAccountAlias = "BCP Ahorros",
        )
        val plinMovement = item("plin-movement", 10).copy(
            transaction = item("plin-movement", 10).transaction.copy(
                sourceAccountId = "bbva-account",
                paymentChannel = "PLIN",
            ),
            sourceAccountAlias = "BBVA Ahorros",
        )
        val repository = filteringRepository(yapeMovement, plinMovement)
        val viewModel = viewModel(repository, useCase = allowedUseCase(repository))
        advanceUntilIdle()

        val result = viewModel.onApplyFilterDraft(
            MovementFilterDraft(paymentChannels = setOf(WalletPaymentChannel.YAPE)),
        )
        advanceUntilIdle()

        assertNotNull(result.filters)
        assertEquals(listOf("yape-movement"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        assertEquals("bcp-account", viewModel.uiState.value.allTransactions.single().transaction.sourceAccountId)
        assertEquals(setOf(WalletPaymentChannel.YAPE), repository.queries.last().advancedCriteria?.paymentChannels)
    }

    @Test
    fun noOwnerNeverQueriesSharedPlaceholderHistory() = runTest {
        val repository = FakeHistoryRepository()
        val viewModel = viewModel(repository, LocalAccess.NoOwner)
        val state = async { viewModel.uiState.first { !it.isLoading } }

        advanceUntilIdle()

        assertTrue(state.await().allTransactions.isEmpty())
        assertEquals(emptyList<MovementHistoryQuery>(), repository.queries)
    }

    @Test
    fun transferConfirmationClearsSearchAndReturnsHistoryToAllTypes() = runTest {
        val viewModel = viewModel(FakeHistoryRepository())
        viewModel.onFilterTypeSelected(MovementType.EXPENSE)
        viewModel.onSearchQueryChanged("no coincide")

        viewModel.showAllTransactionsAfterTransfer()

        assertEquals(null, viewModel.uiState.value.selectedFilterType)
        assertEquals("", viewModel.uiState.value.searchQuery)
    }

    @Test
    fun deepLinkArgumentsPopulateQueryAndFilters() = runTest {
        val repository = FakeHistoryRepository()
        val fromInclusive = 1_796_515_200_000L
        val toExclusive = 1_799_193_600_000L
        val viewModel = MovementHistoryViewModel(
            movementRepository = mockk(relaxed = true),
            sessionCoordinator = TestSessionCoordinator(),
            queryMovementHistoryUseCase = QueryMovementHistory(repository),
            savedStateHandle = SavedStateHandle(mapOf(
                "query" to "farmacia", "accountId" to "acc-test-1", "categoryId" to "cat-test-2",
                "fromInclusive" to fromInclusive.toString(), "toExclusive" to toExclusive.toString(), "currency" to "PEN",
            )),
        )

        advanceUntilIdle()

        assertEquals("farmacia", viewModel.uiState.value.searchQuery)
        assertEquals(setOf("acc-test-1"), viewModel.uiState.value.selectedAccountIds)
        assertEquals(setOf("cat-test-2"), viewModel.uiState.value.selectedCategoryIds)
        assertEquals("PEN", viewModel.uiState.value.appliedFilters.currency)
        assertTrue(viewModel.uiState.value.hasActiveAdvancedFilters)
        assertEquals(fromInclusive, repository.queries.last().fromInclusive)
        assertEquals(toExclusive, repository.queries.last().toExclusive)
        // Sin entitlement, el fixture es Free: el estado recibe PEN, pero el fallback Premium la omite.
        assertEquals(null, repository.queries.last().advancedCriteria?.currency)
    }

    @Test
    fun walletHistoryDeepLinkUsesPaymentChannelWithoutFilteringByWalletAccountId() = runTest {
        val repository = FakeHistoryRepository()
        val viewModel = MovementHistoryViewModel(
            movementRepository = mockk(relaxed = true),
            sessionCoordinator = TestSessionCoordinator(),
            queryMovementHistoryUseCase = allowedUseCase(repository),
            savedStateHandle = SavedStateHandle(mapOf(
                "paymentChannel" to "PLIN",
                "accountId" to "plin-wallet-id",
            )),
        )

        advanceUntilIdle()

        assertEquals(setOf(WalletPaymentChannel.PLIN), viewModel.uiState.value.appliedFilters.paymentChannels)
        assertEquals(emptySet<String>(), viewModel.uiState.value.appliedFilters.accountIds)
        assertEquals(WalletPaymentChannel.PLIN, repository.queries.last().contextPaymentChannel)
        assertEquals(null, repository.queries.last().contextAccountId)
        assertFalse(repository.queries.last().requiresAdvancedAccess)
    }

    @Test
    fun advancedFiltersFilterTransactionsAccurately() = runTest {
        val tx1 = item("tx-1", 1_000_000).copy(transaction = item("tx-1", 1_000_000).transaction.copy(amountMinor = 1_500, sourceAccountId = "acc-wallet", categoryId = "cat-food"))
        val tx2 = item("tx-2", 2_000_000).copy(transaction = item("tx-2", 2_000_000).transaction.copy(amountMinor = 5_000, sourceAccountId = "acc-bank", categoryId = "cat-pharmacy"))
        val tx3 = item("tx-3", 3_000_000).copy(transaction = item("tx-3", 3_000_000).transaction.copy(type = MovementType.TRANSFER, amountMinor = 10_000, sourceAccountId = "acc-bank", destinationAccountId = "acc-wallet", status = com.kipu.app.feature.movements.domain.model.TransactionStatus.VOIDED))
        val repository = filteringRepository(tx1, tx2, tx3)
        val viewModel = viewModel(repository, useCase = allowedUseCase(repository))
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.allTransactions.size)

        viewModel.onAccountFilterToggled("acc-wallet")
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.allTransactions.size)
        viewModel.onAmountRangeChanged(1_000, 2_000)
        advanceUntilIdle()
        assertEquals(listOf("tx-1"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        viewModel.onClearFilters()
        viewModel.onFinancialStateToggled(MovementFinancialState.VOIDED)
        advanceUntilIdle()
        assertEquals(listOf("tx-3"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
        viewModel.onClearFilters()
        viewModel.onDateRangeSelected(1_500_000, 2_500_000)
        advanceUntilIdle()
        assertEquals(listOf("tx-2"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
    }

    @Test
    fun clearAndResetAdvancedFiltersBehaveCorrectly() = runTest {
        val viewModel = viewModel(FakeHistoryRepository())
        viewModel.onToggleAdvancedFilterPanel(true)
        viewModel.onSearchQueryChanged("test query")
        viewModel.onFilterTypeSelected(MovementType.INCOME)
        viewModel.onAccountFilterToggled("acc-1")
        viewModel.onAmountRangeChanged(100, 500)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showAdvancedFilterPanel)
        assertTrue(viewModel.uiState.value.hasActiveAdvancedFilters)

        viewModel.onResetAdvancedFilters()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showAdvancedFilterPanel)
        assertFalse(viewModel.uiState.value.hasActiveAdvancedFilters)
        assertEquals("test query", viewModel.uiState.value.searchQuery)
        assertEquals(MovementType.INCOME, viewModel.uiState.value.selectedFilterType)

        viewModel.onClearFilters()
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertEquals(null, viewModel.uiState.value.selectedFilterType)
        assertFalse(viewModel.uiState.value.hasActiveAdvancedFilters)
    }

    @Test
    fun premiumRequiredFallsBackToFreeFiltersAndShowsPlanAction() = runTest {
        val tx = item("tx-food", 1_000_000).copy(transaction = item("tx-food", 1_000_000).transaction.copy(categoryId = "cat-food"))
        val viewModel = viewModel(filteringRepository(tx))
        advanceUntilIdle()
        viewModel.onSearchQueryChanged("cat-food")
        viewModel.onAccountFilterToggled("acc-not-matching")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.accessStatus is MovementHistoryAccessDecision.PremiumRequired)
        assertTrue(state.fallbackUsed)
        assertEquals("PREMIUM_REQUIRED", state.accessMessage)
        assertEquals(listOf("tx-food"), state.allTransactions.map { it.transaction.id })
    }

    @Test
    fun expiredLeaseKeepsDateAndTextFiltersButDropsAdvancedAmountFilter() = runTest {
        val tx = item("tx-food", 1_000_000).copy(transaction = item("tx-food", 1_000_000).transaction.copy(amountMinor = 1_500, categoryId = "cat-food"))
        val viewModel = viewModel(filteringRepository(tx), useCase = accessUseCase(filteringRepository(tx), true))
        advanceUntilIdle()
        viewModel.onSearchQueryChanged("cat-food")
        viewModel.onDateRangeSelected(900_000, 1_100_000)
        viewModel.onAmountRangeChanged(2_000, null)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.accessStatus is MovementHistoryAccessDecision.RevalidationRequired)
        assertTrue(state.fallbackUsed)
        assertEquals("REVALIDATION_REQUIRED", state.accessMessage)
        assertEquals(listOf("tx-food"), state.allTransactions.map { it.transaction.id })
    }

    @Test
    fun authenticatedSessionDerivesOwnerFromCoordinator() = runTest {
        val repository = FakeHistoryRepository()
        val viewModel = viewModel(repository, LocalAccess.Available("owner-42", RemoteSession.Absent))
        val state = async { viewModel.uiState.first { !it.isLoading } }
        advanceUntilIdle()
        state.await()
        assertEquals(1, repository.queries.size)
    }

    @Test
    fun validatedDraftAppliesOnceAndIndividualRemovalKeepsOtherSelections() = runTest {
        val viewModel = viewModel(FakeHistoryRepository())
        advanceUntilIdle()
        assertTrue(viewModel.onApplyFilterDraft(MovementFilterDraft(accountIds = setOf("cash", "bank"), currency = "PEN", minAmount = "15,50")).errors.isEmpty())
        advanceUntilIdle()
        assertEquals(1550L, viewModel.uiState.value.minAmountMinor)
        viewModel.onRemoveFilter("account:cash")
        advanceUntilIdle()
        assertEquals(setOf("bank"), viewModel.uiState.value.selectedAccountIds)
        assertEquals(1550L, viewModel.uiState.value.minAmountMinor)
        assertFalse(viewModel.onApplyFilterDraft(MovementFilterDraft(minAmount = "abc")).errors.isEmpty())
        assertEquals(1550L, viewModel.uiState.value.minAmountMinor)
    }

    @Test
    fun ownerChangeClearsFiltersSearchAndDetail() = runTest {
        val coordinator = TestSessionCoordinator()
        val tx = item("one", 1_000)
        val repository = filteringRepository(tx).apply { allowedUsers = setOf("user") }
        val viewModel = viewModel(repository, coordinator = coordinator)
        advanceUntilIdle()
        viewModel.onOpenDetail(tx)
        viewModel.onSearchQueryChanged("cash")
        viewModel.onApplyFilterDraft(MovementFilterDraft(accountIds = setOf("cash")))
        advanceUntilIdle()
        coordinator.localAccess.value = LocalAccess.Available("user-bob", RemoteSession.Absent)
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertTrue(viewModel.uiState.value.selectedAccountIds.isEmpty())
        assertEquals(null, viewModel.uiState.value.selectedDetail)
        assertTrue(viewModel.uiState.value.allTransactions.isEmpty())
    }

    @Test
    fun recoveryRejectsDuplicatePressesAndHasNoPurchaseTerminalState() = runTest {
        val result = CompletableDeferred<BillingVerificationResult>()
        val billing = mockk<BillingPurchaseRepository>()
        coEvery { billing.restoreAndVerifyAccess() } coAnswers { result.await() }
        val viewModel = MovementHistoryViewModel(
            movementRepository = mockk(relaxed = true),
            sessionCoordinator = TestSessionCoordinator(),
            queryMovementHistoryUseCase = QueryMovementHistory(FakeHistoryRepository()),
            billingRepository = billing,
        )
        runCurrent()
        viewModel.onRevalidateAccess()
        viewModel.onRevalidateAccess()
        runCurrent()
        assertEquals(HistoryAccessRecovery.VERIFYING, viewModel.uiState.value.recovery)
        result.complete(BillingVerificationResult.Retryable("NO_RECOVERABLE_PURCHASE"))
        advanceUntilIdle()
        assertEquals(HistoryAccessRecovery.NO_PURCHASE, viewModel.uiState.value.recovery)
        coVerify(exactly = 1) { billing.restoreAndVerifyAccess() }
    }

    @Test
    fun historyReadFailureIsDistinctFromEmptyAndCanBeRetried() = runTest {
        // The local JVM has no Android logger; keep the read-error path observable.
        mockkStatic(android.util.Log::class)
        every { android.util.Log.e(any(), any<String>()) } returns 0
        try {
            val repository = FakeHistoryRepository { throw IllegalStateException("read failed") }
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.queryError)
            repository.page = { MovementHistoryPage(emptyList(), null, false, MovementHistoryAccessDecision.Allowed) }
            viewModel.onRetryHistory()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.queryError)
            assertTrue(viewModel.uiState.value.allTransactions.isEmpty())
        } finally {
            unmockkStatic(android.util.Log::class)
        }
    }

    @Test
    fun localWriteRefreshKeepsRenderedListInsteadOfShowingLoading() = runTest {
        val first = item("one", 1_000)
        val repository = FakeHistoryRepository { MovementHistoryPage(listOf(first), null, false, MovementHistoryAccessDecision.Allowed) }
        val viewModel = viewModel(repository)
        advanceUntilIdle()
        assertEquals(listOf("one"), viewModel.uiState.value.allTransactions.map { it.transaction.id })

        val pending = CompletableDeferred<MovementHistoryPage>()
        repository.page = { pending.await() }
        repository.invalidations.emit(Unit)
        runCurrent()

        // While the re-read is pending, the list stays on screen (no blink to the loading state).
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf("one"), viewModel.uiState.value.allTransactions.map { it.transaction.id })

        pending.complete(MovementHistoryPage(listOf(item("two", 2_000), first), null, false, MovementHistoryAccessDecision.Allowed))
        advanceUntilIdle()
        assertEquals(listOf("two", "one"), viewModel.uiState.value.allTransactions.map { it.transaction.id })
    }

    @Test fun hiddenVoidedRowsStayHiddenAfterReloadButRestoredActiveRowsReturn() = runTest {
        val removed = item("removed", 2_000).let { it.copy(transaction = it.transaction.copy(
            status = com.kipu.app.feature.movements.domain.model.TransactionStatus.VOIDED)) }
        val visible = item("visible", 1_000)
        val cursor = MovementHistoryCursor(1_000, "visible")
        val repository = FakeHistoryRepository {
            MovementHistoryPage(listOf(removed, visible), cursor, true, MovementHistoryAccessDecision.Allowed)
        }
        val preferences = mockk<com.kipu.app.feature.movements.data.MovementDisplayPreferences>()
        every { preferences.observe("user") } returns MutableStateFlow(setOf("removed"))
        val vm = MovementHistoryViewModel(mockk(relaxed = true), TestSessionCoordinator(),
            queryMovementHistoryUseCase = QueryMovementHistory(repository), displayPreferences = preferences)
        advanceUntilIdle()
        assertEquals(listOf("visible"), vm.uiState.value.allTransactions.map { it.transaction.id })
        assertEquals(cursor, vm.uiState.value.currentCursor)
        assertTrue(vm.uiState.value.hasMorePages)
        repository.invalidations.emit(Unit); advanceUntilIdle()
        assertEquals(listOf("visible"), vm.uiState.value.allTransactions.map { it.transaction.id })
        repository.page = { MovementHistoryPage(listOf(removed.copy(transaction = removed.transaction.copy(
            status = com.kipu.app.feature.movements.domain.model.TransactionStatus.ACTIVE)), visible),
            null, false, MovementHistoryAccessDecision.Allowed) }
        repository.invalidations.emit(Unit); advanceUntilIdle()
        assertEquals(listOf("removed", "visible"), vm.uiState.value.allTransactions.map { it.transaction.id })
    }

    private fun viewModel(
        repository: FakeHistoryRepository,
        access: LocalAccess = LocalAccess.Available("user", RemoteSession.Absent),
        coordinator: TestSessionCoordinator = TestSessionCoordinator(access),
        useCase: QueryMovementHistory = QueryMovementHistory(repository),
    ): MovementHistoryViewModel = MovementHistoryViewModel(
        movementRepository = mockk<MovementRepository>(relaxed = true),
        sessionCoordinator = coordinator,
        queryMovementHistoryUseCase = useCase,
    )

    private fun item(id: String, occurredAt: Long) = TransactionItem(
        transaction = Transaction(
            id = id,
            userId = "user",
            type = MovementType.EXPENSE,
            amountMinor = 100,
            currency = "PEN",
            sourceAccountId = "cash",
            categoryId = "category",
            occurredAt = occurredAt,
        ),
        sourceAccountAlias = "cash",
    )

    private class FakeHistoryRepository(
        var page: suspend (MovementHistoryQuery) -> MovementHistoryPage = {
            MovementHistoryPage(emptyList(), null, false, MovementHistoryAccessDecision.Allowed)
        },
    ) : MovementHistoryQueryRepository {
        val queries = mutableListOf<MovementHistoryQuery>()
        var summary = MovementHistorySummary(0, emptyMap(), null)
        var allowedUsers: Set<String>? = null
        var detailItem: TransactionItem? = null
        override suspend fun getHistoryItemById(userId: String, transactionId: String) = detailItem?.takeIf { it.transaction.id == transactionId }
        override suspend fun queryHistory(userId: String, query: MovementHistoryQuery): MovementHistoryPage {
            queries += query
            val users = allowedUsers
            return if (users == null || userId in users) page(query)
            else MovementHistoryPage(emptyList(), null, false, MovementHistoryAccessDecision.Allowed)
        }
        override suspend fun getHistorySummary(userId: String, query: MovementHistoryQuery) = summary
        val invalidations = MutableSharedFlow<Unit>()
        override fun observeHistoryInvalidations(): Flow<Unit> = invalidations
    }

    private fun filteringRepository(vararg items: TransactionItem) = FakeHistoryRepository { query ->
        val criteria = query.advancedCriteria
        val matching = items.filter { item ->
            val transaction = item.transaction
            val text = query.queryText.orEmpty()
            val textMatches = text.isBlank() || listOfNotNull(
                item.categoryName,
                item.sourceAccountAlias,
                transaction.categoryId,
                transaction.sourceAccountId,
            ).any { it.contains(text, ignoreCase = true) }
            val accountMatches = criteria?.accountIds.isNullOrEmpty() ||
                transaction.sourceAccountId in criteria!!.accountIds || transaction.destinationAccountId in criteria.accountIds
            val categoryMatches = criteria?.categoryIds.isNullOrEmpty() || transaction.categoryId in criteria!!.categoryIds
            val amountMatches = (criteria?.minAmountMinor == null || transaction.amountMinor >= criteria.minAmountMinor) &&
                (criteria?.maxAmountMinor == null || transaction.amountMinor <= criteria.maxAmountMinor)
            val stateMatches = criteria?.financialStates.isNullOrEmpty() ||
                transaction.status.name in criteria!!.financialStates.map { it.name }
            val paymentChannelMatches = criteria?.paymentChannels.isNullOrEmpty() ||
                WalletPaymentChannel.entries.any { it.name == transaction.paymentChannel && it in criteria!!.paymentChannels }
            textMatches &&
                (query.types.isEmpty() || transaction.type in query.types) &&
                (query.fromInclusive == null || transaction.occurredAt >= query.fromInclusive) &&
                (query.toExclusive == null || transaction.occurredAt < query.toExclusive) &&
                accountMatches && categoryMatches && amountMatches && stateMatches && paymentChannelMatches
        }.sortedWith(compareByDescending<TransactionItem> { it.transaction.occurredAt }.thenByDescending { it.transaction.id })
        MovementHistoryPage(matching, null, false, MovementHistoryAccessDecision.Allowed)
    }

    private fun accessUseCase(repository: FakeHistoryRepository, revalidationRequired: Boolean) = QueryMovementHistory(
        repository = repository,
        entitlementProvider = object : MovementEntitlementProvider {
            override suspend fun getEffectiveEntitlement(userId: String) = MovementEntitlementEvidence(
                verified = false,
                verifiedServerTimeMillis = 0L,
                entitlementExpiresAtMillis = null,
                revalidationRequired = revalidationRequired,
            )
        },
    )

    private fun allowedUseCase(repository: FakeHistoryRepository) = QueryMovementHistory(
        repository = repository,
        accessPolicy = object : MovementHistoryAccessPolicy {
            override fun evaluate(
                userId: String?,
                query: MovementHistoryQuery,
                evidence: MovementEntitlementEvidence?,
                requiresAdvancedAccess: Boolean,
            ) = MovementHistoryAccessDecision.Allowed
        },
    )

    private class TestSessionCoordinator(initialAccess: LocalAccess = LocalAccess.Available("user", RemoteSession.Absent)) : SessionCoordinator {
        override val remoteSession = MutableStateFlow<RemoteSession>(RemoteSession.Absent)
        override val localAccess = MutableStateFlow(initialAccess)
        override val currentOwner: LocalOwner? = null
        override suspend fun setActiveOwner(userId: String) = Unit
        override suspend fun clearActiveOwner(explicit: Boolean) = Unit
        override suspend fun updateRemoteSession(session: RemoteSession) = Unit
        override suspend fun updateLockState(isLocked: Boolean, reason: String) = Unit
    }
}

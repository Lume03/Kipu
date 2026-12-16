package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.LocalActionExtractor
import com.kipu.app.feature.movements.domain.LocalIntentClassifier
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.creditPhraseCases
import com.kipu.app.feature.movements.domain.textDraftTestContext
import io.mockk.verify
import java.time.LocalDate
import java.time.ZoneId

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.FinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.*
import com.kipu.app.feature.accounts.presentation.components.CreditPurchaseDraft
import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.Category
import com.kipu.app.feature.categories.domain.model.CategoryConflict
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.CategoryOrigin
import com.kipu.app.feature.categories.domain.model.CategoryPresentation
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.model.ConflictId
import com.kipu.app.feature.categories.domain.model.MerchantCategoryPreference
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.model.MovementClassification
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.categories.domain.usecase.CreateCategory
import com.kipu.app.feature.categories.domain.usecase.EnsureInitialCategoryCatalog
import com.kipu.app.feature.categories.domain.usecase.ResolvePreferredCategory
import com.kipu.app.feature.categories.data.sync.CategorySyncScheduler
import com.kipu.app.core.finance.domain.model.MovementId
import com.kipu.app.feature.movements.domain.MovementRepository
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.movements.domain.RegisterTransactionValidator
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import io.mockk.mockk
import io.mockk.coEvery
import io.mockk.every
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetCategoryLookup
import com.kipu.app.feature.budgets.domain.BudgetConsumption
import com.kipu.app.feature.budgets.domain.BudgetInterval
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import com.kipu.app.feature.budgets.domain.BudgetPeriod
import com.kipu.app.feature.budgets.domain.BudgetPeriodConsumption
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.budgets.domain.BudgetRepository
import com.kipu.app.feature.budgets.domain.BudgetSchedule
import com.kipu.app.feature.budgets.domain.BudgetScope
import com.kipu.app.feature.budgets.domain.GetBudgetConsumption
import com.kipu.app.feature.accounts.domain.usecase.PayCreditCard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtDueBalance
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.debts.presentation.PRINCIPAL_EXCEEDS_INSTALLMENT

@OptIn(ExperimentalCoroutinesApi::class)
class QuickMovementViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testAccountId = AccountId.generate()
    private val usdAccountId = AccountId.generate()
    private val testUserId = UserId.generate()
    private val testCategoryId = CategoryId.generate()
    private val testIncomeCategoryId = CategoryId.generate()
    private lateinit var fakeCategoriesRepo: FakeCategoriesRepo
    private val transferAccountId = AccountId.generate()
    private lateinit var fakeMovementRepo: FakeMovementRepo
    private lateinit var fakeInstrumentsRepo: FakeInstrumentsRepo
    private lateinit var fakeSessionCoordinator: FakeSessionCoordinator
    private val budgets = MutableStateFlow<List<Budget>>(emptyList())
    private val consumption = mockk<GetBudgetConsumption>()
    private val budgetCategoryLookup = mockk<BudgetCategoryLookup>()
    private lateinit var viewModel: QuickMovementViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeMovementRepo = FakeMovementRepo()
        fakeInstrumentsRepo = FakeInstrumentsRepo(testAccountId, usdAccountId, transferAccountId, testUserId)
        fakeSessionCoordinator = FakeSessionCoordinator(testUserId.value)
        fakeCategoriesRepo = FakeCategoriesRepo(testUserId, testCategoryId, testIncomeCategoryId)

        viewModel = newViewModel()
    }

    @Test
    fun secondTransportFarePreparationUsesAlreadyLoadedCategories() = runTest {
        fakeInstrumentsRepo.accounts = fakeInstrumentsRepo.accounts + fakeInstrumentsRepo.accounts.first().copy(
            id = AccountId.generate(),
            type = AccountType.TRANSPORT_CARD,
            preset = com.kipu.app.feature.accounts.domain.model.AccountPreset.LINEA_1,
            cardLastFour = null,
        )
        // The fake emits a one-shot list, so build the view model after the account exists.
        viewModel = newViewModel()
        advanceUntilIdle()
        val accountId = fakeInstrumentsRepo.accounts.single { it.type == AccountType.TRANSPORT_CARD }.id.value

        kotlinx.coroutines.withTimeout(1_000L) {
            viewModel.prepareTransportMovement(accountId, recharge = false)
            viewModel.resetForm()
            viewModel.prepareTransportMovement(accountId, recharge = false)
        }

        assertEquals(accountId, viewModel.uiState.value.selectedSourceAccountId)
        assertTrue(!viewModel.uiState.value.isLoadingCategories)
    }

    private fun newViewModel(
        savedState: SavedStateHandle = SavedStateHandle(),
        handoff: ActionDraftHandoff = mockk(),
        debtRepository: DebtRepository? = null,
    ): QuickMovementViewModel {
        val validator = RegisterTransactionValidator()
        val registerUseCase = RegisterTransaction(fakeMovementRepo, validator)
        val observeInstruments = ObserveInstruments(fakeInstrumentsRepo)

        return QuickMovementViewModel(
            registerTransactionUseCase = registerUseCase,
            confirmCreditPurchaseUseCase = ConfirmCreditPurchase(fakeInstrumentsRepo),
            observeInstruments = observeInstruments,
            observeFinancialDashboard = ObserveFinancialDashboard(fakeInstrumentsRepo),
            observeCategories = ObserveCategories(fakeCategoriesRepo),
            categoriesRepository = fakeCategoriesRepo,
            setMerchantCategoryPreference = com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference(fakeCategoriesRepo),
            resolvePreferredCategory = ResolvePreferredCategory(fakeCategoriesRepo),
            createCategoryUseCase = CreateCategory(fakeCategoriesRepo),
            ensureInitialCategoryCatalog = EnsureInitialCategoryCatalog(fakeCategoriesRepo),
            categorySyncScheduler = object : CategorySyncScheduler {
                override fun scheduleSync(userId: String) = Unit
                override fun cancelSync(userId: String) = Unit
            },
            sessionCoordinator = fakeSessionCoordinator,
            payCreditCard = PayCreditCard(fakeInstrumentsRepo),
            budgetRepository = mockk<BudgetRepository> {
                every { observeBudgets(any()) } returns budgets
            },
            getBudgetConsumption = consumption,
            budgetCategories = budgetCategoryLookup,
            savedStateHandle = savedState,
            actionDraftHandoff = handoff,
            debtRepository = debtRepository,
        )
    }

    private val bankInterestCategoryId = CategoryId("00000000-0000-0000-0000-000000000901")

    private fun debtRepositoryForExpense(fixed: Boolean = true): DebtRepository {
        val opened = LocalDate.of(2025, 1, 1)
        val debt = DebtSummary("debt", testUserId.value, DebtObligationType.PAYABLE, "YapeCrédito", 50000L,
            50000L, "PEN", opened, null, null, null, DebtLifecycleStatus.ACTIVE, "SYNCED", 3L)
        return mockk {
            every { observeDebts(testUserId.value) } returns flowOf(listOf(debt))
            every { observeDueBalances(testUserId.value) } returns flowOf(listOf(
                DebtDueBalance("debt", "first", 1, opened.plusMonths(1), 24000L, 24000L, null, null, 2844L.takeIf { fixed }),
                DebtDueBalance("debt", "second", 2, opened.plusMonths(2), 26000L, 26000L, null, null, 844L.takeIf { fixed }),
            ))
            coEvery { settleDebt(testUserId.value, any()) } returns DebtCommandResult.Applied("debt", 4L, 0L)
        }
    }

    @Test fun fixedDebtGeneralPaymentCanExceedOneInstallment() = runTest {
        val repository = debtRepositoryForExpense()
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onApplicationSelected("debt")
        assertEquals("first", vm.uiState.value.selectedDebtInstallmentId)
        vm.onDebtInstallmentSelected(null)
        vm.onAmountChanged("500")
        vm.onSave()
        advanceUntilIdle()
        io.mockk.coVerify(exactly = 1) {
            repository.settleDebt(testUserId.value, match {
                it.installmentId == null && it.principalMinor == 50000L && it.interestMinor == 0L && it.interestCategoryId == null
            })
        }
    }

    @Test fun nonFixedDebtKeepsGeneralPayment() = runTest {
        val repository = debtRepositoryForExpense(fixed = false)
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onApplicationSelected("debt")
        assertNull(vm.uiState.value.selectedDebtInstallmentId)
        assertTrue(vm.uiState.value.debtInstallments["debt"].orEmpty().isEmpty())
        vm.onAmountChanged("300")
        vm.onSave()
        advanceUntilIdle()
        io.mockk.coVerify(exactly = 1) {
            repository.settleDebt(testUserId.value, match { it.installmentId == null && it.principalMinor == 30000L })
        }
    }

    @Test fun dueBalanceFailureDoesNotDisableGeneralPayment() = runTest {
        val repository = debtRepositoryForExpense()
        every { repository.observeDueBalances(testUserId.value) } returns kotlinx.coroutines.flow.flow { error("balance unavailable") }
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        assertEquals("debt", vm.uiState.value.availableDebts.single().debtId)
        vm.onApplicationSelected("debt")
        assertNull(vm.uiState.value.selectedDebtInstallmentId)
        vm.onAmountChanged("300")
        vm.onSave()
        advanceUntilIdle()
        io.mockk.coVerify(exactly = 1) { repository.settleDebt(testUserId.value, match { it.installmentId == null }) }
    }

    @Test fun insufficientDebtPaymentFundsAreAnAccountErrorAndClearAfterEditingAmount() = runTest {
        val repository = debtRepositoryForExpense(fixed = false)
        coEvery { repository.settleDebt(testUserId.value, any()) } returns DebtCommandResult.Rejected("INSUFFICIENT_FUNDS")
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onApplicationSelected("debt")
        vm.onAmountChanged("400")
        vm.onSave()
        advanceUntilIdle()
        assertEquals(INSUFFICIENT_SOURCE_FUNDS, vm.uiState.value.accountError)
        assertNull(vm.uiState.value.generalError)
        vm.onAmountChanged("350")
        assertNull(vm.uiState.value.accountError)
    }

    @Test fun missingPreferredInterestCategoryBlocksInsteadOfUsingAnUnrelatedCategory() = runTest {
        val repository = debtRepositoryForExpense()
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onApplicationSelected("debt")
        assertNull(vm.uiState.value.debtInterestCategory)
        vm.onSave()
        advanceUntilIdle()
        assertEquals(MISSING_DEBT_INTEREST_CATEGORY, vm.uiState.value.generalError)
        io.mockk.coVerify(exactly = 0) { repository.settleDebt(any(), any()) }
    }

    @Test fun linkedExpenseUsesWalletBackingAccountAndSelectedInstallment() = runTest {
        val wallet = fakeInstrumentsRepo.accounts.first().copy(
            id = AccountId.generate(),
            alias = "Yape",
            type = AccountType.DIGITAL_WALLET,
            preset = com.kipu.app.feature.accounts.domain.model.AccountPreset.YAPE,
            linkedAccountId = testAccountId,
        )
        fakeInstrumentsRepo.accounts = fakeInstrumentsRepo.accounts + wallet
        fakeCategoriesRepo.includeInterestCategory = true
        val repository = debtRepositoryForExpense()
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onSourceAccountSelected(wallet.id.value)
        vm.onApplicationSelected("debt")
        assertEquals("Bancos", vm.uiState.value.debtInterestCategory?.name)
        assertEquals("first", vm.uiState.value.selectedDebtInstallmentId)
        assertEquals("240.00", vm.uiState.value.amountText)
        assertEquals("28.44", vm.uiState.value.debtInterestAmount)
        vm.onDebtInstallmentSelected("second")
        assertEquals("260.00", vm.uiState.value.amountText)
        assertEquals("8.44", vm.uiState.value.debtInterestAmount)
        vm.onAmountChanged("259.00")
        vm.onSave()
        advanceUntilIdle()
        io.mockk.coVerify(exactly = 1) {
            repository.settleDebt(testUserId.value, match {
                it.accountId == testAccountId.value && it.installmentId == "second" &&
                    it.principalMinor == 25900L && it.interestMinor == 844L && it.interestCategoryId == bankInterestCategoryId.value
            })
        }
    }

    @Test fun debtPrincipalExceedingInstallmentSetsInlineAmountErrorNotGeneralError() = runTest {
        fakeCategoriesRepo.includeInterestCategory = true
        val repository = debtRepositoryForExpense()
        val vm = newViewModel(debtRepository = repository)
        advanceUntilIdle()
        vm.onApplicationSelected("debt")
        assertEquals("first", vm.uiState.value.selectedDebtInstallmentId)

        vm.onAmountChanged("300")
        assertEquals(PRINCIPAL_EXCEEDS_INSTALLMENT, vm.uiState.value.amountError)
        assertNull(vm.uiState.value.generalError)

        vm.onSave()
        advanceUntilIdle()
        assertEquals(PRINCIPAL_EXCEEDS_INSTALLMENT, vm.uiState.value.amountError)
        assertNull(vm.uiState.value.generalError)
        io.mockk.coVerify(exactly = 0) { repository.settleDebt(any(), any()) }

        vm.onAmountChanged("200")
        assertNull(vm.uiState.value.amountError)

        // Repository rejection also maps to inline amountError, not generalError.
        coEvery { repository.settleDebt(testUserId.value, any()) } returns DebtCommandResult.Rejected("INSTALLMENT_PRINCIPAL_EXCEEDED")
        vm.onSave()
        advanceUntilIdle()
        assertEquals(PRINCIPAL_EXCEEDS_INSTALLMENT, vm.uiState.value.amountError)
        assertNull(vm.uiState.value.generalError)

        // Invalid debt interest sets inline debtInterestError and clears when corrected.
        vm.onDebtInterestChanged("12.345")
        assertNotNull(vm.uiState.value.debtInterestError)
        assertNull(vm.uiState.value.generalError)
        vm.onDebtInterestChanged("28.44")
        assertNull(vm.uiState.value.debtInterestError)
    }

    @Test fun quickMovementBannerSuppressesErrorsAlreadyDisplayedInline() {
        val amountState = QuickMovementUiState(
            type = MovementType.EXPENSE,
            selectedApplicationId = "debt",
            amountError = PRINCIPAL_EXCEEDS_INSTALLMENT,
        )
        assertNull(quickMovementBannerMessage(amountState, listOf(PRINCIPAL_EXCEEDS_INSTALLMENT)))

        val interestState = QuickMovementUiState(
            type = MovementType.EXPENSE,
            selectedApplicationId = "debt",
            debtInterestError = "Revisa el interés; usa hasta dos decimales y no un monto negativo.",
        )
        assertNull(quickMovementBannerMessage(interestState, listOf(interestState.debtInterestError!!)))

        val generalState = QuickMovementUiState(
            type = MovementType.EXPENSE,
            selectedApplicationId = "debt",
            generalError = MISSING_DEBT_INTEREST_CATEGORY,
        )
        assertEquals(MISSING_DEBT_INTEREST_CATEGORY, quickMovementBannerMessage(generalState, emptyList()))

        val transferState = QuickMovementUiState(
            type = MovementType.TRANSFER,
            destinationAccountError = "Selecciona la cuenta de destino",
        )
        assertEquals(
            "Selecciona la cuenta de destino",
            quickMovementBannerMessage(transferState, listOf("Selecciona la cuenta de destino")),
        )
    }

    @Test
    fun `assistant receipt draft keeps merchant account and products when edited and saved`() = runTest {
        val merchantId = MerchantId.generate().value
        val handoff = mockk<ActionDraftHandoff> {
            every { take("receipt", testUserId.value) } returns
                com.kipu.app.feature.movements.domain.PrefilledMovementDraft(
                    draft = com.kipu.app.feature.movements.domain.MovementDraft(
                        amountMinor = 2550,
                        categoryId = testCategoryId.value,
                        accountId = testAccountId.value,
                        currency = Currency.PEN,
                        date = LocalDate.of(2026, 11, 28),
                        note = "2× Café S/ 25.50",
                        merchantId = merchantId,
                    ),
                    isCard = false,
                    merchantName = "Tambo",
                    hasReceipt = true, duplicateReceipt = true,
                )
        }
        val form = newViewModel(SavedStateHandle(mapOf("draft" to "expense-receipt")), handoff)
        advanceUntilIdle()
        assertTrue(form.uiState.value.duplicateAssistantReceipt)
        assertEquals("Tambo", form.uiState.value.merchantName)
        assertEquals(merchantId, form.uiState.value.selectedMerchantId)
        assertEquals(testAccountId.value, form.uiState.value.selectedSourceAccountId)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())

        form.onAmountChanged("24.50")
        form.onSave()
        advanceUntilIdle()
        val command = fakeMovementRepo.registeredCommands.single()
        assertEquals(com.kipu.app.feature.movements.domain.model.MovementSource.OCR, command.captureSource)
        assertEquals(2450L, command.amountMinor)
        assertEquals(merchantId, command.merchantId)
        assertEquals(testAccountId.value, command.sourceAccountId)
        assertEquals("2× Café S/ 25.50", command.note)
    }

    @Test
    fun `transfer draft prefills and restores edits without consuming again`() = runTest {
        val date = LocalDate.of(2026, 11, 28)
        val savedState = SavedStateHandle(mapOf("draft" to "transfer"))
        val handoff = mockk<ActionDraftHandoff> {
            every { take("transfer", testUserId.value) } returns ActionProposal.Transfer(
                Currency.PEN, 20_000, testAccountId.value, transferAccountId.value, date, "Entre cuentas",
            )
        }
        val transfer = newViewModel(savedState, handoff)
        advanceUntilIdle()
        val initial = transfer.uiState.value
        assertEquals(MovementType.TRANSFER, initial.type)
        assertEquals("200.00", initial.amountText)
        assertEquals("PEN", initial.currency)
        assertEquals(testAccountId.value, initial.selectedSourceAccountId)
        assertEquals(transferAccountId.value, initial.selectedDestinationAccountId)
        assertEquals(date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), initial.occurredAt)
        assertEquals("Entre cuentas", initial.note)

        transfer.onAmountChanged("215")
        transfer.onNoteChanged("Revisada")
        advanceUntilIdle()
        val restored = newViewModel(SavedStateHandle(savedState.keys().associateWith { savedState.get<Any?>(it) }), handoff)
        advanceUntilIdle()
        assertEquals("215", restored.uiState.value.amountText)
        assertEquals("Revisada", restored.uiState.value.note)
        assertEquals(transferAccountId.value, restored.uiState.value.selectedDestinationAccountId)
        verify(exactly = 1) { handoff.take("transfer", testUserId.value) }
    }

    @Test
    fun `an unavailable transfer draft leaves editable fields blank`() = runTest {
        val handoff = mockk<ActionDraftHandoff> {
            every { take(any(), testUserId.value) } returns null
        }
        for (id in listOf("expired", "other-owner")) {
            val vm = newViewModel(SavedStateHandle(mapOf("draft" to id)), handoff)
            advanceUntilIdle()
            val state = vm.uiState.value
            assertEquals(MovementType.TRANSFER, state.type)
            assertEquals("", state.amountText)
            assertEquals("", state.note)
            assertNull(state.selectedSourceAccountId)
            assertNull(state.selectedDestinationAccountId)
        }
    }

    @Test
    fun `dictated installment purchases prefill the existing credit terms and remain editable`() = runTest {
        val visa = fakeInstrumentsRepo.creditCard.id
        val context = textDraftTestContext.copy(accounts = listOf(
            DraftAccount(visa.value, "BCP Visa", Currency.PEN, isCredit = true, network = "Visa"),
            DraftAccount(testAccountId.value, "BCP Sueldo", Currency.PEN, listOf("BCP"), accountType = AccountType.SAVINGS),
        ))
        val parser = LocalRuleParser()
        for ((index, case) in creditPhraseCases.withIndex()) {
            val draft = LocalActionExtractor.extract(
                LocalIntentClassifier.classify(case.phrase), case.phrase, context, parser, Currency.PEN,
            ) as ActionProposal.CreditInstallmentPurchase
            val id = "credit-$index"
            val handoff = mockk<ActionDraftHandoff> { every { take(id, testUserId.value) } returns draft }
            val saved = SavedStateHandle(mapOf("draft" to "expense-$id"))
            val vm = newViewModel(saved, handoff)
            advanceUntilIdle()
            val form = vm.uiState.value
            assertEquals(case.phrase, MovementType.EXPENSE, form.type)
            assertEquals(case.phrase, draft.cardId, form.selectedSourceCardId)
            assertNull(form.selectedSourceAccountId)
            assertTrue(form.requiresCreditCard)
            assertEquals(case.total?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty(), form.amountText)
            assertEquals(PurchaseType.INSTALLMENTS, form.creditPurchaseDraft.purchaseType)
            assertEquals(case.count.toString(), form.creditPurchaseDraft.installmentsText)
            assertEquals(if (case.interestFree) Financing.INTEREST_FREE else Financing.WITH_INTEREST, form.creditPurchaseDraft.financing)

            vm.onCreditPurchaseDraftChanged(form.creditPurchaseDraft.copy(installmentsText = "4"))
            advanceUntilIdle()
            val restored = newViewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }), handoff)
            advanceUntilIdle()
            assertEquals("4", restored.uiState.value.creditPurchaseDraft.installmentsText)
            verify(exactly = 1) { handoff.take(id, testUserId.value) }
        }
        assertTrue(fakeInstrumentsRepo.confirmedPurchases.isEmpty())
    }

    @Test
    fun `a noncredit instrument cannot save the installment purchase and first card selection retains dictated TEA`() = runTest {
        val phrase = "Compré una tele de 1200 en 12 cuotas con mi BCP TEA 22,5%"
        val context = textDraftTestContext.copy(accounts = listOf(
            DraftAccount(testAccountId.value, "BCP Sueldo", Currency.PEN, listOf("BCP"), accountType = AccountType.SAVINGS),
        ))
        val draft = LocalActionExtractor.extract(
            LocalIntentClassifier.classify(phrase), phrase, context, LocalRuleParser(), Currency.PEN,
        ) as ActionProposal.CreditInstallmentPurchase
        val handoff = mockk<ActionDraftHandoff> { every { take("credit", testUserId.value) } returns draft }
        val vm = newViewModel(SavedStateHandle(mapOf("draft" to "expense-credit")), handoff)
        advanceUntilIdle()
        vm.onSourceAccountSelected(testAccountId.value)
        vm.onSave()
        assertNull(vm.uiState.value.selectedSourceAccountId)
        assertEquals("Selecciona una tarjeta de crédito", vm.uiState.value.accountError)
        vm.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        advanceUntilIdle()
        assertEquals("22.5", vm.uiState.value.creditPurchaseDraft.teaPercentText)
        assertNotNull(vm.uiState.value.creditPurchaseSimulation)
        assertTrue(fakeInstrumentsRepo.confirmedPurchases.isEmpty())
        vm.onCategorySelected(vm.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        vm.onSave()
        advanceUntilIdle()
        val purchase = fakeInstrumentsRepo.confirmedPurchases.single()
        assertEquals(120_000L, purchase.amount.minorUnits)
        assertEquals(12, purchase.terms?.installmentsCount)
        assertEquals(2250, purchase.terms?.teaBps)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
    }

    @Test
    fun `a paid recurring phrase activates repeat and restores its configuration`() = runTest {
        val phrase = "Pagué 80 de Claude hoy y es mensual"
        val draft = LocalActionExtractor.extract(
            LocalIntentClassifier.classify(phrase), phrase, textDraftTestContext, LocalRuleParser(), Currency.PEN,
        ) as ActionProposal.Subscription
        val handoff = mockk<ActionDraftHandoff> { every { take("paid", testUserId.value) } returns draft }
        val saved = SavedStateHandle(mapOf("draft" to "expense-paid"))
        val vm = newViewModel(saved, handoff)
        advanceUntilIdle()
        val form = vm.uiState.value
        assertEquals(MovementType.EXPENSE, form.type)
        assertTrue(form.isRecurringExpenseDraft)
        assertTrue(form.registerRecurrenceAfterSave)
        assertEquals("MONTHLY", form.recurrenceConfig.frequency)
        assertEquals("80.00", form.amountText)
        assertEquals("Claude", form.merchantProvisionalText)
        assertNull(form.selectedSourceAccountId)
        val restored = newViewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }), handoff)
        advanceUntilIdle()
        assertTrue(restored.uiState.value.registerRecurrenceAfterSave)
        verify(exactly = 1) { handoff.take("paid", testUserId.value) }
    }

    @Test
    fun `manual recurrence option survives form restoration without recurring draft`() = runTest {
        val saved = SavedStateHandle()
        val vm = newViewModel(saved)
        advanceUntilIdle()
        vm.onRegisterRecurrenceChanged(true)
        advanceUntilIdle()
        assertEquals(false, vm.uiState.value.isRecurringExpenseDraft)
        assertTrue(vm.uiState.value.registerRecurrenceAfterSave)

        val restored = newViewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))
        advanceUntilIdle()
        assertEquals(false, restored.uiState.value.isRecurringExpenseDraft)
        assertTrue(restored.uiState.value.registerRecurrenceAfterSave)
    }

    @Test
    fun `two failed saves keep draft identity until reset`() = runTest {
        advanceUntilIdle()
        fakeMovementRepo.registrationFails = true
        viewModel.onAmountChanged("12.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(2, fakeMovementRepo.registeredCommands.size)
        assertEquals(fakeMovementRepo.registeredCommands[0].idempotencyKey, fakeMovementRepo.registeredCommands[1].idempotencyKey)
        val oldKey = fakeMovementRepo.registeredCommands.last().idempotencyKey
        viewModel.resetForm()
        viewModel.onAmountChanged("12.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()
        assertTrue(oldKey != fakeMovementRepo.registeredCommands.last().idempotencyKey)
    }

    @Test
    fun `card expense cannot opt into recurrence and saves without handoff`() = runTest {
        advanceUntilIdle()
        val event = async { viewModel.events.first() }
        val card = viewModel.uiState.value.availableCreditCards.first()
        viewModel.onRegisterRecurrenceChanged(true)
        viewModel.onSourceCardSelected(card.id.value)
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
        viewModel.onRegisterRecurrenceChanged(true)
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()
        val saved = event.await() as QuickMovementUiEvent.TransactionSaved
        assertEquals(1, fakeInstrumentsRepo.confirmedPurchases.size)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
        assertNull(saved.recurrenceSource)
        assertNull(saved.recurrenceDraft)
    }

    @Test
    fun `invalid recurrence configuration blocks saving without writing`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onRegisterRecurrenceChanged(true)
        viewModel.onRecurrenceConfigChanged(QuickRecurrenceConfig(frequency = "CUSTOM", customInterval = 0))
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals("Completa la frecuencia", viewModel.uiState.value.generalError)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
        assertEquals(false, viewModel.uiState.value.isSaving)
    }

    @Test
    fun `leaving expense turns recurrence off and returning does not rearm it`() = runTest {
        advanceUntilIdle()
        viewModel.onRegisterRecurrenceChanged(true)
        viewModel.onTypeSelected(MovementType.INCOME)
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
        viewModel.onRegisterRecurrenceChanged(true)
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
        viewModel.onTypeSelected(MovementType.EXPENSE)
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
    }

    @Test
    fun `selecting no link when already unlinked changes nothing`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("10")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onRegisterRecurrenceChanged(true)
        val before = viewModel.uiState.value
        viewModel.onApplicationSelected(null)
        assertEquals(before, viewModel.uiState.value)
    }

    @Test
    fun `recurrence opt in hands off only the successful saved expense and resets`() = runTest {
        advanceUntilIdle()
        val event = async { viewModel.events.first() }
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onMerchantProvisionalText("Servicio")
        viewModel.onRegisterRecurrenceChanged(true)
        viewModel.onSave()
        viewModel.onSave()
        advanceUntilIdle()
        val saved = event.await() as QuickMovementUiEvent.TransactionSaved
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
        assertEquals(2550L, saved.recurrenceSource?.transaction?.amountMinor)
        assertEquals("Servicio", saved.recurrenceSource?.merchantName)
        assertEquals("Servicio", saved.recurrenceDraft?.templateTransaction?.get("concept")?.toString()?.trim('"'))
        assertEquals("MONTHLY", saved.recurrenceDraft?.frequency)
        assertEquals(testAccountId.value, saved.recurrenceSource?.transaction?.sourceAccountId)
        // The form stays locked until the screen finishes creating the rule.
        assertEquals(true, viewModel.uiState.value.isSaving)
        viewModel.onRecurrenceFinished()
        assertEquals(false, viewModel.uiState.value.registerRecurrenceAfterSave)
        assertEquals(false, viewModel.uiState.value.isSaving)
    }

    @Test
    fun `failed expense emits no recurrence handoff and retry uses saved expense result`() = runTest {
        advanceUntilIdle()
        val event = async { viewModel.events.first() }
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onRegisterRecurrenceChanged(true)
        fakeMovementRepo.registrationFails = true
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(false, event.isCompleted)
        assertEquals(true, viewModel.uiState.value.registerRecurrenceAfterSave)
        fakeMovementRepo.registrationFails = false
        viewModel.onSave()
        advanceUntilIdle()
        assertNotNull((event.await() as QuickMovementUiEvent.TransactionSaved).recurrenceSource)
        assertEquals(2, fakeMovementRepo.registeredCommands.size)
    }

    @Test
    fun `recurrence opt in does not affect income`() = runTest {
        advanceUntilIdle()
        val event = async { viewModel.events.first() }
        viewModel.onRegisterRecurrenceChanged(true)
        viewModel.onTypeSelected(MovementType.INCOME)
        viewModel.onAmountChanged("25.50")
        viewModel.onSave()
        advanceUntilIdle()
        assertNull((event.await() as QuickMovementUiEvent.TransactionSaved).recurrenceSource)
    }

    @Test
    fun `transfer to card uses existing payment flow and clears selection on type change`() = runTest {
        advanceUntilIdle()
        val card = viewModel.uiState.value.availableCreditCards.first()
        viewModel.onTypeSelected(MovementType.TRANSFER)
        viewModel.onDestinationCardSelected(card.id.value)
        assertEquals(card.id.value, viewModel.uiState.value.selectedDestinationCardId)
        assertNull(viewModel.uiState.value.selectedDestinationAccountId)
        viewModel.onAmountChanged("10")
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(1, fakeInstrumentsRepo.paymentCalls)
        assertEquals(MovementType.EXPENSE, viewModel.uiState.value.type)
        assertNull(viewModel.uiState.value.selectedDestinationCardId)
    }

    @Test
    fun `selecting account destination clears card payment target`() = runTest {
        advanceUntilIdle()
        viewModel.onTypeSelected(MovementType.TRANSFER)
        viewModel.onDestinationCardSelected(viewModel.uiState.value.availableCreditCards.first().id.value)
        viewModel.onDestinationAccountSelected(transferAccountId.value)
        assertNull(viewModel.uiState.value.selectedDestinationCardId)
        assertEquals(transferAccountId.value, viewModel.uiState.value.selectedDestinationAccountId)
    }

    @Test
    fun `exceeded budget shows impact without blocking expense`() = runTest {
        advanceUntilIdle()
        val date = java.time.LocalDate.now()
        val interval = BudgetInterval(date, date.plusDays(1))
        val budget = Budget("budget", testUserId.value, "Diario", BudgetScope.Total, 1000L, "PEN",
            BudgetSchedule.Recurring(BudgetPeriodType.DAILY), createdOn = date)
        val period = BudgetPeriod("period", budget.id, testUserId.value, interval, 1000L, BudgetScope.Total)
        coEvery { consumption.current(any(), any(), any(), any()) } returns
            BudgetOutcome.Success(BudgetPeriodConsumption(period, BudgetConsumption(1000L, 900L)))
        budgets.value = listOf(budget)
        viewModel.onAmountChanged("5")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        advanceUntilIdle()
        assertEquals(140L, viewModel.uiState.value.budgetImpacts.single().projected.percentWhole)
        assertNull(viewModel.uiState.value.generalError)
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
    }

    @Test
    fun `budget lookup failure does not block saving`() = runTest {
        advanceUntilIdle()
        val date = java.time.LocalDate.now()
        coEvery { consumption.current(any(), any(), any(), any()) } throws IllegalStateException("unavailable")
        budgets.value = listOf(Budget("budget", testUserId.value, "Diario", BudgetScope.Total, 1000L, "PEN",
            BudgetSchedule.Recurring(BudgetPeriodType.DAILY), createdOn = date))
        viewModel.onAmountChanged("5")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.budgetImpacts.isEmpty())
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
    }

    @Test
    fun `card selection exposes purchase terms and a simulation but account selection removes it`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        viewModel.onAmountChanged("1200")
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.creditPurchaseSimulation)
        assertEquals(PurchaseType.DIRECT, viewModel.uiState.value.creditPurchaseValidation.terms?.purchaseType)
        viewModel.onSourceAccountSelected(testAccountId.value)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.creditPurchaseSimulation)
    }

    @Test
    fun `credit save passes accepted financing category and exact principal to confirmation`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        viewModel.onAmountChanged("1200")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        val draft = viewModel.uiState.value.creditPurchaseDraft.copy(purchaseType = PurchaseType.INSTALLMENTS, financing = Financing.WITH_INTEREST, installmentsText = "6", teaPercentText = "45,00", rateSource = PurchaseRateSource.USER_ENTERED)
        viewModel.onCreditPurchaseDraftChanged(draft)
        advanceUntilIdle()
        val previewTerms = requireNotNull(viewModel.uiState.value.creditPurchaseSimulation).terms
        viewModel.onSave(); advanceUntilIdle()
        val purchase = fakeInstrumentsRepo.confirmedPurchases.single()
        assertEquals(previewTerms, purchase.terms)
        assertEquals(4500, purchase.terms?.teaBps)
        assertEquals(Money(120000, Currency.PEN), purchase.amount)
        assertEquals(testCategoryId.value, purchase.categoryId)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
    }

    @Test
    fun `invalid installment counts and TEA stop credit confirmation with Spanish validation`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        viewModel.onAmountChanged("1200")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        for (count in listOf("0", "1", "37", "")) {
            viewModel.onCreditPurchaseDraftChanged(CreditPurchaseDraft(PurchaseType.INSTALLMENTS, installmentsText = count))
            viewModel.onSave(); advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.creditPurchaseValidation.installmentsError)
            assertEquals(false, viewModel.uiState.value.isSaving)
        }
        for (tea in listOf("", "0", "500.01", "1.001")) {
            viewModel.onCreditPurchaseDraftChanged(CreditPurchaseDraft(PurchaseType.INSTALLMENTS, Financing.WITH_INTEREST, "6", tea))
            viewModel.onSave(); advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.creditPurchaseValidation.teaError)
        }
        assertTrue(fakeInstrumentsRepo.confirmedPurchases.isEmpty())
    }

    @Test
    fun `stale form currency is rejected instead of silently using PEN for USD card`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        viewModel.onAmountChanged("10")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        // Model a restored form whose currency no longer matches the selected card.
        val field = QuickMovementViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = field.get(viewModel) as MutableStateFlow<QuickMovementUiState>
        state.value = state.value.copy(currency = "PEN", availableCreditCards = listOf(fakeInstrumentsRepo.creditCard.copy(currency = Currency.USD)))
        viewModel.onSave(); advanceUntilIdle()
        assertTrue(viewModel.uiState.value.generalError.orEmpty().contains("moneda de la tarjeta (USD)"))
        assertEquals(false, viewModel.uiState.value.isSaving)
        assertTrue(fakeInstrumentsRepo.confirmedPurchases.isEmpty())
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
    }

    @Test
    fun `returning from card to account keeps ordinary expense registration intact`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceCardSelected(fakeInstrumentsRepo.creditCard.id.value)
        viewModel.onSourceAccountSelected(testAccountId.value)
        viewModel.onAmountChanged("10")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave(); advanceUntilIdle()
        assertEquals(1000L, fakeMovementRepo.registeredCommands.single().amountMinor)
        assertTrue(fakeInstrumentsRepo.confirmedPurchases.isEmpty())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state defaults to expense with active accounts`() = runTest {
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals(MovementType.EXPENSE, state.type)
        assertEquals(testAccountId.value, state.selectedSourceAccountId)
        assertTrue(state.availableCategories.any { it.id == testCategoryId.value })
    }

    @Test
    fun `receipt prefill is editable and does not register before confirmation`() = runTest {
        advanceUntilIdle()
        val commands = mutableListOf<RegisterTransactionCommand>()
        viewModel.prepareReceiptDraft("receipt-1", 1250L, 1792594800000L, "Ana") {
            commands += it
            RegisterTransactionResult.Failure("Retry")
        }
        assertEquals("12.50", viewModel.uiState.value.amountText)
        assertEquals("", viewModel.uiState.value.merchantName)
        assertEquals(null, viewModel.uiState.value.merchantProvisionalText)
        assertEquals("Yape a Ana", viewModel.uiState.value.note)
        assertTrue(commands.isEmpty())
        viewModel.onAmountChanged("15.20")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(2, commands.size)
        assertEquals(1520L, commands.first().amountMinor)
        assertEquals("YAPE", commands.first().paymentChannel)
        assertEquals(commands.first().idempotencyKey, commands.last().idempotencyKey)
    }

    @Test
    fun `receipt cannot become credit purchase or foreign currency operation`() = runTest {
        advanceUntilIdle()
        var confirmations = 0
        viewModel.prepareReceiptDraft("receipt-2", 1250L, null, null) {
            confirmations++
            RegisterTransactionResult.Failure("Unexpected")
        }
        viewModel.onSourceAccountSelected(usdAccountId.value)
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(0, confirmations)
        assertNotNull(viewModel.uiState.value.generalError)
    }

    @Test
    fun `received yape receipt prefills income rather than expense`() = runTest {
        advanceUntilIdle()
        viewModel.prepareReceiptDraft("income-receipt", 2000L, 1792594800000L, "Remitente", MovementType.INCOME) {
            RegisterTransactionResult.Failure("Not confirmed")
        }
        assertEquals(MovementType.INCOME, viewModel.uiState.value.type)
        assertEquals("20.00", viewModel.uiState.value.amountText)
        assertEquals("Yape de Remitente", viewModel.uiState.value.note)
        assertEquals("", viewModel.uiState.value.merchantName)
        assertTrue(viewModel.uiState.value.availableCategories.any { it.id == testIncomeCategoryId.value })
    }

    @Test
    fun `receipt storage exception leaves editor retryable without exposing exception details`() = runTest {
        advanceUntilIdle()
        viewModel.prepareReceiptDraft("failed-receipt", 1250L, null, "Persona") {
            throw IllegalStateException("Sensitive internal detail")
        }
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.isSaving)
        assertTrue(viewModel.uiState.value.generalError.orEmpty().contains("reintentar"))
        assertEquals(false, viewModel.uiState.value.generalError.orEmpty().contains("Sensitive"))
    }

    @Test
    fun `changing type clears previous errors`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("")
        viewModel.onSave()
        assertNotNull(viewModel.uiState.value.amountError)

        viewModel.onTypeSelected(MovementType.INCOME)
        assertEquals(null, viewModel.uiState.value.amountError)
        assertEquals(MovementType.INCOME, viewModel.uiState.value.type)
    }

    @Test
    fun `category selector filters by income and hides categories for transfers`() = runTest {
        advanceUntilIdle()
        viewModel.onTypeSelected(MovementType.INCOME)

        assertEquals(listOf(testIncomeCategoryId.value), viewModel.uiState.value.availableCategories.map { it.id })

        viewModel.onTypeSelected(MovementType.TRANSFER)
        assertTrue(viewModel.uiState.value.availableCategories.isEmpty())
        assertEquals(null, viewModel.uiState.value.selectedCategoryId)
    }

    @Test
    fun `transfer command never carries a category`() = runTest {
        advanceUntilIdle()
        viewModel.onTypeSelected(MovementType.TRANSFER)
        viewModel.onAmountChanged("12.00")
        viewModel.onDestinationAccountSelected(transferAccountId.value)
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(null, fakeMovementRepo.registeredCommands.single().categoryId)
    }

    @Test
    fun `successful transfer event identifies transfer for immediate history visibility`() = runTest {
        advanceUntilIdle()
        val event = async { viewModel.events.first() }
        viewModel.onTypeSelected(MovementType.TRANSFER)
        viewModel.onAmountChanged("12.00")
        viewModel.onDestinationAccountSelected(transferAccountId.value)
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(MovementType.TRANSFER, (event.await() as QuickMovementUiEvent.TransactionSaved).movementType)
    }

    @Test
    fun `saving without amount sets amountError`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("0")
        viewModel.onSave()
        assertNotNull(viewModel.uiState.value.amountError)
    }

    @Test
    fun `saving expense without category sets categoryError`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("50.00")
        viewModel.onSave()
        assertNotNull(viewModel.uiState.value.categoryError)
    }

    @Test
    fun `valid expense registration succeeds`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(1, fakeMovementRepo.registeredCommands.size)
        assertEquals(2550L, fakeMovementRepo.registeredCommands.first().amountMinor)
    }

    @Test
    fun `active credit card can be selected for expense without registering a cash transaction`() = runTest {
        advanceUntilIdle()
        val card = fakeInstrumentsRepo.creditCard
        assertEquals(listOf(card.id.value), viewModel.uiState.value.availableCreditCards.map { it.id.value })

        viewModel.onSourceCardSelected(card.id.value)
        assertNull(viewModel.uiState.value.selectedSourceAccountId)
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onMerchantProvisionalText("Bodega")
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(card.id.value, fakeInstrumentsRepo.confirmedPurchases.single().cardId.value)
        assertEquals(2550L, fakeInstrumentsRepo.confirmedPurchases.single().amount.minorUnits)
        assertEquals("Bodega", fakeInstrumentsRepo.confirmedPurchases.single().merchant)
        assertEquals(testCategoryId.value, fakeInstrumentsRepo.confirmedPurchases.single().categoryId)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
    }

    @Test
    fun `leaving expense clears selected credit card source`() = runTest {
        advanceUntilIdle()
        val card = fakeInstrumentsRepo.creditCard

        viewModel.onSourceCardSelected(card.id.value)
        viewModel.onTypeSelected(MovementType.INCOME)

        assertNull(viewModel.uiState.value.selectedSourceCardId)
        assertEquals(testAccountId.value, viewModel.uiState.value.selectedSourceAccountId)
    }

    @Test
    fun `duplicate warning confirms with the same draft key`() = runTest {
        advanceUntilIdle()
        fakeMovementRepo.triggerDuplicateWarning = true

        viewModel.onAmountChanged("30.00")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showDuplicateWarning)
        val initialKey = viewModel.uiState.value.pendingCommandForDuplicate?.idempotencyKey
        assertNotNull(initialKey)

        fakeMovementRepo.triggerDuplicateWarning = false
        viewModel.onConfirmDuplicate()
        advanceUntilIdle()

        assertEquals(false, viewModel.uiState.value.showDuplicateWarning)
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
        assertTrue(fakeMovementRepo.registeredCommands.first().ignoreSimilarityWarning)
        assertEquals(initialKey, fakeMovementRepo.registeredCommands.first().idempotencyKey)
    }

    @Test
    fun `selecting a USD account updates the movement currency`() = runTest {
        advanceUntilIdle()
        viewModel.onSourceAccountSelected(usdAccountId.value)
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals("USD", fakeMovementRepo.registeredCommands.single().currency)
    }

    @Test
    fun `receipt similarity override preserves candidate identity`() = runTest {
        advanceUntilIdle()
        val register = RegisterTransaction(fakeMovementRepo, RegisterTransactionValidator())
        viewModel.prepareReceiptDraft("receipt-similar", 3000L, null, "Ana") { register(it) }
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        fakeMovementRepo.triggerDuplicateWarning = true
        viewModel.onSave()
        advanceUntilIdle()
        val candidateKey = viewModel.uiState.value.pendingCommandForDuplicate?.idempotencyKey
        assertNotNull(candidateKey)
        fakeMovementRepo.triggerDuplicateWarning = false
        viewModel.onConfirmDuplicate()
        advanceUntilIdle()
        assertEquals(candidateKey, fakeMovementRepo.registeredCommands.single().idempotencyKey)
        assertTrue(fakeMovementRepo.registeredCommands.single().ignoreSimilarityWarning)
    }

    @Test
    fun `provisional merchant is not sent as a catalog UUID`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onMerchantProvisionalText("Bodega del barrio")
        viewModel.onSave()
        advanceUntilIdle()

        val command = fakeMovementRepo.registeredCommands.single()
        assertEquals(null, command.merchantId)
        assertEquals("Bodega del barrio", command.merchantProvisionalText)
    }

    @Test
    fun `automatic occurrence follows current time until a date is selected`() = runTest {
        advanceUntilIdle()
        viewModel.refreshAutomaticTime(1_000L)
        assertEquals(1_000L, viewModel.uiState.value.occurredAt)
        viewModel.refreshAutomaticTime(61_000L)
        assertEquals(61_000L, viewModel.uiState.value.occurredAt)
        viewModel.onOccurredAtChanged(5_000L)
        viewModel.refreshAutomaticTime(121_000L)
        assertEquals(5_000L, viewModel.uiState.value.occurredAt)
        viewModel.resetForm()
        viewModel.refreshAutomaticTime(181_000L)
        assertEquals(181_000L, viewModel.uiState.value.occurredAt)
    }

    @Test
    fun `selected occurrence date is saved and success reports pending local sync`() = runTest {
        advanceUntilIdle()
        val selectedDate = java.time.Instant.parse("2026-09-18T14:30:00Z").toEpochMilli()
        val event = async { viewModel.events.first() }

        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onOccurredAtChanged(selectedDate)
        viewModel.onSave()
        advanceUntilIdle()

        assertEquals(selectedDate, fakeMovementRepo.registeredCommands.single().occurredAt)
        assertEquals(
            QuickMovementUiEvent.TransactionSaved("Guardado en este dispositivo · Pendiente de sincronización"),
            event.await(),
        )
    }

    @Test
    fun `catalog merchant uses its UUID and clears provisional text`() = runTest {
        advanceUntilIdle()
        viewModel.onAmountChanged("25.50")
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onMerchantProvisionalText("Bodega del barrio")
        val merchantId = MerchantId.generate()
        viewModel.onMerchantSelected(MerchantCatalogEntry(merchantId, "Tambo", "tambo"))
        viewModel.onSave()
        advanceUntilIdle()

        val command = fakeMovementRepo.registeredCommands.single()
        assertEquals(merchantId.value, command.merchantId)
        assertEquals(null, command.merchantProvisionalText)
    }

    @Test
    fun `premium catalog category offers checked preference and saves it after movement`() = runTest {
        fakeCategoriesRepo.premium.value = true
        advanceUntilIdle()
        val merchant = MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo")
        viewModel.onMerchantSelected(merchant)
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onAmountChanged("5")
        advanceUntilIdle()
        assertEquals("Recordar Alimentaci\u00f3n para Tambo", viewModel.uiState.value.rememberCategory?.label)
        assertEquals(true, viewModel.uiState.value.rememberCategory?.checked)
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(testCategoryId, fakeCategoriesRepo.merchantPreferences.single().categoryId)
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
    }

    @Test
    fun `remember option hides without premium or for provisional merchant`() = runTest {
        advanceUntilIdle()
        viewModel.onMerchantSelected(MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo"))
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.rememberCategory)
        fakeCategoriesRepo.premium.value = true
        viewModel.onMerchantProvisionalText("Tambo")
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.rememberCategory)
    }

    @Test
    fun `matching saved preference hides the option`() = runTest {
        fakeCategoriesRepo.premium.value = true
        val merchant = MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo")
        fakeCategoriesRepo.merchantPreferences = listOf(MerchantCategoryPreference(testUserId, merchant.id, testCategoryId))
        advanceUntilIdle()
        viewModel.onMerchantSelected(merchant)
        advanceUntilIdle()
        assertEquals(testCategoryId.value, viewModel.uiState.value.selectedCategoryId)
        assertNull(viewModel.uiState.value.rememberCategory)
    }

    @Test
    fun `unchecking preference saves movement without learning`() = runTest {
        fakeCategoriesRepo.premium.value = true
        advanceUntilIdle()
        viewModel.onMerchantSelected(MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo"))
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onAmountChanged("5")
        advanceUntilIdle()
        viewModel.onRememberCategoryChanged(false)
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
        assertTrue(fakeCategoriesRepo.merchantPreferences.isEmpty())
    }

    @Test
    fun `learning failure does not fail the saved movement`() = runTest {
        fakeCategoriesRepo.premium.value = true
        fakeCategoriesRepo.savePreferenceFails = true
        advanceUntilIdle()
        viewModel.onMerchantSelected(MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo"))
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value })
        viewModel.onAmountChanged("5")
        advanceUntilIdle()
        viewModel.onSave()
        advanceUntilIdle()
        assertEquals(1, fakeMovementRepo.registeredCommands.size)
        assertNull(viewModel.uiState.value.generalError)
        assertTrue(fakeCategoriesRepo.merchantPreferences.isEmpty())
    }

    @Test
    fun `income allows eligible category to be remembered`() = runTest {
        fakeCategoriesRepo.premium.value = true
        advanceUntilIdle()
        viewModel.onTypeSelected(MovementType.INCOME)
        viewModel.onMerchantSelected(MerchantCatalogEntry(MerchantId.generate(), "Tambo", "tambo"))
        viewModel.onCategorySelected(viewModel.uiState.value.availableCategories.first { it.id == testIncomeCategoryId.value })
        advanceUntilIdle()
        assertEquals("Recordar Salario para Tambo", viewModel.uiState.value.rememberCategory?.label)
    }

    @Test
    fun `merchant preference is applied to a future movement`() = runTest {
        advanceUntilIdle()
        val merchant = MerchantCatalogEntry(
            MerchantId.generate(), "Tambo", "tambo", defaultCategoryId = testCategoryId,
        )
        fakeCategoriesRepo.merchantPreferences = listOf(
            MerchantCategoryPreference(testUserId, merchant.id, fakeCategoriesRepo.preferenceCategoryId)
        )

        viewModel.onMerchantSelected(merchant)
        advanceUntilIdle()

        assertEquals(fakeCategoriesRepo.preferenceCategoryId.value, viewModel.uiState.value.selectedCategoryId)
    }

    @Test
    fun `merchant preference does not override an explicit category choice`() = runTest {
        advanceUntilIdle()
        val merchant = MerchantCatalogEntry(
            MerchantId.generate(), "Tambo", "tambo", defaultCategoryId = testCategoryId,
        )
        fakeCategoriesRepo.merchantPreferences = listOf(
            MerchantCategoryPreference(testUserId, merchant.id, fakeCategoriesRepo.preferenceCategoryId)
        )
        val explicitlySelected = viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value }
        viewModel.onCategorySelected(explicitlySelected)
        viewModel.onTypeSelected(MovementType.EXPENSE)

        viewModel.onMerchantSelected(merchant)
        advanceUntilIdle()

        assertEquals(explicitlySelected.id, viewModel.uiState.value.selectedCategoryId)
    }

    @Test
    fun `saving waits for the merchant preference before using the category`() = runTest {
        advanceUntilIdle()
        val merchant = MerchantCatalogEntry(
            MerchantId.generate(), "Tambo", "tambo", defaultCategoryId = testCategoryId,
        )
        fakeCategoriesRepo.merchantPreferences = listOf(
            MerchantCategoryPreference(testUserId, merchant.id, fakeCategoriesRepo.preferenceCategoryId)
        )
        fakeCategoriesRepo.preferenceLookupDelayMillis = 100L

        viewModel.onMerchantSelected(merchant)
        viewModel.onAmountChanged("25.50")
        viewModel.onSave()

        assertTrue(viewModel.uiState.value.isSaving)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
        advanceTimeBy(50L)
        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
        advanceUntilIdle()

        assertEquals(fakeCategoriesRepo.preferenceCategoryId.value, fakeMovementRepo.registeredCommands.single().categoryId)
    }

    @Test
    fun `failed preference lookup does not save the general category`() = runTest {
        advanceUntilIdle()
        val merchant = MerchantCatalogEntry(
            MerchantId.generate(), "Tambo", "tambo", defaultCategoryId = testCategoryId,
        )
        fakeCategoriesRepo.preferenceLookupFailure = IllegalStateException("local read failed")

        viewModel.onMerchantSelected(merchant)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.selectedCategoryId)
        assertEquals("No se pudo validar la preferencia del comercio.", viewModel.uiState.value.categoryError)

        viewModel.onAmountChanged("25.50")
        viewModel.onSave()
        advanceUntilIdle()

        assertTrue(fakeMovementRepo.registeredCommands.isEmpty())
    }

    @Test
    fun `createCategoryOrSubcategory creates root category when parent is null and selects it`() = runTest {
        advanceUntilIdle()
        val result = viewModel.createCategoryOrSubcategory(
            parentCategoryId = null,
            name = "Suscripciones",
            icon = "tv",
            color = "#8B5CF6",
            rememberFrequentMerchant = false,
        )
        advanceUntilIdle()

        assertTrue(result.isSuccess)
        val created = result.getOrThrow()
        assertEquals("Suscripciones", created.name)
        assertNull(created.parentCategoryId)
        assertEquals(created.id, viewModel.uiState.value.selectedCategoryId)
        assertEquals("Suscripciones", viewModel.uiState.value.selectedCategoryName)
    }

    @Test
    fun `createCategoryOrSubcategory creates subcategory when parent is provided and selects it`() = runTest {
        advanceUntilIdle()
        val parent = viewModel.uiState.value.availableCategories.first { it.id == testCategoryId.value }
        val result = viewModel.createCategoryOrSubcategory(
            parentCategoryId = parent.id,
            name = "Supermercado",
            icon = "shopping_cart",
            color = "#06B6D4",
            rememberFrequentMerchant = false,
        )
        advanceUntilIdle()

        assertTrue(result.isSuccess)
        val created = result.getOrThrow()
        assertEquals("Supermercado", created.name)
        assertEquals(parent.id, created.parentCategoryId)
        assertEquals(created.id, viewModel.uiState.value.selectedCategoryId)
        assertEquals("Supermercado", viewModel.uiState.value.selectedCategoryName)
    }

    private class FakeCategoriesRepo(
        private val userId: UserId,
        private val categoryId: CategoryId,
        private val incomeCategoryId: CategoryId,
    ) : CategoriesRepository {
        val premium = MutableStateFlow(false)
        var includeInterestCategory = false
        private val interestCategoryId = CategoryId("00000000-0000-0000-0000-000000000901")
        override fun observePremiumVerified(userId: UserId): Flow<Boolean> = premium
        val preferenceCategoryId = CategoryId.generate()
        private val preferences = MutableStateFlow<List<MerchantCategoryPreference>>(emptyList())
        var merchantPreferences: List<MerchantCategoryPreference>
            get() = preferences.value
            set(value) { preferences.value = value }
        var savePreferenceFails = false
        var preferenceLookupDelayMillis = 0L
        var preferenceLookupFailure: Exception? = null

        private fun categories() = listOf(
            Category(categoryId, null, null, CategoryOrigin.SYSTEM, true, categoryType = CategoryType.EXPENSE),
            Category(incomeCategoryId, null, null, CategoryOrigin.SYSTEM, true, categoryType = CategoryType.INCOME),
            Category(
                id = preferenceCategoryId,
                ownerId = userId,
                parentId = null,
                origin = CategoryOrigin.CUSTOM,
                isActive = true,
                categoryType = CategoryType.EXPENSE,
            ),
        ) + listOfNotNull(interestCategoryId.takeIf { includeInterestCategory }?.let {
            Category(it, null, null, CategoryOrigin.SYSTEM, true, categoryType = CategoryType.EXPENSE)
        })

        override fun observeCategories(userId: UserId): Flow<List<Category>> = flowOf(categories())
        override fun observeCategoryPresentations(userId: UserId): Flow<List<CategoryPresentation>> = flowOf(listOf(
            CategoryPresentation(categoryId, this.userId, "Alimentación", "restaurant", "#ffffff"),
            CategoryPresentation(incomeCategoryId, this.userId, "Salario", "work", "#ffffff"),
            CategoryPresentation(preferenceCategoryId, this.userId, "Compras", "shopping_cart", "#ffffff"),
        ) + listOfNotNull(interestCategoryId.takeIf { includeInterestCategory }?.let {
            CategoryPresentation(it, this.userId, "Bancos", "account_balance", "#ffffff")
        }))
        override suspend fun getCategory(categoryId: CategoryId): Category? = categories().firstOrNull { it.id == categoryId }
        override suspend fun createCategory(category: Category, presentation: CategoryPresentation): Result<Category> = Result.success(category)
        override suspend fun setCategoryActive(categoryId: CategoryId, isActive: Boolean): Result<Unit> = Result.failure(UnsupportedOperationException())
        override suspend fun updateCategoryPresentation(presentation: CategoryPresentation, expectedRevision: Long): Result<Unit> = Result.failure(UnsupportedOperationException())
        override fun searchMerchants(query: String): Flow<List<MerchantCatalogEntry>> = flowOf(emptyList())
        override fun observeMerchantCategoryPreferences(userId: UserId): Flow<List<MerchantCategoryPreference>> = flow {
            if (preferenceLookupDelayMillis > 0) delay(preferenceLookupDelayMillis)
            preferenceLookupFailure?.let { throw it }
            preferences.collect { emit(it) }
        }
        override suspend fun saveMerchantCategoryPreference(preference: MerchantCategoryPreference, expectedRevision: Long?): Result<Unit> {
            if (savePreferenceFails) return Result.failure(IllegalStateException("test failure"))
            merchantPreferences = listOf(preference)
            return Result.success(Unit)
        }
        override fun observeMovementClassification(movementId: MovementId): Flow<MovementClassification?> = flowOf(null)
        override suspend fun updateMovementClassification(classification: MovementClassification): Result<Unit> = Result.failure(UnsupportedOperationException())
        override fun observeConflicts(userId: UserId): Flow<List<CategoryConflict>> = flowOf(emptyList())
        override suspend fun resolveConflict(conflictId: ConflictId, chosenVersion: String): Result<Unit> = Result.failure(UnsupportedOperationException())
    }

    private class FakeMovementRepo : MovementRepository {
        val registeredCommands = mutableListOf<RegisterTransactionCommand>()
        var triggerDuplicateWarning = false
        var registrationFails = false

        override fun observeTransactions(userId: String): Flow<List<TransactionItem>> = flowOf(emptyList())
        override fun observeRecentTransactions(userId: String, limit: Int): Flow<List<TransactionItem>> = flowOf(emptyList())
        override suspend fun getTransactionById(userId: String, transactionId: String): Transaction? = null

        override suspend fun registerTransaction(command: RegisterTransactionCommand): RegisterTransactionResult {
            registeredCommands.add(command)
            if (registrationFails) return RegisterTransactionResult.Failure("test failure")
            return RegisterTransactionResult.Success(
                Transaction(
                    id = UUID.randomUUID().toString(),
                    userId = command.userId,
                    type = command.type,
                    amountMinor = command.amountMinor,
                    currency = command.currency,
                    sourceAccountId = command.sourceAccountId,
                    destinationAccountId = command.destinationAccountId,
                    categoryId = command.categoryId,
                    occurredAt = command.occurredAt,
                )
            )
        }

        override suspend fun findSimilarTransactions(
            userId: String,
            sourceAccountId: String,
            type: MovementType,
            amountMinor: Long,
            currency: String,
            occurredAt: Long,
            windowMillis: Long,
        ): List<Transaction> {
            if (triggerDuplicateWarning) {
                return listOf(
                    Transaction(
                        id = "tx_sim",
                        userId = userId,
                        type = type,
                        amountMinor = amountMinor,
                        currency = currency,
                        sourceAccountId = sourceAccountId,
                        categoryId = "cat-food",
                        occurredAt = occurredAt - 1000L,
                    )
                )
            }
            return emptyList()
        }

        override fun observeBalance(userId: String, accountId: String): Flow<Long?> = flowOf(0L)
    }

    private class FakeInstrumentsRepo(
        val accountId: AccountId,
        val usdAccountId: AccountId,
        val transferAccountId: AccountId,
        val userId: UserId,
    ) : FinancialInstrumentsRepository {
        val creditCard = CreditCard(
            id = CardId.generate(),
            userId = userId,
            alias = "BCP Visa",
            issuer = "BCP",
            network = CardNetwork.VISA,
            lastFourDigits = "7548",
            currency = Currency.PEN,
            creditLimitMinorUnits = 500000L,
            billingDay = 15,
            dueDay = 5,
        )
        data class Purchase(
            val cardId: CardId,
            val amount: Money,
            val merchant: String,
            val categoryId: String?,
            val terms: PurchaseTerms? = null,
        )
        val confirmedPurchases = mutableListOf<Purchase>()

        var accounts = listOf(
            Account(
                id = accountId,
                userId = userId,
                alias = "BCP Sueldo",
                type = AccountType.SAVINGS,
                currency = Currency.PEN,
                initialBalance = Money(100000L, Currency.PEN),
                openedAt = java.time.Instant.now(),
            ),
            Account(
                id = usdAccountId,
                userId = userId,
                alias = "Dólares",
                type = AccountType.SAVINGS,
                currency = Currency.USD,
                initialBalance = Money(100000L, Currency.USD),
                openedAt = java.time.Instant.now(),
            ),
            Account(
                id = transferAccountId,
                userId = userId,
                alias = "Cuenta secundaria",
                type = AccountType.SAVINGS,
                currency = Currency.PEN,
                initialBalance = Money(100000L, Currency.PEN),
                openedAt = java.time.Instant.now(),
            ),
        )

        override fun observeAccounts(activeOnly: Boolean): Flow<List<Account>> = flowOf(accounts)
        override fun observeCards(activeOnly: Boolean): Flow<List<Card>> = flowOf(listOf(creditCard))
        override fun observeActiveComputableCount(): Flow<Int> = flowOf(1)
        override fun observeAccountById(accountId: AccountId): Flow<Account?> = flowOf(accounts.find { it.id == accountId })
        override fun observeAccountBalance(accountId: AccountId): Flow<Money> {
            val account = accounts.firstOrNull { it.id == accountId }
            return flowOf(Money(100000L, account?.currency ?: Currency.PEN))
        }
        override fun observeCardById(cardId: CardId): Flow<Card?> = flowOf(null)
        override fun observeCardDebt(cardId: CardId): Flow<Money> = flowOf(Money(0L, Currency.PEN))
        override fun observeMovementsByAccount(accountId: AccountId): Flow<List<com.kipu.app.core.finance.domain.model.FinancialMovement>> = flowOf(emptyList())
        override suspend fun getActiveComputableCount(): Int = 1
        override suspend fun hasCardWithIdentity(issuer: String, network: com.kipu.app.feature.accounts.domain.model.CardNetwork, lastFourDigits: String): Boolean = false
        override suspend fun createLiquidAccount(account: Account, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Account> = Result.success(account)
        override suspend fun recordOpeningAdjustment(accountId: AccountId, correctedAmount: Money, correctedDate: java.time.Instant, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> = Result.success(Unit)
        override suspend fun updateAccountAppearance(accountId: AccountId, alias: String, preset: com.kipu.app.feature.accounts.domain.model.AccountPreset?, colorToken: String?, iconToken: String?, operationId: com.kipu.app.core.finance.domain.model.OperationId, cardLastFour: String?): Result<Unit> = Result.success(Unit)
        override suspend fun registerDebitCard(card: com.kipu.app.feature.accounts.domain.model.DebitCard, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<com.kipu.app.feature.accounts.domain.model.DebitCard> = Result.success(card)
        override suspend fun registerCreditCard(card: com.kipu.app.feature.accounts.domain.model.CreditCard, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<com.kipu.app.feature.accounts.domain.model.CreditCard> = Result.success(card)
        override suspend fun updateCardAppearance(cardId: CardId, alias: String?, preset: com.kipu.app.feature.accounts.domain.model.CardPreset?, colorToken: String?, iconToken: String?, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> = Result.success(Unit)
        override suspend fun deleteUnusedCard(cardId: CardId, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> = Result.success(Unit)
        var paymentCalls = 0
        override suspend fun payCreditCard(cardId: CardId, sourceAccountId: AccountId, paymentAmount: Money, effectiveAt: java.time.Instant, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> { paymentCalls++; return Result.success(Unit) }
        override suspend fun confirmCreditPurchase(cardId: CardId, amount: Money, merchant: String, effectiveAt: java.time.Instant, installments: Int, operationId: com.kipu.app.core.finance.domain.model.OperationId, categoryId: String, merchantId: String?, note: String?): Result<Unit> {
            confirmedPurchases += Purchase(cardId, amount, merchant, categoryId)
            return Result.success(Unit)
        }
        override suspend fun confirmCreditPurchaseWithTerms(cardId: CardId, amount: Money, merchant: String,
            effectiveAt: java.time.Instant, terms: PurchaseTerms, operationId: com.kipu.app.core.finance.domain.model.OperationId,
            categoryId: String, merchantId: String?, note: String?, processedAt: java.time.Instant?): Result<Unit> {
            confirmedPurchases += Purchase(cardId, amount, merchant, categoryId, terms)
            return Result.success(Unit)
        }
        override suspend fun instrumentDeletionPreview(instrumentId: String, isCard: Boolean): Result<com.kipu.app.feature.accounts.domain.DeleteOutcome> = error("Unused")
        override suspend fun deleteInstrument(instrumentId: String, isCard: Boolean, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<com.kipu.app.feature.accounts.domain.DeleteOutcome> = error("Unused")

        override suspend fun archiveInstrument(instrumentId: String, isCard: Boolean, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> = Result.success(Unit)
        override suspend fun reactivateInstrument(instrumentId: String, isCard: Boolean, operationId: com.kipu.app.core.finance.domain.model.OperationId): Result<Unit> = Result.success(Unit)
    }

    private class FakeSessionCoordinator(val userId: String) : SessionCoordinator {
        override val remoteSession: StateFlow<RemoteSession> = MutableStateFlow(RemoteSession.Valid(userId, java.time.Instant.now()))
        override val localAccess: StateFlow<LocalAccess> = MutableStateFlow(LocalAccess.Available(userId, RemoteSession.Valid(userId, java.time.Instant.now())))
        override val currentOwner: LocalOwner = LocalOwner(userId)
        override suspend fun setActiveOwner(userId: String) {}
        override suspend fun clearActiveOwner(explicit: Boolean) {}
        override suspend fun updateRemoteSession(session: RemoteSession) {}
        override suspend fun updateLockState(isLocked: Boolean, reason: String) {}
    }
}

package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.model.*
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference
import com.kipu.app.feature.movements.data.MovementLineItemStore
import com.kipu.app.feature.movements.data.local.MovementConflictProposalEntity
import com.kipu.app.feature.movements.domain.*
import com.kipu.app.feature.movements.domain.model.*
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MovementEditorRememberTest {
    private val dispatcher = StandardTestDispatcher()
    private val owner = UserId("61000000-0000-4000-8000-000000000001")
    private val merchant = MerchantCatalogEntry(MerchantId("merchant"), "Tambo", "tambo")
    private val category = Category(CategoryId("new"), null, null, CategoryOrigin.SYSTEM, true, categoryType = CategoryType.EXPENSE)
    private val oldCategory = Category(CategoryId("old"), null, null, CategoryOrigin.SYSTEM, true, categoryType = CategoryType.EXPENSE)
    private val repo = mockk<CategoriesRepository>()
    private val maintenance = mockk<MovementMaintenanceRepository>()
    private val movements = mockk<MovementRepository>()
    private val instruments = mockk<ObserveInstruments>()
    private val session = mockk<SessionCoordinator>()
    private val lineItemStore = mockk<MovementLineItemStore>()
    private val payload = MovementRevisionPayload(MovementType.EXPENSE, null, 100, "PEN", "account", categoryId = "old", merchantId = "merchant", occurredAt = 100)
    private val head = MovementRevisionHead("tx", owner.value, payload, MovementFinancialState.CONFIRMED, 1)

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { session.currentOwner } returns LocalOwner(owner.value)
        every { instruments.observeAccounts(true) } returns flowOf(emptyList())
        every { repo.observePremiumVerified(owner) } returns flowOf(true)
        every { repo.observeCategories(owner) } returns flowOf(listOf(category, oldCategory))
        every { repo.observeCategoryPresentations(owner) } returns flowOf(listOf(CategoryPresentation(category.id, owner, "Grasa", "food", "#ffffff"),
            CategoryPresentation(oldCategory.id, owner, "Comida", "food", "#ffffff")))
        every { repo.observeMerchantCategoryPreferences(owner) } returns flowOf(emptyList())
        coEvery { repo.getMerchantById(merchant.id) } returns merchant
        coEvery { maintenance.getRevisionHead(owner.value, "tx") } returns head
        coEvery { maintenance.getConflictProposals(owner.value, "tx") } returns emptyList()
        coEvery { maintenance.getRevisionAudit(owner.value, "tx") } returns emptyList()
        coEvery { lineItemStore.cachedSnapshot(owner.value, "tx") } returns null
        coEvery { movements.getTransactionById(owner.value, "tx") } returns Transaction(
            id = "tx", userId = owner.value, type = MovementType.EXPENSE, amountMinor = 100,
            currency = "PEN", sourceAccountId = "account", categoryId = "old", occurredAt = 100)
        coEvery { maintenance.revise(owner.value, any()) } returns MovementMutationResult.Success(head, false)
        coEvery { repo.saveMerchantCategoryPreference(any(), any()) } returns Result.success(Unit)
    }
    @After fun tearDown() = Dispatchers.resetMain()

    private fun create() = MovementEditorViewModel(session,
        ReviseTransaction(maintenance), maintenance, movements, instruments, ObserveCategories(repo), repo, lineItemStore,
        SetMerchantCategoryPreference(repo)).apply { loadTransaction("tx") }

    @Test fun `products alone are saved through a revision and leaving prompts to discard`() = runTest(dispatcher) {
        val original = listOf(MovementLineItem("Pan", 1.0, 100))
        val edited = listOf(MovementLineItem("Pan", 2.0, 150))
        val saveRevision = slot<suspend () -> MovementMutationResult>()
        coEvery { lineItemStore.cachedSnapshot(owner.value, "tx") } returns original
        coEvery { lineItemStore.revise(owner.value, any(), original, edited, capture(saveRevision)) } coAnswers {
            saveRevision.captured()
        }
        val vm = create()
        advanceUntilIdle()
        assertEquals(original.map(MovementLineItemInput::from), vm.uiState.value.lineItems)

        vm.onLineItemsChanged(edited.map(MovementLineItemInput::from))
        vm.onAttemptClose()
        assertTrue(vm.uiState.value.showConfirmDiscardDialog)
        vm.onDismissDiscardDialog()

        vm.onSave()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.generalError, vm.uiState.value.isSuccess)
        coVerify(exactly = 1) { maintenance.revise(owner.value, match { it.payload == payload }) }
        coVerify(exactly = 1) { lineItemStore.revise(owner.value, any(), original, edited, any()) }
    }

    @Test fun `invalid rows block saving and equivalent formatting is unchanged`() = runTest(dispatcher) {
        val original = MovementLineItem("Pan", 1.0, 100)
        coEvery { lineItemStore.cachedSnapshot(owner.value, "tx") } returns listOf(original)
        val vm = create()
        advanceUntilIdle()

        vm.onLineItemsChanged(listOf(MovementLineItemInput("Pan", "1,0", "1,00")))
        assertFalse(vm.uiState.value.hasUnsavedChanges)
        vm.onLineItemsChanged(listOf(MovementLineItemInput("Pan", "1", "1,001")))
        assertTrue(vm.uiState.value.hasUnsavedChanges)
        assertFalse(vm.uiState.value.lineItemsValid)
        vm.onSave()
        advanceUntilIdle()
        coVerify(exactly = 0) { maintenance.revise(any(), any()) }
    }

    @Test fun `rejected correction restores editable draft against current official revision`() = runTest(dispatcher) {
        coEvery { maintenance.getRevisionAudit(owner.value, "tx") } returns listOf(
            MovementRevisionAudit(3, "CORRECTION_REJECTED", 200, "REQUEST_HASH_MISMATCH",
                """{"id":"tx","type":"EXPENSE","amount_minor":141,"currency_code":"PEN","source_account_id":"account","category_id":"old","occurred_at":"1970-01-01T00:00:00.100Z","note":"retained","status":"REVISED","revision":2}"""))
        val vm = create(); advanceUntilIdle()
        assertEquals(100L, vm.uiState.value.initialAmountMinor)
        assertEquals("1.41", vm.uiState.value.amountText)
        assertEquals("retained", vm.uiState.value.note)
        assertEquals(1L, vm.uiState.value.expectedRevision)
        vm.onSave(); advanceUntilIdle()
        coVerify { maintenance.revise(owner.value, match { it.payload.amountMinor == 141L && it.expectedRevision == 1L }) }
    }

    @Test fun `unresolved conflict proposal is exposed as active proposal`() = runTest(dispatcher) {
        val proposal = MovementConflictProposalEntity(
            userId = owner.value,
            proposalId = "proposal-1",
            transactionId = "tx",
            commandId = "cmd-1",
            baseRevision = 1L,
            proposedRevisionId = "rev-2",
            proposedSnapshot = """{"id":"tx","type":"EXPENSE","amount_minor":250,"currency_code":"PEN","source_account_id":"account","category_id":"old","occurred_at":"1970-01-01T00:00:00.100Z","status":"REVISED","revision":2}""",
            localRevisionIds = "[]",
            remoteRevisionId = "rev-remote",
            resolution = "UNRESOLVED",
            createdAt = 100L,
            updatedAt = 100L,
        )
        coEvery { maintenance.getConflictProposals(owner.value, "tx") } returns listOf(proposal)

        val vm = create()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.hasConflict)
        assertEquals(proposal, vm.uiState.value.conflictProposal)
        assertEquals(250L, vm.uiState.value.conflictProposedAmountMinor)
        assertEquals(100L, vm.uiState.value.conflictProposedOccurredAt)
    }

    @Test fun `changed category offers and saves preference after revision`() = runTest(dispatcher) {
        val vm = create(); advanceUntilIdle()
        assertNull(vm.uiState.value.rememberCategory)
        vm.onCategorySelected(vm.uiState.value.availableCategories.first { it.id == "new" }); advanceUntilIdle()
        assertEquals("Recordar Grasa para Tambo", vm.uiState.value.rememberCategory?.label)
        assertEquals(true, vm.uiState.value.rememberCategory?.checked)
        vm.onSave(); advanceUntilIdle()
        assertTrue(vm.uiState.value.isSuccess)
        coVerify(exactly = 1) { repo.saveMerchantCategoryPreference(match { it.merchantId == merchant.id && it.categoryId == category.id }, null) }
    }

    @Test fun `changing only merchant offers existing category for the new merchant`() = runTest(dispatcher) {
        val vm = create(); advanceUntilIdle()
        vm.onMerchantSelected(MerchantCatalogEntry(MerchantId("other"), "Otro", "otro")); advanceUntilIdle()
        assertEquals("Recordar Comida para Otro", vm.uiState.value.rememberCategory?.label)
    }

    @Test fun `rejected revision never saves preference`() = runTest(dispatcher) {
        coEvery { maintenance.revise(owner.value, any()) } returns MovementMutationResult.Rejected("FAIL")
        val vm = create(); advanceUntilIdle()
        vm.onCategorySelected(vm.uiState.value.availableCategories.first { it.id == "new" }); advanceUntilIdle()
        vm.onSave(); advanceUntilIdle()
        assertFalse(vm.uiState.value.isSuccess)
        coVerify(exactly = 0) { repo.saveMerchantCategoryPreference(any(), any()) }
    }

    @Test fun `unchecked preference is not learned after revision`() = runTest(dispatcher) {
        val vm = create(); advanceUntilIdle()
        vm.onCategorySelected(vm.uiState.value.availableCategories.first { it.id == "new" }); advanceUntilIdle()
        vm.onRememberCategoryChanged(false)
        vm.onSave(); advanceUntilIdle()
        assertTrue(vm.uiState.value.isSuccess)
        coVerify(exactly = 0) { repo.saveMerchantCategoryPreference(any(), any()) }
    }
    @Test fun `income editor excludes expense choices but preserves its historical expense association`() = runTest(dispatcher) {
        val incomeCategory = category.copy(id = CategoryId("salary"), categoryType = CategoryType.INCOME)
        val shared = category.copy(id = CategoryId("shared"), categoryType = CategoryType.GENERAL)
        every { repo.observeCategories(owner) } returns flowOf(listOf(category, oldCategory, incomeCategory, shared))
        coEvery { maintenance.getRevisionHead(owner.value, "tx") } returns head.copy(payload = payload.copy(type = MovementType.INCOME))
        coEvery { movements.getTransactionById(owner.value, "tx") } returns Transaction(
            id = "tx", userId = owner.value, type = MovementType.INCOME, amountMinor = 100,
            currency = "PEN", sourceAccountId = "account", categoryId = "old", occurredAt = 100)
        val vm = create(); advanceUntilIdle()
        assertEquals(setOf("salary", "shared"), vm.uiState.value.selectableCategories.map { it.id }.toSet())
        assertEquals("old", vm.uiState.value.selectedCategoryId)
        vm.onCategorySelected(vm.uiState.value.availableCategories.first { it.id == "new" })
        assertEquals("old", vm.uiState.value.selectedCategoryId)
        vm.onCategorySelected(vm.uiState.value.selectableCategories.first { it.id == "salary" })
        assertEquals("salary", vm.uiState.value.selectedCategoryId)
    }

    @Test fun `load discard and redo exceptions reset loading and expose error`() = runTest(dispatcher) {
        coEvery { maintenance.getRevisionHead(owner.value, "tx") } throws IllegalStateException("db down")
        val failedLoad = create()
        advanceUntilIdle()
        assertFalse(failedLoad.uiState.value.isLoading)
        assertNotNull(failedLoad.uiState.value.generalError)

        coEvery { maintenance.getRevisionHead(owner.value, "tx") } returns head
        coEvery { maintenance.discardProposal(owner.value, "p1") } throws IllegalStateException("discard failed")
        coEvery { maintenance.redoProposal(owner.value, "p2") } throws IllegalStateException("redo failed")
        val vm = create()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)

        vm.onDiscardConflict("p1")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.generalError)

        vm.onRedoConflict("p2")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertNotNull(vm.uiState.value.generalError)
    }

}

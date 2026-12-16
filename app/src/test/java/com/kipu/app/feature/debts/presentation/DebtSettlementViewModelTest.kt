package com.kipu.app.feature.debts.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.categories.data.local.CategoryDao
import com.kipu.app.feature.categories.data.local.CategoryEntity
import com.kipu.app.feature.debts.domain.DebtAmountParser
import com.kipu.app.feature.debts.domain.DebtRepository
import com.kipu.app.feature.debts.domain.model.DebtDueBalance
import com.kipu.app.feature.debts.domain.model.DebtCommandResult
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.movements.data.local.BalanceProjectionEntity
import com.kipu.app.feature.movements.data.local.MovementDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class DebtSettlementViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun teardown() = Dispatchers.resetMain()

    private val interestCategoryId = "00000000-0000-0000-0000-000000000901"

    private fun fixture(): Triple<DebtSettlementViewModel, DebtSummary, DebtRepository> {
        val date = LocalDate.of(2025, 1, 1)
        val debt = DebtSummary("debt", "owner", DebtObligationType.PAYABLE, "YapeCrédito", 48000L, 48000L,
            "PEN", date, null, null, null, DebtLifecycleStatus.ACTIVE, "SYNCED", 1L)
        val repository = mockk<DebtRepository> {
            every { observeDebt("owner", "debt") } returns flowOf(debt)
            every { observeDueBalances("owner") } returns flowOf(listOf(
                DebtDueBalance("debt", "first", 1, date.plusMonths(1), 24000L, 24000L, null, null, 2844L),
            ))
        }
        val vm = DebtSettlementViewModel(SavedStateHandle(mapOf("debtId" to "debt")), repository,
            mockk<AccountDao> {
                every { observeActive("owner") } returns flowOf(listOf(AccountEntity(
                    id = "cash", userId = "owner", creationOperationId = "open", alias = "Caja", type = "CASH",
                    currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 50000,
                    openedAt = 1, createdAt = 1, updatedAt = 1,
                )))
            },
            mockk<MovementDao> { every { observeBalanceProjections("owner") } returns flowOf(emptyList()) },
            mockk<CategoryDao> {
                every { observeCategoriesForUser("owner") } returns flowOf(listOf(
                    CategoryEntity(interestCategoryId, null, null, "SYSTEM", createdAt = 1, updatedAt = 1, categoryType = "EXPENSE"),
                ))
                every { observePresentationsForUser("owner") } returns flowOf(emptyList())
            },
            mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent))
            },
        )
        return Triple(vm, debt, repository)
    }

    @Test fun submitsBothAmountsAndInstallmentAndMapsTheRepositoryLimitError() = runTest(dispatcher) {
        val (vm, _, repository) = fixture()
        coEvery { repository.settleDebt("owner", any()) } returns DebtCommandResult.Rejected("INSTALLMENT_PRINCIPAL_EXCEEDED")
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()
        coVerify(exactly = 1) {
            repository.settleDebt("owner", match {
                it.principalMinor == 24000L && it.interestMinor == 2844L &&
                    it.installmentId == "first" && it.interestCategoryId == interestCategoryId && it.accountId == "cash"
            })
        }
        assertEquals(PRINCIPAL_EXCEEDS_INSTALLMENT, vm.state.value.errorMessage)
    }

    @Test fun fixedInstallmentPrefillAndShortcutDoNotCountInterestTwice() = runTest(dispatcher) {
        val (vm, debt) = fixture()
        advanceUntilIdle()
        fun assertInstallment() {
            val state = vm.state.value
            assertEquals("first", state.selectedInstallmentId)
            val principal = requireNotNull(DebtAmountParser.toMinorUnits(state.principalAmount))
            val interest = requireNotNull(DebtAmountParser.toNonNegativeMinorUnits(state.interestAmount))
            assertEquals(24000L, principal)
            assertEquals(2844L, interest)
            assertEquals(26844L, principal + interest)
            assertEquals(24000L, state.principalLimit(debt))
        }
        assertInstallment()
        vm.useFullPrincipal()
        vm.useNextInstallment()
        assertInstallment()
    }

    @Test fun defaultsToAccountWithEnoughBalanceWhenFirstAccountHasInsufficientFunds() = runTest(dispatcher) {
        val date = LocalDate.of(2025, 1, 1)
        val debt = DebtSummary("debt", "owner", DebtObligationType.PAYABLE, "YapeCrédito", 48000L, 48000L,
            "PEN", date, null, null, null, DebtLifecycleStatus.ACTIVE, "SYNCED", 1L)
        val repository = mockk<DebtRepository> {
            every { observeDebt("owner", "debt") } returns flowOf(debt)
            every { observeDueBalances("owner") } returns flowOf(listOf(
                DebtDueBalance("debt", "first", 1, date.plusMonths(1), 24000L, 24000L, null, null, 2844L),
            ))
        }
        val plin = AccountEntity(
            id = "plin", userId = "owner", creationOperationId = "open1", alias = "Plin", type = "DIGITAL_WALLET",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 10000L,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        )
        val yape = AccountEntity(
            id = "yape", userId = "owner", creationOperationId = "open2", alias = "Yape", type = "DIGITAL_WALLET",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 180000L,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        )
        val vm = DebtSettlementViewModel(
            SavedStateHandle(mapOf("debtId" to "debt")),
            repository,
            mockk<AccountDao> { every { observeActive("owner") } returns flowOf(listOf(plin, yape)) },
            mockk<MovementDao>(relaxed = true) {
                every { observeBalanceProjections("owner") } returns flowOf(listOf(
                    BalanceProjectionEntity(accountId = "plin", userId = "owner", balanceMinor = 10000L, currencyCode = "PEN", updatedAt = 1L),
                    BalanceProjectionEntity(accountId = "yape", userId = "owner", balanceMinor = 180000L, currencyCode = "PEN", updatedAt = 1L),
                ))
            },
            mockk<CategoryDao> {
                every { observeCategoriesForUser("owner") } returns flowOf(listOf(
                    CategoryEntity(interestCategoryId, null, null, "SYSTEM", createdAt = 1, updatedAt = 1, categoryType = "EXPENSE"),
                ))
                every { observePresentationsForUser("owner") } returns flowOf(emptyList())
            },
            mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent))
            },
        )
        advanceUntilIdle()
        assertEquals("yape", vm.state.value.selectedAccountId)
    }

    @Test fun prefersLastUsedAccountWhenAffordableAndDoesNotOverrideManualSelection() = runTest(dispatcher) {
        val date = LocalDate.of(2025, 1, 1)
        val debt = DebtSummary("debt", "owner", DebtObligationType.PAYABLE, "YapeCrédito", 48000L, 48000L,
            "PEN", date, null, null, null, DebtLifecycleStatus.ACTIVE, "SYNCED", 1L)
        val repository = mockk<DebtRepository> {
            every { observeDebt("owner", "debt") } returns flowOf(debt)
            every { observeDueBalances("owner") } returns flowOf(listOf(
                DebtDueBalance("debt", "first", 1, date.plusMonths(1), 24000L, 24000L, null, null, 2844L),
            ))
        }
        val bcp = AccountEntity(
            id = "bcp", userId = "owner", creationOperationId = "open1", alias = "BCP", type = "BANK",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 200000L,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        )
        val yape = AccountEntity(
            id = "yape", userId = "owner", creationOperationId = "open2", alias = "Yape", type = "DIGITAL_WALLET",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 150000L,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        )
        val plin = AccountEntity(
            id = "plin", userId = "owner", creationOperationId = "open3", alias = "Plin", type = "DIGITAL_WALLET",
            currency = "PEN", presetId = null, color = null, icon = null, initialBalanceMinorUnits = 10000L,
            openedAt = 1, createdAt = 1, updatedAt = 1,
        )
        val vm = DebtSettlementViewModel(
            SavedStateHandle(mapOf("debtId" to "debt")),
            repository,
            mockk<AccountDao> { every { observeActive("owner") } returns flowOf(listOf(bcp, yape, plin)) },
            mockk<MovementDao>(relaxed = true) {
                every { observeBalanceProjections("owner") } returns flowOf(listOf(
                    BalanceProjectionEntity(accountId = "bcp", userId = "owner", balanceMinor = 200000L, currencyCode = "PEN", updatedAt = 1L),
                    BalanceProjectionEntity(accountId = "yape", userId = "owner", balanceMinor = 150000L, currencyCode = "PEN", updatedAt = 1L),
                    BalanceProjectionEntity(accountId = "plin", userId = "owner", balanceMinor = 10000L, currencyCode = "PEN", updatedAt = 1L),
                ))
                every { observeLastUsedDebtAccountId("owner", "debt") } returns flowOf("yape")
            },
            mockk<CategoryDao> {
                every { observeCategoriesForUser("owner") } returns flowOf(listOf(
                    CategoryEntity(interestCategoryId, null, null, "SYSTEM", createdAt = 1, updatedAt = 1, categoryType = "EXPENSE"),
                ))
                every { observePresentationsForUser("owner") } returns flowOf(emptyList())
            },
            mockk<SessionCoordinator> {
                every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent))
            },
        )
        advanceUntilIdle()
        assertEquals("yape", vm.state.value.selectedAccountId)

        // Manual choice to an underfunded wallet is preserved and does not block saving.
        coEvery { repository.settleDebt("owner", any()) } returns DebtCommandResult.Applied("debt", 2L, 24000L)
        vm.onAccountSelected("plin")
        assertEquals("plin", vm.state.value.selectedAccountId)
        vm.save()
        advanceUntilIdle()
        coVerify(exactly = 1) { repository.settleDebt("owner", match { it.accountId == "plin" }) }
    }

    @Test fun insufficientBalanceWarningFormatsDeficitAndIsNonBlocking() {
        assertEquals(
            "Tu cuenta quedará en S/ -168.44",
            settlementInsufficientBalanceWarning(
                payable = true,
                currencyCode = "PEN",
                accountBalanceMinor = 10_000L,
                paymentTotalMinor = 26_844L,
            ),
        )
        assertEquals(
            "Tu cuenta quedará en negativo",
            settlementInsufficientBalanceWarning(
                payable = true,
                currencyCode = "PEN",
                accountBalanceMinor = 10_000L,
                paymentTotalMinor = 26_844L,
                isMasked = true,
            ),
        )
        assertNull(
            settlementInsufficientBalanceWarning(
                payable = true,
                currencyCode = "PEN",
                accountBalanceMinor = 26_844L,
                paymentTotalMinor = 26_844L,
            ),
        )
        assertNull(
            settlementInsufficientBalanceWarning(
                payable = false,
                currencyCode = "PEN",
                accountBalanceMinor = 0L,
                paymentTotalMinor = 26_844L,
            ),
        )
    }

    @Test fun livePrincipalAndInterestValidationErrorsPopulateInlineFields() = runTest(dispatcher) {
        val (vm, _, _) = fixture()
        advanceUntilIdle()

        vm.onPrincipalAmountChange("300")
        assertEquals(PRINCIPAL_EXCEEDS_INSTALLMENT, vm.state.value.principalError)

        vm.onPrincipalAmountChange("0")
        assertEquals(INVALID_PRINCIPAL_MESSAGE, vm.state.value.principalError)

        vm.onPrincipalAmountChange("240.00")
        assertNull(vm.state.value.principalError)

        vm.onInterestAmountChange("-5")
        assertEquals(INVALID_INTEREST_MESSAGE, vm.state.value.interestError)

        vm.onInterestAmountChange("28.44")
        assertNull(vm.state.value.interestError)
    }
}

package com.kipu.app.feature.accounts.presentation

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.domain.FakeFinancialInstrumentsRepository
import com.kipu.app.feature.accounts.domain.MutableVerifiedPlanAccess
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.DebitCard
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.accounts.domain.usecase.UpdateInstrumentAppearance
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsPlanQuotaViewModelTest {
    @Test
    fun `dashboard and form state follow verified premium and free quotas`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val repo = FakeFinancialInstrumentsRepository().apply { activeComputableCount = 4 }
            val access = MutableVerifiedPlanAccess(false)
            val session = mockk<SessionCoordinator> {
                every { currentOwner } returns null
                every { localAccess } returns kotlinx.coroutines.flow.MutableStateFlow(
                    com.kipu.app.core.session.LocalAccess.Available("owner", com.kipu.app.core.session.RemoteSession.Absent),
                )
            }
            val vm = AccountsViewModel(
                observeFinancialDashboard = ObserveFinancialDashboard(repo, access),
                observeInstruments = ObserveInstruments(repo, access),
                createLiquidAccountUseCase = mockk(), recordOpeningAdjustmentUseCase = mockk(),
                updateInstrumentAppearanceUseCase = mockk(), archiveInstrumentUseCase = mockk(),
                reactivateInstrumentUseCase = mockk(), registerDebitCardUseCase = mockk(),
                registerCreditCardUseCase = mockk(), checkCardDuplicateUseCase = mockk(),
                payCreditCardUseCase = mockk(), confirmCreditPurchaseUseCase = mockk(),
                getReferentialRatesUseCase = mockk(), updatePersonalTeaUseCase = mockk(),
                financialInstrumentsRepository = repo, observeCategories = mockk(), sessionCoordinator = session,
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.instrumentsUiState.collect() }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.dashboardUiState.collect() }
            testScheduler.runCurrent()
            assertEquals(4, vm.instrumentsUiState.value.maxFreeQuota)
            assertEquals(4, vm.dashboardUiState.value.dashboardData?.maxFreeQuota)
            access.premium.value = true
            testScheduler.runCurrent()
            assertEquals(0, vm.instrumentsUiState.value.maxFreeQuota)
            assertEquals(0, vm.dashboardUiState.value.dashboardData?.maxFreeQuota)
            assertEquals(4, vm.instrumentsUiState.value.activeComputableCount)
            access.premium.value = false
            testScheduler.runCurrent()
            assertEquals(4, vm.instrumentsUiState.value.maxFreeQuota)
            assertEquals(4, vm.dashboardUiState.value.dashboardData?.maxFreeQuota)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `updateAccountAndDebitIdentity reports partial success when debit saved and appearance fails`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            val userId = UserId.generate()
            val account = Account(
                id = AccountId.generate(),
                userId = userId,
                alias = "Ahorro BCP",
                type = AccountType.SAVINGS,
                currency = Currency.PEN,
                initialBalance = Money(0L, Currency.PEN),
                openedAt = Instant.EPOCH,
            )
            val card = DebitCard(
                id = CardId.generate(),
                userId = userId,
                alias = "Débito",
                issuer = "BCP",
                network = CardNetwork.VISA,
                lastFourDigits = "1234",
                currency = Currency.PEN,
                linkedAccountId = account.id,
            )
            val repo = object : FakeFinancialInstrumentsRepository() {
                init {
                    createdAccounts.add(account)
                }

                override suspend fun updateDebitCardIdentity(
                    cardId: CardId,
                    lastFourDigits: String,
                    operationId: OperationId,
                ): Result<Unit> = Result.success(Unit)

                override suspend fun updateAccountAppearance(
                    accountId: AccountId,
                    alias: String,
                    preset: AccountPreset?,
                    colorToken: String?,
                    iconToken: String?,
                    operationId: OperationId,
                    cardLastFour: String?,
                ): Result<Unit> = Result.failure(IllegalStateException("db failure"))
            }
            val updateAppearance = UpdateInstrumentAppearance(repo)
            val session = mockk<SessionCoordinator> {
                every { currentOwner } returns null
                every { localAccess } returns kotlinx.coroutines.flow.MutableStateFlow(
                    com.kipu.app.core.session.LocalAccess.Available(userId.value, com.kipu.app.core.session.RemoteSession.Absent),
                )
            }
            val vm = AccountsViewModel(
                observeFinancialDashboard = ObserveFinancialDashboard(repo),
                observeInstruments = ObserveInstruments(repo),
                createLiquidAccountUseCase = mockk(),
                recordOpeningAdjustmentUseCase = mockk(),
                updateInstrumentAppearanceUseCase = updateAppearance,
                archiveInstrumentUseCase = mockk(),
                reactivateInstrumentUseCase = mockk(),
                registerDebitCardUseCase = mockk(),
                registerCreditCardUseCase = mockk(),
                checkCardDuplicateUseCase = mockk(),
                payCreditCardUseCase = mockk(),
                confirmCreditPurchaseUseCase = mockk(),
                getReferentialRatesUseCase = mockk(),
                updatePersonalTeaUseCase = mockk(),
                financialInstrumentsRepository = repo,
                observeCategories = mockk(),
                sessionCoordinator = session,
            )

            vm.updateAccountAndDebitIdentity(
                account = account,
                alias = "Nuevo alias",
                preset = null,
                colorToken = null,
                iconToken = null,
                card = card,
                digits = "9876",
            )
            val event = vm.events.first()
            assertTrue(event is AccountUiEvent.Error)
            val message = (event as AccountUiEvent.Error).message
            assertTrue("Expected partial success detail, got: $message", message.contains("tarjeta de débito se guardó") && message.contains("db failure"))
        } finally {
            Dispatchers.resetMain()
        }
    }
}

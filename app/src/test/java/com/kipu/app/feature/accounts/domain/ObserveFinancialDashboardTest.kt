package com.kipu.app.feature.accounts.domain

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.Card
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.usecase.ObserveFinancialDashboard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ObserveFinancialDashboardTest {

    private val testUserId = UserId.generate()

    @Test
    fun `affiliated wallet reflects parent balance but is counted once in dashboard total`() = runTest {
        val bankId = AccountId.generate()
        val walletId = AccountId.generate()
        val bank = Account(
            id = bankId, userId = testUserId, alias = "BCP principal", type = AccountType.SAVINGS,
            currency = Currency.PEN, preset = AccountPreset.BCP, initialBalance = Money(0L, Currency.PEN),
            openedAt = java.time.Instant.now(),
        )
        val wallet = Account(
            id = walletId, userId = testUserId, alias = "Yape", type = AccountType.DIGITAL_WALLET,
            currency = Currency.PEN, preset = AccountPreset.YAPE, initialBalance = Money(0L, Currency.PEN),
            openedAt = java.time.Instant.now(), linkedAccountId = bankId,
        )
        val repo = object : FakeFinancialInstrumentsRepository() {
            override fun observeAccounts(activeOnly: Boolean): Flow<List<Account>> = flowOf(listOf(bank, wallet))
            override fun observeAccountBalance(accountId: AccountId): Flow<Money> = when (accountId) {
                bankId -> flowOf(Money(25_000L, Currency.PEN))
                walletId -> flowOf(Money(0L, Currency.PEN))
                else -> flowOf(Money(0L, Currency.PEN))
            }
        }

        val dashboard = ObserveFinancialDashboard(repo)().first()

        assertEquals(25_000L, dashboard.totalPen.minorUnits)
        assertEquals(25_000L, dashboard.liquidAccounts.single { it.account.id == walletId }.balance.minorUnits)
    }

    @Test
    fun `dashboard totals include archived account balances while liquidAccounts list filters them out`() = runTest {
        val activeAccId = AccountId.generate()
        val archivedAccId = AccountId.generate()

        val activeAccount = Account(
            id = activeAccId,
            userId = testUserId,
            alias = "Ahorros Activa",
            type = AccountType.SAVINGS,
            currency = Currency.PEN,
            initialBalance = Money(100_00L, Currency.PEN),
            openedAt = java.time.Instant.now(),
            isArchived = false,
        )

        val archivedAccount = Account(
            id = archivedAccId,
            userId = testUserId,
            alias = "Ahorros Archivada",
            type = AccountType.SAVINGS,
            currency = Currency.PEN,
            initialBalance = Money(50_00L, Currency.PEN),
            openedAt = java.time.Instant.now(),
            isArchived = true,
        )

        val fakeRepo = object : FakeFinancialInstrumentsRepository() {
            override fun observeAccounts(activeOnly: Boolean): Flow<List<Account>> {
                val all = listOf(activeAccount, archivedAccount)
                return flowOf(if (activeOnly) all.filter { !it.isArchived } else all)
            }

            override fun observeAccountBalance(accountId: AccountId): Flow<Money> {
                return when (accountId) {
                    activeAccId -> flowOf(Money(100_00L, Currency.PEN))
                    archivedAccId -> flowOf(Money(50_00L, Currency.PEN))
                    else -> flowOf(Money(0L, Currency.PEN))
                }
            }
        }

        val useCase = ObserveFinancialDashboard(fakeRepo)
        val dashboard = useCase().first()

        // totalPen must include both active and archived balances: 100.00 + 50.00 = 150.00 PEN
        assertEquals(150_00L, dashboard.totalPen.minorUnits)
        // liquidAccounts must only show the active account
        assertEquals(1, dashboard.liquidAccounts.size)
        assertEquals(activeAccId, dashboard.liquidAccounts[0].account.id)
    }

    @Test
    fun `dashboard displays archived credit card if it has remaining debt but hides it if debt is zero`() = runTest {
        val cardWithDebtId = CardId.generate()
        val cardZeroDebtId = CardId.generate()

        val cardWithDebt = CreditCard(
            id = cardWithDebtId,
            userId = testUserId,
            alias = "Visa con deuda",
            issuer = "BCP",
            network = CardNetwork.VISA,
            lastFourDigits = "1111",
            currency = Currency.PEN,
            creditLimitMinorUnits = 1000_00L,
            billingDay = 15,
            dueDay = 5,
            isArchived = true,
        )

        val cardZeroDebt = CreditCard(
            id = cardZeroDebtId,
            userId = testUserId,
            alias = "Visa sin deuda",
            issuer = "BBVA",
            network = CardNetwork.VISA,
            lastFourDigits = "2222",
            currency = Currency.PEN,
            creditLimitMinorUnits = 1000_00L,
            billingDay = 15,
            dueDay = 5,
            isArchived = true,
        )

        val fakeRepo = object : FakeFinancialInstrumentsRepository() {
            override fun observeCards(activeOnly: Boolean): Flow<List<Card>> {
                val all = listOf(cardWithDebt, cardZeroDebt)
                return flowOf(if (activeOnly) all.filter { !it.isArchived } else all)
            }

            override fun observeCardDebt(cardId: CardId): Flow<Money> {
                return when (cardId) {
                    cardWithDebtId -> flowOf(Money(200_00L, Currency.PEN))
                    cardZeroDebtId -> flowOf(Money(0L, Currency.PEN))
                    else -> flowOf(Money(0L, Currency.PEN))
                }
            }
        }

        val useCase = ObserveFinancialDashboard(fakeRepo)
        val dashboard = useCase().first()

        // Only the archived card with nonzero debt remains visible so the user can settle it
        assertEquals(1, dashboard.creditCards.size)
        assertEquals(cardWithDebtId, dashboard.creditCards[0].card.id)
        assertEquals(200_00L, dashboard.creditCards[0].debt.minorUnits)
    }

    @Test
    fun `dashboard money breakdown includes transport cards and sums to hero total`() {
        val bank = com.kipu.app.feature.accounts.domain.model.AccountWithBalance(
            account = Account(
                id = AccountId.generate(),
                userId = testUserId,
                alias = "BCP",
                type = AccountType.SAVINGS,
                currency = Currency.PEN,
                preset = AccountPreset.BCP,
                initialBalance = Money(100_00L, Currency.PEN),
                openedAt = java.time.Instant.EPOCH,
            ),
            balance = Money(100_00L, Currency.PEN),
        )
        val cash = com.kipu.app.feature.accounts.domain.model.AccountWithBalance(
            account = Account(
                id = AccountId.generate(),
                userId = testUserId,
                alias = "Efectivo",
                type = AccountType.CASH,
                currency = Currency.PEN,
                preset = AccountPreset.CASH,
                initialBalance = Money(30_00L, Currency.PEN),
                openedAt = java.time.Instant.EPOCH,
            ),
            balance = Money(30_00L, Currency.PEN),
        )
        val transport = com.kipu.app.feature.accounts.domain.model.AccountWithBalance(
            account = Account(
                id = AccountId.generate(),
                userId = testUserId,
                alias = "Metropolitano",
                type = AccountType.TRANSPORT_CARD,
                currency = Currency.PEN,
                preset = AccountPreset.METROPOLITANO,
                initialBalance = Money(20_00L, Currency.PEN),
                openedAt = java.time.Instant.EPOCH,
            ),
            balance = Money(20_00L, Currency.PEN),
        )

        val breakdown = com.kipu.app.feature.accounts.domain.usecase.dashboardMoneyBreakdown(listOf(bank, cash, transport))
        val penTotal = breakdown.totalByCurrency.getValue(Currency.PEN)
        val penBank = breakdown.bankByCurrency[Currency.PEN] ?: 0L
        val penCash = breakdown.cashByCurrency[Currency.PEN] ?: 0L
        val penTransport = breakdown.transportByCurrency[Currency.PEN] ?: 0L

        assertEquals(150_00L, penTotal)
        assertEquals(100_00L, penBank)
        assertEquals(30_00L, penCash)
        assertEquals(20_00L, penTransport)
        assertEquals(penTotal, penBank + penCash + penTransport)
    }
}

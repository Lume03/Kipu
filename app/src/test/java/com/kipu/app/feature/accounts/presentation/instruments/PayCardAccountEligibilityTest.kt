package com.kipu.app.feature.accounts.presentation.instruments

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.AccountWithBalance
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class PayCardAccountEligibilityTest {
    @Test
    fun `credit card payment only offers active bank and savings accounts with funds`() {
        val candidates = listOf(
            accountWithBalance("cash", AccountType.CASH, 100_00L),
            accountWithBalance("bank", AccountType.BANK, 100_00L),
            accountWithBalance("savings", AccountType.SAVINGS, 50_00L),
            accountWithBalance("empty", AccountType.BANK, 0L),
            accountWithBalance("archived", AccountType.SAVINGS, 100_00L, archived = true),
            accountWithBalance("locked", AccountType.BANK, 100_00L, planLocked = true),
            accountWithBalance("usd", AccountType.BANK, 100_00L, currency = Currency.USD),
        )

        assertEquals(
            listOf("bank", "savings"),
            eligibleCardPaymentAccounts(candidates, Currency.PEN).map { it.account.alias },
        )
    }

    @Test
    fun `initial pay card amount hides exact debt when balance masking is enabled`() {
        assertEquals("", initialPayCardAmountInput(123_450L, isMasked = true))
        assertEquals("1,234.50", initialPayCardAmountInput(123_450L, isMasked = false))
    }

    @Test
    fun `selected payment account resolves fresh instance by id and falls back when removed`() {
        val bank = accountWithBalance("bank", AccountType.BANK, 100_00L)
        val savings = accountWithBalance("savings", AccountType.SAVINGS, 50_00L)
        val refreshedSavings = savings.copy(balance = Money(75_00L, Currency.PEN))

        val kept = resolveSelectedPayCardAccount(listOf(bank, refreshedSavings), savings.account.id)
        assertEquals(savings.account.id, kept?.account?.id)
        assertEquals(75_00L, kept?.balance?.minorUnits)

        val fallback = resolveSelectedPayCardAccount(listOf(bank), savings.account.id)
        assertEquals(bank.account.id, fallback?.account?.id)
    }

    private fun accountWithBalance(
        id: String,
        type: AccountType,
        balance: Long,
        archived: Boolean = false,
        planLocked: Boolean = false,
        currency: Currency = Currency.PEN,
    ) = AccountWithBalance(
        account = Account(
            id = AccountId(java.util.UUID.randomUUID().toString()),
            userId = UserId(java.util.UUID.randomUUID().toString()),
            alias = id,
            type = type,
            currency = currency,
            initialBalance = Money(balance, currency),
            openedAt = Instant.EPOCH,
            isArchived = archived,
            isPlanLocked = planLocked,
        ),
        balance = Money(balance, currency),
    )
}

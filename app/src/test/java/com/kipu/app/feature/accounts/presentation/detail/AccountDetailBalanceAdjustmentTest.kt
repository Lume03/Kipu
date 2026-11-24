package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountDetailBalanceAdjustmentTest {
    @Test
    fun increasesCurrentBalanceByCorrectingOnlyTheDifference() {
        val adjustment = CurrentBalanceAdjustment(currentMinor = 53_219, realMinor = 54_419, effectiveOpeningMinor = 10_000)

        assertEquals(1_200L, adjustment.differenceMinor)
        assertEquals(11_200L, adjustment.correctedOpeningMinor)
    }

    @Test
    fun decreasesFromTheEffectiveOpeningAfterAnEarlierAdjustment() {
        val adjustment = CurrentBalanceAdjustment(currentMinor = 54_419, realMinor = 53_919, effectiveOpeningMinor = 11_200)

        assertEquals(-500L, adjustment.differenceMinor)
        assertEquals(10_700L, adjustment.correctedOpeningMinor)
    }

    @Test
    fun identifiesWhenTheDesiredBalanceWouldRequireANegativeOpening() {
        val adjustment = CurrentBalanceAdjustment(currentMinor = 3_000, realMinor = 500, effectiveOpeningMinor = 2_000)

        assertEquals(-500L, adjustment.correctedOpeningMinor)
    }

    @Test
    fun affiliatedWalletOnlyTargetsItsParentAccount() {
        val parent = Account(
            id = AccountId.generate(),
            userId = UserId.generate(),
            alias = "BCP",
            type = AccountType.SAVINGS,
            currency = Currency.PEN,
            initialBalance = Money(10_000, Currency.PEN),
            openedAt = Instant.EPOCH,
        )
        val wallet = parent.copy(
            id = AccountId.generate(),
            alias = "Yape",
            type = AccountType.DIGITAL_WALLET,
            preset = AccountPreset.YAPE,
            linkedAccountId = parent.id,
        )

        assertEquals(parent, balanceAdjustmentAccount(wallet, parent, null))
        assertNull(balanceAdjustmentAccount(wallet, null, null))
        assertNull(balanceAdjustmentAccount(wallet, wallet, null))
        assertEquals(wallet.id, balanceAdjustmentAccount(wallet.copy(linkedAccountId = null), null, null)?.id)
        assertEquals(parent, balanceAdjustmentAccount(null, null, parent))
    }
}

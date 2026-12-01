package com.kipu.app.feature.widgets.ui

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.feature.widgets.data.AccountRow
import com.kipu.app.feature.widgets.data.WidgetData
import com.kipu.app.feature.widgets.data.WidgetState
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CamayocWidgetBalanceTest {
    @Test
    fun wideWidgetShowsAvailableSolesWithCents() {
        assertEquals("S/ 12.34", ready().camayocBalanceText(wide = true))
    }

    @Test
    fun privacyMasksAvailableSolesEvenWhenBalanceIsNegative() {
        val state = ready(amount = Money(-1234, Currency.PEN), privacyEnabled = true)
        assertEquals("S/ ••••", state.camayocBalanceText(wide = true))
    }

    @Test
    fun compactWidgetAndMissingOrNonSolBalancesOmitTheAmount() {
        assertNull(ready().camayocBalanceText(wide = false))
        assertNull(ready(hasAccounts = false).camayocBalanceText(wide = true))
        assertNull(ready(Money(1234, Currency.USD)).camayocBalanceText(wide = true))
    }

    @Test
    fun lockedSignedOutAndUnavailableStatesOmitTheAmount() {
        listOf(WidgetState.Locked, WidgetState.SignedOut, WidgetState.Unavailable).forEach {
            assertNull(it.camayocBalanceText(wide = true))
        }
    }

    private fun ready(
        amount: Money = Money(1234, Currency.PEN),
        privacyEnabled: Boolean = false,
        hasAccounts: Boolean = true,
    ): WidgetState {
        val data = mockk<WidgetData> {
            every { free } returns amount
            every { hideAmounts } returns privacyEnabled
            every { accounts } returns if (hasAccounts) listOf(AccountRow("Cuenta", amount, null, false)) else emptyList()
        }
        return WidgetState.Ready(data)
    }
}

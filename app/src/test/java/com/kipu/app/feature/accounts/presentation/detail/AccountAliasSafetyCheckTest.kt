package com.kipu.app.feature.accounts.presentation.detail

import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.Card
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountAliasSafetyCheckTest {
    @Test fun `plain cash and savings appearance saves skip the card alias guard`() {
        assertTrue(Card.isForbiddenSensitiveCardInput("2026"))
        assertFalse(aliasNeedsCardSafetyCheck(AccountType.CASH, false, false, ""))
        assertFalse(aliasNeedsCardSafetyCheck(AccountType.SAVINGS, false, false, ""))
        assertFalse(aliasNeedsCardSafetyCheck(AccountType.DIGITAL_WALLET, false, false, ""))
    }

    @Test fun `card creation and debit registration still run the guard`() {
        assertTrue(aliasNeedsCardSafetyCheck(AccountType.DIGITAL_WALLET, true, false, ""))
        assertTrue(aliasNeedsCardSafetyCheck(AccountType.BANK, false, false, "1234"))
        assertTrue(aliasNeedsCardSafetyCheck(AccountType.BANK, false, true, ""))
        assertTrue(aliasNeedsCardSafetyCheck(AccountType.CREDIT_LIABILITY, false, false, ""))
    }
}

package com.kipu.app.feature.debts.domain

import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.MoneyInputParser

object DebtAmountParser {
    private val zeroAmount = Regex("^0(?:[.,]0{1,2})?$")

    fun toMinorUnits(input: String): Long? {
        return MoneyInputParser.parseMinorUnits(input)
            ?.takeIf { it in 1L..Money.MAX_MONEY_MINOR }
    }

    fun toNonNegativeMinorUnits(input: String): Long? {
        val normalized = input.trim()
        if (normalized.isEmpty() || zeroAmount.matches(normalized)) return 0L
        return toMinorUnits(normalized)
    }
}

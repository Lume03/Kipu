package com.kipu.app.feature.assistant

import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.assistant.domain.findReceiptDuplicate
import com.kipu.app.feature.movements.domain.MovementDraft
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.Transaction
import com.kipu.app.feature.movements.domain.model.TransactionItem
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantReceiptDuplicateTest {
    private val day = LocalDate.of(2026, 12, 2)
    private val draft = MovementDraft(amountMinor = 2500, currency = Currency.PEN, date = day)
    private val expense = Transaction(
        id = "expense", userId = "owner", type = MovementType.EXPENSE, amountMinor = 2500,
        currency = "PEN", sourceAccountId = "cash", categoryId = "food",
        occurredAt = day.atTime(23, 59).atZone(LIMA_BUSINESS_ZONE).toInstant().toEpochMilli(),
    )

    @Test fun matchesDayInLimaAndNormalizedOrMissingMerchant() {
        assertEquals(expense.id, findReceiptDuplicate(draft, "Tambo", listOf(TransactionItem(expense, merchantName = "TáMBO"))))
        assertEquals(expense.id, findReceiptDuplicate(draft, "Tambo", listOf(TransactionItem(expense))))
    }

    @Test fun ignoresDifferentAmountCurrencyDateOrKnownMerchant() {
        assertNull(findReceiptDuplicate(draft, "Tambo", listOf(
            TransactionItem(expense.copy(amountMinor = 2501)),
            TransactionItem(expense.copy(currency = "USD")),
            TransactionItem(expense.copy(occurredAt = expense.occurredAt + 60_000)),
            TransactionItem(expense, merchantName = "KFC"),
        )))
    }
}

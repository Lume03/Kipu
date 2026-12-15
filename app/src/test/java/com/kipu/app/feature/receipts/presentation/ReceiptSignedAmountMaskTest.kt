package com.kipu.app.feature.receipts.presentation

import com.kipu.app.feature.receipts.domain.ReceiptCandidate
import com.kipu.app.feature.receipts.domain.ReceiptCandidateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReceiptSignedAmountMaskTest {
    private val candidate = ReceiptCandidate(
        id = "c", ownerId = "o", amountMinor = 12_345L, occurredAt = null, recipient = "Ana", reference = null,
        referenceFingerprint = null, imageFingerprint = "f", status = ReceiptCandidateStatus.PENDING,
        createdAt = 0L, updatedAt = 0L, isIncome = false,
    )

    @Test fun `masked amount has no digits for accessibility labels`() {
        val masked = candidate.signedAmount(full = true, masked = true)
        assertFalse(masked.any(Char::isDigit))
        assertFalse(candidate.signedAmount(full = false, masked = true).any(Char::isDigit))
    }

    @Test fun `unmasked amount keeps the exact value`() {
        assertEquals("−S/ 123.45", candidate.signedAmount(full = true))
    }
}

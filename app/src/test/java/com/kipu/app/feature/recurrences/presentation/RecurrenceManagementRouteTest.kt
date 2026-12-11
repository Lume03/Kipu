package com.kipu.app.feature.recurrences.presentation

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.kipu.app.feature.capture.domain.ExpectedPayment
import com.kipu.app.feature.capture.domain.ExpectedPaymentStatus
import com.kipu.app.ui.theme.KipuTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w375dp-h812dp")
class RecurrenceManagementRouteTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun dateDefaultsAndValidationClampFutureDatesWithInlineMessage() {
        val today = LocalDate.of(2026, 11, 1)
        assertEquals(today, defaultConfirmPaymentDate(LocalDate.of(2026, 11, 3), today))
        assertEquals(LocalDate.of(2026, 10, 29), defaultConfirmPaymentDate(LocalDate.of(2026, 10, 29), today))

        val valid = validateConfirmPaymentDate("2026-11-01", today)
        assertEquals(today, valid.parsedDate)
        assertNull(valid.errorMessage)

        val future = validateConfirmPaymentDate("2026-11-03", today)
        assertNull(future.parsedDate)
        assertEquals("La fecha del pago no puede ser futura.", future.errorMessage)

        val invalid = validateConfirmPaymentDate("2026-13-01", today)
        assertNull(invalid.parsedDate)
        assertEquals("Usa una fecha válida con formato AAAA-MM-DD.", invalid.errorMessage)
    }

    @Test
    fun confirmDialogPrefillsTodayInsideReminderWindowAndShowsFutureDateError() {
        val today = LocalDate.of(2026, 11, 1)
        val payment = ExpectedPayment(
            id = "exp-1",
            ownerId = "owner",
            recurrenceId = "rec-1",
            dueDate = LocalDate.of(2026, 11, 3),
            expectedAmountMinor = 1200L,
            currency = "PEN",
            status = ExpectedPaymentStatus.EXPECTED,
            matchedTransactionId = null,
            matchedCandidateId = null,
            createdAt = 1L,
            updatedAt = 1L,
        )
        val confirmed = mutableListOf<Pair<Long, LocalDate>>()
        compose.setContent {
            KipuTheme {
                val formState = rememberConfirmExpectedPaymentFormState(payment = payment, today = today)
                Column {
                    ConfirmExpectedPaymentFields(
                        currency = payment.currency,
                        displayName = "Alquiler",
                        account = "BCP",
                        category = "Vivienda",
                        formState = formState,
                        error = null,
                    )
                    ConfirmExpectedPaymentSubmitButton(
                        formState = formState,
                        saving = false,
                        onConfirm = { amount, date -> confirmed += amount to date },
                    )
                }
            }
        }

        compose.onNodeWithTag("confirm_payment_date").assertTextContains("2026-11-01")
        compose.onNodeWithTag("confirm_payment_submit").assertIsEnabled().performClick()
        assertEquals(listOf(1200L to today), confirmed)

        compose.onNodeWithTag("confirm_payment_date").performTextReplacement("2026-11-03")
        compose.onNodeWithText("La fecha del pago no puede ser futura.").assertIsDisplayed()
        compose.onNodeWithTag("confirm_payment_submit").assertIsNotEnabled()
    }
}

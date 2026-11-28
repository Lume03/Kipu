package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.LocalActionExtractor
import com.kipu.app.feature.movements.domain.LocalIntentClassifier
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.subscriptionPhraseCases
import com.kipu.app.feature.movements.domain.textDraftTestContext
import com.kipu.app.feature.recurrences.domain.paymentTemplateValue
import com.kipu.app.feature.recurrences.presentation.RecurrenceFormDraftViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecurrenceFormDraftViewModelTest {
    @Test
    fun `subscription phrases prefill the existing recurrence form and are consumed once`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.Absent))
            val session = mockk<SessionCoordinator> { every { localAccess } returns access }
            val context = textDraftTestContext.copy(today = LocalDate.of(2026, 11, 28))
            val parser = LocalRuleParser()
            for ((index, case) in subscriptionPhraseCases.withIndex()) {
                val proposal = LocalActionExtractor.extract(
                    LocalIntentClassifier.classify(case.phrase), case.phrase, context, parser, Currency.PEN,
                ) as ActionProposal.Subscription
                val id = "subscription-$index"
                val handoff = mockk<ActionDraftHandoff> { every { take(id, "owner") } returns proposal }
                val state = SavedStateHandle(mapOf("recurrenceDraftId" to id))
                val model = RecurrenceFormDraftViewModel(state, session, handoff)
                advanceUntilIdle()
                val form = requireNotNull(model.prefill.value?.draft)
                assertEquals(case.phrase, case.amount.toString(), form.templateTransaction.paymentTemplateValue("amount_minor"))
                assertEquals(case.phrase, case.service, form.templateTransaction.paymentTemplateValue("concept")?.lowercase())
                assertEquals(case.phrase, if (case.income) "INCOME" else "EXPENSE", form.templateTransaction.paymentTemplateValue("type"))
                assertEquals(case.phrase, case.cadence.frequency.formValue, form.frequency)
                assertEquals(case.phrase, case.cadence.interval.toLong(), form.intervalCount)
                assertEquals(case.phrase, case.cadence.customUnit, form.customIntervalUnit)
                assertEquals(case.nextDueDate ?: LocalDate.now(LIMA_BUSINESS_ZONE), form.nextDueDate)
                assertEquals(form.nextDueDate, form.startDate)
                assertEquals(if (case.approximate) "APPROXIMATE" else "FIXED", form.amountMode)
                assertEquals(2, form.reminderLeadDays)
                assertEquals(case.accountId, form.templateTransaction.paymentTemplateValue("source_account_id"))
                if (case.income) assertNull(form.templateTransaction.paymentTemplateValue("category_id"))

                val saved = SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) })
                val restored = RecurrenceFormDraftViewModel(saved, session, handoff)
                advanceUntilIdle()
                assertEquals("owner", restored.prefill.value?.owner)
                assertNull(restored.prefill.value?.draft)
                verify(exactly = 1) { handoff.take(id, "owner") }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

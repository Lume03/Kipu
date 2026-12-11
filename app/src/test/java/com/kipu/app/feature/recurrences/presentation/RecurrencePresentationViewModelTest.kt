package com.kipu.app.feature.recurrences.presentation

import androidx.lifecycle.ViewModelStore
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.capture.domain.ExpectedPaymentStore
import com.kipu.app.feature.recurrences.domain.RecurrenceLifecycleUseCase
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.ResolveExpectedPayment
import com.kipu.app.feature.recurrences.domain.model.RecurrenceRule
import com.kipu.app.feature.recurrences.domain.model.RecurrenceStatus
import com.kipu.app.feature.recurrences.domain.model.RecurrenceSyncState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecurrencePresentationViewModelTest {
    @Test
    fun confirmResumeGuardsAgainstConcurrentSavesAndClearsResumePreviewOnError() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val viewModelStore = ViewModelStore()
        try {
            val pausedRule = RecurrenceRule(
                id = "rule-1",
                userId = "owner",
                templateTransaction = buildJsonObject {
                    put("concept", "Internet")
                    put("amount_minor", 9900L)
                    put("currency_code", "PEN")
                },
                amountMode = "FIXED",
                frequency = "MONTHLY",
                intervalCount = 1L,
                customIntervalUnit = null,
                startDate = LocalDate.parse("2026-10-01"),
                endDate = null,
                nextDueDate = LocalDate.parse("2026-11-01"),
                reminderLeadDays = 2,
                status = RecurrenceStatus.PAUSED,
                revision = 2L,
                syncState = RecurrenceSyncState.SYNCED,
                createdAt = Instant.EPOCH,
                updatedAt = Instant.EPOCH,
            )
            val gate = CompletableDeferred<com.kipu.app.feature.recurrences.domain.model.RecurrenceCommandResult>()
            val repository = mockk<RecurrenceRepository> {
                every { observeAll("owner") } returns flowOf(listOf(pausedRule))
                coEvery { setStatus("owner", "rule-1", 2L, "ACTIVE", any()) } coAnswers { gate.await() }
            }
            val expectedPayments = mockk<ExpectedPaymentStore> {
                every { observeByOwner("owner") } returns flowOf(emptyList())
            }
            val session = mockk<SessionCoordinator> {
                every { currentOwner } returns LocalOwner("owner")
                every { localAccess } returns MutableStateFlow(LocalAccess.Available("owner", RemoteSession.Absent))
            }
            val clock = Clock.fixed(Instant.parse("2026-11-10T15:00:00Z"), ZoneOffset.UTC)
            val vm = RecurrencePresentationViewModel(
                repository = repository,
                lifecycle = RecurrenceLifecycleUseCase(repository, clock),
                sessionCoordinator = session,
                expectedPayments = expectedPayments,
                resolveExpectedPayment = mockk<ResolveExpectedPayment>(relaxed = true),
            )
            viewModelStore.put("recurrence", vm)
            testScheduler.runCurrent()
            assertEquals(1, vm.state.value.recurrences.size)

            vm.requestResume(pausedRule)
            assertNotNull(vm.state.value.resumePreview)

            vm.confirmResume()
            vm.confirmResume()
            testScheduler.runCurrent()

            coVerify(exactly = 1) { repository.setStatus("owner", "rule-1", 2L, "ACTIVE", any()) }

            gate.completeExceptionally(IllegalStateException("sync failed"))
            testScheduler.runCurrent()

            assertFalse(vm.state.value.isSaving)
            assertNull(vm.state.value.resumePreview)
            assertNotNull(vm.state.value.errorMessage)
        } finally {
            viewModelStore.clear()
            Dispatchers.resetMain()
        }
    }
}

package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.data.MovementAiQuota
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.MovementInterpretationResult
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.textDraftTestContext
import com.kipu.app.feature.movements.domain.model.MovementSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TextMovementViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.RefreshRequired("owner")))
    private val session = mockk<SessionCoordinator> { every { localAccess } returns access }
    private val store = mockk<TextMovementStore>()
    private val interpretation = mockk<MovementInterpretation>()
    private lateinit var viewModel: TextMovementViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { store.loadContext("owner") } returns textDraftTestContext
        val parser = LocalRuleParser()
        coEvery { interpretation.interpret("owner", any(), textDraftTestContext, any(), any()) } answers {
            MovementInterpretationResult(parser.parse(secondArg(), thirdArg()))
        }
        viewModel = TextMovementViewModel(session, store, parser, interpretation)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun missingAmountAndUnknownAccountBlockSave() = runTest {
        interpret("Pagué el taxi")
        runCurrent()
        assertEquals(DraftField.AMOUNT, viewModel.state.value.blockingField)
        assertFalse(viewModel.state.value.canSave)
        viewModel.save()
        runCurrent()
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }

        assertTrue(viewModel.correct(0, "fueron 12"))
        assertEquals(DraftField.ACCOUNT, viewModel.state.value.blockingField)
        assertTrue(viewModel.correct(0, "con efectivo"))
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun partialCorrectionOnlyChangesAmount() = runTest {
        interpret("Gasté 35 en almuerzo con BCP ayer")
        runCurrent()
        val before = viewModel.state.value.drafts.single()
        assertTrue(viewModel.correct(0, "fueron 45"))
        assertEquals(before.copy(amountMinor = 4500), viewModel.state.value.drafts.single())
    }

    @Test
    fun voiceFallbackShowsQuotaAndStillRequiresConfirmation() = runTest {
        val text = "Pagué treinta por almuerzo con efectivo"
        val drafts = LocalRuleParser().parse("Gasté 30 en almuerzo con efectivo", textDraftTestContext)
        val quota = MovementAiQuota(1, 100)
        coEvery { interpretation.interpret("owner", text, textDraftTestContext, any(), any()) } returns
            MovementInterpretationResult(drafts, InterpretationStatus.AI, quota)
        viewModel.interpretVoice(text)
        runCurrent()
        val state = viewModel.state.value
        assertEquals(MovementSource.VOICE, state.captureSource)
        assertEquals(InterpretationStatus.AI, state.interpretationStatus)
        assertEquals(quota, state.aiQuota)
        assertTrue(state.canSave)
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }
    }

    @Test
    fun waitingForAiShowsTheActiveStepAndHidesQuotaOnFailure() = runTest {
        val phrase = "Pagué treinta por almuerzo con efectivo"
        val response = CompletableDeferred<MovementInterpretationResult>()
        coEvery { interpretation.interpret("owner", phrase, textDraftTestContext, any(), any()) } coAnswers {
            arg<() -> Unit>(3).invoke()
            response.await()
        }
        interpret(phrase)
        runCurrent()
        assertTrue(viewModel.state.value.busy)
        assertTrue(viewModel.state.value.requestingAi)
        assertNull(viewModel.state.value.aiQuota)
        response.complete(MovementInterpretationResult(
            LocalRuleParser().parse(phrase, textDraftTestContext),
            InterpretationStatus.UNAVAILABLE,
            MovementAiQuota(5, 100),
        ))
        runCurrent()
        assertFalse(viewModel.state.value.busy)
        assertFalse(viewModel.state.value.requestingAi)
        assertEquals(InterpretationStatus.UNAVAILABLE, viewModel.state.value.interpretationStatus)
        assertNull(viewModel.state.value.aiQuota)
    }

    @Test
    fun pickingCategoryAlternativeResolvesReview() = runTest {
        interpret("50 en Tambo con efectivo")
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertEquals(listOf("food", "home"), draft.categoryAlternatives)
        assertFalse(viewModel.state.value.canSave)
        viewModel.updateDraft(0) { it.copy(categoryId = "home", categoryAlternatives = emptyList()) }
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun choosingAccountChipResolvesReviewWithoutChangingTheAmountOrCategory() = runTest {
        val phrase = "Taxi 12 con tarjeta de crédito"
        val second = DraftAccount("qore", "Qore", Currency.PEN, isCredit = true)
        val context = textDraftTestContext.copy(accounts = textDraftTestContext.accounts + second)
        coEvery { store.loadContext("owner") } returns context
        coEvery { interpretation.interpret("owner", phrase, context, any(), any()) } returns
            MovementInterpretationResult(LocalRuleParser().parse(phrase, context))
        interpret(phrase)
        runCurrent()
        val before = viewModel.state.value.drafts.single()
        assertEquals(listOf("visa", "qore"), before.accountAlternatives)
        assertFalse(viewModel.state.value.canSave)
        viewModel.selectAccount(0, "nonexistent")
        assertEquals(before, viewModel.state.value.drafts.single())
        viewModel.selectAccount(0, "qore")
        assertEquals(before.copy(accountId = "qore", currency = Currency.PEN, accountAlternatives = emptyList()),
            viewModel.state.value.drafts.single())
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun duplicateRequiresExplicitConfirmation() = runTest {
        interpret("Taxi 12 con efectivo")
        runCurrent()
        coEvery { store.save("owner", any(), false, MovementSource.TEXT) } throws TextMovementWriteException(TextMovementWriteIssue.DUPLICATE)
        coEvery { store.save("owner", any(), true, MovementSource.TEXT) } returns listOf("id")
        viewModel.save()
        runCurrent()
        assertTrue(viewModel.state.value.possibleDuplicate)
        assertFalse(viewModel.state.value.canSave)
        assertNull(viewModel.undo.value)
        viewModel.save(allowDuplicate = true)
        runCurrent()
        assertEquals(listOf("id"), viewModel.undo.value?.ids)
    }

    @Test
    fun undoReversesAllMovementsInTheBatchOnce() = runTest {
        interpret("Taxi 12 con efectivo y almuerzo 28 en BCP")
        runCurrent()
        val drafts = viewModel.state.value.drafts
        val ids = listOf("taxi", "almuerzo")
        coEvery { store.save("owner", drafts, false, MovementSource.TEXT) } returns ids
        coEvery { store.undo("owner", ids, "QA") } returns Unit
        viewModel.save()
        runCurrent()
        val notice = requireNotNull(viewModel.undo.value)
        viewModel.undoSave(notice, "QA")
        viewModel.undoSave(notice, "QA")
        runCurrent()
        coVerify(exactly = 1) { store.undo("owner", ids, "QA") }
        assertNull(viewModel.undo.value)
    }

    @Test
    fun undoExpiresAfterSixSeconds() = runTest {
        interpret("Taxi 12 con efectivo")
        runCurrent()
        coEvery { store.save("owner", any(), false, MovementSource.TEXT) } returns listOf("id")
        viewModel.save()
        runCurrent()
        advanceTimeBy(5999)
        runCurrent()
        assertNotNull(viewModel.undo.value)
        advanceTimeBy(1)
        runCurrent()
        assertNull(viewModel.undo.value)
        viewModel.undoSave(TextMovementUndo("owner", listOf("id")), "QA")
        coVerify(exactly = 0) { store.undo(any(), any(), any()) }
    }

    @Test
    fun voiceUsesTheSameDraftAndStoresItsOriginAfterConfirmation() = runTest {
        viewModel.interpretVoice("Taxi 12 con efectivo")
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertEquals(1200L, draft.amountMinor)
        assertEquals(MovementSource.VOICE, viewModel.state.value.captureSource)
        assertTrue(viewModel.correct(0, "fueron 45"))
        val corrected = viewModel.state.value.drafts
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }

        coEvery { store.save("owner", corrected, false, MovementSource.VOICE) } returns listOf("voice")
        viewModel.save()
        runCurrent()
        assertEquals(MovementSource.VOICE, viewModel.undo.value?.captureSource)
    }

    private fun interpret(text: String) {
        viewModel.changePhrase(text)
        viewModel.interpret()
    }
}

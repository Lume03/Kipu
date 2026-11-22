package com.kipu.app.feature.movements.presentation

import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechToText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeSpeechToText : SpeechToText {
    var available = true
    var starts = 0
    var systemStarts = 0
    var stops = 0
    var active = false
    // Keep the callback so cancellation can be tested against delayed platform events.
    private var callback: ((SpeechEvent) -> Unit)? = null

    override fun isAvailable() = available

    override fun start(onEvent: (SpeechEvent) -> Unit) {
        starts++
        active = true
        callback = onEvent
        onEvent(SpeechEvent.Ready)
    }

    override fun startSystem(onEvent: (SpeechEvent) -> Unit) {
        systemStarts++
        start(onEvent)
    }

    override fun stop() { stops++ }
    override fun cancel() { active = false }

    fun emit(event: SpeechEvent) = requireNotNull(callback)(event)
}

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceMovementViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val speech = FakeSpeechToText()
    private val viewModel = VoiceMovementViewModel(speech)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun finalTextAfterDoneIsDeliveredExactlyOnce() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        viewModel.finish()
        assertEquals(1, speech.stops)
        assertEquals(VoiceStage.PROCESSING, viewModel.state.value.stage)
        speech.emit(SpeechEvent.Final(" taxi 20 con efectivo "))
        speech.emit(SpeechEvent.Error)
        assertEquals(VoiceState(VoiceStage.COMPLETE, "taxi 20 con efectivo"), viewModel.state.value)
        assertFalse(speech.active)
    }

    @Test fun partialTextUpdatesWhileListeningWithoutCompleting() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Partial("taxi"))
        speech.emit(SpeechEvent.Partial("taxi 20"))
        assertEquals(VoiceState(VoiceStage.LISTENING, "taxi 20"), viewModel.state.value)
        speech.emit(SpeechEvent.EndOfSpeech)
        assertEquals(VoiceState(VoiceStage.PROCESSING, "taxi 20"), viewModel.state.value)
    }

    @Test fun silenceAndBlankFinalAllowRetry() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.NoMatch)
        assertEquals(VoiceState(VoiceStage.NO_SPEECH), viewModel.state.value)
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Final("  "))
        assertEquals(VoiceState(VoiceStage.NO_SPEECH), viewModel.state.value)
        assertEquals(2, speech.starts)
    }

    @Test fun errorAfterPartialKeepsWhatWasHeardAndReleasesTheMicrophone() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Partial("taxi 12"))
        speech.emit(SpeechEvent.Error)
        assertEquals(VoiceState(VoiceStage.COMPLETE, transcript = "taxi 12"), viewModel.state.value)
        assertFalse(speech.active)
    }

    @Test fun emptyFinalOrNoMatchAfterPartialKeepsWhatWasHeard() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Partial("gasté 35 en almuerzo"))
        speech.emit(SpeechEvent.Final(""))
        assertEquals(VoiceState(VoiceStage.COMPLETE, transcript = "gasté 35 en almuerzo"), viewModel.state.value)

        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Partial("50 en Tambo"))
        speech.emit(SpeechEvent.NoMatch)
        assertEquals(VoiceState(VoiceStage.COMPLETE, transcript = "50 en Tambo"), viewModel.state.value)
    }

    @Test fun errorWithoutAnyPartialStillReportsNoSpeech() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Error)
        assertEquals(VoiceState(VoiceStage.NO_SPEECH), viewModel.state.value)
        assertFalse(speech.active)
    }

    @Test fun explanationDenialPermanentDenialAndRestorationGateCapture() = runTest {
        viewModel.open(VoicePermission.FIRST_REQUEST)
        assertEquals(VoiceStage.EXPLAIN_PERMISSION, viewModel.state.value.stage)
        viewModel.permissionResult(VoicePermission.DENIED)
        assertEquals(VoiceState(VoiceStage.DENIED, canRequestPermission = true), viewModel.state.value)
        viewModel.permissionResult(VoicePermission.SETTINGS_REQUIRED)
        assertEquals(VoiceState(VoiceStage.DENIED), viewModel.state.value)
        assertEquals(0, speech.starts)
        viewModel.permissionResult(VoicePermission.GRANTED)
        assertEquals(VoiceStage.LISTENING, viewModel.state.value.stage)
        assertTrue(speech.active)
    }

    @Test fun cancellationIgnoresLateCallbacks() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.Partial("taxi"))
        viewModel.cancel()
        speech.emit(SpeechEvent.Final("taxi 20"))
        assertEquals(VoiceState(), viewModel.state.value)
        assertFalse(speech.active)
    }

    @Test fun unavailableOfflineServiceDoesNotStart() = runTest {
        speech.available = false
        viewModel.open(VoicePermission.GRANTED)
        assertEquals(VoiceStage.UNAVAILABLE, viewModel.state.value.stage)
        assertEquals(0, speech.starts)
    }

    @Test fun systemProviderWaitsForConfirmationAndIdentifiesTheActiveService() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        speech.emit(SpeechEvent.SystemProviderRequired)
        assertEquals(VoiceStage.SYSTEM_CONFIRMATION, viewModel.state.value.stage)
        assertEquals(0, speech.systemStarts)
        assertFalse(speech.active)

        viewModel.confirmSystemProvider()
        assertEquals(1, speech.systemStarts)
        assertEquals(VoiceState(VoiceStage.LISTENING, usesSystemProvider = true), viewModel.state.value)
        speech.emit(SpeechEvent.EndOfSpeech)
        assertTrue(viewModel.state.value.usesSystemProvider)
    }

    @Test fun stalledFinalAndBackgroundBothReleaseTheMicrophone() = runTest {
        viewModel.open(VoicePermission.GRANTED)
        viewModel.finish()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(VoiceStage.NO_SPEECH, viewModel.state.value.stage)
        viewModel.open(VoicePermission.GRANTED)
        viewModel.interrupt()
        assertEquals(VoiceStage.NO_SPEECH, viewModel.state.value.stage)
        assertFalse(speech.active)
    }
}

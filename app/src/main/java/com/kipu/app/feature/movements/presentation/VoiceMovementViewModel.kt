package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import com.kipu.app.feature.movements.domain.SpeechToText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VoicePermission { GRANTED, FIRST_REQUEST, DENIED, SETTINGS_REQUIRED }
enum class VoiceStage { IDLE, EXPLAIN_PERMISSION, DENIED, SYSTEM_CONFIRMATION, PREPARING, LISTENING, PROCESSING, NO_SPEECH, UNAVAILABLE, COMPLETE }

data class VoiceState(
    val stage: VoiceStage = VoiceStage.IDLE,
    val transcript: String = "",
    val canRequestPermission: Boolean = false,
    val usesSystemProvider: Boolean = false,
    val alternatives: List<SpeechHypothesis> = emptyList(),
)

@HiltViewModel
class VoiceMovementViewModel @Inject constructor(private val speech: SpeechToText) : ViewModel() {
    private val _state = MutableStateFlow(VoiceState())
    val state = _state.asStateFlow()
    private var generation = 0L
    private var timeout: Job? = null

    fun open(permission: VoicePermission) {
        release()
        _state.value = when {
            !speech.isAvailable() -> VoiceState(VoiceStage.UNAVAILABLE)
            permission == VoicePermission.GRANTED -> VoiceState(VoiceStage.PREPARING)
            permission == VoicePermission.FIRST_REQUEST -> VoiceState(VoiceStage.EXPLAIN_PERMISSION)
            else -> VoiceState(VoiceStage.DENIED, canRequestPermission = permission == VoicePermission.DENIED)
        }
        if (state.value.stage == VoiceStage.PREPARING) startListening()
    }

    fun confirmSystemProvider() {
        if (state.value.stage == VoiceStage.SYSTEM_CONFIRMATION) startListening(usesSystemProvider = true)
    }

    private fun startListening(usesSystemProvider: Boolean = false) {
        _state.value = VoiceState(VoiceStage.PREPARING, usesSystemProvider = usesSystemProvider)
        val session = generation
        setTimeout(20_000)
        val onEvent: (SpeechEvent) -> Unit = { event -> if (generation == session) accept(event) }
        if (usesSystemProvider) speech.startSystem(onEvent) else speech.start(onEvent)
    }

    fun permissionResult(permission: VoicePermission) {
        if (state.value.stage in setOf(VoiceStage.EXPLAIN_PERMISSION, VoiceStage.DENIED)) open(permission)
    }

    fun finish() {
        if (state.value.stage != VoiceStage.LISTENING) return
        processing()
        speech.stop()
    }

    fun cancel() {
        release()
        _state.value = VoiceState()
    }

    fun interrupt() {
        if (state.value.stage in setOf(VoiceStage.PREPARING, VoiceStage.LISTENING, VoiceStage.PROCESSING)) {
            settle(VoiceStage.NO_SPEECH)
        }
    }

    private fun accept(event: SpeechEvent) {
        when (event) {
            SpeechEvent.Preparing -> _state.update { it.copy(stage = VoiceStage.PREPARING, transcript = "") }
            SpeechEvent.Ready -> ready()
            is SpeechEvent.Partial -> if (event.text.isNotBlank()) {
                ready()
                _state.update { it.copy(transcript = event.text) }
            }
            is SpeechEvent.Final -> {
                val text = event.text.trim().ifBlank { heard() }
                if (text.isBlank()) settle(VoiceStage.NO_SPEECH)
                else settle(VoiceStage.COMPLETE, text, event.alternatives)
            }
            SpeechEvent.EndOfSpeech -> processing()
            // On-device recognizers often close with an empty final or NO_MATCH after streaming partials;
            // what was already shown on screen is what the person said, so keep it instead of discarding it.
            SpeechEvent.NoMatch, SpeechEvent.Error -> settleWithHeard()
            SpeechEvent.PermissionDenied -> settle(VoiceStage.DENIED)
            SpeechEvent.SystemProviderRequired -> settle(VoiceStage.SYSTEM_CONFIRMATION)
            SpeechEvent.Unavailable -> settle(VoiceStage.UNAVAILABLE)
        }
    }

    private fun ready() {
        if (state.value.stage == VoiceStage.PREPARING) {
            _state.update { it.copy(stage = VoiceStage.LISTENING) }
            setTimeout(20_000)
        }
    }

    private fun processing() {
        if (state.value.stage != VoiceStage.LISTENING) return
        _state.update { it.copy(stage = VoiceStage.PROCESSING) }
        setTimeout(5_000)
    }

    private fun setTimeout(millis: Long) {
        timeout?.cancel()
        timeout = viewModelScope.launch {
            delay(millis)
            settleWithHeard()
        }
    }

    private fun heard(): String = state.value.transcript.trim()

    private fun settleWithHeard() {
        val text = heard()
        if (text.isBlank()) settle(VoiceStage.NO_SPEECH) else settle(VoiceStage.COMPLETE, text)
    }

    private fun settle(stage: VoiceStage, text: String = "", alternatives: List<SpeechHypothesis> = emptyList()) {
        release()
        _state.value = VoiceState(stage, transcript = text, alternatives = alternatives)
    }

    private fun release() {
        generation++
        timeout?.cancel()
        timeout = null
        speech.cancel()
    }

    override fun onCleared() = release()
}

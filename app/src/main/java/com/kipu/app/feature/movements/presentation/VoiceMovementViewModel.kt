package com.kipu.app.feature.movements.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.feature.movements.domain.SpeechEvent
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
enum class VoiceStage { IDLE, EXPLAIN_PERMISSION, DENIED, LISTENING, PROCESSING, NO_SPEECH, UNAVAILABLE, COMPLETE }

data class VoiceState(
    val stage: VoiceStage = VoiceStage.IDLE,
    val transcript: String = "",
    val canRequestPermission: Boolean = false,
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
            permission == VoicePermission.GRANTED -> VoiceState(VoiceStage.LISTENING)
            permission == VoicePermission.FIRST_REQUEST -> VoiceState(VoiceStage.EXPLAIN_PERMISSION)
            else -> VoiceState(VoiceStage.DENIED, canRequestPermission = permission == VoicePermission.DENIED)
        }
        if (state.value.stage != VoiceStage.LISTENING) return
        val session = generation
        setTimeout(20_000)
        speech.start { event -> if (generation == session) accept(event) }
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
        if (state.value.stage == VoiceStage.LISTENING || state.value.stage == VoiceStage.PROCESSING) {
            settle(VoiceStage.NO_SPEECH)
        }
    }

    private fun accept(event: SpeechEvent) {
        when (event) {
            is SpeechEvent.Partial -> if (event.text.isNotBlank()) _state.update { it.copy(transcript = event.text) }
            is SpeechEvent.Final -> {
                val text = event.text.trim()
                if (text.isBlank()) settle(VoiceStage.NO_SPEECH) else settle(VoiceStage.COMPLETE, text)
            }
            SpeechEvent.EndOfSpeech -> processing()
            SpeechEvent.NoMatch, SpeechEvent.Error -> settle(VoiceStage.NO_SPEECH)
            SpeechEvent.PermissionDenied -> settle(VoiceStage.DENIED)
            SpeechEvent.Unavailable -> settle(VoiceStage.UNAVAILABLE)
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
            settle(VoiceStage.NO_SPEECH)
        }
    }

    private fun settle(stage: VoiceStage, text: String = "") {
        release()
        _state.value = VoiceState(stage, transcript = text)
    }

    private fun release() {
        generation++
        timeout?.cancel()
        timeout = null
        speech.cancel()
    }

    override fun onCleared() = release()
}

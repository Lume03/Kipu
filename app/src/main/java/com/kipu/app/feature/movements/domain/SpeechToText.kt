package com.kipu.app.feature.movements.domain

/** A session exposes text only. Commands and callbacks belong to the main thread. */
interface SpeechToText {
    fun isAvailable(): Boolean
    fun start(onEvent: (SpeechEvent) -> Unit)
    fun startSystem(onEvent: (SpeechEvent) -> Unit)
    fun stop()
    fun cancel()
}

sealed interface SpeechEvent {
    object Preparing : SpeechEvent
    object Ready : SpeechEvent
    data class Partial(val text: String) : SpeechEvent
    data class Final(
        val text: String,
        val alternatives: List<SpeechHypothesis> = emptyList(),
        val confidence: Float? = null,
    ) : SpeechEvent
    data object EndOfSpeech : SpeechEvent
    data object NoMatch : SpeechEvent
    data object Error : SpeechEvent
    data object PermissionDenied : SpeechEvent
    data object SystemProviderRequired : SpeechEvent
    data object Unavailable : SpeechEvent
}

data class SpeechHypothesis(val text: String, val confidence: Float? = null)

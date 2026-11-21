package com.kipu.app.feature.movements.data

import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechToText
import java.util.Locale

internal enum class SpeechProvider { ON_DEVICE, SYSTEM }

internal interface SpeechRecognitionEngine {
    fun isAvailable(provider: SpeechProvider): Boolean
    fun installedLocalLanguages(onResult: (List<String>) -> Unit)
    fun start(provider: SpeechProvider, language: String, onEvent: (SpeechEvent) -> Unit)
    fun stop()
    fun cancel()
}

internal class FallbackSpeechToText(private val engine: SpeechRecognitionEngine) : SpeechToText {
    private var generation = 0L

    override fun isAvailable(): Boolean =
        engine.isAvailable(SpeechProvider.ON_DEVICE) || engine.isAvailable(SpeechProvider.SYSTEM)

    override fun start(onEvent: (SpeechEvent) -> Unit) {
        cancel()
        val session = generation
        fun offerSystem() {
            onEvent(if (engine.isAvailable(SpeechProvider.SYSTEM)) SpeechEvent.SystemProviderRequired else SpeechEvent.Unavailable)
        }
        fun tryLocal(language: String, unavailable: () -> Unit) {
            onEvent(SpeechEvent.Preparing)
            engine.start(SpeechProvider.ON_DEVICE, language) attempt@{ event ->
                if (session != generation) return@attempt
                if (event == SpeechEvent.Unavailable) {
                    engine.cancel()
                    unavailable()
                } else {
                    onEvent(event)
                }
            }
        }
        fun tryAlternatives(languages: Iterator<String>) {
            if (languages.hasNext()) tryLocal(languages.next()) { tryAlternatives(languages) }
            else offerSystem()
        }
        if (engine.isAvailable(SpeechProvider.ON_DEVICE)) {
            tryLocal(PRIMARY_LANGUAGE) {
                onEvent(SpeechEvent.Preparing)
                engine.installedLocalLanguages { installed ->
                    if (session == generation) tryAlternatives(localAlternatives(installed).iterator())
                }
            }
        } else {
            offerSystem()
        }
    }

    override fun startSystem(onEvent: (SpeechEvent) -> Unit) {
        cancel()
        val session = generation
        if (!engine.isAvailable(SpeechProvider.SYSTEM)) {
            onEvent(SpeechEvent.Unavailable)
            return
        }
        engine.start(SpeechProvider.SYSTEM, PRIMARY_LANGUAGE) { event ->
            if (session == generation) onEvent(event)
        }
    }

    override fun stop() = engine.stop()

    override fun cancel() {
        generation++
        engine.cancel()
    }

    private fun localAlternatives(installed: List<String>): List<String> {
        val spanish = installed.map { Locale.forLanguageTag(it.replace('_', '-')) }
            .filter { it.language == "es" }.map(Locale::toLanguageTag).distinct() - PRIMARY_LANGUAGE
        return if (spanish.isEmpty()) ALTERNATIVES else (ALTERNATIVES.filter { it in spanish } + spanish).distinct()
    }

    private companion object {
        const val PRIMARY_LANGUAGE = "es-PE"
        val ALTERNATIVES = listOf("es-419", "es-US", "es-ES")
    }
}

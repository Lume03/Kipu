package com.kipu.app.feature.movements.data

import com.kipu.app.feature.movements.domain.SpeechEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FallbackSpeechToTextTest {
    private val engine = FakeEngine()
    private val speech = FallbackSpeechToText(engine)
    private val events = mutableListOf<SpeechEvent>()

    @Test fun peruvianModelTakesPriorityOverOtherInstalledModels() {
        engine.languages = listOf("es-ES", "es-US")
        speech.start(events::add)
        engine.emit(SpeechEvent.Ready)
        engine.emit(SpeechEvent.Final("taxi 20 con efectivo"))

        assertEquals(listOf(SpeechProvider.ON_DEVICE to "es-PE"), engine.attempts)
        assertEquals(0, engine.queries)
        assertEquals(SpeechEvent.Final("taxi 20 con efectivo"), events.last())
    }

    @Test fun queriesInstalledSpanishAndPrefersLatinAmericanVariants() {
        engine.languages = listOf("en-US", "es-ES", "es_us", "es-PE", "es-419")
        speech.start(events::add)
        engine.emit(SpeechEvent.Unavailable)
        engine.emit(SpeechEvent.Unavailable)
        engine.emit(SpeechEvent.Ready)

        assertEquals(listOf("es-PE", "es-419", "es-US"), engine.attempts.map { it.second })
        assertEquals(1, engine.queries)
        assertEquals(1, engine.cancellations)
        assertEquals(SpeechEvent.Ready, events.last())
    }

    @Test fun supportsAdditionalInstalledSpanishVariants() {
        engine.languages = listOf("en-US", "es-AR")
        speech.start(events::add)
        engine.emit(SpeechEvent.Unavailable)

        assertEquals(listOf("es-PE", "es-AR"), engine.attempts.map { it.second })
    }

    @Test fun triesKnownVariantsIfTheEngineCannotReportInstalledLanguages() {
        speech.start(events::add)
        repeat(4) { engine.emit(SpeechEvent.Unavailable) }

        assertEquals(listOf("es-PE", "es-419", "es-US", "es-ES"), engine.attempts.map { it.second })
        assertEquals(SpeechEvent.SystemProviderRequired, events.last())
        assertFalse(engine.attempts.any { it.first == SpeechProvider.SYSTEM })
        speech.startSystem(events::add)
        assertEquals(SpeechProvider.SYSTEM to "es-PE", engine.attempts.last())
    }

    @Test fun aPlatformWithOnlySystemRecognitionStartsAfterConfirmation() {
        engine.local = false
        speech.start(events::add)
        assertEquals(listOf(SpeechEvent.SystemProviderRequired), events)
        assertEquals(emptyList<Pair<SpeechProvider, String>>(), engine.attempts)
        speech.startSystem(events::add)
        engine.emit(SpeechEvent.Unavailable)

        assertEquals(listOf(SpeechProvider.SYSTEM to "es-PE"), engine.attempts)
        assertEquals(SpeechEvent.Unavailable, events.last())
    }

    @Test fun missingSystemProviderEndsAfterLocalOptionsAreExhausted() {
        engine.system = false
        engine.languages = listOf("es-ES")
        speech.start(events::add)
        engine.emit(SpeechEvent.Unavailable)
        engine.emit(SpeechEvent.Unavailable)

        assertEquals(listOf("es-PE", "es-ES"), engine.attempts.map { it.second })
        assertEquals(SpeechEvent.Unavailable, events.last())
    }

    @Test fun silenceDoesNotSwitchEngines() {
        speech.start(events::add)
        engine.emit(SpeechEvent.NoMatch)

        assertEquals(1, engine.attempts.size)
        assertEquals(SpeechEvent.NoMatch, events.last())
    }

    @Test fun lateLanguageDiscoveryAfterCancellationCannotStartAnEngine() {
        engine.deferDiscovery = true
        speech.start(events::add)
        engine.emit(SpeechEvent.Unavailable)
        speech.cancel()
        engine.completeDiscovery()

        assertEquals(1, engine.attempts.size)
    }

    private class FakeEngine : SpeechRecognitionEngine {
        val attempts = mutableListOf<Pair<SpeechProvider, String>>()
        var local = true
        var system = true
        var languages = emptyList<String>()
        var queries = 0
        var cancellations = 0
        var deferDiscovery = false
        private lateinit var callback: (SpeechEvent) -> Unit
        private lateinit var discover: (List<String>) -> Unit

        override fun isAvailable(provider: SpeechProvider) =
            if (provider == SpeechProvider.ON_DEVICE) local else system

        override fun installedLocalLanguages(onResult: (List<String>) -> Unit) {
            queries++
            if (deferDiscovery) discover = onResult else onResult(languages)
        }

        override fun start(provider: SpeechProvider, language: String, onEvent: (SpeechEvent) -> Unit) {
            attempts += provider to language
            callback = onEvent
        }

        fun emit(event: SpeechEvent) = callback(event)
        fun completeDiscovery() = discover(languages)
        override fun stop() = Unit
        override fun cancel() { cancellations++ }
    }
}

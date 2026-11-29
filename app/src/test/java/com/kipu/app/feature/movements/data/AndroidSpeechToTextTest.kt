package com.kipu.app.feature.movements.data

import android.app.Application
import android.os.Bundle
import android.speech.SpeechRecognizer
import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AndroidSpeechToTextTest {
    @Test
    fun mapsAlternativesAndConfidenceByRecognizerIndex() {
        val result = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                arrayListOf("gasté 3590", "  ", "gasté 35.90", "gasté 35 con 90", "gasté 3590"))
            putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(.9f, .8f, .7f, -1f))
        }

        assertEquals(
            SpeechEvent.Final("gasté 3590", listOf(SpeechHypothesis("gasté 35.90", .7f),
                SpeechHypothesis("gasté 35 con 90")), .9f),
            result.toFinalSpeechEvent(),
        )
    }

    @Test
    fun recognizerCanOmitConfidenceAndResults() {
        val result = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("3590", "35.90"))
        }
        assertEquals(SpeechEvent.Final("3590", listOf(SpeechHypothesis("35.90"))), result.toFinalSpeechEvent())
        assertEquals(SpeechEvent.Final(""), (null as Bundle?).toFinalSpeechEvent())
    }
}

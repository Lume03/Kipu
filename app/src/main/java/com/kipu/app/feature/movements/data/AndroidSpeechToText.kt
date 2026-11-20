package com.kipu.app.feature.movements.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechToText
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidSpeechToText @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechToText {
    private var recognizer: SpeechRecognizer? = null

    override fun isAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override fun start(onEvent: (SpeechEvent) -> Unit) {
        cancel()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !isAvailable()) {
            onEvent(SpeechEvent.Unavailable)
            return
        }

        try {
            // EXTRA_PREFER_OFFLINE alone is advisory. Only bind the on-device service.
            val active = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = active
            fun emit(event: SpeechEvent) {
                if (recognizer === active) onEvent(event)
            }
            active.setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(results: Bundle?) {
                    emit(SpeechEvent.Partial(results.bestText()))
                }

                override fun onResults(results: Bundle?) {
                    emit(SpeechEvent.Final(results.bestText()))
                }

                override fun onEndOfSpeech() = emit(SpeechEvent.EndOfSpeech)

                override fun onError(error: Int) = emit(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechEvent.NoMatch
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechEvent.PermissionDenied
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechEvent.Unavailable
                    else -> SpeechEvent.Error
                })

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            active.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PE")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            })
        } catch (_: SecurityException) {
            cancel()
            onEvent(SpeechEvent.PermissionDenied)
        } catch (_: UnsupportedOperationException) {
            cancel()
            onEvent(SpeechEvent.Unavailable)
        } catch (_: IllegalStateException) {
            cancel()
            onEvent(SpeechEvent.Unavailable)
        }
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        val active = recognizer
        recognizer = null
        if (active != null) {
            active.cancel()
            active.destroy()
        }
    }

    private fun Bundle?.bestText(): String =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

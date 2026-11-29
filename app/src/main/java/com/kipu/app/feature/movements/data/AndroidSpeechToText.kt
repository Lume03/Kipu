package com.kipu.app.feature.movements.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.kipu.app.feature.movements.domain.SpeechEvent
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import com.kipu.app.feature.movements.domain.SpeechToText
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidSpeechToText @Inject constructor(
    @ApplicationContext context: Context,
) : SpeechToText by FallbackSpeechToText(AndroidSpeechRecognitionEngine(context))

private class AndroidSpeechRecognitionEngine(private val context: Context) : SpeechRecognitionEngine {
    private var recognizer: SpeechRecognizer? = null
    private var activeProvider: SpeechProvider? = null
    private val main = Handler(Looper.getMainLooper())
    private var supportTimeout: Runnable? = null

    override fun isAvailable(provider: SpeechProvider): Boolean = when (provider) {
        SpeechProvider.ON_DEVICE -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        SpeechProvider.SYSTEM -> SpeechRecognizer.isRecognitionAvailable(context)
    }

    override fun installedLocalLanguages(onResult: (List<String>) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isAvailable(SpeechProvider.ON_DEVICE)) {
            onResult(emptyList())
            return
        }
        val active = forProvider(SpeechProvider.ON_DEVICE)
        if (active == null) {
            onResult(emptyList())
            return
        }
        fun finish(languages: List<String>) {
            if (recognizer !== active || supportTimeout == null) return
            supportTimeout?.let(main::removeCallbacks)
            supportTimeout = null
            onResult(languages)
        }
        val timeout = Runnable { finish(emptyList()) }
        supportTimeout = timeout
        main.postDelayed(timeout, 1_500)
        active.checkRecognitionSupport(request(), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                finish(recognitionSupport.installedOnDeviceLanguages)
            }

            override fun onError(error: Int) = finish(emptyList())
        })
    }

    override fun start(provider: SpeechProvider, language: String, onEvent: (SpeechEvent) -> Unit) {
        try {
            // Reuse the local service after its terminal error. Unbinding a second recognizer from
            // a support check can otherwise end the newly started microphone session on Android.
            val active = forProvider(provider)
            if (active == null) {
                onEvent(SpeechEvent.Unavailable)
                return
            }
            var speechStarted = false
            fun emit(event: SpeechEvent) {
                if (recognizer === active) onEvent(event)
            }
            active.setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(results: Bundle?) {
                    val text = results.bestText()
                    if (text.isNotBlank()) speechStarted = true
                    emit(SpeechEvent.Partial(text))
                }

                override fun onResults(results: Bundle?) = emit(results.toFinalSpeechEvent())
                override fun onEndOfSpeech() = emit(SpeechEvent.EndOfSpeech)

                override fun onError(error: Int) = emit(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechEvent.NoMatch
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechEvent.PermissionDenied
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechEvent.Unavailable
                    else -> if (speechStarted) SpeechEvent.Error else SpeechEvent.Unavailable
                })

                override fun onReadyForSpeech(params: Bundle?) = emit(SpeechEvent.Ready)
                override fun onBeginningOfSpeech() {
                    if (recognizer === active) speechStarted = true
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            active.startListening(request(language))
        } catch (_: SecurityException) {
            cancel()
            onEvent(SpeechEvent.PermissionDenied)
        } catch (_: IllegalStateException) {
            cancel()
            onEvent(SpeechEvent.Unavailable)
        }
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        supportTimeout?.let(main::removeCallbacks)
        supportTimeout = null
        val active = recognizer
        recognizer = null
        activeProvider = null
        active?.destroy()
    }

    private fun forProvider(provider: SpeechProvider): SpeechRecognizer? {
        if (activeProvider != provider) cancel()
        return recognizer ?: create(provider)?.also {
            recognizer = it
            activeProvider = provider
        }
    }

    private fun create(provider: SpeechProvider): SpeechRecognizer? = when (provider) {
        SpeechProvider.ON_DEVICE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isAvailable(provider)) {
                try {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                } catch (_: UnsupportedOperationException) {
                    null
                }
            } else null
        }
        SpeechProvider.SYSTEM -> SpeechRecognizer.createSpeechRecognizer(context)
    }

    private fun request(language: String? = null) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        language?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Leave room for a natural pause ("gasté 35… en almuerzo"); recognizers that ignore these keep their defaults.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2_000L)
    }

    private fun Bundle?.bestText(): String =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

internal fun Bundle?.toFinalSpeechEvent(): SpeechEvent.Final {
    val results = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
    val scores = this?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
    fun confidence(index: Int) = scores?.getOrNull(index)?.takeIf { it in 0f..1f }
    val primary = results.firstOrNull().orEmpty()
    val alternatives = results.drop(1).mapIndexedNotNull { index, text ->
        SpeechHypothesis(text.trim(), confidence(index + 1)).takeIf {
            it.text.isNotBlank() && !it.text.equals(primary.trim(), ignoreCase = true)
        }
    }.distinctBy { it.text }
    return SpeechEvent.Final(primary, alternatives, confidence(0))
}

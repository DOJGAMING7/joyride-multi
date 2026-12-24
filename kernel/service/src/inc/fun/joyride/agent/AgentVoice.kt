package inc.`fun`.joyride.agent

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** The phone's own speech services, so voice works with every AI. Main thread only. */
internal class AgentVoice(private val context: Context, private val speak: Boolean) : AutoCloseable {
    class Unavailable(message: String) : Exception(message)

    private var recognizer: SpeechRecognizer? = null
    private var listening: CompletableDeferred<String?>? = null
    private var speech: TextToSpeech? = null
    private val speechReady = CompletableDeferred<Boolean>()
    private var speaking: CompletableDeferred<Unit>? = null
    private var utterance = 0

    init {
        if (speak) speech = TextToSpeech(context) { status -> speechReady.complete(status == TextToSpeech.SUCCESS) }
    }

    private fun recognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        val made = when {
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            else -> throw Unavailable("This phone has no speech recognition. Use “Type a task” instead.")
        }
        recognizer = made
        return made
    }

    /** One spoken sentence, or null after silence or when interrupted. */
    suspend fun listen(): String? {
        val result = CompletableDeferred<String?>()
        listening = result
        val source = recognizer()
        source.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                result.complete(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() })
            }
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        result.completeExceptionally(Unavailable("Allow microphone access for Joyride and for your speech service."))
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                        result.completeExceptionally(Unavailable("Speech recognition couldn't connect. Check your connection."))
                    ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE ->
                        result.completeExceptionally(Unavailable("Download your language in the phone's speech settings."))
                    else -> result.complete(null)
                }
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        source.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
        try {
            // A recognizer that never calls back must not end the conversation.
            val text = withTimeoutOrNull(60_000) { result.await() }
            // Services report "busy" when restarted at once.
            if (text == null) delay(400)
            return text
        } finally {
            if (listening === result) listening = null
            if (!result.isCompleted || result.isCancelled) runCatching { source.cancel() }
        }
    }

    fun stopListening() {
        listening?.complete(null)
        runCatching { recognizer?.cancel() }
    }

    /** Return after the words were spoken, so the microphone never hears them. */
    suspend fun say(text: String) {
        val engine = speech ?: return
        if (withTimeoutOrNull(5_000) { speechReady.await() } != true) return
        val done = CompletableDeferred<Unit>()
        speaking = done
        val id = "joyride-${++utterance}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(Unit) }
            @Deprecated("Required by older releases")
            override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(Unit) }
        })
        val spoken = text.take(TextToSpeech.getMaxSpeechInputLength().coerceAtMost(600))
        if (engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) return
        withTimeoutOrNull(60_000) { done.await() }
    }

    override fun close() {
        listening?.cancel()
        speaking?.cancel()
        runCatching { recognizer?.destroy() }
        recognizer = null
        runCatching { speech?.stop(); speech?.shutdown() }
        speech = null
    }

    private companion object {
        // Named only from Android 12, though older services may already send them.
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}

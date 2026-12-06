package com.kimi.englishlessonapp.tts.android

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.kimi.englishlessonapp.tts.TtsSynthesizer
import com.kimi.englishlessonapp.tts.TtsVoiceInfo
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Framework adapter over `android.speech.tts.TextToSpeech`. All decision logic lives in the pure
 * [com.kimi.englishlessonapp.tts.EnglishVoiceSelector] / [com.kimi.englishlessonapp.tts.TtsController];
 * this class only translates voices, calls and callbacks.
 *
 * Word highlighting is **best-effort only**: `onRangeStart` is forwarded when the engine supports
 * it, and nothing depends on it firing.
 */
class AndroidTtsEngine(private val context: Context) : TtsSynthesizer, TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null

    @Volatile
    private var initialized = false
    private var onInit: ((Boolean) -> Unit)? = null
    private val pendingSynthesis = ConcurrentHashMap<String, (Boolean) -> Unit>()

    /** Best-effort word-range callback; may never fire depending on the engine. */
    var onRange: ((utteranceId: String, start: Int, end: Int) -> Unit)? = null

    fun initialize(onReady: (Boolean) -> Unit) {
        if (tts != null) {
            onReady(initialized)
            return
        }
        onInit = onReady
        tts = TextToSpeech(context.applicationContext, this).apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            setOnUtteranceProgressListener(progressListener)
        }
    }

    override fun onInit(status: Int) {
        initialized = status == TextToSpeech.SUCCESS
        onInit?.invoke(initialized)
    }

    override val isInitialized: Boolean get() = initialized

    override fun voices(): List<TtsVoiceInfo> =
        runCatching { tts?.voices }.getOrNull().orEmpty().map(::toInfo)

    override fun synthesizeToFile(
        text: String,
        voiceName: String,
        rate: Float,
        pitch: Float,
        file: File,
        utteranceId: String,
        onDone: (Boolean) -> Unit,
    ) {
        val engine = tts
        if (engine == null || !initialized || !selectVoice(engine, voiceName)) {
            onDone(false)
            return
        }
        file.parentFile?.mkdirs()
        pendingSynthesis[utteranceId] = onDone
        // Rate/pitch are properties of the engine, not bundle keys (there is no public
        // KEY_PARAM_RATE/KEY_PARAM_PITCH constant); set them for the next utterance.
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        val result = engine.synthesizeToFile(text, Bundle(), file, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            pendingSynthesis.remove(utteranceId)?.invoke(false)
        }
    }

    override fun speak(text: String, voiceName: String, rate: Float, pitch: Float, utteranceId: String) {
        val engine = tts ?: return
        if (!initialized || !selectVoice(engine, voiceName)) return
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    override fun addSpeech(text: String, voiceName: String, file: File) {
        val engine = tts ?: return
        if (!initialized || !selectVoice(engine, voiceName)) return
        engine.addSpeech(text, file.absolutePath)
    }

    override fun stop() {
        tts?.stop()
    }

    override fun shutdown() {
        tts?.shutdown()
        tts = null
        initialized = false
        pendingSynthesis.clear()
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            if (utteranceId != null) pendingSynthesis.remove(utteranceId)?.invoke(true)
        }

        @Deprecated("Required by the API; the errorCode overload is also handled.")
        override fun onError(utteranceId: String?) {
            if (utteranceId != null) pendingSynthesis.remove(utteranceId)?.invoke(false)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            if (utteranceId != null) pendingSynthesis.remove(utteranceId)?.invoke(false)
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            if (utteranceId != null) onRange?.invoke(utteranceId, start, end)
        }
    }

    private fun selectVoice(engine: TextToSpeech, name: String): Boolean {
        val voice: Voice = runCatching { engine.voices }.getOrNull()
            ?.firstOrNull { it.name == name }
            ?: return false
        return runCatching { engine.voice = voice }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.ERROR
    }

    private fun toInfo(voice: Voice): TtsVoiceInfo = TtsVoiceInfo(
        name = voice.name,
        language = voice.locale.language,
        isNetworkConnectionRequired = voice.isNetworkConnectionRequired,
        quality = voice.quality,
        features = voice.features.orEmpty(),
    )
}

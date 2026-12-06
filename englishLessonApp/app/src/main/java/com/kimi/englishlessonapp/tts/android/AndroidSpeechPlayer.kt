package com.kimi.englishlessonapp.tts.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import com.kimi.englishlessonapp.tts.SpeechPlayer
import java.io.File

/**
 * Framework adapter over `android.media.MediaPlayer`, with audio focus held
 * (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`) and speech `AudioAttributes`
 * (`USAGE_MEDIA` + `CONTENT_TYPE_SPEECH`) for the whole playback.
 */
class AndroidSpeechPlayer(context: Context) : SpeechPlayer {

    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var mediaPlayer: MediaPlayer? = null

    private val focusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes())
            .setOnAudioFocusChangeListener { }
            .build()

    override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) {
        stop()
        val focus = audioManager.requestAudioFocus(focusRequest)
        if (focus != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            onError()
            return
        }
        val player = MediaPlayer()
        mediaPlayer = player
        try {
            player.setAudioAttributes(attributes())
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener {
                releasePlayer()
                onComplete()
            }
            player.setOnErrorListener { _, _, _ ->
                releasePlayer()
                onError()
                true
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            releasePlayer()
            onError()
        }
    }

    override fun stop() {
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
            }
            player.release()
        }
        mediaPlayer = null
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    override fun release() {
        stop()
    }

    private fun releasePlayer() {
        mediaPlayer?.release()
        mediaPlayer = null
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun attributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
}

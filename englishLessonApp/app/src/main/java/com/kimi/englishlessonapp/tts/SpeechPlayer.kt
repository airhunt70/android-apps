package com.kimi.englishlessonapp.tts

import java.io.File

/**
 * Thin seam over `android.media.MediaPlayer` playback. The adapter owns audio focus
 * ([android.media.AudioFocusRequest]) and the speech [android.media.AudioAttributes]; the
 * controller only asks for a file to be played.
 */
interface SpeechPlayer {
    fun play(file: File, onComplete: () -> Unit, onError: () -> Unit)

    fun stop()

    fun release()
}

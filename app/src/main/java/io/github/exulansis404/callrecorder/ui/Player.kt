package io.github.exulansis404.callrecorder.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import java.io.File
import java.io.IOException

/** Plays one recording, optionally louder or faster than it was recorded. */
class Player(context: Context, private val onChanged: () -> Unit) {
    private val media = MediaPlayer()
    private var enhancer: LoudnessEnhancer? = null
    private var ready = false

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) pause() }
        .build()

    val isPlaying: Boolean
        get() = ready && media.isPlaying

    val duration: Int
        get() = if (ready) media.duration else 0

    val position: Int
        get() = if (ready) media.currentPosition else 0

    var speed = 1f
        set(value) {
            field = value
            if (isPlaying) applySpeed()
        }

    /** Returns false when the file is missing or damaged. */
    fun open(file: File): Boolean {
        try {
            media.setAudioAttributes(attributes)
            media.setDataSource(file.path)
            media.prepare()
            ready = true
            media.setOnCompletionListener { onChanged() }
        } catch (_: IOException) {
            return false
        }
        return true
    }

    /** Some phones have no loudness effect. They play at normal volume. */
    fun setBoost(millibels: Int) {
        runCatching {
            val effect = enhancer ?: LoudnessEnhancer(media.audioSessionId).also { enhancer = it }
            effect.setTargetGain(millibels)
            effect.enabled = millibels > 0
        }
    }

    fun toggle() = if (isPlaying) pause() else play()

    fun play() {
        if (!ready) return
        audio.requestAudioFocus(focus)
        media.start()
        applySpeed()
        onChanged()
    }

    fun pause() {
        if (isPlaying) media.pause()
        audio.abandonAudioFocusRequest(focus)
        onChanged()
    }

    fun seekTo(position: Int) {
        if (ready) media.seekTo(position.coerceIn(0, duration).toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun release() {
        ready = false
        audio.abandonAudioFocusRequest(focus)
        enhancer?.release()
        media.release()
    }

    private fun applySpeed() {
        runCatching { media.playbackParams = media.playbackParams.setSpeed(speed) }
    }
}

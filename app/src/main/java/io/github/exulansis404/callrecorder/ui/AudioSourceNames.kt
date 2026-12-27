package io.github.exulansis404.callrecorder.ui

import android.media.MediaRecorder.AudioSource
import io.github.exulansis404.callrecorder.R

fun audioSourceName(source: Int): Int = when (source) {
    AudioSource.VOICE_RECOGNITION -> R.string.audio_source_recognition
    AudioSource.VOICE_CALL -> R.string.audio_source_call
    AudioSource.VOICE_COMMUNICATION -> R.string.audio_source_communication
    AudioSource.MIC -> R.string.audio_source_microphone
    AudioSource.UNPROCESSED -> R.string.audio_source_unprocessed
    else -> R.string.audio_source_automatic
}

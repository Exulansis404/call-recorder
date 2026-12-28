package io.github.exulansis404.callrecorder.notice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Turns the notice into sound with the phone's own text-to-speech voice. This takes a while, so it
 * is done before it is needed and kept in files, one for each language.
 */
class NoticeVoice(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null

    /** The sound of the notice, or null when the phone could not speak it. */
    fun sound(): ShortArray? {
        val parts = NoticeText.languages(context).map { read(file(it)) }
        val english = parts.first() ?: return null
        return parts.drop(1).filterNotNull().fold(english) { all, next -> all + ShortArray(PAUSE) + next }
    }

    /** Makes the files that are missing. Main thread only. */
    fun prepare() {
        val missing = NoticeText.languages(context).filterNot { file(it).exists() }
        if (missing.isEmpty() || engine != null) return
        engine = TextToSpeech(context) { status ->
            // The engine can answer before its constructor has returned.
            main.post { if (status == TextToSpeech.SUCCESS) speakNext(missing) else finish() }
        }
    }

    private fun speakNext(languages: List<Locale>) {
        val voice = engine ?: return
        val language = languages.firstOrNull() ?: return finish()
        val rest = languages.drop(1)
        if (voice.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) {
            Log.i(TAG, "This phone has no voice for ${language.language}")
            return speakNext(rest)
        }
        val unfinished = File(context.filesDir, "notice.tmp")
        voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit

            override fun onDone(id: String) {
                if (read(unfinished) != null) unfinished.renameTo(file(language))
                main.post { speakNext(rest) }
            }

            @Deprecated("Android still calls it.")
            override fun onError(id: String) {
                main.post { speakNext(rest) }
            }
        })
        val status = voice.synthesizeToFile(NoticeText.of(language), null, unfinished, language.language)
        if (status != TextToSpeech.SUCCESS) speakNext(rest)
    }

    private fun finish() {
        engine?.shutdown()
        engine = null
    }

    private fun file(language: Locale) = File(context.filesDir, "notice_${language.language}.wav")

    /** Reads a WAV file and converts it to the sample rate of the recordings. */
    private fun read(file: File): ShortArray? {
        if (!file.exists()) return null
        val wav = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var rate = 0
        var channels = 1
        var position = RIFF_HEADER
        while (position + CHUNK_HEADER <= wav.capacity()) {
            val name = String(ByteArray(4) { wav.get(position + it) }, Charsets.US_ASCII)
            val size = wav.getInt(position + 4)
            val start = position + CHUNK_HEADER
            when (name) {
                "fmt " -> {
                    channels = wav.getShort(start + 2).toInt()
                    rate = wav.getInt(start + 4)
                }
                "data" -> {
                    val end = if (size < 0) wav.capacity() else minOf(start + size, wav.capacity())
                    val samples = (end - start) / 2 / channels
                    if (rate == 0 || samples == 0) return null
                    return ShortArray((samples.toLong() * SAMPLE_RATE / rate).toInt()) {
                        wav.getShort(start + (it.toLong() * rate / SAMPLE_RATE).toInt() * channels * 2)
                    }
                }
            }
            if (size < 0) return null
            position = start + size + size % 2
        }
        return null
    }

    private companion object {
        const val TAG = "CallRecorder"
        const val PAUSE = SAMPLE_RATE / 3
        const val RIFF_HEADER = 12
        const val CHUNK_HEADER = 8
    }
}

package io.github.exulansis404.callrecorder.capture

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays the notice to the other person of the call. The microphone is replaced by it for those few
 * seconds. The sound arrives as a little-endian int32 count of samples and then the samples. The
 * answer is one letter: S when it starts, U when nobody knows whether the call was answered, or F
 * when it failed.
 */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
object Notice {
    private const val ANSWER_CHECK_MS = 500L
    private val callState = Regex("""Call id=[^,\]]+, state=(\w+)""")

    fun play(context: Context, answered: Boolean, input: InputStream, output: OutputStream) {
        val sound = readSound(input)
        // CallShed closing the connection ends this process.
        Thread {
            runCatching { while (input.read() >= 0) Unit }
            Runtime.getRuntime().halt(0)
        }.apply { isDaemon = true }.start()
        if (!answered && !waitForAnswer()) return output.answer('U')
        val track = try {
            openTrack(context).apply { play() }
        } catch (e: Exception) {
            return output.answer('F')
        }
        output.answer('S')
        track.write(sound, 0, sound.size)
        // The last part is still being played.
        Thread.sleep(500)
        track.stop()
        track.release()
    }

    private fun readSound(input: InputStream): ShortArray {
        val data = DataInputStream(input)
        val header = ByteArray(4).also(data::readFully)
        val bytes = ByteArray(ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).int * 2).also(data::readFully)
        return ShortArray(bytes.size / 2).also { ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
    }

    /** Returns false when Android does not know this call, because the app never announced it. */
    private fun waitForAnswer(): Boolean {
        while (true) {
            val states = callStates()
            if (states.isEmpty()) return false
            if ("ACTIVE" in states) return true
            Thread.sleep(ANSWER_CHECK_MS)
        }
    }

    private fun callStates(): List<String> {
        val dump = ProcessBuilder("dumpsys", "telecom").start().inputStream.bufferedReader().readText()
        return callState.findAll(dump).map { it.groupValues[1] }.filter { it != "DISCONNECTED" }.toList()
    }

    private fun openTrack(context: Context): AudioTrack {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        PlaybackTap.useAsApplication(context)
        val audio = AudioManager::class.java.getConstructor(Context::class.java).newInstance(context)
        return AudioManager::class.java.getMethod("getCallUplinkInjectionAudioTrack", AudioFormat::class.java)
            .invoke(audio, format) as AudioTrack
    }

    private fun OutputStream.answer(letter: Char) {
        write(letter.code)
        flush()
    }
}

package io.github.exulansis404.callrecorder.capture

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.os.Looper
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.system.exitProcess

/**
 * The one piece of CallShed that runs as Android's shell user. CallShed's own in-app ADB client
 * (see the adb package) starts it with `app_process` over a Wireless-debugging connection to this
 * same phone. The shell user may read the call audio that an ordinary app is not allowed to, so
 * this records both sides of the call and writes the raw sound to its standard output, which the
 * ADB connection carries back to CallShed. It stores nothing and sends nothing anywhere.
 *
 * Output: the four bytes "EAR1", then little-endian int32 sample rate and int32 channel count,
 * then interleaved signed 16-bit little-endian samples until the connection closes.
 */
object CaptureMain {
    private val MAGIC = byteArrayOf('E'.code.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())

    /**
     * args[0] is "internet" to record a messaging-app call, or "phone" to record a phone call.
     * "notice" and "notice-now" speak to the other person instead, see [Notice].
     */
    @TargetApi(31)
    @JvmStatic
    fun main(args: Array<String>) {
        if (Looper.myLooper() == null) Looper.prepareMainLooper()
        val output = FileOutputStream(FileDescriptor.out)
        val context = ShellContext(systemContext())
        if (args.firstOrNull().orEmpty().startsWith("notice")) {
            runCatching { Notice.play(context, answered = args[0] == "notice-now", System.`in`, output) }
            Runtime.getRuntime().halt(0)
        }
        val inputs = try {
            if (args.firstOrNull() == "internet") openInternet(context) else openPhone(context)
        } catch (e: Throwable) {
            System.err.println("capture failed: $e")
            exitProcess(2)
        }
        // CallShed closing the connection shows up as the end of this process's input: stop then.
        Thread {
            runCatching { while (System.`in`.read() >= 0) Unit }
            inputs.interrupt()
        }.apply { isDaemon = true }.start()
        try {
            output.write(header())
            pump(inputs, output)
        } catch (_: Exception) {
            // The connection was closed.
        } finally {
            inputs.close()
            exitProcess(0)
        }
    }

    private fun header(): ByteArray = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        .put(MAGIC).putInt(SAMPLE_RATE).putInt(1).array()

    private fun openPhone(context: Context) = Inputs(voice = record(context, AudioSource.VOICE_CALL))

    /** For a messaging call the app's playback carries the other person, the microphone carries you. */
    @TargetApi(29)
    private fun openInternet(context: Context): Inputs {
        val tap = PlaybackTap.open(context)
        return try {
            Inputs(voice = tap.record, microphone = record(context, AudioSource.VOICE_RECOGNITION), tap = tap)
        } catch (e: Exception) {
            tap.close()
            throw e
        }
    }

    @TargetApi(31)
    @SuppressLint("MissingPermission") // The shell user holds the needed permission.
    private fun record(context: Context, source: Int): AudioRecord {
        val builder = AudioRecord.Builder()
            .setContext(context)
            .setAudioSource(source)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(SAMPLE_RATE)
        if (source != AudioSource.VOICE_CALL) builder.setPrivacySensitive(false)
        val record = builder.build()
        try {
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        } catch (e: Exception) {
            record.release()
            throw e
        }
        return record
    }

    private fun pump(inputs: Inputs, output: OutputStream) {
        val voice = ShortArray(SAMPLE_RATE / 50)
        val microphone = ShortArray(voice.size)
        val bytes = ByteBuffer.allocate(voice.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        while (true) {
            val length = inputs.voice.read(voice, 0, voice.size)
            if (length <= 0) break
            inputs.microphone?.let { mix(voice, microphone, it.read(microphone, 0, length)) }
            bytes.clear()
            for (i in 0 until length) bytes.putShort(voice[i])
            output.write(bytes.array(), 0, bytes.position())
            output.flush()
        }
    }

    private fun mix(target: ShortArray, other: ShortArray, length: Int) {
        for (i in 0 until length) {
            target[i] = (target[i] + other[i]).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /** This process is started by app_process, so it has to fetch a context from the system. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun systemContext(): Context {
        val activityThread = Class.forName("android.app.ActivityThread")
        val current = activityThread.getMethod("currentActivityThread").invoke(null)
            ?: activityThread.getMethod("systemMain").invoke(null)
        return activityThread.getMethod("getSystemContext").invoke(current) as Context
    }

    private class Inputs(
        val voice: AudioRecord,
        val microphone: AudioRecord? = null,
        private val tap: PlaybackTap? = null,
    ) {
        fun interrupt() {
            runCatching { voice.stop() }
            runCatching { microphone?.stop() }
        }

        fun close() {
            interrupt()
            microphone?.release()
            if (tap != null) tap.close() else runCatching { voice.release() }
        }
    }
}

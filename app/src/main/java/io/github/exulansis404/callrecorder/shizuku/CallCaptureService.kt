package io.github.exulansis404.callrecorder.shizuku

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.AutoCloseOutputStream
import android.util.Log
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.system.exitProcess

/**
 * Runs in a separate process that Shizuku starts as Android's shell user, which may read the call
 * audio itself. It only passes sound to the app and does not store or send anything.
 */
@TargetApi(31)
class CallCaptureService(context: Context) : ICallCapture.Stub() {
    private val context = ShellContext(context)
    private var capture: Capture? = null

    /** The permission checks have to see this process instead of the app that is calling. */
    @Synchronized
    override fun start(internetCall: Boolean): ParcelFileDescriptor? {
        val caller = Binder.clearCallingIdentity()
        return try {
            capture?.finish()
            val (reader, writer) = ParcelFileDescriptor.createPipe()
            val opened = try {
                if (internetCall) openInternetCall() else openPhoneCall()
            } catch (e: Exception) {
                reader.close()
                writer.close()
                throw e
            }
            capture = Capture(opened, AutoCloseOutputStream(writer)).apply { start() }
            reader
        } catch (e: Exception) {
            Log.w("CallRecorder", "Call audio is not available", e)
            null
        } finally {
            Binder.restoreCallingIdentity(caller)
        }
    }

    @Synchronized
    override fun stop() {
        capture?.finish()
        capture = null
    }

    override fun hearsOtherSide() = capture?.heardOtherSide ?: false

    override fun destroy() {
        stop()
        exitProcess(0)
    }

    private fun openPhoneCall() = Inputs(voice = record(AudioSource.VOICE_CALL))

    /** The messaging app's sound carries the other person, the microphone carries the user. */
    private fun openInternetCall(): Inputs {
        val tap = PlaybackTap.open(context)
        return try {
            Inputs(voice = tap.record, microphone = record(AudioSource.VOICE_RECOGNITION), tap = tap)
        } catch (e: Exception) {
            tap.close()
            throw e
        }
    }

    @SuppressLint("MissingPermission")
    private fun record(source: Int): AudioRecord {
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
        // Without this the messaging app could lose the microphone.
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

    /** [voice] is the other person or, in a phone call, both sides already mixed. */
    private class Inputs(val voice: AudioRecord, val microphone: AudioRecord? = null, private val tap: PlaybackTap? = null) {

        fun interrupt() {
            runCatching { voice.stop() }
            runCatching { microphone?.stop() }
        }

        fun close() {
            interrupt()
            microphone?.release()
            if (tap != null) tap.close() else voice.release()
        }
    }

    private class Capture(private val inputs: Inputs, private val output: AutoCloseOutputStream) : Thread("capture") {

        @Volatile
        private var active = true

        @Volatile
        var heardOtherSide = false
            private set

        fun finish() {
            active = false
            inputs.interrupt()
            join(STOP_TIMEOUT_MS)
        }

        override fun run() {
            val voice = ShortArray(SAMPLE_RATE / 50)
            val microphone = ShortArray(voice.size)
            val bytes = ByteBuffer.allocate(voice.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            try {
                while (active) {
                    val length = inputs.voice.read(voice, 0, voice.size)
                    if (length < 0) break
                    if (!heardOtherSide) heardOtherSide = (0 until length).any { voice[it].toInt() != 0 }
                    inputs.microphone?.let { mix(voice, microphone, it.read(microphone, 0, length)) }
                    bytes.clear()
                    for (i in 0 until length) bytes.putShort(voice[i])
                    output.write(bytes.array(), 0, bytes.position())
                }
            } catch (_: IOException) {
                // The app has closed its end.
            } finally {
                inputs.close()
                runCatching { output.close() }
            }
        }

        private fun mix(target: ShortArray, other: ShortArray, length: Int) {
            for (i in 0 until length) {
                target[i] = (target[i] + other[i]).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 1_000L
    }
}

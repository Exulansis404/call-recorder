package io.github.exulansis404.callrecorder.record

import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.log10

/**
 * Writes one call into one file on its own thread. The audio source can be replaced at any time
 * without interrupting the file. Callbacks arrive on the main thread.
 */
class RecordingSession(
    private val file: File,
    private var source: PcmSource,
    private val onSourceLost: () -> Unit,
    private val onFinished: (durationMs: Long) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val next = AtomicReference<PcmSource?>()

    @Volatile
    private var running = true

    @Volatile
    private var current = source

    /** Sound that is added to the recording, and how much of it has been written. */
    @Volatile
    private var extra: ShortArray? = null
    private var extraPosition = 0

    // Loudness since the last call of takeLevel().
    private val levelLock = Any()
    private var energy = 0.0
    private var peak = 0
    private var count = 0L

    private val detector = SpeechDetector()

    /** Somebody has spoken into the microphone or out of the speaker. */
    val spoken: Boolean
        get() = detector.heard

    fun start() = Thread(::run, "recording").start()

    fun switchTo(newSource: PcmSource) {
        val old = current
        next.getAndSet(newSource)?.close()
        old.interrupt()
    }

    fun stop() {
        running = false
        current.interrupt()
    }

    /** Mixes [sound] into the recording from now on. Only the first sound counts. */
    fun add(sound: ShortArray) {
        if (extra == null) extra = sound
    }

    /** What was heard since the previous call of this function. */
    fun takeLevel(): Level = synchronized(levelLock) {
        val mean = if (count == 0L) 0.0 else energy / count / FULL_SCALE
        Level(silent = peak == 0, decibels = 10 * log10(mean + 1e-10)).also {
            energy = 0.0
            peak = 0
            count = 0
        }
    }

    private fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var duration = 0L
        try {
            val writer = AacFileWriter(file)
            writer.use { record(it) }
            duration = writer.durationMs
        } catch (e: Exception) {
            Log.e("CallRecorder", "Recording stopped early", e)
        } finally {
            source.close()
            next.getAndSet(null)?.close()
        }
        main.post { onFinished(duration) }
    }

    private fun record(writer: AacFileWriter) {
        val buffer = ShortArray(SAMPLE_RATE / 50)
        val leveler = Leveler()
        var lost = false
        while (running) {
            next.getAndSet(null)?.let {
                source.close()
                source = it
                current = it
                lost = false
            }
            val length = if (lost) 0 else source.read(buffer)
            when {
                length > 0 -> {
                    measure(buffer, length)
                    if (!source.isLeveled) {
                        detector.listen(buffer, length)
                        leveler.process(buffer, length)
                    }
                    mixExtra(buffer, length)
                    writer.write(buffer, length)
                }
                length < 0 && running && next.get() == null -> {
                    lost = true
                    main.post(onSourceLost)
                }
                else -> Thread.sleep(5)
            }
        }
    }

    private fun mixExtra(buffer: ShortArray, length: Int) {
        val sound = extra ?: return
        val count = minOf(length, sound.size - extraPosition)
        for (i in 0 until count) {
            buffer[i] = Leveler.soften((buffer[i] + sound[extraPosition + i]).toDouble())
        }
        extraPosition += maxOf(count, 0)
    }

    private fun measure(buffer: ShortArray, length: Int) {
        var sum = 0.0
        var highest = 0
        for (i in 0 until length) {
            val value = buffer[i].toInt()
            sum += value.toDouble() * value
            highest = maxOf(highest, abs(value))
        }
        synchronized(levelLock) {
            energy += sum
            peak = maxOf(peak, highest)
            count += length
        }
    }

    class Level(val silent: Boolean, val decibels: Double)

    private companion object {
        const val FULL_SCALE = 32768.0 * 32768.0
    }
}

package io.github.exulansis404.callrecorder.record

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Tells whether somebody has spoken. The pitch of speech moves all the time, from hissing sounds to
 * vowels, while a ringing tone keeps still or steps between a few notes.
 */
class SpeechDetector {
    /** True from the moment that enough speech was heard. */
    @Volatile
    var heard = false
        private set

    private val crossings = DoubleArray(WINDOW)
    private var filled = 0
    private var speechWindows = 0
    private var noise = START_NOISE_DB

    /** Listens to the first [length] samples of [samples], a few hundredths of a second. */
    fun listen(samples: ShortArray, length: Int) {
        if (heard || length <= 0) return
        var sum = 0.0
        var changes = 0
        for (i in 0 until length) {
            sum += samples[i].toDouble() * samples[i]
            if (i > 0 && (samples[i] >= 0) != (samples[i - 1] >= 0)) changes++
        }
        val level = 20 * log10(sqrt(sum / length) / 32768 + 1e-6)
        noise = if (level < noise) max(level, SILENCE_DB) else noise + NOISE_RISE_DB
        if (level < max(QUIETEST_DB, noise + ABOVE_NOISE_DB)) return
        crossings[filled++] = changes.toDouble() / length
        if (filled < WINDOW) return
        filled = 0
        val mean = crossings.average()
        val spread = sqrt(crossings.sumOf { (it - mean) * (it - mean) } / WINDOW)
        if (spread > MIN_SPREAD * mean) speechWindows++
        heard = speechWindows >= NEEDED_WINDOWS
    }

    private companion object {
        /** A quarter of a second. */
        const val WINDOW = 12
        const val NEEDED_WINDOWS = 2
        const val MIN_SPREAD = 0.35
        const val START_NOISE_DB = -60.0
        const val SILENCE_DB = -80.0
        const val NOISE_RISE_DB = 0.04
        const val QUIETEST_DB = -58.0
        const val ABOVE_NOISE_DB = 10.0
    }
}

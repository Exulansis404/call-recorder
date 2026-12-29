package io.github.exulansis404.callrecorder.record

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Brings one voice to a comfortable volume while it is recorded. It follows how loud the person
 * speaks and changes the volume slowly, so nothing pumps. Silence and background noise are not
 * turned up, and loud moments are held back before they could distort.
 */
class Leveler {
    private var voice = START_VOICE_DB
    private var noise = START_NOISE_DB
    private var gain = START_GAIN_DB
    private var factor = amplitude(START_GAIN_DB)
    private var speechBlocks = 0

    /** Changes the first [length] samples of [samples], a few hundredths of a second. */
    fun process(samples: ShortArray, length: Int) {
        if (length <= 0) return
        var sum = 0.0
        var peak = 1
        for (i in 0 until length) {
            val value = samples[i].toInt()
            sum += value.toDouble() * value
            peak = max(peak, abs(value))
        }
        val seconds = length.toDouble() / SAMPLE_RATE
        listen(20 * log10(sqrt(sum / length) / FULL_SCALE + 1e-6), seconds)

        val wanted = (TARGET_DB - voice).coerceIn(0.0, MAX_GAIN_DB)
        gain += (wanted - gain).coerceIn(-FALL_DB_PER_S * seconds, RISE_DB_PER_S * seconds)
        val next = min(amplitude(gain), CEILING * FULL_SCALE / peak)
        // A sudden loud sound is held back at once, everything else changes smoothly.
        val ramp = if (next < factor) min(length, FAST_RAMP) else length
        for (i in 0 until length) {
            val now = if (i < ramp) factor + (next - factor) * (i + 1) / ramp else next
            samples[i] = soften(samples[i] * now)
        }
        factor = next
    }

    /** Learns from a block with the given loudness how loud the voice and the background are. */
    private fun listen(level: Double, seconds: Double) {
        noise = if (level < noise) max(level, SILENCE_DB) else noise + NOISE_RISE_DB_PER_S * seconds
        if (level < max(QUIETEST_VOICE_DB, noise + VOICE_ABOVE_NOISE_DB)) return
        speechBlocks++
        voice = when {
            level > voice -> voice + (level - voice) * ATTACK
            speechBlocks * seconds < LEARNING_S -> max(level, voice - LEARN_DB_PER_S * seconds)
            // Much quieter sounds are the ends of words, or the other person in the background.
            level > voice - SAME_VOICE_DB -> max(level, voice - DECAY_DB_PER_S * seconds)
            else -> voice - SLOW_DECAY_DB_PER_S * seconds
        }
    }

    companion object {
        private const val FULL_SCALE = 32768.0
        private const val TARGET_DB = -14.0
        private const val MAX_GAIN_DB = 26.0
        private const val START_GAIN_DB = 6.0
        private const val START_VOICE_DB = -20.0
        private const val START_NOISE_DB = -60.0
        private const val SILENCE_DB = -80.0
        private const val QUIETEST_VOICE_DB = -58.0
        private const val VOICE_ABOVE_NOISE_DB = 10.0
        private const val SAME_VOICE_DB = 12.0
        private const val NOISE_RISE_DB_PER_S = 2.0
        private const val ATTACK = 0.25
        private const val LEARNING_S = 2.0
        private const val LEARN_DB_PER_S = 12.0
        private const val DECAY_DB_PER_S = 2.0
        private const val SLOW_DECAY_DB_PER_S = 0.4
        private const val RISE_DB_PER_S = 12.0
        private const val FALL_DB_PER_S = 60.0
        private const val FAST_RAMP = 32
        private const val CEILING = 0.89
        private const val KNEE = 0.8 * FULL_SCALE

        private fun amplitude(decibels: Double) = 10.0.pow(decibels / 20)

        /** Rounds off what is too loud, where cutting it off would crackle. */
        fun soften(value: Double): Short {
            val size = abs(value)
            if (size <= KNEE) return value.toInt().toShort()
            val room = Short.MAX_VALUE - KNEE
            val over = size - KNEE
            val soft = KNEE + room * over / (over + room)
            return (if (value < 0) -soft else soft).toInt().toShort()
        }
    }
}

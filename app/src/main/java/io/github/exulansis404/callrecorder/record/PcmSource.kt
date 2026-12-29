package io.github.exulansis404.callrecorder.record

import java.io.Closeable

/** The audio format used everywhere: 16 kHz mono 16-bit PCM, the bandwidth of an HD voice call. */
const val SAMPLE_RATE = 16_000

/** A stream of call audio. */
interface PcmSource : Closeable {

    /** True when the volume has already been adjusted. */
    val isLeveled: Boolean
        get() = false

    /** Blocks until audio arrives. Returns the number of samples, or a negative value at the end. */
    fun read(buffer: ShortArray): Int

    /** Makes a blocked [read] return. May be called from any thread. */
    fun interrupt()
}

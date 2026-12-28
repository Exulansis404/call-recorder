package io.github.exulansis404.callrecorder.adb

import io.github.exulansis404.callrecorder.record.PcmSource
import io.github.muntashirakon.adb.AdbStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads the call audio that [CaptureMain] sends back over the ADB connection. The stream begins
 * with the four bytes "EAR1" and a short header; this skips anything before that marker so a
 * stray line from the shell cannot corrupt the sound.
 */
class AdbShellSource(private val stream: AdbStream) : PcmSource {
    private val input: InputStream = stream.openInputStream()
    private var bytes = ByteArray(0)
    private var started = false

    @Volatile
    var heardOtherSide = false
        private set

    override fun read(buffer: ShortArray): Int {
        if (!started) {
            if (!readHeader()) return -1
            started = true
        }
        val size = buffer.size * 2
        if (bytes.size != size) bytes = ByteArray(size)
        if (!readFully(bytes, size)) return -1
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(buffer)
        if (!heardOtherSide && buffer.any { it.toInt() != 0 }) heardOtherSide = true
        return buffer.size
    }

    /** Finds the "EAR1" marker, then reads the 8-byte sample rate and channel count that follow. */
    private fun readHeader(): Boolean {
        val target = byteArrayOf('E'.code.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
        var matched = 0
        while (matched < target.size) {
            val b = input.read()
            if (b < 0) return false
            matched = if (b == target[matched].toInt()) matched + 1 else if (b == target[0].toInt()) 1 else 0
        }
        return readFully(ByteArray(8), 8)
    }

    private fun readFully(destination: ByteArray, size: Int): Boolean {
        var filled = 0
        while (filled < size) {
            val count = try {
                input.read(destination, filled, size - filled)
            } catch (_: Exception) {
                return false
            }
            if (count < 0) return false
            filled += count
        }
        return true
    }

    /**
     * Ends the capture process too, by telling it that the connection is closed. That message goes
     * over the network, which Android does not allow on the main thread.
     */
    override fun interrupt() {
        Thread { runCatching { stream.close() } }.start()
    }

    override fun close() {
        interrupt()
    }
}

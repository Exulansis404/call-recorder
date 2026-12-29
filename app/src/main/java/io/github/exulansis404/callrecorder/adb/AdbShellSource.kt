package io.github.exulansis404.callrecorder.adb

import io.github.exulansis404.callrecorder.capture.CaptureMain
import io.github.exulansis404.callrecorder.record.PcmSource
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Reads the call audio that [CaptureMain] sends back over a connection to the shell. It begins
 * with the four bytes "EAR1"; this skips anything before that marker so a stray line from the
 * shell cannot corrupt the sound.
 */
class AdbShellSource(private val input: InputStream, private val disconnect: () -> Unit) : PcmSource {
    private var bytes = ByteArray(0)
    private var started = false

    override val isLeveled = true

    @Volatile
    var heardOtherSide = false
        private set

    /** The other person has said something. */
    @Volatile
    var spoken = false
        private set

    /** Receives the name or number of the other person, on the thread that reads. */
    @Volatile
    var onCaller: ((String) -> Unit)? = null

    override fun read(buffer: ShortArray): Int {
        if (!started) {
            if (!findMarker()) return -1
            started = true
        }
        while (true) {
            val length = readPart(4)?.int ?: return -1
            if (length < 0) {
                val text = Charsets.UTF_8.decode(readPart(-length) ?: return -1).toString()
                when (text[0]) {
                    CaptureMain.CALLER -> onCaller?.invoke(text.drop(1))
                    CaptureMain.SPOKEN -> spoken = true
                }
                continue
            }
            if (length > buffer.size) return -1
            val samples = readPart(length * 2) ?: return -1
            samples.asShortBuffer().get(buffer, 0, length)
            if (!heardOtherSide) heardOtherSide = (0 until length).any { buffer[it].toInt() != 0 }
            return length
        }
    }

    private fun findMarker(): Boolean {
        val target = byteArrayOf('E'.code.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
        var matched = 0
        while (matched < target.size) {
            val b = input.read()
            if (b < 0) return false
            matched = if (b == target[matched].toInt()) matched + 1 else if (b == target[0].toInt()) 1 else 0
        }
        return true
    }

    /** Returns null when the connection has ended. */
    private fun readPart(size: Int): ByteBuffer? {
        if (bytes.size < size) bytes = ByteArray(size)
        var filled = 0
        while (filled < size) {
            val count = try {
                input.read(bytes, filled, size - filled)
            } catch (_: Exception) {
                return null
            }
            if (count < 0) return null
            filled += count
        }
        return ByteBuffer.wrap(bytes, 0, size).order(ByteOrder.LITTLE_ENDIAN)
    }

    /**
     * Ends the capture process too, by telling it that the connection is closed. That message goes
     * over the network, which Android does not allow on the main thread.
     */
    override fun interrupt() {
        Thread { runCatching(disconnect) }.start()
    }

    override fun close() {
        interrupt()
    }
}

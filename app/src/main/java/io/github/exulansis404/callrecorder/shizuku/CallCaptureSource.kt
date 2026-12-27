package io.github.exulansis404.callrecorder.shizuku

import android.os.ParcelFileDescriptor
import io.github.exulansis404.callrecorder.record.PcmSource
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Call audio that arrives from [CallCaptureService] through a pipe. */
class CallCaptureSource(private val capture: ICallCapture, pipe: ParcelFileDescriptor) : PcmSource {
    private val input = ParcelFileDescriptor.AutoCloseInputStream(pipe)
    private var bytes = ByteArray(0)

    override fun read(buffer: ShortArray): Int {
        val size = buffer.size * 2
        if (bytes.size != size) bytes = ByteArray(size)
        var filled = 0
        try {
            while (filled < size) {
                val length = input.read(bytes, filled, size - filled)
                if (length < 0) return -1
                filled += length
            }
        } catch (_: IOException) {
            return -1
        }
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(buffer)
        return buffer.size
    }

    /** Ends the stream at its far end, which wakes a blocked [read]. */
    override fun interrupt() {
        Thread { runCatching { capture.stop() } }.start()
    }

    override fun close() {
        interrupt()
        runCatching { input.close() }
    }
}

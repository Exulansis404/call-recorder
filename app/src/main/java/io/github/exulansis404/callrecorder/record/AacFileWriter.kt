package io.github.exulansis404.callrecorder.record

import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC
import android.media.MediaFormat
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder

/**
 * Compresses PCM into an ADTS AAC file. Every frame carries its own header, so the file stays
 * playable up to the last written frame even if the phone dies in the middle of a call.
 */
class AacFileWriter(file: File) : Closeable {
    private val output = BufferedOutputStream(FileOutputStream(file))
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val info = MediaCodec.BufferInfo()
    private val packet = ByteArray(MAX_PACKET)
    private var samples = 0L

    val durationMs: Long
        get() = samples * 1000 / SAMPLE_RATE

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    fun write(pcm: ShortArray, count: Int) {
        var offset = 0
        while (offset < count) {
            val index = codec.dequeueInputBuffer(TIMEOUT_US)
            if (index >= 0) {
                val input = requireNotNull(codec.getInputBuffer(index)).order(ByteOrder.nativeOrder()).asShortBuffer()
                val length = minOf(count - offset, input.remaining())
                input.put(pcm, offset, length)
                codec.queueInputBuffer(index, 0, length * 2, samples * 1_000_000 / SAMPLE_RATE, 0)
                offset += length
                samples += length
            }
            drain(0)
        }
    }

    override fun close() {
        try {
            val index = codec.dequeueInputBuffer(TIMEOUT_US * 10)
            if (index >= 0) {
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drain(TIMEOUT_US)
            }
            codec.stop()
        } finally {
            codec.release()
            output.close()
        }
    }

    private fun drain(timeoutUs: Long) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, timeoutUs)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (index < 0) continue
            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) writePacket(index)
            codec.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
    }

    private fun writePacket(index: Int) {
        val size = HEADER_SIZE + info.size
        packet[0] = 0xFF.toByte()
        packet[1] = 0xF1.toByte()
        packet[2] = ((AACObjectLC - 1 shl 6) or (FREQUENCY_INDEX shl 2)).toByte()
        packet[3] = ((1 shl 6) or (size shr 11)).toByte()
        packet[4] = (size shr 3).toByte()
        packet[5] = ((size and 7 shl 5) or 0x1F).toByte()
        packet[6] = 0xFC.toByte()
        requireNotNull(codec.getOutputBuffer(index)).apply { position(info.offset) }.get(packet, HEADER_SIZE, info.size)
        output.write(packet, 0, size)
    }

    private companion object {
        const val BIT_RATE = 32_000
        const val FREQUENCY_INDEX = 8 // 16 kHz in the AAC frequency table.
        const val HEADER_SIZE = 7
        const val MAX_PACKET = 8191 // The largest size an ADTS header can describe.
        const val TIMEOUT_US = 10_000L
    }
}

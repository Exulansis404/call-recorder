package io.github.exulansis404.callrecorder.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord

/** Records from one of the phone's own audio sources. */
class MicSource private constructor(private val record: AudioRecord) : PcmSource {

    override fun read(buffer: ShortArray) = record.read(buffer, 0, buffer.size)

    override fun interrupt() {
        runCatching { record.stop() }
    }

    override fun close() {
        interrupt()
        record.release()
    }

    companion object {
        /** Returns null when the phone does not allow [audioSource]. */
        @SuppressLint("MissingPermission") // Checked before a recording starts.
        fun open(audioSource: Int): MicSource? {
            val minimum = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minimum <= 0) return null
            var record: AudioRecord? = null
            return try {
                record = AudioRecord(
                    audioSource,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minimum * 2, SAMPLE_RATE),
                )
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                MicSource(record)
            } catch (_: RuntimeException) {
                record?.release()
                null
            }
        }
    }
}

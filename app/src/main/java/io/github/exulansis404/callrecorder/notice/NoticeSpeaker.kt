package io.github.exulansis404.callrecorder.notice

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.adb.ShellStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Speaks the notice into the current call, through the same connection that Clear sound uses. */
class NoticeSpeaker(private val context: Context, private val sound: ShortArray) {

    enum class Result {
        /** The other person hears it now. */
        STARTED,

        /** It is not clear whether the other person has answered yet. */
        NOT_ANSWERED,
        FAILED,
    }

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var stream: ShellStream? = null

    @Volatile
    private var cancelled = false

    /** [answered] skips the wait for the other person. [onResult] arrives once on the main thread. */
    fun speak(answered: Boolean, onResult: (Result) -> Unit) = Thread {
        val result = runCatching { send(if (answered) "notice-now" else "notice") }
            .onFailure { Log.w(TAG, "The notice could not be spoken: $it") }
            .getOrDefault(Result.FAILED)
        Log.i(TAG, "Notice: $result")
        main.post { if (!cancelled) onResult(result) }
        // Closing the connection earlier would cut the notice off.
        if (result == Result.STARTED) runCatching { while (stream?.input?.read()!! >= 0) Unit }
        close()
    }.start()

    fun cancel() {
        cancelled = true
        Thread(::close).start()
    }

    private fun close() {
        runCatching { stream?.close?.invoke() }
        stream = null
    }

    private fun send(mode: String): Result {
        val opened = ClearSound.openShell(context, mode)
        stream = opened
        if (cancelled) return Result.FAILED
        val bytes = ByteBuffer.allocate(4 + sound.size * 2).order(ByteOrder.LITTLE_ENDIAN).putInt(sound.size)
        sound.forEach(bytes::putShort)
        opened.output.write(bytes.array())
        opened.output.flush()
        while (true) {
            when (opened.input.read()) {
                'S'.code -> return Result.STARTED
                'U'.code -> return Result.NOT_ANSWERED
                'F'.code, -1 -> return Result.FAILED
            }
        }
    }

    companion object {
        private const val TAG = "CallRecorder"

        /** Android has offered this since version 13, and only to its shell user. */
        fun isAvailable(context: Context) = Build.VERSION.SDK_INT >= 33 && ClearSound(context).looksReady()
    }
}

package io.github.exulansis404.callrecorder.record

import android.os.Handler
import android.os.SystemClock

/** Listens to each audio source for a few seconds and reports how loud the call is on it. */
class SourceTest(
    private val handler: Handler,
    private val sources: List<Int>,
    private val switchTo: (Int) -> Boolean,
    private val takeLevel: () -> RecordingSession.Level,
    private val onProgress: (List<Result>, finished: Boolean) -> Unit,
) {
    class Result(val audioSource: Int, val works: Boolean, val decibels: Double)

    private val results = ArrayList<Result>()

    fun start() = next()

    fun cancel() {
        handler.removeCallbacksAndMessages(this)
        onProgress(results, true)
    }

    private fun next() {
        val source = sources.getOrNull(results.size)
        if (source == null) {
            onProgress(results, true)
            return
        }
        if (!switchTo(source)) {
            report(Result(source, works = false, decibels = 0.0))
            return
        }
        // The first moments after a switch still contain sound from the previous source.
        after(SETTLE_MS) {
            takeLevel()
            after(LISTEN_MS) {
                val level = takeLevel()
                report(Result(source, works = !level.silent, decibels = level.decibels))
            }
        }
    }

    private fun report(result: Result) {
        results += result
        onProgress(results, false)
        next()
    }

    private fun after(delayMs: Long, action: () -> Unit) {
        handler.postAtTime(action, this, SystemClock.uptimeMillis() + delayMs)
    }

    private companion object {
        const val SETTLE_MS = 700L
        const val LISTEN_MS = 4_000L
    }
}

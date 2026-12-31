package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE
import java.util.Timer
import kotlin.concurrent.schedule

/**
 * The optional "Clear sound" mode. It records both sides of a call directly, through a connection
 * to this phone's own Wireless debugging, so the sound does not depend on the speaker. When it is
 * off, not set up, or not working on a given phone, CallShed records through the microphone instead.
 */
class ClearSound(context: Context) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var source: AdbShellSource? = null

    /** The user turned the mode on and the chosen way to reach the shell is ready. */
    fun looksReady(): Boolean = appContext.app.settings.clearSound && methodReady(appContext)

    /** Opens the call audio off the main thread and returns the source on the main thread, or null. */
    fun open(internet: Boolean, onResult: (AdbShellSource?) -> Unit) {
        Thread {
            val opened = runCatching { openAudio(appContext, internet) }
                .onFailure { Log.w(TAG, "Clear sound unavailable: $it") }
                .getOrNull()
            main.post {
                source = opened
                onResult(opened)
            }
        }.start()
    }

    fun close() {
        runCatching { source?.close() }
        source = null
    }

    companion object {
        private const val TAG = "CallRecorder"
        private const val CHECK_TIMEOUT_MS = 8_000L

        /** Wireless debugging pairing needs Android 11. */
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        /**
         * Whether the chosen capture method (root, Shizuku, or Wireless debugging) is actually
         * usable right now — ignoring whether the user has switched Clear sound on. Used to refuse
         * turning things on when the method isn't set up.
         */
        fun methodReady(context: Context): Boolean {
            if (!supported) return false
            return when (Privileged.chosen(context)) {
                ClearMode.ROOT -> Privileged.rootAvailable(context)
                ClearMode.SHIZUKU -> Privileged.shizukuGranted()
                ClearMode.ADB -> context.app.settings.clearSoundReady
            }
        }

        private fun openAudio(context: Context, internet: Boolean): AdbShellSource {
            val stream = openShell(context, if (internet) "internet" else "phone")
            return AdbShellSource(stream.input, stream.close)
        }

        /** Starts CaptureMain in one of its modes, or throws. Blocks. */
        fun openShell(context: Context, mode: String): ShellStream {
            val command = captureCommand(context.applicationInfo.sourceDir, mode)
            return when (Privileged.chosen(context)) {
                ClearMode.ROOT -> Privileged.runRoot(command)
                ClearMode.SHIZUKU -> Privileged.runShizuku(command)
                ClearMode.ADB -> openViaAdb(context, mode, command)
            }
        }

        /** The phone's own Wireless debugging: a kept-alive helper if set up, else a fresh shell. */
        private fun openViaAdb(context: Context, mode: String, command: String): ShellStream {
            if (context.app.settings.keepClearSound) {
                val helper = ClearSoundHelper(context)
                if (helper.isRunning()) return helper.open(mode)
            }
            val stream = AdbManager.get(context).openShell(context, "exec:$command")
            return ShellStream(stream.openInputStream(), stream.openOutputStream(), stream::close)
        }

        /** The shell command that starts CaptureMain out of the installed app. */
        fun captureCommand(apk: String, mode: String) =
            "export CLASSPATH=$apk; exec app_process /system/bin --nice-name=callshed_capture " +
                "io.github.exulansis404.callrecorder.capture.CaptureMain $mode 2>/dev/null"

        /** Connects and starts recording for a moment. Returns null if it works, or what went wrong. */
        fun check(context: Context): String? = try {
            val audio = openAudio(context, internet = true)
            val timeout = Timer().apply { schedule(CHECK_TIMEOUT_MS) { audio.close() } }
            val works = audio.read(ShortArray(SAMPLE_RATE / 50)) > 0
            timeout.cancel()
            audio.close()
            if (works) null else "this phone does not share the sound of calls"
        } catch (e: Exception) {
            e.message ?: e.toString()
        }

        /** Pairs with the code the phone shows. Returns null on success, or what went wrong. */
        fun pair(context: Context, code: String): String? = try {
            if (AdbManager.get(context).pairWithThisPhone(context, code)) null else "the code was not accepted"
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
    }
}

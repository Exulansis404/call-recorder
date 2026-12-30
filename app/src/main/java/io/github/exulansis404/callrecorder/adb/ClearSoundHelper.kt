package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.util.Log
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom

/**
 * A small listener that keeps running as Android's shell user after the ADB connection is gone, so
 * Clear sound also works without Wi-Fi. It is Android's own `nc`, reachable only from this phone,
 * and it obeys only requests that carry the current key. A restart of the phone ends it.
 * All functions block.
 */
class ClearSoundHelper(private val context: Context) {
    private val prefs = context.getSharedPreferences("clear_sound_helper", Context.MODE_PRIVATE)

    fun isRunning(): Boolean = runCatching {
        request("ping").use { it.getInputStream().read() == 'o'.code }
    }.getOrDefault(false)

    /** False when an older version of the app has started it. */
    val isCurrent: Boolean
        get() = prefs.getInt("version", 1) == VERSION

    /** Starts CaptureMain in one of its modes, or throws when the helper is not running. */
    fun open(mode: String): ShellStream {
        val socket = request(mode)
        return ShellStream(socket.getInputStream(), socket.getOutputStream(), socket::close)
    }

    /** Needs Wireless debugging. Also lets CallShed turn that on by itself next time. */
    fun start() {
        stop()
        val key = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val port = FIRST_PORT + SecureRandom().nextInt(PORT_COUNT)
        AdbManager.get(context).openShell(context, startCommand(key, port)).use { stream ->
            stream.openInputStream().readUntilEnd()
        }
        prefs.edit().putString("key", key).putInt("port", port).putInt("version", VERSION).commit()
        repeat(START_ATTEMPTS) {
            if (isRunning()) return
            Thread.sleep(START_PAUSE_MS)
        }
        throw IOException("the helper did not start")
    }

    fun stop() {
        runCatching { request("stop").close() }
    }

    private fun request(what: String): Socket {
        val key = prefs.getString("key", null) ?: throw IOException("The helper was never started")
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(AdbManager.LOOPBACK, prefs.getInt("port", 0)), CONNECT_TIMEOUT_MS)
            if (what == "ping") socket.soTimeout = CONNECT_TIMEOUT_MS
            socket.getOutputStream().write("$key $what ${context.applicationInfo.sourceDir}\n".toByteArray())
            return socket
        } catch (e: IOException) {
            socket.close()
            throw e
        }
    }

    private fun startCommand(key: String, port: Int): String {
        val answer = "read -r key what apk; [ \"\$key\" = $key ] || exit; case \"\$what\" in " +
            "ping) echo ok;; " +
            "stop) kill \$PPID;; " +
            "internet|phone|notice|notice-now) ${ClearSound.captureCommand("\"\$apk\"", "\"\$what\"")};; esac"
        // Moving a process out of ADB's groups keeps it alive when Android stops ADB on leaving Wi-Fi.
        val groups = "/sys/fs/cgroup /sys/fs/cgroup/uid_2000 /acct /dev/cg2_bpf /dev/stune/top-app"
        val leave = "for d in $groups; do echo \$1 > \$d/cgroup.procs; done 2>/dev/null"
        // nohup and setsid cut the last ties to ADB; both the shell and nc are moved out.
        return "shell:leave(){ $leave; }; pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS 2>/dev/null; " +
            "leave \$\$; nohup setsid nc -s ${AdbManager.LOOPBACK} -p $port -L sh -c '$answer' </dev/null >/dev/null 2>&1 & " +
            "leave \$!; sleep 1"
    }

    private fun java.io.InputStream.readUntilEnd() {
        val output = StringBuilder()
        try {
            while (true) {
                val byte = read()
                if (byte < 0) break
                output.append(byte.toChar())
            }
        } catch (_: IOException) {
            // The command has finished.
        }
        if (output.isNotBlank()) Log.w("CallRecorder", "Clear sound helper: $output")
    }

    private companion object {
        /** Goes up whenever the requests it understands, or the way it is started, change. */
        const val VERSION = 3
        const val FIRST_PORT = 20_000
        const val PORT_COUNT = 10_000
        const val CONNECT_TIMEOUT_MS = 2_000
        const val START_ATTEMPTS = 10
        const val START_PAUSE_MS = 300L
    }
}

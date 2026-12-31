package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.content.pm.PackageManager
import io.github.exulansis404.callrecorder.app
import rikka.shizuku.Shizuku
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** The three ways Clear sound can reach a shell to record both sides of a call. */
enum class ClearMode { ROOT, SHIZUKU, ADB }

/**
 * Runs the Clear sound capture with the privileges it needs. Root and Shizuku both give a shell
 * right away and keep working on mobile data; ADB is this phone's own Wireless debugging, which is
 * tied to Wi-Fi. [chosen] picks the best one available, unless the user has fixed a mode.
 */
object Privileged {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    // ---- Root ----------------------------------------------------------------

    private val SU_PATHS = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
        "/system/sbin/su", "/vendor/bin/su", "/odm/bin/su", "/debug_ramdisk/su"
    )

    /** A su binary is present. Does not prompt; [rootWorks] actually asks for the grant. */
    fun rootInstalled(): Boolean = SU_PATHS.any { File(it).exists() }

    /** Runs `id` through su. The first call pops the root prompt, so call it off the main thread. */
    fun rootWorks(): Boolean = try {
        val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.contains("uid=0")
    } catch (e: Exception) {
        false
    }

    // ---- Shizuku -------------------------------------------------------------

    fun shizukuInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Shizuku is installed and its service is running. */
    fun shizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (e: Throwable) {
        false
    }

    /** Shizuku is running and has granted CallShed access. */
    fun shizukuGranted(): Boolean = try {
        shizukuRunning() &&
            !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Throwable) {
        false
    }

    // ---- Which mode ----------------------------------------------------------

    /** Root is present, or was tested and worked before (Magisk can hide the su file). */
    fun rootAvailable(context: Context): Boolean = rootInstalled() || context.app.settings.rootReady

    /** The best mode that is ready right now. */
    fun best(context: Context): ClearMode = when {
        rootAvailable(context) -> ClearMode.ROOT
        shizukuGranted() -> ClearMode.SHIZUKU
        else -> ClearMode.ADB
    }

    /** The mode to use: the user's fixed choice, or the best available. */
    fun chosen(context: Context): ClearMode = when (context.app.settings.clearMode) {
        "root" -> ClearMode.ROOT
        "shizuku" -> ClearMode.SHIZUKU
        "adb" -> ClearMode.ADB
        else -> best(context)
    }

    // ---- Running a command ---------------------------------------------------

    fun runRoot(command: String): ShellStream {
        val p = ProcessBuilder("su", "-c", command).start()
        return ShellStream(p.inputStream, p.outputStream) { runCatching { p.destroy() } }
    }

    /**
     * Runs one shell command to completion through root or Shizuku and returns its output.
     * For one-off setup commands (granting permissions, battery whitelist), not for streaming
     * capture. Blocks, so call off the main thread. Throws if neither root nor Shizuku is the
     * chosen mode.
     */
    fun exec(context: Context, command: String): String {
        val stream = when (chosen(context)) {
            ClearMode.ROOT -> runRoot(command)
            ClearMode.SHIZUKU -> runShizuku(command)
            ClearMode.ADB -> throw IllegalStateException("exec needs root or Shizuku")
        }
        return try {
            stream.input.bufferedReader().readText()
        } finally {
            runCatching { stream.close() }
        }
    }

    fun runShizuku(command: String): ShellStream {
        val proc = newShizukuProcess(arrayOf("sh", "-c", command))
        val cls = proc.javaClass
        val input = cls.getMethod("getInputStream").invoke(proc) as InputStream
        val output = cls.getMethod("getOutputStream").invoke(proc) as OutputStream
        return ShellStream(input, output) {
            runCatching { cls.getMethod("destroy").invoke(proc) }
        }
    }

    /** Shizuku.newProcess is hidden, so reach it by reflection. */
    private fun newShizukuProcess(cmd: Array<String>): Any {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, cmd, null, null)
            ?: throw IllegalStateException("Shizuku did not start the command")
    }
}

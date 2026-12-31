package io.github.exulansis404.callrecorder.pause

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.provider.Settings
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.adb.ClearMode
import io.github.exulansis404.callrecorder.adb.Privileged

/**
 * Turns CallShed's own accessibility service, and the phone's Wireless and USB debugging, on or
 * off. The normal way is the WRITE_SECURE_SETTINGS permission that Clear sound's one-time pairing
 * grants. Some phones (Nothing OS, for one) quietly refuse that write for USB debugging even with
 * the permission held, so every change here also has a fall-back through the root/Shizuku shell,
 * and every change is confirmed by reading the value back — a write that didn't take reports false
 * instead of pretending it worked. Some apps, such as banking apps, refuse to run while an
 * accessibility service or debugging is on, so CallShed can switch these off while one is open and
 * back on afterwards.
 */
object SecureSettings {
    private const val WIRELESS = "adb_wifi_enabled"
    private const val USB = Settings.Global.ADB_ENABLED
    private const val ACCESSIBILITY_ON = "accessibility_enabled"

    fun canWrite(context: Context) =
        context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PERMISSION_GRANTED

    /** A root/Shizuku shell is available to fall back on. */
    private fun shellReady(context: Context): Boolean =
        Privileged.chosen(context) != ClearMode.ADB &&
            (Privileged.rootAvailable(context) || Privileged.shizukuGranted())

    /**
     * Grants CallShed WRITE_SECURE_SETTINGS through the shell if it doesn't hold it yet. Worth doing
     * while a shell is still alive (before a pause turns debugging off and stops Shizuku), so the
     * permission — which survives Shizuku stopping — is there to switch debugging back on later.
     */
    fun tryGrantSelf(context: Context) {
        if (canWrite(context) || !shellReady(context)) return
        runCatching { Privileged.exec(context, "pm grant ${context.packageName} $WRITE_SECURE_SETTINGS") }
    }

    private fun readGlobal(context: Context, key: String): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, key, 0) }.getOrDefault(0)

    /**
     * Sets a global flag to [on], the permission way first and the shell way second, and returns
     * whether the value actually ended up as asked. Reading it back is the only honest check,
     * because some phones accept the write call and then ignore it.
     */
    private fun forceGlobalInt(context: Context, key: String, on: Boolean): Boolean {
        val want = if (on) 1 else 0
        if (readGlobal(context, key) == want) return true
        if (canWrite(context)) {
            runCatching { Settings.Global.putInt(context.contentResolver, key, want) }
            if (readGlobal(context, key) == want) return true
        }
        if (shellReady(context)) {
            runCatching { Privileged.exec(context, "settings put global $key $want") }
        }
        return readGlobal(context, key) == want
    }

    private fun ours(context: Context) = ComponentName(context, RecorderService::class.java)

    private fun enabledServices(context: Context) =
        (Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').filter { it.isNotEmpty() }

    /** Whether CallShed's accessibility service is switched on in the system settings. */
    fun isAccessibilityOn(context: Context): Boolean {
        val ours = ours(context)
        return enabledServices(context).any { ComponentName.unflattenFromString(it) == ours }
    }

    /** Switches CallShed's accessibility service on or off. Returns whether it worked. */
    fun setAccessibility(context: Context, on: Boolean): Boolean {
        if (isAccessibilityOn(context) == on) return true
        val ours = ours(context)
        val others = enabledServices(context).filter { ComponentName.unflattenFromString(it) != ours }
        val next = if (on) others + ours.flattenToString() else others
        val list = next.joinToString(":")
        val flag = if (next.isEmpty()) 0 else 1
        if (canWrite(context)) {
            runCatching {
                Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)
                Settings.Secure.putInt(context.contentResolver, ACCESSIBILITY_ON, flag)
            }
            if (isAccessibilityOn(context) == on) return true
        }
        if (shellReady(context)) {
            runCatching {
                Privileged.exec(
                    context,
                    "settings put secure enabled_accessibility_services '$list' ; " +
                        "settings put secure accessibility_enabled $flag",
                )
            }
        }
        return isAccessibilityOn(context) == on
    }

    fun isWirelessDebuggingOn(context: Context) = readGlobal(context, WIRELESS) == 1

    /** Switches Wireless debugging on or off. Returns whether the value actually changed. */
    fun setWirelessDebugging(context: Context, on: Boolean): Boolean = forceGlobalInt(context, WIRELESS, on)

    /** USB debugging — the flag most banking apps actually check ("please disable USB debugging"). */
    fun isUsbDebuggingOn(context: Context) = readGlobal(context, USB) == 1

    /** Switches USB debugging on or off. Returns whether the value actually changed. */
    fun setUsbDebugging(context: Context, on: Boolean): Boolean = forceGlobalInt(context, USB, on)
}

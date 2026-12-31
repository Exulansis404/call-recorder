package io.github.exulansis404.callrecorder.pause

import android.Manifest.permission.WRITE_SECURE_SETTINGS
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.provider.Settings
import io.github.exulansis404.callrecorder.RecorderService

/**
 * Turns CallShed's own accessibility service, and the phone's Wireless debugging, on or off. Both
 * need WRITE_SECURE_SETTINGS, which Clear sound's one-time pairing grants. Some apps, such as
 * banking apps, refuse to run while any accessibility service is on, so CallShed can switch itself
 * off while one of them is open and back on afterwards.
 */
object SecureSettings {
    private const val WIRELESS = "adb_wifi_enabled"
    private const val USB = Settings.Global.ADB_ENABLED
    private const val ACCESSIBILITY_ON = "accessibility_enabled"

    fun canWrite(context: Context) =
        context.checkSelfPermission(WRITE_SECURE_SETTINGS) == PERMISSION_GRANTED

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
        if (!canWrite(context)) return false
        val ours = ours(context)
        val others = enabledServices(context).filter { ComponentName.unflattenFromString(it) != ours }
        val next = if (on) others + ours.flattenToString() else others
        return runCatching {
            Settings.Secure.putString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next.joinToString(":"))
            Settings.Secure.putInt(context.contentResolver, ACCESSIBILITY_ON, if (next.isEmpty()) 0 else 1)
        }.isSuccess
    }

    fun isWirelessDebuggingOn(context: Context) =
        runCatching { Settings.Global.getInt(context.contentResolver, WIRELESS, 0) == 1 }.getOrDefault(false)

    fun setWirelessDebugging(context: Context, on: Boolean) {
        if (canWrite(context)) runCatching { Settings.Global.putInt(context.contentResolver, WIRELESS, if (on) 1 else 0) }
    }

    /** USB debugging — the flag most banking apps actually check ("please disable USB debugging"). */
    fun isUsbDebuggingOn(context: Context) =
        runCatching { Settings.Global.getInt(context.contentResolver, USB, 0) == 1 }.getOrDefault(false)

    fun setUsbDebugging(context: Context, on: Boolean): Boolean {
        if (!canWrite(context)) return false
        return runCatching { Settings.Global.putInt(context.contentResolver, USB, if (on) 1 else 0) }.isSuccess
    }
}

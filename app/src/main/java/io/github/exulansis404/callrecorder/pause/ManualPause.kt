package io.github.exulansis404.callrecorder.pause

import android.content.Context
import android.content.Intent
import android.provider.Settings
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.ClearMode
import io.github.exulansis404.callrecorder.adb.Privileged
import io.github.exulansis404.callrecorder.app

/**
 * A pause the user triggers by hand, for example right before opening a banking app. It switches off
 * whatever a banking app would flag — the Accessibility service, and Wireless and USB debugging.
 *
 * On a phone where CallShed has privileged access (root, or Shizuku, or the WRITE_SECURE_SETTINGS
 * permission), it does this itself and restores it afterwards, confirming each change by reading the
 * value back (see [SecureSettings]). On a phone with none of those — a plain, non-rooted phone — an
 * app simply cannot flip USB debugging, so the tile stops pretending: tapping it jumps straight to
 * the USB-debugging switch in Developer options and tells the user to flip it, and the tile mirrors
 * the real USB-debugging state so a glance shows whether the phone is banking-safe.
 */
object ManualPause {
    /** True if CallShed can switch these settings itself (permission, or a root/Shizuku shell). */
    fun canPause(context: Context): Boolean =
        SecureSettings.canWrite(context) ||
            (Privileged.chosen(context) != ClearMode.ADB &&
                (Privileged.rootAvailable(context) || Privileged.shizukuGranted()))

    /**
     * Whether the phone is paused for banking. When CallShed controls the settings, that's the
     * switch the user set; otherwise it reflects reality — USB debugging being off is banking-safe.
     */
    fun isPaused(context: Context): Boolean =
        if (canPause(context)) context.app.settings.manuallyPaused
        else !SecureSettings.isUsbDebuggingOn(context)

    fun toggle(context: Context) {
        if (canPause(context)) {
            if (context.app.settings.manuallyPaused) resume(context) else pause(context)
        } else {
            // No way to flip it ourselves — take the user to the switch and tell them what to do.
            openDebuggingSetting(context)
        }
    }

    private fun pause(context: Context) {
        val settings = context.app.settings
        // Grab the permission now, while the shell still works, so resume can undo this later.
        SecureSettings.tryGrantSelf(context)
        settings.pausedWasAccessibility = SecureSettings.isAccessibilityOn(context)
        settings.pausedWasWireless = SecureSettings.isWirelessDebuggingOn(context)
        settings.pausedWasUsb = SecureSettings.isUsbDebuggingOn(context)
        // Turning USB debugging off will stop Shizuku if it was what recorded calls; remember so
        // resume can offer to start it again.
        settings.pausedUsedShizuku = Privileged.shizukuGranted()
        SecureSettings.setAccessibility(context, false)
        SecureSettings.setWirelessDebugging(context, false)
        // USB debugging is the one most banking apps check, so switch it off too — and confirm it.
        val usbOff = SecureSettings.setUsbDebugging(context, false)
        if (usbOff) {
            settings.manuallyPaused = true
        } else {
            // The write didn't take on this phone. Don't fake an "on" tile — hand over the switch.
            openDebuggingSetting(context)
        }
    }

    private fun resume(context: Context) {
        val settings = context.app.settings
        if (settings.pausedWasAccessibility) SecureSettings.setAccessibility(context, true)
        if (settings.pausedWasWireless) SecureSettings.setWirelessDebugging(context, true)
        val usbBack = if (settings.pausedWasUsb) SecureSettings.setUsbDebugging(context, true) else true
        settings.manuallyPaused = false
        if (!usbBack) openDebuggingSetting(context)
        // If Shizuku recorded calls and the pause stopped it, open it for a quick one-tap restart.
        if (settings.pausedUsedShizuku && !Privileged.shizukuRunning()) openShizuku(context)
        settings.pausedUsedShizuku = false
    }

    /** Opens the Shizuku app so the user can start it again after a banking pause stopped it. */
    private fun openShizuku(context: Context) {
        if (!Privileged.shizukuInstalled(context)) return
        val intent = context.packageManager.getLaunchIntentForPackage(Privileged.SHIZUKU_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return
        Notifications(context).alert(R.string.shizuku_restart, R.string.shizuku_restart_help)
        runCatching { context.startActivity(intent) }
    }

    /** Opens Developer options (where the USB-debugging switch lives) and says what to do there. */
    private fun openDebuggingSetting(context: Context) {
        // Always post the tappable guide — its tap reliably opens the screen even if the direct
        // launch below is blocked (strict OEMs block activity starts from a background widget tap).
        Notifications(context).bankManualGuide(R.string.bank_manual, R.string.bank_manual_help)
        val open = { action: String ->
            runCatching {
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        }
        if (!open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) open(Settings.ACTION_SETTINGS)
    }
}

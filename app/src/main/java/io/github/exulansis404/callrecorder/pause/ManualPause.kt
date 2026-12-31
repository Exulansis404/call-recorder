package io.github.exulansis404.callrecorder.pause

import android.content.Context
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.adb.ClearMode
import io.github.exulansis404.callrecorder.adb.Privileged
import io.github.exulansis404.callrecorder.app

/**
 * A pause the user triggers by hand, for example right before opening a banking app. It switches off
 * whatever a banking app would flag — the Accessibility service, and Wireless and USB debugging —
 * and restores only what was on when the user turns the pause back off. Separate from the automatic
 * pause, which does the same thing on its own when a chosen app comes to the front.
 *
 * Every switch is confirmed by reading the value back (see [SecureSettings]), so if a phone quietly
 * refuses to turn USB debugging off, the pause does not pretend it worked — it leaves itself off and
 * tells the user what to do. Runs the shell as a fall-back, so call toggle off the main thread.
 */
object ManualPause {
    fun isPaused(context: Context): Boolean = context.app.settings.manuallyPaused

    /** True if CallShed has any way to switch these settings itself. */
    fun canPause(context: Context): Boolean =
        SecureSettings.canWrite(context) ||
            (Privileged.chosen(context) != ClearMode.ADB &&
                (Privileged.rootAvailable(context) || Privileged.shizukuGranted()))

    fun toggle(context: Context) {
        if (isPaused(context)) resume(context) else pause(context)
    }

    private fun pause(context: Context) {
        val settings = context.app.settings
        // Grab the permission now, while the shell still works, so resume can undo this later.
        SecureSettings.tryGrantSelf(context)
        settings.pausedWasAccessibility = SecureSettings.isAccessibilityOn(context)
        settings.pausedWasWireless = SecureSettings.isWirelessDebuggingOn(context)
        settings.pausedWasUsb = SecureSettings.isUsbDebuggingOn(context)
        SecureSettings.setAccessibility(context, false)
        SecureSettings.setWirelessDebugging(context, false)
        // USB debugging is the one most banking apps check, so switch it off too — and confirm it.
        val usbOff = SecureSettings.setUsbDebugging(context, false)
        if (usbOff) {
            settings.manuallyPaused = true
        } else {
            // The write didn't take on this phone. Don't fake an "on" tile — say what happened.
            Notifications(context).alert(R.string.pause_failed, R.string.pause_failed_help)
        }
    }

    private fun resume(context: Context) {
        val settings = context.app.settings
        if (settings.pausedWasAccessibility) SecureSettings.setAccessibility(context, true)
        if (settings.pausedWasWireless) SecureSettings.setWirelessDebugging(context, true)
        val usbBack = if (settings.pausedWasUsb) SecureSettings.setUsbDebugging(context, true) else true
        settings.manuallyPaused = false
        if (!usbBack) Notifications(context).alert(R.string.resume_failed, R.string.resume_failed_help)
    }
}

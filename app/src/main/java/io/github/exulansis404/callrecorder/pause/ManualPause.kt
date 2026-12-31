package io.github.exulansis404.callrecorder.pause

import android.content.Context
import io.github.exulansis404.callrecorder.app

/**
 * A pause the user triggers by hand, for example right before opening a banking app. It switches off
 * whatever a banking app would flag — the Accessibility service and Wireless debugging — and
 * restores only what was on when the user turns the pause back off. Separate from the automatic
 * pause, which does the same thing on its own when a chosen app comes to the front.
 */
object ManualPause {
    fun isPaused(context: Context): Boolean = context.app.settings.manuallyPaused

    /** True if CallShed can actually switch these settings itself (needs WRITE_SECURE_SETTINGS). */
    fun canPause(context: Context): Boolean = SecureSettings.canWrite(context)

    fun toggle(context: Context) {
        if (isPaused(context)) resume(context) else pause(context)
    }

    private fun pause(context: Context) {
        val settings = context.app.settings
        settings.pausedWasAccessibility = SecureSettings.isAccessibilityOn(context)
        settings.pausedWasWireless = SecureSettings.isWirelessDebuggingOn(context)
        settings.pausedWasUsb = SecureSettings.isUsbDebuggingOn(context)
        if (SecureSettings.canWrite(context)) {
            SecureSettings.setAccessibility(context, false)
            SecureSettings.setWirelessDebugging(context, false)
            // USB debugging is the one most banking apps check, so switch it off too.
            SecureSettings.setUsbDebugging(context, false)
        }
        settings.manuallyPaused = true
    }

    private fun resume(context: Context) {
        val settings = context.app.settings
        if (SecureSettings.canWrite(context)) {
            if (settings.pausedWasAccessibility) SecureSettings.setAccessibility(context, true)
            if (settings.pausedWasWireless) SecureSettings.setWirelessDebugging(context, true)
            if (settings.pausedWasUsb) SecureSettings.setUsbDebugging(context, true)
        }
        settings.manuallyPaused = false
    }
}

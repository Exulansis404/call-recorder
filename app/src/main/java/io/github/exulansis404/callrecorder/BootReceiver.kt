package io.github.exulansis404.callrecorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * After a restart, brings back accessibility-free recording for people using it. Root persists
 * across reboots, so this starts straight away; Shizuku-via-Wireless-debugging needs the user to
 * start Shizuku again first, after which opening CallShed once starts it.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching { CallWatchService.sync(context) }
    }
}

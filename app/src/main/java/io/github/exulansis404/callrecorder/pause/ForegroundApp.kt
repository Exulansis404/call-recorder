package io.github.exulansis404.callrecorder.pause

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/** Which app is in front, read without the accessibility service, which is off while CallShed pauses. */
object ForegroundApp {
    /** "Usage access" has to be allowed by the user in the phone's settings. */
    @Suppress("DEPRECATION") // The replacement needs a newer version than the oldest supported one.
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.checkOpNoThrow("android:get_usage_stats", Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** The package of the app in front just now, or null when it cannot be read. */
    fun current(context: Context): String? {
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - LOOK_BACK_MS, now)
        val event = UsageEvents.Event()
        var front: String? = null
        while (events.getNextEvent(event)) {
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) front = event.packageName
        }
        return front
    }

    private const val LOOK_BACK_MS = 60_000L
}

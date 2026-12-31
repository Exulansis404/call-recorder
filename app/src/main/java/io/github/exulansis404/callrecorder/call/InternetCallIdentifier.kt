package io.github.exulansis404.callrecorder.call

import android.app.Notification
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Direction

/**
 * Works out which messaging app an internet call belongs to. Android does not say, so this looks
 * at the app's call notification first and at the app on the screen second.
 */
class InternetCallIdentifier {

    private class CallNotification(val source: CallSource, val caller: String?, val incoming: Boolean, val time: Long)

    private var notification: CallNotification? = null
    private var visibleApp: CallSource? = null

    fun onEvent(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString() ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                if (packageName != SYSTEM_UI) visibleApp = CallSource.ofPackage(packageName)

            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val source = CallSource.ofPackage(packageName) ?: return
                val posted = event.parcelableData as? Notification ?: return
                if (!isCall(posted)) return
                notification = CallNotification(
                    source = source,
                    caller = posted.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.ifBlank { null },
                    incoming = posted.fullScreenIntent != null,
                    time = SystemClock.elapsedRealtime(),
                )
            }
        }
    }

    /**
     * Feeds from a privileged scan (root/Shizuku) instead of an accessibility event. A dumpsys
     * reader finds the same two things accessibility would: which app is on screen, and the app's
     * ongoing call notification.
     */
    fun setForegroundApp(source: CallSource?) {
        if (source != null) visibleApp = source
    }

    fun postCallNotification(source: CallSource, caller: String?, incoming: Boolean) {
        notification = CallNotification(source, caller?.ifBlank { null }, incoming, SystemClock.elapsedRealtime())
    }

    /** An ongoing call is not always marked as a call, but then it counts the time. */
    private fun isCall(posted: Notification) = posted.category == Notification.CATEGORY_CALL ||
        posted.extras.containsKey(CALL_TYPE) || posted.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)

    /** Fills in the details of [call] that are still missing. Returns whether there was anything new. */
    fun identify(call: Call): Boolean {
        val recent = notification?.takeIf { SystemClock.elapsedRealtime() - it.time < NOTIFICATION_LIFETIME_MS }
        val source = recent?.source ?: visibleApp ?: return false
        val isNew = call.source == null || recent != null && call.source == CallSource.OTHER
        if (isNew) call.source = source
        if (recent == null || call.source != recent.source) return isNew
        val isIncoming = recent.incoming && call.direction != Direction.INCOMING
        if (isIncoming) call.direction = Direction.INCOMING
        val hasCaller = recent.caller != null && call.setCaller(recent.caller)
        return isNew || isIncoming || hasCaller
    }

    fun reset() {
        notification = null
    }

    private companion object {
        /** Notification.EXTRA_CALL_TYPE, which needs Android 12. */
        const val CALL_TYPE = "android.callType"
        const val SYSTEM_UI = "com.android.systemui"
        const val NOTIFICATION_LIFETIME_MS = 90_000L
    }
}

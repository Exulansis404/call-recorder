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
                if (posted.category != Notification.CATEGORY_CALL) return
                notification = CallNotification(
                    source = source,
                    caller = posted.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.ifBlank { null },
                    incoming = posted.fullScreenIntent != null,
                    time = SystemClock.elapsedRealtime(),
                )
            }
        }
    }

    /** Fills in the details of [call]. Returns false if the app is still unknown. */
    fun identify(call: Call): Boolean {
        val recent = notification?.takeIf { SystemClock.elapsedRealtime() - it.time < NOTIFICATION_LIFETIME_MS }
        if (recent != null) {
            call.source = recent.source
            call.name = recent.caller
            if (recent.incoming) call.direction = Direction.INCOMING
        } else {
            call.source = visibleApp
        }
        return call.source != null
    }

    fun onCallEnded() {
        notification = null
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val NOTIFICATION_LIFETIME_MS = 90_000L
    }
}

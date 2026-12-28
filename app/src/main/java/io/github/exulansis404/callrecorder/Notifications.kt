package io.github.exulansis404.callrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.exulansis404.callrecorder.ui.MainActivity

class Notifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS, context.getString(R.string.channel_calls), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    /** Shown during every recording, so it is always clear that one is running. */
    fun recording(startedAt: Long): Notification = builder(CHANNEL_CALLS, R.drawable.ic_notify_record)
        .setContentTitle(context.getString(R.string.recording_call))
        .setWhen(startedAt)
        .setUsesChronometer(true)
        .setOngoing(true)
        .addAction(action(R.string.stop, RecorderService.ACTION_STOP))
        .build()

    /** Offers to record a call that is not recorded automatically. */
    fun offerRecording() = manager.notify(
        ID_OFFER,
        builder(CHANNEL_CALLS, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(R.string.call_not_recorded))
            .addAction(action(R.string.record_now, RecorderService.ACTION_RECORD))
            .build(),
    )

    fun withdrawOffer() = manager.cancel(ID_OFFER)

    fun alert(title: Int, text: Int) = manager.notify(
        ID_ALERT,
        builder(CHANNEL_ALERTS, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(text)))
            .setAutoCancel(true)
            .build(),
    )

    private fun builder(channel: String, icon: Int) = Notification.Builder(context, channel)
        .setSmallIcon(icon)
        .setColor(context.getColor(R.color.record))
        .setContentIntent(
            PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    private fun action(label: Int, action: String): Notification.Action = Notification.Action.Builder(
        null,
        context.getString(label),
        PendingIntent.getService(
            context, 0, Intent(context, RecorderService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        ),
    ).build()

    companion object {
        const val ID_RECORDING = 1
        private const val ID_OFFER = 2
        private const val ID_ALERT = 3
        private const val CHANNEL_CALLS = "calls"
        private const val CHANNEL_ALERTS = "alerts"
    }
}

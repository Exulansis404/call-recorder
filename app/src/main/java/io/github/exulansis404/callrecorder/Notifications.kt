package io.github.exulansis404.callrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import io.github.exulansis404.callrecorder.adb.PairingReceiver
import io.github.exulansis404.callrecorder.notice.NoticeText
import io.github.exulansis404.callrecorder.ui.ClearSoundActivity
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
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SETUP, context.getString(R.string.channel_setup), NotificationManager.IMPORTANCE_HIGH),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, context.getString(R.string.channel_service), NotificationManager.IMPORTANCE_MIN),
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_NOTICE, context.getString(R.string.call_notice), NotificationManager.IMPORTANCE_HIGH)
                .apply { setSound(null, null) },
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

    /** Shown while CallShed is switched off for a banking app. */
    fun paused(): Notification = builder(CHANNEL_CALLS, R.drawable.ic_notify_record)
        .setContentTitle(context.getString(R.string.pause_notification))
        .setContentText(context.getString(R.string.pause_notification_help))
        .setOngoing(true)
        .build()

    fun alert(title: Int, text: Int) = manager.notify(
        ID_ALERT,
        builder(CHANNEL_ALERTS, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(text)))
            .setAutoCancel(true)
            .build(),
    )

    /**
     * For non-privileged phones: a high-priority note that opens Developer options when tapped, so
     * the user can flip USB debugging by hand. Tapping a notification is always allowed to launch
     * an activity, unlike a background widget tap, so this is the reliable way in.
     */
    fun bankManualGuide(title: Int, text: Int) {
        val dev = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val tap = PendingIntent.getActivity(
            context, 0, dev,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            ID_ALERT,
            builder(CHANNEL_SETUP, R.drawable.ic_notify_call)
                .setContentTitle(context.getString(title))
                .setContentText(context.getString(text))
                .setStyle(Notification.BigTextStyle().bigText(context.getString(text)))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Asks the user to read the notice aloud. With [required], recording waits for the answer. */
    fun askToTell(required: Boolean) {
        val words = NoticeText.all(context)
        val help = if (required) context.getString(R.string.notice_tell_required) + "\n" else ""
        showNotice(R.string.notice_tell, help + words) {
            if (required) addAction(action(R.string.notice_told, RecorderService.ACTION_TOLD))
        }
    }

    /** Nobody can see from outside whether an app call was answered, so the user says when. */
    fun askWhenAnswered() = showNotice(R.string.notice_answered, context.getString(R.string.notice_answered_help)) {
        addAction(action(R.string.notice_speak, RecorderService.ACTION_SPEAK))
    }

    private fun showNotice(title: Int, text: String, extra: Notification.Builder.() -> Unit) = manager.notify(
        ID_NOTICE,
        builder(CHANNEL_NOTICE, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setGroup(CHANNEL_NOTICE)
            .apply(extra)
            .build(),
    )

    fun withdrawNotice() = manager.cancel(ID_NOTICE)

    /** Clear sound stopped, usually because the phone was restarted. */
    fun clearSoundOff(help: Int) = manager.notify(
        ID_CLEAR_SOUND_OFF,
        builder(CHANNEL_ALERTS, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(R.string.clear_sound_off))
            .setContentText(context.getString(help))
            .setStyle(Notification.BigTextStyle().bigText(context.getString(help)))
            .setContentIntent(openClearSound())
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build(),
    )

    fun withdrawClearSoundOff() = manager.cancel(ID_CLEAR_SOUND_OFF)

    /** Tapping it opens the app, which offers the update. */
    fun updateAvailable(version: String) = manager.notify(
        ID_UPDATE,
        builder(CHANNEL_ALERTS, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(R.string.update_available))
            .setContentText(context.getString(R.string.update_ready, version))
            .setAutoCancel(true)
            .build(),
    )

    /** True when the user can see and answer the notifications that Clear sound needs for its setup. */
    fun canShowSetup() = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL_SETUP).importance != NotificationManager.IMPORTANCE_NONE

    /**
     * Asks for the pairing code. Android closes the code as soon as its screen is left, so it has to
     * be typed right here.
     */
    fun askForPairingCode(problem: String? = null) {
        // Next to older notifications this one would be folded, and its button hidden.
        manager.cancel(ID_ALERT)
        withdrawClearSoundOff()
        val input = RemoteInput.Builder(PairingReceiver.CODE).setLabel(context.getString(R.string.clear_sound_code_hint)).build()
        val answer = PendingIntent.getBroadcast(
            context, 0, Intent(context, PairingReceiver::class.java),
            // Android writes the typed code into it.
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
        )
        val action = Notification.Action.Builder(null, context.getString(R.string.clear_sound_type_code), answer)
            .addRemoteInput(input).build()
        val help = listOfNotNull(problem, context.getString(R.string.clear_sound_code_help)).joinToString("\n\n")
        showSetup(R.string.clear_sound_code_title, help) { addAction(action).setAutoCancel(false) }
    }

    fun showSetup(title: Int, text: String, extra: Notification.Builder.() -> Unit = {}) = manager.notify(
        ID_SETUP,
        builder(CHANNEL_SETUP, R.drawable.ic_notify_call)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openClearSound())
            // On its own, because Android folds grouped notifications and hides their buttons.
            .setGroup(CHANNEL_SETUP)
            .setAutoCancel(true)
            .apply(extra)
            .build(),
    )

    private fun openClearSound() = PendingIntent.getActivity(
        context, 1, Intent(context, ClearSoundActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun builder(channel: String, icon: Int) = Notification.Builder(context, channel)
        .setSmallIcon(icon)
        .setColor(context.getColor(R.color.record))
        .setContentIntent(
            PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    /** The quiet, ongoing notification that keeps CallWatchService alive between calls. */
    fun watching(): Notification = builder(CHANNEL_SERVICE, R.drawable.ic_notify_record)
        .setContentTitle(context.getString(R.string.watching_on))
        .setOngoing(true)
        .build()

    private fun action(label: Int, action: String): Notification.Action = Notification.Action.Builder(
        null,
        context.getString(label),
        // The buttons must reach whichever host is running the engine.
        PendingIntent.getService(
            context, 0,
            Intent(context, if (CallWatchService.running) CallWatchService::class.java else RecorderService::class.java)
                .setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        ),
    ).build()

    companion object {
        const val ID_RECORDING = 1
        const val ID_PAUSED = 8
        const val ID_WATCHING = 9
        private const val ID_OFFER = 2
        private const val ID_ALERT = 3
        private const val ID_SETUP = 4
        private const val ID_UPDATE = 5
        private const val ID_CLEAR_SOUND_OFF = 6
        private const val ID_NOTICE = 7
        private const val CHANNEL_CALLS = "calls"
        private const val CHANNEL_ALERTS = "alerts"
        private const val CHANNEL_SETUP = "setup"
        private const val CHANNEL_SERVICE = "service"
        private const val CHANNEL_NOTICE = "notice"
    }
}

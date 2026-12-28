package io.github.exulansis404.callrecorder

import android.Manifest.permission.RECORD_AUDIO
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.call.Call
import io.github.exulansis404.callrecorder.call.CallMonitor
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Contacts
import io.github.exulansis404.callrecorder.record.CallRecorder
import io.github.exulansis404.callrecorder.record.SourceTest
import io.github.exulansis404.callrecorder.update.Updater

/**
 * Waits for calls and records them. It has to be an accessibility service, because since Android 10
 * no other kind of app is given sound from the microphone while a call is active.
 */
class RecorderService : AccessibilityService(), CallMonitor.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var notifications: Notifications
    private lateinit var recorder: CallRecorder
    private lateinit var wakeLock: PowerManager.WakeLock
    private var monitor: CallMonitor? = null
    private var clearSoundKeeper: ClearSoundKeeper? = null

    override fun onServiceConnected() {
        notifications = Notifications(this)
        recorder = CallRecorder(this)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callrecorder:recording")
            .apply { setReferenceCounted(false) }
        instance = this
        monitor = CallMonitor(this, this).apply { start() }
        clearSoundKeeper = ClearSoundKeeper(this).apply { start() }
        keepUpToDate()
        state.emit()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        monitor?.onAccessibilityEvent(event)
    }

    override fun onInterrupt() = Unit

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRecording()
            ACTION_RECORD -> recordCurrentCall()
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutDown()
        return false
    }

    override fun onDestroy() {
        shutDown()
        super.onDestroy()
    }

    private fun shutDown() {
        monitor?.stop() ?: return
        monitor = null
        clearSoundKeeper?.stop()
        clearSoundKeeper = null
        instance = null
        state.emit()
    }

    // Calls

    override fun onCallStarted(call: Call) {
        val settings = app.settings
        val source = call.source
        when {
            settings.isSkipped(call.number) -> Unit
            // Until the app is known, record rather than miss the beginning of the call.
            source == null -> if (CallSource.messagingApps.any(settings::autoRecord)) record(call)
            settings.autoRecord(source) -> record(call)
            else -> notifications.offerRecording()
        }
        state.emit()
    }

    override fun onCallChanged(call: Call) {
        val unwanted = app.settings.isSkipped(call.number) || call.source?.let { !app.settings.autoRecord(it) } == true
        if (unwanted && recorder.isRecording && !call.requestedByUser) recorder.stop(keep = false)
        state.emit()
    }

    override fun onCallEnded(call: Call) {
        notifications.withdrawOffer()
        recorder.stop()
        keepUpToDate()
        state.emit()
    }

    // Recording

    /** When the recording in progress began, or null. */
    val recordingSince: Long?
        get() = currentStart.takeIf { recorder.isRecording }

    val hasCall: Boolean
        get() = monitor?.current != null

    private var currentStart = 0L

    fun recordCurrentCall() {
        val call = monitor?.current ?: return
        call.requestedByUser = true
        notifications.withdrawOffer()
        record(call)
        state.emit()
    }

    fun stopRecording() {
        recorder.stop()
        state.emit()
    }

    fun testSources(onProgress: (List<SourceTest.Result>, finished: Boolean) -> Unit): Boolean {
        if (!recorder.isRecording) recordCurrentCall()
        return recorder.testSources(onProgress)
    }

    private fun record(call: Call) {
        if (recorder.isRecording) return
        if (!app.account.mayRecord) {
            notifications.alert(R.string.call_not_recorded, R.string.account_needed)
            app.account.refreshIfOlderThan(0)
            return
        }
        if (checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) {
            notifications.alert(R.string.call_not_recorded, R.string.microphone_permission_missing)
            return
        }
        currentStart = System.currentTimeMillis()
        enterForeground()
        val started = recorder.start(call) { id, saved, silent -> onRecordingFinished(call, id, saved, silent) }
        if (!started) {
            leaveForeground()
            notifications.alert(R.string.call_not_recorded, R.string.microphone_unavailable)
        } else if (app.settings.speakerReminder) {
            Toast.makeText(this, R.string.speaker_reminder_toast, Toast.LENGTH_LONG).show()
        }
    }

    private fun onRecordingFinished(call: Call, id: Long, saved: Boolean, silent: Boolean) {
        if (!recorder.isRecording) leaveForeground()
        if (saved) {
            saveDetails(call, id)
            // The call log is written shortly after the call has ended.
            if (call.isPhone && call.number == null) handler.postDelayed({ findNumber(call, id) }, CALL_LOG_DELAY_MS)
            if (silent) notifications.alert(R.string.recording_silent, R.string.recording_silent_help)
            app.store.deleteOlderThan(app.settings.autoDeleteDays)
        }
        state.emit()
    }

    private fun findNumber(call: Call, id: Long) {
        call.number = Contacts.lastNumberSince(this, call.startedAt - CALL_LOG_WINDOW_MS) ?: return
        if (app.settings.isSkipped(call.number) && !call.requestedByUser) app.store.delete(id) else saveDetails(call, id)
    }

    private fun saveDetails(call: Call, id: Long) {
        val name = call.name ?: Contacts.nameOf(this, call.number)
        app.store.setCall(id, call.source ?: CallSource.OTHER, call.direction, call.number, name)
    }

    /** Keeps the microphone available while the screen is off. */
    private fun enterForeground() {
        val notification = notifications.recording(currentStart)
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(
                    Notifications.ID_RECORDING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(Notifications.ID_RECORDING, notification)
            }
        } catch (e: RuntimeException) {
            Log.w("CallRecorder", "Recording without a foreground service", e)
        }
        wakeLock.acquire(MAX_CALL_MS)
    }

    private fun leaveForeground() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        wakeLock.release()
    }

    /** Runs after every call, because the app itself may not be opened for weeks. */
    private fun keepUpToDate() {
        app.account.refreshIfOlderThan(REFRESH_ACCOUNT_MS)
        Updater.check(CHECK_UPDATE_MS) {
            val update = Updater.available
            if (update != null && update.code > app.settings.announcedUpdate) {
                app.settings.announcedUpdate = update.code
                notifications.updateAvailable(update.name)
            }
        }
    }

    companion object {
        const val ACTION_STOP = "stop"
        const val ACTION_RECORD = "record"

        private const val CALL_LOG_DELAY_MS = 2_000L
        private const val CALL_LOG_WINDOW_MS = 90_000L
        private const val CHECK_UPDATE_MS = 12 * 60 * 60 * 1000L
        private const val REFRESH_ACCOUNT_MS = 12 * 60 * 60 * 1000L
        private const val MAX_CALL_MS = 6 * 60 * 60 * 1000L

        /** The running service, or null while it is turned off. */
        var instance: RecorderService? = null
            private set

        /** Fires when the service, the current call or the recording changes. */
        val state = Signal()
    }
}

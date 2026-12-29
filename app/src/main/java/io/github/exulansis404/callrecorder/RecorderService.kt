package io.github.exulansis404.callrecorder

import android.Manifest.permission.RECORD_AUDIO
import android.accessibilityservice.AccessibilityService
import android.content.Context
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
import io.github.exulansis404.callrecorder.adb.ClearSoundSetup
import io.github.exulansis404.callrecorder.call.Call
import io.github.exulansis404.callrecorder.call.CallMonitor
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Contacts
import io.github.exulansis404.callrecorder.data.Direction
import io.github.exulansis404.callrecorder.notice.CountryRules
import io.github.exulansis404.callrecorder.notice.NoticeSpeaker
import io.github.exulansis404.callrecorder.notice.NoticeVoice
import io.github.exulansis404.callrecorder.pause.PauseService
import io.github.exulansis404.callrecorder.pause.SecureSettings
import io.github.exulansis404.callrecorder.notice.Rule
import io.github.exulansis404.callrecorder.record.CallRecorder
import io.github.exulansis404.callrecorder.record.SourceTest
import io.github.exulansis404.callrecorder.ui.CodePad
import io.github.exulansis404.callrecorder.ui.Languages
import io.github.exulansis404.callrecorder.ui.RecordPrompt
import io.github.exulansis404.callrecorder.update.Updater
import kotlin.math.abs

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
    private lateinit var voice: NoticeVoice

    /** For the setup of Clear sound. */
    val codePad by lazy { CodePad(this) { ClearSoundSetup.answer(this, it) } }

    private val prompt by lazy { RecordPrompt(this, ::onPromptAnswered) }

    /** The notice that is being spoken, or waits for the other person to answer. */
    private var speaker: NoticeSpeaker? = null

    /** The call whose other person has been told about the recording. */
    private var toldCall: Call? = null

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onServiceConnected() {
        notifications = Notifications(this)
        recorder = CallRecorder(this) { call, caller ->
            if (call.setCaller(caller)) onCallChanged(call)
        }
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callrecorder:recording")
            .apply { setReferenceCounted(false) }
        voice = NoticeVoice(this)
        instance = this
        monitor = CallMonitor(this, this).apply { start() }
        clearSoundKeeper = ClearSoundKeeper(this).apply { start() }
        keepUpToDate()
        state.emit()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (pauseForAppInFront(event)) return
        monitor?.onAccessibilityEvent(event)
    }

    /** Switches CallShed off while a chosen app, usually a banking app, is in front. */
    private fun pauseForAppInFront(event: AccessibilityEvent): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || PauseService.started) return false
        val settings = app.settings
        val packageName = event.packageName?.toString()
        if (!settings.pauseForApps || packageName == null || packageName !in settings.pauseApps) return false
        if (!SecureSettings.canWrite(this)) return false
        val wirelessWasOn = SecureSettings.isWirelessDebuggingOn(this)
        PauseService.start(this, wirelessWasOn)
        // Switch off right here, in this event, so a banking app sees it gone the very first time it
        // is opened, instead of only after the service has had time to start.
        SecureSettings.setWirelessDebugging(this, false)
        SecureSettings.setAccessibility(this, false)
        return true
    }

    override fun onInterrupt() = Unit

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRecording()
            ACTION_RECORD -> recordCurrentCall()
            ACTION_TOLD -> monitor?.current?.let(::onTold)
            ACTION_SPEAK -> monitor?.current?.let { tell(it, answered = true) }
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
        codePad.close()
        closePrompt()
        instance = null
        state.emit()
    }

    // Calls

    override fun onCallStarted(call: Call) {
        val settings = app.settings
        val source = call.source
        when {
            !settings.callRecording || CountryRules.here(this) == Rule.OFF -> Unit
            settings.isSkipped(call.number) -> Unit
            // Until the app is known, record rather than miss the beginning of the call.
            source == null -> if (CallSource.messagingApps.any(settings::autoRecord)) begin(call)
            settings.autoRecord(source) -> begin(call)
            else -> notifications.offerRecording()
        }
        state.emit()
    }

    override fun onCallChanged(call: Call) {
        val unwanted = app.settings.isSkipped(call.number) || call.source?.let { !app.settings.autoRecord(it) } == true
        when {
            unwanted && !call.requestedByUser -> {
                stopTelling()
                closePrompt()
                if (recorder.isRecording) recorder.stop(keep = false)
            }
            prompt.isOpen -> prompt.ask(describe(call))
            // The number of the other person has just shown which country they are in.
            recorder.isRecording && toldCall !== call && ruleFor(call) != Rule.FREE -> {
                recorder.stop(keep = false)
                record(call)
            }
        }
        state.emit()
    }

    override fun onCallEnded(call: Call) {
        closePrompt()
        stopTelling()
        toldCall = null
        recorder.stop()
        keepUpToDate()
        state.emit()
    }

    private fun begin(call: Call) {
        if (!app.settings.askFirst) return record(call)
        prompt.ask(describe(call))
        // Stays available after the prompt is gone.
        notifications.offerRecording()
        handler.postDelayed(hidePrompt, PROMPT_MS)
    }

    private val hidePrompt = Runnable { prompt.close() }

    private fun closePrompt() {
        handler.removeCallbacks(hidePrompt)
        prompt.close()
        notifications.withdrawOffer()
    }

    private fun onPromptAnswered(record: Boolean) = if (record) recordCurrentCall() else closePrompt()

    /** Who the call is with, as far as it is known. */
    private fun describe(call: Call) = listOfNotNull(
        call.name ?: Contacts.nameOf(this, call.number) ?: call.number,
        call.source?.let { getString(it.label) },
    ).joinToString(" · ")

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
        closePrompt()
        record(call)
        state.emit()
    }

    fun stopRecording() {
        stopTelling()
        recorder.stop()
        state.emit()
    }

    fun testSources(onProgress: (List<SourceTest.Result>, finished: Boolean) -> Unit): Boolean {
        if (!recorder.isRecording) recordCurrentCall()
        return recorder.testSources(onProgress)
    }

    private fun record(call: Call) {
        if (recorder.isRecording) return
        val rule = ruleFor(call)
        if (!app.settings.agreed) {
            notifications.alert(R.string.call_not_recorded, R.string.terms_needed)
            return
        }
        if (rule == Rule.OFF) {
            notifications.alert(R.string.call_not_recorded, R.string.country_off_call)
            return
        }
        if (!app.account.mayRecord) {
            notifications.alert(R.string.call_not_recorded, R.string.account_needed)
            app.account.refreshIfOlderThan(0)
            return
        }
        if (checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) {
            notifications.alert(R.string.call_not_recorded, R.string.microphone_permission_missing)
            return
        }
        if (toldCall !== call && (rule == Rule.NOTICE || app.settings.callNotice)) {
            tell(call)
            // Where the notice is required, it comes before the recording.
            if (rule == Rule.NOTICE) return
        }
        startRecording(call)
    }

    private fun startRecording(call: Call) {
        if (recorder.isRecording) return
        currentStart = System.currentTimeMillis()
        enterForeground()
        val started = recorder.start(call) { id, result, silent -> onRecordingFinished(call, id, result, silent) }
        if (!started) {
            leaveForeground()
            notifications.alert(R.string.call_not_recorded, R.string.microphone_unavailable)
        } else if (app.settings.speakerReminder) {
            Toast.makeText(this, R.string.speaker_reminder_toast, Toast.LENGTH_LONG).show()
        }
    }

    // Telling the other person

    private fun ruleFor(call: Call) = CountryRules.forCall(this, call.number)

    /** Makes the spoken notice ready for the next call. */
    fun prepareNotice() {
        val rule = CountryRules.here(this)
        val needed = rule == Rule.NOTICE || rule == Rule.FREE && app.settings.callNotice
        if (needed && NoticeSpeaker.isAvailable(this)) voice.prepare()
    }

    /** Speaks the notice into the call, or asks the user to read it aloud. */
    private fun tell(call: Call, answered: Boolean = !call.isPhone && call.direction == Direction.INCOMING) {
        if (speaker != null) return
        val sound = if (NoticeSpeaker.isAvailable(this)) voice.sound() else null
        if (sound == null) {
            prepareNotice()
            askToTell(call)
            return
        }
        notifications.withdrawNotice()
        speaker = NoticeSpeaker(this, sound).also {
            it.speak(answered) { result ->
                speaker = null
                when (result) {
                    NoticeSpeaker.Result.STARTED -> {
                        onTold(call)
                        recorder.addNotice(sound)
                    }
                    NoticeSpeaker.Result.NOT_ANSWERED -> notifications.askWhenAnswered()
                    NoticeSpeaker.Result.FAILED -> askToTell(call)
                }
            }
        }
    }

    private fun askToTell(call: Call) = notifications.askToTell(required = ruleFor(call) == Rule.NOTICE)

    private fun onTold(call: Call) {
        toldCall = call
        notifications.withdrawNotice()
        startRecording(call)
        state.emit()
    }

    private fun stopTelling() {
        speaker?.cancel()
        speaker = null
        notifications.withdrawNotice()
    }

    private fun onRecordingFinished(call: Call, id: Long, result: CallRecorder.Result, silent: Boolean) {
        if (!recorder.isRecording) leaveForeground()
        if (result == CallRecorder.Result.EMPTY) tellNotSaved()
        if (result == CallRecorder.Result.SAVED) {
            saveDetails(call, id)
            // The call log is written shortly after the call has ended.
            if (call.isPhone) handler.postDelayed({ checkCallLog(call, id) }, CALL_LOG_DELAY_MS)
            if (silent) notifications.alert(R.string.recording_silent, R.string.recording_silent_help)
            app.store.deleteOlderThan(app.settings.autoDeleteDays)
        }
        state.emit()
    }

    private fun tellNotSaved() = Toast.makeText(this, R.string.skip_empty_done, Toast.LENGTH_LONG).show()

    private fun checkCallLog(call: Call, id: Long, retry: Boolean = true) {
        val logged = Contacts.lastCallSince(this, call.startedAt - CALL_LOG_WINDOW_MS)
        // A call only matches when both began at about the same time, not an older one nearby.
        val match = logged?.takeIf { abs(it.startedAt - call.startedAt) < CALL_LOG_SAME_MS }
        // Every real phone call is written to the call log. One that is missing never happened, so
        // it is a phantom that some phones report when an app call ends. The log is given a moment.
        if (match == null && Contacts.canReadCallLog(this) && !call.requestedByUser) {
            if (retry) {
                handler.postDelayed({ checkCallLog(call, id, retry = false) }, CALL_LOG_RETRY_MS)
            } else if ((app.store.find(id)?.durationMs ?: 0L) <= PHANTOM_MAX_MS) {
                app.store.delete(id)
            }
            return
        }
        if (match == null) return
        if (app.settings.skipEmpty && !match.answered && call.direction != Direction.INCOMING) {
            app.store.delete(id)
            tellNotSaved()
            return
        }
        if (call.number != null) return
        call.number = match.number ?: return
        val unwanted = app.settings.isSkipped(call.number) && !call.requestedByUser
        if (unwanted || ruleFor(call) == Rule.OFF) app.store.delete(id) else saveDetails(call, id)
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
        prepareNotice()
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
        const val ACTION_TOLD = "told"
        const val ACTION_SPEAK = "speak"

        private const val CALL_LOG_DELAY_MS = 2_000L
        private const val CALL_LOG_WINDOW_MS = 90_000L
        private const val CALL_LOG_SAME_MS = 10_000L
        private const val CALL_LOG_RETRY_MS = 5_000L

        /** A phone call missing from the call log is deleted only up to this length, to be safe. */
        private const val PHANTOM_MAX_MS = 20_000L
        private const val PROMPT_MS = 30_000L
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

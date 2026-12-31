package io.github.exulansis404.callrecorder

import android.Manifest.permission.RECORD_AUDIO
import android.app.Service
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import io.github.exulansis404.callrecorder.call.Call
import io.github.exulansis404.callrecorder.call.CallMonitor
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Contacts
import io.github.exulansis404.callrecorder.notice.CountryRules
import io.github.exulansis404.callrecorder.data.Direction
import io.github.exulansis404.callrecorder.notice.Rule
import io.github.exulansis404.callrecorder.record.CallRecorder
import io.github.exulansis404.callrecorder.notice.NoticeSpeaker
import io.github.exulansis404.callrecorder.notice.NoticeVoice
import io.github.exulansis404.callrecorder.record.SourceTest
import io.github.exulansis404.callrecorder.ui.RecordPrompt
import io.github.exulansis404.callrecorder.update.Updater
import kotlin.math.abs

/**
 * The whole life of a call: noticing it, deciding whether to record, telling the other person, and
 * saving the recording. It is hosted either by the accessibility service or, for people using root
 * or Shizuku, by a plain foreground service — so recording can work without accessibility.
 */
class CallEngine(private val service: Service) : CallMonitor.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private val notifications = Notifications(service)
    private val voice = NoticeVoice(service)
    private val recorder = CallRecorder(service) { call, caller ->
        if (call.setCaller(caller)) onCallChanged(call)
    }
    private val wakeLock = service.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "callrecorder:recording")
        .apply { setReferenceCounted(false) }

    private var monitor: CallMonitor? = null
    private var speaker: NoticeSpeaker? = null
    private var toldCall: Call? = null
    private var currentStart = 0L

    /** An accessibility host sets this to show the on-screen prompt; without it, a notification asks. */
    var prompt: RecordPrompt? = null

    val currentCall: Call? get() = monitor?.current
    val hasCall: Boolean get() = monitor?.current != null
    val recordingSince: Long? get() = currentStart.takeIf { recorder.isRecording }

    fun start() {
        monitor = CallMonitor(service, this).apply { start() }
        active = this
        keepUpToDate()
        state.emit()
    }

    fun stop() {
        monitor?.stop() ?: return
        monitor = null
        stopTelling()
        closePrompt()
        if (active === this) active = null
        state.emit()
    }

    /** Lets the accessibility host feed events that help identify which app a call belongs to. */
    fun onAccessibilityEvent(event: AccessibilityEvent) {
        monitor?.onAccessibilityEvent(event)
    }

    /** For a non-accessibility host (root/Shizuku) to drive identification itself. */
    val callMonitor: CallMonitor? get() = monitor

    // ---- Listener ------------------------------------------------------------

    override fun onCallStarted(call: Call) {
        val settings = service.app.settings
        val source = call.source
        when {
            !settings.callRecording || CountryRules.here(service) == Rule.OFF -> Unit
            settings.isSkipped(call.number) -> Unit
            source == null -> if (CallSource.messagingApps.any(settings::autoRecord)) begin(call)
            settings.autoRecord(source) -> begin(call)
            else -> notifications.offerRecording()
        }
        state.emit()
    }

    override fun onCallChanged(call: Call) {
        val unwanted = service.app.settings.isSkipped(call.number) || call.source?.let { !service.app.settings.autoRecord(it) } == true
        when {
            unwanted && !call.requestedByUser -> {
                stopTelling()
                closePrompt()
                if (recorder.isRecording) recorder.stop(keep = false)
            }
            prompt?.isOpen == true -> prompt?.ask(describe(call))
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
        if (!service.app.settings.askFirst) return record(call)
        prompt?.let {
            it.ask(describe(call))
            handler.postDelayed(hidePrompt, PROMPT_MS)
        }
        // Stays available after the prompt is gone, and is the only ask without accessibility.
        notifications.offerRecording()
    }

    private val hidePrompt = Runnable { prompt?.close() }

    private fun closePrompt() {
        handler.removeCallbacks(hidePrompt)
        prompt?.close()
        notifications.withdrawOffer()
    }

    fun onPromptAnswered(record: Boolean) = if (record) recordCurrentCall() else closePrompt()

    private fun describe(call: Call) = listOfNotNull(
        call.name ?: Contacts.nameOf(service, call.number) ?: call.number,
        call.source?.let { service.getString(it.label) },
    ).joinToString(" · ")

    // ---- Actions from the UI and notifications -------------------------------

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

    fun told() = monitor?.current?.let(::onTold)
    fun speakNotice() = monitor?.current?.let { tell(it, answered = true) }

    fun testSources(onProgress: (List<SourceTest.Result>, finished: Boolean) -> Unit): Boolean {
        if (!recorder.isRecording) recordCurrentCall()
        return recorder.testSources(onProgress)
    }

    // ---- Recording -----------------------------------------------------------

    private fun record(call: Call) {
        if (recorder.isRecording) return
        val rule = ruleFor(call)
        if (!service.app.settings.agreed) {
            notifications.alert(R.string.call_not_recorded, R.string.terms_needed)
            return
        }
        if (rule == Rule.OFF) {
            notifications.alert(R.string.call_not_recorded, R.string.country_off_call)
            return
        }
        if (!service.app.account.mayRecord) {
            notifications.alert(R.string.call_not_recorded, R.string.account_needed)
            service.app.account.refreshIfOlderThan(0)
            return
        }
        if (service.checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) {
            notifications.alert(R.string.call_not_recorded, R.string.microphone_permission_missing)
            return
        }
        if (toldCall !== call && (rule == Rule.NOTICE || service.app.settings.callNotice)) {
            tell(call)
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
        } else if (service.app.settings.speakerReminder) {
            Toast.makeText(service, R.string.speaker_reminder_toast, Toast.LENGTH_LONG).show()
        }
    }

    // ---- Telling the other person --------------------------------------------

    private fun ruleFor(call: Call) = CountryRules.forCall(service, call.number)

    fun prepareNotice() {
        val rule = CountryRules.here(service)
        val needed = rule == Rule.NOTICE || rule == Rule.FREE && service.app.settings.callNotice
        if (needed && NoticeSpeaker.isAvailable(service)) voice.prepare()
    }

    private fun tell(call: Call, answered: Boolean = !call.isPhone && call.direction == Direction.INCOMING) {
        if (speaker != null) return
        val sound = if (NoticeSpeaker.isAvailable(service)) voice.sound() else null
        if (sound == null) {
            prepareNotice()
            askToTell(call)
            return
        }
        notifications.withdrawNotice()
        speaker = NoticeSpeaker(service, sound).also {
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
            if (call.isPhone) handler.postDelayed({ checkCallLog(call, id) }, CALL_LOG_DELAY_MS)
            if (silent) notifications.alert(R.string.recording_silent, R.string.recording_silent_help)
            service.app.store.deleteOlderThan(service.app.settings.autoDeleteDays)
        }
        state.emit()
    }

    private fun tellNotSaved() = Toast.makeText(service, R.string.skip_empty_done, Toast.LENGTH_LONG).show()

    private fun checkCallLog(call: Call, id: Long, retry: Boolean = true) {
        val logged = Contacts.lastCallSince(service, call.startedAt - CALL_LOG_WINDOW_MS)
        val match = logged?.takeIf { abs(it.startedAt - call.startedAt) < CALL_LOG_SAME_MS }
        if (match == null && Contacts.canReadCallLog(service) && !call.requestedByUser) {
            if (retry) {
                handler.postDelayed({ checkCallLog(call, id, retry = false) }, CALL_LOG_RETRY_MS)
            } else if ((service.app.store.find(id)?.durationMs ?: 0L) <= PHANTOM_MAX_MS) {
                service.app.store.delete(id)
            }
            return
        }
        if (match == null) return
        if (service.app.settings.skipEmpty && !match.answered && call.direction != Direction.INCOMING) {
            service.app.store.delete(id)
            tellNotSaved()
            return
        }
        if (call.number != null) return
        call.number = match.number ?: return
        val unwanted = service.app.settings.isSkipped(call.number) && !call.requestedByUser
        if (unwanted || ruleFor(call) == Rule.OFF) service.app.store.delete(id) else saveDetails(call, id)
    }

    private fun saveDetails(call: Call, id: Long) {
        val name = call.name ?: Contacts.nameOf(service, call.number)
        service.app.store.setCall(id, call.source ?: CallSource.OTHER, call.direction, call.number, name)
    }

    private fun enterForeground() {
        val notification = notifications.recording(currentStart)
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                service.startForeground(
                    Notifications.ID_RECORDING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                service.startForeground(Notifications.ID_RECORDING, notification)
            }
        } catch (e: RuntimeException) {
            Log.w("CallRecorder", "Recording without a foreground service", e)
        }
        wakeLock.acquire(MAX_CALL_MS)
    }

    private fun leaveForeground() {
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun keepUpToDate() {
        prepareNotice()
        service.app.account.refreshIfOlderThan(REFRESH_ACCOUNT_MS)
        Updater.check(CHECK_UPDATE_MS) {
            val update = Updater.available
            if (update != null && update.code > service.app.settings.announcedUpdate) {
                service.app.settings.announcedUpdate = update.code
                notifications.updateAvailable(update.name)
            }
        }
    }

    companion object {
        /** The engine that is running now, whichever service hosts it, or null. */
        var active: CallEngine? = null
            private set

        /** Fires when the service, the current call or the recording changes. */
        val state = Signal()

        private const val CALL_LOG_DELAY_MS = 2_000L
        private const val CALL_LOG_WINDOW_MS = 90_000L
        private const val CALL_LOG_SAME_MS = 10_000L
        private const val CALL_LOG_RETRY_MS = 5_000L
        private const val PHANTOM_MAX_MS = 20_000L
        private const val PROMPT_MS = 30_000L
        private const val CHECK_UPDATE_MS = 12 * 60 * 60 * 1000L
        private const val REFRESH_ACCOUNT_MS = 12 * 60 * 60 * 1000L
        private const val MAX_CALL_MS = 6 * 60 * 60 * 1000L
    }
}

package io.github.exulansis404.callrecorder

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.adb.ClearSoundSetup
import io.github.exulansis404.callrecorder.pause.PauseService
import io.github.exulansis404.callrecorder.pause.SecureSettings
import io.github.exulansis404.callrecorder.ui.CodePad
import io.github.exulansis404.callrecorder.ui.Languages
import io.github.exulansis404.callrecorder.ui.RecordPrompt

/**
 * The default host for recording: an accessibility service. Since Android 10 only an accessibility
 * service is reliably given microphone sound while a call is active, so this is how most people
 * record. The call logic itself lives in [CallEngine]; this class just feeds it the accessibility
 * events that name the app on screen, hosts the on-screen prompt and pairing pad, and switches
 * CallShed off while a banking app is in front. People on root or Shizuku can instead use
 * [CallWatchService], which needs no accessibility.
 */
class RecorderService : AccessibilityService() {
    private var engine: CallEngine? = null
    private var clearSoundKeeper: ClearSoundKeeper? = null

    /** For the setup of Clear sound. */
    val codePad by lazy { CodePad(this) { ClearSoundSetup.answer(this, it) } }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onServiceConnected() {
        // Only one host at a time: if accessibility is on, it wins over the watch service.
        CallWatchService.stop(this)
        instance = this
        val engine = CallEngine(this)
        engine.prompt = RecordPrompt(this) { engine.onPromptAnswered(it) }
        engine.start()
        this.engine = engine
        clearSoundKeeper = ClearSoundKeeper(this).apply { start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (pauseForAppInFront(event)) return
        engine?.onAccessibilityEvent(event)
    }

    /** Switches CallShed off while a chosen app, usually a banking app, is in front. */
    private fun pauseForAppInFront(event: AccessibilityEvent): Boolean {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || PauseService.started) return false
        val settings = app.settings
        val packageName = event.packageName?.toString()
        if (!settings.pauseForApps || packageName == null || packageName !in settings.pauseApps) return false
        if (!SecureSettings.canWrite(this)) return false
        val wirelessWasOn = SecureSettings.isWirelessDebuggingOn(this)
        val usbWasOn = SecureSettings.isUsbDebuggingOn(this)
        PauseService.start(this, wirelessWasOn, usbWasOn)
        // Switch off right here, in this event, so a banking app sees it gone the very first time it
        // is opened, instead of only after the service has had time to start. USB debugging is the
        // flag banking apps most often check, so it goes off too.
        SecureSettings.setWirelessDebugging(this, false)
        SecureSettings.setUsbDebugging(this, false)
        SecureSettings.setAccessibility(this, false)
        return true
    }

    override fun onInterrupt() = Unit

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> engine?.stopRecording()
            ACTION_RECORD -> engine?.recordCurrentCall()
            ACTION_TOLD -> engine?.told()
            ACTION_SPEAK -> engine?.speakNotice()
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
        engine?.stop() ?: return
        engine = null
        clearSoundKeeper?.stop()
        clearSoundKeeper = null
        codePad.close()
        instance = null
        // If the user turned accessibility off but wants accessibility-free, take over now.
        runCatching { CallWatchService.sync(this) }
    }

    companion object {
        const val ACTION_STOP = "stop"
        const val ACTION_RECORD = "record"
        const val ACTION_TOLD = "told"
        const val ACTION_SPEAK = "speak"

        /** The running accessibility service, or null. Used for the pairing pad and pause feature. */
        var instance: RecorderService? = null
            private set
    }
}

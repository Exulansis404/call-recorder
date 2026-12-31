package io.github.exulansis404.callrecorder.call

import android.Manifest.permission.READ_PHONE_STATE
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityEvent
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Direction

/** Notices when phone calls and internet calls start, change and end. Main thread only. */
@SuppressLint("MissingPermission") // Checked in askTelecom.
class CallMonitor(private val context: Context, private val listener: Listener) {

    interface Listener {
        fun onCallStarted(call: Call)
        fun onCallChanged(call: Call)
        fun onCallEnded(call: Call)
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val telecom = context.getSystemService(TelecomManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val identifier = InternetCallIdentifier()

    private var phoneState = TelephonyManager.EXTRA_STATE_IDLE
    private var phoneDirection = Direction.OUTGOING
    private var lastNumber: String? = null

    var current: Call? = null
        private set

    private val startCheck = Runnable { if (current == null && callKind() == Kind.INTERNET) begin(Call(isPhone = false)) }
    private val endCheck = Runnable { if (current != null && callKind() == null) end() }

    /** Before Android 12 nothing announces that the audio mode has changed back after a call. */
    private val poll = object : Runnable {
        override fun run() {
            if (current == null) return
            handler.postDelayed(this, POLL_INTERVAL_MS)
            evaluate()
        }
    }

    private val identifyDeadline = Runnable {
        current?.takeIf { it.source == null }?.let {
            it.source = CallSource.OTHER
            listener.onCallChanged(it)
        }
    }

    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onPhoneState(intent)
    }

    // Playback changes accompany every change of the audio mode, also before Android 12.
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = evaluate()
    }

    private val modeListener: Any? =
        if (Build.VERSION.SDK_INT >= 31) AudioManager.OnModeChangedListener { evaluate() } else null

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // Only the system can send this broadcast.
    fun start() {
        val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(phoneReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(phoneReceiver, filter)
        }
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        if (Build.VERSION.SDK_INT >= 31) {
            audio.addOnModeChangedListener(context.mainExecutor, modeListener as AudioManager.OnModeChangedListener)
        }
        if (askTelecom { it.isInManagedCall }) {
            // The call began before this service did, so nobody saw which side started it.
            phoneState = TelephonyManager.EXTRA_STATE_OFFHOOK
            phoneDirection = Direction.UNKNOWN
        }
        evaluate()
    }

    fun stop() {
        context.unregisterReceiver(phoneReceiver)
        audio.unregisterAudioPlaybackCallback(playbackCallback)
        if (Build.VERSION.SDK_INT >= 31) {
            audio.removeOnModeChangedListener(modeListener as AudioManager.OnModeChangedListener)
        }
        handler.removeCallbacksAndMessages(null)
        if (current != null) end()
    }

    fun onAccessibilityEvent(event: AccessibilityEvent) {
        identifier.onEvent(event)
        val call = current ?: return
        if (!call.isPhone && identifier.identify(call)) {
            if (call.source != null) handler.removeCallbacks(identifyDeadline)
            listener.onCallChanged(call)
        }
    }

    /**
     * For a host without accessibility (root/Shizuku): push what a privileged dumpsys scan found,
     * then re-identify the current call just as an accessibility event would.
     */
    fun onPrivilegedScan(foreground: CallSource?, notifSource: CallSource?, caller: String?, incoming: Boolean) {
        identifier.setForegroundApp(foreground)
        if (notifSource != null) identifier.postCallNotification(notifSource, caller, incoming)
        val call = current ?: return
        if (!call.isPhone && identifier.identify(call)) {
            if (call.source != null) handler.removeCallbacks(identifyDeadline)
            listener.onCallChanged(call)
        }
    }

    /** Android sends this twice per change, and only one of the two contains the number. */
    @Suppress("DEPRECATION") // The only way to get the number without being the default phone app.
    private fun onPhoneState(intent: Intent) {
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.ifBlank { null }
        val call = current?.takeIf { it.isPhone }
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> if (call == null) {
                phoneDirection = Direction.INCOMING
                lastNumber = number ?: lastNumber
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                lastNumber = number ?: lastNumber
                if (call != null && call.number == null && number != null) {
                    call.number = number
                    listener.onCallChanged(call)
                }
            }
        }
        // A second call that rings during a call does not end the first one.
        if (state != TelephonyManager.EXTRA_STATE_RINGING || call == null) phoneState = state
        evaluate()
        if (state == TelephonyManager.EXTRA_STATE_IDLE) {
            phoneDirection = Direction.OUTGOING
            lastNumber = null
        }
    }

    private fun evaluate() {
        val call = current
        val kind = callKind()
        when {
            kind == null -> if (call != null) schedule(endCheck, END_DELAY_MS)
            call == null && kind == Kind.PHONE -> beginPhoneCall()
            call == null -> schedule(startCheck, START_DELAY_MS)
            // A phone call replaced an internet call, or the other way round.
            call.isPhone != (kind == Kind.PHONE) -> {
                end()
                evaluate()
            }
            else -> handler.removeCallbacks(endCheck)
        }
    }

    private fun schedule(check: Runnable, delayMs: Long) {
        if (!hasPending(check)) handler.postDelayed(check, delayMs)
    }

    private fun hasPending(check: Runnable) = Build.VERSION.SDK_INT >= 29 && handler.hasCallbacks(check)

    private fun beginPhoneCall() = begin(
        Call(isPhone = true).apply {
            direction = phoneDirection
            number = lastNumber
        },
    )

    private fun begin(call: Call) {
        handler.removeCallbacks(startCheck)
        current = call
        if (!call.isPhone) {
            identifier.identify(call)
            if (call.source == null) handler.postDelayed(identifyDeadline, IDENTIFY_LIMIT_MS)
        }
        if (Build.VERSION.SDK_INT < 31) handler.postDelayed(poll, POLL_INTERVAL_MS)
        listener.onCallStarted(call)
    }

    private fun end() {
        val call = current ?: return
        current = null
        handler.removeCallbacks(endCheck)
        handler.removeCallbacks(identifyDeadline)
        handler.removeCallbacks(poll)
        if (!call.isPhone) identifier.reset()
        listener.onCallEnded(call)
    }

    private enum class Kind { PHONE, INTERNET }

    private fun callKind(): Kind? {
        val offHook = if (canSeePhoneState()) {
            phoneState == TelephonyManager.EXTRA_STATE_OFFHOOK
        } else {
            audio.mode == AudioManager.MODE_IN_CALL
        }
        return when {
            offHook && !isAppCall() -> Kind.PHONE
            // Before Android 10 only one app can use the microphone, and that has to be the caller.
            Build.VERSION.SDK_INT < 29 -> null
            offHook || audio.mode == AudioManager.MODE_IN_COMMUNICATION -> Kind.INTERNET
            else -> null
        }
    }

    /** Some messaging apps register their calls with Android, which then look like phone calls. */
    private fun isAppCall() = askTelecom { it.isInCall && !it.isInManagedCall }

    /** Just after the permission was granted, Android can still refuse for a moment. */
    private inline fun askTelecom(question: (TelecomManager) -> Boolean) = try {
        canSeePhoneState() && question(telecom)
    } catch (_: SecurityException) {
        false
    }

    private fun canSeePhoneState() = context.checkSelfPermission(READ_PHONE_STATE) == PERMISSION_GRANTED

    private companion object {
        const val START_DELAY_MS = 700L
        const val END_DELAY_MS = 800L
        const val POLL_INTERVAL_MS = 2_000L
        const val IDENTIFY_LIMIT_MS = 10_000L
    }
}

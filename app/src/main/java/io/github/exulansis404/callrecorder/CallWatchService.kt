package io.github.exulansis404.callrecorder

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import io.github.exulansis404.callrecorder.adb.CallScan
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.adb.Privileged
import io.github.exulansis404.callrecorder.ui.Languages

/**
 * The accessibility-free host for recording. For people on root or Shizuku, this plain foreground
 * service runs [CallEngine] without the accessibility service, so banking apps have nothing to
 * flag. It stands in for accessibility in one way: while an app call is active it asks a privileged
 * shell which app is on screen and which app is showing a call notification, and feeds that to the
 * engine — the same two things accessibility would have seen.
 */
class CallWatchService : Service() {
    private var engine: CallEngine? = null
    private var clearSoundKeeper: ClearSoundKeeper? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var scanning = false

    /** After a recording ends the engine drops the foreground; put the quiet one back. */
    private val keepForeground = Runnable {
        if (running && engine?.recordingSince == null) enterForeground()
    }
    private val onState = { main.post(keepForeground); Unit }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            RecorderService.ACTION_STOP -> engine?.stopRecording()
            RecorderService.ACTION_RECORD -> engine?.recordCurrentCall()
            RecorderService.ACTION_TOLD -> engine?.told()
            RecorderService.ACTION_SPEAK -> engine?.speakNotice()
            ACTION_STOP_WATCH -> { stopSelf(); return START_NOT_STICKY }
            else -> startWatching()
        }
        return START_STICKY
    }

    private fun startWatching() {
        // If the accessibility service is already hosting the engine, don't run a second one.
        if (RecorderService.instance != null) {
            stopSelf()
            return
        }
        if (engine == null) {
            enterForeground()
            engine = CallEngine(this).apply { start() }
            clearSoundKeeper = ClearSoundKeeper(this).apply { start() }
            running = true
            CallEngine.state.add(onState)
            startScan()
        }
    }

    private fun enterForeground() {
        val notification = Notifications(this).watching()
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(Notifications.ID_WATCHING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifications.ID_WATCHING, notification)
            }
        } catch (_: RuntimeException) {
            // If the system refuses the foreground start, the service may be killed; nothing to do.
        }
    }

    /** While an app call is active, ask a privileged shell what accessibility would have seen. */
    private fun startScan() {
        if (scanning) return
        scanning = true
        Thread {
            while (scanning) {
                val host = engine
                val call = host?.currentCall
                if (host != null && call != null && !call.isPhone) {
                    val dump = runCatching { Privileged.exec(applicationContext, CallScan.COMMAND) }.getOrNull()
                    if (dump != null) {
                        val notif = CallScan.notificationOf(dump)
                        val fg = CallScan.foregroundOf(dump)
                        main.post {
                            host.callMonitor?.onPrivilegedScan(fg, notif?.source, notif?.caller, notif?.incoming ?: false)
                        }
                    }
                    sleep(SCAN_MS)
                } else {
                    sleep(IDLE_MS)
                }
            }
        }.start()
    }

    private fun sleep(ms: Long) = runCatching { Thread.sleep(ms) }

    override fun onDestroy() {
        scanning = false
        CallEngine.state.remove(onState)
        engine?.stop()
        engine = null
        clearSoundKeeper?.stop()
        clearSoundKeeper = null
        running = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP_WATCH = "stop_watch"
        private const val SCAN_MS = 1_500L
        private const val IDLE_MS = 1_000L

        /** True while this service is hosting the engine (so notifications target it). */
        @Volatile
        var running = false
            internal set

        /** Can this phone run accessibility-free? Only with a ready privileged mode. */
        fun possible(context: Context): Boolean =
            Privileged.rootAvailable(context) || Privileged.shizukuGranted()

        /** Should accessibility-free be running right now? */
        fun wanted(context: Context): Boolean =
            context.app.settings.accessibilityFree && possible(context) && RecorderService.instance == null

        /** Starts or stops the watch service to match the current setting. Safe to call anytime. */
        fun sync(context: Context) {
            val want = wanted(context)
            if (want && !running) start(context) else if (!want && running) stop(context)
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, CallWatchService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallWatchService::class.java))
        }
    }
}

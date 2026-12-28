package sim

import android.app.*
import android.content.Intent
import android.media.*
import android.os.*
import android.util.Log
import kotlin.math.*

class CallActivity : Activity() {
    @Volatile private var on = true
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("c", "c", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, CallActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(1, Notification.Builder(this, "c").setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("Ayesha Rahman").setContentText("Incoming call").setCategory(Notification.CATEGORY_CALL)
            .setFullScreenIntent(pi, true).build())
        Handler(Looper.getMainLooper()).postDelayed({ call() }, 2000)
    }
    private fun call() {
        val am = getSystemService(AudioManager::class.java)
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        Thread {
            val n = 1600
            val t = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(2).setSampleRate(16000).setChannelMask(4).build()).setBufferSizeInBytes(n * 4).build()
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, 16, 2, 16000)
            r.startRecording(); t.play()
            val out = ShortArray(n); val inp = ShortArray(n); var k = 0; var peak = 0; var block = 0
            while (on) {
                for (i in 0 until n) out[i] = (8000 * sin(2 * PI * 440 * k++ / 16000)).toInt().toShort()
                t.write(out, 0, n); r.read(inp, 0, n); inp.forEach { peak = max(peak, abs(it.toInt())) }
                var c = 0.0; var d = 0.0
                for (i in 0 until n) { c += inp[i] * cos(2 * PI * 1000 * i / 16000); d += inp[i] * sin(2 * PI * 1000 * i / 16000) }
                val tone = (2 * sqrt(c * c + d * d) / n).toInt(); if (++block % 5 == 0) Log.i("CallSim", "SMOKE t=${block / 10.0} tone1k=$tone peak=${inp.maxOf { abs(it.toInt()) }}")
            }
            Log.i("CallSim", "SMOKE own mic peak=$peak silenced=" + (if (Build.VERSION.SDK_INT >= 29) r.activeRecordingConfiguration?.isClientSilenced else null))
            r.release(); t.release()
        }.start()
        Handler(Looper.getMainLooper()).postDelayed({ on = false; am.mode = AudioManager.MODE_NORMAL; getSystemService(NotificationManager::class.java).cancelAll(); finish() }, 40000)
    }
}

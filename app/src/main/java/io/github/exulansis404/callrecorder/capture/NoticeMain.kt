package io.github.exulansis404.callrecorder.capture

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Looper
import kotlin.math.PI
import kotlin.math.sin

/** Trial: plays a 1000 Hz tone into the current call. */
object NoticeMain {
    @JvmStatic
    fun main(args: Array<String>) {
        if (Looper.myLooper() == null) Looper.prepareMainLooper()
        try {
            val thread = Class.forName("android.app.ActivityThread")
            val main = thread.getMethod("systemMain").invoke(null)
            val context = ShellContext(thread.getMethod("getSystemContext").invoke(main) as Context)
            val useApp = PlaybackTap.Companion::class.java.getDeclaredMethod("useAsApplication", Context::class.java)
            useApp.isAccessible = true
            useApp.invoke(PlaybackTap.Companion, context)
            val audio = AudioManager::class.java.getConstructor(Context::class.java).newInstance(context)
            println("mode ${audio.mode} uid ${android.os.Process.myUid()}")
            runCatching { println("pstn " + AudioManager::class.java.getMethod("isPstnCallAudioInterceptable").invoke(audio)) }
                .onFailure { println("pstn failed ${it.cause ?: it}") }
            println("outputs " + audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(AudioDeviceInfo::getType))
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(16000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            val track = AudioManager::class.java.getMethod("getCallUplinkInjectionAudioTrack", AudioFormat::class.java)
                .invoke(audio, format) as AudioTrack
            println("track state ${track.state}")
            track.play()
            val sound = ShortArray(48000) { (12000 * sin(2 * PI * 1000 * it / 16000)).toInt().toShort() }
            println("written ${track.write(sound, 0, sound.size)}")
            Thread.sleep(400)
            track.stop()
            track.release()
            println("done")
        } catch (e: Throwable) {
            println("failed ${e.cause ?: e}")
            (e.cause ?: e).stackTrace.take(6).forEach { println("  at $it") }
        }
        Runtime.getRuntime().halt(0)
    }
}

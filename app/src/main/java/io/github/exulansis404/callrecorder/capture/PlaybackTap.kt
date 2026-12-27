package io.github.exulansis404.callrecorder.capture

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import io.github.exulansis404.callrecorder.record.SAMPLE_RATE

/**
 * Copies the voice that a messaging app plays during a call, while it stays audible as usual.
 * Android offers this only to system processes, through classes that need reflection.
 */
@SuppressLint("PrivateApi", "SoonBlockedPrivateApi", "DiscouragedPrivateApi")
class PlaybackTap private constructor(val record: AudioRecord, private val policy: Any) {

    fun close() {
        runCatching { record.stop() }
        record.release()
        unregister(policy)
    }

    companion object {
        private const val PACKAGE = "android.media.audiopolicy"
        private val policyClass = Class.forName("$PACKAGE.AudioPolicy")
        private val int = Int::class.javaPrimitiveType
        private val boolean = Boolean::class.javaPrimitiveType

        fun open(context: Context): PlaybackTap {
            val mix = buildMix()
            val policy = policyClass.builder(Context::class.java to context)
                .set("addMix", mix.javaClass to mix)
                .build()
            val status = AudioManager::class.java.getDeclaredMethod("registerAudioPolicyStatic", policyClass)
                .apply { isAccessible = true }
                .invoke(null, policy)
            check(status == 0) { "Audio policy refused: $status" }
            try {
                useAsApplication(context)
                val record = policyClass.getMethod("createAudioRecordSink", mix.javaClass).invoke(policy, mix) as AudioRecord
                record.startRecording()
                return PlaybackTap(record, policy)
            } catch (e: Exception) {
                unregister(policy)
                throw e
            }
        }

        private fun buildMix(): Any {
            val ruleClass = Class.forName("$PACKAGE.AudioMixingRule")
            val mixClass = Class.forName("$PACKAGE.AudioMix")
            val voice = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val ruleBuilder = ruleClass.builder()
            // Only some Android versions have this; the default role is the right one anyway.
            runCatching { ruleBuilder.set("setTargetMixRole", int to ruleClass.constant("MIX_ROLE_PLAYERS")) }
            val rule = ruleBuilder
                .set("addMixRule", int to ruleClass.constant("RULE_MATCH_ATTRIBUTE_USAGE"), Any::class.java to voice)
                .set("voiceCommunicationCaptureAllowed", boolean to true)
                .set("allowPrivilegedPlaybackCapture", boolean to true)
                .build()
            return mixClass.builder(ruleClass to rule)
                .set("setFormat", AudioFormat::class.java to format)
                .set("setRouteFlags", int to mixClass.constant("ROUTE_FLAG_LOOP_BACK_RENDER"))
                .build()
        }

        /** The policy reads its identity from the process's application, which is not set here. */
        private fun useAsApplication(context: Context) {
            val threadClass = Class.forName("android.app.ActivityThread")
            val thread = threadClass.getMethod("currentActivityThread").invoke(null)
            val application = Application()
            ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }.set(application, context)
            threadClass.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(thread, application)
        }

        private fun unregister(policy: Any) {
            runCatching {
                AudioManager::class.java.getDeclaredMethod("unregisterAudioPolicyAsyncStatic", policyClass)
                    .apply { isAccessible = true }
                    .invoke(null, policy)
            }
        }

        private fun Class<*>.constant(name: String) = getField(name).getInt(null)

        private fun Class<*>.builder(vararg arguments: Pair<Class<*>?, Any>): Any =
            Class.forName("$name\$Builder")
                .getConstructor(*arguments.map { it.first }.toTypedArray())
                .newInstance(*arguments.map { it.second }.toTypedArray())

        private fun Any.set(method: String, vararg arguments: Pair<Class<*>?, Any>): Any = apply {
            javaClass.getMethod(method, *arguments.map { it.first }.toTypedArray())
                .invoke(this, *arguments.map { it.second }.toTypedArray())
        }

        private fun Any.build(): Any = javaClass.getMethod("build").invoke(this)!!
    }
}

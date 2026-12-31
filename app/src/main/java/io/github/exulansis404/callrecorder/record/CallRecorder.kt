package io.github.exulansis404.callrecorder.record

import android.content.Context
import android.media.AudioManager
import android.media.MediaRecorder.AudioSource
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.exulansis404.callrecorder.Notifications
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.call.Call
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Settings
import io.github.exulansis404.callrecorder.adb.AdbShellSource
import io.github.exulansis404.callrecorder.adb.ClearSound
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper

/**
 * Records calls one at a time and picks the best audio source for each. A recording always begins
 * with the microphone. If Clear sound is set up it takes over as soon as it is ready, and the
 * microphone comes back if Clear sound turns out not to work. Main thread only.
 */
class CallRecorder(private val context: Context, private val onCaller: (Call, String) -> Unit) {
    private val settings = context.app.settings
    private val store = context.app.store
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val clearSound = ClearSound(context)

    private var active: Active? = null

    val isRecording: Boolean
        get() = active != null

    enum class Result {
        SAVED,

        /** The other person never spoke. */
        EMPTY,
        DISCARDED,
    }

    private class Active(val id: Long, val call: Call, val sources: List<Int>, var sourceIndex: Int) {
        lateinit var session: RecordingSession
        var capture: AdbShellSource? = null
        var captureIsInternet = false
        var secondsOnSource = 0
        var secondsCallerMuted = 0
        var heardSound = false
        var test: SourceTest? = null
        var keep = true
    }

    /** Returns false when the phone does not let the app use the microphone. */
    fun start(call: Call, onFinished: (id: Long, result: Result, silent: Boolean) -> Unit): Boolean {
        if (active != null) return true
        val sources = sourcesFor(call)
        val (index, source) = openFirst(sources, 0) ?: return false
        val startedAt = System.currentTimeMillis()
        val id = store.create(startedAt, call.source ?: CallSource.OTHER)
        val recording = Active(id, call, sources, index)
        recording.session = RecordingSession(
            file = store.file(id),
            source = source,
            onSourceLost = { handler.postDelayed({ reopenMicrophone(recording) }, REOPEN_DELAY_MS) },
            onFinished = { duration ->
                val result = when {
                    !recording.keep || duration < MIN_DURATION_MS -> Result.DISCARDED
                    settings.skipEmpty && duration < MAX_EMPTY_MS && isEmpty(recording) -> Result.EMPTY
                    else -> Result.SAVED
                }
                if (result == Result.SAVED) store.finish(id, duration) else store.delete(id)
                onFinished(id, result, !recording.heardSound)
            },
        )
        active = recording
        recording.session.start()
        handler.postDelayed(watch, WATCH_INTERVAL_MS)
        if (clearSound.looksReady()) {
            val internet = isInternetAudio(recording)
            clearSound.open(internet) { opened -> onClearSoundOpened(recording, internet, opened) }
        }
        // If Clear sound was wanted but its method (usually Shizuku) has dropped, tell the user
        // instead of silently recording on the microphone.
        ClearSoundKeeper.refreshNotice(context)
        return true
    }

    /**
     * True when nobody has spoken in an app call. For phone calls the call log knows better, and
     * without any sound at all something is wrong that the user should hear about.
     */
    private fun isEmpty(recording: Active) = !recording.call.isPhone && recording.heardSound &&
        !(recording.capture?.spoken ?: recording.session.spoken)

    fun stop(keep: Boolean = true) {
        val recording = active ?: return
        active = null
        handler.removeCallbacks(watch)
        updateHeard(recording, recording.session.takeLevel())
        recording.test?.cancel()
        recording.keep = keep
        recording.session.stop()
        clearSound.close()
    }

    /** Keeps the spoken notice in the recording. The sound of a phone call already contains it. */
    fun addNotice(sound: ShortArray) {
        active?.takeIf { !it.call.isPhone }?.session?.add(sound)
    }

    /** Tries every microphone source in the running call and remembers the loudest one. */
    fun testSources(onProgress: (List<SourceTest.Result>, finished: Boolean) -> Unit): Boolean {
        val recording = active ?: return false
        if (recording.test != null) return true
        leaveClearSound(recording)
        recording.test = SourceTest(
            handler = handler,
            sources = testableSources(recording.call),
            switchTo = { audioSource ->
                MicSource.open(audioSource)?.let { recording.session.switchTo(it) } != null
            },
            takeLevel = { recording.session.takeLevel().also { updateHeard(recording, it) } },
            onProgress = { results, finished ->
                onProgress(results, finished)
                if (finished) finishTest(recording, results)
            },
        ).apply { start() }
        return true
    }

    private fun finishTest(recording: Active, results: List<SourceTest.Result>) {
        recording.test = null
        val best = results.filter { it.works }.maxByOrNull { it.decibels }
        if (best != null) settings.audioSource = best.audioSource
        if (active !== recording) return
        recording.secondsOnSource = 0
        MicSource.open(best?.audioSource ?: recording.sources[recording.sourceIndex])
            ?.let { recording.session.switchTo(it) }
    }

    private val watch = object : Runnable {
        override fun run() {
            val recording = active ?: return
            handler.postDelayed(this, WATCH_INTERVAL_MS)
            if (recording.test != null) return
            recording.secondsOnSource++
            val level = recording.session.takeLevel()
            updateHeard(recording, level)
            if (!level.silent && recording.capture == null) recording.secondsOnSource = 0
            when {
                recording.capture != null -> watchClearSound(recording)
                recording.sources.size > 1 && !recording.heardSound && recording.secondsOnSource >= SILENCE_LIMIT_S ->
                    useMicrophone(recording, recording.sourceIndex + 1)
            }
        }
    }

    private fun updateHeard(recording: Active, level: RecordingSession.Level) {
        if (!level.silent) recording.heardSound = true
    }

    /** The current source has ended by itself, for example because the capture process has died. */
    private fun reopenMicrophone(recording: Active) {
        if (active === recording && recording.test == null) useMicrophone(recording, recording.sourceIndex)
    }

    private fun useMicrophone(recording: Active, firstIndex: Int) {
        val (index, source) = openFirst(recording.sources, firstIndex) ?: return
        Log.i(TAG, "Switching to audio source ${recording.sources[index]}")
        recording.capture = null
        recording.secondsOnSource = 0
        recording.sourceIndex = index
        recording.session.switchTo(source)
    }

    private fun isInternetAudio(recording: Active) =
        !recording.call.isPhone || audio.mode == AudioManager.MODE_IN_COMMUNICATION

    private fun onClearSoundOpened(recording: Active, internet: Boolean, opened: AdbShellSource?) {
        when {
            opened == null -> {
                Log.w(TAG, "Clear sound did not open the call audio")
                Notifications(context).alert(R.string.clear_sound_missed, R.string.clear_sound_missed_help)
            }
            active !== recording || recording.test != null -> opened.close()
            else -> {
                Log.i(TAG, "Switching to Clear sound, internet call: $internet")
                recording.capture = opened
                recording.captureIsInternet = internet
                recording.secondsOnSource = 0
                opened.onCaller = { caller -> handler.post { if (active === recording) onCaller(recording.call, caller) } }
                recording.session.switchTo(opened)
            }
        }
    }

    /** Falls back to the microphone when Clear sound misses the other person or disturbs the call. */
    private fun watchClearSound(recording: Active) {
        val capture = recording.capture ?: return
        val otherMode = if (recording.captureIsInternet) AudioManager.MODE_IN_CALL else AudioManager.MODE_IN_COMMUNICATION
        val movedAway = recording.call.isPhone && audio.mode == otherMode
        recording.secondsCallerMuted = if (isCallerMuted()) recording.secondsCallerMuted + 1 else 0
        val hearsNothing = recording.secondsOnSource == OTHER_SIDE_LIMIT_S && !capture.heardOtherSide
        if (movedAway || hearsNothing || recording.secondsCallerMuted >= 2) leaveClearSound(recording)
    }

    private fun leaveClearSound(recording: Active) {
        val hadCapture = recording.capture != null
        clearSound.close()
        if (hadCapture) useMicrophone(recording, recording.sourceIndex)
    }

    /** True when Android gives silence to the app that is making the call. */
    private fun isCallerMuted() = Build.VERSION.SDK_INT >= 29 && audio.activeRecordingConfigurations.any {
        it.clientAudioSource == AudioSource.VOICE_COMMUNICATION && it.isClientSilenced
    }

    /** Opens the first source that works, beginning at [start] and going around once. */
    private fun openFirst(sources: List<Int>, start: Int): Pair<Int, MicSource>? {
        for (step in sources.indices) {
            val index = (start + step) % sources.size
            MicSource.open(sources[index])?.let { return index to it }
        }
        return null
    }

    private fun sourcesFor(call: Call): List<Int> {
        val chosen = settings.audioSource.takeIf { it != Settings.AUTOMATIC && it in testableSources(call) }
        return (listOfNotNull(chosen) + automaticSources).distinct()
    }

    companion object {
        private const val TAG = "CallRecorder"
        private const val MIN_DURATION_MS = 1_000L

        /** Nothing rings for longer than this. A longer recording is kept to be on the safe side. */
        private const val MAX_EMPTY_MS = 120_000L
        private const val WATCH_INTERVAL_MS = 1_000L
        private const val REOPEN_DELAY_MS = 300L
        private const val SILENCE_LIMIT_S = 5
        private const val OTHER_SIDE_LIMIT_S = 15

        /** Since Android 10 only "voice recognition" is allowed to hear a call. */
        private val automaticSources = if (Build.VERSION.SDK_INT >= 29) {
            listOf(AudioSource.VOICE_RECOGNITION)
        } else {
            listOf(AudioSource.VOICE_CALL, AudioSource.VOICE_RECOGNITION, AudioSource.MIC)
        }

        val selectableSources = listOf(
            AudioSource.VOICE_RECOGNITION,
            AudioSource.VOICE_CALL,
            AudioSource.VOICE_COMMUNICATION,
            AudioSource.MIC,
            AudioSource.UNPROCESSED,
        )

        /** "Voice communication" would take the microphone away from a messaging app. */
        private fun testableSources(call: Call) =
            if (call.isPhone) selectableSources else selectableSources - AudioSource.VOICE_COMMUNICATION
    }
}

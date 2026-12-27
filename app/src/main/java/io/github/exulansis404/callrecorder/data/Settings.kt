package io.github.exulansis404.callrecorder.data

import android.content.Context
import android.telephony.PhoneNumberUtils

/** All user preferences, backed by SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var speakerReminder: Boolean
        get() = prefs.getBoolean("speaker_reminder", true)
        set(value) = prefs.edit().putBoolean("speaker_reminder", value).apply()

    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) = prefs.edit().putBoolean("app_lock", value).apply()

    var useShizuku: Boolean
        get() = prefs.getBoolean("use_shizuku", false)
        set(value) = prefs.edit().putBoolean("use_shizuku", value).apply()

    /** 0 keeps recordings forever. */
    var autoDeleteDays: Int
        get() = prefs.getInt("auto_delete_days", 0)
        set(value) = prefs.edit().putInt("auto_delete_days", value).apply()

    /** A MediaRecorder.AudioSource, or [AUTOMATIC]. */
    var audioSource: Int
        get() = prefs.getInt("audio_source", AUTOMATIC)
        set(value) = prefs.edit().putInt("audio_source", value).apply()

    /** Playback volume boost in millibels. */
    var playbackBoost: Int
        get() = prefs.getInt("playback_boost", 0)
        set(value) = prefs.edit().putInt("playback_boost", value).apply()

    val skippedNumbers: Set<String>
        get() = prefs.getStringSet("skipped_numbers", null).orEmpty()

    fun autoRecord(source: CallSource): Boolean =
        prefs.getBoolean("auto_record_${source.name}", source != CallSource.OTHER)

    fun setAutoRecord(source: CallSource, enabled: Boolean) =
        prefs.edit().putBoolean("auto_record_${source.name}", enabled).apply()

    fun isSkipped(number: String?): Boolean =
        !number.isNullOrBlank() && skippedNumbers.any { sameNumber(it, number) }

    fun skip(number: String) {
        if (!isSkipped(number)) saveSkipped(skippedNumbers + number)
    }

    fun unskip(number: String) = saveSkipped(skippedNumbers.filterNotTo(HashSet()) { sameNumber(it, number) })

    private fun saveSkipped(numbers: Set<String>) =
        prefs.edit().putStringSet("skipped_numbers", numbers).apply()

    @Suppress("DEPRECATION") // The replacement needs Android 12 and a known country.
    private fun sameNumber(a: String, b: String) = PhoneNumberUtils.compare(a, b)

    companion object {
        const val AUTOMATIC = -1
    }
}

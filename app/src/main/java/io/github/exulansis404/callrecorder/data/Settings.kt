package io.github.exulansis404.callrecorder.data

import android.content.Context
import android.telephony.PhoneNumberUtils

/** All user preferences, backed by SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Appearance: [THEME_SYSTEM], [THEME_LIGHT] or [THEME_DARK]. */
    var themeMode: Int
        get() = prefs.getInt("theme_mode", THEME_DARK)
        set(value) = prefs.edit().putInt("theme_mode", value).apply()

    /** The user has read the notice about responsible use and accepted it. */
    var agreed: Boolean
        get() = prefs.getBoolean("agreed", false)
        set(value) = prefs.edit().putBoolean("agreed", value).apply()

    /** The main switch. */
    var callRecording: Boolean
        get() = prefs.getBoolean("call_recording", true)
        set(value) = prefs.edit().putBoolean("call_recording", value).apply()

    /** Asks at every call instead of recording it right away. */
    var askFirst: Boolean
        get() = prefs.getBoolean("ask_first", false)
        set(value) = prefs.edit().putBoolean("ask_first", value).apply()

    /** Turns CallShed off while one of the chosen apps (usually banking apps) is open. */
    var pauseForApps: Boolean
        get() = prefs.getBoolean("pause_for_apps", false)
        set(value) = prefs.edit().putBoolean("pause_for_apps", value).apply()

    /** The packages that CallShed pauses for. */
    var pauseApps: Set<String>
        get() = prefs.getStringSet("pause_apps", null).orEmpty()
        set(value) = prefs.edit().putStringSet("pause_apps", value).apply()

    /** Deletes recordings in which the other person never speaks. */
    var skipEmpty: Boolean
        get() = prefs.getBoolean("skip_empty", true)
        set(value) = prefs.edit().putBoolean("skip_empty", value).apply()

    /** Tells the other person about the recording, where the law leaves this to the user. */
    var callNotice: Boolean
        get() = prefs.getBoolean("call_notice", true)
        set(value) = prefs.edit().putBoolean("call_notice", value).apply()

    /** The newest version the user was told about in a notification. */
    var announcedUpdate: Int
        get() = prefs.getInt("announced_update", 0)
        set(value) = prefs.edit().putInt("announced_update", value).apply()

    /** The id of the chosen colour theme. */
    var palette: String
        get() = prefs.getString("palette", null).orEmpty()
        set(value) = prefs.edit().putString("palette", value).apply()

    var speakerReminder: Boolean
        get() = prefs.getBoolean("speaker_reminder", true)
        set(value) = prefs.edit().putBoolean("speaker_reminder", value).apply()

    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) = prefs.edit().putBoolean("app_lock", value).apply()

    var clearSound: Boolean
        get() = prefs.getBoolean("clear_sound", false)
        set(value) = prefs.edit().putBoolean("clear_sound", value).apply()

    /** The phone has been paired for Clear sound at least once. */
    var clearSoundReady: Boolean
        get() = prefs.getBoolean("clear_sound_ready", false)
        set(value) = prefs.edit().putBoolean("clear_sound_ready", value).apply()

    /** Clear sound also works on mobile data, and comes back by itself after a restart. */
    var keepClearSound: Boolean
        get() = prefs.getBoolean("keep_clear_sound", false)
        set(value) = prefs.edit().putBoolean("keep_clear_sound", value).apply()

    /**
     * How Clear sound reaches the shell: "auto" (pick the best available), "root", "shizuku" or
     * "adb" (the phone's own Wireless debugging). Root and Shizuku also work on mobile data.
     */
    var clearMode: String
        get() = prefs.getString("clear_mode", "auto") ?: "auto"
        set(value) = prefs.edit().putString("clear_mode", value).apply()

    /** Root was tested and worked, even if the su file could not be seen (Magisk hides it). */
    var rootReady: Boolean
        get() = prefs.getBoolean("root_ready", false)
        set(value) = prefs.edit().putBoolean("root_ready", value).apply()

    /**
     * Record without the accessibility service, using root or Shizuku instead. Off by default.
     * Only takes effect when a privileged mode is ready; otherwise the accessibility service is
     * still used.
     */
    var accessibilityFree: Boolean
        get() = prefs.getBoolean("accessibility_free", false)
        set(value) = prefs.edit().putBoolean("accessibility_free", value).apply()

    /** The two shortcuts shown on the home screen, by their ids. */
    var homeTiles: List<String>
        get() = (prefs.getString("home_tiles", "clear_sound,auto_record") ?: "")
            .split(",").filter { it.isNotEmpty() }.take(2)
        set(value) = prefs.edit().putString("home_tiles", value.take(2).joinToString(",")).apply()

    /** Which toggle a single home-screen widget tile shows — one per placed tile. */
    fun widgetTile(widgetId: Int): String = prefs.getString("widget_$widgetId", "pause_now") ?: "pause_now"
    fun setWidgetTile(widgetId: Int, toggle: String) = prefs.edit().putString("widget_$widgetId", toggle).apply()
    fun removeWidgetTile(widgetId: Int) = prefs.edit().remove("widget_$widgetId").apply()

    /** Set while the user has manually paused CallShed for a banking app. */
    var manuallyPaused: Boolean
        get() = prefs.getBoolean("manually_paused", false)
        set(value) = prefs.edit().putBoolean("manually_paused", value).apply()

    /** What was on before a manual pause, so only those are restored afterwards. */
    var pausedWasAccessibility: Boolean
        get() = prefs.getBoolean("paused_was_accessibility", false)
        set(value) = prefs.edit().putBoolean("paused_was_accessibility", value).apply()

    var pausedWasWireless: Boolean
        get() = prefs.getBoolean("paused_was_wireless", false)
        set(value) = prefs.edit().putBoolean("paused_was_wireless", value).apply()

    var pausedWasUsb: Boolean
        get() = prefs.getBoolean("paused_was_usb", false)
        set(value) = prefs.edit().putBoolean("paused_was_usb", value).apply()

    /** Whether Shizuku was the active clear-sound path when the pause stopped it, so resume can
     * offer to start it again (turning debugging off kills Shizuku). */
    var pausedUsedShizuku: Boolean
        get() = prefs.getBoolean("paused_used_shizuku", false)
        set(value) = prefs.edit().putBoolean("paused_used_shizuku", value).apply()

    /** The newest version whose "what's new" notes have been shown. 0 means a fresh install. */
    var lastNotesVersion: Int
        get() = prefs.getInt("last_notes_version", 0)
        set(value) = prefs.edit().putInt("last_notes_version", value).apply()

    /** Notes saved while updating, to show on the first run of that version. */
    var pendingNotes: String
        get() = prefs.getString("pending_notes", "").orEmpty()
        set(value) = prefs.edit().putString("pending_notes", value).apply()

    var pendingNotesVersion: Int
        get() = prefs.getInt("pending_notes_version", 0)
        set(value) = prefs.edit().putInt("pending_notes_version", value).apply()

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

        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2

        /** Reads the stored appearance without building a full [Settings]; used before the UI exists. */
        fun themeMode(context: Context): Int =
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("theme_mode", THEME_DARK)
    }
}

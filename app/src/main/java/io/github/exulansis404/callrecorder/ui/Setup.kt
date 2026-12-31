package io.github.exulansis404.callrecorder.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.READ_CALL_LOG
import android.Manifest.permission.READ_CONTACTS
import android.Manifest.permission.READ_PHONE_STATE
import android.Manifest.permission.RECORD_AUDIO
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import io.github.exulansis404.callrecorder.CallEngine
import io.github.exulansis404.callrecorder.CallWatchService
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.app

/** Checks what is still missing before calls can be recorded. */
object Setup {
    /** Needed to record and to know a call is happening. Without these CallShed cannot work. */
    val required = buildList {
        add(RECORD_AUDIO)
        add(READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) add(POST_NOTIFICATIONS)
    }

    /** Only improves things: Contacts shows caller names, Call log matches and cleans up calls. */
    val optional = listOf(READ_CONTACTS, READ_CALL_LOG)

    val permissions = required + optional

    /** Only the microphone and the service are required. The rest improves names and reliability. */
    fun isComplete(context: Context) = isGranted(context, RECORD_AUDIO) && isServiceEnabled(context)

    fun hasRequired(context: Context) = required.all { isGranted(context, it) }
    fun hasOptional(context: Context) = optional.all { isGranted(context, it) }
    fun hasAllPermissions(context: Context) = permissions.all { isGranted(context, it) }

    fun isServiceEnabled(context: Context): Boolean {
        if (CallEngine.active != null) return true
        // The accessibility-free path (root/Shizuku) counts as set up: the watch service may just
        // be between restarts, and the user has chosen a working way to detect calls.
        if (context.app.settings.accessibilityFree && CallWatchService.possible(context)) return true
        val service = ComponentName(context, RecorderService::class.java)
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty()
            .split(':')
            .any { ComponentName.unflattenFromString(it) == service }
    }

    fun isBatteryUnrestricted(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    private fun isGranted(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PERMISSION_GRANTED
}

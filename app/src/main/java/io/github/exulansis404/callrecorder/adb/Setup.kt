package io.github.exulansis404.callrecorder.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * One-tap setup. When root or Shizuku is available, CallShed can grant its own permissions and
 * exempt itself from battery/doze, so the user taps once instead of walking through a dozen
 * system screens. Without root or Shizuku this does nothing and the user grants by hand.
 */
object Setup {
    /** The runtime permissions CallShed asks for, each with a plain reason (shown in the UI). */
    val GRANTABLE: List<String> = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Silent grant is possible only when a privileged shell (root or Shizuku) is ready. */
    fun canSilentGrant(context: Context): Boolean = when (Privileged.chosen(context)) {
        ClearMode.ROOT -> Privileged.rootAvailable(context)
        ClearMode.SHIZUKU -> Privileged.shizukuGranted()
        ClearMode.ADB -> false
    }

    /** True once every grantable permission is actually held. */
    fun allGranted(context: Context): Boolean =
        GRANTABLE.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /**
     * Grants the permissions and exempts CallShed from battery optimisation through the privileged
     * shell. Blocks, so call off the main thread. Returns true if the shell ran without throwing;
     * the caller should re-check [allGranted] to confirm the result.
     */
    fun grantAll(context: Context): Boolean {
        if (!canSilentGrant(context)) return false
        val pkg = context.packageName
        val cmds = buildList {
            GRANTABLE.forEach { add("pm grant $pkg $it") }
            // Usage access (for the banking-app pause) and secure settings.
            add("appops set $pkg GET_USAGE_STATS allow")
            add("pm grant $pkg ${Manifest.permission.WRITE_SECURE_SETTINGS}")
            // Keep-alive: doze whitelist + allow background work.
            add("dumpsys deviceidle whitelist +$pkg")
            add("appops set $pkg RUN_ANY_IN_BACKGROUND allow")
            add("appops set $pkg RUN_IN_BACKGROUND allow")
        }
        // Each command is allowed to fail on its own (already granted, not grantable on this OS).
        val script = cmds.joinToString(" ; ") { "$it 2>/dev/null || true" }
        return try {
            Privileged.exec(context, script)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Just the battery/doze exemption, without touching permissions. */
    fun keepAlive(context: Context): Boolean {
        if (!canSilentGrant(context)) return false
        val pkg = context.packageName
        val script = listOf(
            "dumpsys deviceidle whitelist +$pkg",
            "appops set $pkg RUN_ANY_IN_BACKGROUND allow",
            "appops set $pkg RUN_IN_BACKGROUND allow"
        ).joinToString(" ; ") { "$it 2>/dev/null || true" }
        return try {
            Privileged.exec(context, script)
            true
        } catch (e: Exception) {
            false
        }
    }
}

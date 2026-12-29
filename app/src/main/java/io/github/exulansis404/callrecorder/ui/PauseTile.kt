package io.github.exulansis404.callrecorder.ui

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.pause.SecureSettings

/** A Quick Settings tile that turns CallShed recording off and on by hand, before and after banking. */
class PauseTile : TileService() {
    override fun onStartListening() = refresh()

    override fun onClick() {
        if (SecureSettings.canWrite(this)) {
            SecureSettings.setAccessibility(this, !SecureSettings.isAccessibilityOn(this))
            refresh()
        } else {
            openAccessibilitySettings()
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = SecureSettings.isAccessibilityOn(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = getString(if (on) R.string.tile_on else R.string.tile_off)
        tile.updateTile()
    }

    /** When CallShed cannot switch itself, it opens the screen where the user does it by hand. */
    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

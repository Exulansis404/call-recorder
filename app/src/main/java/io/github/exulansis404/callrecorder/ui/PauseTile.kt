package io.github.exulansis404.callrecorder.ui

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.pause.ManualPause

/**
 * A Quick Settings tile for the banking pause — the same switch as the home-screen Bank tile. On a
 * phone that can, it turns USB debugging (and the accessibility service and wireless debugging) off
 * and back on by hand; on a phone that can't, tapping it opens the USB-debugging switch so the user
 * flips it. Works whether or not the accessibility service is in use.
 */
class PauseTile : TileService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onStartListening() = refresh()

    override fun onClick() {
        val context = applicationContext
        // ManualPause can run a shell command, which blocks, so do it off the main thread.
        Thread {
            ManualPause.toggle(context)
            main.post { refresh() }
        }.start()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = ManualPause.isPaused(this)
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.widget_pause)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = getString(if (on) R.string.pausetile_on else R.string.pausetile_off)
        }
        tile.updateTile()
    }
}

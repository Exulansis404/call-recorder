package io.github.exulansis404.callrecorder.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.ui.WidgetConfigActivity

/**
 * A tiny 1×1 home-screen tile for one switch the user chooses (banking pause, clear sound…). Teal
 * when on, grey when off; tapping flips it. Place as many tiles as you like.
 */
class CallShedWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            val id = intent.getStringExtra(EXTRA_WHICH) ?: return
            // Flipping a switch can run a shell command (banking pause), which blocks, so do it off
            // the main thread and redraw once it has really finished.
            val pending = goAsync()
            Thread {
                try {
                    WidgetToggles.byId(id).flip(context.applicationContext)
                    updateAll(context.applicationContext)
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { context.app.settings.removeWidgetTile(it) }
    }

    private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val toggle = WidgetToggles.byId(context.app.settings.widgetTile(widgetId))
        val on = toggle.isOn(context)
        val ink = if (on) ON_INK else OFF_INK
        val views = RemoteViews(context.packageName, R.layout.widget_tile)
        views.setInt(R.id.tile_root, "setBackgroundResource", if (on) R.drawable.tile_on else R.drawable.tile_off)
        views.setImageViewResource(R.id.tile_icon, toggle.iconRes)
        views.setInt(R.id.tile_icon, "setColorFilter", ink)
        views.setTextViewText(R.id.tile_label, context.getString(toggle.labelRes))
        views.setTextColor(R.id.tile_label, ink)
        // Tap the tile to flip this switch; the small label also opens the chooser is not needed —
        // long-press on the home screen reconfigures it.
        val toggleIntent = Intent(context, CallShedWidget::class.java)
            .setAction(ACTION_TOGGLE)
            .putExtra(EXTRA_WHICH, toggle.id)
        views.setOnClickPendingIntent(
            R.id.tile_root,
            PendingIntent.getBroadcast(
                context, widgetId, toggleIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        manager.updateAppWidget(widgetId, views)
    }

    companion object {
        private const val ACTION_TOGGLE = "io.github.exulansis404.callrecorder.WIDGET_TOGGLE"
        private const val EXTRA_WHICH = "which"
        private val ON_INK = 0xFF06372C.toInt() // dark teal, on the accent tile
        private val OFF_INK = 0xFF8A9099.toInt() // muted grey, on the dark tile

        /** Redraws every placed tile — after a switch is flipped or a tile's choice changes. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CallShedWidget::class.java))
            if (ids.isNotEmpty()) CallShedWidget().onUpdate(context, manager, ids)
        }

        fun refresh(context: Context, widgetId: Int) {
            CallShedWidget().render(context, AppWidgetManager.getInstance(context), widgetId)
        }
    }
}

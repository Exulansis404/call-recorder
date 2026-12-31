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
import io.github.exulansis404.callrecorder.ui.MainActivity
import io.github.exulansis404.callrecorder.ui.WidgetConfigActivity

/** A home-screen widget with two on/off switches the user chooses (banking pause, clear sound…). */
class CallShedWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            val id = intent.getStringExtra(EXTRA_WHICH) ?: return
            WidgetToggles.byId(id).flip(context)
            updateAll(context)
        }
    }

    private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget)
        val chosen = context.app.settings.widgetTiles
        bindRow(context, views, 0, chosen.getOrNull(0) ?: "pause_now", R.id.row1, R.id.row1_title, R.id.row1_state, R.id.row1_switch)
        bindRow(context, views, 1, chosen.getOrNull(1) ?: "clear_sound", R.id.row2, R.id.row2_title, R.id.row2_state, R.id.row2_switch)
        // Header opens the app; the small edit button opens the switch chooser.
        views.setOnClickPendingIntent(R.id.widget_header, activity(context, Intent(context, MainActivity::class.java), 100))
        views.setOnClickPendingIntent(R.id.widget_edit, activity(context, Intent(context, WidgetConfigActivity::class.java), 101))
        manager.updateAppWidget(widgetId, views)
    }

    private fun bindRow(
        context: Context, views: RemoteViews, slot: Int, id: String,
        rowId: Int, titleId: Int, stateId: Int, switchId: Int,
    ) {
        val toggle = WidgetToggles.byId(id)
        val on = toggle.isOn(context)
        views.setTextViewText(titleId, context.getString(toggle.titleRes))
        views.setTextViewText(stateId, context.getString(if (on) R.string.state_on else R.string.state_off))
        views.setImageViewResource(switchId, if (on) R.drawable.wswitch_on else R.drawable.wswitch_off)
        val toggleIntent = Intent(context, CallShedWidget::class.java)
            .setAction(ACTION_TOGGLE)
            .putExtra(EXTRA_WHICH, id)
        views.setOnClickPendingIntent(rowId, broadcast(context, toggleIntent, slot))
    }

    private fun activity(context: Context, intent: Intent, code: Int) =
        PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE)

    private fun broadcast(context: Context, intent: Intent, code: Int) =
        PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    companion object {
        private const val ACTION_TOGGLE = "io.github.exulansis404.callrecorder.WIDGET_TOGGLE"
        private const val EXTRA_WHICH = "which"

        /** Redraws every placed widget — after a switch is flipped or its choice changes. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val widget = CallShedWidget()
            val ids = manager.getAppWidgetIds(ComponentName(context, CallShedWidget::class.java))
            if (ids.isNotEmpty()) widget.onUpdate(context, manager, ids)
        }
    }
}

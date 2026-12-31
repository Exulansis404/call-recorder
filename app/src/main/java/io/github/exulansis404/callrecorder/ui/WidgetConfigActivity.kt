package io.github.exulansis404.callrecorder.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.widget.CallShedWidget
import io.github.exulansis404.callrecorder.widget.WidgetToggles

/** Lets the user choose which single switch a home-screen tile shows. */
class WidgetConfigActivity : BaseActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.widget_pick)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Backing out without choosing leaves the tile unplaced.
        setResult(RESULT_CANCELED)

        val options = OptionList(findViewById(R.id.options))
        options.text(R.string.widget_pick_one)
        options.card()
        for (toggle in WidgetToggles.all) {
            options.action(toggle.titleRes, null, toggle.iconRes) { choose(toggle.id) }
        }
    }

    private fun choose(id: String) {
        app.settings.setWidgetTile(widgetId, id)
        CallShedWidget.refresh(this, widgetId)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}

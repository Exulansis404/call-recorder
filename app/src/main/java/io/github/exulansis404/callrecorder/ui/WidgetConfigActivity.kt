package io.github.exulansis404.callrecorder.ui

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.widget.CallShedWidget
import io.github.exulansis404.callrecorder.widget.WidgetToggles

/** Lets the user choose which two switches the home-screen widget shows. */
class WidgetConfigActivity : BaseActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var options: OptionList

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.widget_title)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Backing out without choosing leaves the widget unplaced.
        setResult(RESULT_CANCELED)
        options = OptionList(findViewById(R.id.options))
        show()
    }

    private fun show() {
        options.clear()
        options.text(R.string.widget_choose)
        options.card()
        slotRow(0, R.string.widget_slot1)
        slotRow(1, R.string.widget_slot2)
        options.card()
        options.action(R.string.widget_done, null, R.drawable.ic_next) { done() }
    }

    private fun slotRow(slot: Int, label: Int) {
        val id = app.settings.widgetTiles.getOrNull(slot) ?: WidgetToggles.all[slot].id
        options.action(label, getString(WidgetToggles.byId(id).titleRes), R.drawable.ic_next) { pick(slot) }
    }

    private fun pick(slot: Int) {
        val toggles = WidgetToggles.all
        val labels = toggles.map { getString(it.titleRes) }.toTypedArray()
        val currentId = app.settings.widgetTiles.getOrNull(slot)
        val current = toggles.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.widget_pick)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                val tiles = app.settings.widgetTiles.toMutableList()
                while (tiles.size < 2) tiles.add(WidgetToggles.all[tiles.size].id)
                tiles[slot] = toggles[which].id
                app.settings.widgetTiles = tiles
                dialog.dismiss()
                CallShedWidget.updateAll(this)
                show()
            }
            .show()
    }

    private fun done() {
        CallShedWidget.updateAll(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}

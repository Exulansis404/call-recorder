package io.github.exulansis404.callrecorder.widget

import android.content.Context
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.pause.ManualPause
import io.github.exulansis404.callrecorder.ui.HomeTiles

/** One on/off switch the home-screen widget can show. The user picks which two appear. */
class WidgetToggle(
    val id: String,
    val titleRes: Int,
    val isOn: (Context) -> Boolean,
    val flip: (Context) -> Unit,
)

object WidgetToggles {
    /** The manual banking pause, plus every on/off home tile that makes sense as a widget switch. */
    val all: List<WidgetToggle> = buildList {
        add(
            WidgetToggle(
                "pause_now", R.string.widget_pause,
                { ManualPause.isPaused(it) },
                { ManualPause.toggle(it) },
            ),
        )
        for (id in listOf("clear_sound", "auto_record", "notice", "ask_each", "skip_empty", "speaker", "pause", "app_lock")) {
            val tile = HomeTiles.byId(id)
            val toggle = tile.toggle ?: continue
            add(
                WidgetToggle(
                    id, tile.titleRes,
                    { toggle.get(it.app.settings) },
                    { context -> toggle.set(context.app.settings, !toggle.get(context.app.settings)) },
                ),
            )
        }
    }

    fun byId(id: String): WidgetToggle = all.firstOrNull { it.id == id } ?: all.first()
}

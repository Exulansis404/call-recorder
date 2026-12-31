package io.github.exulansis404.callrecorder.widget

import android.content.Context
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.pause.ManualPause
import io.github.exulansis404.callrecorder.ui.HomeTiles

/** One on/off switch a home-screen widget tile can show. Each tile shows one, by the user's choice. */
class WidgetToggle(
    val id: String,
    val titleRes: Int,
    val labelRes: Int,
    val iconRes: Int,
    val isOn: (Context) -> Boolean,
    val flip: (Context) -> Unit,
)

object WidgetToggles {
    private val icons = mapOf(
        "pause_now" to R.drawable.wic_bank,
        "clear_sound" to R.drawable.wic_clear,
        "auto_record" to R.drawable.wic_record,
        "notice" to R.drawable.wic_notice,
        "app_lock" to R.drawable.wic_lock,
    )
    // The short caption under the tile icon, kept to one or two words so it fits a 1×1 tile.
    private val labels = mapOf(
        "pause_now" to R.string.widget_cap_bank,
        "clear_sound" to R.string.widget_cap_clear,
        "auto_record" to R.string.widget_cap_record,
        "notice" to R.string.widget_cap_notice,
        "app_lock" to R.string.widget_cap_lock,
        "ask_each" to R.string.widget_cap_ask,
        "skip_empty" to R.string.widget_cap_skip,
        "speaker" to R.string.widget_cap_speaker,
        "pause" to R.string.widget_cap_auto,
    )

    /** The manual banking pause, plus every on/off home tile that makes sense as a widget switch. */
    val all: List<WidgetToggle> = buildList {
        add(
            WidgetToggle(
                "pause_now", R.string.widget_pause, R.string.widget_cap_bank, R.drawable.wic_bank,
                { ManualPause.isPaused(it) },
                { ManualPause.toggle(it) },
            ),
        )
        for (id in listOf("clear_sound", "auto_record", "notice", "ask_each", "skip_empty", "speaker", "pause", "app_lock")) {
            val tile = HomeTiles.byId(id)
            val toggle = tile.toggle ?: continue
            add(
                WidgetToggle(
                    id, tile.titleRes, labels[id] ?: tile.titleRes, icons[id] ?: R.drawable.wic_dot,
                    { toggle.get(it.app.settings) },
                    { context -> toggle.set(context.app.settings, !toggle.get(context.app.settings)) },
                ),
            )
        }
    }

    fun byId(id: String): WidgetToggle = all.firstOrNull { it.id == id } ?: all.first()
}

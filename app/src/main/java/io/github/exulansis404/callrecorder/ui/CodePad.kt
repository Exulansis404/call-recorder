package io.github.exulansis404.callrecorder.ui

import android.accessibilityservice.AccessibilityService
import android.view.View
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.TextView
import io.github.exulansis404.callrecorder.R

/**
 * A small keypad that floats over Android's pairing screen. That screen forgets its code as soon as
 * it is left, so the code has to be typed on top of it.
 */
class CodePad(private val service: AccessibilityService, private val onCode: (String) -> Unit) {
    private val window = FloatingWindow(service, R.layout.view_code_pad)
    private var code = ""

    /** Shows the keys. [problem] says why the last code did not work. */
    fun ask(problem: String? = null) {
        val text = listOfNotNull(problem, service.getString(R.string.pad_help)).joinToString("\n")
        show(service.getString(R.string.clear_sound_code_title), text, withKeys = true)
        type("")
    }

    /** Shows only a message in place of the keys. */
    fun tell(title: Int, text: Int) = show(service.getString(title), service.getString(text), withKeys = false)

    fun close() = window.close()

    private fun show(title: String, text: String, withKeys: Boolean) {
        val pad = window.open { pad ->
            addKeys(pad.findViewById(R.id.pad_keys))
            pad.findViewById<View>(R.id.pad_close).setOnClickListener { close() }
        }
        pad.findViewById<TextView>(R.id.pad_title).text = title
        pad.findViewById<TextView>(R.id.pad_text).text = text
        pad.findViewById<View>(R.id.pad_input).visibility = if (withKeys) View.VISIBLE else View.GONE
    }

    private fun type(text: String) {
        code = text
        window.view?.findViewById<TextView>(R.id.pad_code)?.text = text.padEnd(CODE_LENGTH, '–')
        if (text.length == CODE_LENGTH) onCode(text)
    }

    private fun addKeys(grid: GridLayout) {
        val context = grid.context
        val density = context.resources.displayMetrics.density
        val gap = (KEY_GAP_DP * density).toInt()
        for (key in KEYS) {
            val button = if (key == BACKSPACE) {
                ImageButton(context).apply {
                    setImageResource(R.drawable.ic_backspace)
                    contentDescription = context.getString(R.string.delete)
                }
            } else {
                TextView(context, null, 0, R.style.PadKey).apply { text = key.toString() }
            }
            button.setBackgroundResource(R.drawable.bg_key)
            button.setOnClickListener {
                if (key == BACKSPACE) type(code.dropLast(1)) else if (code.length < CODE_LENGTH) type(code + key)
            }
            val place = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
            place.width = 0
            place.height = (KEY_HEIGHT_DP * density).toInt()
            place.setMargins(gap, gap, gap, gap)
            grid.addView(button, place)
        }
    }

    private companion object {
        const val CODE_LENGTH = 6
        const val BACKSPACE = '<'
        const val KEYS = "12345<67890"
        const val KEY_HEIGHT_DP = 46
        const val KEY_GAP_DP = 3
    }
}

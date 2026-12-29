package io.github.exulansis404.callrecorder.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import io.github.exulansis404.callrecorder.R

/** Builds a screen out of sections, switches and tappable rows. */
class OptionList(private val container: ViewGroup) {
    private val inflater = LayoutInflater.from(container.context)

    fun clear() = container.removeAllViews()

    fun section(title: Int) {
        val view = inflater.inflate(R.layout.row_section, container, false) as TextView
        view.setText(title)
        container.addView(view)
    }

    fun text(text: Int) = text(container.context.getString(text))

    fun text(text: String) {
        val view = inflater.inflate(R.layout.row_text, container, false) as TextView
        view.text = text
        container.addView(view)
    }

    /** [onChange] returns whether the new value was accepted. A locked switch is grey and does nothing. */
    fun switch(title: Int, text: Int?, checked: Boolean, locked: Boolean = false, onChange: (Boolean) -> Boolean) {
        val view = row(title, text?.let(container.context::getString))
        if (locked) view.alpha = LOCKED_ALPHA
        val toggle = view.findViewById<Switch>(R.id.option_switch)
        toggle.visibility = View.VISIBLE
        toggle.isChecked = checked
        if (!locked) view.setOnClickListener { if (onChange(!toggle.isChecked)) toggle.toggle() }
    }

    fun action(title: Int, text: String?, icon: Int? = null, onClick: (() -> Unit)? = null) {
        val view = row(title, text)
        if (icon != null) {
            view.findViewById<ImageView>(R.id.option_icon).apply {
                setImageResource(icon)
                visibility = View.VISIBLE
            }
        }
        if (onClick != null) view.setOnClickListener { onClick() }
    }

    fun action(title: String, text: String?, icon: Int?, onClick: () -> Unit) {
        action(R.string.app_name, text, icon, onClick)
        container.getChildAt(container.childCount - 1).findViewById<TextView>(R.id.option_title).text = title
    }

    /** Shows what a row in Android's settings looks like and where to tap it. */
    fun picture(title: String, withSwitch: Boolean = false, tapSwitch: Boolean = false, times: Int = 1) {
        val view = inflater.inflate(R.layout.row_picture, container, false)
        view.findViewById<TextView>(R.id.picture_title).text = title
        if (withSwitch) view.findViewById<View>(R.id.picture_switch).visibility = View.VISIBLE
        if (times > 1) view.findViewById<TextView>(R.id.picture_times).text = "×$times"
        val target = view.findViewById<View>(if (tapSwitch) R.id.picture_switch else R.id.picture_title)
        target.setBackgroundResource(R.drawable.bg_highlight)
        view.findViewById<View>(if (tapSwitch) R.id.picture_switch_tap else R.id.picture_title_tap).visibility = View.VISIBLE
        container.addView(view)
    }

    private fun row(title: Int, text: String?): View {
        val view = inflater.inflate(R.layout.row_option, container, false)
        view.findViewById<TextView>(R.id.option_title).setText(title)
        view.findViewById<TextView>(R.id.option_text).apply {
            this.text = text
            visibility = if (text == null) View.GONE else View.VISIBLE
        }
        container.addView(view)
        return view
    }

    private companion object {
        const val LOCKED_ALPHA = 0.5f
    }
}

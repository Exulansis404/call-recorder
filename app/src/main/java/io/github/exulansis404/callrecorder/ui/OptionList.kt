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

    /** Where new rows go: the screen itself or the newest card. */
    private var target = container

    fun clear() {
        container.removeAllViews()
        target = container
    }

    /** Puts the following rows on a card of their own. */
    fun card() {
        target = inflater.inflate(R.layout.view_card, container, false) as ViewGroup
        container.addView(target)
    }

    fun section(title: Int) {
        val view = inflater.inflate(R.layout.row_section, target, false) as TextView
        view.setText(title)
        target.addView(view)
    }

    fun text(text: Int) = text(container.context.getString(text))

    fun text(text: String) {
        val view = inflater.inflate(R.layout.row_text, target, false) as TextView
        view.text = text
        target.addView(view)
    }

    /** [onChange] returns whether the new value was accepted. A locked switch is grey and does nothing. */
    fun switch(title: Int, text: Int?, checked: Boolean, locked: Boolean = false, onChange: (Boolean) -> Boolean) {
        setSwitch(row(container.context.getString(title), text?.let(container.context::getString)), checked, locked, onChange)
    }

    /** A switch with a free-text title, for something named at run time such as an app. */
    fun switch(title: String, text: String?, checked: Boolean, onChange: (Boolean) -> Boolean) {
        setSwitch(row(title, text), checked, locked = false, onChange)
    }

    private fun setSwitch(view: View, checked: Boolean, locked: Boolean, onChange: (Boolean) -> Boolean) {
        if (locked) view.alpha = LOCKED_ALPHA
        val toggle = view.findViewById<Switch>(R.id.option_switch)
        toggle.visibility = View.VISIBLE
        toggle.isChecked = checked
        if (!locked) view.setOnClickListener { if (onChange(!toggle.isChecked)) toggle.toggle() }
    }

    /** Opens another screen. [lead] is a picture in front of the title. */
    fun link(title: Int, text: String?, lead: Int, onClick: () -> Unit) {
        action(title, text, R.drawable.ic_next, onClick)
        lead(lead)
    }

    /** Puts a picture in front of the newest row. */
    fun lead(icon: Int) = leadView().run { setImageResource(icon); visibility = View.VISIBLE }

    fun lead(icon: android.graphics.drawable.Drawable) = leadView().run { setImageDrawable(icon); visibility = View.VISIBLE }

    private fun leadView() = target.getChildAt(target.childCount - 1).findViewById<ImageView>(R.id.option_lead)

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
        target.getChildAt(target.childCount - 1).findViewById<TextView>(R.id.option_title).text = title
    }

    /** Shows what a row in Android's settings looks like and where to tap it. */
    fun picture(title: String, withSwitch: Boolean = false, tapSwitch: Boolean = false, times: Int = 1) {
        val view = inflater.inflate(R.layout.row_picture, target, false)
        view.findViewById<TextView>(R.id.picture_title).text = title
        if (withSwitch) view.findViewById<View>(R.id.picture_switch).visibility = View.VISIBLE
        if (times > 1) view.findViewById<TextView>(R.id.picture_times).text = "×$times"
        val tapped = view.findViewById<View>(if (tapSwitch) R.id.picture_switch else R.id.picture_title)
        tapped.setBackgroundResource(R.drawable.bg_highlight)
        view.findViewById<View>(if (tapSwitch) R.id.picture_switch_tap else R.id.picture_title_tap).visibility = View.VISIBLE
        target.addView(view)
    }

    private fun row(title: Int, text: String?) = row(container.context.getString(title), text)

    private fun row(title: CharSequence, text: String?): View {
        val view = inflater.inflate(R.layout.row_option, target, false)
        view.findViewById<TextView>(R.id.option_title).text = title
        view.findViewById<TextView>(R.id.option_text).apply {
            this.text = text
            visibility = if (text == null) View.GONE else View.VISIBLE
        }
        target.addView(view)
        return view
    }

    private companion object {
        const val LOCKED_ALPHA = 0.5f
    }
}

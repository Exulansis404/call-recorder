package io.github.exulansis404.callrecorder.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Recording

/** Shows recordings grouped by day. */
class RecordingAdapter(private val onFavourite: (Recording) -> Unit) : BaseAdapter() {

    var items: List<Recording> = emptyList()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    /** The chosen recordings, or null when tapping a recording plays it. */
    var selection: Set<Long>? = null
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun getCount() = items.size

    override fun getItem(position: Int) = items[position]

    override fun getItemId(position: Int) = items[position].id

    override fun hasStableIds() = true

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(parent.context)
            .inflate(R.layout.row_recording, parent, false)
            .apply { tag = Row(this) }
        val day = Format.day(parent.context, items[position].startedAt)
        val isFirstOfDay = position == 0 || Format.day(parent.context, items[position - 1].startedAt) != day
        (view.tag as Row).show(items[position], day.takeIf { isFirstOfDay })
        return view
    }

    private inner class Row(private val view: View) {
        private val row = view.findViewById<View>(R.id.row)
        private val day = view.findViewById<TextView>(R.id.day)
        private val icon = view.findViewById<ImageView>(R.id.icon)
        private val badge = view.findViewById<View>(R.id.icon_badge)
        private val name = view.findViewById<TextView>(R.id.name)
        private val details = view.findViewById<TextView>(R.id.details)
        private val duration = view.findViewById<TextView>(R.id.duration)
        private val favourite = view.findViewById<ImageButton>(R.id.favourite)

        fun show(recording: Recording, dayTitle: String?) {
            day.text = dayTitle
            day.visibility = if (dayTitle == null) View.GONE else View.VISIBLE
            val selected = selection?.contains(recording.id)
            showIcon(recording.source, selected)
            row.isSelected = selected == true
            name.text = Format.title(view.context, recording)
            details.text = Format.details(view.context, recording)
            duration.text = Format.duration(recording.durationMs)
            favourite.setImageResource(if (recording.favourite) R.drawable.ic_star else R.drawable.ic_star_outline)
            favourite.isSelected = recording.favourite
            favourite.setOnClickListener { onFavourite(recording) }
            // While choosing, a tap on the star chooses the recording like the rest of the row.
            favourite.isClickable = selected == null
        }

        /** The app with a small phone on it, a phone, or whether the recording is chosen. */
        private fun showIcon(source: CallSource, selected: Boolean?) {
            val app = if (selected == null) SourceIcon.of(view.context, source) else null
            badge.visibility = if (app == null) View.GONE else View.VISIBLE
            icon.setBackgroundResource(if (app == null) R.drawable.bg_avatar else 0)
            when {
                app != null -> icon.setImageBitmap(app)
                selected == true -> icon.setImageResource(R.drawable.ic_done)
                selected == false -> icon.setImageResource(R.drawable.ic_circle)
                else -> icon.setImageResource(R.drawable.ic_call)
            }
        }
    }
}

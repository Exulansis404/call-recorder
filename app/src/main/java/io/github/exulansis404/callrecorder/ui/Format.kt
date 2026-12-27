package io.github.exulansis404.callrecorder.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.data.Direction
import io.github.exulansis404.callrecorder.data.Recording
import java.util.Date

/** Turns recording details into text for the screen. */
object Format {

    fun title(context: Context, recording: Recording): String =
        recording.name ?: recording.number ?: context.getString(recording.source.label)

    fun details(context: Context, recording: Recording): String = listOfNotNull(
        DateFormat.getTimeFormat(context).format(Date(recording.startedAt)),
        context.getString(recording.source.label),
        when (recording.direction) {
            Direction.INCOMING -> context.getString(R.string.incoming)
            Direction.OUTGOING -> context.getString(R.string.outgoing)
            Direction.UNKNOWN -> null
        },
    ).joinToString(" · ")

    fun day(context: Context, time: Long): String = when {
        DateUtils.isToday(time) -> context.getString(R.string.today)
        DateUtils.isToday(time + DateUtils.DAY_IN_MILLIS) -> context.getString(R.string.yesterday)
        else -> DateUtils.formatDateTime(
            context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY,
        )
    }

    fun duration(milliseconds: Long): String = DateUtils.formatElapsedTime(milliseconds / 1000)
}

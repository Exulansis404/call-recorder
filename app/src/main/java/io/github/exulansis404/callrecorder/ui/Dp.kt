package io.github.exulansis404.callrecorder.ui

import android.content.Context

/** Converts dp to pixels. */
fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

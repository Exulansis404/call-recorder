package io.github.exulansis404.callrecorder.ui

import io.github.exulansis404.callrecorder.R

/** The ready-made colour themes. [id] is what gets stored, so it must not change. */
enum class Palette(val id: String, val label: Int, val style: Int) {
    AURORA("aurora", R.string.palette_aurora, R.style.AppTheme_Aurora),
    NEON("neon", R.string.palette_neon, R.style.AppTheme),
    TEAL("teal", R.string.palette_teal, R.style.AppTheme_Teal),
    SUNSET("sunset", R.string.palette_sunset, R.style.AppTheme_Sunset),
    FOREST("forest", R.string.palette_forest, R.style.AppTheme_Forest),
    ROSE("rose", R.string.palette_rose, R.style.AppTheme_Rose),
    BLACK("black", R.string.palette_black, R.style.AppTheme_Black),
    ;

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: AURORA
    }
}

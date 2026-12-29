package io.github.exulansis404.callrecorder.ui

import android.content.Context
import android.content.res.Configuration
import io.github.exulansis404.callrecorder.data.Settings

/** The language and the light or dark look that the user has chosen in the app. */
object Appearance {
    fun wrap(context: Context): Context {
        val base = Languages.wrap(context)
        val night = when (Settings.themeMode(base)) {
            Settings.THEME_DARK -> Configuration.UI_MODE_NIGHT_YES
            Settings.THEME_SYSTEM -> return base
            else -> Configuration.UI_MODE_NIGHT_NO
        }
        val changed = Configuration(base.resources.configuration)
        changed.uiMode = (changed.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return base.createConfigurationContext(changed)
    }
}

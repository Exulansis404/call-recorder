package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import io.github.exulansis404.callrecorder.R
import java.util.Locale

/** The languages of the app. Since Android 13 the system remembers the choice, before that the app does. */
object Languages {
    /** Keep in step with res/xml/locales.xml. */
    private val tags = listOf("en", "bn", "hi", "ur", "ar", "es", "fr", "pt", "de", "ru", "in", "tr", "zh")

    fun name(context: Context): String = nameOf(context.resources.configuration.locales[0].language)

    /** Applies the choice on Android versions that do not do it themselves. */
    fun wrap(context: Context): Context {
        val tag = if (Build.VERSION.SDK_INT >= 33) "" else stored(context)
        if (tag.isEmpty()) return context
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList(locale))
        return context.createConfigurationContext(configuration)
    }

    fun choose(activity: Activity) {
        val chosen = chosen(activity)
        val labels = listOf(activity.getString(R.string.language_system)) + tags.map(::nameOf)
        AlertDialog.Builder(activity)
            .setTitle(R.string.language)
            .setSingleChoiceItems(labels.toTypedArray(), tags.indexOf(chosen) + 1) { dialog, index ->
                dialog.dismiss()
                val tag = tags.getOrElse(index - 1) { "" }
                if (tag != chosen) choose(activity, tag)
            }
            .show()
    }

    private fun choose(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            // Android restarts the open screens itself.
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            preferences(activity).edit().putString("language", tag).apply()
            activity.recreate()
        }
    }

    /** The tag of the chosen language, or an empty text for the language of the phone. */
    fun chosen(context: Context): String = if (Build.VERSION.SDK_INT >= 33) {
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        if (locales.isEmpty) "" else locales[0].language
    } else {
        stored(context)
    }

    private fun stored(context: Context) = preferences(context).getString("language", null).orEmpty()

    private fun preferences(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun nameOf(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
    }
}

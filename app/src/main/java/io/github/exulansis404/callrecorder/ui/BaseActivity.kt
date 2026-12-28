package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Settings

/** Shared behaviour of all screens: space for the system bars, the back button and the app lock. */
abstract class BaseActivity : Activity() {
    private lateinit var root: View
    private lateinit var shownPalette: Palette
    private var shownMode = Settings.THEME_SYSTEM
    private var shownLanguage = ""

    /** Forces light or dark when the user has overridden the system appearance. */
    override fun attachBaseContext(systemContext: Context) {
        val newBase = Languages.wrap(systemContext)
        val mode = Settings.themeMode(newBase)
        if (mode == Settings.THEME_SYSTEM) {
            super.attachBaseContext(newBase)
            return
        }
        val night = if (mode == Settings.THEME_DARK) {
            Configuration.UI_MODE_NIGHT_YES
        } else {
            Configuration.UI_MODE_NIGHT_NO
        }
        val override = Configuration(newBase.resources.configuration)
        override.uiMode = (override.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        super.attachBaseContext(newBase.createConfigurationContext(override))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        shownPalette = Palette.of(app.settings.palette)
        shownMode = app.settings.themeMode
        shownLanguage = Languages.chosen(this)
        setTheme(shownPalette.style)
        super.onCreate(savedInstanceState)
    }

    /** A colour of the current theme, such as `R.attr.accent`. */
    protected fun themeColor(attr: Int): Int = TypedValue().also { theme.resolveAttribute(attr, it, true) }.data

    override fun setContentView(layoutResID: Int) {
        super.setContentView(layoutResID)
        root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        root.setOnApplyWindowInsetsListener { view, insets ->
            applyInsets(view, insets)
            insets
        }
        findViewById<View>(R.id.back)?.setOnClickListener { finish() }
        if (app.settings.appLock) window.addFlags(FLAG_SECURE)
    }

    override fun setTitle(title: CharSequence?) {
        super.setTitle(title)
        findViewById<TextView>(R.id.title)?.text = title
    }

    override fun onStart() {
        super.onStart()
        visibleScreens++
        // Screens further back were drawn before the settings were changed.
        val changed = shownPalette != Palette.of(app.settings.palette) || shownMode != app.settings.themeMode ||
            shownLanguage != Languages.chosen(this)
        if (changed) recreate()
        val locked = app.settings.appLock && !unlocked
        root.visibility = if (locked) View.INVISIBLE else View.VISIBLE
        if (locked && !askingToUnlock) askToUnlock()
    }

    override fun onStop() {
        super.onStop()
        visibleScreens--
        if (visibleScreens == 0 && !askingToUnlock && !isChangingConfigurations) unlocked = false
    }

    @Deprecated("The replacement is not part of the Android framework.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQUEST_UNLOCK) return
        askingToUnlock = false
        if (resultCode == RESULT_OK) {
            unlocked = true
            root.visibility = View.VISIBLE
        } else {
            finishAffinity()
        }
    }

    /** Shows Android's own fingerprint or screen lock prompt. */
    @Suppress("DEPRECATION") // Works the same on every supported version.
    private fun askToUnlock() {
        val prompt = getSystemService(KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent(getString(R.string.unlock_title), null)
        if (prompt == null) {
            // The screen lock was removed, so there is nothing left to check against.
            unlocked = true
            root.visibility = View.VISIBLE
            return
        }
        askingToUnlock = true
        startActivityForResult(prompt, REQUEST_UNLOCK)
    }

    @Suppress("DEPRECATION")
    private fun applyInsets(view: View, insets: WindowInsets) {
        if (Build.VERSION.SDK_INT >= 30) {
            val space = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime(),
            )
            view.setPadding(space.left, space.top, space.right, space.bottom)
        } else {
            view.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
            )
        }
    }

    protected companion object {
        const val REQUEST_UNLOCK = 1000

        /** Set when the user turns the lock on, so it does not ask right away. */
        var unlocked = false

        private var askingToUnlock = false
        private var visibleScreens = 0
    }
}

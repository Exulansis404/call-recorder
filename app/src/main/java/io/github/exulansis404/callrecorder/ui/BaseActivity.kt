package io.github.exulansis404.callrecorder.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Settings

/** Shared behaviour of all screens: space for the system bars, the back button and the app lock. */
abstract class BaseActivity : Activity() {
    private lateinit var root: View
    private lateinit var shownPalette: Palette
    private var shownMode = Settings.THEME_SYSTEM
    private var shownLanguage = ""

    /** Changes to the theme that only this screen has. */
    protected open val themeOverlay: Int? = null

    /** What the back gesture does instead of closing the screen, or null. */
    protected var backAction: (() -> Unit)? = null
        set(value) {
            field = value
            if (Build.VERSION.SDK_INT < 33) return
            (backCallback as OnBackInvokedCallback?)?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
            backCallback = value?.let { action -> OnBackInvokedCallback { action() } }?.also {
                onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it)
            }
        }
    private var backCallback: Any? = null

    override fun attachBaseContext(systemContext: Context) = super.attachBaseContext(Appearance.wrap(systemContext))

    @Deprecated("Android versions before 16 still call it.")
    override fun onBackPressed() {
        backAction?.invoke() ?: super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        shownPalette = Palette.of(app.settings.palette)
        shownMode = app.settings.themeMode
        shownLanguage = Languages.chosen(this)
        setTheme(shownPalette.style)
        themeOverlay?.let { theme.applyStyle(it, true) }
        super.onCreate(savedInstanceState)
    }

    /** A colour of the current theme, such as `R.attr.accent`. */
    protected fun themeColor(attr: Int): Int = TypedValue().also { theme.resolveAttribute(attr, it, true) }.data

    /** The lock is on and nothing has unlocked it yet — so no screen should open behind the prompt. */
    protected val isLocked: Boolean get() = app.settings.appLock && !unlocked

    /**
     * Explains why a switch couldn't be turned on, and what to do about it, in a popup. With an
     * action, a button takes the user straight to the fix. Nothing is turned on silently.
     */
    protected fun refuse(message: Int, title: Int = R.string.setup_needed, action: Int? = null, onAction: (() -> Unit)? = null) {
        val builder = android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(R.string.close, null)
        if (action != null && onAction != null) builder.setPositiveButton(action) { _, _ -> onAction() }
        builder.show()
    }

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
        // Hide the content at once; the unlock prompt is shown from onResume (see below).
        root.visibility = if (app.settings.appLock && !unlocked) View.INVISIBLE else View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        // The device-credential prompt must be launched while this screen is actually resumed, not
        // from onStart. Launched too early, Android queues it behind this window, which then shows
        // a blank screen until the user backs out — only then does the prompt come forward.
        val locked = app.settings.appLock && !unlocked
        root.visibility = if (locked) View.INVISIBLE else View.VISIBLE
        if (locked && !askingToUnlock && !isFinishing) askToUnlock()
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

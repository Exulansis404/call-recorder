package io.github.exulansis404.callrecorder.ui

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import io.github.exulansis404.callrecorder.app

/**
 * A small window at the top of the screen, over whatever app is open. It never takes the focus, it
 * cannot see what is below it, and it can be dragged out of the way.
 */
class FloatingWindow(private val service: AccessibilityService, private val layout: Int) {
    private val windows = service.getSystemService(WindowManager::class.java)

    /** What is on the screen now, or null. */
    var view: View? = null
        private set

    /** Puts the window on the screen unless it is there already. [prepare] sets up a new one. */
    @SuppressLint("InflateParams") // A window has no parent.
    fun open(prepare: (View) -> Unit): View = view ?: run {
        val themed = ContextThemeWrapper(Appearance.wrap(service), Palette.of(service.app.settings.palette).style)
        val created = LayoutInflater.from(themed).inflate(layout, null)
        val params = position()
        prepare(created)
        makeMovable(created, params)
        windows.addView(created, params)
        view = created
        created
    }

    fun close() {
        // Android may already have taken it away together with the service.
        view?.let { runCatching { windows.removeView(it) } }
        view = null
    }

    private fun position(): LayoutParams {
        val metrics = service.resources.displayMetrics
        val margin = (MARGIN_DP * metrics.density).toInt()
        val params = LayoutParams(
            minOf(metrics.widthPixels, (MAX_WIDTH_DP * metrics.density).toInt()) - 2 * margin,
            LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = margin
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Measured from the very top, because Android is not consistent about the status bar.
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.y += windows.maximumWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
        }
        return params
    }

    @SuppressLint("ClickableViewAccessibility") // Moving is only a convenience.
    private fun makeMovable(moved: View, params: LayoutParams) {
        var start = 0f
        var top = 0
        moved.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    start = event.rawY
                    top = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    params.y = maxOf(0, top + (event.rawY - start).toInt())
                    if (view === moved) windows.updateViewLayout(moved, params)
                }
            }
            true
        }
    }

    private companion object {
        const val MAX_WIDTH_DP = 480
        const val MARGIN_DP = 8
    }
}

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
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

/**
 * A small keypad that floats over Android's pairing screen. That screen forgets its code as soon as
 * it is left, so the code has to be typed on top of it. The keypad never takes the focus, and it
 * cannot see what is below it.
 */
class CodePad(private val service: AccessibilityService, private val onCode: (String) -> Unit) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var code = ""

    /** Shows the keys. [problem] says why the last code did not work. */
    fun ask(problem: String? = null) {
        val text = listOfNotNull(problem, service.getString(R.string.pad_help)).joinToString("\n")
        show(service.getString(R.string.clear_sound_code_title), text, withKeys = true)
        type("")
    }

    /** Shows only a message in place of the keys. */
    fun tell(title: Int, text: Int) = show(service.getString(title), service.getString(text), withKeys = false)

    fun close() {
        // Android may already have taken it away together with the service.
        view?.let { runCatching { windows.removeView(it) } }
        view = null
    }

    private fun show(title: String, text: String, withKeys: Boolean) {
        val pad = view ?: create().also { view = it }
        pad.findViewById<TextView>(R.id.pad_title).text = title
        pad.findViewById<TextView>(R.id.pad_text).text = text
        pad.findViewById<View>(R.id.pad_input).visibility = if (withKeys) View.VISIBLE else View.GONE
    }

    private fun type(text: String) {
        code = text
        view?.findViewById<TextView>(R.id.pad_code)?.text = text.padEnd(CODE_LENGTH, '–')
        if (text.length == CODE_LENGTH) onCode(text)
    }

    @SuppressLint("InflateParams") // A window has no parent.
    private fun create(): View {
        val themed = ContextThemeWrapper(Appearance.wrap(service), Palette.of(service.app.settings.palette).style)
        val pad = LayoutInflater.from(themed).inflate(R.layout.view_code_pad, null)
        val density = service.resources.displayMetrics.density
        val params = LayoutParams(
            minOf(service.resources.displayMetrics.widthPixels, (MAX_WIDTH_DP * density).toInt()) - (2 * MARGIN_DP * density).toInt(),
            LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = (MARGIN_DP * density).toInt()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Measured from the very top, because Android is not consistent about the status bar.
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.y += windows.maximumWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
        }
        addKeys(pad.findViewById(R.id.pad_keys), (KEY_HEIGHT_DP * density).toInt(), (KEY_GAP_DP * density).toInt())
        pad.findViewById<View>(R.id.pad_close).setOnClickListener { close() }
        makeMovable(pad, params)
        windows.addView(pad, params)
        return pad
    }

    private fun addKeys(grid: GridLayout, height: Int, gap: Int) {
        val context = grid.context
        for (key in KEYS) {
            val button = if (key == BACKSPACE) {
                ImageButton(context).apply {
                    setImageResource(R.drawable.ic_backspace)
                    contentDescription = context.getString(R.string.delete)
                }
            } else {
                TextView(context, null, 0, R.style.PadKey).apply { text = key.toString() }
            }
            button.setBackgroundResource(R.drawable.bg_key)
            button.setOnClickListener {
                if (key == BACKSPACE) type(code.dropLast(1)) else if (code.length < CODE_LENGTH) type(code + key)
            }
            val place = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
            place.width = 0
            place.height = height
            place.setMargins(gap, gap, gap, gap)
            grid.addView(button, place)
        }
    }

    /** The top of the pad can be dragged when it covers something. */
    @SuppressLint("ClickableViewAccessibility") // Moving is only a convenience.
    private fun makeMovable(pad: View, params: LayoutParams) {
        var start = 0f
        var top = 0
        pad.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    start = event.rawY
                    top = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    params.y = maxOf(0, top + (event.rawY - start).toInt())
                    if (view === pad) windows.updateViewLayout(pad, params)
                }
            }
            true
        }
    }

    private companion object {
        const val CODE_LENGTH = 6
        const val BACKSPACE = '<'
        const val KEYS = "12345<67890"
        const val MAX_WIDTH_DP = 480
        const val MARGIN_DP = 8
        const val KEY_HEIGHT_DP = 46
        const val KEY_GAP_DP = 3
    }
}

package io.github.exulansis404.callrecorder.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.sin

/**
 * A row of soft bars that rise and fall like a voice. Decorative: it shows that recording is live.
 * It stops when detached and honours the system's reduced-motion setting.
 */
class WaveformView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = RectF()
    private var phase = 0f
    private var tint = 0xFFFFFFFF.toInt()

    /** How tall the bars reach; 1f when recording, lower when idle. */
    var energy = 1f
        set(value) {
            field = value.coerceIn(0.12f, 1f)
            invalidate()
        }

    private val animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 1400
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    fun setTint(color: Int) {
        tint = color
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!reducedMotion()) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val count = max(1, (width / dp(6f)).toInt())
        val gap = dp(2.5f)
        val barWidth = (width - gap * (count - 1)) / count
        val maxH = height.toFloat()
        paint.color = tint
        for (i in 0 until count) {
            val wave = (sin(phase + i * 0.55f) * 0.5f + 0.5f)
            val h = maxH * (0.18f + 0.82f * wave * energy)
            val left = i * (barWidth + gap)
            val top = (maxH - h) / 2f
            bar.set(left, top, left + barWidth, top + h)
            val r = barWidth / 2f
            canvas.drawRoundRect(bar, r, r, paint)
        }
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun reducedMotion(): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}

package io.github.exulansis404.callrecorder.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import io.github.exulansis404.callrecorder.data.CallSource

/**
 * The picture of a messaging app: its own icon as this phone shows it, or a drawn one when the app
 * is not installed any more.
 */
object SourceIcon {
    const val SIZE_DP = 44

    private val cache = HashMap<CallSource, Bitmap>()

    /** Null for calls that do not belong to a known app. */
    fun of(context: Context, source: CallSource): Bitmap? {
        val drawn = shapes[source] ?: return null
        return cache.getOrPut(source) {
            val size = context.dp(SIZE_DP)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val installed = source.packages.firstNotNullOfOrNull { installedIcon(context, it) }
            if (installed != null) {
                installed.setBounds(0, 0, size, size)
                installed.draw(canvas)
            } else {
                drawn.draw(canvas, size)
            }
            bitmap
        }
    }

    private fun installedIcon(context: Context, name: String) = try {
        context.packageManager.getApplicationIcon(name)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** A shape in a square of 48 by 48 with two letters on it. */
    private class Shape(val letters: String, val color: Long, val outline: Path.() -> Unit) {
        fun draw(canvas: Canvas, size: Int) {
            val path = Path().apply(outline).apply { transform(Matrix().apply { setScale(size / BOX, size / BOX) }) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = this@Shape.color.toInt()
                pathEffect = CornerPathEffect(size / 12f)
            }
            canvas.drawPath(path, paint)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = size * 0.38f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            canvas.drawText(letters, size / 2f, size / 2f - (text.ascent() + text.descent()) / 2, text)
        }
    }

    private fun Path.polygon(vararg points: Float) {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
        close()
    }

    private const val BOX = 48f

    private val shapes = mapOf(
        CallSource.WHATSAPP to Shape("Wa", 0xFF1FA855) { addCircle(24f, 24f, 23f, Path.Direction.CW) },
        CallSource.MESSENGER to Shape("Me", 0xFF8B3DF5) { polygon(24f, 0f, 46f, 12f, 46f, 36f, 24f, 48f, 2f, 36f, 2f, 12f) },
        CallSource.INSTAGRAM to Shape("In", 0xFFD6336C) { polygon(2f, 2f, 46f, 2f, 46f, 46f, 2f, 46f) },
        CallSource.TELEGRAM to Shape("Te", 0xFF1D7FB8) { polygon(24f, -1f, 49f, 24f, 24f, 49f, -1f, 24f) },
        CallSource.SIGNAL to Shape("Si", 0xFF3B5BDB) { polygon(24f, 0f, 45f, 6f, 45f, 28f, 24f, 48f, 3f, 28f, 3f, 6f) },
        CallSource.IMO to Shape("im", 0xFF0B7285) { addRoundRect(0f, 8f, 48f, 40f, 16f, 16f, Path.Direction.CW) },
        CallSource.VIBER to Shape("Vi", 0xFF6741D9) {
            addRoundRect(3f, 2f, 45f, 46f, floatArrayOf(21f, 21f, 21f, 21f, 4f, 4f, 4f, 4f), Path.Direction.CW)
        },
    )
}

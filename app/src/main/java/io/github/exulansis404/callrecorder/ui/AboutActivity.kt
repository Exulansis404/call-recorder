package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.data.CreatorInfo

/** The About screen: the app, who made it, and a way to support it. */
class AboutActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.about)
        val box = findViewById<LinearLayout>(R.id.options).apply { setPadding(dp(24), dp(8), dp(24), dp(24)) }

        // ---- the app ----
        box.addView(centeredImage(R.mipmap.ic_launcher, 72))
        box.addView(centeredText("CallShed", 30f, R.color.ink, bold = true, topDp = 10))
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: ""
        box.addView(centeredText(getString(R.string.app_version, version), 13f, R.color.ink_soft, topDp = 2))
        box.addView(centeredText(CreatorInfo.TAGLINE, 14f, R.color.ink_soft, topDp = 14))

        // ---- the creator ----
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = getDrawable(R.drawable.bg_card)
            setPadding(dp(20), dp(22), dp(20), dp(22))
        }
        card.addView(centeredText(getString(R.string.created_by), 11f, R.color.ink_soft, letterSpacing = 0.25f))
        val monogram = TextView(this).apply {
            text = CreatorInfo.NAME.take(1)
            textSize = 26f
            setTextColor(getColor(R.color.on_accent))
            gravity = Gravity.CENTER
            background = getDrawable(R.drawable.bg_monogram)
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60)).apply { topMargin = dp(14) }
        }
        card.addView(monogram)
        card.addView(centeredText(CreatorInfo.NAME, 24f, R.color.ink, bold = true, topDp = 10))
        card.addView(centeredText(CreatorInfo.ROLE.uppercase(), 11f, R.color.accent, topDp = 2, letterSpacing = 0.18f))
        if (CreatorInfo.EMAIL.isNotBlank()) {
            val email = centeredText(CreatorInfo.EMAIL, 15f, R.color.accent, topDp = 16).apply {
                background = getDrawable(R.drawable.bg_button_soft)
                setPadding(dp(18), dp(10), dp(18), dp(10))
                setOnClickListener { writeEmail() }
                setOnLongClickListener { copy(CreatorInfo.EMAIL); true }
            }
            card.addView(email)
            card.addView(centeredText(getString(R.string.tap_write_hold_copy), 10f, R.color.ink_soft, topDp = 6))
        }
        box.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(18) })

        // ---- support ----
        findViewById<TextView>(R.id.action).apply {
            visibility = View.VISIBLE
            setText(R.string.support_cta)
            setOnClickListener { startActivity(Intent(this@AboutActivity, DonateActivity::class.java)) }
        }
        box.addView(centeredText(getString(R.string.made_note), 12f, R.color.ink_soft, topDp = 22))
    }

    private fun writeEmail() = try {
        startActivity(
            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${CreatorInfo.EMAIL}"))
                .putExtra(Intent.EXTRA_SUBJECT, "CallShed"),
        )
    } catch (_: ActivityNotFoundException) {
        copy(CreatorInfo.EMAIL)
    }

    private fun copy(text: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("CallShed", text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun centeredImage(res: Int, sizeDp: Int) = ImageView(this).apply {
        setImageResource(res)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply { gravity = Gravity.CENTER_HORIZONTAL }
    }

    private fun centeredText(
        text: String, size: Float, color: Int, bold: Boolean = false, topDp: Int = 0, letterSpacing: Float = 0f,
    ) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(getColor(color))
        gravity = Gravity.CENTER
        this.letterSpacing = letterSpacing
        if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(topDp) }
    }
}

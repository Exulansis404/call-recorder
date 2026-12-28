package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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

/** "Support CallShed": a few ways to send the developer a small thank-you. */
class DonateActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.support)
        val box = findViewById<LinearLayout>(R.id.options).apply { setPadding(dp(20), dp(8), dp(20), dp(24)) }

        box.addView(center(TextView(this).apply { text = "♥"; textSize = 32f; setTextColor(themeColor(R.attr.accent)) }))
        box.addView(heading(getString(R.string.support)))
        box.addView(paragraph(getString(R.string.support_intro)))

        method("bKash", 0xFFE2136E.toInt(), getString(R.string.send_money), CreatorInfo.BKASH, box) {
            openApp("com.bKash.customerapp", CreatorInfo.BKASH)
        }
        method("Nagad", 0xFFEC1C24.toInt(), getString(R.string.send_money), CreatorInfo.NAGAD, box) {
            openApp("com.konasl.nagad", CreatorInfo.NAGAD)
        }
        method("PayPal", 0xFF003087.toInt(), getString(R.string.paypal_gift), CreatorInfo.PAYPAL, box) {
            open(CreatorInfo.PAYPAL)
        }

        box.addView(paragraph(getString(R.string.thank_you)).apply { setPadding(0, dp(10), 0, 0) })
    }

    /** Adds a method card; [value] blank shows a "Coming soon" chip and disables the row. */
    private fun method(name: String, brand: Int, label: String, value: String, box: LinearLayout, onClick: () -> Unit) {
        val enabled = value.isNotBlank()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = getDrawable(R.drawable.bg_card)
            setPadding(dp(16), dp(14), dp(14), dp(14))
            if (enabled) setOnClickListener { onClick() }
        }
        val badge = TextView(this).apply {
            text = name.take(1)
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (enabled) brand else (brand and 0x00FFFFFF) or 0x66000000)
            }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        row.addView(badge)
        val text = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        text.addView(TextView(this).apply { this.text = name; textSize = 16f; setTextColor(themeColor(R.attr.ink)) })
        text.addView(TextView(this).apply {
            this.text = if (enabled) "$label  ·  $value" else label
            textSize = 13f
            setTextColor(themeColor(R.attr.ink_soft))
        })
        row.addView(text)
        if (enabled) {
            row.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_save)
                contentDescription = getString(R.string.copy)
                setOnClickListener { copy(value) }
                setPadding(dp(8), dp(8), dp(8), dp(8))
            })
        } else {
            row.addView(TextView(this).apply {
                setText(R.string.coming_soon)
                textSize = 11f
                setTextColor(themeColor(R.attr.ink_soft))
                background = getDrawable(R.drawable.bg_chip)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            })
        }
        box.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
    }

    private fun openApp(pkg: String, number: String) {
        copy(number)
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) startActivity(launch)
        Toast.makeText(this, R.string.number_copied, Toast.LENGTH_LONG).show()
    }

    private fun open(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
    }

    private fun copy(text: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("CallShed", text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun center(view: View) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        addView(view)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun heading(text: String) = TextView(this).apply {
        this.text = text
        textSize = 26f
        gravity = Gravity.CENTER
        setTextColor(themeColor(R.attr.ink))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }
    }

    private fun paragraph(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.2f)
        setTextColor(themeColor(R.attr.ink_soft))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
    }
}

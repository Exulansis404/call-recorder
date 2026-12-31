package io.github.exulansis404.callrecorder.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.github.exulansis404.callrecorder.R

/** A plain, scrollable help page: a title and a block of text. Used for the root and Shizuku guides. */
class GuideActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        val title = intent.getIntExtra(EXTRA_TITLE, R.string.app_name)
        val body = intent.getIntExtra(EXTRA_BODY, 0)
        setTitle(title)
        val options = OptionList(findViewById(R.id.options))
        options.card()
        // When asked, show the phone this guide is for, so steps feel matched to the user.
        if (intent.getBooleanExtra(EXTRA_DEVICE, false)) {
            options.text(getString(R.string.guide_for_phone, Device.label))
        }
        if (body != 0) options.text(body)
    }

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_BODY = "body"
        private const val EXTRA_DEVICE = "device"

        fun open(context: Context, title: Int, body: Int, showDevice: Boolean = false) {
            context.startActivity(
                Intent(context, GuideActivity::class.java)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_BODY, body)
                    .putExtra(EXTRA_DEVICE, showDevice)
            )
        }
    }
}

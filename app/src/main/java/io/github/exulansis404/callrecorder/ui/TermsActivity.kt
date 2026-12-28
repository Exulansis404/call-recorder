package io.github.exulansis404.callrecorder.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app

/** Explains how to record responsibly. Nothing is recorded before the user has agreed. */
class TermsActivity : BaseActivity() {
    private lateinit var options: OptionList
    private var ticked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.terms_title)
        options = OptionList(findViewById(R.id.options))
        ticked = savedInstanceState?.getBoolean(STATE_TICKED) ?: false
        show()
        if (!app.settings.agreed) findViewById<TextView>(R.id.action).apply {
            setText(R.string.terms_continue)
            visibility = View.VISIBLE
            setOnClickListener { agree() }
        }
        findViewById<View>(R.id.back).setOnClickListener { leave() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_TICKED, ticked)
    }

    @Deprecated("The replacement needs Android 13.")
    override fun onBackPressed() = leave()

    /** Leaving without agreeing closes the app. */
    private fun leave() = if (app.settings.agreed) finish() else finishAffinity()

    private fun agree() {
        if (!ticked) {
            Toast.makeText(this, R.string.terms_tick, Toast.LENGTH_SHORT).show()
            return
        }
        app.settings.agreed = true
        finish()
    }

    private fun show() {
        options.action(R.string.language, Languages.name(this), R.drawable.ic_next) { Languages.choose(this) }
        options.text(R.string.terms_lead)
        options.section(R.string.terms_promise)
        options.text(bullets(PROMISES))
        options.section(R.string.terms_telling)
        options.text(R.string.terms_telling_text)
        options.section(R.string.terms_law)
        options.text(bullets(LAWS))
        options.text(R.string.terms_law_note)
        options.section(R.string.terms_who)
        options.text(R.string.terms_who_text)
        getString(R.string.terms_translation).let { if (it.isNotEmpty()) options.text(it) }
        if (!app.settings.agreed) options.switch(R.string.terms_agree, null, ticked) {
            ticked = it
            true
        }
    }

    private fun bullets(texts: List<Int>) = texts.joinToString("\n\n") { "• " + getString(it) }

    private companion object {
        const val STATE_TICKED = "ticked"
        val PROMISES = listOf(
            R.string.terms_promise_own, R.string.terms_promise_law, R.string.terms_promise_ask,
            R.string.terms_promise_harm, R.string.terms_promise_share, R.string.terms_promise_spy,
        )
        val LAWS = listOf(
            R.string.terms_law_bd, R.string.terms_law_in, R.string.terms_law_gb,
            R.string.terms_law_us, R.string.terms_law_ae, R.string.terms_law_de,
        )
    }
}

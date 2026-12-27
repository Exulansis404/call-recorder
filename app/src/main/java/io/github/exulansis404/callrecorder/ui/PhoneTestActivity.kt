package io.github.exulansis404.callrecorder.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.record.SourceTest

/** Tries all audio sources during a real call and keeps the one that hears the most. */
class PhoneTestActivity : BaseActivity() {
    private lateinit var options: OptionList
    private lateinit var button: TextView
    private var running = false
    private val refresh = { showButton() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.test_phone)
        options = OptionList(findViewById(R.id.options))
        options.text(R.string.test_intro)
        button = findViewById(R.id.action)
        button.visibility = View.VISIBLE
        button.setOnClickListener { startTest() }
    }

    override fun onStart() {
        super.onStart()
        RecorderService.state.add(refresh)
        showButton()
    }

    override fun onStop() {
        super.onStop()
        RecorderService.state.remove(refresh)
    }

    private fun startTest() {
        running = RecorderService.instance?.testSources(::showResults) ?: false
        showButton()
    }

    private fun showResults(results: List<SourceTest.Result>, finished: Boolean) {
        if (isDestroyed) return
        options.clear()
        options.text(R.string.test_intro)
        for (result in results) {
            val text = if (result.works) {
                getString(R.string.test_level, loudness(result.decibels))
            } else {
                getString(R.string.test_blocked)
            }
            options.action(audioSourceName(result.audioSource), text)
        }
        if (finished) {
            running = false
            val best = results.filter { it.works }.maxByOrNull { it.decibels }
            options.text(
                if (best == null) {
                    getString(R.string.test_failed)
                } else {
                    getString(R.string.test_done, getString(audioSourceName(best.audioSource)))
                },
            )
        }
        showButton()
    }

    private fun showButton() {
        val inCall = RecorderService.instance?.hasCall == true
        button.isEnabled = inCall && !running
        button.alpha = if (button.isEnabled) 1f else 0.5f
        button.text = when {
            running -> getString(R.string.test_running)
            inCall -> getString(R.string.test_start)
            else -> getString(R.string.test_waiting)
        }
    }

    /** Maps -70 dB (barely anything) to 0 % and -10 dB (loud speech) to 100 %. */
    private fun loudness(decibels: Double) = ((decibels + 70) / 60 * 100).toInt().coerceIn(1, 100)
}

package io.github.exulansis404.callrecorder.ui

import android.accessibilityservice.AccessibilityService
import android.view.View
import android.widget.TextView
import io.github.exulansis404.callrecorder.R

/** Asks during a call whether to record it. */
class RecordPrompt(service: AccessibilityService, private val onAnswer: (record: Boolean) -> Unit) {
    private val window = FloatingWindow(service, R.layout.view_record_prompt)

    val isOpen: Boolean
        get() = window.view != null

    /** [call] says who the call is with. It can be called again when more is known. */
    fun ask(call: String) {
        val prompt = window.open { prompt ->
            prompt.findViewById<View>(R.id.prompt_record).setOnClickListener { answer(true) }
            prompt.findViewById<View>(R.id.prompt_skip).setOnClickListener { answer(false) }
        }
        prompt.findViewById<TextView>(R.id.prompt_call).text = call
    }

    fun close() = window.close()

    private fun answer(record: Boolean) {
        close()
        onAnswer(record)
    }
}

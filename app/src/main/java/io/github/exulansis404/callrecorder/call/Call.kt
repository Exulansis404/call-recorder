package io.github.exulansis404.callrecorder.call

import io.github.exulansis404.callrecorder.data.CallSource
import io.github.exulansis404.callrecorder.data.Direction

/** A call in progress. Details can arrive after the call has started. */
class Call(val isPhone: Boolean) {
    val startedAt = System.currentTimeMillis()

    /** Null while it is still unclear which app an internet call belongs to. */
    var source: CallSource? = if (isPhone) CallSource.PHONE else null
    var direction = Direction.UNKNOWN
    var number: String? = null
    var name: String? = null

    /** The user started this recording by hand, so the automatic rules do not apply. */
    var requestedByUser = false

    /**
     * Takes over what a messaging app shows as the other person. For somebody who is not saved that
     * is a number. Returns whether it was news.
     */
    fun setCaller(text: String): Boolean {
        // Messaging apps wrap numbers in invisible marks that keep them left to right.
        val caller = text.filterNot { it.category == CharCategory.FORMAT }.replace('\u00A0', ' ').trim()
        if (caller.isEmpty() || name != null || number != null) return false
        if (looksLikeNumber(caller)) number = caller else name = caller
        return true
    }

    private fun looksLikeNumber(text: String) =
        text.all { it.isDigit() || it in "+-() " } && text.count { it.isDigit() } >= MIN_DIGITS

    private companion object {
        const val MIN_DIGITS = 6
    }
}

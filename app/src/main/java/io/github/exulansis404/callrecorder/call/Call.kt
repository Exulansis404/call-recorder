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
}

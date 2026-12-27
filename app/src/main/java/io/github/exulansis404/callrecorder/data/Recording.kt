package io.github.exulansis404.callrecorder.data

enum class Direction { UNKNOWN, INCOMING, OUTGOING }

data class Recording(
    val id: Long,
    val startedAt: Long,
    val durationMs: Long,
    val source: CallSource,
    val direction: Direction,
    val number: String?,
    val name: String?,
    val note: String,
    val favourite: Boolean,
)

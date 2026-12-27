package io.github.exulansis404.callrecorder

/** A minimal change notifier. Main thread only. */
class Signal {
    private val listeners = LinkedHashSet<() -> Unit>()

    fun add(listener: () -> Unit) {
        listeners += listener
    }

    fun remove(listener: () -> Unit) {
        listeners -= listener
    }

    fun emit() = listeners.toList().forEach { it() }
}

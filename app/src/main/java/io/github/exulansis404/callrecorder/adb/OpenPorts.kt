package io.github.exulansis404.callrecorder.adb

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * Finds the ports on which something on this phone accepts connections. It is the way to Wireless
 * debugging on phones that do not announce it to apps. Takes a few seconds and stays on the phone.
 */
object OpenPorts {
    /** Android picks the port of Wireless debugging from this range. */
    private val range = 32_768..60_999
    private const val THREADS = 4
    private const val TIMEOUT_MS = 200

    fun find(): List<Int> {
        val pool = Executors.newFixedThreadPool(THREADS)
        return try {
            range.chunked(range.count() / THREADS + 1)
                .map { part -> pool.submit(Callable { part.filter(::isOpen) }) }
                .flatMap { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    private fun isOpen(port: Int) = try {
        Socket().use { it.connect(InetSocketAddress(AdbManager.LOOPBACK, port), TIMEOUT_MS) }
        true
    } catch (_: Exception) {
        false
    }
}

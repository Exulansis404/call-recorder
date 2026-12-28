package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Finds the port of one of Android's own Wireless-debugging services on this phone, which it
 * announces on the local network while the matching screen is open. The connection itself always
 * uses the loopback address, so nothing leaves the phone.
 */
object AdbDiscovery {
    const val PAIRING = "_adb-tls-pairing._tcp"
    const val CONNECT = "_adb-tls-connect._tcp"

    /** Returns the port, or null if the service did not appear within [timeoutMs]. */
    fun findPort(context: Context, serviceType: String, timeoutMs: Long): Int? {
        val manager = context.getSystemService(NsdManager::class.java) ?: return null
        val ports = ArrayBlockingQueue<Int>(1)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit

            @Suppress("DEPRECATION") // The replacement needs Android 14.
            override fun onServiceFound(info: NsdServiceInfo) {
                runCatching { manager.resolveService(info, Resolver(ports)) }
            }
        }
        return try {
            manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
            ports.poll(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
    }

    /** Every service needs its own listener. */
    private class Resolver(private val ports: ArrayBlockingQueue<Int>) : NsdManager.ResolveListener {
        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit

        @Suppress("DEPRECATION") // The replacement needs Android 14.
        override fun onServiceResolved(info: NsdServiceInfo) {
            if (isThisPhone(info.host)) ports.offer(info.port)
        }
    }

    /** Another phone on the same Wi-Fi may announce the same service. */
    private fun isThisPhone(address: InetAddress?) =
        address != null && runCatching { NetworkInterface.getByInetAddress(address) != null }.getOrDefault(false)
}

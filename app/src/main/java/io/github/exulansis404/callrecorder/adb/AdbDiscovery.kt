package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.util.concurrent.CountDownLatch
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
        val found = CountDownLatch(1)
        var port = 0

        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceResolved(info: NsdServiceInfo) {
                port = info.port
                found.countDown()
            }
        }
        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                runCatching { manager.resolveService(info, resolveListener) }
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }

        return try {
            manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            if (found.await(timeoutMs, TimeUnit.MILLISECONDS)) port else null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { manager.stopServiceDiscovery(discoveryListener) }
        }
    }
}

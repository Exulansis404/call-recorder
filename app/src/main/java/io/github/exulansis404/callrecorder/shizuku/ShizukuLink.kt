package io.github.exulansis404.callrecorder.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import rikka.shizuku.Shizuku

/** Connects to the optional Shizuku app, which can record both sides of a call clearly. */
class ShizukuLink(context: Context) {

    enum class State { UNSUPPORTED, NOT_INSTALLED, NOT_RUNNING, NOT_ALLOWED, READY }

    private val arguments = Shizuku.UserServiceArgs(ComponentName(context.packageName, CallCaptureService::class.java.name))
        .daemon(false)
        .processNameSuffix("capture")
        .version(1)

    private var connection: ServiceConnection? = null

    /** Starts the capture process. [onReady] is called on the main thread, or never if it fails. */
    fun connect(onReady: (ICallCapture) -> Unit) {
        disconnect()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                if (connection === this && binder != null) onReady(ICallCapture.Stub.asInterface(binder))
            }

            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        this.connection = connection
        runCatching { Shizuku.bindUserService(arguments, connection) }
    }

    fun disconnect() {
        val old = connection ?: return
        connection = null
        runCatching { Shizuku.unbindUserService(arguments, old, true) }
    }

    companion object {
        const val PACKAGE = "moe.shizuku.privileged.api"

        fun state(context: Context): State = when {
            Build.VERSION.SDK_INT < 31 -> State.UNSUPPORTED
            !Shizuku.pingBinder() -> if (isInstalled(context)) State.NOT_RUNNING else State.NOT_INSTALLED
            isAllowed() -> State.READY
            else -> State.NOT_ALLOWED
        }

        fun requestPermission() {
            runCatching { Shizuku.requestPermission(0) }
        }

        private fun isAllowed() =
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

        private fun isInstalled(context: Context) =
            runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess
    }
}

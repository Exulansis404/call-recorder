package io.github.exulansis404.callrecorder.shizuku

import android.annotation.TargetApi
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.os.Process

/** Identifies the capture process as Android's shell, the user it runs as. */
@TargetApi(31)
class ShellContext(base: Context) : ContextWrapper(base) {
    private val owner = if (Process.myUid() == 0) "root" else "com.android.shell"

    override fun getPackageName() = owner

    override fun getOpPackageName() = owner

    override fun getAttributionSource(): AttributionSource =
        AttributionSource.Builder(Process.myUid()).setPackageName(owner).build()

    override fun getDeviceId() = 0

    override fun getApplicationContext(): Context = this
}

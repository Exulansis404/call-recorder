package io.github.exulansis404.callrecorder.adb

import io.github.exulansis404.callrecorder.data.CallSource

/**
 * Reads, from a privileged (root/Shizuku) shell, the same two things the accessibility service
 * would see: which messaging app is showing an ongoing call notification (and who the call is
 * with), and which app is on screen. Pure parsing, so it can be tested without a device.
 */
object CallScan {
    data class Notif(val source: CallSource, val caller: String?, val incoming: Boolean)

    const val FG_MARK = "@@FOREGROUND@@"

    /** One shell line that gives both the call notifications and the app on screen. */
    val COMMAND =
        "dumpsys notification --noredact 2>/dev/null; echo $FG_MARK; " +
            "dumpsys activity activities 2>/dev/null | grep -iE 'ResumedActivity' "

    private const val RECORD = "NotificationRecord("
    private val packageName = Regex("""pkg=(\S+)""")
    private val title = Regex("""android\.title=\w+ \((.+)\)""")
    private val fullScreen = Regex("""fullScreenIntent=(\S+)""")
    private val resumed = Regex("""\{[^}]*\s([a-zA-Z0-9_.]+)/""")
    private val signsOfCall = listOf("category=call", "android.callType=", "android.showChronometer=Boolean (true)")

    private val messagingPackages =
        CallSource.messagingApps.flatMap { it.packages.asList() }.toSet()

    /** Splits a scan into the notification part and the foreground part. */
    fun notificationOf(dump: String) = notification(dump.substringBefore(FG_MARK))
    fun foregroundOf(dump: String) = foreground(dump.substringAfter(FG_MARK, ""))

    /** The first ongoing call notification from a messaging app. */
    fun notification(dump: String): Notif? = dump.split(RECORD).drop(1).firstNotNullOfOrNull { record ->
        // After this comes the lock-screen copy, which carries no name.
        val own = record.substringBefore("publicNotification=")
        val pkg = packageName.find(own)?.groupValues?.get(1) ?: return@firstNotNullOfOrNull null
        if (pkg !in messagingPackages) return@firstNotNullOfOrNull null
        val source = CallSource.ofPackage(pkg) ?: return@firstNotNullOfOrNull null
        if (signsOfCall.none { it in own }) return@firstNotNullOfOrNull null
        val caller = title.find(own)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        val incoming = fullScreen.find(own)?.groupValues?.get(1)?.let { it != "null" } ?: false
        Notif(source, caller, incoming)
    }

    /** The messaging app on screen, if any. */
    fun foreground(dump: String): CallSource? =
        resumed.find(dump)?.groupValues?.get(1)?.let { CallSource.ofPackage(it) }
}

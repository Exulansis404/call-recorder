package io.github.exulansis404.callrecorder.capture

import io.github.exulansis404.callrecorder.data.CallSource

/**
 * Finds out who a messaging call is with, from the notification that the messaging app shows during
 * the call. Only the title of that one notification leaves this process.
 */
object CallerFinder {
    private const val RECORD = "NotificationRecord("
    private const val CHECK_MS = 2_000L
    private const val ATTEMPTS = 60

    private val packages = CallSource.messagingApps.flatMap { it.packages.asList() }.toSet()
    private val packageName = Regex("""pkg=(\S+)""")
    private val title = Regex("""android\.title=\w+ \((.+)\)""")
    private val signsOfCall = listOf("category=call", "android.callType=", "android.showChronometer=Boolean (true)")

    /** Blocks until the messaging app shows a name or number. Null if that does not happen. */
    fun waitForCaller(): String? {
        repeat(ATTEMPTS) {
            runCatching { find() }.getOrNull()?.let { return it }
            Thread.sleep(CHECK_MS)
        }
        return null
    }

    private fun find(): String? {
        val process = ProcessBuilder("dumpsys", "notification", "--noredact").redirectErrorStream(true).start()
        return find(process.inputStream.bufferedReader().readText())
    }

    fun find(dump: String): String? = dump.split(RECORD).drop(1).firstNotNullOfOrNull { record ->
        // After this comes what may be shown on the lock screen, which has no name.
        val own = record.substringBefore("publicNotification=")
        val isCall = packageName.find(own)?.groupValues?.get(1) in packages && signsOfCall.any { it in own }
        if (isCall) title.find(own)?.groupValues?.get(1)?.trim()?.ifEmpty { null } else null
    }
}

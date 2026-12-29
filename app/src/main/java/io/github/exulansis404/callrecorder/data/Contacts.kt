package io.github.exulansis404.callrecorder.data

import android.Manifest.permission.READ_CALL_LOG
import android.Manifest.permission.READ_CONTACTS
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract.PhoneLookup

/** Looks up who a phone call was with. */
object Contacts {

    fun nameOf(context: Context, number: String?): String? {
        if (number.isNullOrBlank() || context.checkSelfPermission(READ_CONTACTS) != PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    class LoggedCall(val number: String?, val startedAt: Long, val answered: Boolean)

    /** The newest call in the call log that began after [since]. */
    fun canReadCallLog(context: Context) =
        context.checkSelfPermission(READ_CALL_LOG) == PERMISSION_GRANTED

    fun lastCallSince(context: Context, since: Long): LoggedCall? {
        if (!canReadCallLog(context)) return null
        return context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION),
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(since.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { if (it.moveToFirst()) LoggedCall(it.getString(0)?.ifBlank { null }, it.getLong(1), it.getLong(2) > 0) else null }
    }
}

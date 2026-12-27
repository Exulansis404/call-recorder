package io.github.exulansis404.callrecorder.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import io.github.exulansis404.callrecorder.app
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Read-only access to single recordings, for apps the user shares them with. */
class RecordingProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        return ParcelFileDescriptor.open(store.file(ContentUris.parseId(uri)), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? {
        val recording = store.find(ContentUris.parseId(uri)) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val values = columns.map { column ->
            when (column) {
                OpenableColumns.DISPLAY_NAME -> fileName(requireNotNull(context), recording)
                OpenableColumns.SIZE -> store.file(recording.id).length()
                else -> null
            }
        }
        return MatrixCursor(columns, 1).apply { addRow(values) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    private val store: RecordingStore
        get() = requireNotNull(context).app.store

    companion object {
        const val MIME_TYPE = "audio/aac"

        fun uri(context: Context, id: Long): Uri =
            ContentUris.withAppendedId(Uri.parse("content://${context.packageName}.recordings"), id)

        fun fileName(context: Context, recording: Recording): String {
            val who = recording.name ?: recording.number ?: context.getString(recording.source.label)
            val time = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date(recording.startedAt))
            return "${who.replace(Regex("[\\\\/:*?\"<>|]"), "_")} $time.aac"
        }
    }
}

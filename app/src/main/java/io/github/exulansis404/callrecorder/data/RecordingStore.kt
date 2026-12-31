package io.github.exulansis404.callrecorder.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.media.MediaMetadataRetriever
import io.github.exulansis404.callrecorder.Signal
import java.io.File
import java.util.concurrent.TimeUnit

enum class Filter { ALL, FAVOURITES, PHONE, APPS }

/** Keeps recording files in private storage and their details in a small database. */
class RecordingStore(context: Context) : SQLiteOpenHelper(context, "recordings.db", null, 1) {

    val changes = Signal()

    private val folder = File(context.filesDir, "recordings").apply { mkdirs() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE recordings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                duration INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL,
                direction INTEGER NOT NULL DEFAULT 0,
                number TEXT,
                name TEXT,
                note TEXT NOT NULL DEFAULT '',
                favourite INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX by_start ON recordings (started_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun file(id: Long) = File(folder, "$id.aac")

    /** Adds an unfinished recording. It stays out of the list until [finish] is called. */
    fun create(startedAt: Long, source: CallSource): Long = writableDatabase.insertOrThrow(
        "recordings",
        null,
        ContentValues().apply {
            put("started_at", startedAt)
            put("source", source.name)
        },
    )

    fun finish(id: Long, durationMs: Long) = update(id) { put("duration", durationMs) }

    fun setCall(id: Long, source: CallSource, direction: Direction, number: String?, name: String?) = update(id) {
        put("source", source.name)
        put("direction", direction.ordinal)
        put("number", number)
        put("name", name)
    }

    fun setFavourite(id: Long, favourite: Boolean) = update(id) { put("favourite", if (favourite) 1 else 0) }

    fun setNote(id: Long, note: String) = update(id) { put("note", note) }

    fun find(id: Long): Recording? =
        readableDatabase.query("recordings", null, "id = ?", arrayOf(id.toString()), null, null, null)
            .use { if (it.moveToFirst()) it.toRecording() else null }

    fun search(text: String, filter: Filter): List<Recording> {
        val where = StringBuilder("duration > 0")
        when (filter) {
            Filter.ALL -> Unit
            Filter.FAVOURITES -> where.append(" AND favourite = 1")
            Filter.PHONE -> where.append(" AND source = 'PHONE'")
            Filter.APPS -> where.append(" AND source != 'PHONE'")
        }
        val query = text.trim()
        val args = if (query.isEmpty()) {
            null
        } else {
            where.append(" AND (name LIKE ?1 OR number LIKE ?1 OR note LIKE ?1 OR source LIKE ?1)")
            arrayOf("%$query%")
        }
        return readableDatabase
            .query("recordings", null, where.toString(), args, null, null, "started_at DESC")
            .use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.toRecording() } }
    }

    /** How many finished recordings there are, without loading them. */
    fun count(): Int = longOf("SELECT COUNT(*) FROM recordings WHERE duration > 0").toInt()

    /** How many different apps and the phone are represented, for the home dashboard. */
    fun sourceCount(): Int = longOf("SELECT COUNT(DISTINCT source) FROM recordings WHERE duration > 0").toInt()

    /** Total recorded milliseconds since [sinceMs], for the "this week" figure. */
    fun durationSince(sinceMs: Long): Long =
        longOf("SELECT COALESCE(SUM(duration),0) FROM recordings WHERE started_at >= $sinceMs")

    private fun longOf(sql: String): Long =
        readableDatabase.rawQuery(sql, null).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun delete(id: Long) = delete(listOf(id))

    fun delete(ids: List<Long>) {
        ids.forEach(::remove)
        changes.emit()
    }

    fun deleteOlderThan(days: Int) {
        if (days <= 0) return
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val old = ids("duration > 0 AND favourite = 0 AND started_at < $limit")
        old.forEach(::remove)
        if (old.isNotEmpty()) changes.emit()
    }

    /** Completes recordings that were cut off by a crash or an empty battery. */
    fun recoverInterrupted() = ids("duration = 0").forEach { id ->
        val duration = readDuration(file(id))
        if (duration > 0) finish(id, duration) else remove(id)
    }

    private fun readDuration(file: File): Long {
        if (file.length() == 0L) return 0
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } catch (_: RuntimeException) {
            0
        } finally {
            retriever.release()
        }
    }

    private fun ids(where: String): List<Long> =
        readableDatabase.query("recordings", arrayOf("id"), where, null, null, null, null)
            .use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.getLong(0) } }

    private fun remove(id: Long) {
        file(id).delete()
        writableDatabase.delete("recordings", "id = ?", arrayOf(id.toString()))
    }

    private inline fun update(id: Long, values: ContentValues.() -> Unit) {
        writableDatabase.update("recordings", ContentValues().apply(values), "id = ?", arrayOf(id.toString()))
        changes.emit()
    }

    private fun Cursor.toRecording() = Recording(
        id = getLong(0),
        startedAt = getLong(1),
        durationMs = getLong(2),
        source = CallSource.ofName(getString(3)),
        direction = Direction.entries[getInt(4)],
        number = getString(5),
        name = getString(6),
        note = getString(7),
        favourite = getInt(8) == 1,
    )
}

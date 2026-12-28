package io.github.exulansis404.callrecorder.update

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.exulansis404.callrecorder.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks CallShed's GitHub releases for a newer build and downloads it. It reads a small
 * version.json published with each release (no API rate limit), and falls back to the GitHub
 * API. It sends nothing but the request itself.
 */
object Updater {
    private const val OWNER_REPO = "Exulansis404/call-recorder"
    private const val VERSION_JSON = "https://github.com/$OWNER_REPO/releases/latest/download/version.json"
    private const val API_LATEST = "https://api.github.com/repos/$OWNER_REPO/releases/latest"
    private const val APK_NAME = "CallShed.apk"

    data class UpdateInfo(val code: Int, val name: String, val notes: String, val url: String)

    private val main = Handler(Looper.getMainLooper())

    /** A newer version than this one, if the last check found one. Main thread only. */
    var available: UpdateInfo? = null
        private set
    private var checkedAt = 0L

    /**
     * Looks for a newer version unless the last answer is younger than [maxAgeMs]. The recording
     * service can keep the app running for weeks, so an answer must not be kept for good.
     * Calls back on the main thread. [reached] is false when there was no connection.
     */
    fun check(maxAgeMs: Long, onResult: (reached: Boolean) -> Unit) {
        val age = SystemClock.elapsedRealtime() - checkedAt
        if (checkedAt != 0L && age < maxAgeMs) {
            onResult(true)
            return
        }
        Thread {
            val latest = runCatching { fromVersionFile() }.getOrNull() ?: runCatching { fromApi() }.getOrNull()
            main.post {
                if (latest != null) {
                    checkedAt = SystemClock.elapsedRealtime()
                    available = latest.takeIf { it.code > BuildConfig.VERSION_CODE }
                }
                onResult(latest != null)
            }
        }.start()
    }

    private fun fromVersionFile(): UpdateInfo {
        val o = JSONObject(readText(VERSION_JSON))
        return UpdateInfo(o.getInt("code"), o.optString("name"), o.optString("notes"), o.optString("url"))
    }

    /** No explicit version code in the API, so a tag different from this build's name counts as newer. */
    private fun fromApi(): UpdateInfo? {
        val o = JSONObject(readText(API_LATEST))
        val tag = o.optString("tag_name").removePrefix("v")
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == APK_NAME } ?: return null
        val code = if (tag.isNotBlank() && tag != BuildConfig.VERSION_NAME) Int.MAX_VALUE else BuildConfig.VERSION_CODE
        val notes = o.optString("body").lines().filter { it.isNotBlank() }.take(8).joinToString("\n")
        return UpdateInfo(code, tag, notes, apk.optString("browser_download_url"))
    }

    /** Downloads the APK to the cache, reporting progress (0..1) on the main thread. */
    fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
        onDone: (File) -> Unit,
        onError: (String) -> Unit,
    ) {
        val appContext = context.applicationContext
        Thread {
            try {
                val dir = File(appContext.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val file = File(dir, "CallShed-${info.name}.apk")
                val connection = open(info.url)
                val total = connection.contentLength.toLong()
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            read += count
                            if (total > 0) main.post { onProgress((read.toFloat() / total).coerceIn(0f, 1f)) }
                        }
                    }
                }
                connection.disconnect()
                main.post { onDone(file) }
            } catch (e: Exception) {
                main.post { onError(e.message ?: "network error") }
            }
        }.start()
    }

    private fun readText(url: String): String = open(url).let { connection ->
        connection.inputStream.use { it.reader().readText() }.also { connection.disconnect() }
    }

    /** Opens a connection, following redirects by hand so GitHub's download CDN hop works. */
    private fun open(url: String, redirects: Int = 0): HttpURLConnection {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json, */*")
            setRequestProperty("User-Agent", "CallShed")
        }
        val code = connection.responseCode
        if (code in 301..308 && redirects < 5) {
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (location != null) return open(URL(URL(url), location).toString(), redirects + 1)
        }
        if (code !in 200..299) {
            connection.disconnect()
            throw java.io.IOException("HTTP $code")
        }
        return connection
    }
}

package io.github.exulansis404.callrecorder.account

import android.os.Handler
import android.os.Looper
import io.github.exulansis404.callrecorder.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Talks to CallShed's own server. Nothing about calls or recordings is ever sent. */
object AccountServer {
    sealed interface Answer {
        class Success(val json: JSONObject) : Answer

        /** [message] comes from the server and can be shown. It is null when there was no connection. */
        class Failure(val message: String?, val signedOut: Boolean) : Answer
    }

    private const val TIMEOUT_MS = 15_000
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun signInUrl(challenge: String) = "${BuildConfig.SERVER}/api/auth/start?challenge=$challenge"

    /** Calls back on the main thread. */
    fun post(path: String, token: String?, data: JSONObject, onAnswer: (Answer) -> Unit) = worker.execute {
        val answer = runCatching { send(path, token, data) }.getOrElse { Answer.Failure(null, signedOut = false) }
        main.post { onAnswer(answer) }
    }

    private fun send(path: String, token: String?, data: JSONObject): Answer {
        val connection = URL("${BuildConfig.SERVER}/api/$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("Content-Type", "application/json")
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            connection.outputStream.use { it.write(data.toString().toByteArray()) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val json = JSONObject(stream.use { it.reader().readText() })
            return if (code in 200..299) {
                Answer.Success(json)
            } else {
                Answer.Failure(json.optString("error").ifBlank { null }, signedOut = code == 401)
            }
        } finally {
            connection.disconnect()
        }
    }
}

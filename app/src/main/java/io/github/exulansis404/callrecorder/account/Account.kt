package io.github.exulansis404.callrecorder.account

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Base64
import io.github.exulansis404.callrecorder.BuildConfig
import io.github.exulansis404.callrecorder.Signal
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/** The signed-in customer and whether they may record. Main thread only. */
class Account(context: Context) {
    data class Plan(val id: String, val months: Int, val taka: String, val dollar: String)

    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    /** Names this phone to the server without giving away its real id. */
    @SuppressLint("HardwareIds")
    private val device = hash("callshed:" + Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID))

    private var token: String? = prefs.getString(TOKEN, null)
    private var details = JSONObject(prefs.getString(DETAILS, null) ?: "{}")
    private var license = License.read(details.optString("license"))
    private var refreshedAt = prefs.getLong(REFRESHED, 0)

    /** Fires when anything about the account changes. */
    val changes = Signal()

    val signedIn get() = token != null
    val mayRecord get() = signedIn && license?.isValid(device, System.currentTimeMillis()) == true

    val name: String get() = profile("name")
    val email: String get() = profile("email")
    val number: String get() = profile("number")

    /** One of "active", "approval", "none", "expired" and "blocked". */
    val state: String get() = details.optString("state")
    val plan: String get() = details.optString("plan")

    /** When the plan ends, [LIFETIME], or 0 if there is no end date. */
    val until: Long get() = details.optLong("until")
    val message: String get() = details.optString("message")
    val trialAvailable: Boolean get() = details.optBoolean("trial")

    /** "waiting", "rejected" or empty. */
    val payment: String get() = details.optString("payment")

    /** Empty until subscriptions are open. */
    val plans: List<Plan>
        get() = details.optJSONArray("plans")?.let { list ->
            List(list.length()) { list.getJSONObject(it) }.map {
                Plan(it.getString("id"), it.getInt("months"), it.getString("taka"), it.getString("dollar"))
            }
        }.orEmpty()

    /** Where to send the money, for every way to pay that is offered. */
    val payTo: Map<String, String>
        get() = details.optJSONObject("payTo")?.let { all ->
            PAYMENT_METHODS.associateWith { all.optString(it) }.filterValues { it.isNotBlank() }
        }.orEmpty()

    /** The web page that starts the sign-in. The secret stays here, so only this app can finish it. */
    fun beginSignIn(): String {
        val secret = Base64.encodeToString(ByteArray(32).also(SecureRandom()::nextBytes), URL_SAFE)
        prefs.edit().putString(SECRET, secret).apply()
        return AccountServer.signInUrl(hash(secret))
    }

    /** Every [onDone] gets null, an error to show, or an empty text when there was no connection. */
    fun finishSignIn(code: String, onDone: (error: String?) -> Unit) {
        val secret = prefs.getString(SECRET, null).orEmpty()
        prefs.edit().remove(SECRET).apply()
        send("auth/finish", onDone, "code" to code, "secret" to secret, "device" to device, "phone" to PHONE)
    }

    fun refresh(onDone: (error: String?) -> Unit = {}) = send("account", onDone)

    fun refreshIfOlderThan(age: Long) {
        val now = System.currentTimeMillis()
        if (signedIn && (now - refreshedAt > age || now < refreshedAt)) refresh()
    }

    fun startTrial(onDone: (error: String?) -> Unit) = send("account/trial", onDone)

    fun pay(plan: Plan, method: String, reference: String, onDone: (error: String?) -> Unit) =
        send("account/pay", onDone, "plan" to plan.id, "method" to method, "reference" to reference)

    fun report(text: String, onDone: (error: String?) -> Unit) = send(
        "account/report", onDone,
        "text" to text, "phone" to "$PHONE, Android ${Build.VERSION.RELEASE}", "version" to BuildConfig.VERSION_NAME,
    )

    fun signOut() {
        token?.let { AccountServer.post("account/signout", it, JSONObject()) {} }
        forget()
    }

    private fun send(path: String, onDone: (String?) -> Unit, vararg data: Pair<String, String>) {
        val sentWith = token
        AccountServer.post(path, sentWith, JSONObject(data.toMap())) { answer ->
            // Someone may have signed out or in while this was on its way.
            if (token == sentWith) onDone(accept(answer))
        }
    }

    private fun accept(answer: AccountServer.Answer): String? = when (answer) {
        is AccountServer.Answer.Success -> {
            if (answer.json.has("license")) remember(answer.json)
            null
        }
        is AccountServer.Answer.Failure -> {
            if (answer.signedOut) forget()
            answer.message.orEmpty()
        }
    }

    private fun remember(answer: JSONObject) {
        if (answer.has("token")) token = answer.remove("token") as String
        details = answer
        license = License.read(answer.optString("license"))
        refreshedAt = System.currentTimeMillis()
        prefs.edit().putString(TOKEN, token).putString(DETAILS, details.toString()).putLong(REFRESHED, refreshedAt).apply()
        changes.emit()
    }

    private fun forget() {
        token = null
        details = JSONObject()
        license = null
        prefs.edit().clear().apply()
        changes.emit()
    }

    private fun profile(field: String) = details.optJSONObject("account")?.optString(field).orEmpty()

    private fun hash(text: String) =
        Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()), URL_SAFE)

    companion object {
        const val LIFETIME = -1L
        val PAYMENT_METHODS = listOf("bkash", "bank", "paypal", "cash")

        private const val URL_SAFE = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        private const val TOKEN = "token"
        private const val DETAILS = "details"
        private const val REFRESHED = "refreshed"
        private const val SECRET = "secret"
        private val PHONE = "${Build.MANUFACTURER} ${Build.MODEL}"
    }
}

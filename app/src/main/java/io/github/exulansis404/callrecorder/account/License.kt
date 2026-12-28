package io.github.exulansis404.callrecorder.account

import android.util.Base64
import io.github.exulansis404.callrecorder.BuildConfig
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/** The server's signed answer to "may this phone record?". It can be trusted without internet. */
class License private constructor(
    private val device: String,
    private val allowed: Boolean,
    private val issued: Long,
    private val validUntil: Long,
) {
    fun isValid(device: String, now: Long) =
        allowed && device == this.device && now < validUntil && now > issued - CLOCK_TOLERANCE_MS

    companion object {
        private const val CLOCK_TOLERANCE_MS = 24 * 60 * 60 * 1000L
        private const val URL_SAFE = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

        /** Returns null when the text was not signed by the server. */
        fun read(text: String): License? = runCatching {
            val (payload, signature) = text.split('.')
            val key = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.decode(BuildConfig.LICENSE_KEY, Base64.DEFAULT)))
            val genuine = Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(payload.toByteArray())
                verify(toDer(Base64.decode(signature, URL_SAFE)))
            }
            check(genuine)
            val json = JSONObject(String(Base64.decode(payload, URL_SAFE)))
            License(
                json.getString("device"), json.getBoolean("allowed"), json.getLong("issued"), json.getLong("validUntil"),
            )
        }.getOrNull()

        /** The server sends the two numbers of a signature side by side. Java wants them wrapped in DER. */
        private fun toDer(raw: ByteArray): ByteArray {
            val body = listOf(raw.copyOfRange(0, raw.size / 2), raw.copyOfRange(raw.size / 2, raw.size))
                .map { BigInteger(1, it).toByteArray() }
                .map { byteArrayOf(0x02, it.size.toByte()) + it }
                .reduce(ByteArray::plus)
            return byteArrayOf(0x30, body.size.toByte()) + body
        }
    }
}

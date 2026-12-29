package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbStream
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.security.auth.x500.X500Principal

/**
 * CallShed's own ADB identity, kept on the phone. The library handles the pairing and the
 * encrypted connection; this subclass only supplies a stable key and certificate so that, once
 * the phone has approved CallShed, it stays approved and need not be paired again.
 */
class AdbManager private constructor(context: Context) : AbsAdbConnectionManager() {
    private val keyFile = File(context.filesDir, "adbkey")
    private val certFile = File(context.filesDir, "adbcert")
    private val privateKey: PrivateKey
    private val certificate: X509Certificate

    /** Stays the same until Wireless debugging is switched off. */
    @Volatile
    private var lastPort: Int? = null

    init {
        setApi(Build.VERSION.SDK_INT)
        setTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        if (keyFile.exists() && certFile.exists()) {
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            certificate = readCertificate(certFile.readBytes())
        } else {
            val generated = generate()
            privateKey = generated.first
            certificate = generated.second
            keyFile.writeBytes(privateKey.encoded)
            certFile.writeBytes(certificate.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey

    override fun getCertificate(): X509Certificate = certificate

    override fun getDeviceName(): String = "CallShed"

    /** Connects to this phone's Wireless debugging. Fails if it is off or CallShed is not paired. */
    fun connectToThisPhone(context: Context) {
        if (isConnected || tryPort(lastPort)) return
        val announced = AdbDiscovery.findPort(context, AdbDiscovery.CONNECT, SEARCH_TIMEOUT_MS)
        if (tryPort(announced) || OpenPorts.find().any(::tryPort)) return
        throw IOException("Wireless debugging is off, or CallShed is not paired")
    }

    private fun tryPort(port: Int?): Boolean {
        if (port == null) return false
        // The answer of connect() is false when another thread has connected in the meantime.
        val problem = runCatching { connect(LOOPBACK, port) }.exceptionOrNull()
        if (isConnected) {
            lastPort = port
            return true
        }
        Log.i(TAG, "No Wireless debugging on port $port: $problem")
        runCatching { disconnect() }
        return false
    }

    /** Pairs with the code that the phone shows now. Returns whether the phone accepted it. */
    fun pairWithThisPhone(context: Context, code: String): Boolean {
        val announced = AdbDiscovery.findPort(context, AdbDiscovery.PAIRING, SEARCH_TIMEOUT_MS)
        return tryPairing(announced, code) || OpenPorts.find().any { it != announced && tryPairing(it, code) }
    }

    private fun tryPairing(port: Int?, code: String): Boolean {
        if (port == null) return false
        // Anything else that listens on the phone may never answer.
        val attempt = FutureTask { pair(LOOPBACK, port, code) }
        Thread(attempt).start()
        return try {
            attempt.get(PAIRING_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            Log.i(TAG, "No pairing on port $port: $e")
            false
        }
    }

    /** Runs a command as Android's shell user. */
    fun openShell(context: Context, command: String): AdbStream {
        connectToThisPhone(context)
        return try {
            openStream(command)
        } catch (_: IOException) {
            // The connection was left over from before Wireless debugging was switched off.
            disconnect()
            connectToThisPhone(context)
            openStream(command)
        }
    }

    private fun generate(): Pair<PrivateKey, X509Certificate> {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, SecureRandom.getInstance("SHA1PRNG"))
        val pair = generator.generateKeyPair()

        val name = X500Principal("CN=CallShed")
        val from = Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        val to = Date(System.currentTimeMillis() + 50L * 365 * 24 * 60 * 60 * 1000)
        val builder = JcaX509v3CertificateBuilder(
            name, BigInteger.valueOf(System.currentTimeMillis()), from, to, name, pair.public,
        )
        val signer = JcaContentSignerBuilder("SHA512withRSA").build(pair.private)
        return pair.private to readCertificate(builder.build(signer).encoded)
    }

    /** Android's own reader is used, because the one in Bouncy Castle does not survive shrinking. */
    private fun readCertificate(bytes: ByteArray) =
        CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as X509Certificate

    companion object {
        const val LOOPBACK = "127.0.0.1"
        private const val TAG = "CallRecorder"
        private const val SEARCH_TIMEOUT_MS = 4_000L
        private const val CONNECT_TIMEOUT_MS = 5_000L
        private const val PAIRING_TIMEOUT_MS = 5_000L

        @Volatile
        private var instance: AdbManager? = null

        fun get(context: Context): AdbManager = instance ?: synchronized(this) {
            instance ?: AdbManager(context.applicationContext).also { instance = it }
        }
    }
}

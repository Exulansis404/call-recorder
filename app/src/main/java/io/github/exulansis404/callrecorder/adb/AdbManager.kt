package io.github.exulansis404.callrecorder.adb

import android.content.Context
import android.os.Build
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.security.auth.x500.X500Principal
import sun.security.x509.AlgorithmId
import sun.security.x509.CertificateAlgorithmId
import sun.security.x509.CertificateSerialNumber
import sun.security.x509.CertificateValidity
import sun.security.x509.CertificateVersion
import sun.security.x509.CertificateX509Key
import sun.security.x509.X500Name
import sun.security.x509.X509CertImpl
import sun.security.x509.X509CertInfo

/**
 * Earshot's own ADB identity, kept on the phone. The library handles the pairing and the
 * encrypted connection; this subclass only supplies a stable key and certificate so that, once
 * the phone has approved Earshot, it stays approved and need not be paired again.
 */
class AdbManager private constructor(context: Context) : AbsAdbConnectionManager() {
    private val keyFile = File(context.filesDir, "adbkey")
    private val certFile = File(context.filesDir, "adbcert")
    private val privateKey: PrivateKey
    private val certificate: X509Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        if (keyFile.exists() && certFile.exists()) {
            privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream()) as X509Certificate
        } else {
            val (key, cert) = generate()
            privateKey = key
            certificate = cert
            keyFile.writeBytes(key.encoded)
            certFile.writeBytes(cert.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey

    override fun getCertificate(): X509Certificate = certificate

    override fun getDeviceName(): String = "Earshot"

    private fun generate(): Pair<PrivateKey, X509Certificate> {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, SecureRandom.getInstance("SHA1PRNG"))
        val pair = generator.generateKeyPair()

        val subject = X500Name(X500Principal("CN=Earshot").name)
        val from = Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        val to = Date(System.currentTimeMillis() + 50L * 365 * 24 * 60 * 60 * 1000)
        val info = X509CertInfo()
        info.set(X509CertInfo.VERSION, CertificateVersion(CertificateVersion.V3))
        info.set(X509CertInfo.SERIAL_NUMBER, CertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis())))
        info.set(X509CertInfo.SUBJECT, subject)
        info.set(X509CertInfo.ISSUER, subject)
        info.set(X509CertInfo.KEY, CertificateX509Key(pair.public))
        info.set(X509CertInfo.VALIDITY, CertificateValidity(from, to))
        info.set(X509CertInfo.ALGORITHM_ID, CertificateAlgorithmId(AlgorithmId.get("SHA512withRSA")))

        val certificate = X509CertImpl(info)
        certificate.sign(pair.private, "SHA512withRSA")
        return pair.private to certificate
    }

    companion object {
        @Volatile
        private var instance: AdbManager? = null

        fun get(context: Context): AdbManager = instance ?: synchronized(this) {
            instance ?: AdbManager(context.applicationContext).also { instance = it }
        }
    }
}

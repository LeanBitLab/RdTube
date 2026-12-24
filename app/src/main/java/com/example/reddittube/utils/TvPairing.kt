package com.lean.reddittube.utils

import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Hands the phone's Reddit login to a TV on the same network. The TV listens on a random port and
 * shows a QR code holding its address and a one-time AES key; the phone encrypts the refresh token
 * with that key and sends it over a plain socket (raw sockets are not subject to the cleartext
 * policy). The TV only accepts a payload that decrypts with its key.
 */
object TvPairing {
    private const val MAX_PAYLOAD = 4096
    private const val IV_BYTES = 12
    private const val KEY_BYTES = 16

    fun newKey(): ByteArray = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    fun unhex(text: String): ByteArray? {
        if (text.isEmpty() || text.length % 2 != 0 || !text.all { it in "0123456789abcdef" }) return null
        return ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun encrypt(key: ByteArray, text: String): String {
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return hex(iv + cipher.doFinal(text.toByteArray()))
    }

    /** Null when the data is not valid hex, was tampered with, or was encrypted with another key. */
    fun decrypt(key: ByteArray, data: String): String? {
        val bytes = unhex(data) ?: return null
        if (bytes.size <= IV_BYTES) return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, bytes.copyOfRange(0, IV_BYTES)))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    fun qrMatrix(text: String, size: Int) = com.google.zxing.qrcode.QRCodeWriter().encode(
        text, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
        mapOf(com.google.zxing.EncodeHintType.MARGIN to 2)
    )

    fun link(host: String, port: Int, key: ByteArray) = "rdtube://pair?h=$host&p=$port&k=${hex(key)}"

    /** The phone only ever sends to a home-network address, so a forged link cannot point at the internet. */
    fun isPrivateIpv4(host: String): Boolean {
        val p = host.split(".").map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return p[0] == 10 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168)
    }

    fun localIpv4(): String? = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint } // point-to-point: a VPN, which the phone cannot reach
        .flatMap { it.inetAddresses.toList() }
        .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress

    /** Phone side. False when the TV is unreachable or rejected the payload. */
    fun send(host: String, port: Int, key: ByteArray, refreshToken: String, username: String): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = 10000
            s.getOutputStream().apply { write((encrypt(key, "$refreshToken\n$username") + "\n").toByteArray()); flush() }
            readLine(s) == "OK"
        }
    } catch (e: IOException) {
        false
    }

    private fun readLine(s: Socket): String? {
        val sb = StringBuilder()
        val input = s.getInputStream()
        while (sb.length <= MAX_PAYLOAD) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return sb.toString()
            sb.append(c.toChar())
        }
        return null
    }

    /** TV side: accepts one valid session, then closes itself. [onSession] runs on a background thread. */
    class Server(private val key: ByteArray, private val onSession: (refreshToken: String, username: String) -> Unit) : Closeable {
        private val socket = ServerSocket(0)
        private val used = java.util.concurrent.atomic.AtomicBoolean(false)
        val port: Int get() = socket.localPort

        fun start() {
            thread(isDaemon = true, name = "tv-pairing") {
                try {
                    // One thread per client, so a silent connection cannot hold up the real phone
                    while (true) {
                        val client = socket.accept()
                        thread(isDaemon = true, name = "tv-pairing-client") { if (handle(client)) close() }
                    }
                } catch (e: IOException) {
                    // closed by the screen or after a session, which is how this loop ends
                }
            }
        }

        private fun handle(client: Socket): Boolean = try {
            client.use { c ->
                c.soTimeout = 3000
                val parts = readLine(c)?.let { decrypt(key, it) }?.split("\n", limit = 2)
                // Only the first valid session counts, even if two phones race
                val ok = parts != null && parts.size == 2 && parts[0].isNotBlank() && used.compareAndSet(false, true)
                c.getOutputStream().apply { write((if (ok) "OK\n" else "ERR\n").toByteArray()); flush() }
                if (ok) onSession(parts!![0], parts[1])
                ok
            }
        } catch (e: IOException) {
            false
        }

        override fun close() {
            socket.close()
        }
    }
}

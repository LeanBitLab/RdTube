package com.lean.reddittube.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class TvPairingTest {
    @Test fun `encrypt then decrypt round trips`() {
        val key = TvPairing.newKey()
        assertEquals("token\nuser", TvPairing.decrypt(key, TvPairing.encrypt(key, "token\nuser")))
    }

    @Test fun `wrong key or tampered data is rejected`() {
        val data = TvPairing.encrypt(TvPairing.newKey(), "secret")
        assertNull(TvPairing.decrypt(TvPairing.newKey(), data))
        val flipped = data.dropLast(1) + (if (data.last() == '0') '1' else '0')
        assertNull(TvPairing.decrypt(TvPairing.newKey(), flipped))
        assertNull(TvPairing.decrypt(TvPairing.newKey(), "not hex"))
    }

    @Test fun `only home network addresses are accepted`() {
        listOf("192.168.1.40", "10.0.0.5", "172.16.3.4", "172.31.255.1").forEach { assertTrue(it, TvPairing.isPrivateIpv4(it)) }
        listOf("8.8.8.8", "172.32.0.1", "192.169.1.1", "example.com", "192.168.1", "192.168.1.256", "").forEach { assertFalse(it, TvPairing.isPrivateIpv4(it)) }
    }

    @Test fun `server stores the session sent with the right key and ignores the wrong key`() {
        val key = TvPairing.newKey()
        val got = CountDownLatch(1)
        var token = ""
        var user = ""
        val server = TvPairing.Server(key) { t, u -> token = t; user = u; got.countDown() }
        server.start()
        // positive control: a wrong key must not reach the callback, the right one must
        assertFalse(TvPairing.send("127.0.0.1", server.port, TvPairing.newKey(), "stolen", "x"))
        assertEquals(1L, got.count)
        assertTrue(TvPairing.send("127.0.0.1", server.port, key, "refresh123", "alice"))
        assertTrue(got.await(5, TimeUnit.SECONDS))
        assertEquals("refresh123", token)
        assertEquals("alice", user)
        server.close()
    }

    @Test fun `a silent connection does not block a real phone and only one session is taken`() {
        val key = TvPairing.newKey()
        val sessions = java.util.concurrent.atomic.AtomicInteger()
        val server = TvPairing.Server(key) { _, _ -> sessions.incrementAndGet() }
        server.start()
        // positive control: with one client at a time this connection holds the server for its whole timeout
        java.net.Socket("127.0.0.1", server.port).use {
            val started = System.nanoTime()
            assertTrue(TvPairing.send("127.0.0.1", server.port, key, "refresh123", "alice"))
            assertTrue("pairing waited ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 1_500_000_000L)
        }
        assertEquals(1, sessions.get())
        assertFalse(TvPairing.send("127.0.0.1", server.port, key, "second", "bob"))
        assertEquals(1, sessions.get())
        server.close()
    }

    @Test fun `the QR code decodes back to the pairing link`() {
        val link = TvPairing.link("192.168.1.40", 45123, TvPairing.newKey())
        val size = 520
        val m = TvPairing.qrMatrix(link, size)
        val pixels = IntArray(size * size) { i -> if (m[i % size, i / size]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(size, size, pixels)))
        assertEquals(link, com.google.zxing.qrcode.QRCodeReader().decode(bitmap).text)
    }
}

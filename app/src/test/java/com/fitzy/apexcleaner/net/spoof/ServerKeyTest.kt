package com.fitzy.apexcleaner.net.spoof

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerKeyTest {
    private val opts = "V4,dev-type tun,link-mtu 1541,cipher AES-128-CBC,auth SHA1,key-method 2,tls-server".toByteArray(Charsets.US_ASCII)
    private val r1 = ByteArray(32) { 0x11 }
    private val r2 = ByteArray(32) { 0x22 }
    private fun msg(vararg parts: ByteArray): ByteArray {
        val body = byteArrayOf(0, 0, 0, 0, 2) + parts.fold(ByteArray(0)) { a, p -> a + p }
        return body + byteArrayOf((opts.size shr 8).toByte(), opts.size.toByte()) + opts + byteArrayOf(0)
    }

    @Test fun shortLayoutParses() {
        val k = OvpnCrypto.parseServerKey(msg(r1, r2))!!
        assertEquals("short", k.layout)
        assertArrayEquals(r1, k.random1); assertArrayEquals(r2, k.random2)
    }

    @Test fun fullLayoutParses() {
        val k = OvpnCrypto.parseServerKey(msg(ByteArray(48) { 9 }, r1, r2))!!
        assertEquals("full", k.layout)
        assertArrayEquals(r1, k.random1); assertArrayEquals(r2, k.random2)
    }

    @Test fun truncatedOrWrongMethodIsNotAccepted() {
        val m = msg(r1, r2)
        assertNull(OvpnCrypto.parseServerKey(m.copyOf(m.size - 5)))
        m[4] = 1
        assertNull(OvpnCrypto.parseServerKey(m))
    }
}

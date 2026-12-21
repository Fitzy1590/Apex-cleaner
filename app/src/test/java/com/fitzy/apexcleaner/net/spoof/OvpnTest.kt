package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.Packets
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.spec.PKCS8EncodedKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OvpnTest {
    private fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun tlsPrfMatchesPublishedVector() {
        val out = OvpnCrypto.prf(ByteArray(48) { 0xab.toByte() }, "PRF Testvector", ByteArray(64) { 0xcd.toByte() }, 32)
        assertArrayEquals(hex("d3d4d1e349b5d515044666d51de32bab258cb521b6b053463e354832fd976754"), out)
    }

    @Test fun keyBlockIs256BytesAndDependsOnSessions() {
        val r = ByteArray(32) { 1 }; val m = ByteArray(48) { 2 }
        val a = OvpnCrypto.keyBlock(m, r, r, r, r, ByteArray(8) { 3 }, ByteArray(8) { 4 })
        val b = OvpnCrypto.keyBlock(m, r, r, r, r, ByteArray(8) { 3 }, ByteArray(8) { 5 })
        assertEquals(256, a.size)
        assert(!a.contentEquals(b))
    }

    private fun pair(cipher: String, auth: String): Pair<DataChannel, DataChannel> {
        val k0 = ByteArray(128) { it.toByte() }; val k1 = ByteArray(128) { (it * 7).toByte() }
        return DataChannel(cipher, auth, k0, k1) to DataChannel(cipher, auth, k1, k0)
    }

    @Test fun dataPacketsRoundTripBothWays() {
        for ((c, a) in listOf("AES-128-CBC" to "SHA1", "AES-256-CBC" to "SHA256")) {
            val (cl, sv) = pair(c, a)
            val ip = ByteArray(1000) { (it * 3).toByte() }
            val pkt = cl.seal(ip)
            assertEquals(6 shl 3, pkt[0].toInt())
            assertArrayEquals(ip, sv.open(pkt))
            assertArrayEquals(ip, cl.open(sv.seal(ip)))
        }
    }

    @Test fun alteredOrForeignPacketsAreRefused() {
        val (cl, sv) = pair("AES-128-CBC", "SHA1")
        val pkt = cl.seal(ByteArray(64) { 9 })
        val bad = pkt.copyOf(); bad[bad.size - 1] = (bad[bad.size - 1] + 1).toByte()
        assertNull(sv.open(bad))
        assertNull(sv.open(pkt.copyOf(10)))
        assertNull(cl.open(pkt))
    }

    @Test fun addressSwapKeepsChecksumsValid() {
        val a = byteArrayOf(10, 111, 222.toByte(), 1); val b = byteArrayOf(10, 211.toByte(), 5, 9); val d = byteArrayOf(93, 184.toByte(), 216.toByte(), 34)
        val payload = ByteArray(33) { it.toByte() }
        val t1 = Packets.buildTcp(a, d, 40000, 443, 1000, 2000, 0x18, 65535, payload, 0, payload.size)
        val t2 = Packets.buildTcp(b, d, 40000, 443, 1000, 2000, 0x18, 65535, payload, 0, payload.size)
        assert(PacketNat.rewrite(t1, b, true)); assertArrayEquals(t2, t1)
        val u1 = Packets.buildUdp(d, a, 53, 50000, payload)
        val u2 = Packets.buildUdp(d, b, 53, 50000, payload)
        assert(PacketNat.rewrite(u1, b, false)); assertArrayEquals(u2, u1)
        assertEquals(0, Packets.checksum(u1, 0, 20))
    }

    @Test fun nonIpv4IsLeftAlone() {
        assert(!PacketNat.rewrite(ByteArray(40) { 0x60 }, byteArrayOf(1, 2, 3, 4), true))
    }

    @Test fun pkcs1KeyWrapsIntoPkcs8() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val enc = kp.private.encoded
        val pkcs1 = enc.copyOfRange(26, enc.size)
        val wrapped = pkcs1ToPkcs8(pkcs1)
        assertArrayEquals(enc, wrapped)
        assertNotNull(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(wrapped)))
    }
}

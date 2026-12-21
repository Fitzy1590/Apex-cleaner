package com.fitzy.apexcleaner.net.spoof

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Key math and data-channel packets of the OpenVPN protocol (AES-CBC + HMAC). */
object OvpnCrypto {
    private fun pHash(alg: String, secret: ByteArray, seed: ByteArray, n: Int): ByteArray {
        val mac = Mac.getInstance(alg); mac.init(SecretKeySpec(secret, alg))
        val out = ByteArray(n); var a = seed; var o = 0
        while (o < n) {
            a = mac.doFinal(a)
            mac.update(a); val chunk = mac.doFinal(seed)
            val c = minOf(chunk.size, n - o); System.arraycopy(chunk, 0, out, o, c); o += c
        }
        return out
    }

    /** TLS 1.0/1.1 pseudo-random function (MD5 xor SHA1), which OpenVPN uses for its own key material. */
    fun prf(secret: ByteArray, label: String, seed: ByteArray, n: Int): ByteArray {
        val half = (secret.size + 1) / 2
        val ls = label.toByteArray(Charsets.US_ASCII) + seed
        val a = pHash("HmacMD5", secret.copyOfRange(0, half), ls, n)
        val b = pHash("HmacSHA1", secret.copyOfRange(secret.size - half, secret.size), ls, n)
        return ByteArray(n) { (a[it].toInt() xor b[it].toInt()).toByte() }
    }

    /** 256 bytes: key 0 (64 cipher + 64 hmac) then key 1. The client sends with key 0 and receives with key 1. */
    fun keyBlock(preMaster: ByteArray, cr1: ByteArray, sr1: ByteArray, cr2: ByteArray, sr2: ByteArray, clientSid: ByteArray, serverSid: ByteArray): ByteArray {
        val master = prf(preMaster, "OpenVPN master secret", cr1 + sr1, 48)
        return prf(master, "OpenVPN key expansion", cr2 + sr2 + clientSid + serverSid, 256)
    }

    class ServerKey(val random1: ByteArray, val random2: ByteArray, val end: Int, val layout: String)

    /**
     * Server key-method-2 message: 4 zero bytes, key method, then either [pre-master 48][random1 32][random2 32] (layout "full",
     * the same struct the client sends) or [random1 32][random2 32] (layout "short"), then the options string (2-byte length, text).
     * The layout is picked by where a readable options string starts, so a server that sends the other layout still works.
     */
    fun parseServerKey(b: ByteArray): ServerKey? {
        if (b.size < 5 || b[4].toInt() != 2) return null
        for ((layout, off) in listOf("full" to 5 + 48, "short" to 5)) {
            val lenAt = off + 64
            if (b.size < lenAt + 2) continue
            val optLen = ((b[lenAt].toInt() and 0xff) shl 8) or (b[lenAt + 1].toInt() and 0xff)
            val end = lenAt + 2 + optLen
            if (optLen < 4 || b.size < end) continue
            if (String(b, lenAt + 2, 3, Charsets.US_ASCII) != "V4,") continue
            return ServerKey(b.copyOfRange(off, off + 32), b.copyOfRange(off + 32, off + 64), end, layout)
        }
        return null
    }

    val PING = byteArrayOf(0x2a, 0x18, 0x7b, 0xf3.toByte(), 0x64, 0x1e, 0xb4.toByte(), 0xcb.toByte(), 0x07, 0xed.toByte(), 0x2d, 0x0a, 0x98.toByte(), 0x1f, 0xc7.toByte(), 0x48)
}

/** Seals and opens P_DATA_V1 packets: [opcode][hmac][iv][aes-cbc(packet id + payload)]. [send] and [recv] are 64-byte cipher key + 64-byte hmac key each. */
class DataChannel(cipher: String, auth: String, sendKeys: ByteArray, recvKeys: ByteArray, private val keyId: Int = 0) {
    private val keyLen = if (cipher.uppercase().startsWith("AES-256")) 32 else 16
    private val macAlg = when (auth.uppercase()) { "SHA256" -> "HmacSHA256"; "SHA512" -> "HmacSHA512"; else -> "HmacSHA1" }
    private val macLen = Mac.getInstance(macAlg).macLength
    private val sKey = SecretKeySpec(sendKeys, 0, keyLen, "AES"); private val sMac = SecretKeySpec(sendKeys, 64, macLen, macAlg)
    private val rKey = SecretKeySpec(recvKeys, 0, keyLen, "AES"); private val rMac = SecretKeySpec(recvKeys, 64, macLen, macAlg)
    private val rnd = SecureRandom()
    private var sendId = 1L

    @Synchronized fun seal(payload: ByteArray): ByteArray {
        val id = sendId++
        val plain = ByteArray(4 + payload.size)
        plain[0] = (id shr 24).toByte(); plain[1] = (id shr 16).toByte(); plain[2] = (id shr 8).toByte(); plain[3] = id.toByte()
        System.arraycopy(payload, 0, plain, 4, payload.size)
        val iv = ByteArray(16).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding"); c.init(Cipher.ENCRYPT_MODE, sKey, IvParameterSpec(iv))
        val ct = c.doFinal(plain)
        val m = Mac.getInstance(macAlg); m.init(sMac); m.update(iv)
        val tag = m.doFinal(ct)
        val out = ByteArray(1 + macLen + 16 + ct.size)
        out[0] = ((6 shl 3) or keyId).toByte()
        System.arraycopy(tag, 0, out, 1, macLen); System.arraycopy(iv, 0, out, 1 + macLen, 16); System.arraycopy(ct, 0, out, 1 + macLen + 16, ct.size)
        return out
    }

    /** Payload of a good packet, or null when it is too short, altered or not ours. */
    fun open(pkt: ByteArray): ByteArray? = runCatching {
        if (pkt.size < 1 + macLen + 16 + 16) return null
        val ct = pkt.copyOfRange(1 + macLen + 16, pkt.size)
        if (ct.size % 16 != 0) return null
        val iv = pkt.copyOfRange(1 + macLen, 1 + macLen + 16)
        val m = Mac.getInstance(macAlg); m.init(rMac); m.update(iv)
        if (!MessageDigest.isEqual(m.doFinal(ct), pkt.copyOfRange(1, 1 + macLen))) return null
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding"); c.init(Cipher.DECRYPT_MODE, rKey, IvParameterSpec(iv))
        val plain = c.doFinal(ct)
        if (plain.size < 4) null else plain.copyOfRange(4, plain.size)
    }.getOrNull()
}

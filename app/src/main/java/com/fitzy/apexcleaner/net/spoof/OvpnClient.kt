package com.fitzy.apexcleaner.net.spoof

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyFactory
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.TreeMap
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult
import javax.net.ssl.TrustManagerFactory
import java.nio.ByteBuffer

class OvpnException(msg: String) : Exception(msg)

/** Wraps a PKCS#1 RSA key into the PKCS#8 envelope Java can read. */
fun pkcs1ToPkcs8(k: ByteArray): ByteArray {
    fun len(n: Int) = if (n < 128) byteArrayOf(n.toByte()) else if (n < 256) byteArrayOf(0x81.toByte(), n.toByte()) else byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    val alg = byteArrayOf(0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00)
    val oct = byteArrayOf(0x04) + len(k.size) + k
    val body = byteArrayOf(0x02, 0x01, 0x00) + alg + oct
    return byteArrayOf(0x30) + len(body.size) + body
}

/**
 * A small OpenVPN client for the public VPN Gate relays: UDP or TCP, no extra control key, AES-CBC with HMAC, key method 2.
 * Carries raw IPv4 packets. Written from the protocol description and unit-tested piece by piece; not yet proven against a live relay.
 */
class OvpnClient(
    private val text: String, private val prof: OvpnProfile,
    private val protectTcp: (Socket) -> Unit, private val protectUdp: (DatagramSocket) -> Unit,
) {
    @Volatile var onPacket: (ByteArray) -> Unit = {}
    @Volatile var onClosed: (String) -> Unit = {}
    @Volatile var tunnelIp: ByteArray? = null
    @Volatile var alive = false; private set

    private interface Transport { fun send(b: ByteArray); fun recv(ms: Int): ByteArray?; fun close() }

    private inner class Udp : Transport {
        val s = DatagramSocket().also { protectUdp(it); it.connect(InetSocketAddress(prof.host, prof.port)) }
        override fun send(b: ByteArray) { s.send(DatagramPacket(b, b.size)) }
        override fun recv(ms: Int): ByteArray? { s.soTimeout = ms; val d = DatagramPacket(ByteArray(2048), 2048); return try { s.receive(d); d.data.copyOf(d.length) } catch (_: SocketTimeoutException) { null } }
        override fun close() { s.close() }
    }

    private inner class Tcp : Transport {
        val s = Socket().also { protectTcp(it); it.tcpNoDelay = true; it.connect(InetSocketAddress(prof.host, prof.port), 8000) }
        val inp = DataInputStream(s.getInputStream())
        override fun send(b: ByteArray) { val o = ByteArray(b.size + 2); o[0] = (b.size shr 8).toByte(); o[1] = b.size.toByte(); System.arraycopy(b, 0, o, 2, b.size); synchronized(this) { s.getOutputStream().write(o) } }
        override fun recv(ms: Int): ByteArray? {
            s.soTimeout = ms
            val b0 = try { inp.read() } catch (_: SocketTimeoutException) { return null }
            if (b0 < 0) throw OvpnException("Relay closed the connection")
            s.soTimeout = 10_000
            val n = (b0 shl 8) or inp.readUnsignedByte()
            return ByteArray(n).also { inp.readFully(it) }
        }
        override fun close() { s.close() }
    }

    private fun log(m: String) = SpoofDiag.add(m)
    private val rnd = SecureRandom()
    private val sid = ByteArray(8).also { rnd.nextBytes(it) }
    private var serverSid: ByteArray? = null
    private var tx: Transport? = null
    private var sendPid = 0
    private val unacked = TreeMap<Int, ByteArray>()
    private var nextRecv = 0
    private val pending = TreeMap<Int, ByteArray>()
    private val tlsIn = ByteArrayOutputStream()
    private var netIn = ByteArray(0)
    private val appIn = ByteArrayOutputStream()
    private lateinit var eng: SSLEngine
    private var hsDone = false
    private var sentKey = false
    private var sentPush = false
    private var lastPushAt = 0L
    private var preMaster = ByteArray(0); private var cr1 = ByteArray(0); private var cr2 = ByteArray(0)
    private var dc: DataChannel? = null
    private var pingMs = 10_000L
    private var rxCount = 0
    @Volatile private var lastSend = 0L
    @Volatile private var lastRecv = 0L

    /** Blocks until the tunnel is up (or throws [OvpnException] with a plain reason). Call off the main thread. */
    fun connect(timeoutMs: Long = 25_000) {
        prof.problem?.let { throw OvpnException(it) }
        val deadline = System.currentTimeMillis() + timeoutMs
        try {
            log("open ${if (prof.tcp) "tcp" else "udp"} cipher=${prof.cipher} auth=${prof.auth} lzo=${prof.lzo}")
            tx = if (prof.tcp) Tcp() else Udp()
            log("socket up, hard reset sent")
            eng = sslContext().createSSLEngine().apply { useClientMode = true; beginHandshake() }
            sendControl(7, ByteArray(0))
            var lastRetx = System.currentTimeMillis()
            while (tunnelIp == null) {
                if (System.currentTimeMillis() > deadline) { log("timeout: rx=$rxCount acked=${unacked.size} hs=$hsDone key=$sentKey dc=${dc != null} ip=${tunnelIp != null}"); throw OvpnException("Relay did not answer in time") }
                drive()
                if (tunnelIp != null) break
                tx!!.recv(400)?.let { handle(it) }
                if (System.currentTimeMillis() - lastRetx > 2000) { unacked.values.forEach { tx!!.send(it) }; lastRetx = System.currentTimeMillis() }
            }
        } catch (e: OvpnException) { log("failed: ${e.message}"); close(); throw e } catch (e: Exception) { log("failed: ${e.javaClass.simpleName}"); close(); throw OvpnException("Could not reach the relay") }
        lastRecv = System.currentTimeMillis(); lastSend = lastRecv
        alive = true
        Thread({ readLoop() }, "apex-spoof-rx").apply { isDaemon = true }.start()
    }

    /** Encrypts and sends one IPv4 packet. False when the tunnel is not up. */
    fun send(ip: ByteArray): Boolean {
        val d = dc ?: return false
        if (!alive) return false
        val payload = if (prof.lzo) byteArrayOf(0xFA.toByte()) + ip else ip
        return runCatching { tx!!.send(d.seal(payload)); lastSend = System.currentTimeMillis(); true }.getOrElse { shut("Relay connection lost"); false }
    }

    fun close() { alive = false; runCatching { tx?.close() } }

    private fun shut(why: String) { if (alive) { alive = false; runCatching { tx?.close() }; onClosed(why) } }

    // ---- control channel ----
    private fun header(op: Int) = byteArrayOf(((op shl 3) or 0).toByte()) + sid

    private fun sendControl(op: Int, payload: ByteArray) {
        val pid = sendPid++
        val pkt = header(op) + byteArrayOf(0) + byteArrayOf((pid shr 24).toByte(), (pid shr 16).toByte(), (pid shr 8).toByte(), pid.toByte()) + payload
        unacked[pid] = pkt
        tx!!.send(pkt)
    }

    private fun sendAck(pid: Int) {
        val ss = serverSid ?: return
        tx!!.send(header(5) + byteArrayOf(1, (pid shr 24).toByte(), (pid shr 16).toByte(), (pid shr 8).toByte(), pid.toByte()) + ss)
    }

    private fun u32(b: ByteArray, i: Int) = ((b[i].toInt() and 0xff) shl 24) or ((b[i + 1].toInt() and 0xff) shl 16) or ((b[i + 2].toInt() and 0xff) shl 8) or (b[i + 3].toInt() and 0xff)

    /** One packet from the relay: control packets are acknowledged and ordered; data packets are opened. */
    private fun handle(pkt: ByteArray) {
        if (pkt.size < 2) return
        val op = (pkt[0].toInt() and 0xff) shr 3
        if (op == 6) { onData(pkt); return }
        rxCount++
        if (op !in 3..5 && op != 7 && op != 8) return
        if (pkt.size < 10) return
        var i = 9
        val n = pkt[i++].toInt() and 0xff
        if (pkt.size < i + n * 4) return
        for (k in 0 until n) unacked.remove(u32(pkt, i + 4 * k))
        i += n * 4
        if (n > 0) i += 8
        if (op == 5) return
        if (pkt.size < i + 4) return
        val pid = u32(pkt, i); i += 4
        if (serverSid == null) { serverSid = pkt.copyOfRange(1, 9); log("server reset reply op=$op acks=$n") }
        sendAck(pid)
        if (pid >= nextRecv) pending[pid] = pkt.copyOfRange(i, pkt.size)
        while (pending.containsKey(nextRecv)) { val d = pending.remove(nextRecv)!!; nextRecv++; if (d.isNotEmpty()) tlsIn.write(d) }
    }

    // ---- TLS and key exchange ----
    private fun sslContext(): SSLContext {
        val cf = CertificateFactory.getInstance("X.509")
        fun block(tag: String) = Regex("<$tag>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.trim()
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
        val ca = block("ca") ?: throw OvpnException("Relay profile has no certificate")
        cf.generateCertificates(ByteArrayInputStream(ca.toByteArray())).forEachIndexed { i, c -> ks.setCertificateEntry("ca$i", c) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        var kms: Array<javax.net.ssl.KeyManager>? = null
        val cert = block("cert"); val key = block("key")
        if (cert != null && key != null) {
            val chain = cf.generateCertificates(ByteArrayInputStream(cert.toByteArray())).map { it as X509Certificate }.toTypedArray()
            val b64 = key.lines().filter { !it.startsWith("-----") }.joinToString("")
            val der = Base64.getMimeDecoder().decode(b64)
            val pk = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(if (key.contains("RSA PRIVATE KEY")) pkcs1ToPkcs8(der) else der))
            val cks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setKeyEntry("c", pk, CharArray(0), chain) }
            kms = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(cks, CharArray(0)) }.keyManagers
        }
        return SSLContext.getInstance("TLS").apply { init(kms, tmf.trustManagers, null) }
    }

    private fun wrapSend(app: ByteArray) {
        var src = ByteBuffer.wrap(app)
        while (true) {
            val out = ByteBuffer.allocate(eng.session.packetBufferSize + 64)
            val r = eng.wrap(src, out)
            out.flip()
            if (out.hasRemaining()) {
                val all = ByteArray(out.remaining()).also { out.get(it) }
                var o = 0
                while (o < all.size) { val c = minOf(1000, all.size - o); sendControl(4, all.copyOfRange(o, o + c)); o += c }
            }
            if (r.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) hsDone = true
            if (r.status == SSLEngineResult.Status.CLOSED) throw OvpnException("Relay closed the secure channel")
            if (!src.hasRemaining() || r.status != SSLEngineResult.Status.OK) return
        }
    }

    /** True when some input was used. */
    private fun unwrapSome(): Boolean {
        if (tlsIn.size() > 0) { netIn += tlsIn.toByteArray(); tlsIn.reset() }
        if (netIn.isEmpty()) return false
        val src = ByteBuffer.wrap(netIn)
        val dst = ByteBuffer.allocate(eng.session.applicationBufferSize + 64)
        val r = eng.unwrap(src, dst)
        if (r.status == SSLEngineResult.Status.BUFFER_UNDERFLOW) return false
        if (r.status == SSLEngineResult.Status.CLOSED) throw OvpnException("Relay closed the secure channel")
        netIn = netIn.copyOfRange(src.position(), netIn.size)
        dst.flip(); if (dst.hasRemaining()) { val b = ByteArray(dst.remaining()); dst.get(b); appIn.write(b) }
        if (r.handshakeStatus == SSLEngineResult.HandshakeStatus.FINISHED) hsDone = true
        return r.bytesConsumed() > 0 || r.bytesProduced() > 0
    }

    private fun drive() {
        var guard = 0
        while (guard++ < 200) {
            when (eng.handshakeStatus) {
                SSLEngineResult.HandshakeStatus.NEED_TASK -> { while (true) { (eng.delegatedTask ?: break).run() } }
                SSLEngineResult.HandshakeStatus.NEED_WRAP -> wrapSend(ByteArray(0))
                SSLEngineResult.HandshakeStatus.NEED_UNWRAP -> if (!unwrapSome()) return
                else -> {
                    if (!hsDone && eng.handshakeStatus == SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING) hsDone = true
                    if (!hsDone) return
                    if (!sentKey) { log("tls up, key exchange sent"); sendKey(); sentKey = true; continue }
                    val more = unwrapSome()
                    if (!processApp() && !more) return
                }
            }
        }
    }

    private fun sendKey() {
        preMaster = ByteArray(48).also { rnd.nextBytes(it) }; cr1 = ByteArray(32).also { rnd.nextBytes(it) }; cr2 = ByteArray(32).also { rnd.nextBytes(it) }
        fun str(o: ByteArrayOutputStream, s: String?) { if (s == null) { o.write(0); o.write(0) } else { val b = s.toByteArray() ; o.write((b.size + 1) shr 8); o.write(b.size + 1); o.write(b); o.write(0) } }
        val o = ByteArrayOutputStream()
        o.write(byteArrayOf(0, 0, 0, 0, 2)); o.write(preMaster); o.write(cr1); o.write(cr2)
        val bits = if (prof.cipher.uppercase().startsWith("AES-256")) 256 else 128
        val opts = "V4,dev-type tun,link-mtu 1541,tun-mtu 1500,proto ${if (prof.tcp) "TCPv4_CLIENT" else "UDPv4"}${if (prof.lzo) ",comp-lzo" else ""},cipher ${prof.cipher.uppercase()},auth ${prof.auth.uppercase()},keysize $bits,key-method 2,tls-client"
        str(o, opts)
        val login = text.lineSequence().any { it.trim().startsWith("auth-user-pass") }
        str(o, if (login) "vpn" else null); str(o, if (login) "vpn" else null)
        wrapSend(o.toByteArray())
    }

    /** Reads what the relay said inside the secure channel. True when it made progress. */
    private fun processApp(): Boolean {
        var b = appIn.toByteArray()
        if (dc == null) {
            if (b.size < 71) return false
            val optLen = ((b[69].toInt() and 0xff) shl 8) or (b[70].toInt() and 0xff)
            if (b.size < 71 + optLen) return false
            val sr1 = b.copyOfRange(5, 37); val sr2 = b.copyOfRange(37, 69)
            val kb = OvpnCrypto.keyBlock(preMaster, cr1, sr1, cr2, sr2, sid, serverSid ?: throw OvpnException("Relay sent no session"))
            dc = DataChannel(prof.cipher, prof.auth, kb.copyOfRange(0, 128), kb.copyOfRange(128, 256))
            appIn.reset(); appIn.write(b, 71 + optLen, b.size - 71 - optLen)
            b = appIn.toByteArray()
        }
        if (!sentPush) log("key reply received, requesting config")
        if (!sentPush || (tunnelIp == null && System.currentTimeMillis() - lastPushAt > 4000)) { wrapSend("PUSH_REQUEST\u0000".toByteArray()); sentPush = true; lastPushAt = System.currentTimeMillis() }
        var used = 0
        while (true) {
            var z = used
            while (z < b.size && b[z] != 0.toByte()) z++
            if (z >= b.size) break
            val msg = String(b, used, z - used, Charsets.UTF_8); used = z + 1
            log("relay message: ${msg.substringBefore(' ').take(20)}")
            when {
                msg.startsWith("PUSH_REPLY") -> parseReply(msg)
                msg.startsWith("AUTH_FAILED") -> { log("relay refused login"); throw OvpnException("Relay refused the login") }
                msg.startsWith("RESTART") || msg.startsWith("HALT") -> throw OvpnException("Relay ended the session")
            }
        }
        if (used > 0) { appIn.reset(); appIn.write(b, used, b.size - used) }
        return used > 0
    }

    private fun parseReply(m: String) {
        for (t in m.split(',')) {
            val w = t.trim().split(' ')
            if (w[0] == "ifconfig" && w.size >= 2) tunnelIp = runCatching { java.net.InetAddress.getByName(w[1]).address }.getOrNull()?.takeIf { it.size == 4 }
            if (w[0] == "ping" && w.size >= 2) w[1].toLongOrNull()?.let { if (it in 1..120) pingMs = it * 1000 }
        }
        log("config received: ${if (tunnelIp == null) "no address" else "address given"}")
        if (tunnelIp == null) throw OvpnException("Relay gave no address")
    }

    // ---- data phase ----
    private fun onData(pkt: ByteArray) {
        var p = dc?.open(pkt) ?: return
        lastRecv = System.currentTimeMillis()
        if (prof.lzo) { if (p.isEmpty() || (p[0].toInt() and 0xff) != 0xFA) return; p = p.copyOfRange(1, p.size) }
        if (p.contentEquals(OvpnCrypto.PING)) return
        if (p.isNotEmpty()) onPacket(p)
    }

    private fun readLoop() {
        var lastRetx = System.currentTimeMillis()
        try {
            while (alive) {
                tx!!.recv(500)?.let { handle(it); if (tlsIn.size() > 0 || netIn.isNotEmpty()) drive() }
                val now = System.currentTimeMillis()
                if (now - lastSend > pingMs) send(OvpnCrypto.PING)
                if (now - lastRecv > 90_000) throw OvpnException("Relay went silent")
                if (now - lastRetx > 2000) { unacked.values.forEach { tx!!.send(it) }; lastRetx = now }
            }
        } catch (e: OvpnException) { shut(e.message ?: "Relay connection lost") } catch (e: Exception) { shut("Relay connection lost") }
    }
}

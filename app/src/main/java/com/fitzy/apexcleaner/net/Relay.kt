package com.fitzy.apexcleaner.net

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue

/** What a relay needs from the VPN service: write a packet back to the app, and keep our own sockets outside the tunnel. */
interface RelayHost {
    fun toApp(packet: ByteArray)
    fun keepOutside(s: Socket): Boolean
    fun keepOutside(s: DatagramSocket): Boolean
    val down: PaceGate
    val up: PaceGate
    val pool: Executor
    /** Which app (uid) owns this connection, or -1 if unknown. */
    fun ownerUid(proto: Int, appIp: ByteArray, appPort: Int, serverIp: ByteArray, serverPort: Int): Int = -1
    /** True while this app is on screen. Its traffic is never slowed. */
    fun uidOnScreen(uid: Int): Boolean = false
    /** Called once when a connection ends, with the bytes each way (for Live Traffic). */
    /** Gate for cleaning this connection's web pages, or null to leave it alone. Asked once per secure connection from a browser. */
    fun mitm(uid: Int, serverPort: Int): com.fitzy.apexcleaner.net.mitm.MitmGate? = null
    /** True if secure-web-over-UDP (QUIC) from this app should be refused so the browser falls back to the cleanable kind. */
    fun refuseQuic(uid: Int): Boolean = false
    /** True if a connection to this server address and port is an encrypted-lookup attempt that should be turned away. */
    fun refuseConnection(serverIp: ByteArray, port: Int): Boolean = false
    fun flowDone(proto: Int, uid: Int, serverIp: ByteArray, serverPort: Int, up: Long, down: Long) {}
}

/** Waits for the pacing gate unless the connection belongs to an app the user is looking at. */
internal fun RelayHost.pace(gate: PaceGate, uid: Int, bytes: Int) {
    if (uidOnScreen(uid)) return
    val w = gate.waitMs(bytes); if (w > 0) Thread.sleep(w)
}

/**
 * Carries one app connection to the real internet. The app talks to us as if we were the server; we open the real
 * connection (outside the tunnel) and copy bytes both ways. Slowing is done by waiting before copying (never by
 * dropping), so the app's own connection simply slows down. No content is read or changed.
 */
class TcpFlow(private val host: RelayHost, private val appIp: ByteArray, private val serverIp: ByteArray, private val appPort: Int, private val serverPort: Int) {
    private enum class St { NEW, CONNECTING, OPEN, CLOSED }

    @Volatile private var st = St.NEW
    @Volatile var lastUse = System.currentTimeMillis(); private set
    private var sock: Socket? = null
    @Volatile private var uid = -1
    private var clientIsn = 0L
    private var expected = 0L        // next app byte we want
    private var ourIsn = (System.nanoTime() and 0x7fffffffL)
    private var ourSeq = 0L          // next byte we send to the app
    private var appAck = 0L          // how far the app has confirmed
    private var appWin = 65535
    private var appMss = 1400
    private var finSent = false
    private var finGot = false
    private var queued = 0
    @Volatile private var upBytes = 0L
    @Volatile private var downBytes = 0L
    private var reported = false
    private val out = LinkedBlockingQueue<ByteArray>()

    val closed get() = st == St.CLOSED

    @Synchronized fun onSegment(p: ByteArray, h: Packets.Header, t: Packets.Tcp) {
        lastUse = System.currentTimeMillis()
        if (t.flags and Packets.RST != 0) { close(); return }
        if (t.flags and Packets.SYN != 0) {
            if (st == St.NEW) {
                clientIsn = t.seq; expected = Packets.add(t.seq, 1)
                appMss = if (t.mss in 536..1460) minOf(t.mss, 1400) else 1400
                appWin = t.window; st = St.CONNECTING
                host.pool.execute { connect() }
            } else if (st == St.OPEN) send(ourIsn, expected, Packets.SYN or Packets.ACK, mss = 1400)
            return
        }
        if (st != St.OPEN) return
        if (t.flags and Packets.ACK != 0) { appAck = t.ack; appWin = t.window; (this as Object).notifyAll() }
        var fin = t.flags and Packets.FIN != 0
        if (t.payloadLen > 0) {
            if (t.seq == expected && queued + t.payloadLen <= MAX_QUEUE) {
                out.put(p.copyOfRange(t.payloadOff, t.payloadOff + t.payloadLen))
                queued += t.payloadLen; expected = Packets.add(expected, t.payloadLen)
                send(ourSeq, expected, Packets.ACK)
            } else { send(ourSeq, expected, Packets.ACK); fin = false }   // out of order or full: ask the app to resend
        }
        if (fin && !finGot && Packets.add(t.seq, t.payloadLen) == expected) {
            finGot = true; expected = Packets.add(expected, 1); out.put(FIN_MARK); send(ourSeq, expected, Packets.ACK)
        }
        if (finGot && finSent) scheduleClose()
    }

    private fun connect() {
        try {
            uid = host.ownerUid(6, appIp, appPort, serverIp, serverPort)
            val s = Socket()
            host.keepOutside(s)
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(InetAddress.getByAddress(serverIp), serverPort), 6000)
            synchronized(this) {
                if (st == St.CLOSED) { s.close(); return }
                sock = s; ourSeq = Packets.add(ourIsn, 1); appAck = ourSeq; st = St.OPEN
                send(ourIsn, expected, Packets.SYN or Packets.ACK, mss = 1400)
            }
            val gate = runCatching { host.mitm(uid, serverPort) }.getOrNull()
            if (gate != null) { runMitm(s, gate); return }
            host.pool.execute { writer(s) }
            reader(s)
        } catch (_: Exception) {
            synchronized(this) { if (st != St.CLOSED) { send(0, expected, Packets.RST or Packets.ACK); close() } }
        }
    }

    /** App to internet. */
    private fun writer(s: Socket) {
        try {
            val os = s.getOutputStream()
            while (st != St.CLOSED) {
                val chunk = out.take()
                if (chunk === FIN_MARK) { runCatching { s.shutdownOutput() }; break }
                host.pace(host.up, uid, chunk.size)
                os.write(chunk); os.flush(); upBytes += chunk.size
                synchronized(this) { queued -= chunk.size }
            }
        } catch (_: Exception) { close() }
    }

    /** Internet to app. Waits for the app's window and for the pacing gate, so nothing is dropped. */
    private fun reader(s: Socket) {
        try {
            val ins = s.getInputStream()
            val buf = ByteArray(appMss)
            while (st != St.CLOSED) {
                synchronized(this) {
                    while (st != St.CLOSED && Packets.diff(ourSeq, appAck) >= minOf(appWin, MAX_WINDOW)) (this as Object).wait(1000)
                }
                if (st == St.CLOSED) return
                val n = ins.read(buf)
                if (n < 0) break
                host.pace(host.down, uid, n); downBytes += n
                synchronized(this) {
                    if (st == St.CLOSED) return
                    send(ourSeq, expected, Packets.ACK or Packets.PSH, buf, n)
                    ourSeq = Packets.add(ourSeq, n)
                }
            }
            synchronized(this) {
                if (st == St.CLOSED) return
                send(ourSeq, expected, Packets.FIN or Packets.ACK); ourSeq = Packets.add(ourSeq, 1); finSent = true
                if (finGot) scheduleClose()
            }
        } catch (_: Exception) { synchronized(this) { if (st != St.CLOSED) { send(ourSeq, expected, Packets.RST or Packets.ACK); close() } } }
    }

    /** Next bytes from the app (waits for the upload pacing gate), or null when the app has closed. */
    private fun takeApp(): ByteArray? {
        val c = out.take(); if (c === FIN_MARK) return null
        host.pace(host.up, uid, c.size)
        synchronized(this) { queued -= c.size }; upBytes += c.size
        return c
    }

    /** Sends bytes to the app in segments, waiting for its window and the pacing gate (used by the web page cleaner). */
    private fun deliver(b: ByteArray, n: Int) {
        var off = 0
        while (off < n && st != St.CLOSED) {
            synchronized(this) { while (st != St.CLOSED && Packets.diff(ourSeq, appAck) >= minOf(appWin, MAX_WINDOW)) (this as Object).wait(1000) }
            if (st == St.CLOSED) return
            val k = minOf(appMss, n - off)
            host.pace(host.down, uid, k); downBytes += k
            synchronized(this) {
                if (st == St.CLOSED) return
                send(ourSeq, expected, Packets.ACK or Packets.PSH, b.copyOfRange(off, off + k), k)
                ourSeq = Packets.add(ourSeq, k)
            }
            off += k
        }
    }

    private fun finishDown() {
        synchronized(this) {
            if (st == St.CLOSED) return
            send(ourSeq, expected, Packets.FIN or Packets.ACK); ourSeq = Packets.add(ourSeq, 1); finSent = true
            if (finGot) scheduleClose()
        }
    }

    /**
     * A browser's secure connection when the web page cleaner is on: read the first bytes to learn the site name. If the site may be
     * opened, hand the connection to [MitmSession]; otherwise (banking, sign-in, no name, ...) carry on as a plain byte copy.
     */
    private fun runMitm(s: Socket, gate: com.fitzy.apexcleaner.net.mitm.MitmGate) {
        var first = ByteArray(0); var fin = false
        while (true) {
            val c = takeApp() ?: run { fin = true; null } ?: break
            first += c
            val need = com.fitzy.apexcleaner.net.mitm.Sni.recordSize(first, first.size)
            if ((need > 0 && need <= first.size) || first.size > 20000) break
        }
        if (first.isEmpty()) { close(); return }
        val hello = com.fitzy.apexcleaner.net.mitm.Sni.parse(first)
        val name = hello?.host
        val ctx = name?.let { runCatching { gate.contextFor(it) }.getOrNull() }
        if (name == null || ctx == null) {
            runCatching { s.getOutputStream().write(first); s.getOutputStream().flush() }
            if (fin) runCatching { s.shutdownOutput() } else host.pool.execute { writer(s) }
            reader(s); return
        }
        val pipe = object : com.fitzy.apexcleaner.net.mitm.MitmPipe {
            override fun fromApp() = takeApp()
            override fun toApp(b: ByteArray, n: Int) = deliver(b, n)
            override fun appDone() = finishDown()
        }
        try { com.fitzy.apexcleaner.net.mitm.MitmSession(pipe, s, name, ctx, gate, first).run() }
        catch (_: Exception) { synchronized(this) { if (st != St.CLOSED) { send(ourSeq, expected, Packets.RST or Packets.ACK); close() } } }
    }

    private fun send(seq: Long, ack: Long, flags: Int, data: ByteArray? = null, len: Int = 0, mss: Int = 0) =
        host.toApp(Packets.buildTcp(serverIp, appIp, serverPort, appPort, seq, ack, flags, 65535, data, 0, len, mss))

    private fun scheduleClose() { host.pool.execute { try { Thread.sleep(2000) } catch (_: InterruptedException) { }; close() } }

    @Synchronized fun close() {
        if (st == St.CLOSED) return
        st = St.CLOSED; runCatching { sock?.close() }; out.offer(FIN_MARK); (this as Object).notifyAll()
        if (!reported) { reported = true; runCatching { host.flowDone(6, uid, serverIp, serverPort, upBytes, downBytes) } }
    }

    private companion object {
        val FIN_MARK = ByteArray(0)
        const val MAX_QUEUE = 256 * 1024
        const val MAX_WINDOW = 65535
    }
}

/** One app's UDP conversation (games, calls). DNS (port 53) is never slowed. */
class UdpFlow(private val host: RelayHost, private val appIp: ByteArray, private val serverIp: ByteArray, private val appPort: Int, private val serverPort: Int) {
    @Volatile var lastUse = System.currentTimeMillis(); private set
    @Volatile var closed = false; private set
    private val sock = DatagramSocket()
    @Volatile private var uid = -1
    @Volatile private var upBytes = 0L
    @Volatile private var downBytes = 0L
    private var reported = false

    init {
        host.keepOutside(sock)
        runCatching { sock.connect(InetAddress.getByAddress(serverIp), serverPort) }
        sock.soTimeout = 1000
        host.pool.execute { receive() }
    }

    fun toServer(payload: ByteArray) {
        lastUse = System.currentTimeMillis(); upBytes += payload.size
        runCatching { sock.send(DatagramPacket(payload, payload.size)) }
    }

    private fun receive() {
        val buf = ByteArray(65535)
        uid = host.ownerUid(17, appIp, appPort, serverIp, serverPort)
        try {
            while (!closed && System.currentTimeMillis() - lastUse < IDLE_MS) {
                val pk = DatagramPacket(buf, buf.size)
                try { sock.receive(pk) } catch (_: java.net.SocketTimeoutException) { continue }
                lastUse = System.currentTimeMillis()
                downBytes += pk.length
                if (serverPort != 53) host.pace(host.down, uid, pk.length)
                host.toApp(Packets.buildUdp(serverIp, appIp, serverPort, appPort, buf, pk.length))
            }
        } catch (_: Exception) { } finally { close() }
    }

    fun close() {
        closed = true; runCatching { sock.close() }
        synchronized(this) { if (reported) return; reported = true }
        runCatching { host.flowDone(17, uid, serverIp, serverPort, upBytes, downBytes) }
    }
    private companion object { const val IDLE_MS = 60_000L }
}

/** All live conversations, found by app port + server address. Idle ones are swept away. */
class FlowTable(private val host: RelayHost) {
    private val tcp = ConcurrentHashMap<Long, TcpFlow>()
    private val udp = ConcurrentHashMap<Long, UdpFlow>()
    private val maxFlows = 300
    private val quic = ConcurrentHashMap<Long, Boolean>()

    /** Too many open conversations use up threads and memory on a TV; the quietest ones are closed first. */
    private fun makeRoom() {
        if (tcp.size + udp.size < maxFlows) return
        tcp.entries.filter { it.value.closed }.forEach { tcp.remove(it.key) }
        udp.entries.filter { it.value.closed }.forEach { udp.remove(it.key) }
        if (tcp.size + udp.size < maxFlows) return
        udp.entries.sortedBy { it.value.lastUse }.take(maxFlows / 4).forEach { it.value.close(); udp.remove(it.key) }
        tcp.entries.sortedBy { it.value.lastUse }.take(maxFlows / 4).forEach { it.value.close(); tcp.remove(it.key) }
    }

    /** Packed into one Long (app port, server address, server port; TCP and UDP have their own maps) so no text is built per packet. */
    private fun key(port: Int, dst: ByteArray, dport: Int): Long =
        (port.toLong() shl 48) or (Packets.u32(dst, 0) shl 16) or dport.toLong()

    fun onPacket(p: ByteArray, h: Packets.Header) {
        when (h.proto) {
            Packets.TCP -> {
                val t = Packets.tcp(p, h) ?: return
                val k = key(t.srcPort, h.dst, t.dstPort)
                if (t.flags and Packets.SYN != 0 && host.refuseConnection(h.dst, t.dstPort)) { Packets.resetFor(p, h)?.let(host::toApp); return }
                makeRoom()
                val f = tcp[k]?.takeIf { !it.closed } ?: if (t.flags and Packets.SYN != 0 && t.flags and Packets.ACK == 0) TcpFlow(host, h.src, h.dst, t.srcPort, t.dstPort).also { tcp[k] = it } else return
                f.onSegment(p, h, t)
            }
            Packets.UDP -> {
                if (h.total < h.ihl + 8) return
                val sp = Packets.u16(p, h.ihl); val dp = Packets.u16(p, h.ihl + 2)
                val k = key(sp, h.dst, dp)
                if (dp == 443 && quic.getOrPut(k) { runCatching { host.refuseQuic(host.ownerUid(17, h.src, sp, h.dst, dp)) }.getOrDefault(false) }) return
                if (host.refuseConnection(h.dst, dp)) return
                makeRoom()
                val f = udp[k]?.takeIf { !it.closed } ?: UdpFlow(host, h.src, h.dst, sp, dp).also { udp[k] = it }
                f.toServer(p.copyOfRange(h.ihl + 8, h.total))
            }
        }
    }

    fun sweep() {
        val now = System.currentTimeMillis()
        tcp.entries.removeIf { (_, f) -> (f.closed || now - f.lastUse > 120_000).also { dead -> if (dead) f.close() } }
        udp.entries.removeIf { (_, f) -> f.closed }
        if (quic.size > 500) quic.clear()
    }

    fun closeAll() { tcp.values.forEach { it.close() }; udp.values.forEach { it.close() }; tcp.clear(); udp.clear() }
}

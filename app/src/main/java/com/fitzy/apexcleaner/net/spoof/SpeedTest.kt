package com.fitzy.apexcleaner.net.spoof

import android.content.Context
import com.fitzy.apexcleaner.net.Packets
import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Real download speed through each country, measured from this phone: open a relay (without routing any of the
 * phone's traffic to it) and fetch a test file from Cloudflare over a very small TCP client of our own.
 */
object SpeedTest {
    /** [mbps] 0 means no relay of that country delivered anything. */
    data class Result(val mbps: Double, val waitMs: Long, val ip: String)

    val results = MutableStateFlow<Map<String, Result>>(emptyMap())
    /** What is being tested now, or null when idle. */
    val progress = MutableStateFlow<String?>(null)
    @Volatile private var run = 0

    private const val HOST = "speed.cloudflare.com"
    private const val BYTES = 10_000_000L
    private const val SECONDS = 8

    /** Netflix's recommended speeds: 3 Mbps HD, 5 Full HD, 15 4K (help.netflix.com/en/node/306). */
    fun streaming(mbps: Double) = when { mbps >= 15 -> "4K video"; mbps >= 5 -> "Full HD video"; mbps >= 3 -> "HD video"; else -> "low-quality video" }

    /** Measured countries fastest first, then untested ones as they were, then the ones that did not work. */
    fun order(list: List<CountryOption>, speeds: Map<String, Result>): List<CountryOption> =
        list.sortedWith(compareBy<CountryOption> { speeds[it.code].let { r -> if (r == null) 1 else if (r.mbps > 0) 0 else 2 } }.thenByDescending { speeds[it.code]?.mbps ?: 0.0 })

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("spoof_speeds", Context.MODE_PRIVATE)

    fun load(ctx: Context): Map<String, Result> {
        if (results.value.isEmpty()) results.value = prefs(ctx).all.mapNotNull { (code, v) ->
            val f = (v as? String)?.split(' ') ?: return@mapNotNull null
            code to Result(f.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null, f.getOrNull(1)?.toLongOrNull() ?: 0, f.getOrNull(2) ?: "")
        }.toMap()
        return results.value
    }

    fun cancel() { run++; progress.value = null }

    fun start(context: Context, list: List<CountryOption>) {
        val ctx = context.applicationContext
        val mine = ++run
        fun stale() = mine != run || SpoofState.wanted.value
        progress.value = "Starting…"
        Thread({
            var end: String? = null
            try {
                val server = InetAddress.getAllByName(HOST).filterIsInstance<Inet4Address>().first().address
                for ((i, c) in list.withIndex()) {
                    if (stale()) break
                    progress.value = "Testing ${c.name} (${i + 1} of ${list.size})…"
                    var r = Result(0.0, 0, "")
                    for (s in RelayRank.sorted(c.candidates.ifEmpty { listOf(c.best) }).take(2)) {
                        if (stale()) break
                        r = measure(s, server, ::stale) ?: continue
                        break
                    }
                    if (stale()) break
                    results.value = results.value + (c.code to r)
                    prefs(ctx).edit().putString(c.code, "${r.mbps} ${r.waitMs} ${r.ip}").apply()
                }
            } catch (_: LinkageError) { end = "This version of the app is missing the location engine."
            } catch (_: Exception) { end = "Could not run the test. Check your connection." }
            if (mine == run) { progress.value = null; end?.let { SpoofState.message.value = it } }
        }, "apex-speed-test").start()
    }

    private fun measure(s: VpnGateServer, server: ByteArray, stale: () -> Boolean): Result? {
        // This app is outside its own VPN, so the relay socket needs no extra protection.
        val cl = runCatching { SpoofEngine.open(s) { true } }.getOrNull() ?: return null
        try {
            val ip = cl.tunnelIp ?: return null
            val d = Download(ip, server, 40000 + (System.nanoTime() % 20000).toInt(), "GET /__down?bytes=$BYTES HTTP/1.1\r\nHost: $HOST\r\nConnection: close\r\n\r\n".toByteArray())
            cl.onPacket = { p -> synchronized(d) { d.receive(p, System.nanoTime()) }.forEach { cl.send(it) } }
            val from = System.nanoTime()
            while (!stale() && cl.alive) {
                val t = System.nanoTime() - from
                synchronized(d) {
                    if (d.done || (d.firstData == 0L && t > 7_000_000_000) || (d.firstData != 0L && System.nanoTime() - d.firstData > SECONDS * 1_000_000_000L)) null
                    else d.tick(System.nanoTime())
                }?.forEach { cl.send(it) } ?: break
                Thread.sleep(500)
            }
            synchronized(d) {
                if (d.bytes < 50_000) return null
                val secs = ((if (d.done) d.lastData else System.nanoTime()) - d.firstData).coerceAtLeast(100_000_000) / 1e9
                return Result(d.bytes * 8 / secs / 1e6, d.waitMs, s.ip)
            }
        } finally { cl.close() }
    }

    /** Just enough TCP to send one request and count what comes back. Returns the packets to send. */
    class Download(private val me: ByteArray, private val server: ByteArray, private val sport: Int, private val request: ByteArray) {
        var bytes = 0L; private set
        var firstData = 0L; private set
        var lastData = 0L; private set
        var waitMs = 0L; private set
        var done = false; private set
        private var next = -1L // next byte expected from the server, -1 until it answers
        private var sentAt = 0L
        private val early = HashMap<Long, Int>() // pieces that arrived ahead of a gap

        private fun packet(seq: Long, ack: Long, flags: Int, payload: ByteArray? = null) =
            Packets.buildTcp(me, server, sport, 80, seq, ack, flags, 65535, payload, 0, payload?.size ?: 0)

        /** Call once or twice a second: opens the connection, and repeats whatever has had no answer. */
        fun tick(now: Long): List<ByteArray> {
            if (next < 0) {
                if (sentAt == 0L) sentAt = now
                return listOf(Packets.buildTcp(me, server, sport, 80, 0, 0, Packets.SYN, 65535, mss = 1360, wscale = 6))
            }
            if (bytes == 0L) return listOf(packet(1, next, Packets.ACK or Packets.PSH, request))
            return listOf(packet(1L + request.size, next, Packets.ACK))
        }

        fun receive(p: ByteArray, now: Long): List<ByteArray> {
            val h = Packets.header(p) ?: return emptyList()
            if (h.proto != Packets.TCP || !h.src.contentEquals(server) || !h.dst.contentEquals(me)) return emptyList()
            val t = Packets.tcp(p, h) ?: return emptyList()
            if (t.srcPort != 80 || t.dstPort != sport || done) return emptyList()
            if (t.flags and Packets.RST != 0) { done = true; return emptyList() }
            if (t.flags and Packets.SYN != 0) {
                next = Packets.add(t.seq, 1)
                if (waitMs == 0L) waitMs = (now - sentAt) / 1_000_000
                return listOf(packet(1, next, Packets.ACK or Packets.PSH, request))
            }
            if (next < 0) return emptyList()
            val fin = t.flags and Packets.FIN != 0
            if (t.payloadLen == 0 && !fin) return emptyList()
            val ahead = Packets.diff(t.seq, next)
            if (ahead == 0L) {
                var len = t.payloadLen
                while (len > 0) {
                    if (firstData == 0L) firstData = now
                    lastData = now; bytes += len; next = Packets.add(next, len)
                    len = early.remove(next) ?: 0
                }
                if (fin && next == Packets.add(t.seq, t.payloadLen)) done = true
            } else if (ahead < 0x80000000L && early.size < 4000) early[t.seq] = t.payloadLen
            return listOf(packet(1L + request.size, next, Packets.ACK))
        }
    }
}

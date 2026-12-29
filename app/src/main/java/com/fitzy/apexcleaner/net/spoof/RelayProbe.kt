package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.Packets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A relay can accept the connection and still have no internet behind it. Before calling it connected,
 * open a web connection (TCP 443) to two well-known addresses through it and wait for either to answer.
 */
object RelayProbe {
    private val targets = listOf(byteArrayOf(1, 1, 1, 1), byteArrayOf(8, 8, 8, 8))
    private const val SPORT = 40443

    fun probes(tunnelIp: ByteArray): List<ByteArray> =
        targets.map { Packets.buildTcp(tunnelIp, it, SPORT, 443, 1, 0, Packets.SYN, 65535, mss = 1360) }

    fun isAnswer(p: ByteArray, tunnelIp: ByteArray): Boolean {
        val h = Packets.header(p) ?: return false
        if (h.proto != Packets.TCP || !h.dst.contentEquals(tunnelIp) || targets.none { it.contentEquals(h.src) }) return false
        val t = Packets.tcp(p, h) ?: return false
        return t.srcPort == 443 && t.dstPort == SPORT && t.flags and (Packets.SYN or Packets.ACK) == (Packets.SYN or Packets.ACK)
    }

    /** Blocking. Replaces [OvpnEngine.onPacket]; set the real one after this returns true. */
    fun passes(cl: OvpnEngine, tries: Int = 6): Boolean {
        val ip = cl.tunnelIp ?: return false
        val answered = CountDownLatch(1)
        cl.onPacket = { if (isAnswer(it, ip)) answered.countDown() }
        repeat(tries) {
            if (!cl.alive) return false
            probes(ip).forEach { cl.send(it) }
            if (answered.await(1, TimeUnit.SECONDS)) return true
        }
        return false
    }
}

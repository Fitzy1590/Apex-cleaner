package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.Packets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTestTest {
    private val me = byteArrayOf(10, 0, 0, 2)
    private val server = byteArrayOf(1, 2, 3, 4)

    private fun from(seq: Long, flags: Int, n: Int = 0) = Packets.buildTcp(server, me, 80, 41000, seq, 0, flags, 1000, ByteArray(n), 0, n)
    private fun ackOf(p: ByteArray) = Packets.header(p)!!.let { Packets.tcp(p, it)!!.ack }

    @Test fun countsBytesInOrderEvenWhenPiecesArriveOutOfOrder() {
        val d = SpeedTest.Download(me, server, 41000, "GET".toByteArray())
        d.tick(1_000_000)
        d.receive(from(100, Packets.SYN or Packets.ACK), 151_000_000)
        assertEquals(150, d.waitMs)
        assertEquals(101, ackOf(d.receive(from(1101, Packets.ACK, 1000), 200_000_000).single()))
        assertEquals(2101, ackOf(d.receive(from(101, Packets.ACK, 1000), 210_000_000).single()))
        d.receive(from(101, Packets.ACK, 1000), 220_000_000)
        d.receive(from(2101, Packets.FIN or Packets.ACK), 230_000_000)
        assertEquals(2000, d.bytes)
        assertTrue(d.done)
    }

    @Test fun fastestFirstThenUntestedThenFailed() {
        val s = VpnGateServer("h", "i", 0, 1, 1, "n", "XX", 0, "")
        val list = listOf("FAIL", "NEW", "SLOW", "FAST").map { CountryOption(it, it, 1, 1, s) }
        val r = mapOf("FAIL" to SpeedTest.Result(0.0, 0, ""), "SLOW" to SpeedTest.Result(2.0, 1, ""), "FAST" to SpeedTest.Result(9.0, 1, ""))
        assertEquals(listOf("FAST", "SLOW", "NEW", "FAIL"), SpeedTest.order(list, r).map { it.code })
    }
}

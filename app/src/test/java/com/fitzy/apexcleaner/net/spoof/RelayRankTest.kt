package com.fitzy.apexcleaner.net.spoof

import org.junit.Assert.assertEquals
import org.junit.Test

class RelayRankTest {
    private fun relay(ip: String, speed: Long, users: Int) = VpnGateServer(ip, ip, 0, 1, speed, "Japan", "JP", users, "")

    @Test fun nearAndUncrowdedComeFirstAndDeadOnesLast() {
        val far = relay("far", 100_000_000, 0)
        val near = relay("near", 100_000_000, 0)
        val busy = relay("busy", 100_000_000, 99)
        val udp = relay("udp", 100_000_000, 0)
        val dead = relay("dead", 900_000_000, 0)
        val out = RelayRank.order(listOf(dead, far, udp, busy, near), listOf(RelayRank.UNREACHABLE, 300L, null, 100L, 100L))
        assertEquals(listOf("near", "far", "busy", "udp", "dead"), out.map { it.ip })
    }
}

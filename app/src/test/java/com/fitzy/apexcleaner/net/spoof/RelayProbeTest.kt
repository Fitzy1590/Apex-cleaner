package com.fitzy.apexcleaner.net.spoof

import com.fitzy.apexcleaner.net.Packets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayProbeTest {
    private val me = byteArrayOf(10, 8, 0, 6)
    private fun reply(flags: Int, from: ByteArray = byteArrayOf(1, 1, 1, 1)) = Packets.buildTcp(from, me, 443, 40443, 9, 2, flags, 65535)

    @Test fun acceptsOnlyARealWebAnswer() {
        assertTrue(RelayProbe.isAnswer(reply(Packets.SYN or Packets.ACK), me))
        assertFalse(RelayProbe.isAnswer(reply(Packets.RST or Packets.ACK), me))
        assertFalse(RelayProbe.isAnswer(reply(Packets.SYN or Packets.ACK, byteArrayOf(9, 9, 9, 9)), me))
        assertFalse(RelayProbe.isAnswer(RelayProbe.probes(me)[0], me))
    }

    @Test fun onlyPickedAppsUseTheRelay() {
        assertTrue(SpoofPolicy.picked(10100, null))
        assertTrue(SpoofPolicy.picked(10100, setOf(10100)))
        assertFalse(SpoofPolicy.picked(10101, setOf(10100)))
        assertTrue(SpoofPolicy.picked(-1, setOf(10100)))
    }

    @Test fun engineErrorsReadAsPlainWords() {
        assertEquals("The relay refused the sign-in", SpoofEngine.plain("AUTH_FAILED: "))
        assertEquals("The relay did not answer", SpoofEngine.plain("CONNECTION_TIMEOUT: "))
    }
}

package com.fitzy.apexcleaner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeakRulesTest {
    @Test fun modesChangeOnlyKnownSettings() {
        assertEquals(ModeBundle("snappy", true, true, false, false), ModeRules.bundle("game"))
        assertEquals(ModeBundle("normal", true, true, true, true), ModeRules.bundle("night"))
        assertNull(ModeRules.bundle("off"))
        assertNull(ModeRules.bundle("rm -rf"))
        // every smoothness value a mode can set is one the helper accepts
        ModeRules.modes.forEach { assertTrue(ModeRules.bundle(it)!!.smooth in listOf("normal", "snappy", "instant")) }
    }

    @Test fun nightPauseWaitsThirtyMinutesOfScreenOff() {
        val t = 10_000_000L
        assertFalse(NightPause.active(true, 0L, t))                          // screen on
        assertFalse(NightPause.active(true, t - 29 * 60_000L, t))            // not long enough
        assertTrue(NightPause.active(true, t - 30 * 60_000L, t))
        assertFalse(NightPause.active(false, t - 60 * 60_000L, t))           // switch off
        assertTrue(NightPause.DOWN > 0 && NightPause.UP > 0)                 // paces, never fully stops (waits, never drops)
    }

    @Test fun parsesWakeupLinesAndAddsSameAppTogether() {
        val out = """
            Alarm Stats:
              u0a196:com.google.android.gms +1m16s415ms running, 4 wakeups:
                +1m0s 4 wakes 4 alarms, last -5m:*walarm*:x
              u10a196:com.google.android.gms +2s running, 6 wakeups:
              u0a210:com.shop.app +5s running, 12 wakeups:
              garbage line
        """.trimIndent()
        val r = DrainRules.parseWakeups(out)
        assertEquals(listOf("com.google.android.gms" to 10, "com.shop.app" to 12).sortedByDescending { it.second }, r.map { it.pkg to it.wakeups })
    }

    @Test fun adviceThresholds() {
        assertNull(DrainRules.advice(10, 1L shl 20, 2))
        assertEquals(Advice.Sleep, DrainRules.advice(60, 0, 0))
        assertEquals(Advice.Sleep, DrainRules.advice(0, 100L shl 20, 0))
        assertEquals(Advice.Restrict, DrainRules.advice(200, 0, 0))
        assertEquals(Advice.Restrict, DrainRules.advice(0, 0, 60))
    }

    @Test fun trimTargetsSkipProtectedAlarmAndBadNames() {
        val r = PerfRules.trimTargets(listOf("a.big", "a.guarded", "com.x.clock", "bad name;"), setOf("a.guarded"))
        assertEquals(listOf("a.big"), r)
    }

    @Test fun proofShowsRealChange() {
        val l = ProofRules.lines(Snap(1_000_000, 350), Snap(1_300_000, 341))
        assertTrue(l[0].contains("+"))
        assertTrue(l[1].contains("35.0") && l[1].contains("34.1"))
        assertTrue(ProofRules.lines(Snap(5, 0), Snap(5, 0))[0].contains("no change"))
        assertEquals(1, ProofRules.lines(Snap(5, 0), Snap(5, 0)).size)
    }
}

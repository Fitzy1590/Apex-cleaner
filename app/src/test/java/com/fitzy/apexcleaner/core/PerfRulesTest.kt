package com.fitzy.apexcleaner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfRulesTest {
    private val day = 86_400_000L
    private val now = 1_000 * day
    private fun app(pkg: String, usedDaysAgo: Int?, installedDaysAgo: Int = 500, size: Long = 0, sys: Boolean = false) =
        AppLite(pkg, pkg, if (usedDaysAgo == null) 0L else now - usedDaysAgo * day, now - installedDaysAgo * day, size, sys)

    @Test fun storageLevels() {
        assertEquals(StorageLevel.Good, PerfRules.storageLevel(15))
        assertEquals(StorageLevel.Low, PerfRules.storageLevel(12))
        assertEquals(StorageLevel.Critical, PerfRules.storageLevel(9))
    }

    @Test fun sleepyNeedsKnownLongIdleAndSkipsProtectedAndSystem() {
        val apps = listOf(app("a.old", 45), app("a.recent", 5), app("a.unknown", null), app("a.system", 90, sys = true),
            app("a.new", 45, installedDaysAgo = 10), app("a.guarded", 90))
        assertEquals(listOf("a.old"), PerfRules.sleepy(apps, setOf("a.guarded"), now).map { it.pkg })
    }

    @Test fun forgottenIsBiggestFirstAndSixtyDays() {
        val apps = listOf(app("a.small", 70, size = 10), app("a.big", 100, size = 500), app("a.fresh", 40, size = 900))
        assertEquals(listOf("a.big", "a.small"), PerfRules.forgotten(apps, emptySet(), now).map { it.pkg })
    }

    @Test fun hungryLevels() {
        assertEquals("High", PerfRules.hungryLevel(400L shl 20))
        assertEquals("Medium", PerfRules.hungryLevel(100L shl 20))
        assertEquals("Low", PerfRules.hungryLevel(1L shl 20))
    }

    @Test fun helperOnlyAcceptsPlainPackageNamesAndSafeLevels() {
        assertTrue(PerfRules.isPackageName("com.example.app"))
        assertFalse(PerfRules.isPackageName("com.example; reboot"))
        assertFalse(PerfRules.isPackageName("../etc"))
        // Deep sleep (Restricted) was added on the owner's vote 2026-12-07; nothing stronger or odder is accepted.
        assertTrue(PerfRules.allowedBuckets.containsKey("restricted"))
        assertFalse(PerfRules.allowedBuckets.containsKey("never")); assertFalse(PerfRules.allowedBuckets.containsKey("exempted"))
        assertEquals("rare", PerfRules.bucketName(40)); assertEquals("restricted", PerfRules.bucketName(45)); assertNull(PerfRules.bucketName(50))
        assertEquals(10, PerfRules.parseBucket("10\n")); assertEquals(-1, PerfRules.parseBucket("error"))
    }

    @Test fun bucketAnswerIsReadFromNumbersOrNames() {
        assertEquals(40, PerfRules.parseBucket("bucket: 40")); assertEquals(45, PerfRules.parseBucket("RESTRICTED")); assertEquals(-1, PerfRules.parseBucket(""))
    }

    @Test fun stopListSkipsSystemProtectedAndAlarmApps() {
        fun app(p: String, sys: Boolean = false) = AppLite(p, p, 0, 0, 0, sys)
        val list = PerfRules.stoppable(
            listOf(app("com.game.fun"), app("com.android.settings", true), app("com.chat.app"), app("com.bank.app"), app("com.cool.clock"), app("com.other.alarmy")),
            setOf("com.chat.app", "com.bank.app"),
        )
        assertEquals(listOf("com.game.fun"), list.map { it.pkg })
    }

    @Test fun helperIsNeverStopped() = assertTrue("moe.shizuku.privileged.api" in ProtectedApps.ALWAYS_PROTECTED)

    @Test fun backgroundBlockIsReadFromAppopsText() {
        assertTrue(PerfRules.backgroundBlocked("RUN_ANY_IN_BACKGROUND: ignore"))
        assertFalse(PerfRules.backgroundBlocked("RUN_ANY_IN_BACKGROUND: allow"))
    }

    @Test fun snappyScaleIsAcceptedByTheHelper() = assertTrue(InstantModeRules.isValidScale("0.5"))

    // ---- Exclusion list: no exceptions on any path ----
    private val excluded = setOf("com.chat.app", "com.bank.app")
    private val risky = listOf("com.chat.app", "com.bank.app", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
        "com.android.deskclock", "moe.shizuku.privileged.api", "com.google.android.gms", "com.cool.alarmy", "com.x.timer", "bad name; reboot")

    @Test fun oneGateRefusesEveryExcludedApp() {
        risky.forEach { assertFalse("$it must be refused", PerfRules.mayAct(it, excluded)) }
        assertTrue(PerfRules.mayAct("com.game.fun", excluded))
    }

    @Test fun sleepStopRestrictAndTrimListsAllHonourTheExclusionList() {
        val apps = (risky + "com.game.fun").map { AppLite(it, it, now - 90 * day, now - 500 * day, 0, false) }
        assertEquals(listOf("com.game.fun"), PerfRules.sleepy(apps, excluded, now).map { it.pkg })
        assertEquals(listOf("com.game.fun"), PerfRules.stoppable(apps, excluded).map { it.pkg })
        assertEquals(listOf("com.game.fun"), PerfRules.allowedTargets(risky + "com.game.fun", excluded))
        assertEquals(listOf("com.game.fun"), PerfRules.trimTargets(risky + "com.game.fun", excluded))
    }

    @Test fun appProtectedAfterSleepIsMarkedForRestore() {
        val saved = setOf("com.chat.app|20", "com.game.fun|30", "com.late.alarmclock|20")
        assertEquals(setOf("com.chat.app|20", "com.late.alarmclock|20"), PerfRules.nowExcluded(saved, excluded))
        assertEquals(setOf("com.x.app"), PerfRules.nowExcluded(setOf("com.x.app"), setOf("com.x.app")))
        assertTrue(PerfRules.nowExcluded(setOf("com.game.fun|30"), excluded).isEmpty())
    }
}

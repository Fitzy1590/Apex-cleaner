package com.fitzy.apexcleaner.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagLogTest {
    @Test fun hidesSecrets() {
        val out = DiagLog.sanitize("Authorization: Bearer abc123 SWID={x-1} espn_s2=zz9 password: hunter2")
        listOf("abc123", "x-1", "zz9", "hunter2").forEach { assertFalse(it, it in out) }
        assertTrue("[REDACTED]" in out)
    }
}

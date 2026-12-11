package com.fitzy.apexcleaner.core

import com.fitzy.apexcleaner.core.DebloatRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebloatRulesTest {

    @Test fun safeListAppIsSafeWhenNotProtected() {
        assertEquals(Verdict.SAFE, DebloatRules.rate("com.facebook.appmanager", false, false, false).verdict)
    }

    @Test fun protectedOrLauncherOrOwnAppIsKept() {
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.facebook.appmanager", true, false, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.facebook.appmanager", false, true, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.facebook.appmanager", false, false, true).verdict)
    }

    @Test fun phoneCriticalNamesAreKeptEvenIfListed() {
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.android.phone", false, false, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.google.android.gms", false, false, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.samsung.android.dialer", false, false, false).verdict)
    }

    @Test fun callMessageKeyboardClockNamesAreKept() {
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.vendor.keyboard.extra", false, false, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.vendor.sms.app", false, false, false).verdict)
        assertEquals(Verdict.KEEP, DebloatRules.rate("com.vendor.alarmclock", false, false, false).verdict)
    }

    @Test fun unknownSystemAppIsCheckFirstNotSafe() {
        assertEquals(Verdict.CHECK, DebloatRules.rate("com.vendor.unknownthing", false, false, false).verdict)
    }

    @Test fun onlySafeListCanBeDisabled() {
        assertTrue(DebloatRules.mayDisable("com.facebook.services", false))
        assertFalse(DebloatRules.mayDisable("com.facebook.services", true))
        assertFalse(DebloatRules.mayDisable("com.vendor.unknownthing", false))
        assertFalse(DebloatRules.mayDisable("com.android.phone", false))
        assertFalse(DebloatRules.mayDisable("not a package", false))
    }

    @Test fun parsesDisabledPackageList() {
        val out = "package:com.facebook.services\npackage:com.netflix.partner.activation\n\n"
        assertEquals(setOf("com.facebook.services", "com.netflix.partner.activation"), DebloatRules.parseDisabled(out))
        assertEquals(emptySet<String>(), DebloatRules.parseDisabled("error"))
    }
}

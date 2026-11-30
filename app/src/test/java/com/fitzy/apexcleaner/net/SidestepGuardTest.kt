package com.fitzy.apexcleaner.net

import com.fitzy.apexcleaner.net.mitm.CosmeticRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidestepGuardTest {
    @Test fun port853IsAlwaysRefused() {
        assertTrue(SidestepGuard.refuses("203.0.113.9", 853))
        assertFalse(SidestepGuard.refuses("203.0.113.9", 443))
    }

    @Test fun listedLookupServersAreRefusedOnWebPorts() {
        SidestepGuard.loadBypass(sequenceOf("# c", "doh.example.net"), sequenceOf("# c", "198.51.100.7", "not-an-ip"))
        assertTrue(SidestepGuard.refuses("198.51.100.7", 443))
        assertTrue(SidestepGuard.refuses("8.8.8.8", 443))
        assertFalse(SidestepGuard.refuses("198.51.100.8", 443))
        assertTrue(SidestepGuard.isPrivateLookupName("x.doh.example.net"))
        assertTrue("198.51.100.7" in SidestepGuard.addressesToRoute())
        assertFalse("not-an-ip" in SidestepGuard.addressesToRoute())
    }

    @Test fun easyListKeepsOnlySimpleGenericHidingLines() {
        CosmeticRules.loadEasyList(sequenceOf("! c", "##.promo-box", "site.com##.x", "##div:has(a)", "###ad-top", "##+js(abort)", "##.a{color:red}"))
        val css = CosmeticRules.css()
        assertTrue(css.contains(".promo-box") && css.contains("#ad-top"))
        assertFalse(css.contains("site.com") || css.contains(":has") || css.contains("color:red"))
        CosmeticRules.loadEasyList(emptySequence())
        assertEquals(-1, CosmeticRules.css().indexOf(".promo-box"))
    }
}

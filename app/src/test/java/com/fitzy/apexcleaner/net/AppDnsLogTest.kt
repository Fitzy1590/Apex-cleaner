package com.fitzy.apexcleaner.net

import org.junit.Assert.*
import org.junit.Test

class AppDnsLogTest {
    @Test fun countsPerAppAndName() {
        val l = AppDnsLog()
        l.recordBlocked("a.app", "Ads.Example.com", 1); l.recordBlocked("a.app", "ads.example.com", 2); l.recordBlocked("b.app", "ads.example.com", 3)
        val s = l.snapshot().associateBy { it.pkg }
        assertEquals(2, s["a.app"]!!.blocked); assertEquals(1, s["b.app"]!!.blocked); assertEquals(2, l.snapshot().size)
    }
    @Test fun boundedKeepsNewest() {
        val l = AppDnsLog(3)
        for (i in 1..10) l.recordBlocked("p", "d$i.com", i.toLong())
        assertEquals(setOf("d8.com", "d9.com", "d10.com"), l.snapshot().map { it.domain }.toSet())
    }
    @Test fun groupSortsAndSearches() {
        val items = listOf(AppDomainStat("x.one", "t.com", 1, 5), AppDomainStat("y.two", "ads.com", 1, 9), AppDomainStat("y.two", "z.com", 1, 7))
        val g = AppDnsLog.group(items, "") { if (it == "x.one") "One" else "Two" }
        assertEquals(listOf("y.two", "x.one"), g.map { it.first }); assertEquals("ads.com", g[0].second[0].domain)
        assertEquals(listOf("x.one"), AppDnsLog.group(items, "one") { if (it == "x.one") "One" else "Two" }.map { it.first })
        assertEquals(listOf("y.two"), AppDnsLog.group(items, "ads") { "Two" }.map { it.first })
    }
    @Test fun forgetClears() { val l = AppDnsLog(); l.recordBlocked("a", "b.com", 1); l.forget(); assertTrue(l.snapshot().isEmpty()) }
}

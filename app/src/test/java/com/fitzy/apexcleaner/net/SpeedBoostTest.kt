package com.fitzy.apexcleaner.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedBoostTest {
    private fun name(n: String): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        n.split('.').forEach { o.write(it.length); o.write(it.toByteArray()) }
        o.write(0); return o.toByteArray()
    }

    private fun query(id: Int, n: String, type: Int = 1): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        o.write(id shr 8); o.write(id); o.write(1); o.write(0); o.write(0); o.write(1); repeat(6) { o.write(0) }
        o.write(name(n)); o.write(0); o.write(type); o.write(0); o.write(1)
        return o.toByteArray()
    }

    /** One A answer with [ttl] seconds, plus an EDNS options record whose lifetime field must never be touched. */
    private fun answer(id: Int, n: String, ttl: Long, rcode: Int = 0, flags: Int = 0x81): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        o.write(id shr 8); o.write(id); o.write(flags); o.write(0x80 or rcode)
        o.write(0); o.write(1); o.write(0); o.write(1); o.write(0); o.write(0); o.write(0); o.write(1)
        o.write(name(n)); o.write(0); o.write(1); o.write(0); o.write(1)
        o.write(0xC0); o.write(0x0C); o.write(0); o.write(1); o.write(0); o.write(1)
        o.write((ttl shr 24).toInt()); o.write((ttl shr 16).toInt()); o.write((ttl shr 8).toInt()); o.write(ttl.toInt())
        o.write(0); o.write(4); o.write(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
        o.write(0); o.write(0); o.write(41); o.write(0x10); o.write(0); o.write(0); o.write(0x80); o.write(0); o.write(0); o.write(0); o.write(0)
        return o.toByteArray()
    }

    private fun ttlOf(a: ByteArray) = DnsPacket.u32(a, DnsPacket.ttlOffsets(a)!![0])

    @Test fun cachedAnswerCarriesTheNewIdAndCountsDown() {
        var t = 1_000_000L
        val c = DnsCache { t }
        val q1 = query(0x1111, "news.example.com"); val p1 = DnsPacket.parseQuestion(q1)!!
        assertNull(c.get(q1, p1))
        c.put(p1, answer(0x1111, "news.example.com", 300))
        t += 100_000
        val q2 = query(0x2222, "news.example.com"); val hit = c.get(q2, DnsPacket.parseQuestion(q2)!!)
        assertNotNull(hit)
        assertEquals(0x22, hit!![0].toInt() and 0xff); assertEquals(0x22, hit[1].toInt() and 0xff)
        assertEquals(200L, ttlOf(hit))
        assertEquals(1, DnsPacket.ttlOffsets(hit)!!.size) // the EDNS record is left out
        assertEquals(DnsPacket.addresses(answer(1, "news.example.com", 300)).single().toList(), DnsPacket.addresses(hit).single().toList())
    }

    @Test fun answersExpireAndAreCappedAtOneHour() {
        var t = 0L
        val c = DnsCache { t }
        val q = query(1, "a.example.com"); val p = DnsPacket.parseQuestion(q)!!
        c.put(p, answer(1, "a.example.com", 86_400))
        t = 3_599_000; assertNotNull(c.get(q, p))
        t = 3_600_000; assertNull(c.get(q, p))
    }

    @Test fun errorsTruncatedAndZeroLifetimeAnswersAreNotKept() {
        val c = DnsCache { 0L }
        val q = query(1, "b.example.com"); val p = DnsPacket.parseQuestion(q)!!
        c.put(p, answer(1, "b.example.com", 60, rcode = 2))
        c.put(p, answer(1, "b.example.com", 60, flags = 0x83))
        c.put(p, answer(1, "b.example.com", 0))
        assertEquals(0, c.size)
    }

    @Test fun cacheKeepsTypesApartAndDropsOldestWhenFull() {
        val c = DnsCache(maxEntries = 2) { 0L }
        val a = query(1, "x.example.com", 1); val aaaa = query(1, "x.example.com", 28)
        c.put(DnsPacket.parseQuestion(a)!!, answer(1, "x.example.com", 60))
        assertNull(c.get(aaaa, DnsPacket.parseQuestion(aaaa)!!))
        c.put(DnsPacket.parseQuestion(query(1, "y.example.com"))!!, answer(1, "y.example.com", 60))
        c.put(DnsPacket.parseQuestion(query(1, "z.example.com"))!!, answer(1, "z.example.com", 60))
        assertEquals(2, c.size)
        assertNull(c.get(a, DnsPacket.parseQuestion(a)!!))
    }

    @Test fun damagedAnswersGiveNoLifetimes() {
        val a = answer(1, "c.example.com", 60)
        assertNull(DnsPacket.ttlOffsets(a.copyOf(a.size - 15)))
    }

    @Test fun foregroundBoostSlowsOnlyBackgroundAppsAndNeverOnTheHomeScreen() {
        val pri = { p: String -> p == "com.stremio.one" }
        val home = { p: String -> p == "com.android.launcher3" }
        assertEquals(LimiterPolicy.DOWN_WHILE_BOOSTING, LimiterPolicy.downRate(true, "com.android.chrome", pri, boost = true, isHome = home))
        assertEquals(LimiterPolicy.UP_WHILE_BOOSTING, LimiterPolicy.upRate(true, "com.android.chrome", pri, boost = true, isHome = home))
        assertEquals(0L, LimiterPolicy.downRate(true, "com.android.chrome", pri, boost = false, isHome = home))
        assertEquals(0L, LimiterPolicy.downRate(true, "com.android.launcher3", pri, boost = true, isHome = home))
        assertEquals(0L, LimiterPolicy.downRate(true, null, pri, boost = true, isHome = home))
        assertEquals(0L, LimiterPolicy.downRate(false, "com.android.chrome", pri, boost = true, isHome = home))
        // Streaming keeps its tighter share, and the boost share is always the more generous one.
        assertEquals(LimiterPolicy.DOWN_WHILE_STREAMING, LimiterPolicy.downRate(true, "com.stremio.one", pri, boost = true, isHome = home))
        assertTrue(LimiterPolicy.DOWN_WHILE_BOOSTING > LimiterPolicy.DOWN_WHILE_STREAMING)
    }

    @Test fun inAppAdKitsAreBlockedFromTheStartButBankingStaysSafe() {
        val e = FilterEngine.withDefaults()
        listOf("d.applovin.com", "x.applvn.com", "init.supersonicads.com", "net.rayjump.com", "sdk.adsmoloco.com", "wv.inner-active.mobi", "api.ad.xiaomi.com")
            .forEach { assertEquals(it, FilterEngine.Verdict.BLOCK, e.decide(it)) }
        assertEquals(FilterEngine.Verdict.SAFE_PASSTHROUGH, e.decide("www.paypal.com"))
        assertEquals(FilterEngine.Verdict.ALLOW, e.decide("unity3d.com"))
    }
}

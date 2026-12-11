package com.fitzy.apexcleaner.net

import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsSpeedTest {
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

    private fun answer(id: Int, n: String, ttl: Long, rcode: Int = 0): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        o.write(id shr 8); o.write(id); o.write(0x81); o.write(0x80 or rcode)
        o.write(0); o.write(1); o.write(0); o.write(1); o.write(0); o.write(0); o.write(0); o.write(0)
        o.write(name(n)); o.write(0); o.write(1); o.write(0); o.write(1)
        o.write(0xC0); o.write(0x0C); o.write(0); o.write(1); o.write(0); o.write(1)
        o.write((ttl shr 24).toInt()); o.write((ttl shr 16).toInt()); o.write((ttl shr 8).toInt()); o.write(ttl.toInt())
        o.write(0); o.write(4); o.write(byteArrayOf(93, 184.toByte(), 216.toByte(), 34))
        return o.toByteArray()
    }

    private fun ttlOf(a: ByteArray) = DnsPacket.u32(a, DnsPacket.ttlOffsets(a)!![0])

    @Test fun anAnswerThatJustRanOutIsStillGivenAtOnceWithAShortLife() {
        var t = 0L
        val c = DnsCache { t }
        val q = query(1, "a.example.com"); val p = DnsPacket.parseQuestion(q)!!
        c.put(p, answer(1, "a.example.com", 60), q)
        t = 61_000
        assertNull(c.get(q, p))                       // strict lookup still says "expired"
        val hit = c.lookup(query(7, "a.example.com"), p)!!
        assertTrue(hit.stale)
        assertEquals(DnsCache.STALE_TTL_S, ttlOf(hit.answer))
        assertEquals(7, hit.answer[1].toInt() and 0xff)
        t = 61_000 + DnsCache.STALE_MAX_MS             // too old: gone for good
        assertNull(c.lookup(q, p))
    }

    @Test fun busyNamesAreRefreshedJustBeforeTheyRunOutAndOnlyOncePerHold() {
        var t = 0L
        val c = DnsCache { t }
        val q = query(1, "busy.example.com"); val p = DnsPacket.parseQuestion(q)!!
        val rare = query(1, "rare.example.com"); val rp = DnsPacket.parseQuestion(rare)!!
        c.put(p, answer(1, "busy.example.com", 100), q); c.put(rp, answer(1, "rare.example.com", 100), rare)
        c.get(q, p); c.get(q, p)                       // busy: 2 hits, rare: 0
        t = 50_000; assertTrue(c.dueForRefresh(10).isEmpty())          // plenty of life left
        t = 95_000
        val due = c.dueForRefresh(10)
        assertEquals(1, due.size)
        assertEquals("busy.example.com", DnsPacket.parseQuestion(due[0])!!.name)
        assertTrue(c.dueForRefresh(10).isEmpty())                       // held back for a few seconds
        t = 95_000 + DnsCache.HOLD_MS + 1; assertEquals(1, c.dueForRefresh(10).size)
    }

    @Test fun answersPutWithoutAQuestionStillWorkButAreNeverRefreshedOrSaved() {
        val c = DnsCache { 0L }
        val q = query(1, "x.example.com"); val p = DnsPacket.parseQuestion(q)!!
        c.put(p, answer(1, "x.example.com", 60)); c.get(q, p); c.get(q, p)
        assertEquals(1, c.size)
        assertTrue(c.dueForRefresh(10).isEmpty())
        assertEquals(0, DnsCache { 0L }.also { it.import(c.export()) }.size)
    }

    @Test fun cacheSurvivesARestart() {
        var t = 1_000_000L
        val a = DnsCache { t }
        val q = query(1, "keep.example.com"); val p = DnsPacket.parseQuestion(q)!!
        a.put(p, answer(1, "keep.example.com", 300), q); a.get(q, p)
        val saved = a.export()
        t += 100_000
        val b = DnsCache { t }
        assertEquals(1, b.import(saved))
        val hit = b.get(query(9, "keep.example.com"), p)!!
        assertEquals(200L, ttlOf(hit))
        assertEquals(1, b.import(saved))                 // loading twice does not duplicate
        assertEquals(1, b.size)
    }

    @Test fun damagedOrOldSavedCacheIsIgnored() {
        val c = DnsCache { 0L }
        assertEquals(0, c.import(ByteArray(0)))
        assertEquals(0, c.import(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)))
        val a = DnsCache { 0L }
        val q = query(1, "old.example.com"); a.put(DnsPacket.parseQuestion(q)!!, answer(1, "old.example.com", 60), q)
        val saved = a.export()
        assertEquals(0, DnsCache { DnsCache.STALE_MAX_MS + 600_000L }.import(saved))   // beyond the stale window
        assertEquals(0, DnsCache { 0L }.import(saved.copyOf(saved.size - 5)))          // cut short
    }

    // ---- DnsUpstream: the first good answer wins; slow or failing servers never hold anyone up. ----
    private val exec = Executors.newCachedThreadPool()
    private fun src(delay: Long = 0, reply: ((ByteArray) -> ByteArray?)) = DnsUpstream.Source { q -> if (delay > 0) Thread.sleep(delay); reply(q) }
    private fun ok(q: ByteArray) = answer(((q[0].toInt() and 0xff) shl 8) or (q[1].toInt() and 0xff), "w.example.com", 60)

    @Test fun fastServerWinsAndSlowOnesAreNeverAsked() {
        var slowAsked = false
        val q = query(0x1234, "w.example.com")
        val r = DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { ok(it) }), DnsUpstream.Attempt(300, src { slowAsked = true; ok(it) })))
        assertNotNull(r); assertTrue(!slowAsked)
    }

    @Test fun slowFirstServerIsRacedByTheSecond() {
        val q = query(0x1234, "w.example.com")
        val t0 = System.nanoTime()
        val r = DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src(1500) { ok(it) }), DnsUpstream.Attempt(50, src { ok(it) })))
        assertNotNull(r)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 1000)
    }

    @Test fun failedFirstServerStartsTheNextOneAtOnce() {
        val q = query(0x1234, "w.example.com")
        val t0 = System.nanoTime()
        val r = DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { null }), DnsUpstream.Attempt(2000, src { ok(it) })))
        assertNotNull(r)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 1000)   // did not wait the 2000 ms delay
    }

    @Test fun wrongIdOrServerFailureAnswersAreNotTrustedWhileAGoodOneCanStillCome() {
        val q = query(0x1234, "w.example.com")
        val wrongId = answer(0x9999, "w.example.com", 60)
        val servfail = answer(0x1234, "w.example.com", 60, rcode = 2)
        val r = DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { wrongId }), DnsUpstream.Attempt(0, src { servfail }), DnsUpstream.Attempt(0, src(30) { ok(it) })))
        assertEquals(0, r!![3].toInt() and 0x0f)
        // Only a "server failed" answer exists: it is returned as a last resort; nothing at all gives null.
        assertEquals(2, DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { servfail })))!![3].toInt() and 0x0f)
        assertNull(DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { null }), DnsUpstream.Attempt(0, src { wrongId }))))
        assertEquals(3, DnsUpstream(exec).resolve(q, listOf(DnsUpstream.Attempt(0, src { answer(0x1234, "w.example.com", 60, rcode = 3) })))!![3].toInt() and 0x0f)
    }
}

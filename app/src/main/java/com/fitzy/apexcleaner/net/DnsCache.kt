package com.fitzy.apexcleaner.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Remembers real lookup answers for as long as each answer says it stays valid (capped at one hour), so opening or
 * returning to an app does not wait on the network for names it looked up a moment ago. Only answers that came back
 * from the lookup server are kept; blocking is decided before the cache is asked, so your Allow/Block choices and the
 * lists still apply to every lookup.
 *
 * Speed extras: an answer that just ran out is still handed over at once (with a short life, so the app asks again soon)
 * while a fresh one is fetched behind the scenes; names asked for often are refreshed just before they run out; and the
 * cache can be saved and loaded so a restart does not start cold. Pure, so it is unit-tested.
 */
class DnsCache(private val maxEntries: Int = 4096, private val now: () -> Long = System::currentTimeMillis) {
    private class Entry(val query: ByteArray, val answer: ByteArray, val ttls: IntArray, val storedAt: Long, val expiresAt: Long, var hits: Int) {
        /** Do not offer this entry for a refresh again before this time. */
        var holdUntil = 0L
    }

    /** An answer ready to give back; [stale] is true when its lifetime had run out (a refresh should follow). */
    class Hit(val answer: ByteArray, val stale: Boolean)

    private val map = object : LinkedHashMap<String, Entry>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxEntries
    }

    private fun key(q: DnsPacket.Question) = "${q.name}|${q.type}"

    /** A stored, still-valid answer for this question, with the asker's id and question copied in and lifetimes counted down; null if none or expired. */
    @Synchronized fun get(query: ByteArray, q: DnsPacket.Question): ByteArray? = lookup(query, q)?.takeIf { !it.stale }?.answer

    /** Like [get], but an answer that ran out less than [STALE_MAX_MS] ago is also returned (marked stale, lifetimes set to [STALE_TTL_S]). */
    @Synchronized fun lookup(query: ByteArray, q: DnsPacket.Question): Hit? {
        val e = map[key(q)] ?: return null
        val t = now()
        val stale = t >= e.expiresAt
        if (stale && t >= e.expiresAt + STALE_MAX_MS) { map.remove(key(q)); return null }
        e.hits++
        val out = e.answer.copyOf()
        out[0] = query[0]; out[1] = query[1]
        // Same name and type, so the question is the same length: copy the asker's own spelling (some apps check it).
        if (q.endOffset <= out.size && q.endOffset <= query.size) System.arraycopy(query, 12, out, 12, q.endOffset - 12)
        val aged = ((t - e.storedAt) / 1000).toInt()
        for (off in e.ttls) {
            val left = if (stale) STALE_TTL_S else maxOf(0L, DnsPacket.u32(out, off) - aged)
            out[off] = (left shr 24).toByte(); out[off + 1] = (left shr 16).toByte(); out[off + 2] = (left shr 8).toByte(); out[off + 3] = left.toByte()
        }
        return Hit(out, stale)
    }

    /** Keeps a good answer ("found" or "found, but no record of that type"). Errors, cut-short and odd answers are never kept. [query] is kept so the entry can be refreshed later. */
    @Synchronized fun put(q: DnsPacket.Question, answer: ByteArray, query: ByteArray? = null) {
        if (answer.size < 12 || answer.size > 4096) return
        val flags = answer[2].toInt() and 0xff
        val rcode = answer[3].toInt() and 0x0f
        if (flags and 0x80 == 0 || flags and 0x02 != 0 || rcode != 0) return // not a response, truncated, or an error
        val offs = DnsPacket.ttlOffsets(answer) ?: return
        if (offs.isEmpty()) return
        val ttl = offs.minOf { DnsPacket.u32(answer, it) }.coerceAtMost(MAX_TTL_S)
        if (ttl < 1) return
        val t = now()
        val old = map[key(q)]
        val ask = query?.takeIf { it.size in 12..512 }?.copyOf() ?: old?.query ?: ByteArray(0)
        map[key(q)] = Entry(ask, answer.copyOf(), offs, t, t + ttl * 1000, old?.hits ?: 0)
    }

    /**
     * Questions worth refreshing now, busiest first: names asked for at least [minHits] times that have run out (and are
     * still inside the stale window) or are in the last tenth of their life. Each is offered at most once per [HOLD_MS].
     */
    @Synchronized fun dueForRefresh(limit: Int, minHits: Int = 2): List<ByteArray> {
        val t = now()
        val due = map.values.filter { e ->
            e.query.isNotEmpty() && e.hits >= minHits && t >= e.holdUntil && t < e.expiresAt + STALE_MAX_MS && t >= e.expiresAt - (e.expiresAt - e.storedAt) / 10
        }.sortedByDescending { it.hits }.take(limit)
        due.forEach { it.holdUntil = t + HOLD_MS }
        return due.map { it.query }
    }

    /** The busiest entries as bytes, for saving to disk. */
    @Synchronized fun export(maxSaved: Int = 1000): ByteArray {
        val keep = map.values.filter { it.query.isNotEmpty() }.sortedByDescending { it.hits }.take(maxSaved)
        val bo = ByteArrayOutputStream()
        DataOutputStream(bo).use { o ->
            o.writeInt(MAGIC); o.writeInt(keep.size)
            for (e in keep) {
                o.writeInt(e.query.size); o.write(e.query)
                o.writeInt(e.answer.size); o.write(e.answer)
                o.writeLong(e.storedAt); o.writeLong(e.expiresAt); o.writeInt(e.hits)
            }
        }
        return bo.toByteArray()
    }

    /** Loads what [export] wrote; damaged or too-old entries are skipped. Returns how many were taken. */
    @Synchronized fun import(bytes: ByteArray): Int {
        var taken = 0
        runCatching {
            val i = DataInputStream(ByteArrayInputStream(bytes))
            if (i.readInt() != MAGIC) return 0
            val n = i.readInt().coerceIn(0, maxEntries)
            val t = now()
            repeat(n) {
                val ql = i.readInt(); if (ql !in 12..512) return taken
                val query = ByteArray(ql).also { i.readFully(it) }
                val al = i.readInt(); if (al !in 12..4096) return taken
                val answer = ByteArray(al).also { i.readFully(it) }
                val storedAt = i.readLong(); val expiresAt = i.readLong(); val hits = i.readInt()
                val q = DnsPacket.parseQuestion(query)
                val offs = DnsPacket.ttlOffsets(answer)
                if (q != null && offs != null && offs.isNotEmpty() && storedAt <= t && expiresAt > storedAt && t < expiresAt + STALE_MAX_MS) {
                    map[key(q)] = Entry(query, answer, offs, storedAt, expiresAt, hits.coerceAtLeast(0)); taken++
                }
            }
        }
        return taken
    }

    @Synchronized fun clear() = map.clear()

    val size: Int @Synchronized get() = map.size

    companion object {
        const val MAX_TTL_S = 3600L
        /** How long after running out an answer may still be handed over while a fresh one is fetched. */
        const val STALE_MAX_MS = 6 * 3600_000L
        /** Lifetime (seconds) told to an app for an answer that had run out, so it asks again very soon. */
        const val STALE_TTL_S = 20L
        const val HOLD_MS = 10_000L
        private const val MAGIC = 0x41445331
    }
}

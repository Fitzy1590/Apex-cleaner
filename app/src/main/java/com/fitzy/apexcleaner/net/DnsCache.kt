package com.fitzy.apexcleaner.net

/**
 * Remembers real lookup answers for as long as each answer says it stays valid (capped at one hour), so opening or
 * returning to an app does not wait on the network for names it looked up a moment ago. Only answers that came back
 * from the lookup server are kept; blocking is decided before the cache is asked, so your Allow/Block choices and the
 * lists still apply to every lookup. Pure, so it is unit-tested.
 */
class DnsCache(private val maxEntries: Int = 4096, private val now: () -> Long = System::currentTimeMillis) {
    private class Entry(val answer: ByteArray, val ttls: IntArray, val storedAt: Long, val expiresAt: Long)

    private val map = object : LinkedHashMap<String, Entry>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxEntries
    }

    private fun key(q: DnsPacket.Question) = "${q.name}|${q.type}"

    /** A stored answer for this question, with the asker's id and question copied in and lifetimes counted down; null if none or expired. */
    @Synchronized fun get(query: ByteArray, q: DnsPacket.Question): ByteArray? {
        val e = map[key(q)] ?: return null
        val t = now()
        if (t >= e.expiresAt) { map.remove(key(q)); return null }
        val out = e.answer.copyOf()
        out[0] = query[0]; out[1] = query[1]
        // Same name and type, so the question is the same length: copy the asker's own spelling (some apps check it).
        if (q.endOffset <= out.size) System.arraycopy(query, 12, out, 12, q.endOffset - 12)
        val aged = ((t - e.storedAt) / 1000).toInt()
        for (off in e.ttls) {
            val left = maxOf(0L, DnsPacket.u32(out, off) - aged)
            out[off] = (left shr 24).toByte(); out[off + 1] = (left shr 16).toByte(); out[off + 2] = (left shr 8).toByte(); out[off + 3] = left.toByte()
        }
        return out
    }

    /** Keeps a good answer ("found" or "found, but no record of that type"). Errors, cut-short and odd answers are never kept. */
    @Synchronized fun put(q: DnsPacket.Question, answer: ByteArray) {
        if (answer.size < 12 || answer.size > 4096) return
        val flags = answer[2].toInt() and 0xff
        val rcode = answer[3].toInt() and 0x0f
        if (flags and 0x80 == 0 || flags and 0x02 != 0 || rcode != 0) return // not a response, truncated, or an error
        val offs = DnsPacket.ttlOffsets(answer) ?: return
        if (offs.isEmpty()) return
        val ttl = offs.minOf { DnsPacket.u32(answer, it) }.coerceAtMost(MAX_TTL_S)
        if (ttl < 1) return
        val t = now()
        map[key(q)] = Entry(answer.copyOf(), offs, t, t + ttl * 1000)
    }

    @Synchronized fun clear() = map.clear()

    val size: Int @Synchronized get() = map.size

    companion object { const val MAX_TTL_S = 3600L }
}

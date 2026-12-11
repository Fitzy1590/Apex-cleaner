package com.fitzy.apexcleaner.net

import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Asks several lookup servers and takes the first good answer. The first server is asked at once; each later one is asked
 * only if the ones before it are slow ([Attempt.delayMs]) or have already failed, so a slow or dead server never makes the
 * app wait its full time-out. Pure (the servers are passed in), so it is unit-tested.
 */
class DnsUpstream(private val exec: Executor, private val totalMs: Long = 4000) {
    fun interface Source { fun ask(query: ByteArray): ByteArray? }
    class Attempt(val delayMs: Long, val source: Source)

    /** An answer that is a real reply to this question: right id, marked as a reply, and "found" or "does not exist". */
    private fun good(query: ByteArray, a: ByteArray?): Boolean {
        if (a == null || a.size < 12 || query.size < 2) return false
        if (a[0] != query[0] || a[1] != query[1]) return false
        if (a[2].toInt() and 0x80 == 0) return false
        val rcode = a[3].toInt() and 0x0f
        return rcode == 0 || rcode == 3
    }

    fun resolve(query: ByteArray, attempts: List<Attempt>): ByteArray? {
        if (attempts.isEmpty()) return null
        val results = LinkedBlockingQueue<Array<ByteArray?>>()
        val startNs = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startNs) / 1_000_000
        var started = 0; var finished = 0
        var fallback: ByteArray? = null
        fun launch() {
            val src = attempts[started++].source
            val ok = runCatching { exec.execute { results.offer(arrayOf(runCatching { src.ask(query) }.getOrNull())) } }.isSuccess
            if (!ok) results.offer(arrayOf(null))
        }
        launch()
        while (true) {
            val nextAt = if (started < attempts.size) attempts[started].delayMs else totalMs
            val waitMs = (minOf(nextAt, totalMs) - elapsedMs()).coerceAtLeast(0)
            val r = results.poll(waitMs, TimeUnit.MILLISECONDS)
            if (r != null) {
                finished++
                val a = r[0]
                if (good(query, a)) return a
                // A reply that is neither found nor "does not exist" (for example "server failed") is kept only as a last resort.
                if (a != null && a.size >= 12 && a[0] == query[0] && a[1] == query[1] && fallback == null) fallback = a
            }
            if (started < attempts.size && (elapsedMs() >= attempts[started].delayMs || finished >= started)) launch()
            if (finished >= attempts.size || elapsedMs() >= totalMs) return fallback
        }
    }
}

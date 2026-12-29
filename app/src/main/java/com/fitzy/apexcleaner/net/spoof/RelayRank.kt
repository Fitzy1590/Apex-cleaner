package com.fitzy.apexcleaner.net.spoof

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The list's ping is measured from Japan, not from this phone. So time a connection to each relay from here
 * and favour near, uncrowded ones. Only TCP relays can be timed this way.
 */
object RelayRank {
    const val UNREACHABLE = -1L

    /** [ms] per relay: a connect time, [UNREACHABLE], or null when it cannot be timed (UDP). Best first. */
    fun order(relays: List<VpnGateServer>, ms: List<Long?>): List<VpnGateServer> {
        fun share(s: VpnGateServer) = s.speedBps / (s.sessions + 1) + 1.0
        return relays.indices.sortedWith(
            compareBy<Int> { when (ms[it]) { UNREACHABLE -> 2; null -> 1; else -> 0 } }
                .thenByDescending { share(relays[it]) / (ms[it]?.coerceAtLeast(20) ?: 1) },
        ).map { relays[it] }
    }

    /** Blocking, at most about 2 seconds. The app is outside its own VPN, so this goes straight out. */
    fun sorted(relays: List<VpnGateServer>): List<VpnGateServer> {
        if (relays.size < 2) return relays
        val pool = Executors.newFixedThreadPool(relays.size)
        return try {
            val jobs = relays.map { s -> Callable { time(s) } }
            order(relays, pool.invokeAll(jobs, 2, TimeUnit.SECONDS).map { if (it.isCancelled) UNREACHABLE else it.get() })
        } finally { pool.shutdownNow() }
    }

    private fun time(s: VpnGateServer): Long? {
        val p = OvpnProfile.decode(s.ovpnBase64)?.let { OvpnProfile.parse(it) } ?: return UNREACHABLE
        if (!p.tcp) return null
        val from = System.nanoTime()
        return runCatching { Socket().use { it.connect(InetSocketAddress(p.host, p.port), 1500) }; (System.nanoTime() - from) / 1_000_000 }.getOrDefault(UNREACHABLE)
    }
}

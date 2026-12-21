package com.fitzy.apexcleaner.net.spoof

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One public relay from the VPN Gate list. [ovpnBase64] is the relay's ready-made OpenVPN profile. */
data class VpnGateServer(
    val host: String, val ip: String, val score: Long, val pingMs: Int, val speedBps: Long,
    val countryName: String, val countryCode: String, val sessions: Int, val ovpnBase64: String,
)

/** One row of the country picker: the best relay of that country. */
data class CountryOption(val code: String, val name: String, val pingMs: Int, val relays: Int, val best: VpnGateServer, val candidates: List<VpnGateServer> = emptyList())

/** Fetches, parses and caches the VPN Gate list. The cache is one text file with a 15-minute life. */
object VpnGateFeed {
    const val URL_API = "https://www.vpngate.net/api/iphone/"
    const val TTL_MS = 15 * 60 * 1000L

    /** CSV: "*vpn_servers", then "#HostName,IP,..." header, rows, then "*". Bad rows are skipped, never fatal. */
    fun parse(csv: String): List<VpnGateServer> {
        val lines = csv.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("*") }.toList()
        val head = lines.firstOrNull { it.startsWith("#") } ?: run { SpoofDiag.add("list has no header line (${csv.length} chars)"); return emptyList() }
        val cols = head.removePrefix("#").split(',').map { it.trim() }
        fun idx(n: String) = cols.indexOf(n)
        val iHost = idx("HostName"); val iIp = idx("IP"); val iScore = idx("Score"); val iPing = idx("Ping"); val iSpeed = idx("Speed")
        val iName = idx("CountryLong"); val iCode = idx("CountryShort"); val iSess = idx("NumVpnSessions"); val iCfg = idx("OpenVPN_ConfigData_Base64")
        if (listOf(iHost, iIp, iScore, iPing, iSpeed, iName, iCode, iCfg).any { it < 0 }) { SpoofDiag.add("list header missing columns"); return emptyList() }
        return lines.filter { !it.startsWith("#") }.mapNotNull { l ->
            val f = l.split(',')
            // Config is the last column; Operator and Message can hold commas, so only the columns before them are read by index.
            if (f.size < iCfg + 1) return@mapNotNull null
            val cfg = f.last().trim()
            val code = f[iCode].trim().uppercase()
            if (cfg.isEmpty() || code.length != 2 || f[iIp].isBlank()) { SpoofDiag.add("list row skipped (bad fields)"); return@mapNotNull null }
            VpnGateServer(
                f[iHost].trim(), f[iIp].trim(), f[iScore].trim().toLongOrNull() ?: 0, f[iPing].trim().toIntOrNull() ?: -1,
                f[iSpeed].trim().toLongOrNull() ?: 0, f[iName].trim(), code, if (iSess >= 0) f[iSess].trim().toIntOrNull() ?: 0 else 0, cfg,
            )
        }
    }

    /** Best relay per country: known ping first, then highest score. Countries sorted by ping, unknown last. */
    fun countries(list: List<VpnGateServer>): List<CountryOption> =
        list.groupBy { it.countryCode }.map { (code, s) ->
            val sorted = s.sortedWith(compareBy<VpnGateServer> { it.pingMs < 0 }.thenByDescending { it.score })
            val best = sorted.first()
            CountryOption(code, best.countryName, best.pingMs, s.size, best, sorted.take(6))
        }.sortedWith(compareBy<CountryOption> { it.pingMs < 0 }.thenBy { it.pingMs }.thenBy { it.name })

    /** Regional-indicator flag for a two-letter code. */
    fun flag(code: String): String = if (code.length != 2) "" else String(code.uppercase().flatMap { listOf(0x1F1E6 + (it - 'A')) }.toIntArray(), 0, 2)

    private fun cache(ctx: Context) = File(ctx.cacheDir, "vpngate.csv")

    /** Cached list when younger than the 15-minute life (or [force] is false and the network fails); else a fresh fetch. Blocking: call off the main thread. */
    fun load(ctx: Context, force: Boolean = false, now: Long = System.currentTimeMillis()): List<CountryOption> {
        val f = cache(ctx)
        if (!force && f.exists() && now - f.lastModified() < TTL_MS) parse(f.readText()).let { if (it.isNotEmpty()) return countries(it) }
        val raw = runCatching { fetch() }.onFailure { SpoofDiag.add("list fetch failed: ${it.javaClass.simpleName}") }.getOrNull()
        SpoofDiag.add("list fetched bytes=${raw?.length ?: -1}")
        val fresh = raw?.takeIf { parse(it).isNotEmpty() }
        if (fresh != null) { runCatching { f.writeText(fresh) }; return countries(parse(fresh)).also { SpoofDiag.add("list parsed countries=${it.size}") } }
        return if (f.exists()) countries(parse(f.readText())) else emptyList()
    }

    private fun fetch(): String {
        val c = URL(URL_API).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
    }
}

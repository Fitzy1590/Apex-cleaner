package com.fitzy.apexcleaner.net

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** Public ad/tracker lists, stored privately on the device. */
object FilterLists {
    val sources = mapOf(
        "stevenblack.txt" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
        "adguard.txt" to "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
        // Hagezi Pro (balanced; the maker's recommended level) and Peter Lowe's ad servers. The old Pro++ address no longer exists,
        // and Pro++ is documented as likely to block a few legitimate sites, so it is deliberately not used.
        "hagezi_pro.txt" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt",
        // OISD small and 1Hosts Lite: the same community lists Rethink DNS and AdGuard-style apps rely on, kept to the "few false alarms" editions.
        "oisd_small.txt" to "https://small.oisd.nl/domainswild2",
        "1hosts_lite.txt" to "https://raw.githubusercontent.com/badmojr/1Hosts/master/Lite/hosts.txt",
        // AdGuard Mobile Ads: ad and tracking kits built into apps (only its plain whole-name rules are used).
        "adguard_mobile.txt" to "https://filters.adtidy.org/extension/ublock/filters/11.txt",
        "peterlowe.txt" to "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
    )
    /** Not ad lists: encrypted-lookup bypass names/addresses (HaGeZi) and EasyList page-hiding rules. Kept as .lst so they never join the ad trie. */
    val extraSources = mapOf(
        "doh_bypass_names.lst" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/doh-vpn-proxy-bypass-onlydomains.txt",
        "doh_bypass_ips.lst" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/ips/doh.txt",
        "easylist.lst" to "https://easylist.to/easylist/easylist.txt",
    )
    private const val MAX_BYTES = 20L shl 20

    fun loadExtra(ctx: Context, name: String): Sequence<String> =
        File(dir(ctx), name).takeIf { it.exists() }?.let { f -> sequence { f.bufferedReader().use { r -> yieldAll(r.lineSequence()) } } } ?: emptySequence()

    fun hasExtras(ctx: Context): Boolean = extraSources.keys.all { File(dir(ctx), it).length() > 1000 }

    private fun dir(ctx: Context) = File(ctx.filesDir, "filters").apply { mkdirs() }

    /** Lines of every downloaded list (empty until the first update). */
    fun load(ctx: Context): Sequence<String> =
        dir(ctx).listFiles()?.asSequence()?.filter { it.name.endsWith(".txt") }
            ?.flatMap { f -> sequence { f.bufferedReader().use { r -> yieldAll(r.lineSequence()) } } } ?: emptySequence()

    /** Downloads each list to a temp file, then swaps it in. A failed download keeps the old list. Returns lists updated. */
    fun update(ctx: Context): Int {
        var ok = 0
        for ((name, url) in sources + extraSources) runCatching {
            val c = URL(url).openConnection() as HttpsURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            if (c.responseCode != 200) return@runCatching
            val tmp = File(dir(ctx), "$name.tmp")
            c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            if (tmp.length() in 1000..MAX_BYTES && tmp.renameTo(File(dir(ctx), name))) ok++ else tmp.delete()
        }
        return ok
    }

    /** True once at least one list is on the device (a single list that keeps failing to download must not trigger a re-download at every start). */
    fun hasLists(ctx: Context): Boolean = sources.keys.any { File(dir(ctx), it).length() > 1000 }

    /** True when the newest list file is older than [days], or none exists, so the shield can refresh them itself. */
    fun isStale(ctx: Context, days: Int = 7, now: Long = System.currentTimeMillis()): Boolean {
        val newest = dir(ctx).listFiles()?.filter { it.name.endsWith(".txt") }?.maxOfOrNull { it.lastModified() } ?: return true
        return now - newest > days * 86_400_000L
    }

    fun count(ctx: Context): Int = DomainTrie.fromList(load(ctx)).size

    /** Weekly refresh, only on Wi-Fi while charging and idle (heavy work rule). */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<ListUpdateWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresCharging(true).setRequiresDeviceIdle(true).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("filter_lists", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class ListUpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result { FilterLists.update(applicationContext); return Result.success() }
}

package com.fitzy.apexcleaner.core

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings

data class HogApp(val pkg: String, val label: String, val kb: Long)
data class HungryApp(val pkg: String, val label: String, val backgroundBytes: Long, val serviceStarts: Int)

/**
 * Performance helpers. Only [stopAll] (owner request 2026-12-07, never for protected apps) force-stops apps. Sleepy Apps only lowers Android's own activity level
 * (through the Shizuku helper) and remembers the old level so it can be put back.
 */
object PerfTools {
    private const val DAY = 86_400_000L
    private const val PREFS = "perf_tools"
    private const val SLEPT = "slept"
    /** UsageEvents.Event.FOREGROUND_SERVICE_START (API 29). */
    private const val FG_SERVICE_START = 19

    fun usageGranted(ctx: Context) = Permissions.isGranted(ctx, NeededPermission.UsageAccess)

    fun openUsageAccess(ctx: Context) = runCatching {
        ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openAppSettings(ctx: Context, pkg: String) = runCatching {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** You confirm every removal in Android's own screen. */
    fun askRemove(ctx: Context, pkg: String) = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Apps that must never be touched by these tools: launchers, listeners, widgets, media, alarms, your whitelist, banking. */
    fun protectedSet(ctx: Context): Set<String> {
        val store = WhitelistStore(ctx)
        return ProtectedApps(ctx, store).automatic() + store.all() + com.fitzy.apexcleaner.net.SafeLists.bankingBypassPackages
    }

    fun lastUsed(ctx: Context): Map<String, Long> = runCatching {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        usm.queryAndAggregateUsageStats(now - 365 * DAY, now).mapValues { it.value.lastTimeUsed }
    }.getOrDefault(emptyMap())

    /** Launchable apps other than this one. Sizes are only read when [withSize] (slower). */
    fun installedApps(ctx: Context, withSize: Boolean): List<AppLite> {
        val pm = ctx.packageManager
        val used = lastUsed(ctx)
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        return pm.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { ai ->
                val installed = runCatching { pm.getPackageInfo(ai.packageName, 0).firstInstallTime }.getOrDefault(0L)
                val size = if (!withSize) 0L else runCatching {
                    ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle())
                        .let { it.appBytes + it.dataBytes + it.cacheBytes }
                }.getOrDefault(0L)
                AppLite(ai.packageName, ai.loadLabel(pm).toString(), used[ai.packageName] ?: 0L, installed, size, (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            }
    }

    // ---- Sleepy apps ----
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sleepingCount(ctx: Context) = prefs(ctx).getStringSet(SLEPT, emptySet()).orEmpty().size

    /**
     * Lowers the given apps to Android's "rarely used" level. Returns how many changed, or -1 if the helper is not ready
     * (see [ShizukuBridge.lastFailure]). Progress is saved after every app, so a stop partway never loses track of what changed.
     * Call off the main thread.
     */
    fun sleep(ctx: Context, pkgs: List<String>, level: String = "rare"): Int {
        val before = prefs(ctx).getStringSet(SLEPT, emptySet()).orEmpty().toMutableSet()
        val target = PerfRules.allowedBuckets[level]?.takeIf { it >= PerfRules.RARE } ?: return -1
        // Defence in depth: protected apps (alarms, clocks, launchers, listeners, widgets, media, banking, whitelist) are dropped here too.
        val prot = protectedSet(ctx)
        val list = PerfRules.allowedTargets(pkgs, prot)
        var already = 0; var unreadable = 0; var refused = 0; var why = ""
        val r = ShizukuBridge.withService(ctx) { svc ->
            var n = 0
            for (p in list) {
                if (before.any { it.startsWith("$p|") }) { already++; continue }
                runCatching {
                    val was = svc.getStandbyBucket(p)
                    if (PerfRules.bucketName(was) == null) unreadable++
                    else if (was >= target) already++
                    else if (svc.setStandbyBucket(p, level) && svc.getStandbyBucket(p) >= target) { before += "$p|$was"; prefs(ctx).edit().putStringSet(SLEPT, before.toSet()).apply(); n++ }
                    else { refused++; if (why.isEmpty()) why = svc.lastOutput(); DiagLog.log(ctx, "sleep", "$p refused: ${svc.lastOutput()}") }
                }.onFailure { refused++ }
            }
            n
        }
        lastSleepReport = buildString {
            append("$already already resting")
            if (unreadable > 0) append(", $unreadable could not be read")
            if (refused > 0) append(", $refused refused by Android")
            append(".")
            if (why.isNotEmpty()) append(" Android said: $why")
        }
        return r ?: -1
    }

    /** Plain-words breakdown of the last [sleep] call. */
    @Volatile var lastSleepReport: String = ""

    // ---- Stop apps ----
    private const val NOBG = "no_background"

    /** Apps the Stop tool may touch: user-installed, launchable, not protected, not whitelisted, not alarm/clock. */
    fun stoppable(ctx: Context): List<AppLite> = PerfRules.stoppable(installedApps(ctx, false), protectedSet(ctx))

    fun autoStartBlockedCount(ctx: Context) = prefs(ctx).getStringSet(NOBG, emptySet()).orEmpty().size

    /** Android's "Force stop" for each app (owner request 2026-12-07). Protected apps are dropped again here and in the helper. Returns how many were stopped, or -1 if the helper is not ready. */
    fun stopAll(ctx: Context, pkgs: List<String>): Int {
        val prot = protectedSet(ctx)
        val list = PerfRules.allowedTargets(pkgs, prot)
        lastStopTried = list.size; lastStopWhy = ""
        DiagLog.log(ctx, "stop", "start, ${list.size} apps")
        val proofBefore = PeakTools.snap(ctx)
        return ShizukuBridge.withService(ctx) { svc -> list.count { p -> runCatching { svc.forceStop(p) }.getOrDefault(false).also { ok -> if (!ok) { val w = svc.lastOutput(); if (lastStopWhy.isEmpty()) lastStopWhy = w; DiagLog.log(ctx, "stop", "$p refused: $w") } } }.also { n -> lastStopDone = n; DiagLog.log(ctx, "stop", "done, $n of ${list.size} stopped"); Thread.sleep(1500); PeakTools.saveProof(ctx, "Stop apps", proofBefore, PeakTools.snap(ctx)) } } ?: -1.also { DiagLog.log(ctx, "stop", "helper not ready: ${ShizukuBridge.lastFailure}") }
    }

    /** How many apps the last [stopAll] tried; the rest came back or were refused. */
    @Volatile var lastStopTried: Int = 0
    @Volatile var lastStopDone: Int = 0
    @Volatile var lastStopWhy: String = ""

    /** Stops the given apps from running or starting themselves in the background (Android's "Restricted" background setting). Remembered so [allowAutoStart] can undo it. -1 = helper not ready. */
    fun blockAutoStart(ctx: Context, pkgs: List<String>): Int {
        val prot = protectedSet(ctx)
        val list = PerfRules.allowedTargets(pkgs, prot)
        val done = prefs(ctx).getStringSet(NOBG, emptySet()).orEmpty().toMutableSet()
        return ShizukuBridge.withService(ctx) { svc ->
            var n = 0
            for (p in list) {
                if (p in done) continue
                if (runCatching { svc.setBackgroundBlocked(p, true) }.getOrDefault(false)) { done += p; prefs(ctx).edit().putStringSet(NOBG, done.toSet()).apply(); n++ }
            }
            n
        } ?: -1
    }

    /** Puts every app's background permission back to Android's normal setting. -1 = helper not ready. */
    fun allowAutoStart(ctx: Context): Int {
        val saved = prefs(ctx).getStringSet(NOBG, emptySet()).orEmpty()
        if (saved.isEmpty()) return 0
        val left = saved.toMutableSet()
        return ShizukuBridge.withService(ctx) { svc ->
            var n = 0
            for (p in saved) if (runCatching { svc.setBackgroundBlocked(p, false) }.getOrDefault(false)) { left -= p; n++; prefs(ctx).edit().putStringSet(NOBG, left.toSet()).apply() }
            n
        } ?: -1
    }

    /**
     * Exclusion list always wins: apps protected AFTER they were slept or restricted are put back to their old level / Android's normal setting.
     * One-shot, no loop. Returns how many were restored, or -1 if the helper is not ready. Call off the main thread.
     */
    fun restoreExcluded(ctx: Context): Int {
        val prot = protectedSet(ctx)
        val sleepers = PerfRules.nowExcluded(prefs(ctx).getStringSet(SLEPT, emptySet()).orEmpty(), prot)
        val blocked = PerfRules.nowExcluded(prefs(ctx).getStringSet(NOBG, emptySet()).orEmpty(), prot)
        if (sleepers.isEmpty() && blocked.isEmpty()) return 0
        return ShizukuBridge.withService(ctx) { svc ->
            var n = 0
            val s = prefs(ctx).getStringSet(SLEPT, emptySet()).orEmpty().toMutableSet()
            for (e in sleepers) {
                val level = PerfRules.bucketName(e.substringAfter('|').toIntOrNull() ?: -1) ?: "working_set"
                if (runCatching { svc.setStandbyBucket(e.substringBefore('|'), level) }.getOrDefault(false)) { s -= e; n++; prefs(ctx).edit().putStringSet(SLEPT, s.toSet()).apply() }
            }
            val b = prefs(ctx).getStringSet(NOBG, emptySet()).orEmpty().toMutableSet()
            for (p in blocked) if (runCatching { svc.setBackgroundBlocked(p, false) }.getOrDefault(false)) { b -= p; n++; prefs(ctx).edit().putStringSet(NOBG, b.toSet()).apply() }
            DiagLog.log(ctx, "sleep", "restored $n newly protected app(s)")
            n
        } ?: -1
    }

    /** Puts every sleeping app back at the level it had. Returns how many were restored, or -1 if the helper is not ready. Progress is saved per app. */
    fun wake(ctx: Context): Int {
        val saved = prefs(ctx).getStringSet(SLEPT, emptySet()).orEmpty()
        if (saved.isEmpty()) return 0
        val left = saved.toMutableSet()
        return ShizukuBridge.withService(ctx) { svc ->
            var n = 0
            for (e in saved) {
                val p = e.substringBefore('|')
                val level = PerfRules.bucketName(e.substringAfter('|').toIntOrNull() ?: -1) ?: "working_set"
                if (runCatching { svc.setStandbyBucket(p, level) }.getOrDefault(false)) { left -= e; n++; prefs(ctx).edit().putStringSet(SLEPT, left.toSet()).apply() }
            }
            n
        } ?: -1
    }

    // ---- Memory hogs (read only) ----
    /** Biggest memory users right now (other than system apps and this one). Needs the helper. Returns null if it could not ask. Call off the main thread. */
    fun memoryHogs(ctx: Context): List<HogApp>? {
        val lines = ShizukuBridge.withService(ctx) { it.memoryByProcess() } ?: return null
        val procs = lines.mapNotNull { l -> l.substringBefore('\t').toLongOrNull()?.let { PerfRules.ProcMem(l.substringAfter('\t'), it) } }
        val pm = ctx.packageManager
        return PerfRules.memoryByApp(procs).mapNotNull { (pkg, kb) ->
            if (pkg == ctx.packageName) return@mapNotNull null
            val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || pm.getLaunchIntentForPackage(pkg) == null) return@mapNotNull null
            HogApp(pkg, ai.loadLabel(pm).toString(), kb)
        }.take(12)
    }

    // ---- Hungry apps (read only) ----
    /** Data used while an app was not on screen over the last 7 days, plus how often it started background services. Best effort. */
    fun hungry(ctx: Context, limit: Int = 8): List<HungryApp> {
        val now = System.currentTimeMillis()
        val start = now - 7 * DAY
        val perUid = HashMap<Int, Long>()
        val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) runCatching {
            val st = nsm.querySummary(type, null, start, now)
            val b = NetworkStats.Bucket()
            while (st.hasNextBucket()) {
                st.getNextBucket(b)
                if (b.state == NetworkStats.Bucket.STATE_DEFAULT) perUid[b.uid] = (perUid[b.uid] ?: 0L) + b.rxBytes + b.txBytes
            }
            st.close()
        }
        val starts = HashMap<String, Int>()
        if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val ev = usm.queryEvents(start, now)
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == FG_SERVICE_START) starts[e.packageName] = (starts[e.packageName] ?: 0) + 1 }
        }
        val prot = protectedSet(ctx)
        val pm = ctx.packageManager
        return pm.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName && it.packageName !in prot && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { HungryApp(it.packageName, it.loadLabel(pm).toString(), perUid[it.uid] ?: 0L, starts[it.packageName] ?: 0) }
            .filter { it.backgroundBytes >= (5L shl 20) || it.serviceStarts >= 20 }
            .sortedByDescending { it.backgroundBytes }
            .take(limit)
    }
}

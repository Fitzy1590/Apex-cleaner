package com.fitzy.apexcleaner.core

import android.app.ActivityManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.os.BatteryManager
import android.os.Process

data class ReleaseResult(val tried: Int, val accepted: Int, val why: String)
data class DrainReport(val apps: List<DrainApp>, val wakeCountsKnown: Boolean)
data class Footprint(val memKb: Long, val dataBytes7d: Long)

/** Mode presets, gentle memory release, battery drain detective, before/after proof and Apex's own footprint. Nothing here closes an app. */
object PeakTools {
    private const val DAY = 86_400_000L
    private fun p(ctx: Context, n: String) = ctx.applicationContext.getSharedPreferences(n, Context.MODE_PRIVATE)

    // ---- Mode presets ----
    fun activeMode(ctx: Context) = p(ctx, "modes").getString("active", "")?.takeIf { it in ModeRules.modes }.orEmpty()

    /** Applies "game", "work" or "night"; "off" puts back what was set before the first mode. Returns a plain-words result. Call off the main thread. */
    fun applyMode(ctx: Context, mode: String): String {
        val sp = p(ctx, "modes")
        val target: ModeBundle
        if (mode == "off") {
            if (activeMode(ctx).isEmpty()) return "No mode is on."
            target = ModeBundle(sp.getString("s_smooth", "normal").orEmpty(), sp.getBoolean("s_boost", true), sp.getBoolean("s_limiter", true), sp.getBoolean("s_night", false), sp.getBoolean("s_sleep", false))
        } else {
            target = ModeRules.bundle(mode) ?: return "Unknown mode."
            if (activeMode(ctx).isEmpty()) sp.edit()
                .putString("s_smooth", AppSettings.smoothLevel(ctx)).putBoolean("s_boost", AppSettings.foregroundBoost(ctx)).putBoolean("s_limiter", AppSettings.limiter(ctx))
                .putBoolean("s_night", AppSettings.nightPause(ctx)).putBoolean("s_sleep", AppSettings.autoSleep(ctx)).apply()
        }
        AppSettings.setForegroundBoost(ctx, target.boost); AppSettings.setLimiter(ctx, target.limiter)
        AppSettings.setNightPause(ctx, target.nightPause); AppSettings.setAutoSleep(ctx, target.autoSleep)
        var note = ""
        if (AppSettings.smoothLevel(ctx) != target.smooth && !InstantMode.setLevel(ctx, target.smooth)) note = " Animations were not changed: start the helper app and allow it first."
        sp.edit().putString("active", if (mode == "off") "" else mode).apply()
        return (if (mode == "off") "Mode off, your earlier settings are back." else "${ModeRules.label(mode)} mode is on.") + note +
            " Network changes apply the next time the shield is switched on."
    }

    // ---- Gentle memory release ----
    /** Asks the biggest non-protected apps to give back spare memory. Android decides; nothing is closed. Null = helper not ready. Call off the main thread. */
    fun releaseMemory(ctx: Context): ReleaseResult? {
        val before = snap(ctx)
        val hogs = PerfTools.memoryHogs(ctx) ?: return null
        val targets = PerfRules.trimTargets(hogs.map { it.pkg }, PerfTools.protectedSet(ctx))
        var accepted = 0; var why = ""
        val ok = ShizukuBridge.withService(ctx) { svc ->
            for (t in targets) {
                if (runCatching { svc.trimMemory(t) }.getOrDefault(false)) accepted++
                else { if (why.isEmpty()) why = svc.lastOutput(); DiagLog.log(ctx, "trim", "$t refused: ${svc.lastOutput()}") }
            }
        }
        if (ok == null) return null
        Thread.sleep(1500)
        saveProof(ctx, "Gentle memory release", before, snap(ctx))
        return ReleaseResult(targets.size, accepted, why)
    }

    // ---- Battery Drain Detective ----
    /** Apps that stand out for background wake-ups, background data or background starts. Wake counts need the helper; without it only data and starts count. */
    fun drain(ctx: Context): DrainReport {
        val wake: Map<String, Int>? = ShizukuBridge.withService(ctx) { svc ->
            svc.wakeups().mapNotNull { l -> l.substringBefore('\t').toIntOrNull()?.let { l.substringAfter('\t') to it } }.toMap()
        }
        val hung = PerfTools.hungry(ctx, 200).associateBy { it.pkg }
        val prot = PerfTools.protectedSet(ctx)
        val pm = ctx.packageManager
        val out = (hung.keys + wake.orEmpty().keys).filter { it != ctx.packageName && it !in prot && !PerfRules.looksLikeAlarmApp(it) }.mapNotNull { pkg ->
            val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || pm.getLaunchIntentForPackage(pkg) == null) return@mapNotNull null
            val h = hung[pkg]; val w = wake?.get(pkg) ?: 0
            val adv = DrainRules.advice(w, h?.backgroundBytes ?: 0L, h?.serviceStarts ?: 0) ?: return@mapNotNull null
            DrainApp(pkg, ai.loadLabel(pm).toString(), w, h?.backgroundBytes ?: 0L, h?.serviceStarts ?: 0, adv)
        }.sortedWith(compareByDescending<DrainApp> { it.advice.ordinal }.thenByDescending { it.wakeups }.thenByDescending { it.bgBytes }).take(8)
        return DrainReport(out, wake != null)
    }

    /** Sleep (Android's rarely-used level) or Restrict (no background running). Both are undone from the Apps tab. Returns true if Android accepted it. */
    fun actOn(ctx: Context, a: DrainApp): Boolean = when (a.advice) {
        Advice.Sleep -> PerfTools.sleep(ctx, listOf(a.pkg)) > 0
        Advice.Restrict -> PerfTools.blockAutoStart(ctx, listOf(a.pkg)) > 0
    }

    // ---- Before / After proof ----
    fun snap(ctx: Context): Snap {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val t = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return Snap(mi.availMem / 1024, t)
    }

    fun saveProof(ctx: Context, label: String, before: Snap, after: Snap) =
        p(ctx, "proof").edit().putString("label", label).putString("lines", ProofRules.lines(before, after).joinToString("\n")).putLong("at", System.currentTimeMillis()).apply()

    /** Label, lines and time of the last measured action, or null. */
    fun lastProof(ctx: Context): Triple<String, List<String>, Long>? {
        val sp = p(ctx, "proof")
        val l = sp.getString("label", null) ?: return null
        return Triple(l, sp.getString("lines", "").orEmpty().split('\n').filter { it.isNotBlank() }, sp.getLong("at", 0L))
    }

    // ---- Apex's own footprint ----
    fun footprint(ctx: Context): Footprint {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = runCatching { am.getProcessMemoryInfo(intArrayOf(Process.myPid())).first().totalPss.toLong() }.getOrDefault(0L)
        val nsm = ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val now = System.currentTimeMillis(); var bytes = 0L
        for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) runCatching {
            val st = nsm.querySummary(type, null, now - 7 * DAY, now); val b = android.app.usage.NetworkStats.Bucket()
            while (st.hasNextBucket()) { st.getNextBucket(b); if (b.uid == Process.myUid()) bytes += b.rxBytes + b.txBytes }
            st.close()
        }
        return Footprint(mem, bytes)
    }
}

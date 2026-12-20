package com.fitzy.apexcleaner.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.fitzy.apexcleaner.core.DebloatRules.Verdict

/** Debloater (owner request 2026-12-11): read-only scan of system apps, plus reversible "turn off" through the helper. */
object DebloatTools {
    private const val PREFS = "debloat"
    private const val OFF_BY_US = "off_by_us"

    data class Item(val pkg: String, val label: String, val verdict: Verdict, val reason: String, val off: Boolean)

    /** Preinstalled system apps, safe-to-turn-off first. Reads only; nothing is changed. */
    fun scan(ctx: Context): List<Item> {
        val pm = ctx.packageManager
        val prot = PerfTools.protectedSet(ctx)
        val home = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.toSet()
        return pm.getInstalledApplications(0)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            .map { ai ->
                val r = DebloatRules.rate(ai.packageName, prot.contains(ai.packageName), ai.packageName in home,
                    ai.packageName == ctx.packageName || ai.packageName == ShizukuBridge.HELPER_PACKAGE)
                val off = runCatching { pm.getApplicationEnabledSetting(ai.packageName) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER }.getOrDefault(false)
                Item(ai.packageName, runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName), r.verdict, r.reason, off)
            }
            .sortedWith(compareBy<Item>({ it.verdict.ordinal }, { it.label.lowercase() }))
    }

    /** Apps this tool turned off and has not yet turned back on. */
    fun turnedOff(ctx: Context): Set<String> = prefs(ctx).getStringSet(OFF_BY_US, emptySet()).orEmpty().toSet()

    /** Turns off the given safe-list apps. Returns how many changed, or -1 if the helper is not ready. Protected names are dropped again here and in the helper. */
    fun turnOff(ctx: Context, pkgs: List<String>): Int {
        val prot = PerfTools.protectedSet(ctx)
        val list = pkgs.filter { DebloatRules.mayDisable(it, prot.contains(it)) }
        if (list.isEmpty()) return 0
        return ShizukuBridge.withService(ctx) { svc ->
            var done = 0
            list.forEach { p ->
                if (runCatching { svc.setPackageEnabled(p, false) }.getOrDefault(false)) { done++; remember(ctx, p, true) }
                else DiagLog.log(ctx, "debloat", "$p not turned off: ${svc.lastOutput()}")
            }
            done
        } ?: -1
    }

    /** Turns back on everything this tool turned off. Returns how many came back, or -1 if the helper is not ready. */
    fun turnBackOn(ctx: Context): Int {
        val list = turnedOff(ctx).toList()
        if (list.isEmpty()) return 0
        return ShizukuBridge.withService(ctx) { svc ->
            var back = 0
            list.forEach { p ->
                if (runCatching { svc.setPackageEnabled(p, true) }.getOrDefault(false)) { back++; remember(ctx, p, false) }
            }
            back
        } ?: -1
    }

    private fun remember(ctx: Context, pkg: String, off: Boolean) {
        val s = turnedOff(ctx).toMutableSet()
        if (off) s += pkg else s -= pkg
        prefs(ctx).edit().putStringSet(OFF_BY_US, s).apply()
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

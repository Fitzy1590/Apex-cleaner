package com.fitzy.apexcleaner.core

enum class StorageLevel { Good, Low, Critical }

/** One installed app, as far as the performance tools need to know. lastUsedMs 0 = Android does not know. */
data class AppLite(
    val pkg: String, val label: String, val lastUsedMs: Long, val installedMs: Long,
    val sizeBytes: Long, val isSystem: Boolean,
)

/** Pure rules for the performance tools (storage health, sleepy apps, hungry apps, forgotten apps). Unit-tested. */
object PerfRules {
    const val SLEEP_DAYS = 30
    const val FORGOTTEN_DAYS = 60
    private const val DAY = 86_400_000L

    /** Android's "rarely used" level is the only one apps are ever pushed down to; the others exist only to put things back. */
    val allowedBuckets = mapOf("active" to 10, "working_set" to 20, "frequent" to 30, "rare" to 40, "restricted" to 45)
    const val RARE = 40
    const val RESTRICTED = 45

    /** Owner rule (2026-12-07): alarm, clock and timer apps are never put to sleep. Name check is a safety net on top of the alarm-permission and alarm-intent checks. */
    fun looksLikeAlarmApp(pkg: String): Boolean = pkg.lowercase().let { p -> listOf("alarm", "clock", "timer", "wakeup").any { it in p } }

    /**
     * The one exclusion gate for every app-touching path (sleep, deep sleep, Stop, restrict, trim, auto runs).
     * [protectedPkgs] must already hold the whitelist, banking and protected apps. No exceptions.
     */
    fun mayAct(pkg: String, protectedPkgs: Set<String>): Boolean =
        isPackageName(pkg) && pkg !in protectedPkgs && pkg !in ProtectedApps.ALWAYS_PROTECTED && !looksLikeAlarmApp(pkg)

    fun allowedTargets(pkgs: List<String>, protectedPkgs: Set<String>): List<String> = pkgs.filter { mayAct(it, protectedPkgs) }

    /** Saved "pkg|oldValue" or "pkg" entries whose app is excluded now (protected after it was put to sleep). They must be restored. */
    fun nowExcluded(saved: Set<String>, protectedPkgs: Set<String>): Set<String> =
        saved.filter { !mayAct(it.substringBefore('|'), protectedPkgs) }.toSet()

    fun storageLevel(freePct: Int) = when {
        freePct >= 15 -> StorageLevel.Good
        freePct >= 10 -> StorageLevel.Low
        else -> StorageLevel.Critical
    }

    fun storageMessage(l: StorageLevel) = when (l) {
        StorageLevel.Good -> "Plenty of room. Phones run best with 10-15% or more free."
        StorageLevel.Low -> "Getting full. Phones slow down when storage is nearly full."
        StorageLevel.Critical -> "Nearly full. This slows the whole phone. Free some space now."
    }

    /** Not a system app, known to be unused for [days], and installed at least that long ago. Unknown use = never suggested. */
    fun unusedFor(a: AppLite, now: Long, days: Int) =
        !a.isSystem && a.lastUsedMs > 0 && now - a.lastUsedMs >= days * DAY && now - a.installedMs >= days * DAY

    fun sleepy(apps: List<AppLite>, protectedPkgs: Set<String>, now: Long): List<AppLite> =
        apps.filter { mayAct(it.pkg, protectedPkgs) && unusedFor(it, now, SLEEP_DAYS) }.sortedBy { it.label.lowercase() }

    fun forgotten(apps: List<AppLite>, protectedPkgs: Set<String>, now: Long): List<AppLite> =
        apps.filter { it.pkg !in protectedPkgs && unusedFor(it, now, FORGOTTEN_DAYS) }.sortedByDescending { it.sizeBytes }

    fun idleDays(a: AppLite, now: Long) = ((now - a.lastUsedMs) / DAY).toInt()

    /** Plain label for how much an app used the connection while you were not looking, over 7 days. */
    fun hungryLevel(bytes: Long) = when {
        bytes >= 300L shl 20 -> "High"
        bytes >= 75L shl 20 -> "Medium"
        else -> "Low"
    }

    private val pkgRe = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    fun isPackageName(s: String) = s.length <= 200 && pkgRe.matches(s)

    fun bucketName(n: Int): String? = allowedBuckets.entries.firstOrNull { it.value == n }?.key
    /** Reads the answer of `am get-standby-bucket`: a bare number, or text such as "40" / "RARE" / "bucket: 40". -1 = unreadable. */
    fun parseBucket(out: String): Int {
        val t = out.trim()
        t.toIntOrNull()?.let { return it }
        Regex("\\b(10|20|30|40|45)\\b").find(t)?.let { return it.value.toInt() }
        val names = mapOf("ACTIVE" to 10, "WORKING_SET" to 20, "FREQUENT" to 30, "RARE" to 40, "RESTRICTED" to 45)
        return names.entries.firstOrNull { Regex("\\b${it.key}\\b", RegexOption.IGNORE_CASE).containsMatchIn(t) }?.value ?: -1
    }

    /** Stop-all list: user-installed apps with a launcher icon, minus protected apps, alarm/clock apps and this app. */
    fun stoppable(apps: List<AppLite>, protectedPkgs: Set<String>): List<AppLite> =
        apps.filter { !it.isSystem && mayAct(it.pkg, protectedPkgs) }.sortedBy { it.label.lowercase() }

    /** True if `cmd appops get ... RUN_ANY_IN_BACKGROUND` says the app is blocked from running in the background. */
    fun backgroundBlocked(out: String): Boolean = Regex("RUN_ANY_IN_BACKGROUND\\s*:\\s*(ignore|deny|errored)", RegexOption.IGNORE_CASE).containsMatchIn(out)

    /** One process from "dumpsys meminfo": memory in KB (PSS). */
    data class ProcMem(val process: String, val kb: Long) { val pkg: String get() = process.substringBefore(':') }

    private val memLine = Regex("^\\s*([\\d,]+)K: (\\S+)")

    /** Reads the "Total PSS by process" block of `dumpsys meminfo`, biggest first. */
    fun parseMeminfo(out: String): List<ProcMem> {
        val lines = out.lineSequence().dropWhile { !it.startsWith("Total PSS by process") }.drop(1).takeWhile { it.isNotBlank() }
        return lines.mapNotNull { l -> memLine.find(l)?.let { ProcMem(it.groupValues[2], it.groupValues[1].replace(",", "").toLongOrNull() ?: return@mapNotNull null) } }.toList()
    }

    /** Several processes of one app are added together. */
    fun memoryByApp(procs: List<ProcMem>): List<Pair<String, Long>> =
        procs.groupBy { it.pkg }.map { (k, v) -> k to v.sumOf { it.kb } }.sortedByDescending { it.second }

    /** Apps worth asking to tidy up: not protected, not alarm/clock looking. */
    fun trimTargets(pkgs: List<String>, protectedPkgs: Set<String>): List<String> =
        allowedTargets(pkgs, protectedPkgs)

    private val videoExt = setOf("mp4", "mkv", "mov", "avi", "3gp", "webm", "m4v")
    enum class FileFilter { All, Videos, Downloads, Old }

    /** Largest-files quick filters. [rootPath] is the phone-storage root, used for the Download folder test. */
    fun filterBig(list: List<BigFile>, f: FileFilter, rootPath: String, now: Long): List<BigFile> = when (f) {
        FileFilter.All -> list
        FileFilter.Videos -> list.filter { it.path.substringAfterLast('.', "").lowercase() in videoExt }
        FileFilter.Downloads -> list.filter { it.path.removePrefix(rootPath).startsWith("/Download", ignoreCase = true) }
        FileFilter.Old -> list.filter { now - it.modifiedMs >= 365 * DAY }
    }
}

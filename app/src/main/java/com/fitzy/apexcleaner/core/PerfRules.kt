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
    val allowedBuckets = mapOf("active" to 10, "working_set" to 20, "frequent" to 30, "rare" to 40)
    const val RARE = 40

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
        apps.filter { it.pkg !in protectedPkgs && unusedFor(it, now, SLEEP_DAYS) }.sortedBy { it.label.lowercase() }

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
    fun parseBucket(out: String): Int = out.trim().toIntOrNull() ?: -1
}

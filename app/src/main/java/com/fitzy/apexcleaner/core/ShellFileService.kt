package com.fitzy.apexcleaner.core

import java.io.File
import kotlin.system.exitProcess

/**
 * Runs in the Shizuku helper process (shell level). It can reach other apps' cache folders on
 * shared storage, which normal apps cannot on Android 11+. It re-checks every path itself
 * so even a bad request can only ever remove files inside Android/data/<app>/cache.
 */
class ShellFileService : IShellFiles.Stub() {
    override fun destroy() { exitProcess(0) }

    override fun cachePackages(): Array<String> =
        File(DATA_ROOT).listFiles()?.filter { File(it, "cache").isDirectory }?.map { it.name }.orEmpty().toTypedArray()

    override fun cacheFiles(pkg: String): Array<String> {
        if (!isPlainName(pkg)) return emptyArray()
        val out = ArrayList<String>()
        File(DATA_ROOT, "$pkg/cache").walkTopDown().filter { it.isFile }.take(MAX_FILES).forEach {
            out += "${it.length()}\t${it.path}"
        }
        return out.toTypedArray()
    }

    override fun deleteCacheFiles(paths: Array<String>): BooleanArray =
        BooleanArray(paths.size) { i -> isCacheFile(paths[i]) && File(paths[i]).delete() }

    override fun getAnimScale(key: String): String =
        if (InstantModeRules.isAnimKey(key)) run(arrayOf("settings", "get", "global", key)).trim() else ""

    override fun setAnimScale(key: String, value: String): Boolean =
        InstantModeRules.isAnimKey(key) && InstantModeRules.isValidScale(value) &&
            run(arrayOf("settings", "put", "global", key, value)).isEmpty()

    override fun getSensorBlocked(sensor: String): Int {
        if (!PrivacyModeRules.isSensor(sensor)) return -1
        return PrivacyModeRules.parseBlocked(run(arrayOf("cmd", "sensor_privacy", "is_enabled", "0", sensor)))
    }

    override fun setSensorBlocked(sensor: String, blocked: Boolean): Boolean {
        if (!PrivacyModeRules.isSensor(sensor)) return false
        run(arrayOf("cmd", "sensor_privacy", if (blocked) "enable" else "disable", "0", sensor))
        return getSensorBlocked(sensor) == (if (blocked) 1 else 0)
    }

    override fun getStandbyBucket(pkg: String): Int =
        if (PerfRules.isPackageName(pkg)) PerfRules.parseBucket(run(arrayOf("am", "get-standby-bucket", pkg))) else -1

    override fun setStandbyBucket(pkg: String, bucket: String): Boolean =
        PerfRules.isPackageName(pkg) && pkg !in ProtectedApps.ALWAYS_PROTECTED && !PerfRules.looksLikeAlarmApp(pkg) && PerfRules.allowedBuckets.containsKey(bucket) &&
            run(arrayOf("am", "set-standby-bucket", pkg, bucket)).isBlank()

    override fun lastOutput(): String = last

    override fun forceStop(pkg: String): Boolean =
        mayTouch(pkg) && stopAndVerify(pkg)

    /** Force stop, then confirm no process is left; one retry. False = app is still (or again) running. */
    private fun stopAndVerify(pkg: String): Boolean {
        repeat(2) {
            val out = run(arrayOf("am", "force-stop", pkg))
            if (!out.isBlank()) { last = "Android said: ${out.trim().take(120)}"; return false }
            Thread.sleep(250)
            if (isRunning(pkg) != true) return true
        }
        last = "app was still running after Force stop"
        return false
    }

    /** True/false from the process list; null if the list could not be read (then trust the stop result). */
    private fun isRunning(pkg: String): Boolean? {
        val lines = run(arrayOf("ps", "-A", "-o", "NAME")).lines()
        if (lines.size < 20) return null
        return lines.any { val n = it.trim(); n == pkg || n.startsWith("$pkg:") }
    }

    override fun setBackgroundBlocked(pkg: String, blocked: Boolean): Boolean {
        if (!mayTouch(pkg)) return false
        run(arrayOf("cmd", "appops", "set", pkg, "RUN_ANY_IN_BACKGROUND", if (blocked) "ignore" else "default"))
        return getBackgroundBlocked(pkg) == (if (blocked) 1 else 0)
    }

    override fun getBackgroundBlocked(pkg: String): Int =
        if (!PerfRules.isPackageName(pkg)) -1
        else run(arrayOf("cmd", "appops", "get", pkg, "RUN_ANY_IN_BACKGROUND")).let { if (it.contains("RUN_ANY_IN_BACKGROUND")) (if (PerfRules.backgroundBlocked(it)) 1 else 0) else -1 }

    /** Same refusals as sleep: bad names, clock/system/push/helper apps, alarm-looking names. */
    private fun mayTouch(pkg: String) = PerfRules.isPackageName(pkg) && pkg !in ProtectedApps.ALWAYS_PROTECTED && !PerfRules.looksLikeAlarmApp(pkg)

    override fun memoryByProcess(): Array<String> =
        PerfRules.parseMeminfo(run(arrayOf("dumpsys", "meminfo"))).take(80).map { "${it.kb}\t${it.process}" }.toTypedArray()

    /** Asks one app to give back spare memory (Android's own trim request). Never closes it. Same refusals as sleep. */
    override fun trimMemory(pkg: String): Boolean =
        mayTouch(pkg) && run(arrayOf("am", "send-trim-memory", "--user", "0", pkg, "BACKGROUND")).isBlank()

    /** "wakeups<TAB>package" lines from Android's alarm report, most first (read only). */
    override fun wakeups(): Array<String> =
        DrainRules.parseWakeups(run(arrayOf("dumpsys", "alarm"))).take(60).map { "${it.wakeups}\t${it.pkg}" }.toTypedArray()

    /** Debloater: only the explicit safe list can be turned off; turning back on is always allowed for a valid name. Checked with pm list packages -d. */
    override fun setPackageEnabled(pkg: String, enabled: Boolean): Boolean {
        if (!PerfRules.isPackageName(pkg)) return false
        if (enabled) run(arrayOf("pm", "enable", "--user", "0", pkg))
        else {
            if (!DebloatRules.mayDisable(pkg, ProtectedApps.ALWAYS_PROTECTED.contains(pkg))) { last = "refused: not on the safe list"; return false }
            run(arrayOf("pm", "disable-user", "--user", "0", pkg))
        }
        val off = DebloatRules.parseDisabled(run(arrayOf("pm", "list", "packages", "-d", "--user", "0")))
        return (pkg in off) == !enabled
    }

    @Volatile private var last = ""

    private fun run(cmd: Array<String>): String = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText().also { p.waitFor() }
    }.getOrDefault("error").also { last = it.trim().take(160) }

    companion object {
        const val DATA_ROOT = "/storage/emulated/0/Android/data"
        const val MAX_FILES = 3000

        private fun isPlainName(s: String) = s.isNotEmpty() && s != "." && s != ".." && '/' !in s

        /** /storage/emulated/0/Android/data/<pkg>/cache/... with no path tricks. */
        fun isCacheFile(path: String): Boolean {
            if (!path.startsWith("$DATA_ROOT/") || path.contains("/../") || path.endsWith("/..")) return false
            val parts = path.removePrefix("$DATA_ROOT/").split('/')
            return parts.size >= 3 && isPlainName(parts[0]) && parts[1] == "cache" && parts.last().isNotEmpty()
        }
    }
}

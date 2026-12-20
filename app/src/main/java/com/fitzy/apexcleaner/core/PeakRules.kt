package com.fitzy.apexcleaner.core

/** What a mode changes. Only settings that already exist; nothing is ever closed. */
data class ModeBundle(val smooth: String, val boost: Boolean, val limiter: Boolean, val nightPause: Boolean, val autoSleep: Boolean)

/** Pure rules for the Game / Work / Night mode presets. */
object ModeRules {
    val modes = listOf("game", "work", "night")
    fun label(m: String) = when (m) { "game" -> "Game"; "work" -> "Work"; "night" -> "Night"; else -> "Off" }
    fun blurb(m: String) = when (m) {
        "game" -> "Snappy animations, background apps share a small slice of the connection."
        "work" -> "Balanced: normal animations, the app you use gets first call."
        "night" -> "Night data pause and weekly sleep for unused apps."
        else -> ""
    }
    fun bundle(m: String): ModeBundle? = when (m) {
        "game" -> ModeBundle("snappy", true, true, false, false)
        "work" -> ModeBundle("normal", true, true, false, false)
        "night" -> ModeBundle("normal", true, true, true, true)
        else -> null
    }
}

/** Night data pause: after the screen has been off 30 minutes, apps in the tunnel wait for the connection (never dropped). */
object NightPause {
    const val AFTER_MS = 30 * 60_000L
    const val DOWN = 24L * 1024
    const val UP = 8L * 1024
    fun active(enabled: Boolean, screenOffSince: Long, now: Long) = enabled && screenOffSince > 0 && now - screenOffSince >= AFTER_MS
}

enum class Advice(val label: String, val button: String) {
    Sleep("Moderately busy in the background", "Sleep it"),
    Restrict("Very busy in the background", "Restrict it"),
}

data class WakeCount(val pkg: String, val wakeups: Int)
data class DrainApp(val pkg: String, val label: String, val wakeups: Int, val bgBytes: Long, val starts: Int, val advice: Advice)

/** Pure rules for the Battery Drain Detective. */
object DrainRules {
    private val wakeLine = Regex("^\\s*u\\d+[a-z]*\\d*:(\\S+)\\s+\\+\\S+\\s+running,\\s+(\\d+)\\s+wakeups")

    /** Reads the per-app "N wakeups" lines of `dumpsys alarm`; several users or lines of one app are added together. */
    fun parseWakeups(out: String): List<WakeCount> =
        out.lineSequence().mapNotNull { l -> wakeLine.find(l)?.let { it.groupValues[1] to it.groupValues[2].toInt() } }
            .groupBy({ it.first }, { it.second }).map { (k, v) -> WakeCount(k, v.sum()) }.sortedByDescending { it.wakeups }

    /** null = nothing stands out, so the app is not listed. Android's own wake counts are cumulative since boot or last reset. */
    fun advice(wakeups: Int, bgBytes: Long, starts: Int): Advice? = when {
        wakeups >= 200 || starts >= 60 || bgBytes >= (300L shl 20) -> Advice.Restrict
        wakeups >= 60 || starts >= 20 || bgBytes >= (75L shl 20) -> Advice.Sleep
        else -> null
    }
}

/** Free memory and heat at one moment. */
data class Snap(val freeKb: Long, val tempTenthsC: Int)

/** Pure text for the Before / After proof card. */
object ProofRules {
    fun lines(b: Snap, a: Snap): List<String> {
        val out = ArrayList<String>()
        val d = a.freeKb - b.freeKb
        out += if (d == 0L) "Free memory: no change (${formatBytes(a.freeKb * 1024)})"
        else "Free memory: ${formatBytes(b.freeKb * 1024)} to ${formatBytes(a.freeKb * 1024)} (${if (d > 0) "+" else "-"}${formatBytes(kotlin.math.abs(d) * 1024)})"
        if (b.tempTenthsC > 0 && a.tempTenthsC > 0) out += "Battery temperature: %.1f C to %.1f C".format(b.tempTenthsC / 10.0, a.tempTenthsC / 10.0)
        return out
    }
}

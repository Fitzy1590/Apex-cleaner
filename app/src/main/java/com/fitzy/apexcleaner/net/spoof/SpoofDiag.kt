package com.fitzy.apexcleaner.net.spoof

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Short log of Location Spoof steps, kept in memory only (last 200 lines). Written only from steps and counts:
 * never relay addresses, host names, keys, certificates or any user traffic. Exported only when Luke taps "Copy diagnostics".
 */
object SpoofDiag {
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized fun add(msg: String) {
        lines.addLast("${fmt.format(Date())} $msg")
        while (lines.size > 200) lines.removeFirst()
    }

    @Synchronized fun export(extra: String): String =
        "Apex Location Spoof diagnostics (no addresses or keys included)\n" + extra + "\n" + lines.joinToString("\n") + "\n"

    @Synchronized fun clear() = lines.clear()
}

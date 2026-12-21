package com.fitzy.apexcleaner.core

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Optional on-demand diagnostics. Off by default: while off, [log] returns at once and writes nothing. Log is capped at 200 KB. */
object DiagLog {
    private const val MAX = 200_000L
    private fun file(ctx: Context) = File(ctx.applicationContext.cacheDir, "diag.log")

    fun enabled(ctx: Context) = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("diag_log", false)
    fun setEnabled(ctx: Context, on: Boolean) = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("diag_log", on).apply()

    private val secret = Regex("(?i)(token|passw\\w*|secret|cookie|swid|espn_s2|api[_-]?key|authorization|bearer)(\\s*[=:]\\s*)\\S+")
    private val longBlob = Regex("[A-Za-z0-9+/=_-]{32,}")

    /** Removes anything that looks like a password, token, cookie or key. */
    fun sanitize(s: String) = s.replace(secret) { "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]" }.replace(longBlob, "[REDACTED]")

    @Synchronized fun log(ctx: Context, tag: String, msg: String) {
        if (!enabled(ctx)) return
        runCatching {
            val f = file(ctx)
            if (f.length() > MAX) f.writeText(f.readText().takeLast((MAX / 2).toInt()))
            f.appendText("${SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())} [$tag] ${sanitize(msg).take(400)}\n")
        }
    }

    fun clear(ctx: Context) { runCatching { file(ctx).delete() } }

    /** Builds one .txt (phone and app facts + the saved log) and opens the share sheet. */
    fun export(ctx: Context) {
        val c = ctx.applicationContext
        val dir = File(c.cacheDir, "exports").apply { mkdirs() }
        val out = File(dir, "apex-diagnostics.txt")
        val info = runCatching { c.packageManager.getPackageInfo(c.packageName, 0) }.getOrNull()
        val text = buildString {
            appendLine("Apex Cleaner diagnostics, ${Date()}")
            appendLine("App ${info?.versionName}")
            appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Helper ready: ${runCatching { ShizukuBridge.isReady(c) }.getOrDefault(false)}")
            appendLine("Last helper failure: ${sanitize(ShizukuBridge.lastFailure)}")
            appendLine("Last Stop apps: tried ${PerfTools.lastStopTried}, stopped ${PerfTools.lastStopDone}, first refusal: ${sanitize(PerfTools.lastStopWhy)}")
            appendLine("Last Sleepy apps: ${sanitize(PerfTools.lastSleepReport)}")
            appendLine("Logging switch: ${if (enabled(c)) "on" else "off"}")
            // Location Spoof steps are always kept (memory only, no addresses or keys), whatever the logging switch says.
            appendLine("---- location spoof ----")
            appendLine(com.fitzy.apexcleaner.net.spoof.SpoofDiag.export("spoof on=${com.fitzy.apexcleaner.net.spoof.SpoofState.wanted.value}").trimEnd())
            appendLine("---- log ----")
            append(file(c).takeIf { it.exists() }?.readText() ?: "(empty: switch logging on, repeat the problem, then export)\n")
        }
        out.writeText(sanitize(text))
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", out)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Send diagnostics").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

package com.fitzy.apexcleaner.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves the user's own choices to a file and puts them back after a reinstall.
 * Only the keys listed here are read or written. Left out on purpose: the PIN, and records of
 * changes made to the phone (slept or disabled apps, speeds, modes), which would be untrue after a reinstall.
 */
object Backup {
    private enum class Type { BOOL, INT, FLOAT, TEXT, SET }

    private val keys: Map<String, Map<String, Type>> = mapOf(
        "settings" to (listOf(
            "auto_sleep", "night_clean", "doh", "router_dns", "nxdomain", "block_sidestep", "allow_adblock_checks",
            "hide_ad_boxes", "hide_ad_notices", "limiter", "foreground_boost", "paywall_reader", "charge_chime",
            "night_pause", "diag_log", "voice_typing",
        ).associateWith { Type.BOOL } + mapOf("voice_button" to Type.INT, "sleep_level" to Type.TEXT, "spoof_country" to Type.TEXT)),
        "whitelist" to mapOf("packages" to Type.SET),
        "shield_rules" to mapOf("allow" to Type.SET, "deny" to Type.SET),
        "quiet_hours" to mapOf("rules" to Type.TEXT),
        "charging" to mapOf("limit" to Type.INT, "hot" to Type.FLOAT, "fast" to Type.BOOL),
    )

    fun encode(files: Map<String, Map<String, Any?>>): String {
        val out = JSONObject()
        for ((file, allowed) in keys) {
            val o = JSONObject()
            for (k in allowed.keys) files[file]?.get(k)?.let { o.put(k, if (it is Set<*>) JSONArray(it) else it) }
            out.put(file, o)
        }
        return JSONObject().put("apexBackup", 1).put("files", out).toString(2)
    }

    /** Throws if the text is not an Apex backup. Unknown names and wrong kinds of value are skipped. */
    fun decode(text: String): Map<String, Map<String, Any>> {
        val root = JSONObject(text)
        require(root.getInt("apexBackup") == 1)
        val files = root.getJSONObject("files")
        return keys.mapValues { (file, allowed) ->
            val o = files.optJSONObject(file) ?: JSONObject()
            buildMap<String, Any> {
                for ((k, type) in allowed) {
                    val v = o.opt(k) ?: continue
                    val typed: Any? = when (type) {
                        Type.BOOL -> v as? Boolean
                        Type.INT -> (v as? Number)?.toInt()
                        Type.FLOAT -> (v as? Number)?.toFloat()
                        Type.TEXT -> v as? String
                        Type.SET -> (v as? JSONArray)?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? String }.toSet() }
                    }
                    if (typed != null) put(k, typed)
                }
            }
        }
    }

    fun export(ctx: Context): String =
        encode(keys.keys.associateWith { ctx.getSharedPreferences(it, Context.MODE_PRIVATE).all })

    fun restore(ctx: Context, text: String) {
        for ((file, values) in decode(text)) {
            val e = ctx.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for ((k, v) in values) when (v) {
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Float -> e.putFloat(k, v)
                is String -> e.putString(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
            e.apply()
        }
    }
}

package com.fitzy.apexcleaner.core

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/** User-chosen protected apps, stored privately on the device. */
class WhitelistStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.getSharedPreferences("whitelist", Context.MODE_PRIVATE)

    fun all(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty()
    fun add(pkg: String) {
        prefs.edit().putStringSet(KEY, all() + pkg).apply()
        // Protected means protected: wake it if it was put to sleep earlier (one-shot job, only if Sleepy apps ever ran).
        if (app.getSharedPreferences("perf_tools", Context.MODE_PRIVATE).let { it.contains("slept") || it.contains("no_background") })
            runCatching { androidx.work.WorkManager.getInstance(app).enqueue(androidx.work.OneTimeWorkRequestBuilder<RestoreExcludedWorker>().build()) }
    }
    fun remove(pkg: String) = prefs.edit().putStringSet(KEY, all() - pkg).apply()
    fun toggle(pkg: String) = if (pkg in all()) remove(pkg) else add(pkg)

    var lastFlagged: String?
        get() = prefs.getString(LAST_FLAGGED, null)
        set(v) = prefs.edit().putString(LAST_FLAGGED, v).apply()

    private companion object {
        const val KEY = "packages"
        const val LAST_FLAGGED = "last_flagged"
    }
}

/**
 * Works out which apps must never be interrupted: launchers, notification listeners,
 * widget hosts, media apps, alarm apps, plus anything the user whitelisted.
 * Only the owner-approved Stop apps tool (Apps tab) force-stops anything, and it skips every app here.
 */
class ProtectedApps(private val context: Context, private val store: WhitelistStore) {

    fun automatic(): Set<String> {
        val pm = context.packageManager
        val out = mutableSetOf(context.packageName)

        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL,
        ).forEach { out += it.activityInfo.packageName }

        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.split(':')?.mapNotNull { android.content.ComponentName.unflattenFromString(it)?.packageName }
            ?.let { out += it }

        AppWidgetManager.getInstance(context).installedProviders.forEach { out += it.provider.packageName }

        pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0)
            .forEach { out += it.serviceInfo.packageName }

        runCatching {
            pm.getPackagesHoldingPermissions(
                arrayOf(
                    "android.permission.SCHEDULE_EXACT_ALARM",
                    "android.permission.USE_EXACT_ALARM",
                ),
                0,
            ).forEach { out += it.packageName }
        }
        // Alarm, timer and clock apps (owner rule 2026-12-07): anything that answers Android's alarm requests.
        listOf("android.intent.action.SET_ALARM", "android.intent.action.SHOW_ALARMS", "android.intent.action.SET_TIMER", "android.intent.action.SHOW_TIMERS")
            .forEach { a -> runCatching { pm.queryIntentActivities(Intent(a), PackageManager.MATCH_ALL).forEach { out += it.activityInfo.packageName } } }
        // Keyboard and accessibility helpers are never stopped either.
        Settings.Secure.getString(context.contentResolver, "default_input_method")?.substringBefore('/')?.takeIf { it.isNotEmpty() }?.let { out += it }
        Settings.Secure.getString(context.contentResolver, "enabled_accessibility_services")
            ?.split(':')?.mapNotNull { android.content.ComponentName.unflattenFromString(it)?.packageName }?.let { out += it }
        out += ALWAYS_PROTECTED.filter { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }
        return out
    }

    /**
     * Apps that must stay outside the ad shield: launchers, notification listeners, exact-alarm apps and the clock.
     * Widget and media apps are not listed here, so their ads can be filtered (they are never slowed either way).
     */
    fun neverFiltered(): Set<String> {
        val pm = context.packageManager
        val out = mutableSetOf(context.packageName)
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
            .forEach { out += it.activityInfo.packageName }
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.split(':')?.mapNotNull { android.content.ComponentName.unflattenFromString(it)?.packageName }?.let { out += it }
        runCatching {
            pm.getPackagesHoldingPermissions(arrayOf("android.permission.SCHEDULE_EXACT_ALARM", "android.permission.USE_EXACT_ALARM"), 0)
                .forEach { out += it.packageName }
        }
        out += store.all() + ALWAYS_PROTECTED
        return out
    }

    fun isProtected(pkg: String): Boolean = pkg in store.all() || pkg in automatic()

    companion object {
        /** Clock, system UI and Google push apps are never throttled or interrupted. */
        val ALWAYS_PROTECTED = setOf(
            "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.android.deskclock", "com.android.systemui",
            "com.google.android.gms", "com.google.android.gsf",
            "moe.shizuku.privileged.api",
        )
    }
}

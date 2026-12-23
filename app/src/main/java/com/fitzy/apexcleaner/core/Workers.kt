package com.fitzy.apexcleaner.core

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Quiet health check. Posts a 1-tap card only when something really needs attention. */
class TuneWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (PowerPolicy.isPaused(applicationContext) || PowerPolicy.chargeHold(applicationContext)) return Result.success()
        val health = HealthMonitor(applicationContext).read()
        if (health.needsAttention) Notifier.postTip(applicationContext, health)
        return Result.success()
    }
}

/** Full safe clean, run only while charging and idle. */
class DeepCleanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        // Fast-charge care is on: wait so all power goes to the battery, then try again later.
        if (PowerPolicy.chargeHold(applicationContext)) return Result.retry()
        val b = applicationContext.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val pct = b?.let { it.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) } ?: 0
        val plugged = (b?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        // Ask Android: the remembered flag starts as "on" when the job itself started the app.
        val screenOn = (applicationContext.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
        val idleMin = NightlyRules.idleMinutes(screenOn, PowerPolicy.screenOffSince, System.currentTimeMillis())
        if (!NightlyRules.canRun(plugged, pct, screenOn, idleMin)) return Result.retry()
        SafeCleaner(applicationContext).clean()
        return Result.success()
    }
}

/** Weekly sleep for long-unused apps. Runs only while charging and idle, only if switched on, never closes anything. One try per week: no retry loops. */
class AutoSleepWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!AppSettings.autoSleep(c) || PowerPolicy.isPaused(c) || PowerPolicy.chargeHold(c) || !PerfTools.usageGranted(c)) return Result.success()
        PerfTools.restoreExcluded(c) // exclusion list wins: undo sleep for anything protected since the last run
        val apps = PerfRules.sleepy(PerfTools.installedApps(c, false), PerfTools.protectedSet(c), System.currentTimeMillis())
        if (apps.isNotEmpty()) DiagLog.log(c, "sleep", "auto: ${PerfTools.sleep(c, apps.map { it.pkg }, AppSettings.sleepLevel(c))} of ${apps.size} slept")
        return Result.success()
    }
}

/** One-shot, started when an app is added to Protected apps: puts it back if it was sleeping or restricted. No retries, no loop. */
class RestoreExcludedWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { PerfTools.restoreExcluded(applicationContext); return Result.success() }
}

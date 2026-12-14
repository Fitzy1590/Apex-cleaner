---
paths: ["app/src/main/java/**/core/Workers.kt", "app/src/main/java/**/core/PowerPolicy.kt", "app/src/main/java/**/core/NightlyRules.kt", "app/src/main/java/**/core/TunerService.kt"]
---
# WorkManager maintenance rules
- Heavy work only via WorkManager, never a loop or alarm-driven service.
- 3 AM job: `NightlyRules.delayToNextThreeAm` sets the delay; `NightlyRules.canRun` gates the run: plugged in AND battery > 80% AND screen off AND idle >= 30 min. Keep `NightlyRules` pure (no Android calls) and covered by unit tests.
- Deep clean constraints: `setRequiresCharging(true)` + `setRequiresDeviceIdle(true)`. Light checks: `setRequiresBatteryNotLow(true)`.
- Conditions not met: reschedule and return; never retry in a tight loop and never wake the device to force the run.
- `PowerPolicy.chargeHold` pauses only this app's own work. Never stop other apps.
- Workers delete only through `PathGuard`.

---
paths: ["app/src/main/java/**/core/Shizuku*.kt", "app/src/main/java/**/core/ShellFileService.kt", "app/src/main/java/**/core/CacheBreakdown.kt", "app/src/main/java/**/core/PathGuard.kt", "app/src/main/java/**/core/SafeCleaner.kt", "app/src/main/java/**/core/OtherAppCaches.kt"]
---
# Shizuku IPC + PathGuard rules
- Shizuku is optional. No helper, no permission or old Android: fall back to Android's own space request; never prompt for root.
- IPC goes only through `ShizukuBridge.withService` (UserService `ShellFileService`, AIDL `IShellFiles`). Bind, call, unbind; never keep the binder alive.
- Cache scans are read-only: `CacheBreakdown.classify` sorts paths into media / thumbnails / temp logs / webview / other. Scanning never deletes.
- Every delete passes `PathGuard` in the app AND again inside the helper process (second check). Add a test in `PathGuardTest` for any new deletable kind.
- Immutable blacklist: `shared_prefs`, `databases`, logins/tokens, settings, user media/documents, chat backups, anything under `Android/` except named cache dirs.
- Skip protected apps (`ProtectedApps`, whitelist, alarm/clock/timer). Helper refuses them too.
- Helper calls return a result per path; unreadable lists are "unknown", never "success".

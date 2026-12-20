---
paths: ["app/src/main/java/**/core/**/*.kt"]
---
# Engine rules
- Every delete must pass `PathGuard`; add a test for any new deletable kind.
- Never touch shared_prefs, databases, tokens, logins, settings, user media/documents. Only exception: Largest files (Storage tab), where the owner ticks each file and confirms; it goes through `PathGuard.mayDeleteChosenFile` (internal storage only, never `Android/`, links, settings, logins, chat backups). Same idea for Duplicates (newest copy kept) and the chat-media / screenshot sweeps (`PathGuard.maySweepFile`: only inside named folders, old enough, never Sent/Private/hidden/backups).
- Alarm, clock and timer apps are never put to sleep or touched (owner rule 2026-12-07): `ProtectedApps` covers alarm permissions and alarm intents, `PerfRules.looksLikeAlarmApp` is the name safety net, and the helper refuses them too.
- No force-stop / killBackgroundProcesses, except Stop apps (owner request 2026-12-07): user taps + confirms, helper `forceStop`, list = `PerfRules.stoppable` (never system, protected, whitelisted, alarm/clock, helper, keyboard, accessibility apps). Auto-start block = background-run permission set to Restricted, remembered, undone with one button. No restart loops, never automatic.
- Skip any package where `ProtectedApps.isProtected` is true.
- Background work: WorkManager; deep work requires charging + idle; honor `PowerPolicy.isPaused` and screen-off slowdown.
- Keep the foreground service tiny: read-only checks, long intervals.
- Gentle memory release (owner vote 2026-12-10) only sends Android's own trim request (`am send-trim-memory ... BACKGROUND`) through the helper; it never closes an app and skips protected, alarm/clock and helper apps (`PerfRules.trimTargets`, helper `mayTouch`). Drain detective actions reuse Sleepy apps / auto-start block (both undoable). Night data pause only paces by waiting (never drops) and never touches apps outside the tunnel.

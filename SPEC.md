# Apex Cleaner: Technical Architecture Blueprint

Code state, not wishes. Checkboxes of what is built live in `FEATURE_PROGRESS.md`. Package `com.fitzy.apexcleaner`; Kotlin, Compose (phone Material 3, TV Compose TV 1.0.0), WorkManager, Shizuku API (optional helper). Gradle: `./gradlew check --offline 2>&1 | head -50`.

## 1. No-Kill Process Policy
- No background task-killer loops: restart loops drain battery. No automatic stopping, no `killBackgroundProcesses` loops.
- Only exception (owner request 2026-12-07): the **Stop apps** tool. One tap plus confirm, via the Shizuku helper (`forceStop`), list from `PerfRules.stoppable`. Never protected, whitelisted, alarm/clock, system, keyboard or accessibility apps.
- Battery saving otherwise = slow Apex's own work (`PowerPolicy`) and restrict background-run only when the owner taps, always undoable.

## 2. Shizuku IPC Cache Inspection (no root)
- `ShizukuBridge.withService` binds `ShellFileService` (AIDL `IShellFiles`) running as the Shizuku shell user.
- `CacheBreakdown` scans each app's cache folder read-only and sorts into media, web/image thumbnails (incl. webview), temp logs and other. Without the helper: Android's own space request (`OtherAppCaches`).
- Deletes only through PathGuard (section 3), plus a second check inside the helper.

## 3. PathGuard Safety Guard
- `PathGuard` is the only delete gatekeeper (`PathGuardTest`). Immutable blacklist: `shared_prefs`, `databases`, logins/tokens, settings, user media and documents, chat backups.
- Narrow owner-confirmed exceptions: `mayDeleteChosenFile` (Largest files), `maySweepFile` (chat media / screenshots sweeps).

## 4. Pre-Resolution Local DNS Sinkhole
- `ApexVpnService` (local `VpnService`) parses each DNS query (`DnsPacket`), matches with `DomainTrie`, and answers `0.0.0.0` / `::` for ad/tracker domains locally, so no radio request is made for them.
- Allowed names go to `DnsUpstream` (DoH with plain fallback) via `DnsCache` (stale-serve, refresh, disk save). DoT (853) and DoH-bypass names are blocked (`SidestepGuard`).
- Safe lists (banking, push, clock, DRM, whitelist) always win over blocklists. Blocklists: StevenBlack, AdGuard, HaGeZi balanced, built-in starter list.
- The brief's "30% to 50% background battery saving" is **[UNKNOWN]**: not measured in this repo; do not claim it in the app.

## 5. NetValve Traffic Engine
- `TokenBucket.acquire` suspends; packets are never dropped. `NetPolicy` / `LimiterPolicy` decide who is paced (background apps only, Wi-Fi/mobile profiles, Foreground boost ~8 Mbps / 2 Mbps up).
- Never paced: on-screen app (incl. split-screen), streaming/media/game, VoIP, banking, push, clock, launchers, whitelist, DNS.

## 6. 3 AM WorkManager Maintenance Worker
- `NightlyRules.delayToNextThreeAm` schedules; `NightlyRules.canRun` gates: plugged in AND battery > 80% AND screen off AND idle >= 30 min. `Workers` / `PowerPolicy` use charging + device-idle constraints.
- Conditions not met: reschedule, no retry loop.

## 7. Audit findings (2026-12-14, read from code; nothing measured on a device)
Pillars 1 to 6 of the brief are already built; see `FEATURE_PROGRESS.md`. Findings below are proposals, not done work.

**Polling and services**
- [ESTABLISHED] `ApexVpnService` ran two separate 15 s timer tasks while the shield is on. Merged into one tick (done 2026-12-14). Correction to the first audit text: a Java scheduled executor does not hold a wake lock, so it does not wake a sleeping CPU by itself; the cost is CPU work while the phone is awake.
- [ESTABLISHED] `MainViewModel` polled shield history every 3 s even with the app in the background. Now skipped while the app screen is not showing (`PowerPolicy.uiVisible`, done 2026-12-14). A flow-based push is still a possible later step.
- [ESTABLISHED] `Relay` readers/writers wait with `wait(50)` polling when the app's TCP window is full, one thread per connection. Done 2026-12-14: wait is now 1000 ms (every ACK and close already call `notifyAll`), so polling drops 20x. Costs wakeups only while the limiter is active.
- [ESTABLISHED] `ApexVpnService.loop` copies every packet (`buf.copyOf(n)`) and reads a preference per packet (`blockSidestep`). Done 2026-12-14: the flag is re-read every 64 packets. The per-packet `copyOf` is kept: the copy is handed to other threads and the flow table, and ownership was not proven safe to change without a device test.
- [ESTABLISHED] Two foreground-style services exist (`TunerService` light service, `ApexVpnService`), both `START_STICKY`. The VPN one is required. Proposal: keep `TunerService` off unless charging engine needs it (charging already has its own receiver).
- [ESTABLISHED] WorkManager already holds the deferred work (`light_check` 30 min, `auto_sleep` 7 d, `deep_clean` daily with a 3 AM first delay). No legacy loop was found that needs moving to WorkManager.
- [PLAUSIBLE] Daily periodic work drifts from 3:00 AM after the first run (WorkManager flex and Doze). Proposal: chain `OneTimeWorkRequest` with `delayToNextThreeAm` instead of `PeriodicWorkRequest`.
- [PLAUSIBLE] `DeepCleanWorker` returns `Result.retry()` when conditions fail (`Workers.kt` line 27); WorkManager applies backoff, so it is not a tight loop, but a fresh one-time request at the next 3 AM is cleaner.
- [UNCERTAIN] `ApexVpnService.start()` uses a bare `startService` (`ApexVpnService.kt` line 466). Android 12+ may refuse background starts. Verify on a device.

**Memory and RAM**
- [ESTABLISHED] Only bitmap code: `AdBoxHider` screenshot (`wrapHardwareBuffer` copy), short-lived. No other bitmap decoding found.
- [ESTABLISHED] No `GlobalScope`, `runBlocking` or static `Context` holders found. Raw `Thread` is used for `apex-dns`, `apex-lists`, relay and mitm sessions; they end when the tunnel stops.
- [UNKNOWN] Idle RAM under 50 MB: not measured. The ad lists (6 lists, Trie of hashed arrays) are the main heap cost. Measure with `adb shell dumpsys meminfo com.fitzy.apexcleaner` with the shield on and off.

**Safety (PathGuard)**
- [ESTABLISHED] All delete paths go through `PathGuard`; `PathGuardTest` covers it, and the helper checks again. No code path found that deletes `shared_prefs`, `databases` or login data.

**Better APIs worth a vote (not built)**
- `NetworkStatsManager` / `UsageStatsManager` for on-screen detection instead of a 1 s poll in the limiter: use `UsageEvents` listener only on screen-state change.
- `ConnectivityManager.registerDefaultNetworkCallback` instead of timers for network-change work.
- Android 15 `ApplicationExitInfo` and `StorageStatsManager` for read-only diagnostics without helper calls.
- `DnsUpstream` over `Cronet` or HTTP/3 DoH: unmeasured gain; keep current engine (owner voted 2026-11-22).

---
# Feature decisions (history)


## Existing (see FEATURE_PROGRESS.md)
Safe storage cleaner, quiet background tuner, no-kill battery saver, 1-tap notification actions, phone + TV dashboards, optional Shizuku helper.

## Safe Fast-Charge Accelerator & Live Wattage Monitor (phone only)
Owner votes: 1A, 2A, 3A, 4A, 5A+B, 6A, 7B, plus a default charge limit.

| Topic | Decision |
|---|---|
| Start | Automatically every time power is plugged in (`ACTION_POWER_CONNECTED`) |
| Heat | Too warm at 42 C or when Android reports a thermal warning; UI warns and suggests removing the case |
| Pauses | Apex's own syncs, checks and cleaning only. Alarms, widgets, media, launchers, whitelist untouched. Other apps never stopped |
| Restore | Unplug (`ACTION_POWER_DISCONNECTED`) or 100% restores normal behaviour |
| Wattage | Battery volts x amps, smoothed, shown as an estimate. Profile: 5W USB / 10W / 15W Fast / 30W Fast / 45W+ Super Fast |
| Lock screen | Live notification: watts, time to full, temperature, "Fast-Charge Active" badge |
| In app | Charging card: wattage dial, speed curve for the session, battery health panel (temp, voltage, current, power, charger type) |
| Time to 100% | Smoothed; "Estimating..." for the first minute; range; slower above 80% |
| TV | Not included |
| Charge limit | Default 80% (adjustable 50 to 100). Alert at the limit and again at 100%, once each per charge |
| 100% | Fast-charge care ends and a "Fully charged: unplug now" alert fires |

### Honest limits
- An app cannot raise charger wattage. It can only reduce heat and competing drain.
- Normal apps cannot switch charging off. The limit and 100% rule alert the owner to unplug. A true automatic cut-off would need phone-maker charge-protection support (not built; possible future option via the Shizuku helper).
- Current/voltage readings vary by phone; unreadable values show "Not available on this phone".
- The service only runs while the app's light service is running (no boot auto-start yet).

### Where it lives
`power/` package: ChargeMath (rules, tested), ChargeReader, ChargeSettings, ChargeEngine (+ PowerEventReceiver), ChargeNotifier, ChargeUi. Card: `ui/mobile/ChargingCard.kt`. Hooks into `PowerPolicy.chargeHold`, `TunerService`, `Workers`.

## Apex Shield & Cleaner upgrade (2026-11-21): vote: Option A chosen
- [x] Option A: Complete Suite (recommended): traffic pacing, ad/tracker DNS firewall, per-app cache breakdown, 3 AM idle maintenance, banking & clock protection list, heat/unplug alarms, TV remote ergonomics
- [ ] Option B: Storage & Battery only (no VPN)
- [ ] Option C: Network VPN engine only
Owner voted Option A. Phase 2 (build) started.

## TV build vote (2026-11-21)
- [x] 1. Finish the TV suite (recommended): instant TV tabs, real speed limiter (wait, never drop), banking list toward 284, home-row tile + remote-key shortcut, dark look check
- [ ] 2. TV polish only (no speed limiter)
- [ ] 3. Speed limiter only
Owner voted 1.

## TV finish build (2026-11-21): owner voted 1 (carry on, decide small things alone, ask only on critical changes)
- [x] Banking list 284+ names; TV Logs tab. Open: per-app banking screen, real-device tests.

## Phase 1 re-vote (2026-11-22): VOTED 1 and 1 (Option A + keep engine)
Brief repeated the Apex Shield & Cleaner upgrade. Most is built; card covers the gaps. See VOTING_CARD.html and .claude/VOTING_CARD.md.
Q1 update:
- [x] 1. Option A: complete update (gaps: Samsung time server + video-licence names on the skip list; real-device checks)
- [ ] 2. Option B: storage and tuner only (removes network shield)
Q2 engine under the shield (major architecture swap, needs a vote):
- [x] 1. Keep current engine, measure first
- [ ] 2. Switch to compiled Rust engine
Kept as is: existing Stop hook (the shorter one in the brief would hide failed builds).

## Instant Mode upgrade (2026-11-26): VOTED A, 1, 1 (2026-11-26)
Audit: nearly the whole brief already exists. Not rebuilt: DNS shield, speed pacing, banking/clock/DRM skip, cache breakdown, 3 AM clean, 42 C heat alert, 80% limit alert, instant tabs, TV violet focus. Rust/Go engine stays "keep current" (voted 2026-11-22).
Genuinely new: (1) Instant Mode = Shizuku sets window/transition/animator scale to 0, saves and restores old values; (2) optional chime at the charge limit; (3) housekeeping: `.claude/rules/tv-ui.md`, `outputStyle: concise`, extra deny rules.
Kept as is: existing Stop hook (brief's `| head -50 || exit 2` would hide failed builds).
Q1 update:
- [x] A: add the three missing pieces (recommended)
- [ ] B: storage and tuner only (removes network shield)
Q2 Instant Mode reach:
- [x] 1: whole phone, off by default (recommended)
- [ ] 2: Apex screens only
Q3 charge chime:
- [x] 1: off until switched on (recommended)
- [ ] 2: on by default

## 12-pillar brief (2026-11-26): WAITING FOR VOTE
Audit: pillars 1 (DNS firewall, trie), 4 (pacing), 5 (cache breakdown, no-kill), 6 (animations, 42 C, chime), 10 (night clean), 11 (284+ banking, clock/DRM, alarms/push), 12 (TV focus) already exist; not rebuilt. Rust/Go core stays "keep current" (voted 22 Nov); existing Stop hook kept.
New: 7 Live Traffic + .pcapng/.har export, 8 PIN-gated Quiet hours, 9 router script generator. Big decisions: 2 HTTPS cosmetic engine (contradicts vpn-engine.md "no SSL interception"), 3 root iptables mode.
Limits: Live Traffic sees only tunnel traffic; .har has names and sizes only unless Q2=2. Apps ignore user CAs by default since Android 7 (Q2 reaches browsers only).
Q1 new pieces:
- [x] A: Live Traffic + Quiet hours + Router script (recommended)
- [ ] B: nothing new
Q2 HTTPS page cleaning:
- [ ] 1: skip, keep safety rule (recommended)
- [x] 2: browsers only, wizard, off by default
Q3 root mode:
- [x] 1: skip for now (recommended)
- [ ] 2: optional root switch

## 12-pillar build (2026-11-26): VOTED Q1 A, Q2 2, Q3 1
Built: Live Traffic (record switch, list, .har/.pcapng export), Quiet hours (PIN, wrap-past-midnight windows, social list + custom names), router script maker (OpenWrt, AsusWRT-Merlin, pfSense steps), browser web page cleaner (local CA in KeyStore, per-site certs, HTTP/1.1 rewriting, CSS/script injection with CSP nonce, QUIC refused for those browsers). Root mode not built (Q3 = 1).
Limits: cleaner needs Android 10+, shield + Streaming priority on (full tunnel), Chrome-family and Samsung Internet only; Live Traffic connection sizes only for apps in the tunnel; `.har` has names and sizes only; router scripts untested on real routers; nothing device-tested yet.

## Apex Shield V4 brief (2026-11-27): VOTED Q1 1, Q2 1 (2026-11-27)
Audit: pillars 1 (DNS + trie), 3 (page cleaner + CA wizard), 5 (pacing), 6 (no-kill, cache), 7 (Instant Mode, 42 C, chimes), 8 (Live Traffic), 9 (PIN Quiet hours), 10 (router scripts), 11 (night clean), 12 (banking/clock/DRM/alarms), 13 (TV focus 1.05x, 3dp violet) already built. Root iptables (voted skip 26 Nov) and Rust/Go core (kept 22 Nov) not re-asked.
New: pillar 2 paywall reader (crawler User-Agent + Google Referer rewrite, Piano/Tinypass sinkhole, pop-up hiding, archive fallback). Rewrites ride on the existing `net/mitm/` browser-only cleaner; no `paywall-engine.md` until voted.
Q1 overall:
- [x] 1: Option A, add the missing piece (recommended)
- [ ] 2: Option B, storage + basic DNS only
Q2 paywall reader:
- [x] 1: full (recommended)
- [ ] 2: pop-ups only
- [ ] 3: skip

## Ad elimination suite brief (2026-11-30): VOTED 1, 1, 1, 1 (all recommended)
Audit: DNS sinkhole + trie (6 lists), pacing, banking 288, clock/DRM/alarm skip, Shizuku cache breakdown, 3 AM clean, TV focus, browser page cleaner all built. Code names are `ApexVpnService` / `com.fitzy.apexcleaner` (brief says AdwardenVpnService / apexshield).
Gaps: port 853 (DoT) and HaGeZi doh-vpn-proxy-bypass not used (only a short DoH name list + 8 resolver IPs); no EasyList cosmetic rules; scriptlets limited to two stubs.
Blocked by Android: HTTPS reading inside apps (user CAs ignored since Android 7, pinning, native banners). Conflicts with 26 Nov Q2 (browsers only).
Kept: existing Stop hook (brief's `| head -50 || exit 2` hides failed builds); deny rules already cover build output.
Q1: [x] 1 Option A: 853 + HaGeZi bypass + EasyList + scriptlet helper (recommended) / [ ] 2 Option B: nothing new
Q2: [x] 1 skip app HTTPS (recommended) / [ ] 2 rooted-only experimental switch
Q3: [x] 1 keep current engine (recommended) / [ ] 2 Rust engine
Q4: [x] 1 keep app id (recommended) / [ ] 2 rename (uninstall, lose settings)

## Location spoof brief (2026-12-21): VOTED 1, 1, 1 (all recommended)
Plan: a 1-tap "Location Spoof" card on the Shield tab. Live country list from VPN Gate, one relay per country, one tap to connect. Ad/tracker DNS sinkhole stays first; banking, push, clock, launcher, alarm, whitelist and protected apps stay outside. IPv6 blocked while on. Off by default. Full map: `ARCHITECTURE.md`. Rules: `.claude/rules/vpn-softether.md`, `.claude/rules/ui-shield.md`. Vote page: `docs/apex-softether-spoof-vote.html`.
Q1 engine: [x] 1 own Kotlin OpenVPN client (recommended) / [ ] 2 bundled library / [ ] 3 hand over to another VPN profile
Q2 relay: [x] 1 automatic best per country (recommended) / [ ] 2 pick from list
Q3 look: [x] 1 obsidian on spoof card + picker only (recommended) / [ ] 2 whole app
Owner later (2026-12-21) sent two inspiration mocks (country sheet with flag, ping and load bar; green toggles) and asked for coloured toggles: toggles are now green/grey app-wide (`ApexSwitch`); obsidian look stays on the spoof card and sheet.
Step 2 (2026-12-21, Luke said Yes to tunnel + wider restyle): own OpenVPN client in `net/spoof/` (UDP/TCP, AES-CBC + HMAC, key method 2, no tls-auth), wired into `ApexVpnService` (all non-bypassed apps enter the tunnel, packets address-swapped to the relay address; banking-name addresses, bypass apps and relay-down traffic go straight out; IPv6 dropped). Spoof is on only for the current session (never saved, off after restart). Limits: DNS lookups still use the normal connection; relay sessions longer than about an hour are not renewed (shows 'Relay went silent'); LZO-compressed packets are dropped; not proven against a live relay. Dark theme now uses the obsidian panels on every phone screen.

## Look and UX overhaul (2026-12-24): CHOSEN, Obsidian Crest
Mock screens: `VOTING_CARD.html`. Rules: `.claude/rules/ui-hud.md`. Owner picked 1 on 2026-12-24; phase 2 builds it on every phone and TV screen.

Audit (read from code; the app was not run):
- `MobileDashboard.kt` Home: Safe Clean comes after the whole charging card.
- `ui/mobile` has 34 `Card(` calls in one style, so tools, settings and results look the same.
- Settings rows carry long paragraphs inline.
- `SpoofCard.kt` uses fixed dark colours, so it stays dark in light mode.
- "Update ad lists" is on both Shield and Settings.
- `ui/tv` never uses the bundled fonts, and marks the open tab with a typed dot.
- `tv-ui.md` asks for a violet focus border; the code uses teal (vote 2026-12-07). Settled: 3dp cyan `#00F2FE`.
- Spacing is mostly on the 8dp grid, with some 6, 10, 12, 14 and 20dp values. Tab switches are already instant.

Look:
- [ ] 0. Current look
- [x] 1. Obsidian Crest (recommended): the owner's icon becomes the main gauge
- [ ] 2. Summit Survey: contour map and peaks
- [ ] 3. Breaker Board: labelled breakers and block meters
- [ ] 4. Clear Ledger: bright, one huge figure, ruled lines

In every look: Safe Clean moves directly under the readings, Settings explanations shorten to one line with the full text on tap, 44dp targets, 8dp grid, 0 ms switches. All features stay. The app is always dark; there is no light version. Settings: "Shield tools" now sits below the network switches.
Draft PR 40 (earlier obsidian restyle, unmerged) touches the same screens; the chosen look replaces it.
Kept as is: the existing Stop hook. The brief's version pipes builds through `head`, which would hide failures.

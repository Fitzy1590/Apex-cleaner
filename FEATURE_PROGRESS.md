# FEATURE_PROGRESS.md

## Audit (2026-11-15)
Repo held only a README: no existing app. Owner chose "build fresh here".

## Status: BUILD PASSING
`./gradlew check` (compile, lint, unit tests) passes. Android SDK installed on the cloud machine with owner approval.

## Done (written)
- [x] Gradle/Compose/TV project setup, manifest (phone + TV launcher)
- [x] 1. Safe storage cleaner: PathGuard + SafeCleaner + unit tests
- [x] 2. Background tuner: WorkManager light check, deep clean (charging+idle), light foreground service
- [x] 3. Battery saver: screen-off slowdown, pause/cool-down, protected-apps whitelist, no app killing
- [x] 4. Notification cards: 1-Tap Boost, Clear Hidden Cache, Cool Down Device, Whitelist App
- [x] 5. Phone Material 3 dashboard + TV dashboard (focus scale 1.05x + 3dp border, focusRestorer)
- [x] Guardrails: CLAUDE.md, .claude/settings.json hook, path rules

- [x] Deep clean of OTHER apps' caches via Android's official space-request (OtherAppCaches) + hidden cache folders on shared storage
- [x] Permission check on launch
- [x] Automatic GitHub test-app builder
- [x] Shizuku helper support (optional): clears other apps' cache folders on Android 13+, skips protected apps, guarded by PathGuard plus a second check inside the helper; setup card on phone and TV

## Fast-Charge Accelerator & Wattage Monitor (BUILD PASSING)
`./gradlew check` (compile, lint, unit tests incl. 14 charging checks) passes with Android SDK 35 installed on the cloud machine.
- [x] Charging rules + tests (wattage, charger type, heat, time to full, limit alerts)
- [x] Auto start on plug-in / auto restore on unplug; pauses only Apex's own background work
- [x] Live lock-screen notification with Fast-Charge Active badge
- [x] Charging card in the phone app (dial, speed curve, health panel, limit, on/off switch)
- [x] Default 80% limit alert + "unplug now" alert at 100% (cannot cut power itself)
- [x] Run full build/lint, fix anything it finds
- [ ] Real-device check of wattage readings and the lock-screen card
- [ ] Optional later: start the light service after phone restart

## Pending
- [ ] Real-device test (cleaning, notifications, TV focus, Shizuku with the helper app running)
- [ ] Known limits: cannot clear OTHER apps' private caches without system permission; deep clean needs "All files access"

## Audit (2026-11-21): Apex Shield & Cleaner upgrade, Phase 1
Already built: safe cleaner + PathGuard, WorkManager (charging + idle), no-kill battery saver, protected apps, Shizuku helper (clears other apps' caches), charging engine (heat warning at 38 C, limit alerts), phone + TV dashboards.
Partly there: nightly clean exists but has no 3 AM time, no battery > 80%, no 30-minute idle check. Per-app cache breakdown (media / thumbnails / logs) not shown yet. Clock/alarm apps are protected but not listed by name. TV focus is 1.05x + 3dp border but no #7C3AED violet, no sound/haptic, no Quick Settings tile.
Not built at all: local VPN, speed pacing (NetValve), ad/tracker DNS firewall, DoH, banking passthrough list, per-app network bypass, tab switching with no animation.
Notes for the owner to confirm in Phase 2: heat alert is 38 C today; the brief asks for 42 C. Phase 2 must also reconcile the "no force-kill" rule (kept) and rule 4 "heavy work only when charging + idle" with the new 3 AM job (it fits).

## Phase 1 vote: OPTION A chosen (2026-11-21)
- [x] Option A: Complete Suite (NetValve + BlockAds DNS firewall + Shizuku cache breakdown + 3 AM idle maintenance + 284-domain banking & clock whitelist + thermal/unplug alarms + TV D-pad engine)
- [ ] Option B: Storage & Battery only (no VPN)
- [ ] Option C: Network VPN engine only (traffic shaper + DNS firewall)

## Phase 2 build (Option A), started 2026-11-21
Build check PASSED (compile, lint, unit tests) after installing Android SDK 35 on the cloud machine.
- [x] Slice 1 (build passing): heat alert 42 C, 3 AM nightly clean with 3 conditions (plugged, battery > 80%, screen off 30+ min) + tests, clock/system/Google push apps protected by name
- [x] Slice 2 (build passing): per-app cache breakdown (media / thumbnails / temp logs / other), read-only, needs the Shizuku helper; shown on phone and TV
- [x] Slice 3 (build passing): TV violet #7C3AED 3dp focus border, 1.05x grow, click sound + buzz on focus, Quick Settings tile "Apex Clean"
- [x] Slice 4 part 1 (build passing): speed-pacing maths (token bucket that waits instead of dropping, policy for Wi-Fi/mobile, charging, foreground/background, DNS and protected apps never paced) + tests
- [x] Slice 5 (build passing): Ad & tracker shield = local DNS firewall (trie matching, encrypted DNS over HTTPS with plain fallback, built-in starter blocklist, hosts-list parser), banking/push/government passthrough list, banking apps skip the tunnel; switch on phone and TV
- [x] Guardrails: settings.json (deny rules, tool search, Haiku subagents, offline-first check hook), vpn-engine.md rule
- [ ] Still to do: real speed-pacing relay (needs a full tunnel that forwards TCP/UDP; not built, riskiest piece)
- [x] StevenBlack + AdGuard lists download inside the app (weekly on Wi-Fi while charging and idle, or tap "Update ad lists"), plus a recent-blocked network log on the phone card (build passing)
- [ ] Still to do: banking list is about 179 domains, not 284 (I only listed ones I am sure of); per-app banking toggle screen; TV network log
- [x] Phone app now has 4 tabs (Home, Shield, Storage, Apps) that switch instantly with no animation; shield card shows how many banking apps skip the shield; TV shows latest blocked names (build passing)
- [ ] Still to do: tabbed layout on TV
- [ ] Real-device test of the shield (DNS on many phones/TVs), Quick Settings tile, TV sound/buzz

## Auto update (2026-11-21)
- [x] Every change merged to main now builds a numbered release (v1.0.N) on GitHub with the app file attached (build passing)
- [x] The app checks for a newer release when it opens and shows an "Update" card on phone and TV; tapping downloads the new file to install over the old one
- [x] Fixed test-signing key in the project so updates install over each other. First install after this must remove the older test build once.
- [ ] Not silent: Android always asks you to confirm each install

## Ad blocking log rebuilt (2026-11-21)
- [x] Every lookup is remembered on the device (how often, blocked or allowed), busiest first, with a Clear button (build passing)
- [x] Allow / Block buttons on each name (phone) or press-to-cycle cards (TV); choices apply instantly while the shield runs and are kept
- [x] Your Allow beats every ad list; your Block works on anything except banking and push-alert names, which stay protected
- [ ] Waiting on owner test results from the first real-device test
- [x] Real-device test 1 (owner): shield blocks ads (13 seen), ad lists downloaded (262,716 names), cache breakdown and tabs work, 2 banking apps found
- [x] Network Logs full screen: search, "Show blocked only" switch, time + reason (Ads / Analytics / Tracker / TV tracking), Allow / Block / Undo, Clear, Close (build passing)
- [x] New ad lists now apply straight away, no need to switch the shield off and on
- [x] Settings page (phone tab + TV row, build passing): night clean on/off, encrypted DNS on/off, heat warning level 38-46 C, version + check for updates, update ad lists, clear network log
- [x] High-priority "Phone is getting hot" alert while charging, once per hot spell (uses the heat level from Settings)

## TV build vote (2026-11-21): OPTION 1 chosen
- [x] 1. Finish the TV suite
- [ ] 2. TV polish only
- [ ] 3. Speed limiter only
- [x] TV tabs: Home, Shield, Storage, Settings, instant switch (written, NOT yet build-checked: no Android tools on this cloud machine today)
- [x] Streaming Priority limiter (owner chose: build, ON by default). Build passing incl. a test of the relay against a real local server. Not yet tested on a real TV.
- [x] Banking list grown from about 179 to about 243 names (only ones I am sure of)
- [x] TV home-row tile already exists (launcher banner); remote red button = Safe Clean, yellow = 1-Tap Boost while app is open (a key that works anywhere needs an accessibility service, not built)
- [x] TV background now #0B0E14 (glass-border cards still to polish)

## Streaming Priority limiter (2026-11-21, build passing)
- [x] While a video, music or game app is on screen, other apps share about 1.5 Mbps down / 0.4 Mbps up; they wait, never drop
- [x] Never limited: streaming apps by name (YouTube, Stremio, Nuvio, Kayo, Nexus, Netflix and more), Android video/music/game apps, banking, push, clock, system, launchers, anything on your Protected apps list
- [x] Switch in Settings (phone + TV), on by default; "Protected apps" list is also the limiter whitelist
- [x] Rules updated (CLAUDE.md rule 7, vpn-engine.md)
- [ ] Needs Usage Access (to know which app is on screen); without it nothing is slowed
- [ ] Known limits: ad shield skips apps outside the limiter; IPv6 not paced; newly installed apps join after the shield restarts; cannot give other apps' CPU away without killing them (forbidden), so this is network priority only
- [ ] Real-device test on TV

## Ads showing in Chrome (2026-11-21)
- [x] Cause: Chrome and Samsung Internet are built-in apps, so the shield skipped them (log showed no Chrome lookups). Browsers now join the shield like ordinary apps (tests written, not yet build-checked: no Android tools on this cloud machine)
- [ ] Owner to confirm: rule 7 now counts browsers as ordinary apps (they are slowed only while a streaming app is on screen)
- [ ] Known limit: ads served from the same name as the page itself (e.g. Facebook feed ads) cannot be blocked by name

## Never slow the app on screen (2026-11-21, build passing)
- [x] Any app you are looking at, including both apps in split-screen, is never slowed, even if a video app is also on screen
- [ ] Android 9 phones (below Android 10) cannot tell which app owns a connection, so the old behaviour applies there

## Check for updates fixed (2026-11-21)
- [x] Button now shows "Checking…", works even while other jobs run, names the version found, and says so when the update server cannot be reached (it used to say "latest version" on a failed check)
- [x] Buttons can no longer get stuck greyed out after a job (build check below)

## Update inside the app (2026-11-21)
- [x] Update card downloads the new version inside the app (shows percent), then opens Android's install screen; no website. Phone and TV (build check below)
- [ ] First time only: Android asks you to allow Apex Cleaner to install updates (one switch), then tap Update again
- [ ] Android always asks you to tap Install; it cannot be silent

## Ads still showing in Chrome, second fix (2026-11-21)
- [x] Cause: Chrome has home-screen widgets, so the "protected apps" check kept it out of the shield even after the first fix. Browsers are now never auto-protected (only if you whitelist one yourself).
- [x] The big ad lists now download by themselves the first time the shield starts, instead of waiting for charging + idle + Wi-Fi (before, only a tiny starter list was active). Not build-checked: no Android tools on this cloud machine.

## More aggressive ad lists (2026-11-21)
- [x] Added Hagezi Pro++ and Peter Lowe lists beside StevenBlack and AdGuard. Lists download on first start (and again if a list is missing). Owner can Allow any wrongly blocked site from Network Logs. Not build-checked.

## Update stuck on "Opening the installer…" (2026-11-21)
- [x] The installer reply is now addressed straight to the app (newer Android refuses vague replies), and the button frees itself after 20 seconds with a clear message instead of staying stuck. Not build-checked.

## Ads in streaming, sport and game apps (2026-11-21, owner chose A)
- [x] Those apps now join the ad shield but are never slowed. Banking, push, clock, launchers, notification/alarm apps and your whitelist stay outside. Not build-checked.
- [ ] Owner to check: streams still start fast and the cricket banner is gone.

## Full build check (2026-11-21, build passing)
- [x] Compile, lint, unit tests and the app file all pass with Android tools present. This covers everything marked "not build-checked" above (TV tabs, browser shield fixes, streaming/game ad filtering, installer fix).
- [ ] Real-device test on a TV

## TV finish (2026-11-21, build passing)
- [x] Banking passthrough list now 288 names (target 284 reached); a test keeps it at 284 or more
- [x] TV "Logs" tab: full list of looked-up names, blocked-only switch, press a name to cycle normal / always allow / always block, Clear button
- [x] Notes corrected: the speed-pacing relay (waits, never drops), the TV tabs and the remote-key shortcuts (red = clean, yellow = boost) are already in the code
- [x] Apps list (phone and TV) now marks known banking apps "Banking app: skips the shield" (locked on); any other bank app can be added with the existing protect switch (build passing)
- [ ] Still open: real-device tests (speed pacing on a phone and TV, shield on TVs, quick-settings tile, TV sound and buzz), dark look check on a real TV

## Always-on card shows ads blocked today (2026-11-21)
- [x] The permanent notification now reads "N ads blocked today" (restarts from zero each day) and says whether ad blocking is on, paused or off
- [x] Buttons on it: Pause 15 min (comes back on by itself) / Resume, and Turn off / Turn on. Paused = ads load normally; banking and other protections are unchanged
- [x] Build passing (compile, lint, tests)
- [ ] Real-device check of the buttons (Turn on needs the one-time VPN permission already given in the app)

## TV closing and freezing with the shield on (2026-11-22)
- [x] Cause 1: the shield start-up (reading every ad list into memory) ran on the screen thread and used far too much memory for a TV, so the app froze and then closed. Ad lists now take about a fiftieth of the memory, are read line by line, and load in the background; ad blocking works instantly from the small built-in list and the big lists join a moment later.
- [x] Cause 2: turning the shield off or restarting it while lookups were in flight could crash the whole app. Those background jobs are now fenced so they can never take the app down.
- [x] Cause 3: unlimited open connections piled up threads on a TV. The shield now caps open connections and closes the quietest first (nothing is dropped from a connection that is in use).
- [ ] Not build-checked: no Android tools on this cloud machine. Real-device test on the TV needed.

## Empty ad boxes still showing (2026-11-22)
- [x] Added the ad-request names used by Yahoo's own ad system (Fantasy/Sports apps) and about 40 more big ad networks to the built-in list, so the app is told 'no ad' up front and can collapse the empty box. Not build-checked.
- [ ] Owner: if a box remains, open Logs right after seeing it and tell me which names are shown as allowed.

## Ads-blocked count dropped (2026-11-22)
- [x] Logs screen now shows how many names the ad lists hold and how many lookups were seen, so a low count can be traced to 'lists not loaded' versus 'apps not asking'. Not build-checked.
- [ ] Owner chose both ad-box options: tighten blocking (+ test reply style) and a 'Hide leftover boxes' switch (Accessibility). Not built yet.

## Ad boxes: collapse and hide (2026-11-22, owner chose both)
- [x] "Collapse blocked ads" (Settings, on by default): blocked ad names are answered "this site does not exist" so most apps drop the slot instead of leaving an empty frame. Can be switched off if an app misbehaves.
- [x] "Hide leftover ad boxes" (Settings, off by default, phone only): optional Accessibility helper that covers empty boxes labelled as ads with a plain dark/white panel. Reads only item labels and sizes, never text; skips banking, protected, whitelisted, launcher, keyboard and this app. Space stays, box is hidden.
- [x] Unit tests added for the label matcher, size guard and the new reply. Not build-checked (no Android tools here).
- [ ] Real-device check: turn on both switches, enable "Apex Ad Box Hider" in Android Accessibility, open Yahoo Fantasy.

## Black bars from Hide leftover ad boxes (2026-11-22)
- [x] Cause: the cover stayed fixed while the page scrolled, so it slid over real content (seen on Amazon). Covers now come down the moment you scroll and return only after scrolling stops, only cover boxes fully on screen, and take the app's own background colour instead of fixed black/white. Switching the option off in Settings removes them at once.
- [ ] Real-device check on Amazon and Yahoo Fantasy. If covers still hit real content in some app, that app gets excluded.

## Black and white bars still on Amazon (2026-11-22)
- [x] Cause: Amazon marks real product tiles "Sponsored", and the box hider covered them with a flat panel. "Sponsored" no longer counts as an ad label, shopping apps (Amazon, eBay, Walmart, Temu etc.) are skipped, and a box is covered only if all four corners are one flat colour (photos and product tiles are left alone). If the app's colour can't be read, nothing is covered instead of using plain black or white. Build passing.
- [ ] Real-device check on Amazon. If bars remain, the next step is removing the box hider altogether.

## Empty banner left at the bottom of Sofascore (2026-11-22)
- [x] The hider now also recognises a thin, wide web view docked at the very bottom of the screen (banner ad frame) and covers it with the app's own flat background colour. Tall web pages are never touched; it still skips banking, shopping, protected and whitelisted apps. Test added. Build passing.
- [ ] Real-device check on Sofascore. If it covers real content anywhere, that app gets excluded.

## Shield switch sometimes not turning on (2026-11-22)
- [x] Cause: when Android refused to open the tunnel (VPN permission moved to another VPN app) or a quick off/on crossed, the shield failed silently and the switch just stayed off. Now it says why on screen ("could not start... accept the permission") and retries once by itself after 2.5 seconds. Build passing.
- [x] Explained: Android only shows the VPN permission box when this app does not currently hold the VPN permission (first time, or another VPN/app took it). Otherwise it starts silently. That is Android's rule, not something the app can force.
- [ ] Real-device check: switch on/off quickly several times; turn on another VPN then back.

## Hide "ads aren't being displayed" notices (2026-11-22)
- [x] New Settings switch "Hide 'ads aren't displayed' notices" (off by default, phone only, web browsers only). Uses the same Accessibility helper as the leftover-box hider. When a pop-up like XDA's appears it taps the pop-up's close button; if it has none, or tapping fails, the pop-up is covered with a plain black panel. Only checks for a few warning phrases and keeps nothing; skips banking, shopping, protected and whitelisted apps. Tests added.
- [ ] Real-device check on xda-developers.com in Chrome. Note: the page underneath may stay dimmed or locked if the site uses a lock-scroll trick; tell me and I will look at the next step.

## Phase 1 re-vote (2026-11-22): VOTED 1 and 1
- [x] Audit done: most of the brief is already built (see Phase 2 build above). Missing: Samsung time server + video-licence names on the skip list; compiled engine; real-device tests.
- [x] Voting card written: VOTING_CARD.html (root) and .claude/VOTING_CARD.md
- [x] Q1: Option A (complete update) / Option B (storage only)
- [x] Q2: keep current engine / switch to compiled Rust engine

## Clock and video-licence names skip the shield (2026-11-22)
- [x] Samsung time server, other phone clock servers (Windows, Apple, Cloudflare) and video-licence servers (Widevine, PlayReady) now always skip the shield, so video playback and the phone clock are never disturbed. Test added. Not build-checked: no Android tools on this cloud machine.
- [x] Engine decision: keeping the current engine. Next: measure battery and memory on a real device before tuning anything.
- [ ] Real-device tests on phone and TV (shield, speed pacing, TV focus, Samsung clock, streaming playback)

## Ads served by Meta (2026-11-22)
- [x] Added Meta's Audience Network ad names (an.facebook.com, audiencenetwork.com, pixel.facebook.com) to the built-in block list, so banners marked "Ads served by Meta" (seen in a sports box-score screen) are blocked. Facebook login and messaging names are left alone.
- [ ] Not build-checked yet. Real-device check: open the same box-score screen. The banner should be gone or collapsed.

## Torneo banner at the bottom of the box-score screen (2026-11-22)
- [x] The Meta banner is gone; a different ad ("Discover Torneo", marked Ad) took its place. Added more Google ad-network and ad-quality names (adtrafficquality.google, admob.com, ads.google.com, googleads.com, app-measurement.com) to the built-in list. Not build-checked (no Android tools here).
- [ ] If it still shows: open Logs right after seeing it and tell me which names show as allowed; the ad may come from a name shared with the app itself.

## Sofascore in-feed Torneo banner (2026-11-22, owner said yes)
- [x] The optional "Hide leftover ad boxes" helper now also covers Sofascore's own wide, short promo banner anywhere in the feed, using the page colour from both sides. Only Sofascore; only when both side colours match; comes down while scrolling like the others. Test added. Not build-checked (no Android tools here).
- [ ] Real-device check: switch on "Hide leftover ad boxes" and Accessibility helper, open Sofascore. If the banner is not a web view, it will not be found and I will need the Logs/layout detail.

## Meta banners inside other apps (2026-11-23)
- [x] The "Ads served by Meta" banner in Sofascore came back because it loads through names Facebook itself uses (graph.facebook.com and the "xx" picture servers), which were allowed. Now those names are blocked only when an ordinary app (not Facebook, Instagram, Messenger, WhatsApp or a web browser) asks for them. Your Allow tap in Logs still wins. Test added. Not build-checked (no Android tools here).
- [ ] Real-device check: open the same box-score screen. Side effect to watch: "Log in with Facebook" inside other apps may stop working; tap Allow on graph.facebook.com in Logs if so.

- Shield screen now shows "Paused until <time>" when the 15-minute pause is started from the notification (was still showing On). Not build-checked: no Android SDK in this cloud session.

## Shield accuracy upgrade (2026-11-24, owner said build all)
- [x] Disguised trackers: the shield now also checks the alias names a lookup comes back through, so a harmless-looking name that is secretly a listed tracker is blocked. Your Allow choice and banking/push/clock names still win.
- [x] No sneaking around: apps' private encrypted-lookup services are turned away (Firefox is told to stay on the phone's lookup), and hard-wired public lookup servers (8.8.8.8, 1.1.1.1, 9.9.9.9, OpenDNS) are caught. New switch "Stop apps sneaking around the shield" (on by default, applies next time the shield starts).
- [x] Two more community lists (OISD small, 1Hosts Lite) and automatic weekly refresh by the shield itself, only on an unmetered connection. One failing list no longer causes a re-download at every start.
- [x] Tests added (aliases, damaged answers, wildcard list lines, private-lookup names, quick refusal packets). Not build-checked: no Android SDK in this cloud session.
- [ ] Not built, on purpose: reading inside web pages (needs a security certificate and breaks the "no inspection" safety rule), and blocking by server address (would hit shared servers). Sofascore's own promo banner is still only handled by the optional "Hide leftover ad boxes" helper.
- [ ] Real-device check: Sofascore box score and a few browsers; "Log in with Facebook" and apps using their own DNS settings.

## Sofascore Torneo banner, picture version (2026-11-24)
- [x] The Torneo promo is Sofascore's own banner (not an ad network), so only the optional "Hide leftover ad boxes" helper can cover it. It now also covers it when it is a plain picture docked at the very bottom (narrower than the screen, so never the navigation bar), not only a web view. Test added.
- [ ] Real-device check: Hide leftover ad boxes + Accessibility helper both on, open the box score. If still visible, the banner may be hidden from the accessibility tree; tell me.

## Sofascore Torneo banner, "Ad" tag version (2026-11-24)
- [x] Owner confirmed new version + helper on, banner still shown. The helper now also finds the banner by its small "Ad" tag near the bottom (Sofascore only) and covers the strip around it, matching the page colour. Test added.
- [ ] Real-device check. If it still shows, Sofascore hides the banner completely from Android; only a position-based cover or the paid ad-free option is left.

## Ad-blocker check scripts let through (2026-11-24)
- [x] New switch "Let ad-blocker checks through" (on by default): the small scripts sites use to detect ad blockers (html-load.com and similar) load, so sites show the article instead of "please allow ads on this site". Real ad servers stay blocked; your own Block choice wins. Test added.
- [ ] Real-device check on ladbible.com. If the wall stays, open Logs and tell me which names show as blocked right after.

## Instant Mode brief, Phase 1 (2026-11-26): WAITING FOR VOTE
- [x] Audit done: most of the brief already built. New: Instant Mode (system animations off via Shizuku), optional charge chime, housekeeping.
- [x] Voting card written: VOTING_CARD.html, .claude/VOTING_CARD.md, SPEC.md
- [x] Voted A, 1, 1: Q1 A, Q2 whole phone (off by default), Q3 chime off by default
- [x] Instant Mode switch (Settings, phone): helper sets the 3 animation speeds to 0, remembers old values, restores on switch-off; off by default; only those 3 settings can be changed. Tests added. Not build-checked: no Android tools in this cloud session.
- [x] Charge chime switch (Settings, phone): sound at the charge limit; off by default.
- [x] Clock and alarm apps: already never filtered, slowed or killed; new test locks the clock apps into the protected list. Instant Mode touches only animation speeds.

- [x] Privacy Mode (Settings, phone): one tap blocks camera + microphone through Android's privacy switch via the helper (Android 12+); off by default; restores only what it blocked; a refused step is undone and says nothing changed. Tests added. Not build-checked, not device-tested: the helper command is unconfirmed on a real phone.

## Build check (2026-11-26, build passing)
- [x] Compile, lint and all unit tests pass, including Instant Mode, Charge chime and Privacy Mode (Android tools installed on the cloud machine; no code changes needed).
- [ ] Real-device tests: Instant Mode, Privacy Mode (helper command unconfirmed), charge chime.

## 12-pillar brief, Phase 1 (2026-11-26): WAITING FOR VOTE
- [x] Audit done: pillars 1, 4, 5, 6, 10, 11, 12 already built (skipped to avoid duplicates). Rust/Go core and shorter hook not re-asked.
- [x] Voting card written: VOTING_CARD.html, .claude/VOTING_CARD.md, SPEC.md
- [x] Q1: A (Live Traffic + Quiet hours + Router script) / B (nothing new)
- [x] Q2: 2 (browsers only) chosen; 1 (skip) not chosen
- [x] Q3: 1 (skip root mode) chosen; 2 (optional root switch)
- [ ] `.claude/rules/mitm-cosmetic.md` written only if Q2 = 2

## 12-pillar build (2026-11-26, build passing)
- [x] Router script maker (Settings, phone): OpenWrt, AsusWRT-Merlin scripts, pfSense steps; address checked; copy button. Tests added.
- [x] Quiet hours (Settings, phone): time-window rules (social media + your own names), 4-digit PIN (salted, 5 wrong tries lock 5 minutes), banking/clock/push names can never be blocked. Tests added.
- [x] Live Traffic (Settings, phone): off until switched on; list of lookups and connections with app, size and blocked/allowed; export .pcapng (first 128 bytes of each packet) and .har (names and sizes). Tests added.
- [x] Web page cleaner for browsers (Settings, phone): setup wizard (save certificate, install in Android, check), local certificate kept in Android's secure key storage, only Chrome-family browsers and Samsung Internet, off by default; full local TLS round-trip test passes.
- [x] Rules: `.claude/rules/mitm-cosmetic.md` added; vpn-engine.md and CLAUDE.md updated for the owner-approved exception.
- [ ] Real-device tests: install the certificate, open a news site in Chrome, check pages load and ads/boxes are gone, banking sites untouched; Live Traffic export opens in Wireshark; router scripts on a real router.
- [ ] Known limits: Firefox and apps (e.g. Sofascore) are not cleaned; no HTTP/2 inside the cleaner (browsers are told to use HTTP/1.1); TV has no cleaner or Quiet hours UI yet.

## Ad-blocker warning pop-ups on web pages (2026-11-26)
- [x] Web page cleaner now removes "please turn off your ad blocker" pop-ups: a page-covering box that mentions an ad blocker is hidden and scrolling is given back. Cookie, sign-in and newsletter pop-ups are left alone. Test added.
- [ ] Real-device check on xda-developers.com in Chrome (cleaner on). If the pop-up stays, tell me what its wording says.

## Claude app page hang fix (2026-11-26)
- [x] AI assistant apps (Claude, ChatGPT, Gemini) now stay outside the shield tunnel; owner saw Claude mobile pages hang only while the shield was on.
- [ ] Real-device check: shield on, open Claude app sessions, confirm they load. If other apps hang the same way, send me their names.

## Pause now shows on the in-app switch (2026-11-26)
- [x] Pausing from the notification now flips the "Ad & tracker shield" switch to Off; turning it On again ends the pause. Blocking itself was already paused.
- [ ] Real-device check: tap Pause in the notification, open the app, switch shows Off with "Paused until"; flip it On, notification returns to "Pause 15 min".

## Apex Shield V4 brief, Phase 1 (2026-11-27): VOTED Q1 1, Q2 1 (2026-11-27)
- [x] Audit done: 12 of 13 pillars already built; Rust/Go, root, shorter hook not re-asked.
- [x] Voting card written: VOTING_CARD.html, .claude/VOTING_CARD.md, SPEC.md
- [x] Q1: 1 (Option A, paywall reader only) / 2 (Option B)
- [x] Q2: 1 (full) / 2 (pop-ups only) / 3 (skip)

## Paywall reader build (2026-11-27, build passing)
- [x] Settings (phone, under the web page cleaner): "Paywall reader (news sites)" switch, off by default. On ~32 listed news sites the browser says Googlebot arriving from Google; paywall pop-ups hidden and scrolling restored; Piano/Tinypass names blocked while on; "Archived copy" and "Smry.ai" buttons for hard paywalls. Tests added; rules in `.claude/rules/paywall-engine.md`.
- [ ] Real-device check: cleaner on, reader on, open a listed news site in Chrome; confirm full article or archive button. Tell me which sites stay locked.
- [ ] Known limits: only sites that show crawlers the full article respond; sites may block the look-alike; TV has no reader; Firefox and apps not covered.

## Web pages showing unstyled (2026-11-27)
- [x] Cleaner no longer breaks pages that allow inline styles in their security policy (adding our one-time code switched those off, so pages lost their look). Those pages are left alone; others still get our code. Test added. Not build-checked: Android tools unavailable offline in this session.
- [ ] Real-device check: reload xda-developers.com and the news article in Chrome; pages should look normal again. If still bare, tell me the site.

## Ad elimination suite brief, Phase 1 (2026-11-30): VOTED 1, 1, 1, 1
- [x] Audit done: nearly all built; gaps = port 853 + HaGeZi bypass list, EasyList cosmetic rules, scriptlet helper (browsers only).
- [x] Voting card written: VOTING_CARD.html, .claude/VOTING_CARD.md, SPEC.md
- [x] Q1 A, Q2 skip app HTTPS, Q3 keep engine, Q4 keep app id

## Ad elimination suite build (2026-11-30)
- [x] Private lookups on port 853 are turned away (connection refused at once), plus web-port connections to known lookup servers (HaGeZi DoH list, about 1,480 addresses). The HaGeZi bypass names (about 16,600) are answered "does not exist". Banking/push names and your Allow choices still win. Same switch as "Stop apps sneaking around the shield".
- [x] Browser page cleaner: EasyList hiding rules (simple generic ones, up to 1,500) and a small helper that quiets the ad queue and drops tracking beacons. Browsers only, still off by default.
- [x] Lists download with the other lists (first start, then weekly on unmetered). Logic tests written and passed in isolation.
- [ ] Still not build-checked (2026-11-30, second attempt): the Android SDK is present, but Maven Central refuses downloads from this cloud session (every file returns "not found"), so the build tools cannot load. Run `./gradlew check` where Maven Central is reachable.
- [ ] Limits: with the full tunnel off, port 853 to addresses not on the list cannot be seen; apps (Sofascore, Yahoo Fantasy) are not page-cleaned (Android rule).
- [ ] Real-device check: Chrome private DNS on, a news site with ads, banking apps untouched.

## More in-app ads blocked, faster browsing, foreground boost (2026-12-03, build passing)
- [x] More in-app ad kits blocked from the very first start (AppLovin, ironSource, Mintegral, Moloco, Fyber, BidMachine, Start.io, PubNative, Tappx, Yandex and Xiaomi system ads), plus the AdGuard Mobile Ads list downloads with the others. Banking and payment names still always pass. Test added.
- [x] Faster browsing and app switching: the shield now remembers recent lookup answers for as long as each answer allows (up to 1 hour), so reopening an app or page does not wait on the network; twice as many lookups can run at once. Blocking is still checked first on every lookup. Tests added.
- [x] Foreground boost (Settings, phone and TV, on by default, works with Streaming priority): apps in the background share about 8 Mbps while you use another app; the app on screen, streaming/game apps, banking and protected apps are never slowed. Nothing is slowed on the home screen (before, other apps were slowed there too). The app you switch to is recognised within about 1 second instead of 3. Tests added.
- [x] Build check passed in this session (compile, lint, all unit tests).
- [ ] Real-device check: open a few apps with banner ads and see if more stay empty; switch between apps quickly with Foreground boost on; start a big Play Store update and browse at the same time.
- [ ] Limits: Android does not let any app (even with the helper) give the on-screen app more processor or memory; only network share and Instant Mode (animations off) can help. The AdGuard Mobile Ads list could not be test-downloaded from this cloud session.

## Wrongly blocked sites fix (2026-12-06)
- [x] "Don't block" guard list: link openers (Branch, t.co, bit.ly), page helpers (Google Tag Manager, Optimizely, Sentry, New Relic, Segment), CAPTCHAs and app push can no longer be blocked by any list. Only your own Block tap still blocks them. Removed Tag Manager, Branch, ads.google.com and bytedance.com from the built-in starter list.
- [x] Found: the Hagezi list address was dead (404), so that list never downloaded. Pointed it at the working Hagezi Pro (balanced) list instead of Pro++ (maker says Pro++ may block legit sites).
- [ ] Not build-checked: this cloud machine cannot reach the Android build downloads. The GitHub build will check it.
- [ ] Owner: after update, open Network Logs and tell me any site that is still blocked.

## Performance options A-E (2026-12-06, owner voted A, B, C, D, E)
- [x] A. Storage Health Guard: meter + "Free up space" on the phone Home tab (the low-space alert already existed).
- [x] B. Sleepy Apps (Apps tab): apps unused 30+ days go to Android's "rarely used" level through the Shizuku helper. Never closed; protected, banking, system apps skipped; old levels saved and restored with "Wake". Helper now refuses clock/system/push apps itself too.
- [x] C. Smoothness (Settings tab): Normal / Snappy (half-length animations) / Instant. Replaces the old Instant Mode switch; old speeds saved and restored.
- [x] D. Hungry Apps report (Apps tab): read only, background data + background-service starts over 7 days; opens Android's own app settings. Needs usage access.
- [x] E. Forgotten Apps finder (Storage tab): unused 60+ days, biggest first; Android asks you to confirm each removal. Added the "request delete packages" permission for this.
- [ ] Not build-checked (cloud machine cannot reach the Android build downloads); the GitHub build checks it. 14 new unit checks in PerfRulesTest.
- [x] TV: new "Speed" tab with all five tools (every card pressable, same violet focus border and 1.05x grow, list rows use focusRestorer). Logs and Settings tabs moved one place right.
- [ ] Real-device check: background-data numbers (Android may hide them on some phones), Sleepy Apps with the helper running.

## Look and feel polish, step 1 (2026-12-07): VOTED Look A, icons, lettering pair, TV match
- [x] Phone theme: deeper dark surfaces, clearer text greys, rounder cards and buttons (one shape family). Settings tab now has three headings: Cleaning and speed, Network and ad shield, Battery and about.
- [x] Voting page with mock screens: `docs/apex-design-vote.html` (3 looks, bottom-bar icons, lettering, TV match).
- [ ] Owner votes: look A/B/C, icons yes/no, lettering, TV match. Then colours, icons and fonts are applied to the pick.
- [x] Safety review of 12-06 work by reading: all deletes still go through PathGuard or cache-only checks; nothing force-stops apps; only the Quick Settings tile and Shizuku provider are exported and both are permission-guarded. No problems found.
- [ ] Not build-checked (cloud cannot reach Maven Central); the GitHub build checks it.

## Look and feel applied (2026-12-07)
- [x] Bottom bar now has line icons (Home, Shield, Storage, Apps, Settings) drawn in code; no icon pack added.
- [x] Lettering: Outfit SemiBold for titles, JetBrains Mono for big figures (gauge percentages, storage headline). Body text keeps the phone font. Licences in `docs/FONT_LICENSES.md`. Adds about 320 KB.
- [x] TV matches the phone: teal focus border (still 3dp) and the phone's dark background replace violet. Cards still grow on focus.
- [ ] Real-device check: icons line up in the bar, figures look crisp, TV focus border is easy to see on a real TV.
- [x] Tidy pass (2026-12-07): phone dashboard uses normal imports instead of long full names (about 700 fewer characters, no behaviour change).

## Sleepy apps fix + Largest files (2026-12-07)
- [x] Sleepy apps: the helper connection now waits 15 s (was 6), each app is handled on its own so one failure no longer aborts the lot, progress is saved after every app (so "Wake" always knows what changed), buttons lock while working, and failures say why in plain words.
- [ ] Real-device check: tap "Put N apps to sleep" and wait up to 2 minutes; message should say how many changed. If it still fails, send me the reason shown.
- [x] Largest files card (Storage tab): scans phone storage only (not the SD card) for files over 20 MB, shows the 40 biggest, you tick files and confirm; deleted for good. Never lists `Android/`, settings, logins, keys, chat backups or links. Rule: `PathGuard.mayDeleteChosenFile`. 6 new tests.
- [ ] Not shown on TV (no file deleting on TV).
- [x] RAM and extra free-space ideas voted 2026-12-07: Memory hogs, Deep sleep, Auto sleep; Duplicates, Chat media, Screenshots; Largest-files filters.

## Memory and space build (2026-12-07, owner voted all)
- [x] Always excluded from sleep and any task action (owner rule): alarm, clock and timer apps. Checked three ways: alarm permissions + alarm/timer requests in `ProtectedApps`, a name check, and the helper itself refuses them. Nothing here ever closes an app.
- [x] Memory hogs (Apps tab): "Check memory use" lists the 12 biggest user apps by memory; "Open" goes to Android's own app page. Read only. Needs the helper.
- [x] Deep sleep: Gentle / Deep chips on Sleepy apps. Deep uses Android's Restricted level; Wake restores the old level.
- [x] Auto sleep: switch on Sleepy apps; once a week, only while charging and idle, same safety rules; one try per week, no retries.
- [x] Duplicates, Chat media (received only, 60+ days), Screenshots and recordings (30+ days) cards on Storage tab; list first, confirm, then delete. Largest files now has All / Videos / Downloads / Old filters.
- [x] 8 more unit checks (`SpaceToolsTest`).
- [ ] Real-device check: Check memory use (helper running), Deep sleep then Wake, scans on Storage tab (needs All files access), delete one small test file from each.
- [ ] Limits: not on TV; chat folders differ by phone, so a kind that finds nothing is simply hidden.

## Stop apps + sleep diagnosis (2026-12-07, owner request)
- [x] Apps tab: new "Stop apps" card. "Stop all N apps now" (confirm first) uses Android's own Force stop on every installed app that is not protected. Your Protected apps list is the whitelist. Also never touched: alarm/clock/timer, launchers, widgets, media, banking, keyboard, accessibility apps, the helper.
- [x] "Stop N apps from auto-starting": sets Android's Restricted background setting per app (remembered); "Let apps auto-start again" undoes it. Chat/email alerts from those apps may arrive late, so protect them first.
- [x] Sleepy apps: result now says how many were already resting, unreadable, or refused, plus Android's own reason. Standby level answer is read more flexibly and each change is checked after it is made. Helper version 4 to 5.
- [x] Safety rule 2 in CLAUDE.md updated for this owner-approved exception. 4 new unit checks.
- [ ] Not build-checked (cloud cannot reach Maven Central); the GitHub build checks it.
- [ ] Real-device check: Stop all (helper running), auto-start block then undo, Sleepy apps message after tapping.
- [x] Stop apps now checks each app is really gone (one retry) and tells you how many came back or were refused. Not built here (no Android tools offline): run check on your side.
- [x] Stop apps now says WHY when apps are not stopped (Android's own reply, or "still running after Force stop"). Owner screenshot 2026-12-07 showed 0 of 173 stopped. Not build-checked here. Real-device check: tap Stop all, send me the reason in brackets.
- [x] Diagnostic log (Settings, bottom): switch (off by default, no cost while off) + "Send diagnostics" (one .txt: phone, app version, helper state, last Stop/Sleep reasons, saved log) + "Clear log". Passwords, tokens, cookies, keys are blanked. Log capped at 200 KB. Stop apps and Sleepy apps write one line per refused app. Not build-checked here.
- [x] Stop apps report now shows how many were really stopped (diagnostics 2026-12-07 showed 1 refusal in 173, not 0 stopped). Not build-checked here (no Android toolchain in this sandbox).

## Peak performance options (2026-12-10): owner voted YES on 7, built
Voted yes: Mode presets, Gentle memory release, TV versions, Night data pause, Battery Drain Detective, Before/After proof, Make Apex lighter. Not chosen: Speed Boost, Heat Guard, Battery health trend, Finish-by-morning reminder, Weekly summary.
- [x] Modes (Apps tab, TV Speed tab): Game / Work / Night set existing switches (smoothness, foreground boost, streaming priority, night pause, auto sleep); Off restores the earlier settings.
- [x] Gentle memory release (Apps tab, TV): asks the biggest non-protected apps to hand back memory through the helper; nothing closed; says how many accepted and why others refused.
- [x] Night data pause (Settings, phone + TV, off by default): after 30 min screen off, apps in the shield wait for the connection (about 24 KB/s down, 8 KB/s up; never dropped). Banking, push, streaming/game, protected apps exempt. Applies on next shield start.
- [x] Battery drain detective (Apps tab, TV): wake-ups (helper, from the phone's alarm report) + background data + background starts; "Sleep it" or "Restrict it", both undoable.
- [x] Before / after proof card: free memory and battery temperature around Gentle release and Stop apps. App open time is not measured (Android gives no reliable way); not shown.
- [x] Make Apex lighter: start-up profile file + profile installer (faster launch) and an "Apex's own footprint" card (memory, 7-day data).
- [x] Tests: `PeakRulesTest` (modes, night pause, wake-up parsing, advice, trim targets, proof text). Helper version 5 to 6 (two new helper calls).
- [ ] Not build-checked here (no access to Android build downloads); the GitHub build checks it.
- [ ] Real-device check: `am send-trim-memory` may be refused by Android on some phones; `dumpsys alarm` wake-up lines unconfirmed on a real phone; Night pause needs the shield tunnel on.
- [ ] Limits: no battery percentage for Apex itself (Android shows it in Battery settings); R8 shrinking not turned on (risk with the helper); no drain alert notification yet, check is on demand.

## Fast DNS lookups (owner request 2026-12-11)
- [x] Lookups race: first server at once, backup servers only if slow or failed (no more 3 s waits). Encrypted lookups use two encrypted servers (Cloudflare, Google) by address.
- [x] Encrypted connections kept warm (small ping every 45 s while the screen is on, and at shield start).
- [x] Answers that just ran out are still handed over instantly while a fresh one is fetched (up to 6 h, 20 s life).
- [x] Busy names refreshed just before they run out; cache saved to disk and reloaded at start so a restart is not cold; "Clear network log" also deletes it.
- [x] New switch "Fastest lookups" (phone Settings + TV card, off by default): asks the Wi-Fi/mobile network's own server first. Not encrypted.
- [x] Tests: `DnsSpeedTest` (stale serve, refresh timing, save/load, racing, failures).
- [ ] Not build-checked or run on a device (no Android SDK here). Check: DoH by address (1.1.1.1 / 8.8.8.8) works on your networks; time first-time lookups before/after.

## Debloater + TV ad-shield review (2026-12-11)
- [x] Debloater card (Apps tab, phone): read-only scan of preinstalled system apps, sorted into Safe to turn off / Check first (not offered) / Keep on. Only a short explicit list (Facebook, Netflix, Amazon preinstalls) can be turned off. Calls, messages, keyboard, launcher, clock, alarms, push, protected and Apex/helper apps are never offered.
- [x] Turn off = Android's own "disable for this user" through the Shizuku helper (helper version 6 to 7, new call 17). Nothing is uninstalled. Confirm dialog first; each change is checked with `pm list packages -d`. "Turn back on" undoes everything this card turned off.
- [x] Tests: `DebloatRulesTest` (safe list, keep rules, critical names, mayDisable guard, parser).
- [ ] Not build-checked: no Android SDK on this cloud machine. Run `./gradlew check` on the GitHub build.
- [ ] Not done: services and receivers (components) are not scanned; only whole packages. TV has no Debloater card.
- [ ] Real-device check: scan on a phone, turn off one safe app with helper running, confirm it disappears from the launcher, then Turn back on.
- [ ] Limits: the safe list is short and hand-picked; add more only after checking each package on a real phone.

### TV ad-shield review (2026-12-11), findings, no code change yet
- [PLAUSIBLE] TV-maker tracking names sit in the starter block list (`SafeLists.kt` line 83): `samsungacr.com`, `samsungads.com`, `lgsmartad.com`, `lgtvsdp.com`, `tvinteractive.tv`. `lgtvsdp.com` may be LG's TV platform service, so blocking it could stop LG TV features or apps. Needs a log of which app broke and the blocked name.
- [PLAUSIBLE] `ApexVpnService` runs all DNS on one fixed pool of 8 threads (`pool`), and each lookup can wait on a network server. Many slow lookups at once can queue every app's DNS behind them, which looks like apps hanging.
- [UNCERTAIN] `ApexVpnService.start()` is called with a bare `startService` from a notification action (`Notifications.kt` ~line 150). Android can refuse starts from the background; no crash seen in code, not confirmed.
- [UNKNOWN] The actual TV crash cause. No crash log was in the repo; need the app name, what stopped, and the Logs tab entry for it.

## Governance + milestone audit (2026-12-14), from code, not spec
Added `SPEC.md` blueprint, rules `shizuku-cleaner.md`, `vpn-sinkhole.md`, `work-manager.md`, commands in `CLAUDE.md`. Existing Stop hook kept (shows failed builds).
- [x] Shizuku cache inspection: `ShizukuBridge`, `ShellFileService`, `CacheBreakdown` (media / thumbnails / temp logs / other), PathGuard double check
- [x] WebView buffers are counted under "Web & image thumbnails" (`CacheKind.Thumbnails`), not a separate kind
- [x] DNS sinkhole: `DnsPacket.blockedResponse` (0.0.0.0 / ::), `DomainTrie`, `DnsCache`, DoT/DoH bypass block
- [ ] Battery saving of the sinkhole (brief says 30% to 50%) not measured
- [x] NetValve: `TokenBucket` suspend pacing, `NetPolicy`/`LimiterPolicy`, foreground boost
- [x] 3 AM maintenance: `NightlyRules` (plugged, > 80%, screen off, idle 30+ min) + tests
- [ ] Real-device tests for all of the above
- [ ] Build check (2026-12-14, `./gradlew check --offline`): FAILED before compiling. `Plugin [id: 'com.android.application', version: '8.7.3'] was not found` (empty Gradle cache offline; no Android SDK on this machine). Not a code failure; run on the GitHub build or a machine with SDK + network.

## Audit follow-up (2026-12-14): pillars and findings
Pillars (from code): [x] 1 no-kill + Shizuku cache + PathGuard, [x] 2 sinkhole (`blockedResponse` 0.0.0.0 or `nxdomainResponse`, setting `nxdomainReply`) with Trie and StevenBlack/AdGuard, [x] 3 NetValve suspend-to-pace (`TokenBucket`, `Relay`), [x] 4 3 AM worker (`NightlyRules`), [x] 5 bypass lists (`time.samsungcloudsolution.com` in `SafeLists`, clock apps in `Whitelist`), [x] 6 TV focus (1.05x, 3dp violet, instant tab switches).
- [x] Audit written to `SPEC.md` section 7
- [x] Merge the two 15 s timers in `ApexVpnService` into one tick (notification already updates only on change)
- [x] Cache `blockSidestep` flag (re-read every 64 packets)
- [ ] Per-packet `copyOf` in `ApexVpnService.loop` kept: copy is handed to other threads; needs device-tested ownership change
- [x] `Relay` wait 50 ms to 1000 ms (notifyAll already wakes it on ACK/close)
- [x] `MainViewModel` 3 s shield poll skipped while the app is not on screen (`PowerPolicy.uiVisible`)
- [ ] 3 AM drift: not changed; chained one-time work delay semantics unverified without a device, kept daily periodic
- [ ] Measure idle RAM (< 50 MB target) and sinkhole battery effect (30% to 50% claim is unmeasured)
- [ ] Device check: `startService` from background on Android 12+
- [x] Rule `tv-ui.md` kept (already present); updated with the 0 ms transition rule
Build: see PR 29 check (GitHub `build` passed on the previous commit; offline build still cannot run on this machine).

## App icon (2026-12-15)
- [x] Neon Tile icon (owner vote): adaptive launcher icon + round + monochrome, TV banner (`ic_banner.png`), manifest wired
- [ ] Build check not run here (no Android SDK); rely on GitHub build. Check icon on a real phone and TV
- [ ] In-app header logo not added yet
## Deep sleep exclusion hardening (2026-12-14, owner request)
- [x] One shared exclusion gate (`PerfRules.mayAct`) now used by Sleepy apps, Deep sleep, Stop apps, auto-start block, memory trim and the helper. Tests prove protected, whitelisted, banking, clock/alarm and helper apps are refused on every path.
- [x] An app you protect after it was put to sleep or restricted is woken automatically (right when you protect it, and at the start of each weekly auto run).
- [x] Weekly auto sleep now waits while fast-charge care is on and writes one diagnostic line.
- [ ] Not build-checked or run on a device (no Android SDK offline). Real-device check: sleep an app, then add it to Protected apps, confirm it is woken.
## Ad-block log: which app, which website
- [x] `AppDnsLog`: blocked lookups per app + website (memory only, max 400, no disk writes); unit tests added
- [x] `ApexVpnService`: app looked up only for blocked names (one lookup each, uid-to-package cached); allowed lookups cost nothing extra
- [x] Network Logs "By app" view (default): app icon, name, package, website, time, count, Allow/Undo, search by app or website
- [ ] Not built or run here (no Android SDK, dl.google.com blocked): needs `./gradlew check` and a device check; `getConnectionOwnerUid` needs Android 10+; older phones show "unknown app"

## Ad-block log: risk hint per blocked website
- [x] `LogView.need`: name-based importance (needed / probably needed / unclear / not needed) with a short reason; shown under each blocked website in By app view; existing Allow/Undo is the unblock path
- [x] `LogViewNeedTest` added
- [ ] Not built or run here (no Android SDK): needs `./gradlew check` in CI

## Location spoof (SoftEther / VPN Gate): (2026-12-21): VOTED 1, 1, 1
- [x] Audit: one VPN per app, userspace relay exists, banking list 289 names, no Room/Ktor/native code yet
- [x] `ARCHITECTURE.md`, `SPEC.md` section, `.claude/rules/vpn-softether.md`, `.claude/rules/ui-shield.md`, vote page `docs/apex-softether-spoof-vote.html`
- [x] Step 1 (this PR): `net/spoof/` feed + CSV parser + 15-min file cache, profile decoder, `SpoofPolicy` (bank/protected/blocked/IPv6 rules), `SpoofTest`
- [x] Step 1 UI: Shield tab spoof card + country sheet (flag, ping, bar, search, refresh); green/grey `ApexSwitch` on every phone toggle
- [x] Step 2: `OvpnClient` + `OvpnCrypto` + `PacketNat`, wired into `ApexVpnService`; `OvpnTest` (TLS PRF vector, data packet round trip, address swap checksums, key wrap)
- [ ] Step 2 open: not proven against a live relay (no network path here); DNS still direct; no renegotiation after ~1 h; LZO-compressed replies dropped
- [x] Obsidian panels applied to the whole dark theme
- [ ] Step 3: TV twin, diagnostics export
- [ ] Not built or run; not device-tested

- [x] 2026-12-22: Save backup / Restore backup in phone Settings (not tried on a device; TV not included).

## Look and UX overhaul (2026-12-24)
- [x] Phase 1: screen audit, `.claude/rules/ui-hud.md`, four looks with mock screens in `VOTING_CARD.html`
- [x] Owner vote: 1, Obsidian Crest
- [x] Phase 2: theme tokens and fonts, shared parts (`ui/theme/Parts.kt`, `Crest.kt`, `tv/TvParts.kt`), all phone and TV screens, checked in rendered screenshots (normal, nearly full, shield off, unfolded, 1.8x text, TV)
- [x] Owner chose to release it (2026-12-24); shipped as version 2.0

- 2026-12-25: added review skills in `.claude/skills/`; screens stop refreshing in the background; cut-off update downloads are rejected.

- 2026-12-26: full review. Empty top-level folders (Download, Alarms...) are kept; dropped connections now tell the app to reconnect; blocked-ad counters no longer lose counts; plain lookups accept replies only from the server asked.

- [x] Voice typing (owner request 2026-12-29): phone edge swipe to floating mic; TV talk button; types into the selected box, else copies. Separate accessibility service, en-AU, offline preferred. NOT device-tested.

## Overhaul pass (2026-12-30)
- [x] Voice typing: spoken punctuation ("comma", "full stop", "question mark", "exclamation mark", "new line", "new paragraph").
- [x] Quick Settings tile "Apex Shield": turns ad blocking on or off, or ends a pause.
- [x] Apps tab: search box over the protected apps list.
- [x] Fix: a late screenshot could put an ad-box cover back after scrolling; a failed one was never retried.
- [x] Banking-app count moved off the screen thread.
- [x] unslop guidance and a security rule added under `.claude/`.
Tests and lint pass. Not device-tested.

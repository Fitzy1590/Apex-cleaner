# Architecture: Location spoof (planned, Phase 1 blueprint)

Package `com.fitzy.apexcleaner`. The location spoof below is built (PRs 36, 39, 41, 43) with the OpenVPN 3 engine; the plan text is kept for its reasons. Not device-tested.

## Module map, state and contracts
| Area | State it owns | Contract |
|---|---|---|
| `ui/MainViewModel` | `StateFlow<UiState>` | Change only with `_state.update`; read slow data first, then update. |
| `core/` cleaner | SharedPreferences `settings`, `whitelist`, `perf_tools` | Deletes only through `PathGuard`; exclusion list wins everywhere. |
| `net/ApexVpnService` | `ShieldStats` flows, one TUN | Start and stop by intent; a stop during a start wins. Packets are paced, never dropped. |
| `net/spoof/` | `SpoofState` (memory only) | Engine calls are synchronized; a dead relay falls back to the normal connection. |
| `core/ShellFileService` (helper) | none | AIDL `IShellFiles`; re-checks every path and package itself. |
| GitHub releases API | none | `UpdateChecker`: tag `v1.0.N`, first `.apk` asset, N above installed. |

## What exists today (audited 2026-12-21)
- `net/ApexVpnService` owns the one TUN. `net/Relay.kt` (`TcpFlow`, UDP) terminates app flows in user space and opens real sockets (`keepOutside`/`protect`). `net/Packets.kt` parses IP/TCP/UDP.
- DNS: `DnsPacket`, `FilterEngine` (domain trie), `SafeLists` (289 banking/payment/government names, push, clock, DRM), `bypassPackages()` feeds `addDisallowedApplication`.
- IPv6 is left outside the tunnel. Own app excluded. Tabs: Home, Shield, Storage, Apps, Settings (`ui/mobile/MobileDashboard.kt`, `ui/mobile/ShieldTools.kt`).
- Not present: Room, Ktor, native (C/C++) code, any OpenVPN code. Theme accent is teal `#00C2A8` (`ui/theme/Theme.kt`).

## Deviations from the brief (and why)
| Brief | Plan | Reason |
|---|---|---|
| `core/vpn/DualLayerVpnService.kt` | Extend `ApexVpnService`; new code in `net/spoof/` | Android allows one VPN per app; `net/` is the existing home (CLAUDE.md layout) |
| `core/network/vpn/SoftEtherServerFetcher.kt` | `net/spoof/VpnGateFeed.kt` | same |
| Room cache | JSON file in `cacheDir`, 15 min TTL | 12-row-per-country list; avoids a new dependency and migrations |
| Ktor client | `HttpURLConnection` | one GET; no new dependency |
| `ui/shield/ShieldSectionScreen.kt` | `ui/mobile/SpoofCard.kt`, `ui/mobile/CountryPickerSheet.kt`, TV twin in `ui/tv/` | matches existing `ui/mobile`, `ui/tv` split |
| `.claude/settings.json` hook from brief | Keep existing hook | brief's `| head -50 || exit 2` hides a failed build (decision 2026-11-30) |

## Modules (`net/spoof/`)
- `VpnGateServer` (data) + `VpnGateFeed`: fetch, parse CSV (`HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64`), cache, group by country, pick best relay per country (OpenVPN-capable, highest score, ping known).
- `OvpnProfile`: decode base64 `.ovpn`, read `remote`, `proto`, `cipher`, `auth`, `<ca>`, `<cert>`, `<key>`; reject unsupported options with a plain reason.
- `OvpnClient`: the upstream tunnel (see Open decision 1). Carries raw IP packets to the relay and back.
- `SpoofPolicy`: pure function: (uid, domain/IP, flags) -> `Outside` | `Relay` | `Blocked`. All bypass rules live here; unit-tested.
- `SpoofState`: StateFlow for UI: Off, Connecting, Connected(country, city, ping), Failed(reason).

## Packet path (spoof ON)
1. App packet enters TUN (existing loop).
2. DNS (port 53 to the fake DNS): `FilterEngine` decides. Blocked -> reply 0.0.0.0. Allowed -> forwarded through the relay. Answers for `SafeLists` banking names put their IPs in a short-lived "stay outside" set.
3. Non-DNS packet: `SpoofPolicy`. Bypassed apps never enter the TUN (`addDisallowedApplication`). Banking-name IPs go through the existing direct relay path. Everything else is source-rewritten to the tunnel address and sent to `OvpnClient`.
4. Replies are decrypted, destination-rewritten, checksummed and written back to the TUN.
5. IPv6: route `::/0` into the TUN and drop (not paced) while spoof is on.
6. Relay lost: tunnel goes to Failed, traffic falls back to the normal direct path (fail open for the phone, with a clear banner), never a dead network.

## Open decisions (voted in the voting card)
1. Upstream engine: own Kotlin OpenVPN client / bundled open-source library (licence check) / turn off ad filter and hand over to another VPN profile.
2. Relay choice: automatic best per country / pick from a list.
3. Look: obsidian on the spoof card only / whole app.

## Risks (stated plainly)
- VPN Gate relays are volunteer machines. The operator can see unencrypted traffic and may keep logs. HTTPS content stays encrypted. [UNCERTAIN: check VPN Gate's current terms and log policy before shipping.]
- Streaming and some apps refuse or throttle known VPN addresses. Free relays go offline daily.
- Relay speed is outside our control. No speed claims.
- Old relays use legacy ciphers; supported set decided in Phase 2.
- Spoof changes IP location only. GPS, Wi-Fi and SIM location are untouched.
- Rule 7 (tunnel carries all traffic) already routes everything; spoof adds one more hop. Streaming/game apps are never paced.

## Test plan (Phase 2, `app/src/test/.../spoof/`)
CSV parsing (comment lines, quotes, bad rows), country mapping, base64 profile decoding, `SpoofPolicy` decisions, cache TTL, IPv6 drop, DNS blocked-name never forwarded. `PathGuardTest` untouched.

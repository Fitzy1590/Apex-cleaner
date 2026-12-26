---
paths: ["app/src/main/java/**/net/spoof/**/*.kt", "app/src/main/java/**/net/ApexVpnService.kt", "app/src/test/**/spoof/**/*.kt"]
---
# Location spoof (SoftEther / VPN Gate) rules
Status: built on the OpenVPN 3 engine (`third_party/openvpn3`), not yet proven on a live relay. Spoof-on is memory-only, never saved. Blueprint: `ARCHITECTURE.md`, section "Location spoof" in `SPEC.md`.
- Off by default. Never turns on by itself, never at boot. One clear first-use warning: free relays are run by volunteers.
- One VPN per app: extend `ApexVpnService`. Never add a second `VpnService`.
- Layer 1 is the existing DNS sinkhole. Blocked names answer 0.0.0.0 and never reach Layer 2. Allowed names currently resolve on the normal connection (known limit; moving them through the relay is open work).
- Layer 2 forwards allowed packets to the relay. Never drop packets to pace; pace by suspending (vpn-engine.md).
- Bypass stays: `SafeLists` banking/payment/government names (289 names, tested), bank/push/clock/launcher/listener/alarm apps, user whitelist, `ProtectedApps`, this app. Bypassed traffic uses the real connection. Apps in the exclusion list are honoured with no exceptions.
- Domain bypass: IPs answered for a banking name are remembered (short time) and sent outside the relay.
- IPv6 is blocked while spoof is on (it would show the real location). Say so in the UI.
- Relay sockets are `protect()`ed. The server list is fetched by this app, outside the tunnel.
- Server list: `https://www.vpngate.net/api/iphone/` (CSV, `#` header lines, `*` end line). Parse defensively: skip bad rows, never crash. Cache in `cacheDir` as the raw CSV, 15-minute TTL, no new database.
- Never log relay IPs with user traffic, passwords or `.ovpn` keys. Diagnostics redact them.
- Honest wording: this changes the internet address websites see, not GPS. No speed, battery or RAM claims.
- Tests required before merge: CSV parsing, country mapping, base64 profile decoding, bypass decision (bank app, bank name, whitelisted app, blocked ad name, normal app).

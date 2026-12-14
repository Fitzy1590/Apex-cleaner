---
paths: ["app/src/main/java/**/net/**/*.kt"]
---
# DNS sinkhole + NetValve rules (extends `vpn-engine.md`)
- Sinkhole: `ApexVpnService` reads each DNS query, `DnsPacket.parseQuestion` extracts the name, `DomainTrie.matches` (suffix match, frozen hash arrays) decides. Blocked: `DnsPacket.blockedResponse` answers `0.0.0.0` (A) or `::` (AAAA) locally, short TTL, no upstream and no radio use for that lookup. Allowed: forward via `DnsUpstream` (DoH, plain fallback) with `DnsCache`.
- Allow-first: `SafeLists` (banking, push, clock, system, DRM, whitelist) and the don't-block guard beat any blocklist. A bad list must never break a legit site.
- Block DoT (853) and known DoH bypass names/IPs (`SidestepGuard`) so apps cannot skip the sinkhole.
- NetValve: `TokenBucket.acquire` suspends the coroutine. Never drop packets. Pacing decisions live in `NetPolicy` / `LimiterPolicy` (pure, unit-tested).
- Never pace the on-screen app, streaming/media/game, VoIP, banking, push, clock, launchers, DNS itself. Nothing paced on the home screen.
- Domain lists parse off the main thread; keep per-packet work allocation-light.
- No new SSL interception outside `net/mitm/` (see `mitm-cosmetic.md`).

---
paths: ["app/src/main/java/**/net/**/*.kt"]
---
# VPN / network rules
- Streaming Priority OFF: the tunnel carries DNS only (one fake DNS address); everything else is outside at full speed.
- Streaming Priority ON (default): ordinary apps, web browsers, Play Store AND streaming/sport/game apps enter the tunnel (owner chose A, 2026-11-21, so ads in those apps are filtered). Streaming, media and game apps are NEVER paced. Banking, push, clock, launchers, notification-listener and alarm apps and the user whitelist stay outside. Limited apps are paced only while a priority app is on screen, or (Foreground boost, on by default, owner request 2026-12-03) while any other app is on screen, at a larger share (~8 Mbps down / 2 Mbps up). Nothing is paced on the home screen (launchers). On-screen detection runs every second. IPv6 is left outside the tunnel.
- AI assistant apps (Claude, ChatGPT, Gemini) stay outside the tunnel: it made their pages hang (owner report 2026-11-26).
- An app on screen (including split-screen) is never paced; owner rule.
- Pacing (TokenBucket) must suspend, never drop packets. DNS is never paced.
- Banking/payment domains and apps, FCM/push, clock and system apps always bypass filtering (SafeLists wins over blocklists).
- This app is excluded from its own tunnel. No inspection of content, EXCEPT the owner-approved browser web page cleaner (vote 2026-11-26): see mitm-cosmetic.md. Live Traffic keeps only the first 128 bytes of each packet, only while recording is on.
- Quiet hours (QuietHours) are checked after Allow/safe lists, so banking, clock and push names can never be blocked by a time rule. Changes need the PIN.
- DnsCache keeps only real upstream answers (no errors, truncated or zero-lifetime ones), capped at 1 hour; blocking is decided BEFORE the cache, so rules and lists always apply. Cleared when the shield stops.
- Keep Trie, token bucket, DnsCache, DNS parsing and NetPolicy pure and unit-tested.

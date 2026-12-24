---
paths: ["app/src/main/java/**/ui/**/*.kt"]
---
# Shield UI rules for the location spoof card (planned)
- Spoof card sits with the DNS firewall and traffic shaper cards on the Shield tab. Switch, country card, status pill.
- Obsidian look (owner request 2026-12-21, confirmed by the 2026-12-24 vote): canvas #0B0E14, border white at 8%, cyan #00F2FE country badges, green #10B981 connected, amber #F59E0B slow relay.
- Rows and switches at least 44dp. Tabs stay instant (no animation, already true).
- TV: every row focusable, scale >= 1.03x or >= 2dp accent border, `focusRestorer()` on the list.
- Country badges are text codes (JP, KR) so they render the same on every phone and TV.

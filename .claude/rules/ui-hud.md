---
paths: ["app/src/main/java/**/ui/**/*.kt", "app/src/main/res/font/**", "app/src/main/res/values/**"]
---
# Look and layout rules (phone and TV)
Look: Obsidian Crest (owner vote 2026-12-24). Tokens in `ui/theme/Theme.kt`; parts in `theme/Parts.kt`, `theme/Crest.kt`, `tv/TvParts.kt`. Reuse them. Always dark.

- Colours, type and shapes come from `ui/theme/` only. No `Color(0x...)` in screens; add a named token instead.
- Three type roles: title, body, figures. The same roles and fonts on phone and TV.
- Spacing: 4, 8, 16, 24, 32dp only. Touch targets at least 44dp, main action 56dp.
- One main action per screen, placed right under the readings it acts on.
- Group related rows in one container. Do not give every row its own card.
- Settings rows: title plus one short line. The full explanation opens on tap; never delete it.
- Tabs and screens switch at 0 ms (`EnterTransition.None` or `snap()`).
- Banned: plain gray boxes, purple-to-pink gradients, glow or neon blur, emoji in buttons, tracked capitals above headings.
- Never show a reading the app does not have. A missing value reads "Not available on this phone".
- TV focus: 1.05x scale plus a 3dp border in cyan `#00F2FE` (`Bolt`). Rows need `TvInset` padding so the border is not cut off.
- Every existing control, label meaning and safety text survives the redesign.
- Refine in this order: spacing, colour, icons, copy, type, layout, details, visuals, motion.

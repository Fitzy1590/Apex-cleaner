---
paths: ["app/src/main/java/**/ui/**/*.kt", "app/src/main/res/font/**", "app/src/main/res/values/**"]
---
# Look and layout rules (phone and TV)
Status: the look is NOT chosen yet. Do not change app code for the redesign until SPEC.md, "Look and UX overhaul", has a ticked option.

- Colours, type and shapes come from `ui/theme/` only. No `Color(0x...)` in screens; add a named token instead.
- Three type roles: title, body, figures. The same roles and fonts on phone and TV.
- Spacing: 4, 8, 16, 24, 32dp only. Touch targets at least 44dp, main action 56dp.
- One main action per screen, placed right under the readings it acts on.
- Group related rows in one container. Do not give every row its own card.
- Settings rows: title plus one short line. The full explanation opens on tap; never delete it.
- Tabs and screens switch at 0 ms (`EnterTransition.None` or `snap()`).
- Banned: plain gray boxes, purple-to-pink gradients, glow or neon blur, emoji in buttons, tracked capitals above headings.
- Never show a reading the app does not have. A missing value reads "Not available on this phone".
- TV focus: 1.05x scale plus a 3dp border in the chosen look's focus colour. Until the vote, keep the current colour.
- Every existing control, label meaning and safety text survives the redesign.
- Refine in this order: spacing, colour, icons, copy, type, layout, details, visuals, motion.

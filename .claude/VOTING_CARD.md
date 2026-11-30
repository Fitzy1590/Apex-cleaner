# Apex Shield ad elimination suite: voting card (2026-11-30)

Visual version: `VOTING_CARD.html` in the project root.

Most of the brief already exists (see FEATURE_PROGRESS.md). Not rebuilt: DNS shield + trie, speed pacing, banking/clock/DRM/alarm skip, cache breakdown, 3 AM clean, TV focus, browser page cleaner.

## Question 1: what to add
- [ ] **1 (recommended): Option A.** Block port 853 + HaGeZi DoH/VPN bypass list; add EasyList cosmetic rules and a small script helper to the browser page cleaner (browsers only, off by default).
- [ ] **2: Option B.** Nothing new.

## Question 2: HTTPS reading inside Sofascore / Yahoo Fantasy apps
Apps ignore user-installed certificates (Android 7+) and often check the server themselves; their banners are native, not web pages.
- [ ] **1 (recommended): skip.** Browsers only (kept from 26 Nov).
- [ ] **2: rooted phones only, experimental switch.**

## Question 3: engine (framework swap)
- [ ] **1 (recommended): keep current engine** (as voted 22 Nov).
- [ ] **2: switch to compiled Rust engine.**

## Question 4: app id
- [ ] **1 (recommended): keep `com.fitzy.apexcleaner`** (updates install in place).
- [ ] **2: rename to `com.fitzy.apexshield`** (uninstall first, lose settings).

Reply like `1, 1, 1, 1`.

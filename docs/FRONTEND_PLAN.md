# KhataSync frontend plan (Round 1, due 15 Dec)

**Goal:** a clickable prototype that tells the whole story in about 2 minutes and can be screen-recorded for the demo video.
**Scope:** layout and frontend only. Static demo data, no app logic, no new dependencies, no Gradle changes.
**Judged on:** Innovation, Mobile relevance, Feasibility and Real-world impact (25 each). Every screen below names the criterion it serves.

---

## 1. Ground rules

| Rule | Why |
|---|---|
| New code goes only in `app/src/main/java/com/khatasync/ui/` plus a call from `MainActivity.kt` | Keeps logic untouched |
| Don't touch `domain/`, `data/`, `ocr/`, `ai/`, `bridge/`, `telemetry/` or any `*.gradle.kts` / `libs.versions.toml` file | Build work starts after 15 Dec |
| Every number and string lives in **`ui/DemoData.kt`** | One place to check; no invented values in the screens |
| No new libraries: use Material3, foundation and `Icons.Default` only. Navigation is a `sealed class Screen` + `mutableStateOf`, not navigation-compose | Nothing needs a dependency change |
| One `@Preview` per screen, in English **and** Hindi | The reviewer can check screens without running the app |
| Every screen showing money shows: *"Not legal or tax advice. Your CA confirms."* | Honesty is a trust signal for judges |

## 2. Look and feel

**Theme: "digital ledger".** Calm, trustworthy and readable in sunlight at a godown gate.

| Token | Value | Use |
|---|---|---|
| `Ink` | `#14213D` | Top bars, headings |
| `Paper` | `#FBF7EF` | Background (light theme, not dark) |
| `Saffron` | `#F29E1F` | Warnings, "pay soon" |
| `Overdue` | `#C0392B` | Late, at risk |
| `Safe` | `#1E8449` | Matched, paid, synced |
| `Muted` | `#6B7280` | Secondary text, struck-out old dates |

- Text: Material3 type scale. Money and dates in `titleLarge` or bigger. Minimum touch target 48 dp.
- Rupees are always shown as `₹4,708.20`, using Indian digit grouping.
- **Language toggle `EN | हिं`** in the top bar switches every label at once. Use `data class L(val en: String, val hi: String)` in `DemoData.kt` and a `LocalLang` CompositionLocal. No `strings.xml` (there is no `res/` folder yet).
- **Mode toggle `Buyer | Supplier`** in the top bar. This is the two-sided idea, so make it visible on every screen.
- **"Offline" badge** (airplane icon + "Works offline") always visible in the top bar. *Mobile relevance.*

## 3. Screens (in demo order)

The bottom bar has **Home · Scan · Bills · Register**. A floating **"Next ▸"** demo button walks screens 0→7 in order, so the video is one tap per step.

### 0. Home: "Aaj ka hisaab" / Today *(Impact)*
- A small **device-health strip** at the top: thermal "Normal", battery 31 °C, OCR ms, AI ms (labelled *sample*). *Mobile*
- Three big cards:
  - **Pay first** (buyer): "1 bill due in 3 days · ₹4,708.20"
  - **Collect** (supplier): "1 buyer 20 days late"
  - **Check** "1 new challan has mismatches"
- Tapping a card opens its screen.

### 1. Scan *(Mobile)*
- A camera-style frame (grey box with corner brackets) with a challan placeholder.
- An OCR overlay chip in Devanagari: **"माल प्राप्त: 95 डिब्बे (5 क्षतिग्रस्त)"**
- Progress chips that tick to done one after another (around 400 ms each, via `LaunchedEffect`): *Blur check ✓ → Hindi + English OCR ✓ → On-device AI ✓ → No internet used ✓*

### 2. Three-way match *(Feasibility: the engine is already in the repo)*
Table with PO-2026-104, CH-882 and INV-2026-991 as columns:

| | PO | Challan | Invoice |
|---|---|---|---|
| Qty | 100 | **95** | **100** |
| Rate | ₹42 | ₹42 | **₹45** |

- Mismatched cells are highlighted in `Overdue`.
- Two flag cards: **"5 boxes billed, not received: ₹225"** and **"Rate ₹3 above PO: ₹300"** (before GST).
- Main button: **"Raise written objection"** goes to screen 4.
- Secondary button: "Accept anyway" goes to screen 3.

### 3. The clock: hero screen *(Innovation, the key moment of the video)*
- A horizontal timeline: **22 Oct Delivered → 24 Oct Invoice → 6 Nov PAY BY → 7 Nov interest starts**.
- A big headline: **"Pay by 6 Nov"**.
- Under it, struck out in `Muted`: ~~"8 Dec"~~, with the line *"Other apps count 45 days from the invoice: 32 days too late."*
- A basis chip: **"No written agreement → 15 days from delivery (MSMED Act s.15)"**.
- A toggle **"Old rule / The law"** animates the pay-by marker from 8 Dec to 6 Nov (`animateFloatAsState`). This is the shot for the video.

### 4. Objection *(Innovation)*
- A letter card, dated **25 Oct**, listing the two mismatches from screen 2, in English or Hindi depending on the toggle.
- A status chip, `Saffron`: **"Clock paused: objection open"**.
- An evidence chip: `#a3f9…e21` with the line "Saved to tamper-proof log".
- A button **"Credit note received (30 Oct)"** changes the state:
  - the chip turns `Safe`: "Objection resolved 30 Oct"
  - the headline becomes **"Pay by 14 Nov"**
  - accepted amount **₹4,708.20** (95 × ₹42 + 18% GST)

### 5. 43B(h) panel (buyer mode) *(Impact)*
- Header: **"At 31 March, FY 2026-27"**.
- A big number in `Overdue`: **"₹4,708.20 at risk"**, with the explanation *"Unpaid past the MSMED deadline, so this can't be claimed as an expense this year."*
- A **Pay first** list, sorted by risk (one row for the demo bill, plus 2 greyed sample rows).
- A switch **"I keep regular books"** hides the panel when off (presumptive-tax buyers).
- The disclaimer line.

### 6. Supplier mode: collect *(Impact + Innovation)*
- Flip the top toggle to **Supplier**. The colours stay the same; the title changes to "Collect".
- A buyer card: "Sharma Traders · invoice accepted 2 Oct · **20 days late**".
- **"Interest so far: ₹—"**. The value is filled in `DemoData` after the RBI bank-rate check; until then show `₹—` with an "estimate" tag.
- A WhatsApp-style message bubble with a Hindi reminder that cites the acceptance date and days late.
- A switch **"Add 43B(h) line"** adds or removes the line *"Unpaid amounts past the MSMED deadline can't be claimed as an expense until paid."*
- A button **"Send on WhatsApp"** shows a Snackbar: "Opens WhatsApp. You send it." (no real intent yet).

### 7. CA register and sync *(Feasibility)*
- A scrollable table preview with these columns: Direction, Party, UdyamNo, Category, DeliveryDate, AcceptanceDate, PayBy, PaidDate, Amount, DaysLate, AtRisk31Mar.
- A button **"Sync to laptop (USB)"**. After about 1 s it shows a big green **"✓ Green light: 3 bills sent to CA register"**.
- A footer: *"Works over a USB cable. No internet."*

## 4. Files to create

```
ui/
├── theme/KhataTheme.kt        # colours, typography (section 2)
├── DemoData.kt                # every number and string, as L(en, hi) pairs
├── LocalLang.kt               # EN/हिं and Buyer/Supplier state
├── KhataScaffold.kt           # top bar (toggles + offline badge), bottom bar, Next button
├── components/                # MoneyText, StatusChip, TimelineBar, FlagCard, Disclaimer
└── screens/                   # Home, Scan, Match, Clock, Objection, AtRisk, Collect, Register
```
`MainActivity.kt`: replace the body of `setContent` with `KhataTheme { KhataScaffold() }`. Keep the old `KhataSyncApp` composable in the file, unused, for later.

## 5. Order of work

1. Theme, `DemoData`, scaffold with both toggles and the Next button
2. **Screen 3 (Clock)** first: it carries the video
3. Screens 2 and 4 (match → objection → 14 Nov)
4. Screens 5 and 6 (43B(h) panel, supplier mode)
5. Screens 0, 1 and 7
6. Hindi pass: every `L(...)` has a real Hindi string, checked by a Hindi reader

## 6. Done when

- [ ] Only the allowed files changed (check with `git diff --stat main`)
- [ ] Every number matches this file: ₹225, ₹300, 22 Oct, 24 Oct, 6 Nov, 7 Nov, 8 Dec, 25 Oct, 30 Oct, 14 Nov, ₹4,708.20
- [ ] `@Preview` for each screen in EN and हिं
- [ ] The Next button walks 0→7 with no dead ends
- [ ] The disclaimer is on screens 3, 4, 5 and 6
- [ ] PR titled **"F1: demo screens"**, with screenshots of the previews in the body

## 7. How to work in turns

1. Branch `turn/F1-demo-screens` from `main`.
2. Push often. Open a draft PR early, titled **"F1: demo screens"**.
3. When done, set `docs/TURN.md` to `Next: CHECKER` in the same PR. The checker reviews and merges, or writes numbered fixes in the PR.

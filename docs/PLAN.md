# KhataSync build plan: turn-based (Planner → Gemini → Opus)

Current turn: see `docs/TURN.md`.

## Round 1 sprint: submit by 15 Dec

Scoring: Innovation, Mobile relevance, Feasibility and Real-world impact, 25 each. Two evaluators read each entry.

| Form field | What goes in | Fallback if the APK isn't ready |
|---|---|---|
| Idea link | Deck (Google Slides or a PDF on Drive), "Anyone with the link can view" | — |
| Demo video | YouTube **unlisted** explainer, 2–3 min | Narrated deck with the test output on screen |
| Live link | **GitHub Release `v0.1-round1` with `app-debug.apk` attached** (repo is already public). A bare repo link is not an "App, APK or Play Store page". | Repo link, with an honest status in the README |

Only T0 and a slimmed T2 go in before the deadline. Everything else moves to after Round 1.

| When | Gemini (builder) | Opus (checker / writer) | You |
|---|---|---|---|
| **13 Dec night** | T0: build fix → APK builds | Push README, PLAN and TURN; check and merge T0 | Approve the push; install JDK 17 and the Android SDK if missing |
| **14 Dec AM** | **T2-lite**: `DueDateCalculator` + rule pack + the 4 demo tests (no agreement; objection resolved 30 Oct → 14 Nov; medium supplier; agreed >45 capped) + one screen comparing old (8 Dec) and new (6 Nov) pay-by | Write the 10-slide deck (below) | Check the current RBI bank rate; collect 1–2 sourced impact figures (no revenue) |
| **14 Dec PM** | Fix whatever the check finds | Check and merge T2-lite; tag `v0.1-round1`; publish the Release with the APK | Install the APK on your phone and test it in Airplane mode |
| **15 Dec AM** | — | Write the video script (≤150 s) | Record the phone screen and voiceover; upload to YouTube as unlisted |
| **15 Dec by 2 pm** | — | Open all 3 links in a private window and confirm they load | Submit the form. Leave hours of buffer, not minutes. |

**Cut line:** if T0 is not merged by 14 Dec noon, stop building. Ship the deck, a video built on the deck plus the README demo numbers, and the repo link.

### Deck (10 slides, each tied to a criterion)
1. Title and one-line pitch
2. Problem: one Hindi challan starts 3 legal clocks (interest, 43B(h), MCA return) — *Impact*
3. Who it's for: buyer, supplier and their CA — *Impact*
4. The insight: the clock starts at delivery or at the fix of an objection, not at the invoice date. Old 8 Dec vs correct 6 Nov — *Innovation*
5. Two-sided use: buyer pay-by list and supplier reminder with the 43B(h) line — *Innovation*
6. Why a phone: fully offline, OCR in Hindi and English, on-device AI, works at the godown gate, thermal/battery monitor — *Mobile*
7. Architecture diagram — *Feasibility*
8. Built vs next: an honest table, repo and Release links — *Feasibility*
9. Compared with TallyPrime and MSME Samadhaan: "the step before the books" — *Innovation*
10. Roadmap T3–T7, pilot measures, "not legal or tax advice", sources

### Video (≤150 s)
Problem, 20 s → the phone in Airplane mode, 10 s → scan and three-way match, 30 s → **the clock before and after, 30 s (the key moment)** → objection moves pay-by to 14 Nov, 20 s → supplier reminder (can be a mockup, labelled "next"), 20 s → closing line and repo link, 20 s.

## Roles

| Who | Does | Never does |
|---|---|---|
| **Planner** (Opus, this doc) | Writes the cards below. Re-plans only if a check fails twice. | Writes app code |
| **Builder** (Gemini) | Implements exactly one card per turn on its own branch, opens a PR | Touches files outside the card, merges, pushes to `main` |
| **Checker** (Opus) | Reviews the PR against the card, runs the build/tests, merges or writes directions | Rewrites the feature itself (small fixes only, under 20 lines) |

## The turn loop

```
TURN.md says "BUILDER, card Tn"
  → Gemini: git pull main → branch turn/Tn-slug → code → tests → PR "Tn: <title>"
  → Gemini sets TURN.md to "CHECKER, Tn, PR #x" (in the same PR)
  → Opus: checkout PR → run CHECK → compare with "Done when"
       PASS → squash-merge, set TURN.md to "BUILDER, next card"
       FAIL → comment on PR with numbered directions, set TURN.md to "BUILDER, Tn (rework)"
```

Rules:
1. One card = one branch = one PR. Never two cards open at once.
2. `main` only changes by a merged PR that passed CHECK.
3. The builder lists in the PR body: files changed, commands run, output of CHECK.
4. Every number in a test comes from the card or the README demo. No made-up legal values.
5. Legal periods, the bank rate and source links live only in `rules/rule_pack.json` (from T2 on). No hard-coded statute numbers in Kotlin.

**CHECK** (run from `KhataSync-starter/KhataSync/`):
```
./gradlew :app:testDebugUnitTest :app:assembleDebug
python -m pytest office-kit-companion   # from T6
```

## Cards

### T0. Build health (do first)
Known problems found while planning:
- `app/build.gradle.kts:82` uses `libs.kotlinx.coroutines.play-services`. This **will not compile**: Kotlin reads the hyphen as a minus sign. The accessor Gradle generates is `libs.kotlinx.coroutines.play.services`. The app is offline-first, so the better fix is to remove the dependency if nothing uses it.
- There is no Gradle wrapper (`gradlew`) in the repo.
- The repo root has `settings.gradle.kts` (`include(":app")`) and `build.gradle.kts` (uses `libs.*`), but no root `app/` or `gradle/libs.versions.toml`, so a root build fails.
- There are no unit-test dependencies or test folder.

Do: add the wrapper in `KhataSync-starter/KhataSync/`; fix or remove the coroutines play-services line; delete the broken root Gradle files (or point them at the starter); add `testImplementation("junit:junit:4.13.2")` and one smoke test for `ReconciliationEngine` using `sample_bills.json` (it should show ₹225 short and ₹300 rate difference).
**Done when:** CHECK passes on a clean clone.

### T1. Direction and party models
Files: `data/Models.kt`, `domain/ReconciliationEngine.kt`, `sample-data/sample_bills.json`, tests.
Do: add `Direction`, `MseCategory`, `Activity`, `Party`, `Objection`, `PaymentClock` (as in the idea doc, section 6). Set the sample to `PURCHASE`. Split `draftWhatsappReminder` by direction.
**Done when:** a unit test proves a PURCHASE never produces a "please pay us" message.

### T2. DueDateCalculator and rule pack
Files: new `domain/DueDateCalculator.kt`, new `rules/rule_pack.json` (in assets), tests.
Do: write a pure function using the rules in section 6. Put periods, the 3× multiplier, the bank rate, the day-count convention, source links and effective dates in the JSON. Remove the hard-coded `0.2025`.
**Done when:** 12 golden tests pass: agreed ≤45; agreed >45 (capped); no agreement; objection in time; objection late; unresolved objection (clock paused); medium supplier; trading-only; unknown category; 31 March boundary; paid before pay-by; paid after pay-by. One of them must be the demo case: delivery 22 Oct, no agreement → pay by 6 Nov, interest from 7 Nov.

### T3. Objection drafter and evidence log
Files: new `domain/ObjectionDrafter.kt`, new `data/EvidenceLog.kt`, tests.
Do: build the objection text from the discrepancy list, dated. Use an append-only log where each line holds the SHA-256 of the previous line (copy the pattern from `prahari/audit.py`).
**Done when:** the demo objection lists both discrepancies; editing any log line makes `verify()` return false.

### T4. Udyam certificate parser
Files: new `ocr/UdyamParser.kt`, tests with 3 text fixtures (redacted).
Do: a regex for `UDYAM-XX-00-0000000` plus category and activity words → `Party`.
**Done when:** all 3 fixtures parse to the right number and category.

### T5. Buyer 43B(h) panel and supplier reminder v2
Files: UI in `MainActivity.kt` (or new screens), `domain/ReminderDrafter.kt`, tests.
Do: build the at-risk list and total, and a "Pay first" order. Write the Hindi/English reminder with the acceptance date, days late and interest; the 43B(h) line shows only if the buyer's `keepsRegularBooks == true`. Show the "not legal or tax advice" line.
**Done when:** the screens show the demo numbers (pay-by 14 Nov after the fix, ₹4,708.20 at risk). Attach screenshots to the PR.

### T6. CA register export
Files: `bridge/OfficeKitExporter.kt`, `office-kit-companion/sync_server.py`, tests on both sides.
Do: write the CSV with exactly the 23 columns from section 7, in that order.
**Done when:** a pytest checks the header, and the demo bills have all columns filled.

### T7. Demo hardening (Checker-led)
Do: write the demo script, do a full run in Airplane mode, capture the HUD, update the README status section, and list the open CA points.
**Done when:** the whole demo runs offline end to end; the README "honest status" matches the code.

## Prompts to paste

**To Gemini (each builder turn):**
> Repo apchow/KhataSync. Read `docs/PLAN.md` and `docs/TURN.md`. Do only the card named in TURN.md, plus any numbered directions listed there. Branch `turn/<card>-<slug>` from latest `main`. Touch only the files the card lists. Run CHECK and paste its output in the PR body. Open the PR, set TURN.md to CHECKER. Do not merge.

**To Opus (each checker turn):**
> Repo apchow/KhataSync. Read `docs/PLAN.md` and `docs/TURN.md`, then review the open PR for that card. Run CHECK locally. Compare the result with the card's "Done when" and rules 1–5. PASS → squash-merge and set TURN.md to the next card. FAIL → comment numbered directions on the PR and set TURN.md to rework.

## `docs/TURN.md` template

```
# Turn baton
Next: BUILDER
Card: T0
PR: -
Directions:
-
## Log
| Date | Card | Who | Result | PR |
|---|---|---|---|---|
```
